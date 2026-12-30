package io.github.looomix.openlive.core.data

import android.content.Context
import io.github.looomix.openlive.core.model.SourceKind
import io.github.looomix.openlive.core.model.SourceSubscription
import kotlinx.coroutines.CancellationException

/**
 * 首次启动自动导入的内置订阅源：只预置第三方公开 URL，不打包任何频道或节目内容，用户可在直播源管理中删除。
 */
object PresetSources {
    const val CN_PLAYLIST_ID = "preset-cn-playlist"
    const val CN_EPG_ID = "preset-cn-epg"
    const val CN_PLAYLIST_URL =
        "https://gh-proxy.com/https://raw.githubusercontent.com/looomix/iptv-Config/output/live.m3u"
    const val CN_EPG_URL =
        "https://ghproxy.net/https://raw.githubusercontent.com/looomix/iptv-Config/output/epg.xml.gz"

    val all: List<SourceSubscription> = listOf(
        SourceSubscription(
            id = CN_PLAYLIST_ID,
            name = "中文直播源（内置）",
            url = CN_PLAYLIST_URL,
            kind = SourceKind.AUTO,
            enabled = true,
        ),
        SourceSubscription(
            id = CN_EPG_ID,
            name = "中国节目单（内置）",
            url = CN_EPG_URL,
            kind = SourceKind.XMLTV_EPG,
            enabled = true,
        ),
    )

    fun find(id: String): SourceSubscription? = all.firstOrNull { it.id == id }

    fun isPreset(id: String): Boolean = find(id) != null
}

/** 内置源逐项初始化标记：成功过的内置源不再重复导入，失败项下次冷启动继续重试。 */
interface PresetFlag {
    fun seededIds(): Set<String>

    fun markSeeded(id: String)
}

class SharedPrefsPresetFlag(context: Context) : PresetFlag {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun seededIds(): Set<String> {
        // v3：内置源切换为 looomix/iptv-Config 后更换 key，已安装旧版的设备升级后也会自动替换并导入新地址
        return prefs.getStringSet(KEY_SEEDED_IDS, null)?.toSet().orEmpty()
    }

    override fun markSeeded(id: String) {
        val merged = seededIds() + id
        prefs.edit().putStringSet(KEY_SEEDED_IDS, merged).apply()
    }

    private companion object {
        const val PREFS_NAME = "openlive_presets"
        const val KEY_SEEDED_IDS = "seeded_ids_v3"
    }
}

/** 内置源首次导入的进度，供界面展示（不阻塞用户手动操作）。 */
sealed interface PresetStatus {
    data object Idle : PresetStatus

    data class Seeding(val currentName: String) : PresetStatus

    data class Finished(val imported: Int, val failed: Int) : PresetStatus
}

/**
 * 内置源首次导入编排：
 * - 按内置源逐项记录成功；已成功过的跳过（用户删除内置源后不会在下次启动被重新加回）；
 * - 先把订阅落库再导入，即使网络失败，订阅仍会出现在源管理里供手动「刷新」；
 * - 失败项不落标记，下次冷启动会自动重试，而不是只要有一个成功就整体标记完成。
 */
class PresetSeeder(
    private val subscriptionRepository: SubscriptionRepository,
    private val importer: SourceImporter,
    private val flag: PresetFlag,
    private val presets: List<SourceSubscription> = PresetSources.all,
    private val onOutcome: (SourceSubscription, ImportOutcome) -> Unit = { _, _ -> },
) {
    suspend fun seedIfNeeded(onStatus: (PresetStatus) -> Unit = {}): PresetStatus.Finished? {
        val seeded = flag.seededIds()
        val pending = presets.filter { it.id !in seeded }
        if (pending.isEmpty()) return null
        var imported = 0
        var failed = 0
        for (preset in pending) {
            onStatus(PresetStatus.Seeding(preset.name))
            val outcome = try {
                // 订阅先落库再导入：即使网络失败，仍能在源管理里看到并手动刷新
                subscriptionRepository.upsert(preset)
                importer.importNew(preset)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportOutcome.Failed(ImportFailure.Unexpected(e.message))
            }
            runCatching { onOutcome(preset, outcome) }
            if (outcome is ImportOutcome.Success) {
                imported++
                flag.markSeeded(preset.id)
            } else {
                failed++
            }
        }
        return PresetStatus.Finished(imported = imported, failed = failed).also(onStatus)
    }
}