package io.github.looomix.openlive.core.player

import io.github.looomix.openlive.core.model.Channel
import io.github.looomix.openlive.core.model.Stream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 当前正在尝试 / 播放的线路及序号，用于 UI 显示"正在尝试线路 2/3"。 */
data class PlaybackAttempt(
    val stream: Stream,
    val number: Int,
    val total: Int,
)

/**
 * 换台与故障转移控制器：
 *
 * - 选流顺序：首选线路（上次成功 / 用户指定）→ 其余线路按源内顺序；
 * - 每条线路：调用 [LivePlayer.play] 后等待进入 Playing / Failed / Ended；若 [firstFrameTimeoutMs] 内未出首帧，判定"首帧超时"并切换下一条；
 * - 播放中若 Failed / Ended：同一条线路先原地重试 1 次（短暂延迟后），仍失败再切换下一条；
 * - 任意一次失败/超时都会显式 [LivePlayer.stop]，避免超时流在后台继续缓冲甚至出声；
 * - 全部线路失败后停止播放，[status] 置为 [PlaybackStatus.Failed]。
 *
 * 类内不生成任何面向用户的文案，失败原因以 [PlaybackFailure] 结构化返回。
 */
class PlaybackController(
    private val player: LivePlayer,
    private val scope: CoroutineScope,
    private val firstFrameTimeoutMs: Long = DEFAULT_FIRST_FRAME_TIMEOUT_MS,
    private val reconnectDelayMs: Long = DEFAULT_RECONNECT_DELAY_MS,
) {

    private val _status = MutableStateFlow<PlaybackStatus>(PlaybackStatus.Idle)
    val status: StateFlow<PlaybackStatus> = _status.asStateFlow()

    private val _currentStream = MutableStateFlow<Stream?>(null)
    val currentStream: StateFlow<Stream?> = _currentStream.asStateFlow()

    private val _attempt = MutableStateFlow<PlaybackAttempt?>(null)
    val attempt: StateFlow<PlaybackAttempt?> = _attempt.asStateFlow()

    private var job: Job? = null

    /** 切到某个频道：按"首选线路优先"的顺序依次尝试所有线路。 */
    fun playChannel(channel: Channel, preferredStreamId: String? = null) {
        job?.cancel()
        _attempt.value = null

        val candidates = orderStreams(channel.streams, preferredStreamId)
        if (candidates.isEmpty()) {
            stopPlayerSafely()
            _attempt.value = null
            _currentStream.value = null
            _status.value = PlaybackStatus.Failed(PlaybackFailure.NoStreams)
            return
        }

        job = scope.launch {
            var lastFailure: PlaybackFailure = PlaybackFailure.Unknown()
            var index = 0
            var retriedAfterPlaying = false

            while (index < candidates.size) {
                val stream = candidates[index]
                _currentStream.value = stream
                _attempt.value = PlaybackAttempt(stream = stream, number = index + 1, total = candidates.size)
                _status.value = PlaybackStatus.Buffering

                try {
                    player.play(stream)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastFailure = PlaybackFailure.Unknown(e.message)
                    stopPlayerSafely()
                    index++
                    retriedAfterPlaying = false
                    continue
                }

                val first = withTimeoutOrNull(firstFrameTimeoutMs) {
                    player.status.first { it.isTerminalForAttempt() }
                }
                if (first == null) {
                    lastFailure = PlaybackFailure.FirstFrameTimeout
                    stopPlayerSafely()
                    index++
                    retriedAfterPlaying = false
                    continue
                }
                if (first !is PlaybackStatus.Playing) {
                    lastFailure = failureOf(first)
                    stopPlayerSafely()
                    index++
                    retriedAfterPlaying = false
                    continue
                }

                _status.value = PlaybackStatus.Playing

                // 播放过程中若出错或流结束：同线路先重试一次，再降级到其余线路
                val later = player.status.first { it is PlaybackStatus.Failed || it is PlaybackStatus.Ended }
                lastFailure = failureOf(later)
                stopPlayerSafely()
                if (later is PlaybackStatus.Failed && !retriedAfterPlaying) {
                    retriedAfterPlaying = true
                    delay(reconnectDelayMs)
                    continue
                }
                index++
                retriedAfterPlaying = false
            }

            _attempt.value = null
            _currentStream.value = null
            _status.value = PlaybackStatus.Failed(PlaybackFailure.AllStreamsFailed(lastFailure))
        }
    }

    /** 用户手动切到指定线路（该线路仍失败时会继续尝试其余线路）。 */
    fun selectStream(channel: Channel, streamId: String) = playChannel(channel, streamId)

    /** 暂时暂停播放（保留线路与缓冲），用于打开源管理页等短时离开。 */
    fun pause() {
        runCatching { player.pause() }
    }

    /** 恢复暂停的播放（不改变当前状态流）。 */
    fun resume() {
        runCatching { player.resume() }
    }

    fun stop() {
        job?.cancel()
        job = null
        player.stop()
        _attempt.value = null
        _currentStream.value = null
        _status.value = PlaybackStatus.Idle
    }

    fun release() {
        job?.cancel()
        job = null
        player.release()
        _attempt.value = null
        _currentStream.value = null
        _status.value = PlaybackStatus.Idle
    }

    private fun stopPlayerSafely() {
        runCatching { player.stop() }
    }

    private fun PlaybackStatus.isTerminalForAttempt(): Boolean =
        this is PlaybackStatus.Playing || this is PlaybackStatus.Failed || this is PlaybackStatus.Ended

    private fun failureOf(status: PlaybackStatus): PlaybackFailure = when (status) {
        is PlaybackStatus.Failed -> status.failure
        PlaybackStatus.Ended -> PlaybackFailure.StreamEnded
        else -> PlaybackFailure.Unknown()
    }

    private fun orderStreams(streams: List<Stream>, preferredStreamId: String?): List<Stream> {
        if (preferredStreamId == null) return streams
        val preferred = streams.firstOrNull { it.id == preferredStreamId } ?: return streams
        return listOf(preferred) + streams.filterNot { it.id == preferredStreamId }
    }

    companion object {
        const val DEFAULT_FIRST_FRAME_TIMEOUT_MS = 8_000L
        const val DEFAULT_RECONNECT_DELAY_MS = 1_000L
    }
}