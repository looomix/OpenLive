package io.github.looomix.openlive.core.model

import kotlinx.serialization.Serializable

/**
 * 一条 EPG 节目。时间统一使用 UTC 毫秒，展示时再按设备时区转换。
 *
 * [channelEpgId] 对应 XMLTV `<channel id="...">`，匹配时先比 [Channel.epgId]，
 * 再按 XMLTV `<channel>` 的 display-name 做频道名归一化匹配，最后退化到 [Channel.id]。
 */
@Serializable
data class EpgProgram(
    val channelEpgId: String,
    val title: String,
    val startUtcMillis: Long,
    val endUtcMillis: Long,
    val description: String? = null,
    val category: List<String> = emptyList(),
) {
    fun isCurrent(nowUtcMillis: Long): Boolean = nowUtcMillis in startUtcMillis until endUtcMillis
}

/**
 * XMLTV `<channel>` 节点。
 *
 * 很多播放列表的 `tvg-id` 与 EPG 站点的 channel id 体系不同（例如 UUID 对数字编号），
 * 因此保留 display-name 列表，用于按归一化频道名关联节目单。
 */
@Serializable
data class EpgChannel(
    val id: String,
    val names: List<String> = emptyList(),
)