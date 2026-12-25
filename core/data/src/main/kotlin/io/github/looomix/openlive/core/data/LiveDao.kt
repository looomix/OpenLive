package io.github.looomix.openlive.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LiveDao {

    // ---------- 频道 / 线路 ----------

    @Transaction
    @Query("SELECT * FROM channels WHERE hidden = 0 ORDER BY sortIndex ASC, name ASC")
    fun observeChannels(): Flow<List<ChannelWithStreams>>

    @Query("SELECT * FROM channels")
    suspend fun getAllChannels(): List<ChannelEntity>

    @Upsert
    suspend fun upsertChannels(channels: List<ChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStreams(streams: List<StreamEntity>)

    @Query("DELETE FROM streams WHERE sourceId = :sourceId")
    suspend fun deleteStreamsBySource(sourceId: String)

    @Query("SELECT COUNT(DISTINCT channelId) FROM streams WHERE sourceId = :sourceId")
    suspend fun countChannelsBySource(sourceId: String): Int

    @Query("SELECT COUNT(*) FROM streams WHERE sourceId = :sourceId")
    suspend fun countStreamsBySource(sourceId: String): Int

    @Query("DELETE FROM channels WHERE id NOT IN (SELECT DISTINCT channelId FROM streams)")
    suspend fun deleteOrphanChannels()

    @Query("UPDATE channels SET favorite = :favorite WHERE id = :channelId")
    suspend fun setFavorite(channelId: String, favorite: Boolean)

    // ---------- 订阅源 ----------

    @Query("SELECT * FROM subscriptions ORDER BY name ASC")
    fun observeSubscriptions(): Flow<List<SubscriptionEntity>>

    @Upsert
    suspend fun upsertSubscription(subscription: SubscriptionEntity)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteSubscription(id: String)

    // ---------- EPG ----------

    @Query("SELECT * FROM epg_programs WHERE channelEpgId = :channelEpgId AND endUtcMillis > :fromUtcMillis ORDER BY startUtcMillis ASC")
    suspend fun programsFrom(channelEpgId: String, fromUtcMillis: Long): List<EpgProgramEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrograms(programs: List<EpgProgramEntity>)

    @Query("DELETE FROM epg_programs WHERE channelEpgId = :channelEpgId AND endUtcMillis >= :fromUtcMillis")
    suspend fun deleteProgramsForChannelFrom(channelEpgId: String, fromUtcMillis: Long)

    /** 替换单个频道 [fromUtcMillis, +∞) 窗口内的节目；其他频道的节目不受影响。 */
    @Transaction
    suspend fun replaceEpgWindow(channelEpgId: String, fromUtcMillis: Long, programs: List<EpgProgramEntity>) {
        deleteProgramsForChannelFrom(channelEpgId, fromUtcMillis)
        if (programs.isNotEmpty()) insertPrograms(programs)
    }

    @Query("DELETE FROM epg_programs WHERE endUtcMillis < :beforeUtcMillis")
    suspend fun prunePrograms(beforeUtcMillis: Long)

    // ---------- EPG 频道别名 ----------

    @Query("SELECT * FROM epg_channels WHERE matchKey IN (:matchKeys)")
    suspend fun epgChannelsForKeys(matchKeys: List<String>): List<EpgChannelEntity>

    @Query("DELETE FROM epg_channels")
    suspend fun clearEpgChannels()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpgChannels(channels: List<EpgChannelEntity>)

    /** 用最新一次 XMLTV 的频道表整体替换别名索引（XMLTV 是全量快照）。 */
    @Transaction
    suspend fun replaceEpgChannels(channels: List<EpgChannelEntity>) {
        clearEpgChannels()
        if (channels.isNotEmpty()) insertEpgChannels(channels)
    }
}