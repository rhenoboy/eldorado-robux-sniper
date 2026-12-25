package com.mayankforge.robuxsniper.core

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

fun interface OfferSource {
    suspend fun fetchOffers(): FetchResult
}

/**
 * Reads the public listing data that Eldorado's own Robux page loads, without signing in.
 *
 * Eldorado still answers on an older address, `api/predefinedOffers/augmentedGame/offers`. Do not use it: it returns
 * outdated prices and listings whose pages no longer exist.
 *
 * The app identifies itself honestly. A refusal, rate limit or challenge is reported and never worked around.
 */
class EldoradoClient(
    http: OkHttpClient = defaultHttpClient(),
    private val baseUrl: HttpUrl = "https://www.eldorado.gg/".toHttpUrl(),
    private val currency: String = "EUR",
    private val appVersion: String = "1.0",
    private val maxPages: Int = 4,
    private val pageDelayMs: Long = 750,
    private val retryDelayMs: Long = 2_000,
) : OfferSource {
    // Redirects are not followed: a moved endpoint is an API change, not something to chase to another host.
    private val http = http.newBuilder().followRedirects(false).followSslRedirects(false).build()

    private sealed interface PageResult {
        data class Ok(val page: ParseResult.Page) : PageResult
        data class Failed(val failure: FetchResult.Failure) : PageResult
    }

    override suspend fun fetchOffers(): FetchResult {
        val offers = LinkedHashMap<String, Offer>()
        var skipped = 0
        var firstPageCount = 0
        for (index in 1..maxPages) {
            if (index > 1) delay(pageDelayMs)
            val page = when (val result = fetchPageWithRetry(index)) {
                is PageResult.Ok -> result.page
                is PageResult.Failed ->
                    return if (index == 1) result.failure
                    else FetchResult.Success(offers.values.toList(), skipped, complete = false, pageFailure = result.failure)
            }
            if (index == 1) firstPageCount = page.rawCount
            val sizeBefore = offers.size
            page.offers.forEach { offers.putIfAbsent(it.id, it) }
            skipped += page.skipped
            val last = page.totalPages?.let { index >= it }
                ?: (page.rawCount < maxOf(firstPageCount, SMALLEST_FULL_PAGE) || offers.size == sizeBefore)
            if (last) return FetchResult.Success(offers.values.toList(), skipped, complete = true)
        }
        return FetchResult.Success(offers.values.toList(), skipped, complete = false)
    }

    private suspend fun fetchPageWithRetry(index: Int): PageResult {
        val first = fetchPage(index)
        if (first !is PageResult.Failed || first.failure.kind !in retryable) return first
        delay(retryDelayMs)
        return fetchPage(index)
    }

    private suspend fun fetchPage(index: Int): PageResult {
        val url = baseUrl.newBuilder()
            .addPathSegments("api/v1/currency-management/offers")
            .addQueryParameter("gameId", ROBUX_GAME_ID)
            .addQueryParameter("category", "Currency")
            .addQueryParameter("pageIndex", index.toString())
            .addQueryParameter("pageSize", PAGE_SIZE.toString())
            .build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "EldoradoRobuxSniper/$appVersion (Android)")
            // The site's own display-currency preference. It holds no account or session data.
            .header("Cookie", "eldoradogg_currencyPreference=$currency")
            .build()
        return http.newCall(request).awaitPage()
    }

    private suspend fun Call.awaitPage(): PageResult = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resume(PageResult.Failed(describe(e)))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use(::read)
                } catch (e: IOException) {
                    PageResult.Failed(describe(e))
                }
                if (continuation.isActive) continuation.resume(result)
            }
        })
    }

    private fun read(response: Response): PageResult {
        val challenged = response.header("cf-mitigated") != null
        return when {
            challenged || response.code == 401 || response.code == 403 ->
                failed(FailureKind.BLOCKED, "Eldorado refused the request (HTTP ${response.code})")
            response.code == 429 ->
                failed(FailureKind.RATE_LIMITED, "Eldorado asked for fewer requests (HTTP 429)", response.header("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it >= 0 })
            response.code >= 500 ->
                failed(FailureKind.SERVER, "Eldorado has a server problem (HTTP ${response.code})", response.header("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it >= 0 })
            response.code != 200 ->
                failed(FailureKind.API_CHANGED, "Eldorado's listing address answered HTTP ${response.code}")
            else -> readBody(response)
        }
    }

    private fun readBody(response: Response): PageResult {
        val body = response.body ?: return failed(FailureKind.API_CHANGED, "Eldorado sent an empty response")
        if (body.contentType()?.subtype == "html") {
            return failed(FailureKind.BLOCKED, "Eldorado sent a web page or check instead of listing data")
        }
        val source = body.source()
        if (source.request(MAX_BODY_BYTES + 1)) {
            return failed(FailureKind.API_CHANGED, "Eldorado's response was larger than expected")
        }
        return when (val parsed = OfferParser.parse(source.readUtf8())) {
            is ParseResult.Page -> PageResult.Ok(parsed)
            is ParseResult.Invalid -> failed(FailureKind.API_CHANGED, "Eldorado's listing format changed: ${parsed.reason}")
        }
    }

    private fun failed(kind: FailureKind, detail: String, retryAfter: Long? = null) =
        PageResult.Failed(FetchResult.Failure(kind, detail, retryAfter))

    private fun describe(e: IOException) = when (e) {
        is SocketTimeoutException -> FetchResult.Failure(FailureKind.TIMEOUT, "Eldorado took too long to answer")
        is UnknownHostException -> FetchResult.Failure(FailureKind.NETWORK, "Could not find eldorado.gg. Check your connection")
        else -> FetchResult.Failure(FailureKind.NETWORK, "The connection to Eldorado failed")
    }

    companion object {
        const val ROBUX_GAME_ID = "70"
        const val PAGE_SIZE = 150
        const val MAX_BODY_BYTES = 5L * 1024 * 1024

        /** A first page shorter than this is taken as the whole list, not as a server-side page limit. */
        private const val SMALLEST_FULL_PAGE = 20
        private val retryable = setOf(FailureKind.SERVER, FailureKind.TIMEOUT, FailureKind.NETWORK)

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
