package com.mayankforge.robuxsniper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DealDetectorTest {
    private val rules = DealRules(maxPrice = bd("0.00250"))
    private fun verdict(o: Offer, r: DealRules = rules) = DealDetector.verdict(o, r)
    private fun one(o: Offer, known: KnownListing? = null, r: DealRules = rules) =
        DealDetector.evaluate(listOf(o), listOfNotNull(known).associateBy { it.id }, r).single()

    @Test fun `price equal to target qualifies`() = assertEquals(Verdict.QUALIFIES, verdict(offer(price = "0.0025")))
    @Test fun `price below target qualifies`() = assertEquals(Verdict.QUALIFIES, verdict(offer(price = "0.00249")))
    @Test fun `price a hair above target does not qualify`() = assertEquals(Verdict.TOO_EXPENSIVE, verdict(offer(price = "0.0025000001")))
    @Test fun `other currencies are never compared with a euro target`() = assertEquals(Verdict.WRONG_CURRENCY, verdict(offer(price = "0.001", currency = "USD")))
    @Test fun `out of stock does not qualify`() = assertEquals(Verdict.NOT_BUYABLE, verdict(offer(available = 0)))
    @Test fun `stock below seller minimum does not qualify`() = assertEquals(Verdict.NOT_BUYABLE, verdict(offer(available = 50, min = 100)))

    @Test fun `minimum quantity filter`() {
        val r = rules.copy(minQuantity = 5000)
        assertEquals(Verdict.QUALIFIES, verdict(offer(available = 5000), r))
        assertEquals(Verdict.BELOW_MIN_QUANTITY, verdict(offer(available = 4999), r))
        assertEquals(Verdict.BELOW_MIN_QUANTITY, verdict(offer(available = null), r))
        assertEquals(Verdict.QUALIFIES, verdict(offer(available = null)))
    }

    @Test fun `listings that need your Roblox login are left out unless allowed`() {
        assertEquals(Verdict.NEEDS_LOGIN, verdict(offer(method = "LoginMethod")))
        assertEquals(Verdict.QUALIFIES, verdict(offer(method = "LoginMethod"), rules.copy(allowLogin = true)))
        assertEquals(Verdict.QUALIFIES, verdict(offer(method = null)))
    }

    @Test fun `fee inclusive target uses the estimated final price`() {
        val fee = PaymentFee(bd("8"), bd("0"))
        val r = rules.copy(includeFee = true, fee = fee, orderQuantity = 1000)
        assertEquals(Verdict.TOO_EXPENSIVE, verdict(offer(price = "0.0025"), r))
        assertEquals(Verdict.QUALIFIES, verdict(offer(price = "0.0023"), r))
        assertEquals(Verdict.FEE_UNKNOWN, verdict(offer(price = "0.0010"), r.copy(fee = PaymentFee(bd("8"), bd("0.30")))))
    }

    @Test fun `sorted cheapest first`() {
        val ids = DealDetector.evaluate(listOf(offer("a", "0.003"), offer("b", "0.001"), offer("c", "0.002")), emptyMap(), rules).map { it.offer.id }
        assertEquals(listOf("b", "c", "a"), ids)
    }

    @Test fun `duplicate listing keeps the cheapest copy only`() {
        val r = DealDetector.evaluate(listOf(offer("a", "0.003"), offer("a", "0.002")), emptyMap(), rules)
        assertEquals(bd("0.002"), r.single().offer.pricePerRobux)
    }

    @Test fun `new qualifying listing alerts once`() {
        val first = one(offer())
        assertEquals(Change.NEW, first.change)
        assertEquals(AlertKind.NEW_DEAL, first.alert)
        assertNull(one(offer(), KnownListing("offer-1", bd("0.0025"), alertedPrice = bd("0.0025"))).alert)
    }

    @Test fun `new expensive listing does not alert`() = assertNull(one(offer(price = "0.004")).alert)

    @Test fun `price drop into range alerts as price drop`() {
        val r = one(offer(price = "0.0024"), KnownListing("offer-1", bd("0.0030"), null))
        assertEquals(Change.PRICE_DROP, r.change)
        assertEquals(bd("0.0030"), r.previousPrice)
        assertEquals(AlertKind.PRICE_DROP, r.alert)
    }

    @Test fun `price drop that is still too expensive is recorded without alert`() {
        val r = one(offer(price = "0.0040"), KnownListing("offer-1", bd("0.0050"), null))
        assertEquals(Change.PRICE_DROP, r.change)
        assertNull(r.alert)
    }

    @Test fun `further drop alerts again`() =
        assertEquals(AlertKind.PRICE_DROP, one(offer(price = "0.0020"), KnownListing("offer-1", bd("0.0024"), bd("0.0024"))).alert)

    @Test fun `bouncing back to an already alerted price stays silent`() =
        assertNull(one(offer(price = "0.0024"), KnownListing("offer-1", bd("0.0030"), bd("0.0024"))).alert)

    @Test fun `raising the target alerts listings that now qualify`() {
        val known = KnownListing("offer-1", bd("0.0030"), null)
        assertEquals(AlertKind.NEW_DEAL, one(offer(price = "0.0030"), known, rules.copy(maxPrice = bd("0.0035"))).alert)
    }

    @Test fun `numerically equal prices with different scale are unchanged`() =
        assertEquals(Change.UNCHANGED, one(offer(price = "0.00250"), KnownListing("offer-1", bd("0.0025"), null)).change)
}
