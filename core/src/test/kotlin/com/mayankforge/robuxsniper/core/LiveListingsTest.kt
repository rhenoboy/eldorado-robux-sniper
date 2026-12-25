package com.mayankforge.robuxsniper.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** One real request to Eldorado. Runs only with LIVE_ELDORADO_TEST=1, to notice when the response changes. */
class LiveListingsTest {
    @Test fun `current listings can be read`() {
        assumeTrue(System.getenv("LIVE_ELDORADO_TEST") == "1")
        val result = runBlocking { EldoradoClient().fetchOffers() }
        println(if (result is FetchResult.Success) "offers=${result.offers.size} skipped=${result.skipped} complete=${result.complete}" else "$result")
        val offers = (result as FetchResult.Success).offers
        val rules = DealRules(maxPrice = java.math.BigDecimal("0.00250"), fee = PaymentFee.PUBLISHED)
        DealDetector.evaluate(offers, emptyMap(), rules).take(6).forEach {
            val fee = PriceCalculator.estimate(it.offer, 1_000, PaymentFee.PUBLISHED)
            println("${it.offer.pricePerRobux} ${it.offer.currency} ${it.verdict} ${it.offer.deliveryMethod} qty=${fee?.quantity} final=${fee?.finalTotal} ${it.offer.url}")
        }
        assertTrue(offers.all { it.currency == "EUR" && it.url != null && it.seller != null && it.usdRate != null })
    }
}
