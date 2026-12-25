package com.mayankforge.robuxsniper.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

sealed interface ParseResult {
    data class Page(
        val offers: List<Offer>,
        val skipped: Int,
        val rawCount: Int,
        val totalPages: Int?,
    ) : ParseResult

    data class Invalid(val reason: String) : ParseResult
}

/**
 * Reads Eldorado's public offers response. The endpoint is undocumented, so only the id and the unit
 * price are required; anything else may be missing, and a listing that cannot be priced is skipped.
 */
object OfferParser {
    private val hundred = BigDecimal(100)
    private const val MAX_TEXT = 120
    private const val MAX_NOTES = 3_000
    private val blankLines = Regex("\\s*\\n\\s*\\n\\s*")

    fun parse(json: String): ParseResult {
        val root = try {
            Json.parseToJsonElement(json)
        } catch (_: SerializationException) {
            return ParseResult.Invalid("the response is not valid JSON")
        }
        val results = (root as? JsonObject)?.get("results") as? JsonArray
            ?: return ParseResult.Invalid("the response has no results list")
        val offers = results.mapNotNull(::readOffer)
        if (results.isNotEmpty() && offers.isEmpty()) {
            return ParseResult.Invalid("none of the ${results.size} listings could be read")
        }
        return ParseResult.Page(
            offers = offers,
            skipped = results.size - offers.size,
            rawCount = results.size,
            totalPages = root.long("totalPages")?.takeIf { it in 1..100_000 }?.toInt(),
        )
    }

    private fun readOffer(entry: JsonElement): Offer? {
        val offer = (entry as? JsonObject)?.get("offer") as? JsonObject ?: return null
        val id = offer.text("id") ?: return null
        // A price quoted per 1,000 (or any unknown unit) must never be read as a price per Robux.
        val unit = offer.text("unitSystem")
        if (unit != null && !unit.equals("Unit1", ignoreCase = true)) return null
        val price = offer.money("pricePerUnit") ?: return null
        val currency = price.second ?: return null
        val user = entry["user"] as? JsonObject
        val reputation = entry["userOrderInfo"] as? JsonObject
        return Offer(
            id = id,
            seller = user?.text("username"),
            pricePerRobux = price.first,
            discountedPricePerRobux = offer.money("pricePerUnitWithDiscount")
                ?.takeIf { it.second == currency && it.first < price.first }?.first,
            currency = currency,
            pricePerRobuxUsd = offer.money("pricePerUnitInUSD")?.takeIf { it.second == null || it.second == "USD" }?.first,
            availableQuantity = offer.long("quantity")?.takeIf { it >= 0 },
            minQuantity = offer.long("minQuantity")?.takeIf { it >= 0 },
            deliveryTime = offer.text("guaranteedDeliveryTime"),
            url = ListingUrls.forOffer(offer.text("gameSeoAlias"), id),
            usdRate = (offer["exchangeRate"] as? JsonObject)?.takeIf { it.text("currency") == currency }
                ?.decimal("exchangeRate")?.takeIf { it.signum() > 0 },
            deliveryMethod = offer.text("deliveryMethod"),
            volumeDiscounts = (offer["volumeDiscounts"] as? JsonArray).orEmpty().mapNotNull(::readDiscount),
            notes = offer.text("description", MAX_NOTES)?.replace(blankLines, "\n\n"),
            sellerVerified = (user?.get("isVerifiedSeller") as? JsonPrimitive)?.booleanOrNull,
            ratingCount = reputation?.long("ratingCount")?.takeIf { it > 0 },
            ratingPercent = reputation?.decimal("reviewScore")?.takeIf { it.signum() >= 0 && it <= hundred }
                ?.setScale(1, RoundingMode.HALF_UP),
        )
    }

    private fun readDiscount(entry: JsonElement): VolumeDiscount? {
        val discount = entry as? JsonObject ?: return null
        val quantity = discount.long("quantity")?.takeIf { it > 0 } ?: return null
        val percent = discount.decimal("percentage")?.takeIf { it.signum() > 0 && it < hundred } ?: return null
        return VolumeDiscount(quantity, percent)
    }

    private fun JsonObject.text(key: String, max: Int = MAX_TEXT): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.take(max)?.ifEmpty { null }

    private fun JsonObject.decimal(key: String): BigDecimal? =
        (get(key) as? JsonPrimitive)?.takeIf { !it.isString && it.content.length <= 40 }?.content?.toBigDecimalOrNull()
            ?.takeIf { it.scale() in -12..30 }

    private fun JsonObject.long(key: String): Long? = decimal(key)?.toLong()

    private fun JsonObject.money(key: String): Pair<BigDecimal, String?>? {
        val node = get(key) as? JsonObject ?: return null
        val amount = node.decimal("amount")?.takeIf { it.signum() > 0 } ?: return null
        return amount to node.text("currency")?.uppercase()
    }
}
