package io.github.looomix.openlive.feature.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceInputTest {

    @Test
    fun addsHttpsSchemeWhenMissing() {
        assertEquals("https://example.com/live.m3u", SourceInput.normalizeUrl(" example.com/live.m3u "))
        assertEquals("http://example.com/live.m3u", SourceInput.normalizeUrl("http://example.com/live.m3u"))
        assertEquals("https://example.com/live.m3u", SourceInput.normalizeUrl("https://example.com/live.m3u"))
    }

    @Test
    fun keepsLocalPathsAndContentUrisUntouched() {
        assertEquals("content://com.android.providers/1", SourceInput.normalizeUrl("content://com.android.providers/1"))
        assertEquals("file:///sdcard/live.m3u", SourceInput.normalizeUrl("file:///sdcard/live.m3u"))
        assertEquals("/sdcard/live.m3u", SourceInput.normalizeUrl("/sdcard/live.m3u"))
        assertEquals("D:\\live.m3u", SourceInput.normalizeUrl("D:\\live.m3u"))
        assertTrue(SourceInput.isLocal("content://x"))
        assertTrue(SourceInput.isLocal("D:\\live.m3u"))
        assertFalse(SourceInput.isLocal("https://example.com/a.m3u"))
    }

    @Test
    fun validatesUrlsAndEpgUrls() {
        assertTrue(SourceInput.isValidUrl("example.com/live.m3u"))
        assertTrue(SourceInput.isValidUrl("https://example.com/live.m3u"))
        assertTrue(SourceInput.isValidUrl("content://com.example/doc/1"))
        assertTrue(SourceInput.isValidUrl("/sdcard/live.m3u"))
        assertFalse(SourceInput.isValidUrl("not a url"))
        assertFalse(SourceInput.isValidUrl("https://"))
        assertFalse(SourceInput.isValidUrl(""))

        assertTrue(SourceInput.isValidEpgUrl(""))
        assertTrue(SourceInput.isValidEpgUrl("http://epg.example.com/e.xml.gz"))
        assertFalse(SourceInput.isValidEpgUrl("ftp://epg.example.com/e.xml.gz"))
        assertFalse(SourceInput.isValidEpgUrl("epg.example.com/e.xml.gz"))
    }

    @Test
    fun duplicateKeyNormalizesCaseAndScheme() {
        assertEquals(
            SourceInput.duplicateKey("HTTPS://Example.com/Live.m3u"),
            SourceInput.duplicateKey("https://example.com/Live.m3u"),
        )
        assertEquals(
            SourceInput.duplicateKey("Example.com/Live.m3u"),
            SourceInput.duplicateKey("https://example.com/Live.m3u"),
        )
    }
}