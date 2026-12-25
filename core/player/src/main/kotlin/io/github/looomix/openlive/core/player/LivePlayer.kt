package io.github.looomix.openlive.core.player

import io.github.looomix.openlive.core.model.Stream
import kotlinx.coroutines.flow.StateFlow

/**
 * 播放引擎抽象。M1 只有 Media3 实现；后续 IJK / VLC / mpv 以独立模块实现本接口，
 * 由引擎工厂按设备能力与单频道覆盖来选择。
 */
interface LivePlayer {

    val status: StateFlow<PlaybackStatus>

    /**
     * 播放一条线路。
     *
     * 约定：实现必须在返回前**同步**把 [status] 置为 [PlaybackStatus.Buffering]
     * （或直接置为 [PlaybackStatus.Failed]），否则 [PlaybackController] 的首帧超时判断会拿到上一次的残留状态。
     */
    fun play(stream: Stream)

    /** 临时暂停（保留媒体源与解码缓冲），用于短暂切到源管理页后快速续播。 */
    fun pause() = Unit

    /** 从暂停中恢复；尚未开始播放时等价于继续播放。 */
    fun resume() = Unit

    fun stop()

    fun release()
}