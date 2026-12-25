package io.github.looomix.openlive.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import io.github.looomix.openlive.core.model.Stream
import io.github.looomix.openlive.core.model.StreamProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Media3 / ExoPlayer 的直播播放实现（[LivePlayer] 的默认引擎）。
 *
 * 已做：
 * - HTTP(S) 源允许跨协议重定向，连接 / 读取超时 8s；
 * - 透传 [Stream.headers] 与 [Stream.userAgent]；
 * - 音频焦点（与音乐/导航等其它音频互斥）与播放期间的网络唤醒锁；
 * - 直播场景的起播/抗抖动缓冲参数；
 * - 通过 [status] 暴露简化后的 [PlaybackStatus]，失败原因以 [PlaybackFailure] 结构化返回；
 * - `rtp://`、`udp://` 直接判定失败并提示经 rtp2httpd / udpxy 转单播。
 *
 * 尚未做（M2/M3）：
 * - 后台播放、双实例预缓冲；
 * - 第二内核（IJK / VLC / mpv）。
 */
@OptIn(UnstableApi::class)
class Media3LivePlayer(context: Context) : LivePlayer {

    private val appContext: Context = context.applicationContext

    private val _status = MutableStateFlow<PlaybackStatus>(PlaybackStatus.Idle)
    override val status: StateFlow<PlaybackStatus> = _status.asStateFlow()

    private val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                httpDataSourceFactory(headers = emptyMap()),
            ),
        )
        .setLoadControl(
            DefaultLoadControl.Builder()
                // 直播场景：起播缓冲小一点、最大缓冲适中，弱网下更快出首帧也能抗短暂抖动
                .setBufferDurationsMs(
                    LIVE_MIN_BUFFER_MS,
                    LIVE_MAX_BUFFER_MS,
                    LIVE_BUFFER_FOR_PLAYBACK_MS,
                    LIVE_BUFFER_AFTER_REBUFFER_MS,
                )
                .build(),
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .build()
        .also { player ->
            runCatching { player.setWakeMode(C.WAKE_MODE_NETWORK) }
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    when (state) {
                        Player.STATE_BUFFERING -> _status.value = PlaybackStatus.Buffering
                        Player.STATE_READY -> _status.value = PlaybackStatus.Playing
                        Player.STATE_ENDED -> _status.value = PlaybackStatus.Ended
                        // 出错后 ExoPlayer 还会回调 STATE_IDLE：不能用 Idle 覆盖 Failed，
                        // 否则 PlaybackController 可能错过错误状态、白等首帧超时或切换线路。
                        else -> if (_status.value !is PlaybackStatus.Failed) {
                            _status.value = PlaybackStatus.Idle
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    _status.value = PlaybackStatus.Failed(PlaybackFailure.PlayerError(error.errorCodeName))
                }
            })
        }

    /** 供 Compose `AndroidView(PlayerView)` 绑定；只暴露 Media3 的 [Player] 接口，不泄漏 ExoPlayer 类型。 */
    val player: Player get() = exoPlayer

    override fun play(stream: Stream) {
        if (stream.protocol == StreamProtocol.RTP || stream.protocol == StreamProtocol.UDP) {
            // 切到组播线路时先停掉上一路的播放，避免状态已失败但旧画面/声音仍在继续
            runCatching {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            }
            _status.value = PlaybackStatus.Failed(PlaybackFailure.MulticastNotSupported)
            return
        }

        val headers = buildMap {
            putAll(stream.headers)
            stream.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
        }
        val mediaSource = DefaultMediaSourceFactory(httpDataSourceFactory(headers))
            .createMediaSource(MediaItem.fromUri(stream.url))

        _status.value = PlaybackStatus.Buffering
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    override fun pause() {
        runCatching { exoPlayer.playWhenReady = false }
    }

    override fun resume() {
        runCatching { exoPlayer.playWhenReady = true }
    }

    override fun stop() {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _status.value = PlaybackStatus.Idle
    }

    override fun release() {
        exoPlayer.release()
        _status.value = PlaybackStatus.Idle
    }

    private fun httpDataSourceFactory(headers: Map<String, String>): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(READ_TIMEOUT_MS)
            .apply {
                if (headers.isNotEmpty()) setDefaultRequestProperties(headers)
            }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 8_000

        const val LIVE_MIN_BUFFER_MS = 6_000
        const val LIVE_MAX_BUFFER_MS = 24_000
        const val LIVE_BUFFER_FOR_PLAYBACK_MS = 1_000
        const val LIVE_BUFFER_AFTER_REBUFFER_MS = 1_500
    }
}