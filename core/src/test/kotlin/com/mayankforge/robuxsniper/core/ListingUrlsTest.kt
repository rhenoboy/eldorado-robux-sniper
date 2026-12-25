package com.mayankforge.robuxsniper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListingUrlsTest {
    @Test fun `only https eldorado hosts are trusted`() {
        assertTrue(ListingUrls.isTrusted("https://www.eldorado.gg/buy-robux/og/abc"))
        assertTrue(ListingUrls.isTrusted("https://eldorado.gg/"))
        listOf(
            "http://www.eldorado.gg/x", "https://eldorado.gg.evil.com/x", "https://evileldorado.gg/", "https://www.eldorado.gg@evil.com/",
            "https://user:pw@www.eldorado.gg/", "https://www.eldorado.gg:8443/", "javascript:alert(1)", "intent://x", "", "https://",
        ).forEach { assertFalse(it, ListingUrls.isTrusted(it)) }
    }

    @Test fun `delivery methods become readable`() {
        assertEquals("Game pass", formatDeliveryMethod("GamePass"))
        assertEquals("Login to your account", formatDeliveryMethod("LoginMethod"))
        assertEquals("In-game trade", formatDeliveryMethod("InGameTrade"))
        assertEquals("Some new way", formatDeliveryMethod("SomeNewWay"))
        assertEquals("Not stated", formatDeliveryMethod(null))
    }

    @Test fun `delivery codes become readable and unknown ones pass through`() {
        assertEquals("20 min", formatDelivery("Minute20"))
        assertEquals("1 hour", formatDelivery("Hour1"))
        assertEquals("2 hours", formatDelivery("Hour2"))
        assertEquals("3 days", formatDelivery("Day3"))
        assertEquals("Instant", formatDelivery("Instant"))
        assertEquals("Not stated", formatDelivery(null))
    }
}
