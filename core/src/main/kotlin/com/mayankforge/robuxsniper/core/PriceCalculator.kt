package com.mayankforge.robuxsniper.core

import java.math.BigDecimal
import java.math.RoundingMode

/** Cost of buying [quantity] Robux. Fee and final values are null when the fee cannot be worked out reliably. */
data class Estimate(
    val quantity: Long,
    val advertisedTotal: BigDecimal,
    val fee: BigDecimal?,
    val finalTotal: BigDecimal?,
    val finalPricePerRobux: BigDecimal?,
)

object PriceCalculator {
    private const val UNIT_SCALE = 10
    private val hundred = BigDecimal(100)

    /** Rounds up, so rounding can never turn a price just above the target into a match. */
    fun pricePerRobux(total: BigDecimal, quantity: Long): BigDecimal {
        require(quantity > 0) { "Quantity must be positive" }
        return total.divide(BigDecimal(quantity), UNIT_SCALE, RoundingMode.CEILING)
    }

    fun isBuyable(offer: Offer): Boolean {
        val stock = offer.availableQuantity ?: return true
        return stock > 0 && stock >= (offer.minQuantity ?: 0)
    }

    /** Uses [desiredQuantity] moved into the range the seller allows. Null when the listing cannot be bought. */
    fun estimate(offer: Offer, desiredQuantity: Long, fee: PaymentFee): Estimate? {
        if (!isBuyable(offer)) return null
        val quantity = desiredQuantity
            .coerceAtLeast(maxOf(1L, offer.minQuantity ?: 1L))
            .coerceAtMost(offer.availableQuantity ?: Long.MAX_VALUE)
        val total = offer.pricePerRobux * BigDecimal(quantity)
        val exactFee = fixedFee(offer, fee)?.let { it + total * fee.percent.divide(hundred) }
        return Estimate(
            quantity = quantity,
            advertisedTotal = total.toCents(),
            fee = exactFee?.toCents(),
            finalTotal = exactFee?.let { (total + it).toCents() },
            finalPricePerRobux = exactFee?.let { pricePerRobux(total + it, quantity) },
        )
    }

    /**
     * Roblox keeps 30% of a game pass sale. This is the price of each Robux that arrives when the seller
     * does not make up for that share.
     */
    fun pricePerReceivedRobux(price: BigDecimal): BigDecimal = price.divide(GAME_PASS_SHARE, UNIT_SCALE, RoundingMode.CEILING)

    private val GAME_PASS_SHARE = BigDecimal("0.70")

    /** Converts the fixed dollar fee with Eldorado's own rate, or else the rate implied by the listing's two prices. */
    private fun fixedFee(offer: Offer, fee: PaymentFee): BigDecimal? = when {
        fee.fixedUsd.signum() == 0 -> BigDecimal.ZERO
        offer.currency == "USD" -> fee.fixedUsd
        offer.usdRate != null -> fee.fixedUsd * offer.usdRate
        else -> offer.pricePerRobuxUsd?.let {
            (fee.fixedUsd * offer.pricePerRobux).divide(it, UNIT_SCALE, RoundingMode.CEILING)
        }
    }

    private fun BigDecimal.toCents() = setScale(2, RoundingMode.HALF_UP)
}
