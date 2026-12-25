package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.Channel
import io.github.looomix.openlive.core.model.Stream

/** 解析过程中的中间条目：一个“频道名 + 地址 + 分组”。 */
internal data class Draft(
    val name: String,
    val url: String,
    val group: String,
    val tvgId: String? = null,
    val logo: String? = null,
    val userAgent: String? = null,
)

/** 把 Draft 列表按稳定 ID 合并为 [Channel]：同频道多地址 → 多条线路。 */
internal object ChannelMerger {

    fun merge(drafts: List<Draft>, warnings: MutableList<String>): List<Channel> {
        val grouped = LinkedHashMap<String, MutableList<Draft>>()
        for (draft in drafts) {
            val id = ChannelNameNormalizer.channelId(draft.name)
            if (id.isEmpty()) {
                warnings += "无法归一化的频道名：${draft.name}"
                continue
            }
            grouped.getOrPut(id) { mutableListOf() } += draft
        }

        return grouped.map { (id, list) ->
            val first = list.first()
            Channel(
                id = id,
                name = ChannelNameNormalizer.displayName(first.name),
                group = first.group,
                logoUrl = list.firstNotNullOfOrNull { it.logo },
                epgId = list.firstNotNullOfOrNull { it.tvgId },
                streams = list
                    .distinctBy { it.url }
                    .mapIndexed { index, draft ->
                        Stream(
                            id = "$id#${index + 1}",
                            url = draft.url,
                            label = "线路 ${index + 1}",
                            protocol = StreamProtocolDetector.detect(draft.url),
                            userAgent = draft.userAgent,
                        )
                    },
            )
        }
    }
}