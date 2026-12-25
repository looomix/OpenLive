package io.github.looomix.openlive.core.parser

import io.github.looomix.openlive.core.model.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistParserTest {

    @Test
    fun detectsM3uAndTxtByContent() {
        assertEquals(SourceKind.M3U, PlaylistParser.detectKind("#EXTM3U\n#EXTINF:-1,CCTV-1\nhttp://example.com/a.m3u8"))
        assertEquals(SourceKind.TXT, PlaylistParser.detectKind("央视频道,#genre#\nCCTV-1,http://example.com/a.m3u8"))
    }

    @Test
    fun autoKindFallsBackToTxtParser() {
        val txt = "CCTV-1 综合,http://example.com/cctv1.m3u8"

        val auto = PlaylistParser.parse(txt, SourceKind.AUTO)
        val explicit = PlaylistParser.parse(txt, SourceKind.TXT)

        assertEquals(1, auto.channels.size)
        assertEquals(explicit.channels.map { it.id }, auto.channels.map { it.id })
        assertTrue(auto.warnings.isEmpty())
    }

    @Test
    fun xmltvKindIsRejectedAsPlaylist() {
        val result = PlaylistParser.parse("<tv></tv>", SourceKind.XMLTV_EPG)

        assertTrue(result.channels.isEmpty())
        assertEquals(1, result.warnings.size)
    }
}