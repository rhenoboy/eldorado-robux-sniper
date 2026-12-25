package com.mayankforge.robuxsniper.core

import java.math.BigDecimal

data class DealRules(
    val maxPrice: BigDecimal,
    val currency: String = "EUR",
    val minQuantity: Long = 0,
    /** Compare the estimated final price, including the payment fee, instead of the advertised price. */
    val includeFee: Boolean = false,
    val fee: PaymentFee = PaymentFee.NONE,
    val orderQuantity: Long = 1000,
    /** Also accept listings where the seller wants the buyer's Roblox login. */
    val allowLogin: Boolean = false,
)

enum class Verdict {
    QUALIFIES, WRONG_CURRENCY, NOT_BUYABLE, NEEDS_LOGIN, BELOW_MIN_QUANTITY, FEE_UNKNOWN, TOO_EXPENSIVE;

    /** The listing passes every filter, so only its price decides whether it is a deal. */
    val passesFilters get() = this == QUALIFIES || this == TOO_EXPENSIVE
}

enum class Change { NEW, PRICE_DROP, PRICE_RISE, UNCHANGED }
enum class AlertKind { NEW_DEAL, PRICE_DROP }

/** What was stored about a listing before this scan. [alertedPrice] is the lowest price already alerted. */
data class KnownListing(val id: String, val price: BigDecimal, val alertedPrice: BigDecimal?)

data class EvaluatedOffer(
    val offer: Offer,
    val verdict: Verdict,
    val change: Change,
    val previousPrice: BigDecimal?,
    val alert: AlertKind?,
) {
    val qualifies get() = verdict == Verdict.QUALIFIES
}

object DealDetector {
    fun verdict(offer: Offer, rules: DealRules): Verdict {
        if (offer.currency != rules.currency) return Verdict.WRONG_CURRENCY
        if (!PriceCalculator.isBuyable(offer)) return Verdict.NOT_BUYABLE
        if (offer.needsLogin && !rules.allowLogin) return Verdict.NEEDS_LOGIN
        if (rules.minQuantity > 0 && (offer.availableQuantity ?: 0) < rules.minQuantity) return Verdict.BELOW_MIN_QUANTITY
        val price = if (rules.includeFee) {
            PriceCalculator.estimate(offer, rules.orderQuantity, rules.fee)?.finalPricePerRobux ?: return Verdict.FEE_UNKNOWN
        } else {
            offer.pricePerRobux
        }
        return if (price <= rules.maxPrice) Verdict.QUALIFIES else Verdict.TOO_EXPENSIVE
    }

    /** Evaluates one scan, cheapest first. A listing alerts once, and again only when it gets cheaper. */
    fun evaluate(offers: List<Offer>, known: Map<String, KnownListing>, rules: DealRules): List<EvaluatedOffer> =
        offers.sortedBy { it.pricePerRobux }.distinctBy { it.id }.map { offer ->
            val before = known[offer.id]
            val change = when {
                before == null -> Change.NEW
                offer.pricePerRobux < before.price -> Change.PRICE_DROP
                offer.pricePerRobux > before.price -> Change.PRICE_RISE
                else -> Change.UNCHANGED
            }
            val verdict = verdict(offer, rules)
            val alreadyAlerted = before?.alertedPrice?.let { offer.pricePerRobux >= it } ?: false
            EvaluatedOffer(
                offer = offer,
                verdict = verdict,
                change = change,
                previousPrice = before?.price,
                alert = when {
                    verdict != Verdict.QUALIFIES || alreadyAlerted -> null
                    change == Change.PRICE_DROP -> AlertKind.PRICE_DROP
                    else -> AlertKind.NEW_DEAL
                },
            )
        }
}
