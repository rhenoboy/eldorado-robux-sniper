package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.core.FailureKind
import com.mayankforge.robuxsniper.formatAgo
import com.mayankforge.robuxsniper.formatDuration
import com.mayankforge.robuxsniper.formatEstimate
import com.mayankforge.robuxsniper.formatQuantity
import com.mayankforge.robuxsniper.formatUnitPrice
import com.mayankforge.robuxsniper.scan.PauseReason
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun DashboardScreen(
    state: UiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onCheckNow: () -> Unit,
    onOpenListing: (String) -> Unit,
    onOpenDeals: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow()
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Eldorado Robux Sniper", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            val (text, color) = when {
                !state.online && state.mode != ScannerMode.STOPPED -> "Offline" to Palette.Amber
                state.mode == ScannerMode.LIVE && state.scan.errorKind != null -> "Retrying" to Palette.Amber
                state.mode == ScannerMode.LIVE -> "Live" to Palette.Signal
                state.mode == ScannerMode.BACKGROUND -> "Background" to Palette.Amber
                else -> "Stopped" to Palette.Muted
            }
            StatusPill(text, color)
        }

        CheapestPanel(state, onOpenListing)

        if (state.mode == ScannerMode.STOPPED) {
            Button(onStart, Modifier.fillMaxWidth().padding(top = 16.dp).height(54.dp), shape = RoundedCornerShape(6.dp)) {
                Text("START SCANNING")
            }
        } else {
            OutlinedButton(
                onStop, Modifier.fillMaxWidth().padding(top = 16.dp).height(54.dp), shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, Palette.Red.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Red),
            ) { Text("STOP SCANNING") }
        }
        OutlinedButton(
            onCheckNow, Modifier.fillMaxWidth().padding(top = 10.dp).height(50.dp), enabled = !state.scanning,
            shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Text),
        ) {
            if (state.scanning) {
                CircularProgressIndicator(Modifier.padding(end = 10.dp).size(18.dp), strokeWidth = 2.dp)
                Text("Checking")
            } else {
                Text("CHECK NOW")
            }
        }

        Notices(state, now, onOpenBatterySettings, onOpenNotificationSettings)

        SectionTitle("Scanner")
        LedgerRow("Target price", formatUnitPrice(state.settings.maxPrice), onClick = onOpenSettings, actionLabel = "Change")
        LedgerRow(
            "Qualifying deals", state.deals.size.toString(),
            valueColor = if (state.deals.isEmpty()) Palette.Text else Palette.Signal,
            onClick = onOpenDeals, actionLabel = "View",
        )
        LedgerRow(
            "Listings monitored",
            if (state.scan.complete || state.listings.isEmpty()) formatQuantity(state.listings.size.toLong())
            else "First ${formatQuantity(state.scan.listings.toLong())}",
        )
        LedgerRow("Last successful scan", formatAgo(state.scan.lastSuccessAt, now))
        LedgerRow(
            "Scan interval",
            if (state.mode == ScannerMode.BACKGROUND) "About 15 min" else formatDuration(state.settings.intervalSeconds),
            onClick = onOpenSettings, actionLabel = "Change",
        )
        LedgerRow("Connection", if (state.online) "Online" else "Offline", valueColor = if (state.online) Palette.Text else Palette.Amber)
        Text(
            "Prices come from Eldorado's public listings. This app is not affiliated with Eldorado or Roblox, and it never buys anything for you.",
            Modifier.padding(vertical = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CheapestPanel(state: UiState, onOpenListing: (String) -> Unit) {
    val cheapest = state.cheapest
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Cheapest offer now", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (cheapest == null) {
                val filtered = state.listings.isNotEmpty()
                Text(if (filtered) "No listing passes your filters" else "No prices yet", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (filtered) "See all listings under Deals, or change the filters in Settings."
                    else "Start scanning or check now to load the current listings.", Modifier.padding(top = 2.dp, bottom = 14.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    formatUnitPrice(cheapest.listing.price), Modifier.padding(top = 2.dp), style = figures(38, FontWeight.SemiBold),
                    color = if (cheapest.qualifies) Palette.Signal else Palette.Text,
                )
                Text(
                    distanceText(cheapest.comparedPrice(state.settings), state.settings.maxPrice, state.settings.includeFee), Modifier.padding(bottom = 14.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PriceLadder(state.candidates.map { it.comparedPrice(state.settings) }, state.settings.maxPrice)
        }
    }
    val shape = RoundedCornerShape(10.dp)
    if (cheapest == null) Surface(Modifier.fillMaxWidth(), shape = shape, color = Palette.Navy, content = content)
    else Surface({ onOpenListing(cheapest.listing.id) }, Modifier.fillMaxWidth(), shape = shape, color = Palette.Navy, content = content)
}

fun distanceText(price: BigDecimal, target: BigDecimal, withFee: Boolean = false): String {
    val start = if (withFee) "per Robux. With the fee it is ${formatEstimate(price)}," else "per Robux,"
    val difference = price - target
    if (difference.signum() == 0) return "$start exactly at your target"
    val percent = (difference.abs() * BigDecimal(100)).divide(target, 1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    return "$start $percent% ${if (difference.signum() > 0) "above" else "below"} your target"
}

@Composable
private fun Notices(state: UiState, now: Long, onBattery: () -> Unit, onNotifications: () -> Unit) {
    val gap = Modifier.padding(top = 12.dp)
    val scan = state.scan
    if (scan.errorKind != null) {
        val wait = (scan.retryAt - now) / 1_000
        val next = when {
            state.blockedForGood -> "Scanning is stopped. This app does not work around refusals. You can try again later."
            state.mode == ScannerMode.LIVE && wait > 0 -> "Next try in ${formatDuration(wait)}."
            state.mode == ScannerMode.BACKGROUND -> "The next background check tries again."
            else -> "Check now to try again."
        }
        val stale = if (state.listings.isNotEmpty()) " Prices shown are from ${formatAgo(scan.lastSuccessAt, now).lowercase()}." else ""
        val title = when (scan.errorKind) {
            FailureKind.OFFLINE -> "You are offline"
            FailureKind.TIMEOUT, FailureKind.NETWORK -> "Connection problem"
            FailureKind.RATE_LIMITED -> "Eldorado asked us to slow down"
            FailureKind.BLOCKED -> "Eldorado refused access"
            FailureKind.SERVER -> "Eldorado has a problem"
            FailureKind.API_CHANGED -> "Eldorado's data could not be read"
        }
        val soft = scan.errorKind in setOf(FailureKind.OFFLINE, FailureKind.RATE_LIMITED, FailureKind.TIMEOUT, FailureKind.NETWORK)
        Notice(if (soft) NoticeTone.WARNING else NoticeTone.ERROR, title, "${scan.errorDetail.orEmpty()}. $next$stale", gap)
    }
    if (state.mode == ScannerMode.BACKGROUND) {
        val why = when (state.pause) {
            PauseReason.TIME_LIMIT -> "Android's daily limit for live scanning in the background was reached."
            PauseReason.NOT_ALLOWED -> "Android did not allow live scanning to start."
            null -> "Live scanning is not running."
        }
        Notice(NoticeTone.WARNING, "Live scanning is paused", "$why Checks continue about every 15 minutes, when Android allows them.", gap)
    }
    if (state.limits.backgroundRestricted && state.mode != ScannerMode.STOPPED) {
        Notice(
            NoticeTone.WARNING, "Background use is restricted", "Android stops scanning when you leave the app. Allow background use for this app to keep it running.",
            gap, "Open app settings", onNotifications,
        )
    } else if (state.limits.batterySaver && state.mode != ScannerMode.STOPPED) {
        Notice(NoticeTone.INFO, "Battery saver is on", "Android may delay checks while the screen is off.", gap)
    } else if (state.limits.batteryOptimized && state.mode != ScannerMode.STOPPED) {
        Notice(
            NoticeTone.INFO, "Android may delay checks", "Battery optimisation is on for this app. Turn it off for steadier scanning with the screen off.",
            gap, "Open battery settings", onBattery,
        )
    }
    // Not before the first start: that is when Android asks for permission.
    if (state.settings.notificationsEnabled && !state.canNotify && state.settings.termsAccepted) {
        Notice(
            NoticeTone.WARNING, "Notifications are blocked", "Deals are still saved under Alerts, but your phone will not tell you about them.",
            gap, "Allow notifications", onNotifications,
        )
    }
    if (scan.errorKind == null && !scan.complete) {
        Notice(
            NoticeTone.INFO, "Not every listing was read",
            "Eldorado has more listings than this app loads per check, so a cheaper one could be missing.", gap,
        )
    }
    if (scan.errorKind == null && scan.skipped > 0) {
        Notice(NoticeTone.INFO, "${scan.skipped} listings skipped", "Their price or unit could not be read reliably.", gap)
    }
}
