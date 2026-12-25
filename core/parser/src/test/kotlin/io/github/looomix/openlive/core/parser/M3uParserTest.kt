package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.StreamProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

    @Test
    fun parsesExtinfAttributesAndMergesLines() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="cctv1" tvg-logo="https://example.com/logo/cctv1.png" group-title="央视, 综合",CCTV-1 综合
            http://example.com/cctv1-a.m3u8
            #EXTINF:-1 group-title="央视",CCTV-1 综合
            #EXTVLCOPT:http-user-agent=OpenLive/0.1
            http://example.com/cctv1-b.m3u8
            #EXTINF:-1 group-title="卫视",湖南卫视
            rtsp://example.com/hunan
        """.trimIndent()

        val result = M3uParser.parse(m3u)

        assertTrue(result.warnings.isEmpty())
        assertEquals(2, result.channels.size)

        val cctv1 = result.channels.first { it.id == "cctv-1" }
        assertEquals("CCTV-1 综合", cctv1.name)
        assertEquals("央视, 综合", cctv1.group)
        assertEquals("cctv1", cctv1.epgId)
        assertEquals("https://example.com/logo/cctv1.png", cctv1.logoUrl)
        assertEquals(2, cctv1.streams.size)
        assertEquals("线路 1", cctv1.streams[0].label)
        assertEquals("线路 2", cctv1.streams[1].label)
        assertEquals(StreamProtocol.HLS, cctv1.streams[0].protocol)
        assertEquals("OpenLive/0.1", cctv1.streams[1].userAgent)

        val hunan = result.channels.first { it.id == "湖南卫视" }
        assertEquals("卫视", hunan.group)
        assertEquals(StreamProtocol.RTSP, hunan.streams.single().protocol)
    }

    @Test
    fun parsesSingleQuotedAttributes() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id='cctv13' group-title='央视', CCTV13
            http://example.com/13.m3u8
        """.trimIndent()

        val result = M3uParser.parse(m3u)

        assertTrue(result.warnings.isEmpty())
        val channel = result.channels.single()
        assertEquals("cctv13", channel.epgId)
        assertEquals("央视", channel.group)
    }

    @Test
    fun supportsExtgrpAndSkipsUrlWithoutExtinf() {
        val m3u = """
            #EXTINF:-1,央视新闻
            #EXTGRP:新闻
            http://example.com/news.m3u8
            http://example.com/orphan.m3u8
        """.trimIndent()

        val result = M3uParser.parse(m3u)

        assertEquals(1, result.channels.size)
        assertEquals("新闻", result.channels.single().group)
        assertEquals(1, result.warnings.size)
        assertTrue(result.warnings.single().contains("orphan"))
    }

    @Test
    fun deduplicatesSameUrlWithinChannel() {
        val m3u = """
            #EXTINF:-1,湖南卫视
            http://example.com/hunan.m3u8
            #EXTINF:-1,湖南卫视
            http://example.com/hunan.m3u8
            #EXTINF:-1,湖南卫视
            http://example.com/hunan-hd.m3u8
        """.trimIndent()

        val result = M3uParser.parse(m3u)

        assertEquals(2, result.channels.single().streams.size)
    }

    @Test
    fun skipsNonUrlLinesAndHandlesBom() {
        val m3u = "\uFEFF#EXTM3U\n" +
            "#EXTINF:-1,湖南卫视\n" +
            "这不是一个地址\n" +
            "#EXTINF:-1,湖南卫视\n" +
            "http://example.com/hunan.m3u8\n"

        val result = M3uParser.parse(m3u)

        assertEquals(1, result.channels.size)
        assertEquals(1, result.channels.single().streams.size)
        assertEquals(1, result.warnings.size)
        assertTrue(result.warnings.single().contains("无效地址"))
    }
}