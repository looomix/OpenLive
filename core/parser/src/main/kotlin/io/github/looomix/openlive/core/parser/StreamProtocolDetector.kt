package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.StreamProtocol

/** 根据 URL 推断流协议，仅用于展示与后续选流策略；真正的解码由播放内核按 URL 判断。 */
object StreamProtocolDetector {

    fun detect(url: String): StreamProtocol {
        val clean = url.trim().substringBefore('?').lowercase()
        return when {
            clean.startsWith("rtsp://") -> StreamProtocol.RTSP
            clean.startsWith("rtp://") -> StreamProtocol.RTP
            clean.startsWith("udp://") -> StreamProtocol.UDP
            clean.endsWith(".m3u8") -> StreamProtocol.HLS
            clean.endsWith(".flv") -> StreamProtocol.FLV
            clean.endsWith(".ts") -> StreamProtocol.MPEG_TS
            else -> StreamProtocol.AUTO
        }
    }
}