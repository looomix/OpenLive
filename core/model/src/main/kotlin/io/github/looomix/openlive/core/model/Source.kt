package io.github.looomix.openlive.core.model

import kotlinx.serialization.Serializable

/**
 * 用户导入的一个订阅源（直播源或 EPG 源）。
 *
 * 应用不内置任何 [url]；所有订阅均由用户手动添加，并在导入前确认来源合法。
 */
@Serializable
data class SourceSubscription(
    val id: String,
    val name: String,
    /** http(s):// 或本地文件 URI（content:// / file://） */
    val url: String,
    val kind: SourceKind = SourceKind.AUTO,
    val enabled: Boolean = true,
    val epgUrl: String? = null,
    val userAgent: String? = null,
    /** 最近一次成功拉取返回的 ETag，用于增量更新（If-None-Match）。 */
    val etag: String? = null,
    /** 最近一次成功拉取返回的 Last-Modified（If-Modified-Since）。 */
    val lastModified: String? = null,
    val updatedAtMillis: Long = 0L,
    val lastImportedAtMillis: Long = 0L,
)

@Serializable
enum class SourceKind {
    /** 按内容自动识别：含 `#EXTINF` 视为 M3U，否则按 TXT 解析 */
    AUTO,

    /** M3U / M3U8 播放列表 */
    M3U,

    /** `频道名,地址` + `分组,#genre#` 的 TXT 列表 */
    TXT,

    /** XMLTV 节目单 */
    XMLTV_EPG,
}