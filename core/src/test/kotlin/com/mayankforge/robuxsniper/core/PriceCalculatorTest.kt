package com.mayankforge.robuxsniper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceCalculatorTest {
    private val card = PaymentFee(percent = bd("8"), fixedUsd = bd("0.30"))

    @Test fun `price per robux is total divided by quantity`() {
        assertEquals(0, PriceCalculator.pricePerRobux(bd("2.50"), 1000).compareTo(bd("0.0025")))
    }

    @Test fun `rounding never makes an offer look cheaper than it is`() {
        val threeThousandths = PriceCalculator.pricePerRobux(bd("1"), 3)
        assertTrue(threeThousandths * bd("3") >= bd("1"))
    }

    @Test fun `zero quantity is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { PriceCalculator.pricePerRobux(bd("1"), 0) }
    }

    @Test fun `card fee is percentage plus fixed amount converted at the listing rate`() {
        // 1000 x 0.0050 EUR = 5.00 EUR; 8% = 0.40; $0.30 at 0.0050/0.0060 = 0.25
        val e = PriceCalculator.estimate(offer(price = "0.0050", usd = "0.0060"), 1000, card)!!
        assertEquals(bd("5.00"), e.advertisedTotal)
        assertEquals(bd("0.65"), e.fee)
        assertEquals(bd("5.65"), e.finalTotal)
        assertEquals(0, e.finalPricePerRobux!!.compareTo(bd("0.00565")))
    }

    @Test fun `reported exchange rate is preferred for the fixed fee`() {
        // 5.00 + 0.40 + 0.30 x 0.96
        val e = PriceCalculator.estimate(offer(price = "0.0050", usd = "0.0060", usdRate = "0.96"), 1000, card)!!
        assertEquals(bd("0.69"), e.fee)
    }

    @Test fun `price per received Robux after the Roblox cut`() =
        assertEquals(0, PriceCalculator.pricePerReceivedRobux(bd("0.0035")).compareTo(bd("0.005")))

    @Test fun `no fee when paying with balance`() {
        val e = PriceCalculator.estimate(offer(price = "0.0025"), 1000, PaymentFee.NONE)!!
        assertEquals(bd("2.50"), e.finalTotal)
    }

    @Test fun `final price is unknown when the fixed fee cannot be converted`() {
        val e = PriceCalculator.estimate(offer(usd = null), 1000, card)!!
        assertEquals(bd("2.50"), e.advertisedTotal)
        assertNull(e.fee)
        assertNull(e.finalTotal)
        assertNull(e.finalPricePerRobux)
    }

    @Test fun `order size respects seller minimum and stock`() {
        val o = offer(available = 5000, min = 2000)
        assertEquals(2000L, PriceCalculator.estimate(o, 100, PaymentFee.NONE)!!.quantity)
        assertEquals(5000L, PriceCalculator.estimate(o, 9999, PaymentFee.NONE)!!.quantity)
        assertEquals(3000L, PriceCalculator.estimate(o, 3000, PaymentFee.NONE)!!.quantity)
    }

    @Test fun `no estimate when nothing can be bought`() {
        assertNull(PriceCalculator.estimate(offer(available = 0), 1000, PaymentFee.NONE))
        assertNull(PriceCalculator.estimate(offer(available = 500, min = 1000), 1000, PaymentFee.NONE))
    }
}
