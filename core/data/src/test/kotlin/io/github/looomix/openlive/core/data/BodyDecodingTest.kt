package io.github.looomix.openlive.core.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.GZIPOutputStream

class BodyDecodingTest {

    private fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return out.toByteArray()
    }

    @Test
    fun gunzipsGzipContent() {
        val raw = gzip("<?xml version=\"1.0\"?><tv><programme/></tv>")

        assertTrue(BodyDecoding.isGzip(raw))
        val unzipped = BodyDecoding.maybeGunzip(raw, maxBytes = 1024)
        assertEquals("<?xml version=\"1.0\"?><tv><programme/></tv>", BodyDecoding.decode(unzipped!!))
    }

    @Test
    fun passesThroughPlainContent() {
        val plain = "<tv/>".toByteArray()

        assertFalse(BodyDecoding.isGzip(plain))
        assertArrayEquals(plain, BodyDecoding.maybeGunzip(plain, maxBytes = 1024))
    }

    @Test
    fun rejectsDecompressedContentOverLimit() {
        val raw = gzip("a".repeat(10_000))

        assertNull(BodyDecoding.maybeGunzip(raw, maxBytes = 1024))
    }

    @Test
    fun readAtMostReturnsNullWhenInputIsTooLarge() {
        assertNull(BodyDecoding.readAtMost(ByteArrayInputStream(ByteArray(64)), maxBytes = 63))
        assertArrayEquals(ByteArray(64), BodyDecoding.readAtMost(ByteArrayInputStream(ByteArray(64)), maxBytes = 64))
    }

    @Test
    fun decodeFallsBackToGb18030WhenNotUtf8() {
        val text = "湖南卫视,http://example.com/a.m3u8"
        val bytes = text.toByteArray(Charset.forName("GB18030"))

        assertEquals(text, BodyDecoding.decode(bytes))
        assertEquals("abc", BodyDecoding.decode("abc".toByteArray()))
    }
}