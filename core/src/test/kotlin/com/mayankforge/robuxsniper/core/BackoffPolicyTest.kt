package com.mayankforge.robuxsniper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackoffPolicyTest {
    private val none = BackoffPolicy(jitter = { 0.0 })
    private fun delay(failures: Int, kind: FailureKind = FailureKind.SERVER, retryAfter: Long? = null, interval: Long = 60) =
        none.delaySeconds(interval, failures, kind, retryAfter)

    @Test fun `doubles after each failure`() = assertEquals(listOf(60L, 120L, 240L, 480L), (1..4).map { delay(it) })
    @Test fun `is capped`() = assertEquals(BackoffPolicy.MAX_SECONDS, delay(50))
    @Test fun `rate limit starts slower than an ordinary error`() = assertTrue(delay(1, FailureKind.RATE_LIMITED, interval = 30) >= 120)
    @Test fun `server supplied wait is always respected`() {
        assertEquals(900L, delay(1, FailureKind.RATE_LIMITED, retryAfter = 900))
        assertEquals(7200L, delay(1, FailureKind.RATE_LIMITED, retryAfter = 7200))
    }
    @Test fun `a refusal waits at least fifteen minutes`() = assertTrue(delay(1, FailureKind.BLOCKED) >= 900)
    @Test fun `never faster than the chosen interval`() = assertEquals(3600L, delay(1, interval = 3600))
    @Test fun `jitter only ever adds time`() =
        assertEquals(66L, BackoffPolicy(jitter = { 1.0 }).delaySeconds(60, 1, FailureKind.SERVER, null))
}
