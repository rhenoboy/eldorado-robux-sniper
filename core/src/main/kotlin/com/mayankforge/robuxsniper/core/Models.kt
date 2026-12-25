package com.mayankforge.robuxsniper.core

import java.math.BigDecimal

/** A percentage off when buying at least [quantity] Robux. */
data class VolumeDiscount(val quantity: Long, val percent: BigDecimal)

/** One public Robux listing. Nullable fields were absent from the response and must be shown as unknown. */
data class Offer(
    val id: String,
    val seller: String?,
    /** Advertised price for one Robux, before any payment fee. */
    val pricePerRobux: BigDecimal,
    /** Discounted unit price if Eldorado reports one. Informational: its conditions are not documented. */
    val discountedPricePerRobux: BigDecimal?,
    val currency: String,
    val pricePerRobuxUsd: BigDecimal?,
    val availableQuantity: Long?,
    val minQuantity: Long?,
    val deliveryTime: String?,
    val url: String?,
    /** Units of [currency] per US dollar, as used by Eldorado for this listing. */
    val usdRate: BigDecimal? = null,
    val deliveryMethod: String? = null,
    val volumeDiscounts: List<VolumeDiscount> = emptyList(),
    /** The seller's own description, which holds conditions that are not in any other field. */
    val notes: String? = null,
    val sellerVerified: Boolean? = null,
    val ratingCount: Long? = null,
    val ratingPercent: BigDecimal? = null,
) {
    /** The seller asks for the buyer's Roblox login details. */
    val needsLogin get() = deliveryMethod == "LoginMethod"

    /** Paid out through a game pass sale, of which Roblox keeps a share. */
    val isGamePass get() = deliveryMethod == "GamePass"
}

/** Buyer payment fee, as published by Eldorado: a percentage plus a fixed amount in US dollars. */
data class PaymentFee(val percent: BigDecimal, val fixedUsd: BigDecimal) {
    companion object {
        val NONE = PaymentFee(BigDecimal.ZERO, BigDecimal.ZERO)

        /** https://support.eldorado.gg/en/articles/8409025-seller-fees */
        val PUBLISHED = PaymentFee(BigDecimal("8"), BigDecimal("0.30"))
    }
}

enum class FailureKind { OFFLINE, TIMEOUT, NETWORK, RATE_LIMITED, BLOCKED, SERVER, API_CHANGED }

sealed interface FetchResult {
    data class Success(
        val offers: List<Offer>,
        /** Entries that could not be read safely and were left out. */
        val skipped: Int,
        /** False when Eldorado has more listings than were read. */
        val complete: Boolean,
        /** Set when a later page failed; [offers] then holds the pages before it. */
        val pageFailure: Failure? = null,
    ) : FetchResult

    data class Failure(
        val kind: FailureKind,
        val detail: String,
        val retryAfterSeconds: Long? = null,
    ) : FetchResult
}
