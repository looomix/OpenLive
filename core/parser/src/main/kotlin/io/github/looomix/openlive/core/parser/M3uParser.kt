package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.Channel

/**
 * M3U / M3U8 播放列表解析器。
 *
 * 支持：
 * - `#EXTINF:-1 tvg-id="..." tvg-logo="..." group-title="...",频道名`（属性值内含逗号也能正确切分）
 * - `#EXTGRP:分组`
 * - `#EXTVLCOPT:http-user-agent=...`
 * - 同频道多个地址自动合并为多条线路
 *
 * 其他 `#KODIPROP`、`#EXT-X-*` 等指令在骨架阶段忽略。
 */
object M3uParser {

    /** 同时兼容双引号与单引号属性（部分公开列表混用不同写法）。 */
    private val attrRegex = Regex("([A-Za-z0-9_-]+)=(?:\"([^\"]*)\"|'([^']*)')")
    private val uaRegex = Regex("^#EXTVLCOPT:http-user-agent=(.+)$", RegexOption.IGNORE_CASE)
    private val validSchemes = listOf("http://", "https://", "rtsp://", "rtp://", "udp://")

    fun parse(content: String, defaultGroup: String = Channel.DEFAULT_GROUP): ParseResult {
        val warnings = mutableListOf<String>()
        val drafts = mutableListOf<Draft>()

        var pendingName: String? = null
        var pendingAttrs: Map<String, String> = emptyMap()
        var pendingGroup: String? = null
        var pendingUa: String? = null

        fun resetPending() {
            pendingName = null
            pendingAttrs = emptyMap()
            pendingGroup = null
            pendingUa = null
        }

        for (raw in content.trimStart('\uFEFF').lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val split = splitExtinf(line)
                    if (split == null) {
                        warnings += "无法解析的 EXTINF：$line"
                        resetPending()
                        continue
                    }
                    pendingName = split.second.ifEmpty { null }
                    pendingAttrs = attrRegex.findAll(split.first)
                        .associate { match ->
                            val value = match.groups[2]?.value ?: match.groups[3]?.value ?: ""
                            match.groupValues[1].lowercase() to value.trim()
                        }
                    pendingGroup = pendingAttrs["group-title"]?.takeIf { it.isNotBlank() }
                    pendingUa = null
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pendingGroup = line.substringAfter(':').trim().ifEmpty { null }
                }

                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    uaRegex.matchEntire(line)?.let { pendingUa = it.groupValues[1].trim() }
                }

                // 其他指令（#EXTM3U、#KODIPROP、#EXT-X-* 等）暂不处理
                line.startsWith("#") -> Unit

                else -> {
                    val name = pendingName
                    if (name == null) {
                        warnings += "缺少 EXTINF 的地址已忽略：$line"
                        continue
                    }
                    if (validSchemes.none { line.startsWith(it, ignoreCase = true) }) {
                        warnings += "无效地址已忽略：$line"
                        resetPending()
                        continue
                    }
                    drafts += Draft(
                        name = name,
                        url = line,
                        group = pendingGroup ?: defaultGroup,
                        tvgId = pendingAttrs["tvg-id"]?.takeIf { it.isNotBlank() },
                        logo = pendingAttrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                        userAgent = pendingUa,
                    )
                    resetPending()
                }
            }
        }

        return ParseResult(ChannelMerger.merge(drafts, warnings), warnings)
    }

    /** 把 `#EXTINF:... ,频道名` 拆成（属性头, 频道名），逗号必须不在引号内。 */
    private fun splitExtinf(line: String): Pair<String, String>? {
        var inQuotes = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes && i > 0) {
                    return line.substring(0, i) to line.substring(i + 1).trim()
                }
            }
        }
        return null
    }
}