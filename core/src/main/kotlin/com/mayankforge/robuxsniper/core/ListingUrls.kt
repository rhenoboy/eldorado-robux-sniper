package com.mayankforge.robuxsniper.core

import java.net.URI

object ListingUrls {
    const val MARKET_URL = "https://www.eldorado.gg/buy-robux/g/70-0-0"
    private val hosts = setOf("eldorado.gg", "www.eldorado.gg")
    private val safeSegment = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,99}")

    /** Listing page address, or null when the parts could not safely form one. */
    fun forOffer(seoAlias: String?, offerId: String): String? {
        val alias = seoAlias ?: return null
        if (!safeSegment.matches(alias) || !safeSegment.matches(offerId)) return null
        return "https://www.eldorado.gg/$alias/og/$offerId"
    }

    fun isTrusted(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host?.lowercase() in hosts &&
            uri.userInfo == null &&
            uri.port in setOf(-1, 443)
    }
}

private val deliveryCode = Regex("(Minute|Hour|Day)s?(\\d+)")

/** Eldorado reports codes such as "Minute20". Codes this app does not know are shown unchanged. */
fun formatDelivery(code: String?): String {
    if (code.isNullOrBlank()) return "Not stated"
    val (unit, count) = deliveryCode.matchEntire(code)?.destructured ?: return code
    return when (unit) {
        "Minute" -> "$count min"
        else -> "$count ${unit.lowercase()}${if (count == "1") "" else "s"}"
    }
}

/** Eldorado reports names such as "GamePass". Names this app does not know are split into words. */
fun formatDeliveryMethod(method: String?): String = when (method) {
    null -> "Not stated"
    "GamePass" -> "Game pass"
    "LoginMethod" -> "Login to your account"
    "InGameTrade" -> "In-game trade"
    "MailTrade" -> "In-game mail"
    else -> method.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ").lowercase().replaceFirstChar(Char::uppercase)
}
