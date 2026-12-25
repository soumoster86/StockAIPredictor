package com.soumoster.stockai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soumoster.stockai.R
import kotlin.math.abs
import kotlin.math.roundToInt

// Figures drawn as shapes. Each keeps its number in text beside or inside it, so
// nothing depends on colour or shape alone.

/** Where [value] sits from [low] (0) to [high] (1), held inside the ends. */
internal fun position(value: Double, low: Double, high: Double): Float =
    if (high <= low) 0.5f else ((value - low) / (high - low)).toFloat().coerceIn(0f, 1f)

/** Ten segments for a 1–10 risk score: how many are filled. */
internal fun riskSegments(score: Double): Int = score.roundToInt().coerceIn(0, 10)

fun riskColor(score: Double): Color = when (riskLevel(score)) {
    "Low" -> Gain
    "Medium" -> Amber
    else -> Loss
}

/** A 0–100 score inside a ring that is as full as the score. */
@Composable
fun ScoreRing(score: Double?, label: String, size: TextUnit = 46.sp, numberSize: TextUnit = 15.sp) {
    // Sized in sp so the number still fits at large font settings.
    val diameter = with(LocalDensity.current) { size.toDp() }
    val track = MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier.size(diameter).clearAndSetSemantics { contentDescription = "$label ${decimal(score, 0)} of 100" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(diameter)) {
            val width = this.size.width * 0.09f
            val inset = Offset(width / 2, width / 2)
            val arc = Size(this.size.width - width, this.size.height - width)
            drawArc(track, 0f, 360f, false, inset, arc, style = Stroke(width))
            val sweep = 360f * ((score ?: 0.0) / 100).toFloat().coerceIn(0f, 1f)
            drawArc(Gain, -90f, sweep, false, inset, arc, style = Stroke(width, cap = StrokeCap.Round))
        }
        Text(
            decimal(score, 0),
            fontSize = numberSize,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium.tabular,
        )
    }
}

/** Ten blocks, filled up to the risk score and coloured by its band. */
@Composable
fun RiskMeter(score: Double?, modifier: Modifier) {
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val gap = 2.dp.toPx()
        val block = (size.width - 9 * gap) / 10
        val filled = score?.let(::riskSegments) ?: 0
        repeat(10) { i ->
            drawRoundRect(
                if (i < filled) riskColor(score!!) else track,
                topLeft = Offset(i * (block + gap), 0f),
                size = Size(block, size.height),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}

/** The day's move on a tint of its own colour. The sign carries the direction too. */
@Composable
fun ChangePill(change: Double?, modifier: Modifier = Modifier) {
    val color = changeColor(change)
    Text(
        signedPercent(change),
        style = MaterialTheme.typography.labelLarge.tabular,
        color = color,
        modifier = modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun SellBadge() {
    Text(
        "SELL",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF2A0A0C),
        modifier = Modifier
            .background(Loss, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp)
            .semantics { contentDescription = "SELL flag" },
    )
}

/**
 * A filled bar from 0 to 1, with an optional tick at [marker] for something to
 * compare against.
 */
@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier, marker: Float? = null) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val tick = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val thick = 8.dp.toPx()
        val top = (size.height - thick) / 2
        val round = CornerRadius(thick / 2)
        drawRoundRect(track, Offset(0f, top), Size(size.width, thick), round)
        if (fraction > 0f) {
            drawRoundRect(color, Offset(0f, top), Size((size.width * fraction.coerceAtMost(1f)).coerceAtLeast(thick), thick), round)
        }
        if (marker != null) {
            val x = (size.width * marker.coerceIn(0f, 1f)).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
            drawLine(tick, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        }
    }
}

/** A bar running right of a centre line for a gain and left for a loss; [marker] is the index. */
@Composable
fun DivergingBar(value: Double, marker: Double, scale: Double, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val middle = size.width / 2
        fun x(v: Double) = middle + (v / scale).toFloat().coerceIn(-1f, 1f) * middle
        val thick = 6.dp.toPx()
        val top = (size.height - thick) / 2
        drawRoundRect(track, Offset(0f, top), Size(size.width, thick), CornerRadius(thick / 2))
        val end = x(value)
        drawRect(if (value < 0) Loss else Gain, Offset(minOf(middle, end), top), Size(abs(end - middle), thick))
        drawLine(track, Offset(middle, 0f), Offset(middle, size.height), 2.dp.toPx())
        val nifty = x(marker).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
        drawLine(Benchmark, Offset(nifty, 0f), Offset(nifty, size.height), 2.dp.toPx())
    }
}

/** A price on the line from a lower level (left), such as support, to a higher one (right). */
@Composable
fun RangeRail(
    price: Double,
    support: Double?,
    resistance: Double?,
    modifier: Modifier = Modifier,
    lowColor: Color = Gain,
    highColor: Color = Amber,
) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val dot = MaterialTheme.colorScheme.onSurface
    val halo = MaterialTheme.colorScheme.background
    Canvas(modifier.fillMaxWidth().height(24.dp)) {
        val radius = 8.dp.toPx()
        val y = size.height / 2
        val from = radius
        val to = size.width - radius
        // Without one of the two levels there is nothing to scale that side against.
        val low = support ?: (price - ((resistance ?: price) - price))
        val high = resistance ?: (price + (price - (support ?: price)))
        val x = from + (to - from) * position(price, low, high)
        drawLine(track, Offset(from, y), Offset(to, y), 6.dp.toPx(), StrokeCap.Round)
        if (support != null) drawLine(lowColor, Offset(from, y - radius), Offset(from, y + radius), 4.dp.toPx(), StrokeCap.Round)
        if (resistance != null) drawLine(highColor, Offset(to, y - radius), Offset(to, y + radius), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(halo, radius + 2.dp.toPx(), Offset(x, y))
        drawCircle(dot, radius, Offset(x, y))
    }
}

/** A tick or a cross beside one rule. */
@Composable
fun CheckLine(passed: Boolean, text: String) {
    val color = if (passed) Gain else Loss
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(24.dp).background(color.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(if (passed) R.drawable.ic_check else R.drawable.ic_close),
                contentDescription = if (passed) "Passes" else "Fails",
                tint = color,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** A large figure over what it counts. */
@Composable
fun Tile(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .padding(14.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge.tabular, color = color)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Name and value on one line, with a bar under them. */
@Composable
fun Measure(
    label: String,
    value: String,
    fraction: Float,
    color: Color,
    marker: Float? = null,
    note: String? = null,
) {
    Column(Modifier.padding(vertical = 6.dp).semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.titleMedium.tabular, textAlign = TextAlign.End)
        }
        Bar(fraction, color, Modifier.padding(top = 4.dp), marker)
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** What a ring and a meter stand for, said once above a list instead of on every row. */
@Composable
fun Legend(scoreLabel: String, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(12.dp)) {
            drawCircle(Gain, size.width / 2 - 1.5.dp.toPx(), style = Stroke(3.dp.toPx()))
        }
        Text(scoreLabel, style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(start = 6.dp))
        RiskMeter(6.0, Modifier.padding(start = 16.dp).width(40.dp).height(8.dp))
        Text("Risk of 10", style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(start = 6.dp))
    }
}
