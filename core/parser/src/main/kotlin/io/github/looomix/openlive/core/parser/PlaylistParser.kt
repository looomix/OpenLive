package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.SourceKind

/** 按 [SourceKind] 分发到具体解析器，并提供内容自动识别。 */
object PlaylistParser {

    /** 自动识别：含 `#EXTINF` 视为 M3U，否则按 TXT 解析。 */
    fun detectKind(content: String): SourceKind =
        if (content.contains("#EXTINF", ignoreCase = true)) SourceKind.M3U else SourceKind.TXT

    fun parse(content: String, kind: SourceKind): ParseResult = when (kind) {
        SourceKind.M3U -> M3uParser.parse(content)
        SourceKind.TXT, SourceKind.AUTO -> TxtPlaylistParser.parse(content)
        SourceKind.XMLTV_EPG -> ParseResult(warnings = listOf("XMLTV 节目单不是频道播放列表"))
    }
}