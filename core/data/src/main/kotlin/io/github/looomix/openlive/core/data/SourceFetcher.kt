package io.github.looomix.openlive.core.data

/** 一次源拉取请求；[etag] / [lastModified] 非空时发起条件请求。 */
data class FetchRequest(
    val url: String,
    val userAgent: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
)

/** 拉取失败的结构化原因；界面按当前语言映射为文案，不在数据层硬编码中文。 */
sealed interface FetchFailure {
    data class Http(val code: Int) : FetchFailure
    data object Timeout : FetchFailure
    data object Network : FetchFailure
    data object TooManyRedirects : FetchFailure
    data object InvalidRedirect : FetchFailure
    data object ResponseTooLarge : FetchFailure
    data object DecompressedTooLarge : FetchFailure
    data object LocalFileUnavailable : FetchFailure
    data class Unexpected(val detail: String? = null) : FetchFailure
}

sealed interface FetchResult {
    data class Success(
        val body: String,
        val etag: String?,
        val lastModified: String?,
    ) : FetchResult

    data object NotModified : FetchResult

    data class Failed(val failure: FetchFailure) : FetchResult
}

/** 源拉取抽象：便于单测替换，也让本地文件与网络 URL 走同一套导入流程。 */
interface SourceFetcher {
    suspend fun fetch(request: FetchRequest): FetchResult
}