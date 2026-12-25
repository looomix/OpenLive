package io.github.looomix.openlive.feature.live

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.Player
import io.github.looomix.openlive.core.data.ChannelRepository
import io.github.looomix.openlive.core.data.EpgRepository
import io.github.looomix.openlive.core.data.PlaybackMemory
import io.github.looomix.openlive.core.model.Channel
import io.github.looomix.openlive.core.model.EpgProgram
import io.github.looomix.openlive.core.model.Stream
import io.github.looomix.openlive.core.player.Media3LivePlayer
import io.github.looomix.openlive.core.player.PlaybackAttempt
import io.github.looomix.openlive.core.player.PlaybackController
import io.github.looomix.openlive.core.player.PlaybackStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 播放栏 UI 状态：当前状态 + 正在播放的线路 + 正在尝试的线路序号。 */
data class PlaybackUiState(
    val status: PlaybackStatus = PlaybackStatus.Idle,
    val stream: Stream? = null,
    val attempt: PlaybackAttempt? = null,
)

/** 当前频道的 Now / Next 节目信息。 */
data class NowNext(
    val current: EpgProgram? = null,
    val next: EpgProgram? = null,
    val nowUtcMillis: Long = 0L,
) {
    val hasPrograms: Boolean get() = current != null || next != null
}

/**
 * 直播页 ViewModel：
 * - 持有 [Media3LivePlayer] 与 [PlaybackController]（换台、线路切换、自动换线、首帧超时）；
 * - 频道列表 / 筛选 / 选中频道 / 播放状态 / EPG Now-Next 全部以 StateFlow 暴露给 UI；
 * - 首次启动或移动网络下不自动起播，等待用户点击播放；Wi-Fi 且已开始过一次则自动续播；
 * - 短暂切到源管理页或退后台时暂停保留缓冲，返回后快速续播；离开时保留当前选中的频道；
 * - 仅在真正进入 Playing 后才写入「上次频道 / 上次线路」，避免失败频道覆盖上次可播的频道。
 */
class LiveViewModel(
    application: Application,
    private val channelRepository: ChannelRepository,
    private val epgRepository: EpgRepository,
    private val playbackMemory: PlaybackMemory,
) : AndroidViewModel(application) {

    private val livePlayer = Media3LivePlayer(application)
    private val controller = PlaybackController(livePlayer, viewModelScope)

    /** 供 UI 的 PlayerView 绑定；只暴露 Media3 Player 接口。 */
    val mediaPlayer: Player get() = livePlayer.player

    private val _filter = MutableStateFlow(LiveFilter())
    val filter: StateFlow<LiveFilter> = _filter.asStateFlow()

    private val _selectedChannelId = MutableStateFlow<String?>(null)
    val selectedChannelId: StateFlow<String?> = _selectedChannelId.asStateFlow()

    private val _nowNext = MutableStateFlow(NowNext())
    val nowNext: StateFlow<NowNext> = _nowNext.asStateFlow()

    /** 用户是否已经主动开始过一次播放（首次启动显示「点击播放」）。 */
    private val _startedOnce = MutableStateFlow(playbackMemory.hasStartedOnce)

    val channels: StateFlow<List<Channel>> = channelRepository.channels
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playback: StateFlow<PlaybackUiState> = combine(
        controller.status,
        controller.currentStream,
        controller.attempt,
    ) { status, stream, attempt -> PlaybackUiState(status = status, stream = stream, attempt = attempt) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackUiState())

    private var epgJob: Job? = null
    private var liveVisible = false
    private var pausedByHidden = false

    init {
        // 只有真正播放成功（Playing）才记录上次频道与线路，失败频道不会覆盖上次可播频道
        viewModelScope.launch {
            combine(controller.currentStream, controller.status) { stream, status -> stream to status }
                .collect { (stream, status) ->
                    if (stream != null && status is PlaybackStatus.Playing) {
                        playbackMemory.lastStreamId = stream.id
                        _selectedChannelId.value?.let { playbackMemory.lastChannelId = it }
                    }
                }
        }

        viewModelScope.launch {
            channelRepository.channels.collect { all ->
                // 分组筛选兜底：刷新/删除源后当前分组不存在则回到「全部」，避免列表永远为空
                val groups = ChannelFiltering.groups(all)
                _filter.value = ChannelFiltering.sanitizeFilter(_filter.value, groups)

                val selectedId = _selectedChannelId.value
                if (selectedId != null && all.none { it.id == selectedId }) {
                    // 当前选中的频道已被删除（例如移除其唯一来源）
                    stopInternal()
                }
                if (liveVisible && all.isNotEmpty() && _selectedChannelId.value == null) {
                    // 直播页可见且没有选中频道（首次导入 / 上次频道被清理）：恢复到上次频道或第一个频道
                    val target = all.firstOrNull { it.id == playbackMemory.lastChannelId } ?: all.first()
                    if (canAutoStart()) {
                        startChannel(target, preferredStreamId = playbackMemory.lastStreamId)
                    } else {
                        prepareSelected(target)
                    }
                }
            }
        }
    }

    /** 直播页进入前台（首次进入 / 从源管理页返回 / 从后台恢复）。 */
    fun onLiveVisible() {
        liveVisible = true
        val all = channels.value
        if (all.isEmpty()) {
            pausedByHidden = false
            return
        }
        val selected = all.firstOrNull { it.id == _selectedChannelId.value }
        if (selected == null) {
            pausedByHidden = false
            val target = all.firstOrNull { it.id == playbackMemory.lastChannelId } ?: all.first()
            if (canAutoStart()) {
                startChannel(target, preferredStreamId = playbackMemory.lastStreamId)
            } else {
                prepareSelected(target)
            }
            return
        }

        val status = playback.value.status
        if (pausedByHidden && (status is PlaybackStatus.Playing || status is PlaybackStatus.Buffering)) {
            // 从源管理页/后台返回：继续使用保留的缓冲，立即续播
            pausedByHidden = false
            controller.resume()
            startEpgTicker(selected)
            return
        }
        pausedByHidden = false
        when (status) {
            is PlaybackStatus.Playing, is PlaybackStatus.Buffering -> {
                // 未经过暂停（例如从后台直接恢复且播放器仍活跃）：只恢复 EPG 刷新
                startEpgTicker(selected)
            }
            is PlaybackStatus.Idle -> {
                if (canAutoStart()) {
                    startChannel(selected, preferredStreamId = playbackMemory.lastStreamId)
                } else {
                    prepareSelected(selected)
                }
            }
            is PlaybackStatus.Failed, is PlaybackStatus.Ended -> {
                if (canAutoStart()) {
                    val preferred = controller.currentStream.value?.id ?: playbackMemory.lastStreamId
                    startChannel(selected, preferredStreamId = preferred)
                } else {
                    startEpgTicker(selected)
                }
            }
        }
    }

    /** 直播页离开前台（进入源管理页 / 应用退到后台）：暂停保留最后一帧/缓冲与 EPG 刷新，保留当前选中的频道。 */
    fun onLiveHidden() {
        liveVisible = false
        epgJob?.cancel()
        epgJob = null
        val status = playback.value.status
        if (status is PlaybackStatus.Playing || status is PlaybackStatus.Buffering) {
            pausedByHidden = true
            controller.pause()
        } else {
            pausedByHidden = false
        }
        _nowNext.value = NowNext()
    }

    /** 用户点击「点击播放」/ 失败重试入口，开始播放当前选中的频道。 */
    fun startFirstPlay() {
        val all = channels.value
        if (all.isEmpty()) return
        val target = all.firstOrNull { it.id == _selectedChannelId.value }
            ?: all.firstOrNull { it.id == playbackMemory.lastChannelId }
            ?: all.first()
        markStarted()
        val preferred = controller.currentStream.value?.id
            ?.takeIf { id -> target.streams.any { it.id == id } }
            ?: playbackMemory.lastStreamId
        startChannel(target, preferredStreamId = preferred)
    }

    fun selectChannel(channelId: String) {
        val channel = channels.value.firstOrNull { it.id == channelId } ?: return
        markStarted()
        if (channel.id == _selectedChannelId.value) {
            // 再次点击当前频道：失败/流结束/尚未播放时直接重试起播；播放中保持现状
            val status = playback.value.status
            if (status is PlaybackStatus.Failed || status is PlaybackStatus.Ended || status is PlaybackStatus.Idle) {
                startChannel(channel, preferredStreamId = controller.currentStream.value?.id ?: playbackMemory.lastStreamId)
            }
            return
        }
        startChannel(channel)
    }

    /** 用户手动切换线路：优先尝试该线路，失败后再按顺序尝试其余线路。 */
    fun selectStream(streamId: String) {
        val channel = channels.value.firstOrNull { it.id == _selectedChannelId.value } ?: return
        markStarted()
        controller.selectStream(channel, streamId)
    }

    fun retry() {
        val channel = channels.value.firstOrNull { it.id == _selectedChannelId.value } ?: return
        markStarted()
        val preferred = controller.currentStream.value?.id ?: playbackMemory.lastStreamId
        controller.playChannel(channel, preferred)
    }

    fun toggleFavorite(channelId: String) {
        val channel = channels.value.firstOrNull { it.id == channelId } ?: return
        viewModelScope.launch { channelRepository.setFavorite(channelId, !channel.favorite) }
    }

    fun setQuery(query: String) {
        _filter.value = _filter.value.copy(query = query)
    }

    /** 选择分组（含「全部」）时退出收藏筛选，避免两个筛选条件同时生效造成高亮冲突。 */
    fun selectGroup(group: String?) {
        _filter.value = _filter.value.copy(group = group, favoriteOnly = false)
    }

    fun toggleFavoriteOnly() {
        val next = !_filter.value.favoriteOnly
        _filter.value = _filter.value.copy(favoriteOnly = next, group = if (next) null else _filter.value.group)
    }

    fun resetFilter() {
        _filter.value = LiveFilter()
    }

    override fun onCleared() {
        epgJob?.cancel()
        controller.release()
        super.onCleared()
    }

    // ---------- 内部实现 ----------

    private fun markStarted() {
        if (!_startedOnce.value) {
            _startedOnce.value = true
            playbackMemory.hasStartedOnce = true
        }
    }

    private fun canAutoStart(): Boolean = _startedOnce.value && isUnmeteredNetwork()

    private fun isUnmeteredNetwork(): Boolean = runCatching {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val capabilities = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)

    private fun prepareSelected(channel: Channel) {
        _selectedChannelId.value = channel.id
        _nowNext.value = NowNext()
        startEpgTicker(channel)
    }

    private fun startChannel(channel: Channel, preferredStreamId: String? = null) {
        _selectedChannelId.value = channel.id
        // 切台瞬间清空旧频道的节目信息，避免短暂显示上一频道的 Now/Next
        _nowNext.value = NowNext()
        val preferred = preferredStreamId?.takeIf { id -> channel.streams.any { it.id == id } }
        controller.playChannel(channel, preferred)
        startEpgTicker(channel)
    }

    private fun stopInternal() {
        epgJob?.cancel()
        epgJob = null
        pausedByHidden = false
        controller.stop()
        _selectedChannelId.value = null
        _nowNext.value = NowNext()
    }

    private fun startEpgTicker(channel: Channel) {
        epgJob?.cancel()
        epgJob = viewModelScope.launch {
            var elapsed = 0L
            while (isActive) {
                refreshNowNext(channel)
                // 刚切台/刚导入 EPG 的前 60 秒每 5 秒刷新一次，之后降到 30 秒，尽快显示节目单
                val interval = if (elapsed < EPG_FAST_REFRESH_WINDOW_MS) {
                    EPG_FAST_REFRESH_INTERVAL_MS
                } else {
                    EPG_REFRESH_INTERVAL_MS
                }
                delay(interval)
                elapsed += interval
            }
        }
    }

    private suspend fun refreshNowNext(channel: Channel) {
        val now = System.currentTimeMillis()
        // 依次尝试：tvg-id → 按频道名解析出的 EPG id（兼容 tvg-id 与 EPG 站点 id 体系不一致）→ 频道稳定 ID
        val keys = buildList {
            channel.epgId?.takeIf { it.isNotBlank() }?.let(::add)
            runCatching { epgRepository.resolveChannelEpgIds(channel.name) }.getOrDefault(emptyList()).forEach(::add)
            add(channel.id)
        }.distinct()
        var programs: List<EpgProgram> = emptyList()
        for (key in keys) {
            programs = runCatching { epgRepository.programsFrom(key, now - 1) }.getOrDefault(emptyList())
            if (programs.isNotEmpty()) break
        }
        // 快速切台时旧协程可能已过期：只允许当前选中频道的刷新结果回写
        if (_selectedChannelId.value != channel.id) return
        val current = programs.firstOrNull { it.isCurrent(now) }
        val next = if (current != null) {
            programs.firstOrNull { it.startUtcMillis >= current.endUtcMillis }
        } else {
            programs.firstOrNull { it.startUtcMillis > now }
        }
        _nowNext.value = NowNext(current = current, next = next, nowUtcMillis = now)
    }

    companion object {
        private const val EPG_REFRESH_INTERVAL_MS = 30_000L
        private const val EPG_FAST_REFRESH_INTERVAL_MS = 5_000L
        private const val EPG_FAST_REFRESH_WINDOW_MS = 60_000L

        fun factory(
            application: Application,
            channelRepository: ChannelRepository,
            epgRepository: EpgRepository,
            playbackMemory: PlaybackMemory,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                LiveViewModel(application, channelRepository, epgRepository, playbackMemory)
            }
        }
    }
}