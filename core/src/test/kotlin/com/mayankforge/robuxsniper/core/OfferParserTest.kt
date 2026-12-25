package com.mayankforge.robuxsniper.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferParserTest {
    private fun page(json: String) = OfferParser.parse(json) as ParseResult.Page
    private fun invalid(json: String) = OfferParser.parse(json) as ParseResult.Invalid

    @Test fun `reads every displayed field`() {
        val o = page(pageJson(entryJson())).offers.single()
        assertEquals("offer-1", o.id)
        assertEquals("TopSeller", o.seller)
        assertEquals(bd("0.00455"), o.pricePerRobux)
        assertEquals("EUR", o.currency)
        assertEquals(bd("0.0053"), o.pricePerRobuxUsd)
        assertEquals(25_000L, o.availableQuantity)
        assertEquals(1_000L, o.minQuantity)
        assertEquals("Minute20", o.deliveryTime)
        assertEquals("https://www.eldorado.gg/buy-robux/og/offer-1", o.url)
    }

    @Test fun `reads seller reputation delivery method discounts and notes`() {
        val json = """{"results":[{"offer":{"id":"a","unitSystem":"Unit1","pricePerUnit":{"amount":0.00519,"currency":"EUR"},
            "deliveryMethod":"GamePass","description":"  30% tax not covered\n\n\nPending 5 days ","volumeDiscounts":[{"quantity":10000,"percentage":1}],
            "exchangeRate":{"currency":"EUR","exchangeRate":0.9617522}},
            "user":{"username":"s","isVerifiedSeller":true},"userOrderInfo":{"ratingCount":3821,"reviewScore":99.47657681235279}}]}"""
        val o = page(json).offers.single()
        assertEquals("GamePass", o.deliveryMethod)
        assertEquals("30% tax not covered\n\nPending 5 days", o.notes)
        assertEquals(listOf(VolumeDiscount(10_000, bd("1"))), o.volumeDiscounts)
        assertEquals(bd("0.9617522"), o.usdRate)
        assertEquals(true, o.sellerVerified)
        assertEquals(3821L, o.ratingCount)
        assertEquals(bd("99.5"), o.ratingPercent)
    }

    @Test fun `exchange rate for another currency is ignored`() {
        val json = """{"results":[{"offer":{"id":"a","pricePerUnit":{"amount":0.005,"currency":"EUR"},"exchangeRate":{"currency":"HUF","exchangeRate":390}}}]}"""
        assertNull(page(json).offers.single().usdRate)
    }

    @Test fun `optional fields missing stay unknown instead of invented`() {
        val o = page("""{"results":[{"offer":{"id":"a","pricePerUnit":{"amount":0.002,"currency":"EUR"}}}]}""").offers.single()
        assertNull(o.seller)
        assertNull(o.availableQuantity)
        assertNull(o.minQuantity)
        assertNull(o.deliveryTime)
        assertNull(o.url)
        assertNull(o.pricePerRobuxUsd)
    }

    @Test fun `price keeps exact decimal digits`() {
        assertEquals("0.0025000001", page(pageJson(entryJson(price = "0.0025000001"))).offers.single().pricePerRobux.toPlainString())
    }

    @Test fun `scientific notation price is understood`() {
        assertEquals(0, page(pageJson(entryJson(price = "2.5E-3"))).offers.single().pricePerRobux.compareTo(bd("0.0025")))
    }

    @Test fun `entries with zero negative or missing price are skipped and counted`() {
        val p = page(pageJson(entryJson(id = "ok"), entryJson(id = "z", price = "0"), entryJson(id = "n", price = "-1"), """{"offer":{"id":"x"}}"""))
        assertEquals(listOf("ok"), p.offers.map { it.id })
        assertEquals(3, p.skipped)
        assertEquals(4, p.rawCount)
    }

    @Test fun `price for an unknown unit is never treated as a per Robux price`() {
        val p = page(pageJson(entryJson(id = "ok"), entryJson(id = "k", unit = "Unit1000"), entryJson(id = "w", unit = "Weird")))
        assertEquals(listOf("ok"), p.offers.map { it.id })
        assertEquals(2, p.skipped)
    }

    @Test fun `unit missing is accepted as single unit`() {
        assertEquals(1, page(pageJson(entryJson(unit = null))).offers.size)
    }

    @Test fun `unsafe ids never become links`() {
        assertNull(page(pageJson(entryJson(id = "../../login?x="))).offers.single().url)
    }

    @Test fun `total pages is used only when present`() {
        assertNull(page(pageJson(entryJson())).totalPages)
        assertEquals(4, page("""{"totalPages":4,"results":[${entryJson()}]}""").totalPages)
    }

    @Test fun `empty results is a valid empty page`() = assertTrue(page("""{"results":[]}""").offers.isEmpty())

    @Test fun `html page is invalid`() = assertTrue(invalid("<html>Just a moment...</html>").reason.isNotBlank())

    @Test fun `missing results array is invalid`() = assertTrue(invalid("""{"data":[]}""").reason.contains("results"))

    @Test fun `all entries unreadable means the format changed`() {
        assertTrue(invalid("""{"results":[{"listing":{}},{"listing":{}}]}""").reason.isNotBlank())
    }
}
