package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.StreamProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtPlaylistParserTest {

    @Test
    fun parsesGenreSectionsAndSkipsInvalidLines() {
        val txt = """
            央视频道,#genre#
            CCTV-1 综合,http://example.com/cctv1.m3u8
            CCTV-2 财经,http://example.com/cctv2.m3u8
            卫视频道,#genre#
            湖南卫视,http://example.com/hunan.m3u8
            无效行
            坏地址,ftp://example.com/x.ts
        """.trimIndent()

        val result = TxtPlaylistParser.parse(txt)

        assertEquals(3, result.channels.size)
        assertEquals(2, result.warnings.size)

        val cctv1 = result.channels.first { it.id == "cctv-1" }
        assertEquals("央视频道", cctv1.group)
        assertEquals(StreamProtocol.HLS, cctv1.streams.single().protocol)

        val hunan = result.channels.first { it.id == "湖南卫视" }
        assertEquals("卫视频道", hunan.group)
    }

    @Test
    fun splitsHashSeparatedBackupLinesWhilePreservingUrlFragments() {
        val txt = """
            CCTV-1 综合,http://example.com/1.m3u8#http://example.com/2.m3u8
            湖南卫视,http://example.com/hunan.m3u8#token
        """.trimIndent()

        val result = TxtPlaylistParser.parse(txt)

        val cctv1 = result.channels.first { it.id == "cctv-1" }
        assertEquals(
            listOf("http://example.com/1.m3u8", "http://example.com/2.m3u8"),
            cctv1.streams.map { it.url },
        )
        val hunan = result.channels.first { it.id == "湖南卫视" }
        assertEquals(listOf("http://example.com/hunan.m3u8#token"), hunan.streams.map { it.url })
    }

    @Test
    fun treatsLinesWithoutGenreAsDefaultGroup() {
        val txt = """
            CCTV-5+ 体育赛事,http://example.com/cctv5plus.m3u8
        """.trimIndent()

        val result = TxtPlaylistParser.parse(txt)

        assertEquals(1, result.channels.size)
        assertEquals("cctv-5+", result.channels.single().id)
        assertEquals("未分组", result.channels.single().group)
        assertTrue(result.warnings.isEmpty())
    }
}