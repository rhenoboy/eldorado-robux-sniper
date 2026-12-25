package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.formatAgo
import com.mayankforge.robuxsniper.formatQuantity
import com.mayankforge.robuxsniper.formatUnitPrice

@Composable
fun DealsScreen(state: UiState, onOpenListing: (String) -> Unit, onCheckNow: () -> Unit, modifier: Modifier = Modifier) {
    var all by rememberSaveable { mutableStateOf(false) }
    val now by rememberNow()
    val deals = state.deals
    val shown = if (all) state.listings else deals
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        item(key = "header") {
            ScreenTitle("Live deals")
            Text(
                "Cheapest first, updated ${formatAgo(state.scan.lastSuccessAt, now).lowercase()}. " +
                    "Prices with fee are for ${formatQuantity(state.settings.orderQuantity)} Robux, or the seller's minimum.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!all, { all = false }, { Text("Deals (${deals.size})") })
                FilterChip(all, { all = true }, { Text("All listings (${state.listings.size})") })
            }
        }
        if (shown.isEmpty()) item(key = "empty") {
            if (state.listings.isEmpty()) {
                EmptyState("No listings loaded", "Check now to load the current Robux listings.") {
                    Button(onCheckNow, enabled = !state.scanning) { Text(if (state.scanning) "Checking" else "CHECK NOW") }
                }
            } else {
                val filter = if (state.settings.minQuantity > 0) " with at least ${formatQuantity(state.settings.minQuantity)} in stock" else ""
                EmptyState(
                    "No deals right now",
                    "Nothing$filter is at or below ${formatUnitPrice(state.settings.maxPrice)}. " +
                        "The cheapest listing is ${formatUnitPrice(state.listings.first().listing.price)}.",
                ) { Button({ all = true }) { Text("Show all listings") } }
            }
        }
        items(shown, key = { it.listing.id }) { item -> ListingRow(item, { onOpenListing(item.listing.id) }, Modifier.animateItem()) }
    }
}

@Composable
fun ScreenTitle(text: String) {
    Text(text, Modifier.padding(top = 18.dp, bottom = 4.dp), style = MaterialTheme.typography.headlineSmall)
}
