package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.core.AlertKind
import com.mayankforge.robuxsniper.data.AlertEntity
import com.mayankforge.robuxsniper.formatTime
import com.mayankforge.robuxsniper.formatUnitPrice

@Composable
fun AlertsScreen(alerts: List<AlertEntity>, onOpenListing: (String) -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                ScreenTitle("Notification history")
                if (alerts.isNotEmpty()) TextButton({ confirming = true }) { Text("Clear") }
            }
        }
        if (alerts.isEmpty()) item(key = "empty") {
            EmptyState("No alerts yet", "New deals and price drops that reach your target are saved here, even when notifications are off.")
        }
        items(alerts, key = { it.key }) { alert ->
            Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Show listing") { onOpenListing(alert.listingId) }) {
                Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (alert.kind == AlertKind.NEW_DEAL) "New deal" else "Price drop", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${alert.seller ?: "Seller not stated"}, ${formatTime(alert.at)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!alert.notified && !alert.pending) {
                            Text("Saved without a notification", style = MaterialTheme.typography.labelSmall, color = Palette.Amber)
                        }
                    }
                    Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) {
                        Text(formatUnitPrice(alert.price), style = figures(17, FontWeight.SemiBold), color = Palette.Signal)
                        Text(
                            alert.previousPrice?.takeIf { alert.kind == AlertKind.PRICE_DROP }?.let { "was ${formatUnitPrice(it)}" } ?: "target ${formatUnitPrice(alert.target)}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Clear notification history?") },
            text = { Text("This removes all ${alerts.size} saved alerts. Listings you were already alerted about will not alert again at the same price.") },
            confirmButton = { TextButton({ confirming = false; onClear() }) { Text("Clear history") } },
            dismissButton = { TextButton({ confirming = false }) { Text("Keep") } },
        )
    }
}
