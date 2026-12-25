package io.github.looomix.openlive.core.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.GZIPInputStream

/**
 * 响应体的读取、gzip 解压与字符解码。
 * 纯 JVM 逻辑，不依赖 Android API，便于单元测试。
 */
internal object BodyDecoding {

    private const val GZIP_MAGIC_0 = 0x1f
    private const val GZIP_MAGIC_1 = 0x8b
    private const val BUFFER_SIZE = 16 * 1024

    /** 最多读取 [maxBytes] 字节；超出返回 null（同时适用于压缩流解压后的字节数上限）。 */
    fun readAtMost(input: InputStream, maxBytes: Long): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 &&
            (bytes[0].toInt() and 0xFF) == GZIP_MAGIC_0 &&
            (bytes[1].toInt() and 0xFF) == GZIP_MAGIC_1

    /**
     * 若 [bytes] 是 gzip（例如 `.xml.gz` 节目单，或以 gzip 传输的响应），解压后最多保留 [maxBytes] 解压字节；
     * 不是 gzip 时原样返回；解压后超出上限返回 null（防 gzip 炸弹）。
     */
    fun maybeGunzip(bytes: ByteArray, maxBytes: Long): ByteArray? {
        if (!isGzip(bytes)) return bytes
        return GZIPInputStream(ByteArrayInputStream(bytes)).use { readAtMost(it, maxBytes) }
    }

    /** UTF-8 严格解码，失败回退 GB18030（国内 TXT 源常见编码）。 */
    fun decode(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("GB18030"))
        }
    }
}