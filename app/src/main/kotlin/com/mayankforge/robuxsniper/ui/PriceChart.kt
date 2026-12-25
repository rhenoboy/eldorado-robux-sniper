package com.mayankforge.robuxsniper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.mayankforge.robuxsniper.formatTime
import com.mayankforge.robuxsniper.formatUnitPrice
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class ChartPoint(val at: Long, val price: BigDecimal)

/** Keeps the lowest price of each time slice, so thinning a long series never hides a cheap moment. */
fun thin(points: List<ChartPoint>, max: Int = 300): List<ChartPoint> {
    if (points.size <= max) return points
    val start = points.first().at
    val slice = (points.last().at - start) / max + 1
    return points.groupBy { (it.at - start) / slice }.values.map { group -> group.minBy { it.price } }
}

/**
 * Step line of a price over time with the target as a dashed line. Touch and drag to read a value.
 * A break in the line longer than [gapMs] means no check succeeded in that period.
 */
@Composable
fun PriceChart(
    points: List<ChartPoint>,
    target: BigDecimal,
    from: Long,
    to: Long,
    description: String,
    modifier: Modifier = Modifier,
    gapMs: Long = Long.MAX_VALUE,
) {
    if (points.isEmpty()) return
    val shown = remember(points) { thin(points) }
    var selected by remember(points) { mutableStateOf<ChartPoint?>(null) }
    val measurer = rememberTextMeasurer()
    val label = figures(11).copy(color = Palette.Muted)
    val current = selected ?: shown.last()
    Column(modifier) {
        Text(formatUnitPrice(current.price), style = figures(24, androidx.compose.ui.text.font.FontWeight.SemiBold))
        Text(
            if (selected == null) "Latest, ${formatTime(current.at)}" else formatTime(current.at),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val range = (to - from).coerceAtLeast(1)
        Canvas(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .height(210.dp)
                .semantics { contentDescription = description }
                .pointerInput(shown, from, to) {
                    val left = LEFT.toPx()
                    fun nearest(x: Float): ChartPoint {
                        val at = from + ((x - left) / (size.width - left) * range).toLong()
                        return shown.minBy { abs(it.at - at) }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        selected = nearest(down.position.x)
                        horizontalDrag(down.id) { change ->
                            selected = nearest(change.position.x)
                            change.consume()
                        }
                    }
                },
        ) {
            val left = LEFT.toPx()
            val bottom = size.height - 22.dp.toPx()
            val top = 8.dp.toPx()
            val prices = shown.map { it.price.toDouble() } + target.toDouble()
            val spread = (prices.max() - prices.min()).coerceAtLeast(target.toDouble() * 0.05)
            val min = (prices.min() - spread * 0.1).coerceAtLeast(0.0)
            val max = prices.max() + spread * 0.1
            fun x(at: Long) = left + (at - from).toFloat() / range * (size.width - left)
            fun y(price: Double) = (bottom - (price - min) / (max - min) * (bottom - top)).toFloat()

            for (i in 0..3) {
                val price = min + (max - min) * i / 3
                drawLine(Palette.Line.copy(alpha = 0.6f), Offset(left, y(price)), Offset(size.width, y(price)), 1f)
                val text = measurer.measure(String.format(Locale.US, "%.5f", price), label)
                drawText(text, topLeft = Offset(0f, y(price) - text.size.height / 2))
            }
            val times = SimpleDateFormat(if (range <= DAY_MS * 1.5) "HH:mm" else "d MMM", Locale.UK)
            listOf(0f, 0.5f, 1f).forEach { part ->
                val text = measurer.measure(times.format(Date(from + (range * part.toDouble()).toLong())), label)
                val wanted = left + (size.width - left) * part - text.size.width * part
                drawText(text, topLeft = Offset(wanted, bottom + 6.dp.toPx()))
            }

            val targetY = y(target.toDouble())
            drawLine(
                Palette.Text.copy(alpha = 0.7f), Offset(left, targetY), Offset(size.width, targetY), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
            )

            val path = Path()
            shown.forEachIndexed { i, point ->
                val px = x(point.at)
                val py = y(point.price.toDouble())
                val before = shown.getOrNull(i - 1)
                if (before == null || point.at - before.at > gapMs) {
                    path.moveTo(px, py)
                    drawCircle(Palette.SignalDeep, 1.5.dp.toPx(), Offset(px, py))
                } else {
                    path.lineTo(px, y(before.price.toDouble()))
                    path.lineTo(px, py)
                }
            }
            if (to - shown.last().at in 1..gapMs) path.lineTo(x(to), y(shown.last().price.toDouble()))
            drawPath(path, Palette.SignalDeep, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            val targetText = measurer.measure("Target", label.copy(color = Palette.Text))
            val targetAt = Offset(left + 4.dp.toPx(), targetY - targetText.size.height - 2.dp.toPx())
            drawRect(Palette.Ink, targetAt, Size(targetText.size.width.toFloat(), targetText.size.height.toFloat()))
            drawText(targetText, topLeft = targetAt)

            selected?.let {
                drawLine(Palette.Muted, Offset(x(it.at), top), Offset(x(it.at), bottom), 1.dp.toPx())
                drawCircle(Palette.Ink, 7.dp.toPx(), Offset(x(it.at), y(it.price.toDouble())))
                drawCircle(Palette.SignalDeep, 5.dp.toPx(), Offset(x(it.at), y(it.price.toDouble())))
            }
        }
    }
}

private val LEFT = 58.dp
private const val DAY_MS = 86_400_000L
