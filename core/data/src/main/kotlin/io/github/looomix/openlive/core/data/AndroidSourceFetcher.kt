package io.github.looomix.openlive.core.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicReference

/**
 * 默认的 [SourceFetcher]：
 * - `http(s)://`：HttpURLConnection，连接 10s / 读取 15s，支持 If-None-Match / If-Modified-Since；
 * - 手动跟随最多 5 跳重定向（HttpURLConnection 自身不会跟随 http↔https 的跨协议跳转）；
 * - `content://` / `file://`：通过 ContentResolver 读取（SAF 选择的本地文件）；
 * - 其他：按本地文件路径读取；
 * - 响应体若为 gzip（如 `.xml.gz` 节目单，或服务端 gzip 传输）会自动解压；
 * - 原始响应与解压后内容各自上限 32 MB（全量 XMLTV 节目单解压后约 9 MB）；
 * - 优先按 UTF-8 严格解码，失败回退 GB18030（国内 TXT 源常见编码）。
 */
class AndroidSourceFetcher(
    context: Context,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SourceFetcher {

    private val appContext: Context = context.applicationContext

    override suspend fun fetch(request: FetchRequest): FetchResult = withContext(ioDispatcher) {
        try {
            when {
                request.url.startsWith("http://", ignoreCase = true) ||
                    request.url.startsWith("https://", ignoreCase = true) -> fetchHttp(request)

                else -> fetchLocal(request)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            FetchResult.Failed(FetchFailure.Timeout)
        } catch (e: UnknownHostException) {
            FetchResult.Failed(FetchFailure.Network)
        } catch (e: ConnectException) {
            FetchResult.Failed(FetchFailure.Network)
        } catch (e: InvalidRedirectException) {
            FetchResult.Failed(FetchFailure.InvalidRedirect)
        } catch (e: FileNotFoundException) {
            FetchResult.Failed(FetchFailure.LocalFileUnavailable)
        } catch (e: IOException) {
            FetchResult.Failed(FetchFailure.Unexpected(e.message))
        } catch (e: Exception) {
            FetchResult.Failed(FetchFailure.Unexpected(e.message))
        }
    }

    /**
     * 阻塞式 HttpURLConnection 读取无法直接感知协程取消：
     * 这里挂一个等待取消的监视协程，取消时主动 disconnect 当前连接，使「取消导入」立即生效并释放协调器锁。
     */
    private suspend fun fetchHttp(request: FetchRequest): FetchResult = coroutineScope {
        val active = AtomicReference<HttpURLConnection?>(null)
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                active.get()?.let { connection -> runCatching { connection.disconnect() } }
            }
        }
        try {
            val connection = openFollowingRedirects(request, active)
                ?: return@coroutineScope FetchResult.Failed(FetchFailure.TooManyRedirects)
            try {
                val code = connection.responseCode
                when {
                    code == HttpURLConnection.HTTP_NOT_MODIFIED -> FetchResult.NotModified

                    code !in 200..299 -> FetchResult.Failed(FetchFailure.Http(code))

                    else -> {
                        val raw = connection.inputStream.use { BodyDecoding.readAtMost(it, maxBytes) }
                            ?: return@coroutineScope FetchResult.Failed(FetchFailure.ResponseTooLarge)
                        val body = decodeBody(raw)
                            ?: return@coroutineScope FetchResult.Failed(FetchFailure.DecompressedTooLarge)
                        FetchResult.Success(
                            body = body,
                            etag = connection.getHeaderField("ETag"),
                            lastModified = connection.getHeaderField("Last-Modified"),
                        )
                    }
                }
            } finally {
                connection.disconnect()
            }
        } finally {
            watcher.cancel()
        }
    }

    /**
     * 打开连接并手动处理重定向：支持 http↔https 跨协议跳转，最多 [MAX_REDIRECTS] 跳；
     * 返回 null 表示重定向次数超限。[active] 始终指向当前连接，便于取消时中断阻塞读取。
     */
    private fun openFollowingRedirects(
        request: FetchRequest,
        active: AtomicReference<HttpURLConnection?>,
    ): HttpURLConnection? {
        var currentUrl = request.url
        repeat(MAX_REDIRECTS + 1) {
            val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                // 重定向由本方法统一处理，避免 HttpURLConnection 对跨协议跳转直接返回 302
                instanceFollowRedirects = false
                request.userAgent?.takeIf { it.isNotBlank() }?.let { setRequestProperty("User-Agent", it) }
                request.etag?.takeIf { it.isNotBlank() }?.let { setRequestProperty("If-None-Match", it) }
                request.lastModified?.takeIf { it.isNotBlank() }?.let { setRequestProperty("If-Modified-Since", it) }
            }
            active.set(connection)
            val code = try {
                connection.responseCode
            } catch (e: Exception) {
                connection.disconnect()
                throw e
            }
            if (code !in REDIRECT_CODES) return connection

            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (location.isNullOrBlank()) throw InvalidRedirectException("Redirect without Location")
            val next = try {
                URL(URL(currentUrl), location)
            } catch (e: MalformedURLException) {
                throw InvalidRedirectException("Malformed redirect: $location")
            }
            if (next.protocol != "http" && next.protocol != "https") {
                throw InvalidRedirectException("Unsupported redirect scheme: ${next.protocol}")
            }
            currentUrl = next.toString()
        }
        return null
    }

    private class InvalidRedirectException(message: String) : IOException(message)

    private fun fetchLocal(request: FetchRequest): FetchResult {
        val uri = Uri.parse(request.url)
        val stream: InputStream = if (uri.scheme == null) {
            File(request.url).inputStream()
        } else {
            appContext.contentResolver.openInputStream(uri)
                ?: return FetchResult.Failed(FetchFailure.LocalFileUnavailable)
        }
        val raw = stream.use { BodyDecoding.readAtMost(it, maxBytes) }
            ?: return FetchResult.Failed(FetchFailure.ResponseTooLarge)
        val body = decodeBody(raw)
            ?: return FetchResult.Failed(FetchFailure.DecompressedTooLarge)
        return FetchResult.Success(body = body, etag = null, lastModified = null)
    }

    private fun decodeBody(raw: ByteArray): String? =
        BodyDecoding.maybeGunzip(raw, maxBytes)?.let(BodyDecoding::decode)

    companion object {
        private const val MB = 1024L * 1024L

        /** 单次响应的原始/解压后字节上限：32 MB，足够容纳全量中文 XMLTV 节目单。 */
        const val DEFAULT_MAX_BYTES: Long = 32L * MB
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_REDIRECTS = 5

        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}