package io.github.looomix.openlive.core.data

import androidx.room.withTransaction
import io.github.looomix.openlive.core.model.Channel
import io.github.looomix.openlive.core.model.EpgChannel
import io.github.looomix.openlive.core.model.EpgProgram
import io.github.looomix.openlive.core.model.SourceSubscription
import io.github.looomix.openlive.core.parser.ChannelNameNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 频道仓库。
 *
 * 合并规则（M1）：
 * - 频道以稳定 ID 合并，多订阅的同名频道只保留一条，线路按来源追加；
 * - 导入/刷新只替换“该订阅源”的线路，并保留用户的 favorite / hidden / sortIndex；
 * - 没有任何线路引用的频道会被清理。
 */
interface ChannelRepository {
    val channels: Flow<List<Channel>>

    suspend fun importFromSource(sourceId: String, channels: List<Channel>)

    suspend fun removeSource(sourceId: String)

    suspend fun setFavorite(channelId: String, favorite: Boolean)

    /** 统计某个订阅源当前贡献的（频道数, 线路数），用于源卡片展示。 */
    suspend fun sourceCounts(sourceId: String): Pair<Int, Int>
}

class RoomChannelRepository(private val database: OpenLiveDatabase) : ChannelRepository {

    private val dao: LiveDao get() = database.liveDao()

    override val channels: Flow<List<Channel>> =
        dao.observeChannels().map { list -> list.map { it.toModel() } }

    override suspend fun importFromSource(sourceId: String, channels: List<Channel>) {
        if (channels.isEmpty()) return
        database.withTransaction {
            val existing = dao.getAllChannels().associateBy { it.id }
            dao.upsertChannels(
                channels.map { channel ->
                    val old = existing[channel.id]
                    channel.toEntity().copy(
                        favorite = old?.favorite ?: false,
                        hidden = old?.hidden ?: false,
                        sortIndex = old?.sortIndex ?: channel.order,
                    )
                },
            )
            dao.deleteStreamsBySource(sourceId)
            val streams = channels.flatMap { channel ->
                channel.streams.mapIndexed { index, stream -> stream.toEntity(channel.id, sourceId, index) }
            }
            if (streams.isNotEmpty()) dao.insertStreams(streams)
            dao.deleteOrphanChannels()
        }
    }

    override suspend fun removeSource(sourceId: String) {
        database.withTransaction {
            dao.deleteStreamsBySource(sourceId)
            dao.deleteOrphanChannels()
        }
    }

    override suspend fun setFavorite(channelId: String, favorite: Boolean) =
        dao.setFavorite(channelId, favorite)

    override suspend fun sourceCounts(sourceId: String): Pair<Int, Int> =
        dao.countChannelsBySource(sourceId) to dao.countStreamsBySource(sourceId)
}

/** 订阅源仓库。 */
interface SubscriptionRepository {
    val subscriptions: Flow<List<SourceSubscription>>

    suspend fun upsert(subscription: SourceSubscription)

    suspend fun delete(id: String)
}

class RoomSubscriptionRepository(private val dao: LiveDao) : SubscriptionRepository {

    override val subscriptions: Flow<List<SourceSubscription>> =
        dao.observeSubscriptions().map { list -> list.map { it.toModel() } }

    override suspend fun upsert(subscription: SourceSubscription) =
        dao.upsertSubscription(subscription.toEntity())

    override suspend fun delete(id: String) = dao.deleteSubscription(id)
}

/** EPG 仓库。 */
interface EpgRepository {
    suspend fun programsFrom(channelEpgId: String, fromUtcMillis: Long): List<EpgProgram>

    /** 替换单个频道 [fromUtcMillis, +∞) 窗口内的节目；其他频道的节目不受影响。 */
    suspend fun replaceChannelWindow(channelEpgId: String, fromUtcMillis: Long, programs: List<EpgProgram>)

    suspend fun pruneBefore(beforeUtcMillis: Long)

    /** 用最新 XMLTV 的频道表整体替换“频道名 → EPG id”别名索引。 */
    suspend fun replaceChannels(channels: List<EpgChannel>)

    /**
     * 按频道名解析可能的 EPG channel id（精确归一化命中优先；退化键只在唯一命中时采用）。
     * 用于 `tvg-id` 与 EPG 站点 id 体系不一致时按频道名兜底匹配。
     */
    suspend fun resolveChannelEpgIds(channelName: String): List<String>
}

class RoomEpgRepository(private val dao: LiveDao) : EpgRepository {

    override suspend fun programsFrom(channelEpgId: String, fromUtcMillis: Long): List<EpgProgram> =
        dao.programsFrom(channelEpgId, fromUtcMillis).map { it.toModel() }

    override suspend fun replaceChannelWindow(
        channelEpgId: String,
        fromUtcMillis: Long,
        programs: List<EpgProgram>,
    ) = dao.replaceEpgWindow(channelEpgId, fromUtcMillis, programs.map { it.toEntity() })

    override suspend fun pruneBefore(beforeUtcMillis: Long) = dao.prunePrograms(beforeUtcMillis)

    override suspend fun replaceChannels(channels: List<EpgChannel>) {
        // 同一 epgId 的多个 display-name 可能产生相同的 matchKey：按 (epgId, matchKey) 去重
        val rows = LinkedHashMap<Pair<String, String>, EpgChannelEntity>()
        for (channel in channels) {
            if (channel.id.isBlank()) continue
            for (displayName in channel.names) {
                val keys = ChannelNameNormalizer.matchKeys(displayName)
                keys.forEachIndexed { index, key ->
                    rows.putIfAbsent(
                        channel.id to key,
                        EpgChannelEntity(
                            epgId = channel.id,
                            matchKey = key,
                            displayName = displayName,
                            exact = index == 0,
                        ),
                    )
                }
            }
        }
        dao.replaceEpgChannels(rows.values.toList())
    }

    override suspend fun resolveChannelEpgIds(channelName: String): List<String> {
        val keys = ChannelNameNormalizer.matchKeys(channelName)
        if (keys.isEmpty()) return emptyList()
        val rows = dao.epgChannelsForKeys(keys)
        if (rows.isEmpty()) return emptyList()

        val result = LinkedHashSet<String>()
        val exactKey = keys.first()
        // 精确归一化命中：允许对应多个 epgId（都取，按顺序尝试）
        rows.filter { it.exact && it.matchKey == exactKey }.forEach { result += it.epgId }

        // 退化键：只有该键唯一指向一个 epgId 时才采用，避免歧义误配
        val byKey = rows.filter { !it.exact }.groupBy { it.matchKey }
        for (key in keys.drop(1)) {
            val ids = byKey[key]?.map { it.epgId }?.distinct().orEmpty()
            if (ids.size == 1) result += ids.single()
        }
        return result.toList()
    }
}