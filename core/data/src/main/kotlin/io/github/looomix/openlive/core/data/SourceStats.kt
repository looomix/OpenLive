package io.github.looomix.openlive.core.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 源卡片上持久展示的最近一次导入结果（贡献量 + 成功/失败状态与失败原因代码）。 */
data class SourceStats(
    val channelCount: Int,
    val streamCount: Int,
    val success: Boolean,
    /** UI 层据此映射本地化失败原因，例如 http_404 / timeout / network / empty_playlist。 */
    val failureCode: String? = null,
    /** 节目单源（或附带 EPG 的播放列表）本次写入的节目条数，0 表示旧数据/未更新。 */
    val programCount: Int = 0,
)

/**
 * 源统计的轻量持久化：放在 SharedPreferences 中，不引入 Room 迁移。
 * 内置源首次导入与手动刷新共用同一个实例，界面通过 [stats] 实时观察。
 */
class SourceStatsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _stats = MutableStateFlow(read())
    val stats: StateFlow<Map<String, SourceStats>> = _stats.asStateFlow()

    @Synchronized
    fun record(sourceId: String, outcome: ImportOutcome) {
        val current = _stats.value
        val updated = when (outcome) {
            is ImportOutcome.Success -> current + (
                sourceId to SourceStats(
                    channelCount = outcome.channelCount,
                    streamCount = outcome.streamCount,
                    success = true,
                    failureCode = null,
                    programCount = (outcome.epg as? EpgUpdate.Updated)?.programCount ?: 0,
                )
            )

            ImportOutcome.NotModified -> current[sourceId]
                ?.let { current + (sourceId to it.copy(success = true, failureCode = null)) }
                ?: current

            is ImportOutcome.Failed -> {
                val old = current[sourceId]
                if (old != null) {
                    current + (sourceId to old.copy(success = false, failureCode = failureCode(outcome.failure)))
                } else {
                    current + (
                        sourceId to SourceStats(
                            channelCount = 0,
                            streamCount = 0,
                            success = false,
                            failureCode = failureCode(outcome.failure),
                        )
                    )
                }
            }
        }
        if (updated != current) persist(updated)
    }

    /** 旧版本升级后没有统计数据时，用数据库中该源当前的贡献量补齐；已有记录（含失败记录）不覆盖。 */
    @Synchronized
    fun seedIfMissing(sourceId: String, channelCount: Int, streamCount: Int) {
        val current = _stats.value
        if (sourceId in current || streamCount <= 0) return
        persist(
            current + (
                sourceId to SourceStats(
                    channelCount = channelCount,
                    streamCount = streamCount,
                    success = true,
                    failureCode = null,
                )
            ),
        )
    }

    @Synchronized
    fun remove(sourceId: String) {
        val current = _stats.value
        if (sourceId !in current) return
        persist(current - sourceId)
    }

    private fun failureCode(failure: ImportFailure): String = when (failure) {
        ImportFailure.EmptyEpg -> "empty_epg"
        is ImportFailure.EmptyPlaylist -> "empty_playlist"
        is ImportFailure.Unexpected -> "unexpected"
        is ImportFailure.Fetch -> when (val fetch = failure.failure) {
            is FetchFailure.Http -> "http_${fetch.code}"
            FetchFailure.Timeout -> "timeout"
            FetchFailure.Network -> "network"
            FetchFailure.TooManyRedirects -> "redirects"
            FetchFailure.InvalidRedirect -> "invalid_redirect"
            FetchFailure.ResponseTooLarge -> "too_large"
            FetchFailure.DecompressedTooLarge -> "decompressed_too_large"
            FetchFailure.LocalFileUnavailable -> "local_unavailable"
            is FetchFailure.Unexpected -> "fetch_unexpected"
        }
    }

    private fun persist(stats: Map<String, SourceStats>) {
        val editor = prefs.edit().clear()
        stats.forEach { (id, item) ->
            editor.putInt("${id}${KEY_CHANNELS}", item.channelCount)
            editor.putInt("${id}${KEY_STREAMS}", item.streamCount)
            editor.putBoolean("${id}${KEY_SUCCESS}", item.success)
            if (item.programCount > 0) {
                editor.putInt("${id}${KEY_PROGRAMS}", item.programCount)
            }
            if (item.failureCode != null) {
                editor.putString("${id}${KEY_FAILURE}", item.failureCode)
            }
        }
        editor.apply()
        _stats.value = stats
    }

    private fun read(): Map<String, SourceStats> {
        val result = LinkedHashMap<String, SourceStats>()
        prefs.all.forEach { (key, value) ->
            if (key.endsWith(KEY_CHANNELS) && value is Int) {
                val id = key.removeSuffix(KEY_CHANNELS)
                result[id] = SourceStats(
                    channelCount = value,
                    streamCount = prefs.getInt("$id$KEY_STREAMS", 0),
                    success = prefs.getBoolean("$id$KEY_SUCCESS", true),
                    failureCode = prefs.getString("$id$KEY_FAILURE", null),
                    programCount = prefs.getInt("$id$KEY_PROGRAMS", 0),
                )
            }
        }
        return result
    }

    private companion object {
        const val PREFS_NAME = "openlive_source_stats"
        const val KEY_CHANNELS = "_channels"
        const val KEY_STREAMS = "_streams"
        const val KEY_SUCCESS = "_success"
        const val KEY_FAILURE = "_failure"
        const val KEY_PROGRAMS = "_programs"
    }
}