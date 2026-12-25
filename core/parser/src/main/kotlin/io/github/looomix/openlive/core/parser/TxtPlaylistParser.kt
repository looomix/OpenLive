package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.Channel

/**
 * TXT 直播源解析器（国内最常见的“DIYP / TVBox”TXT 写法）：
 *
 * ```
 * 央视频道,#genre#
 * CCTV-1 综合,http://example.com/cctv1.m3u8
 * 卫视频道,#genre#
 * 湖南卫视,http://example.com/hunan.m3u8
 * ```
 *
 * 规则：以 `,#genre#` 结尾的行是分组标题；其余 `频道名,地址` 为频道；
 * 地址必须是 http(s) / rtsp / rtp / udp；空行与 `//` 开头的注释行忽略。
 */
object TxtPlaylistParser {

    private val validSchemes = listOf("http://", "https://", "rtsp://", "rtp://", "udp://")

    fun parse(content: String, defaultGroup: String = Channel.DEFAULT_GROUP): ParseResult {
        val warnings = mutableListOf<String>()
        val drafts = mutableListOf<Draft>()
        var currentGroup = defaultGroup

        for (raw in content.trimStart('\uFEFF').lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("//")) continue

            if (line.replace(" ", "").endsWith(",#genre#", ignoreCase = true)) {
                currentGroup = line.substringBeforeLast(',').trim().ifEmpty { defaultGroup }
                continue
            }

            val comma = line.indexOf(',')
            if (comma <= 0) {
                warnings += "无法解析的 TXT 行：$line"
                continue
            }

            val name = line.substring(0, comma).trim()
            val urlField = line.substring(comma + 1).trim()
            if (name.isEmpty()) {
                warnings += "无效地址已忽略：$line"
                continue
            }
            // 国内 TXT 源常用 `url1#url2#url3` 表示同一频道的多条备用线路；
            // 若 `#` 后不是新的合法地址（例如普通 URL 片段），则整段按单条地址处理。
            val parts = urlField.split('#')
            val multiLine = parts.size > 1 && parts.drop(1).any { part ->
                val trimmed = part.trim()
                validSchemes.any { trimmed.startsWith(it, ignoreCase = true) }
            }
            val candidates = if (multiLine) parts.map { it.trim() } else listOf(urlField)
            val validUrls = candidates.filter { url -> validSchemes.any { url.startsWith(it, ignoreCase = true) } }
            if (validUrls.isEmpty()) {
                warnings += "无效地址已忽略：$line"
                continue
            }
            if (validUrls.size < candidates.size) {
                warnings += "已忽略无效备用地址：$name"
            }

            validUrls.forEach { url -> drafts += Draft(name = name, url = url, group = currentGroup) }
        }

        return ParseResult(ChannelMerger.merge(drafts, warnings), warnings)
    }
}