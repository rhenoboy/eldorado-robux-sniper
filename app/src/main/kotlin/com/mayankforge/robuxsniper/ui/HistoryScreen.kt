package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.data.MarketPoint
import com.mayankforge.robuxsniper.formatTime
import com.mayankforge.robuxsniper.formatUnitPrice
import java.math.BigDecimal
import java.math.RoundingMode

enum class HistoryRange(val label: String, val hours: Long) { DAY("24 hours", 24), WEEK("7 days", 168), MONTH("30 days", 720) }

/** Only the scans where the cheapest price changed, newest first. */
fun priceChanges(points: List<MarketPoint>): List<MarketPoint> =
    points.filterIndexed { i, p -> i == 0 || p.lowestPrice.compareTo(points[i - 1].lowestPrice) != 0 }.asReversed()

@Composable
fun HistoryScreen(
    points: List<MarketPoint>?,
    range: HistoryRange,
    target: BigDecimal,
    onRange: (HistoryRange) -> Unit,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
) {
    val changes = remember(points) { priceChanges(points.orEmpty()) }
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        item(key = "header") {
            ScreenTitle("Price history")
            Text(
                "The cheapest Robux price found by each check.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryRange.entries.forEach { FilterChip(it == range, { onRange(it) }, { Text(it.label) }) }
            }
        }
        if (points == null) return@LazyColumn
        if (points.isEmpty()) {
            item(key = "empty") { EmptyState("No history for this period", "Every successful check adds a point here.") }
            return@LazyColumn
        }
        item(key = "chart") {
            val end = maxOf(points.last().at, now)
            val start = maxOf(end - range.hours * 3_600_000, points.first().at).coerceAtMost(end - 600_000)
            PriceChart(
                points.map { ChartPoint(it.at, it.lowestPrice) }, target, start, end,
                "Cheapest price over the last ${range.label}, from ${points.size} checks. Changes are listed below.",
                Modifier.padding(top = 8.dp), gapMs = GAP_MS,
            )
            Text(
                "Drag across the chart to read a price. Gaps mean no check succeeded.", Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SectionTitle("This period")
            val lowest = points.minBy { it.lowestPrice }
            LedgerRow("Lowest", formatUnitPrice(lowest.lowestPrice))
            LedgerRow("Average", formatUnitPrice(points.fold(BigDecimal.ZERO) { sum, p -> sum + p.lowestPrice }.divide(BigDecimal(points.size), 5, RoundingMode.HALF_UP)))
            LedgerRow("Highest", formatUnitPrice(points.maxOf { it.lowestPrice }))
            LedgerRow("Successful checks", points.size.toString())
            SectionTitle("Changes in the cheapest price")
        }
        items(changes.take(200), key = { it.at }) { LedgerRow(formatTime(it.at), formatUnitPrice(it.lowestPrice), valueColor = if (it.lowestPrice <= target) Palette.Signal else Palette.Text) }
    }
}

private const val GAP_MS = 65 * 60_000L
