package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.R
import com.mayankforge.robuxsniper.core.Change
import com.mayankforge.robuxsniper.core.Verdict
import com.mayankforge.robuxsniper.core.formatDelivery
import com.mayankforge.robuxsniper.core.formatDeliveryMethod
import com.mayankforge.robuxsniper.formatEstimate
import com.mayankforge.robuxsniper.formatQuantity
import com.mayankforge.robuxsniper.formatUnitPrice
import kotlinx.coroutines.delay

/** Current time, refreshed every second for "12 s ago" texts. */
@Composable
fun rememberNow(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        value = System.currentTimeMillis()
        delay(1_000)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 24.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

/** A label on the left with its value on the right, like a line in a ledger. */
@Composable
fun LedgerRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    actionLabel: String? = null,
) {
    Column(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClickLabel = actionLabel, onClick = onClick) else Modifier)
                .heightIn(min = 48.dp)
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text(value, style = figures(15), color = valueColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false))
                if (onClick != null && actionLabel != null) {
                    Text(
                        actionLabel, Modifier.padding(start = 12.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

enum class NoticeTone { INFO, WARNING, ERROR }

@Composable
fun Notice(tone: NoticeTone, title: String, text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val color = when (tone) {
        NoticeTone.INFO -> Palette.Muted
        NoticeTone.WARNING -> Palette.Amber
        NoticeTone.ERROR -> Palette.Red
    }
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(6.dp),
        color = Palette.Navy,
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = if (action == null) 12.dp else 2.dp)) {
            Icon(
                painterResource(if (tone == NoticeTone.INFO) R.drawable.ic_info else R.drawable.ic_warning),
                contentDescription = null, tint = color, modifier = Modifier.padding(top = 1.dp).size(20.dp),
            )
            Column(Modifier.padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (action != null) {
                    TextButton(onClick = onAction, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(action) }
                }
            }
        }
    }
}

@Composable
fun EmptyState(title: String, text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.ic_dashboard), null, Modifier.size(36.dp), tint = Palette.Line)
        Text(title, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            text, Modifier.padding(top = 4.dp, bottom = 14.dp).widthIn(max = 320.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        action()
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.background(Palette.Navy, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
    }
}

/** One listing in the order book. */
@Composable
fun ListingRow(item: ListingItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val listing = item.listing
    Column(modifier.fillMaxWidth().clickable(onClickLabel = "Show listing", onClick = onClick)) {
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.padding(end = 12.dp).size(width = 3.dp, height = 44.dp)
                    .background(if (item.qualifies) Palette.Signal else Palette.Line, RoundedCornerShape(2.dp)),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    listing.seller ?: "Seller not stated", style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${formatQuantity(listing.available)} in stock, min ${formatQuantity(listing.minQuantity)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${formatDeliveryMethod(listing.deliveryMethod)}, ${formatDelivery(listing.delivery)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.verdict == Verdict.NEEDS_LOGIN) Palette.Amber else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
                Text(
                    formatUnitPrice(listing.price, listing.currency), style = figures(17, FontWeight.SemiBold),
                    color = if (item.qualifies) Palette.Signal else Palette.Text,
                )
                Text(
                    item.estimate?.finalPricePerRobux?.let { "${formatEstimate(it, listing.currency)} with fee" } ?: "Fee unknown",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                changeText(item)?.let { (text, color) -> Text(text, style = MaterialTheme.typography.labelSmall, color = color) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private fun changeText(item: ListingItem): Pair<String, Color>? {
    val l = item.listing
    val previous = l.previousPrice ?: return null
    return when (l.lastChange) {
        Change.PRICE_DROP -> "Down from ${formatUnitPrice(previous, l.currency)}" to Palette.Signal
        Change.PRICE_RISE -> "Up from ${formatUnitPrice(previous, l.currency)}" to Palette.Amber
        else -> null
    }
}
