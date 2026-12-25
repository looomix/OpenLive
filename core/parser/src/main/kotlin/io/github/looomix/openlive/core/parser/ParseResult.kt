package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.Channel

/**
 * 解析器的统一返回：永远不抛异常，问题行统一进入 [warnings]，便于 UI 展示“导入报告”。
 */
data class ParseResult(
    val channels: List<Channel> = emptyList(),
    val warnings: List<String> = emptyList(),
)