package io.github.looomix.openlive.core.player

/** 播放失败的结构化原因；面向用户的文案由界面按当前语言映射。 */
sealed interface PlaybackFailure {
    /** 频道没有任何可用线路。 */
    data object NoStreams : PlaybackFailure

    /** 首帧等待超时（秒数由控制器决定，界面用占位符展示）。 */
    data object FirstFrameTimeout : PlaybackFailure

    /** 直播流自然结束。 */
    data object StreamEnded : PlaybackFailure

    /** 组播地址（rtp/udp）需要先转单播。 */
    data object MulticastNotSupported : PlaybackFailure

    /** 播放内核抛出的错误码（例如 Media3 的 ERROR_CODE_IO_BAD_HTTP_STATUS）。 */
    data class PlayerError(val codeName: String) : PlaybackFailure

    /** 播放器异常或未知错误。 */
    data class Unknown(val detail: String? = null) : PlaybackFailure

    /** 所有线路均失败（携带最后一条线路的原因）。 */
    data class AllStreamsFailed(val last: PlaybackFailure) : PlaybackFailure
}

/** 播放状态机：UI 只观察这一个状态。 */
sealed interface PlaybackStatus {
    data object Idle : PlaybackStatus
    data object Buffering : PlaybackStatus
    data object Playing : PlaybackStatus
    data class Failed(val failure: PlaybackFailure) : PlaybackStatus
    data object Ended : PlaybackStatus
}