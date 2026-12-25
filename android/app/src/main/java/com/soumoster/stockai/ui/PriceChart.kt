package com.soumoster.stockai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.soumoster.stockai.data.ChartRange
import com.soumoster.stockai.data.IndiaTime
import com.soumoster.stockai.data.PriceHistory
import com.soumoster.stockai.data.PricePoint
import com.soumoster.stockai.data.Quote
import com.soumoster.stockai.data.Stock
import java.time.Duration
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

private val ChartHeight = 200.dp

/** Price history with a choice of period. [load] returns null when Yahoo can't be reached. */
@Composable
fun PriceChart(stock: Stock, quote: Quote?, load: suspend (ChartRange) -> PriceHistory?) {
    var range by rememberSaveable { mutableStateOf(ChartRange.HALF_YEAR) }
    var history by remember { mutableStateOf<PriceHistory?>(null) }
    var shownRange by remember { mutableStateOf(range) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    // Today's chart grows with each new price; the longer ones hardly change.
    val newPrice = if (range == ChartRange.DAY) quote?.time else null
    LaunchedEffect(range, attempt, newPrice) {
        failed = false
        val loaded = load(range)
        if (loaded != null) {
            history = loaded
            shownRange = range
        } else if (shownRange != range || history == null) {
            history = null
            failed = true
        }
    }

    Column(Modifier.padding(top = 16.dp)) {
        val shown = remember(history, shownRange, quote) {
            history?.let { if (shownRange == ChartRange.DAY) it else withLatest(it, quote) }
        }
        when {
            shown != null -> Plot(stock, shown, shownRange)
            else -> Box(Modifier.fillMaxWidth().height(ChartHeight), Alignment.Center) {
                if (failed) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Couldn't load the chart.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { attempt++ }) { Text("Try again") }
                    }
                } else {
                    CircularProgressIndicator()
                }
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChartRange.entries.forEach {
                FilterChip(selected = range == it, onClick = { range = it }, label = { Text(it.label) })
            }
        }
    }
}

@Composable
private fun Plot(stock: Stock, history: PriceHistory, range: ChartRange) {
    val points = history.points
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val dot = MaterialTheme.colorScheme.onSurface
    val halo = MaterialTheme.colorScheme.background
    val start = startPrice(history, range)
    val line = if (points.last().price >= start) Gain else Loss
    var picked by remember(history) { mutableStateOf<Int?>(null) }
    val at = picked?.let(points::get)

    fun moment(i: Int) = points[i].time.let { if (range == ChartRange.DAY) clock(it) else fullDate(it) }
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val change = (at ?: points.last()).price / start - 1
        Text(
            if (at == null) "${signedPercent(change, 1)} ${range.period(history)}" else "${stock.money(at.price)}  ${signedPercent(change, 1)}",
            style = MaterialTheme.typography.titleSmall.tabular,
            color = changeColor(change),
        )
        Text(
            if (at == null) "Drag to read a price" else moment(picked!!),
            style = MaterialTheme.typography.bodySmall,
            color = muted,
        )
    }

    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = muted)
    val measurer = rememberTextMeasurer()
    val low = points.minOf { it.price }.let { if (range == ChartRange.DAY) minOf(it, start) else it }
    val high = points.maxOf { it.price }.let { if (range == ChartRange.DAY) maxOf(it, start) else it }
    val description = "Price chart, ${range.period(history)}: from ${stock.money(start)} to " +
        "${stock.money(points.last().price)}. Lowest ${stock.money(low)}, highest ${stock.money(high)}."
    Canvas(
        Modifier.fillMaxWidth().height(ChartHeight)
            .semantics { contentDescription = description }
            .pointerInput(history) {
                fun pick(x: Float) { picked = nearest(history, x / size.width) }
                detectHorizontalDragGestures(
                    onDragStart = { pick(it.x) },
                    onDragEnd = { picked = null },
                    onDragCancel = { picked = null },
                ) { change, _ ->
                    change.consume()
                    pick(change.position.x)
                }
            },
    ) {
        val (bottom, top, step) = priceScale(low, high)
        val labels = generateSequence(bottom) { it + step }.takeWhile { it <= top + step / 1e6 }
            .map { it to measurer.measure(axisLabel(it, step), labelStyle) }.toList()
        // Room for a label above the top line.
        val above = labels.maxOf { it.second.size.height } + 2.dp.toPx()
        val below = 2.dp.toPx()
        fun y(price: Double) = (above + (top - price) / (top - bottom) * (size.height - above - below)).toFloat()
        fun x(i: Int) = size.width * fraction(history, i)

        val path = Path()
        points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(i), y(p.price)) else path.lineTo(x(i), y(p.price)) }
        val area = Path().apply {
            addPath(path)
            lineTo(x(points.lastIndex), size.height)
            lineTo(x(0), size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(line.copy(alpha = 0.28f), Color.Transparent)))
        labels.forEach { (value) ->
            drawLine(grid, Offset(0f, y(value)), Offset(size.width, y(value)), 1.dp.toPx())
        }
        if (range == ChartRange.DAY) {
            // Yesterday's close: above it the stock is up today.
            drawLine(
                muted, Offset(0f, y(start)), Offset(size.width, y(start)), 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
            )
        }
        drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Over the line, so a label is never hidden behind it.
        labels.forEach { (value, label) ->
            val corner = Offset(0f, y(value) - label.size.height - 1.dp.toPx())
            drawRect(halo.copy(alpha = 0.6f), corner, Size(label.size.width.toFloat(), label.size.height.toFloat()))
            drawText(label, topLeft = corner)
        }
        picked?.let { i ->
            drawLine(muted, Offset(x(i), 0f), Offset(x(i), size.height), 1.dp.toPx())
            drawCircle(halo, 7.dp.toPx(), Offset(x(i), y(points[i].price)))
            drawCircle(dot, 5.dp.toPx(), Offset(x(i), y(points[i].price)))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(moment(0), style = MaterialTheme.typography.bodySmall, color = muted)
        Text(
            history.sessionEnd?.let(::clock) ?: moment(points.lastIndex),
            style = MaterialTheme.typography.bodySmall,
            color = muted,
        )
    }
}

/** [history] ending at the latest price: Yahoo adds a day's close to it hours late. */
internal fun withLatest(history: PriceHistory, quote: Quote?): PriceHistory {
    if (quote == null) return history
    val last = history.points.last()
    val lastDay = last.time.atZone(IndiaTime).toLocalDate()
    val point = PricePoint(quote.time, quote.price)
    return when {
        quote.day > lastDay -> history.copy(points = history.points + point)
        quote.day == lastDay -> history.copy(points = history.points.dropLast(1) + point)
        else -> history
    }
}

/** A day is measured from the close before it, a longer period from its own first price. */
internal fun startPrice(history: PriceHistory, range: ChartRange): Double =
    history.previousClose?.takeIf { range == ChartRange.DAY } ?: history.points.first().price

/** "today" is wrong at a weekend, when the last session was Friday. */
private fun ChartRange.period(history: PriceHistory): String =
    if (this == ChartRange.DAY) "on ${date(history.points.last().time)}" else period

/** How far along the chart a point sits, 0–1. A day under way leaves room for the rest of it. */
internal fun fraction(history: PriceHistory, i: Int): Float {
    val points = history.points
    val end = history.sessionEnd ?: return if (points.size < 2) 1f else i.toFloat() / points.lastIndex
    val first = points.first().time
    val whole = Duration.between(first, end).seconds.coerceAtLeast(1)
    return (Duration.between(first, points[i].time).seconds.toFloat() / whole).coerceIn(0f, 1f)
}

internal fun nearest(history: PriceHistory, x: Float): Int =
    history.points.indices.minBy { abs(fraction(history, it) - x) }

/** Bottom, top and gridline step in round numbers, for two to six lines. */
internal fun priceScale(low: Double, high: Double): Triple<Double, Double, Double> {
    // A price that never moved gets a line through the middle.
    if (high <= low) return priceScale(low * 0.99, low * 1.01)
    val magnitude = 10.0.pow(floor(log10((high - low) / 4)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).map { it * magnitude }.first { it >= (high - low) / 4 * 0.999 }
    return Triple(floor(low / step + 1e-9) * step, ceil(high / step - 1e-9) * step, step)
}

/** Only as many decimals as the gridlines need to differ. */
internal fun axisLabel(value: Double, step: Double): String {
    val decimals = ceil(-log10(step) - 1e-9).toInt().coerceIn(0, 4)
    return if (decimals == 0) wholeNumber(value) else decimal(value, decimals)
}
