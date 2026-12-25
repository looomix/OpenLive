package io.github.looomix.openlive.feature.live

import io.github.looomix.openlive.core.model.Channel
import java.util.Locale

/** 频道列表筛选条件（搜索词 + 分组 + 只看收藏）。 */
data class LiveFilter(
    val query: String = "",
    val group: String? = null,
    val favoriteOnly: Boolean = false,
)

/** 纯函数筛选逻辑，便于单元测试。 */
object ChannelFiltering {

    fun apply(channels: List<Channel>, filter: LiveFilter): List<Channel> {
        val keyword = filter.query.trim().lowercase(Locale.ROOT)
        return channels.filter { channel ->
            (!filter.favoriteOnly || channel.favorite) &&
                (filter.group == null || channel.group == filter.group) &&
                (
                    keyword.isEmpty() ||
                        channel.name.lowercase(Locale.ROOT).contains(keyword) ||
                        channel.id.contains(keyword)
                    )
        }
    }

    /**
     * 分组排序：央视 → 卫视 → 地方 → 其他，同层级按频道数从多到少、再按名称；
     * 让用户最常看的分组稳定排在最前面，分组数量变化时也不会来回跳动。
     */
    fun groups(channels: List<Channel>): List<String> {
        val counts = channels.groupingBy { it.group }.eachCount()
        return counts.keys.sortedWith(
            compareBy<String> { groupPriority(it) }
                .thenByDescending { counts[it] ?: 0 }
                .thenBy { it },
        )
    }

    private fun groupPriority(name: String): Int = when {
        name.contains("央视") || name.contains("中央") || name.contains("CCTV", ignoreCase = true) -> 0
        name.contains("卫视") -> 1
        name.contains("地方") -> 2
        else -> 3
    }

    /** 分组筛选兜底：选中的分组若已不存在（刷新/删除源后），回退到「全部」。 */
    fun sanitizeFilter(filter: LiveFilter, groups: List<String>): LiveFilter {
        val group = filter.group?.takeIf { it in groups }
        return if (group == filter.group) filter else filter.copy(group = group)
    }
}