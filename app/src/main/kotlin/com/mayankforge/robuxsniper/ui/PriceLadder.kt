package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.formatUnitPrice
import java.math.BigDecimal

/** Places the cheapest listings on a price line around the target, so the distance to a deal is visible at a glance. */
@Composable
fun PriceLadder(prices: List<BigDecimal>, target: BigDecimal, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labels: TextStyle = figures(11).copy(color = Palette.Muted)
    val shown = prices.take(MAX_MARKS)
    val low = minOf(shown.firstOrNull() ?: target, target).toDouble()
    val high = maxOf(shown.lastOrNull() ?: target, target).toDouble()
    val pad = ((high - low) * 0.12).coerceAtLeast(target.toDouble() * 0.04)
    val from = low - pad
    val span = high + pad - from
    val below = prices.count { it <= target }
    val summary = "Price line: target ${formatUnitPrice(target)}, " +
        (prices.firstOrNull()?.let { "cheapest ${formatUnitPrice(it)}, " } ?: "") + "$below listings at or below target"
    Column(modifier.clearAndSetSemantics { contentDescription = summary }) {
        Canvas(Modifier.fillMaxWidth().height(74.dp)) {
            fun x(price: Double) = ((price - from) / span * size.width).toFloat()
            val railTop = 20.dp.toPx()
            val railHeight = 30.dp.toPx()
            val targetX = x(target.toDouble())
            val radius = CornerRadius(3.dp.toPx())
            drawRoundRect(Palette.Raised, Offset(0f, railTop), Size(size.width, railHeight), radius)
            drawRoundRect(Palette.SignalWash, Offset(0f, railTop), Size(targetX, railHeight), radius)
            val mark = 2.dp.toPx()
            shown.asReversed().forEach { price ->
                val hit = price <= target
                val cheapest = price == shown.first()
                val inset = if (cheapest) 0f else 8.dp.toPx()
                val width = if (cheapest) mark * 2 else mark
                drawRect(
                    color = if (hit) Palette.Signal else if (cheapest) Palette.Text else Palette.Muted.copy(alpha = 0.55f),
                    topLeft = Offset(x(price.toDouble()) - width / 2, railTop + inset),
                    size = Size(width, railHeight - inset * 2),
                )
            }
            drawLine(Palette.Signal, Offset(targetX, 15.dp.toPx()), Offset(targetX, railTop + railHeight + 5.dp.toPx()), 1.5.dp.toPx())

            val targetText = measurer.measure("Target ${formatUnitPrice(target)}", labels.copy(color = Palette.Signal))
            drawText(targetText, topLeft = Offset((targetX - targetText.size.width / 2).coerceIn(0f, (size.width - targetText.size.width).coerceAtLeast(0f)), 0f))
            val end = shown.lastOrNull()?.takeIf { it > target } ?: return@Canvas
            val endText = measurer.measure(formatUnitPrice(end), labels)
            drawText(endText, topLeft = Offset((x(end.toDouble()) - endText.size.width / 2).coerceIn(0f, size.width - endText.size.width), railTop + railHeight + 6.dp.toPx()))
            val start = shown.first()
            val startText = measurer.measure(formatUnitPrice(start), labels.copy(color = Palette.Text))
            val startX = (x(start.toDouble()) - startText.size.width / 2).coerceIn(0f, size.width - startText.size.width)
            val endLeft = x(end.toDouble()) - endText.size.width / 2
            if (start != end && startX + startText.size.width + 8.dp.toPx() < endLeft) {
                drawText(startText, topLeft = Offset(startX, railTop + railHeight + 6.dp.toPx()))
            }
        }
    }
}

private const val MAX_MARKS = 40
