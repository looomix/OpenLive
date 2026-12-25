package io.github.looomix.openlive.core.model

import kotlinx.serialization.Serializable

/**
 * 频道：OpenLive 的唯一“内容实体”。
 *
 * [id] 是稳定 ID（由频道名归一化得到，例如 `cctv-1`），跨订阅合并、EPG 与台标匹配都以它为键。
 * 本类不包含任何默认频道或播放地址——应用是空壳，频道全部来自用户导入。
 */
@Serializable
data class Channel(
    val id: String,
    val name: String,
    val group: String = DEFAULT_GROUP,
    val logoUrl: String? = null,
    val epgId: String? = null,
    val streams: List<Stream> = emptyList(),
    val favorite: Boolean = false,
    val order: Int = 0,
) {
    companion object {
        const val DEFAULT_GROUP = "未分组"
    }
}

/**
 * 一条可播放线路。
 *
 * [headers] 可能包含 Referer / Cookie 等敏感信息：只保存在本地，禁止写入日志或导出到日志文件。
 */
@Serializable
data class Stream(
    val id: String,
    val url: String,
    val label: String = "线路 1",
    val protocol: StreamProtocol = StreamProtocol.AUTO,
    val userAgent: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

@Serializable
enum class StreamProtocol {
    /** 交给播放内核按 URL 自动判断 */
    AUTO,
    HLS,
    FLV,
    MPEG_TS,
    RTSP,

    /** 组播 RTP，需要经 rtp2httpd / udpxy 转单播 */
    RTP,

    /** 组播 UDP，需要经 rtp2httpd / udpxy 转单播 */
    UDP,
}