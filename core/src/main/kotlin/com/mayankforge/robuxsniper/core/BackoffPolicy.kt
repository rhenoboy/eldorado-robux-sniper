package com.mayankforge.robuxsniper.core

import kotlin.random.Random

/** Decides how long to wait after [failures] failed scans in a row. */
class BackoffPolicy(private val jitter: () -> Double = { Random.nextDouble() }) {
    fun delaySeconds(intervalSeconds: Long, failures: Int, kind: FailureKind, retryAfterSeconds: Long?): Long {
        val floor = when (kind) {
            FailureKind.RATE_LIMITED -> RATE_LIMIT_SECONDS
            FailureKind.BLOCKED -> BLOCKED_SECONDS
            else -> 0L
        }
        val base = maxOf(intervalSeconds, floor)
        val doubled = base shl (failures - 1).coerceIn(0, 10)
        val capped = doubled.coerceAtMost(maxOf(MAX_SECONDS, base))
        val withJitter = capped + (capped * 0.1 * jitter()).toLong()
        return maxOf(withJitter, retryAfterSeconds ?: 0L)
    }

    companion object {
        const val MAX_SECONDS = 1_800L
        const val RATE_LIMIT_SECONDS = 120L
        const val BLOCKED_SECONDS = 900L
    }
}
