package com.mayankforge.robuxsniper.core

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EldoradoClientTest {
    private val server = MockWebServer()
    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun client(maxPages: Int = 3) = EldoradoClient(
        http = OkHttpClient.Builder().readTimeout(400, TimeUnit.MILLISECONDS).build(),
        baseUrl = server.url("/"), maxPages = maxPages, pageDelayMs = 0, retryDelayMs = 0,
    )
    private fun fetch(maxPages: Int = 3) = runBlocking { client(maxPages).fetchOffers() }
    private fun ok(body: String) = MockResponse().setBody(body).setHeader("Content-Type", "application/json")
    private fun fail(r: FetchResult) = r as FetchResult.Failure

    @Test fun `requests the public Robux currency listing in euro`() {
        server.enqueue(ok(pageJson(entryJson())))
        assertEquals(1, (fetch() as FetchResult.Success).offers.size)
        val req = server.takeRequest()
        assertEquals("/api/predefinedOffers/augmentedGame/offers", req.requestUrl!!.encodedPath)
        assertEquals("70", req.requestUrl!!.queryParameter("gameId"))
        assertEquals("Currency", req.requestUrl!!.queryParameter("category"))
        assertEquals("1", req.requestUrl!!.queryParameter("pageIndex"))
        assertEquals("eldoradogg_currencyPreference=EUR", req.getHeader("Cookie"))
        assertTrue(req.getHeader("User-Agent")!!.startsWith("EldoradoRobuxSniper/"))
        assertEquals(null, req.getHeader("Authorization"))
    }

    @Test fun `follows pages until a shorter one and removes repeats`() {
        server.enqueue(ok(pageOf(1..50)))
        server.enqueue(ok(pageOf(46..60)))
        val r = fetch() as FetchResult.Success
        assertEquals(60, r.offers.size)
        assertTrue(r.complete)
        assertEquals(2, server.requestCount)
    }

    @Test fun `reports incomplete coverage at the page limit`() {
        server.enqueue(ok(pageOf(1..50)))
        server.enqueue(ok(pageOf(51..100)))
        val r = fetch(maxPages = 2) as FetchResult.Success
        assertEquals(100, r.offers.size)
        assertFalse(r.complete)
    }

    @Test fun `later page failure keeps earlier results and exposes the failure`() {
        server.enqueue(ok(pageOf(1..50)))
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30"))
        val r = fetch() as FetchResult.Success
        assertEquals(50, r.offers.size)
        assertFalse(r.complete)
        assertEquals(FailureKind.RATE_LIMITED, r.pageFailure!!.kind)
    }

    @Test fun `rate limit is not retried and carries the server wait`() {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "120"))
        val f = fail(fetch())
        assertEquals(FailureKind.RATE_LIMITED, f.kind)
        assertEquals(120L, f.retryAfterSeconds)
        assertEquals(1, server.requestCount)
    }

    @Test fun `refusal is reported and never retried`() {
        for (code in listOf(401, 403)) {
            server.enqueue(MockResponse().setResponseCode(code))
            assertEquals(FailureKind.BLOCKED, fail(fetch()).kind)
        }
        assertEquals(2, server.requestCount)
    }

    @Test fun `challenge page is a refusal not a deal list`() {
        server.enqueue(MockResponse().setBody("<html>Just a moment...</html>").setHeader("Content-Type", "text/html"))
        assertEquals(FailureKind.BLOCKED, fail(fetch()).kind)
    }

    @Test fun `challenge served as 503 is a refusal`() {
        server.enqueue(MockResponse().setResponseCode(503).setHeader("cf-mitigated", "challenge"))
        assertEquals(FailureKind.BLOCKED, fail(fetch()).kind)
        assertEquals(1, server.requestCount)
    }

    @Test fun `server error is retried once`() {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(ok(pageJson(entryJson())))
        assertTrue(fetch() is FetchResult.Success)
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(502))
        assertEquals(FailureKind.SERVER, fail(fetch()).kind)
        assertEquals(4, server.requestCount)
    }

    @Test fun `timeout is a network failure`() {
        repeat(2) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)) }
        assertEquals(FailureKind.TIMEOUT, fail(fetch()).kind)
    }

    @Test fun `removed endpoint is reported as an api change`() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(FailureKind.API_CHANGED, fail(fetch()).kind)
    }

    @Test fun `unexpected json is reported as an api change`() {
        server.enqueue(ok("""{"items":[]}"""))
        assertEquals(FailureKind.API_CHANGED, fail(fetch()).kind)
    }

    @Test fun `oversized body is rejected`() {
        server.enqueue(ok("x".repeat(EldoradoClient.MAX_BODY_BYTES.toInt() + 1)))
        assertEquals(FailureKind.API_CHANGED, fail(fetch()).kind)
    }

    @Test fun `redirect to another host is not followed`() {
        val other = MockWebServer().apply { start(); enqueue(MockResponse().setBody(pageJson(entryJson()))) }
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/x")))
        assertEquals(FailureKind.API_CHANGED, fail(fetch()).kind)
        assertEquals(0, other.requestCount)
        other.shutdown()
    }
}
