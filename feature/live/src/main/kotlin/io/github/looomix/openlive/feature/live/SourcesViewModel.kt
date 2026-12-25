package io.github.looomix.openlive.feature.live

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.looomix.openlive.core.data.ChannelRepository
import io.github.looomix.openlive.core.data.ImportFailure
import io.github.looomix.openlive.core.data.ImportOutcome
import io.github.looomix.openlive.core.data.PresetFlag
import io.github.looomix.openlive.core.data.PresetSources
import io.github.looomix.openlive.core.data.SourceImporter
import io.github.looomix.openlive.core.data.SourceStats
import io.github.looomix.openlive.core.data.SourceStatsStore
import io.github.looomix.openlive.core.data.SubscriptionRepository
import io.github.looomix.openlive.core.model.SourceKind
import io.github.looomix.openlive.core.model.SourceSubscription
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

/** 新增订阅表单数据（UI → ViewModel）。 */
data class SourceDraft(
    val name: String = "",
    val url: String = "",
    val kind: SourceKind = SourceKind.AUTO,
    val epgUrl: String? = null,
    val userAgent: String? = null,
)

/** 附带来源名的导入结果，供结果弹窗展示。 */
data class NamedImportOutcome(
    val sourceName: String,
    val outcome: ImportOutcome,
    /** true 表示这是「添加源」产生的新导入；失败时界面会回填草稿。 */
    val isNewImport: Boolean = false,
)

/** 正在进行的手动导入（用于卡片行内进度、新导入进度对话框与取消按钮）。 */
data class ImportProgress(
    val sourceName: String,
    val cancellable: Boolean,
    /** 对应订阅源 id；刷新时用于在源卡片上显示行内进度。 */
    val sourceId: String? = null,
    /** true 表示「添加源」的新导入，才展示带取消按钮的进度对话框。 */
    val isNewImport: Boolean = false,
)

/** 不需要模态弹窗的轻量提示。 */
enum class SourceNotice {
    UpToDate,
    DeleteFailed,
}

/** 对「添加源」输入的纯函数校验与规范化，便于单测。 */
object SourceInput {

    private val drivePath = Regex("^[A-Za-z]:[\\\\/].*")

    fun isHttpUrl(raw: String): Boolean {
        val value = raw.trim().lowercase(Locale.ROOT)
        return value.startsWith("http://") || value.startsWith("https://")
    }

    fun isLocal(raw: String): Boolean = !isHttpUrl(raw)

    /** 补全缺失的 `https://`；本地路径（content:// / file:// / 绝对路径）保持原样。 */
    fun normalizeUrl(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) return value
        val lower = value.lowercase(Locale.ROOT)
        if (lower.startsWith("http://") || lower.startsWith("https://") ||
            lower.startsWith("content://") || lower.startsWith("file://")
        ) {
            return value
        }
        if (value.startsWith("/") || drivePath.matches(value)) return value
        if (value.contains(' ') || !value.contains('.')) return value
        return "https://$value"
    }

    fun isValidUrl(raw: String): Boolean {
        val value = normalizeUrl(raw)
        if (value.isEmpty()) return false
        val lower = value.lowercase(Locale.ROOT)
        return when {
            lower.startsWith("http://") || lower.startsWith("https://") -> {
                // http(s) 地址中不允许出现空白字符；本地路径允许包含空格
                if (value.any { it.isWhitespace() }) return false
                val rest = value.substringAfter("://")
                val host = rest.substringBefore('/').substringBefore('?')
                host.isNotBlank()
            }

            lower.startsWith("content://") -> value.length > "content://".length
            lower.startsWith("file://") -> value.length > "file://".length
            value.startsWith("/") -> true
            drivePath.matches(value) -> true
            else -> false
        }
    }

    fun isValidEpgUrl(raw: String): Boolean {
        val value = raw.trim()
        if (value.isEmpty()) return true
        return isHttpUrl(value) && isValidUrl(value)
    }

    fun duplicateKey(raw: String): String {
        val value = normalizeUrl(raw)
        // 仅 http(s) 的 scheme/host 大小写不敏感；本地文件路径与 content:// 文档 ID 区分大小写
        return if (isHttpUrl(value)) value.lowercase(Locale.ROOT) else value
    }
}

/**
 * 直播源管理 ViewModel。
 *
 * 注意：本类不持有任何本地化文案；[ImportOutcome] 的结构化字段由 UI 层用字符串资源渲染。
 * 所有写库操作（导入/刷新/删除）经 [SourceImporter] 的协调器串行，内置源首次导入期间同样互斥。
 */
class SourcesViewModel(
    application: Application,
    private val subscriptionRepository: SubscriptionRepository,
    private val channelRepository: ChannelRepository,
    private val importer: SourceImporter,
    private val presetFlag: PresetFlag,
    private val statsStore: SourceStatsStore,
) : AndroidViewModel(application) {

    /** 每个源最近一次导入结果（贡献量 / 失败状态），用于源卡片持久展示。 */
    val sourceStats: StateFlow<Map<String, SourceStats>> = statsStore.stats

    val subscriptions: StateFlow<List<SourceSubscription>> = subscriptionRepository.subscriptions
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 协调器当前持有的操作 id（包含内置源首次导入），用于禁用卡片操作。 */
    val activeImportId: StateFlow<String?> = importer.activeImportId

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _progress = MutableStateFlow<ImportProgress?>(null)
    val progress: StateFlow<ImportProgress?> = _progress.asStateFlow()

    private val _lastOutcome = MutableStateFlow<NamedImportOutcome?>(null)
    val lastOutcome: StateFlow<NamedImportOutcome?> = _lastOutcome.asStateFlow()

    private val _notice = MutableStateFlow<SourceNotice?>(null)
    val notice: StateFlow<SourceNotice?> = _notice.asStateFlow()

    /** 新增源导入失败后要回填到「添加源」对话框的草稿。 */
    private val _restoreDraft = MutableStateFlow<SourceDraft?>(null)
    val restoreDraft: StateFlow<SourceDraft?> = _restoreDraft.asStateFlow()

    private var importJob: Job? = null
    private var generation = 0

    init {
        // 兼容旧版本升级：已有直播源但还没有统计记录时，用库中实际贡献量补齐卡片摘要
        viewModelScope.launch {
            subscriptionRepository.subscriptions.collect { subs ->
                val missing = subs.filter {
                    it.kind != SourceKind.XMLTV_EPG && sourceStats.value[it.id] == null
                }
                for (sub in missing) {
                    val (channels, streams) = channelRepository.sourceCounts(sub.id)
                    if (streams > 0) statsStore.seedIfMissing(sub.id, channels, streams)
                }
            }
        }
    }

    fun isDuplicateUrl(raw: String): Boolean {
        val key = SourceInput.duplicateKey(raw)
        return key.isNotEmpty() && subscriptions.value.any { SourceInput.duplicateKey(it.url) == key }
    }

    fun importNew(draft: SourceDraft) {
        if (_busy.value || activeImportId.value != null) return
        val url = SourceInput.normalizeUrl(draft.url)
        if (!SourceInput.isValidUrl(url)) return
        val name = draft.name.trim().ifEmpty { defaultSourceName(url) }
        val subscription = SourceSubscription(
            id = UUID.randomUUID().toString(),
            name = name,
            url = url,
            kind = draft.kind,
            enabled = true,
            epgUrl = draft.epgUrl?.trim()?.takeIf { it.isNotEmpty() },
            userAgent = draft.userAgent?.trim()?.takeIf { it.isNotEmpty() },
        )
        runImport(
            name = name,
            sourceId = subscription.id,
            isNewImport = true,
            draftForRestore = draft.copy(url = url),
        ) {
            importer.importNew(subscription)
        }
    }

    fun refresh(subscription: SourceSubscription) {
        if (_busy.value || activeImportId.value != null) return
        runImport(
            name = subscription.name,
            sourceId = subscription.id,
            isNewImport = false,
            draftForRestore = null,
        ) {
            importer.refresh(subscription)
        }
    }

    fun delete(subscription: SourceSubscription) {
        if (_busy.value || activeImportId.value != null) return
        // 立即占用 busy，封住「已点删除但协调器尚未加锁」的窗口，避免与同时触发的刷新/新增互相穿插
        _busy.value = true
        viewModelScope.launch {
            try {
                importer.runExclusive("delete:${subscription.id}") {
                    subscriptionRepository.delete(subscription.id)
                    channelRepository.removeSource(subscription.id)
                    // 用户主动删除的内置源（即使当年没导入成功）也标记为已处理，避免下次冷启动又自动加回
                    if (PresetSources.isPreset(subscription.id)) {
                        presetFlag.markSeeded(subscription.id)
                    }
                }
                statsStore.remove(subscription.id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 删除失败时保留现状，并用轻提示告知用户，避免静默无反馈
                _notice.value = SourceNotice.DeleteFailed
            } finally {
                _busy.value = false
            }
        }
    }

    fun cancelImport() {
        // 立即释放界面状态；仍在阻塞网络读取中的旧协程由 generation 校验丢弃结果
        generation++
        importJob?.cancel()
        importJob = null
        _busy.value = false
        _progress.value = null
    }

    fun dismissOutcome() {
        _lastOutcome.value = null
    }

    fun consumeRestoreDraft() {
        _restoreDraft.value = null
    }

    fun dismissNotice() {
        _notice.value = null
    }

    private fun runImport(
        name: String,
        sourceId: String,
        isNewImport: Boolean,
        draftForRestore: SourceDraft?,
        block: suspend () -> ImportOutcome,
    ) {
        val gen = ++generation
        _busy.value = true
        _progress.value = ImportProgress(
            sourceName = name,
            cancellable = true,
            sourceId = sourceId,
            isNewImport = isNewImport,
        )
        importJob = viewModelScope.launch {
            try {
                val outcome = try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ImportOutcome.Failed(ImportFailure.Unexpected(e.message))
                }
                if (gen != generation) return@launch
                statsStore.record(sourceId, outcome)
                when (outcome) {
                    ImportOutcome.NotModified -> {
                        _notice.value = SourceNotice.UpToDate
                    }

                    is ImportOutcome.Failed -> {
                        if (isNewImport && draftForRestore != null) _restoreDraft.value = draftForRestore
                        _lastOutcome.value = NamedImportOutcome(name, outcome, isNewImport)
                    }

                    is ImportOutcome.Success -> {
                        // 内置源首次导入失败后，如果用户手动刷新成功，也视为已处理：下次冷启动不再重复自动导入
                        if (PresetSources.isPreset(sourceId)) presetFlag.markSeeded(sourceId)
                        _lastOutcome.value = NamedImportOutcome(name, outcome, isNewImport)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (gen == generation) {
                    _busy.value = false
                    _progress.value = null
                }
            }
        }
    }

    private fun defaultSourceName(url: String): String = when {
        url.startsWith("content://", ignoreCase = true) ||
            url.startsWith("file://", ignoreCase = true) -> "Local file"

        SourceInput.isLocal(url) -> "Local file"

        else -> url.substringAfter("://").substringBefore("/").ifEmpty { "Source" }
    }

    companion object {
        fun factory(
            application: Application,
            subscriptionRepository: SubscriptionRepository,
            channelRepository: ChannelRepository,
            importer: SourceImporter,
            presetFlag: PresetFlag,
            statsStore: SourceStatsStore,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SourcesViewModel(application, subscriptionRepository, channelRepository, importer, presetFlag, statsStore)
            }
        }
    }
}