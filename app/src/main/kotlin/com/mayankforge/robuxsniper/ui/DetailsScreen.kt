package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.R
import com.mayankforge.robuxsniper.core.DealDetector
import com.mayankforge.robuxsniper.core.ListingUrls
import com.mayankforge.robuxsniper.core.PriceCalculator
import com.mayankforge.robuxsniper.core.Verdict
import com.mayankforge.robuxsniper.core.formatDelivery
import com.mayankforge.robuxsniper.core.formatDeliveryMethod
import com.mayankforge.robuxsniper.data.AppSettings
import com.mayankforge.robuxsniper.data.ListingEntity
import com.mayankforge.robuxsniper.data.PricePoint
import com.mayankforge.robuxsniper.formatAgo
import com.mayankforge.robuxsniper.formatEstimate
import com.mayankforge.robuxsniper.formatMoney
import com.mayankforge.robuxsniper.formatQuantity
import com.mayankforge.robuxsniper.formatTime
import com.mayankforge.robuxsniper.formatUnitPrice
import com.mayankforge.robuxsniper.parseQuantity

@Composable
fun DetailsScreen(
    listing: ListingEntity?,
    loaded: Boolean,
    points: List<PricePoint>,
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow()
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), "Back") }
            Text("Listing details", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge)
        }
        if (listing == null) {
            if (loaded) EmptyState("Listing no longer stored", "It disappeared from Eldorado more than 30 days ago.")
            return@Column
        }
        val offer = listing.toOffer()
        val verdict = DealDetector.verdict(offer, settings.rules)
        Text(
            formatUnitPrice(listing.price, listing.currency), Modifier.padding(top = 12.dp), style = figures(36, FontWeight.SemiBold),
            color = if (verdict == Verdict.QUALIFIES && listing.active) Palette.Signal else Palette.Text,
        )
        Text(
            distanceText(listing.price, settings.maxPrice), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val explanation = if (!listing.active) "This listing was gone at the last check. It may be sold out or removed." else verdictText(verdict, settings)
        Notice(if (listing.active) NoticeTone.INFO else NoticeTone.WARNING, if (!listing.active) "No longer listed" else if (verdict == Verdict.QUALIFIES) "Matches your target" else "Not a deal", explanation, Modifier.padding(top = 14.dp))

        if (offer.needsLogin) {
            Notice(
                NoticeTone.ERROR, "The seller wants your Roblox login",
                "Never share your password or 2FA code. Whoever has them can take over your account.", Modifier.padding(top = 10.dp),
            )
        }
        if (offer.isGamePass) {
            Notice(
                NoticeTone.WARNING, "You may receive 30% less",
                "Roblox keeps 30% of game pass sales and many sellers do not make up for it. In that case you pay " +
                    "${formatEstimate(PriceCalculator.pricePerReceivedRobux(listing.price), listing.currency)} " +
                    "for each Robux you receive. Check the seller's notes below.",
                Modifier.padding(top = 10.dp),
            )
        }

        val trusted = listing.url?.takeIf(ListingUrls::isTrusted)
        Button(
            { onOpenUrl(trusted ?: ListingUrls.MARKET_URL) }, Modifier.fillMaxWidth().padding(top = 14.dp).height(52.dp), shape = RoundedCornerShape(6.dp),
        ) { Text(if (trusted != null) "Open on Eldorado" else "Open Robux listings on Eldorado") }

        SectionTitle("What you would pay")
        var amount by rememberSaveable(listing.id) { mutableStateOf(settings.orderQuantity.toString()) }
        val quantity = parseQuantity(amount)?.takeIf { it > 0 }
        OutlinedTextField(
            amount, { amount = it.take(12) }, Modifier.fillMaxWidth(), singleLine = true, textStyle = figures(17),
            label = { Text("Robux to buy") }, isError = quantity == null,
            supportingText = if (quantity == null) ({ Text("Enter a whole number above 0") }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        val estimate = quantity?.let { PriceCalculator.estimate(offer, it, settings.fee) }
        if (estimate != null) {
            if (estimate.quantity != quantity) {
                Text(
                    "Adjusted to ${formatQuantity(estimate.quantity)}, the ${if (estimate.quantity > quantity) "seller's minimum" else "stock available"}.",
                    Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Palette.Amber,
                )
            }
            LedgerRow("Advertised price", formatMoney(estimate.advertisedTotal, listing.currency))
            LedgerRow(if (settings.payWithBalance) "Payment fee (balance)" else "Payment fee", estimate.fee?.let { formatMoney(it, listing.currency) } ?: "Unknown")
            LedgerRow("Estimated final price", estimate.finalTotal?.let { formatMoney(it, listing.currency) } ?: "Unknown")
            LedgerRow("Final price per Robux", estimate.finalPricePerRobux?.let { formatEstimate(it, listing.currency) } ?: "Unknown")
            Text(
                "The estimate uses the payment fee from your settings. Eldorado's checkout shows the real total.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (quantity != null) {
            Text("This listing cannot be bought: its stock is below the seller's minimum order.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }

        SectionTitle("Listing")
        LedgerRow("Seller", listing.seller ?: "Not stated")
        LedgerRow(
            "Seller reviews",
            if (listing.ratingPercent != null && listing.ratingCount != null) "${listing.ratingPercent.toPlainString()}% of ${formatQuantity(listing.ratingCount)}" else "Not stated",
        )
        LedgerRow("Verified seller", when (listing.sellerVerified) { true -> "Yes"; false -> "No"; null -> "Not stated" })
        LedgerRow("Robux available", formatQuantity(listing.available))
        LedgerRow("Minimum order", formatQuantity(listing.minQuantity))
        LedgerRow("Delivery method", formatDeliveryMethod(listing.deliveryMethod))
        LedgerRow("Delivery time", formatDelivery(listing.delivery))
        listing.discountedPrice?.let { LedgerRow("Discounted price reported", formatUnitPrice(it, listing.currency)) }
        listing.volumeDiscounts.forEach {
            LedgerRow("Volume discount", "${it.percent.stripTrailingZeros().toPlainString()}% from ${formatQuantity(it.quantity)}")
        }
        if (listing.volumeDiscounts.isNotEmpty()) {
            Text("Volume discounts are not included in the estimate.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LedgerRow("First seen", formatTime(listing.firstSeenAt))
        LedgerRow("Last seen", formatAgo(listing.lastSeenAt, now))

        SectionTitle("Seller's notes")
        Text(listing.notes ?: "The seller added no notes.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionTitle("Price of this listing")
        if (points.isNotEmpty()) {
            val end = if (listing.active) maxOf(now / 60_000 * 60_000, listing.lastSeenAt) else listing.lastSeenAt
            val start = minOf(points.first().at, end - 3_600_000)
            PriceChart(
                points.map { ChartPoint(it.at, it.price) }, settings.maxPrice, start, end,
                "Price of this listing over time. ${points.size} recorded prices, listed below.", Modifier.padding(top = 4.dp),
            )
            Column(Modifier.padding(top = 12.dp, bottom = 28.dp)) {
                points.asReversed().take(50).forEach { LedgerRow(formatTime(it.at), formatUnitPrice(it.price, listing.currency)) }
            }
        }
    }
}

private fun verdictText(verdict: Verdict, settings: AppSettings) = when (verdict) {
    Verdict.QUALIFIES ->
        if (settings.includeFee) "The estimated final price per Robux, with the payment fee, is at or below your target."
        else "The advertised price is at or below your target. The payment fee comes on top."
    Verdict.TOO_EXPENSIVE -> if (settings.includeFee) "With the payment fee, it costs more than your target." else "It costs more than your target."
    Verdict.NOT_BUYABLE -> "The stock is empty or below the seller's minimum order."
    Verdict.NEEDS_LOGIN -> "Listings that need your Roblox login are left out. You can change this in Settings."
    Verdict.BELOW_MIN_QUANTITY -> "Its stock is below your minimum of ${formatQuantity(settings.minQuantity)} Robux, or is not stated."
    Verdict.FEE_UNKNOWN -> "Your target includes the payment fee, and that fee cannot be worked out for this listing."
    Verdict.WRONG_CURRENCY -> "Its price is not in euro, so it cannot be compared with your target."
}
