package com.mayankforge.robuxsniper

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Date
import java.util.Locale

private val symbols = DecimalFormatSymbols(Locale.US)

fun currencySymbol(code: String) = when (code) {
    "EUR" -> "€"
    "USD" -> "$"
    else -> "$code "
}

/** Shows five decimals, and up to eight when needed so a price just above the target never looks equal to it. */
fun formatUnitPrice(price: BigDecimal, currency: String = "EUR"): String {
    val decimals = price.stripTrailingZeros().scale().coerceIn(5, 8)
    return currencySymbol(currency) + price.setScale(decimals, RoundingMode.HALF_UP).toPlainString()
}

/** Estimates are rounded up to five decimals. More digits would suggest precision they do not have. */
fun formatEstimate(price: BigDecimal, currency: String = "EUR"): String =
    currencySymbol(currency) + price.setScale(5, RoundingMode.CEILING).toPlainString()

fun formatMoney(amount: BigDecimal, currency: String = "EUR"): String =
    currencySymbol(currency) + DecimalFormat("#,##0.00", symbols).format(amount)

fun formatQuantity(quantity: Long?): String = quantity?.let { DecimalFormat("#,##0", symbols).format(it) } ?: "Not stated"

fun formatTime(at: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.UK).format(Date(at))

fun formatDuration(seconds: Long): String = when {
    seconds < 60 -> "$seconds s"
    seconds < 3_600 -> if (seconds % 60 == 0L) "${seconds / 60} min" else "${seconds / 60} min ${seconds % 60} s"
    seconds < 86_400 -> if (seconds % 3_600 < 60) "${seconds / 3_600} h" else "${seconds / 3_600} h ${seconds % 3_600 / 60} min"
    else -> "${seconds / 86_400} d"
}

fun formatAgo(at: Long, now: Long): String {
    val seconds = ((now - at) / 1_000).coerceAtLeast(0)
    return when {
        at <= 0 -> "Never"
        seconds < 5 -> "Just now"
        seconds < 60 -> "$seconds s ago"
        seconds < 3_600 -> "${seconds / 60} min ago"
        seconds < 86_400 -> "${seconds / 3_600} h ago"
        else -> "${seconds / 86_400} d ago"
    }
}

/** Accepts "0.0025" and "0,0025". Null when the text is not a plain positive number or zero. */
fun parseDecimal(text: String): BigDecimal? =
    text.trim().replace(',', '.').takeIf { Regex("\\d{1,9}(\\.\\d{0,10})?").matches(it) }?.toBigDecimalOrNull()

fun parseQuantity(text: String): Long? =
    text.trim().filterNot { it == ',' || it == '.' || it == ' ' }.takeIf { it.isNotEmpty() && it.length <= 12 && it.all(Char::isDigit) }?.toLong()
