package com.mayankforge.robuxsniper.core

import java.math.BigDecimal

fun bd(value: String): BigDecimal = BigDecimal(value)

fun offer(
    id: String = "offer-1",
    price: String = "0.00250",
    currency: String = "EUR",
    usd: String? = null,
    available: Long? = 10_000,
    min: Long? = 100,
    usdRate: String? = null,
    method: String? = "GamePass",
) = Offer(
    id = id,
    seller = "seller",
    pricePerRobux = bd(price),
    discountedPricePerRobux = null,
    currency = currency,
    pricePerRobuxUsd = usd?.let(::bd),
    availableQuantity = available,
    minQuantity = min,
    deliveryTime = "Minute20",
    usdRate = usdRate?.let(::bd),
    deliveryMethod = method,
    url = "https://www.eldorado.gg/buy-robux/og/$id",
)

/** One entry shaped like Eldorado's public offers response. */
fun entryJson(
    id: String = "offer-1",
    price: String = "0.00455",
    currency: String = "EUR",
    unit: String? = "Unit1",
    extra: String = "",
) = """{"offer":{"id":"$id","pricePerUnit":{"amount":$price,"currency":"$currency"},
"pricePerUnitInUSD":{"amount":0.0053,"currency":"USD"},"quantity":25000,"minQuantity":1000,
"guaranteedDeliveryTime":"Minute20","gameSeoAlias":"buy-robux"
${unit?.let { ""","unitSystem":"$it"""" } ?: ""}$extra},"user":{"username":"TopSeller"}}"""

fun pageJson(vararg entries: String) = """{"results":[${entries.joinToString(",")}]}"""

fun pageOf(range: IntRange) = pageJson(*range.map { entryJson(id = "o$it") }.toTypedArray())
