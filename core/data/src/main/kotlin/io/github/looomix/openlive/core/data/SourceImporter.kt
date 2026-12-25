package io.github.looomix.openlive.core.data

import io.github.looomix.openlive.core.model.EpgProgram
import io.github.looomix.openlive.core.model.SourceKind
import io.github.looomix.openlive.core.model.SourceSubscription
import io.github.looomix.openlive.core.parser.PlaylistParser
import io.github.looomix.openlive.core.parser.XmltvParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 订阅导入编排：
 * 1. 拉取（刷新时带条件请求）→ 2. 识别类型并解析 → 3. 合并入库（保留用户态）→ 4. 可选刷新 EPG → 5. 保存订阅（ETag 等）。
 *
 * 说明：
 * - `SourceKind.AUTO` 的订阅始终按内容自动识别类型，不把识别结果写回订阅，
 *   这样源内容从 TXT 变成 M3U 后刷新仍能正确解析；
 * - 所有导入通过 [coordinator] 串行，并与内置源首次导入、删除共用同一把锁；
 * - 数据层不生成面向用户的文案，结果全部用结构化字段返回。
 */
class SourceImporter(
    private val fetcher: SourceFetcher,
    private val subscriptionRepository: SubscriptionRepository,
    private val channelRepository: ChannelRepository,
    private val epgRepository: EpgRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    /** 解析与入库在后台线程执行：全量 XMLTV 可能有数万条节目，不能占用主线程。 */
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val coordinator: ImportCoordinator = ImportCoordinator(),
) {

    val activeImportId = coordinator.activeId

    /** 在协调器保护下执行任意会改库的操作（删除源等）。 */
    suspend fun <T> runExclusive(id: String, block: suspend () -> T): T = coordinator.run(id, block)

    /** 新增订阅：不带条件请求头。 */
    suspend fun importNew(source: SourceSubscription): ImportOutcome =
        coordinator.run(source.id) { runImport(source, conditional = false) }

    /** 刷新已有订阅：带上 ETag / Last-Modified，未变化时返回 [ImportOutcome.NotModified]。 */
    suspend fun refresh(subscription: SourceSubscription): ImportOutcome =
        coordinator.run(subscription.id) { runImport(subscription, conditional = true) }

    private suspend fun runImport(source: SourceSubscription, conditional: Boolean): ImportOutcome {
        val fetch = fetcher.fetch(
            FetchRequest(
                url = source.url,
                userAgent = source.userAgent,
                etag = if (conditional) source.etag else null,
                lastModified = if (conditional) source.lastModified else null,
            ),
        )
        return when (fetch) {
            is FetchResult.Failed -> ImportOutcome.Failed(ImportFailure.Fetch(fetch.failure))
            FetchResult.NotModified -> ImportOutcome.NotModified
            is FetchResult.Success -> withContext(workDispatcher) { handleSuccess(source, fetch) }
        }
    }

    private suspend fun handleSuccess(source: SourceSubscription, fetch: FetchResult.Success): ImportOutcome {
        val now = clock()

        if (source.kind == SourceKind.XMLTV_EPG) {
            val saved = importEpg(fetch.body, now)
            if (saved == 0) return ImportOutcome.Failed(ImportFailure.EmptyEpg)
            subscriptionRepository.upsert(source.touched(fetch, now))
            return ImportOutcome.Success(
                channelCount = 0,
                streamCount = 0,
                warnings = emptyList(),
                epg = EpgUpdate.Updated(saved),
                epgUpdated = true,
            )
        }

        val parseKind = if (source.kind == SourceKind.AUTO) PlaylistParser.detectKind(fetch.body) else source.kind
        val result = PlaylistParser.parse(fetch.body, parseKind)
        if (result.channels.isEmpty()) {
            return ImportOutcome.Failed(ImportFailure.EmptyPlaylist(result.warnings.firstOrNull()))
        }
        channelRepository.importFromSource(source.id, result.channels)

        var epg: EpgUpdate? = null
        var epgUpdated = false
        source.epgUrl?.takeIf { it.isNotBlank() }?.let { epgUrl ->
            epg = when (val epgFetch = fetcher.fetch(FetchRequest(url = epgUrl, userAgent = source.userAgent))) {
                is FetchResult.Success -> {
                    val saved = importEpg(epgFetch.body, now)
                    if (saved > 0) {
                        epgUpdated = true
                        EpgUpdate.Updated(saved)
                    } else {
                        EpgUpdate.Empty
                    }
                }

                is FetchResult.Failed -> EpgUpdate.Failed(epgFetch.failure)
                FetchResult.NotModified -> EpgUpdate.NotModified
            }
        }

        subscriptionRepository.upsert(source.touched(fetch, now))
        return ImportOutcome.Success(
            channelCount = result.channels.size,
            streamCount = result.channels.sumOf { it.streams.size },
            warnings = result.warnings.take(MAX_WARNINGS),
            epg = epg,
            epgUpdated = epgUpdated,
        )
    }

    private fun SourceSubscription.touched(fetch: FetchResult.Success, now: Long): SourceSubscription =
        copy(
            etag = fetch.etag ?: etag,
            lastModified = fetch.lastModified ?: lastModified,
            updatedAtMillis = now,
            lastImportedAtMillis = now,
        )

    /**
     * 解析并保存 XMLTV：频道别名索引整体替换（供按频道名匹配），
     * SAX 解析阶段就按时间窗口丢弃窗口外节目，避免把数万条对象全部堆进内存。
     */
    private suspend fun importEpg(body: String, now: Long): Int {
        val from = now - EPG_KEEP_PAST_MS
        val until = now + EPG_KEEP_FUTURE_MS
        val document = try {
            XmltvParser.parseDocument(body, windowFromUtcMillis = from, windowUntilUtcMillis = until)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return 0
        }
        if (document.channels.isNotEmpty()) epgRepository.replaceChannels(document.channels)
        return storeEpg(document.programs, now)
    }

    /**
     * 只保留 [now - 24h, now + 72h] 内的节目，避免 XMLTV 全量数据撑大数据库；
     * 按频道替换窗口，不会清掉 XMLTV 中未出现的其他频道的节目。
     */
    private suspend fun storeEpg(programs: List<EpgProgram>, now: Long): Int {
        if (programs.isEmpty()) return 0
        val from = now - EPG_KEEP_PAST_MS
        val until = now + EPG_KEEP_FUTURE_MS
        val kept = programs.filter { it.endUtcMillis >= from && it.startUtcMillis <= until }
        if (kept.isEmpty()) return 0
        epgRepository.pruneBefore(from)
        kept.groupBy { it.channelEpgId }.forEach { (channelEpgId, list) ->
            epgRepository.replaceChannelWindow(channelEpgId, from, list)
        }
        return kept.size
    }

    private companion object {
        const val MAX_WARNINGS = 100
        const val EPG_KEEP_PAST_MS = 24L * 60 * 60 * 1000
        const val EPG_KEEP_FUTURE_MS = 72L * 60 * 60 * 1000
    }
}