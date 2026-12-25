package io.github.looomix.openlive.feature.live

import io.github.looomix.openlive.core.model.Channel
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelFilteringTest {

    private val channels = listOf(
        Channel(id = "cctv-1", name = "CCTV-1 综合", group = "央视频道", favorite = true),
        Channel(id = "cctv-2", name = "CCTV-2 财经", group = "央视频道", favorite = false),
        Channel(id = "hunan", name = "湖南卫视", group = "卫视频道", favorite = false),
    )

    @Test
    fun filtersByQueryNameOrId() {
        assertEquals(listOf("hunan"), ChannelFiltering.apply(channels, LiveFilter(query = "湖南")).map { it.id })
        assertEquals(listOf("cctv-2"), ChannelFiltering.apply(channels, LiveFilter(query = "cctv-2")).map { it.id })
    }

    @Test
    fun filtersByGroupAndFavorite() {
        assertEquals(listOf("cctv-1"), ChannelFiltering.apply(channels, LiveFilter(favoriteOnly = true)).map { it.id })
        assertEquals(
            listOf("hunan"),
            ChannelFiltering.apply(channels, LiveFilter(group = "卫视频道")).map { it.id },
        )
    }

    @Test
    fun listsDistinctGroupsByPriority() {
        assertEquals(listOf("央视频道", "卫视频道"), ChannelFiltering.groups(channels))
        val mixed = listOf(
            Channel(id = "a", name = "A", group = "其他频道"),
            Channel(id = "b", name = "B", group = "地方频道"),
            Channel(id = "c", name = "C", group = "卫视频道"),
            Channel(id = "d", name = "D", group = "央视频道"),
        )
        assertEquals(
            listOf("央视频道", "卫视频道", "地方频道", "其他频道"),
            ChannelFiltering.groups(mixed),
        )
    }

    @Test
    fun emptyFilterReturnsAllInOrder() {
        assertEquals(channels.map { it.id }, ChannelFiltering.apply(channels, LiveFilter()).map { it.id })
    }

    @Test
    fun sanitizeFilterFallsBackWhenGroupNoLongerExists() {
        val stale = LiveFilter(group = "已删除分组", favoriteOnly = true)
        val sanitized = ChannelFiltering.sanitizeFilter(stale, listOf("央视频道", "卫视频道"))
        assertEquals(LiveFilter(group = null, favoriteOnly = true), sanitized)

        val unchanged = LiveFilter(group = "央视频道")
        assertEquals(unchanged, ChannelFiltering.sanitizeFilter(unchanged, listOf("央视频道")))
    }
}