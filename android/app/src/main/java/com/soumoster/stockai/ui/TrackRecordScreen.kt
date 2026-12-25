package com.soumoster.stockai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soumoster.stockai.R
import com.soumoster.stockai.data.CurvePoint
import com.soumoster.stockai.data.PastPick
import com.soumoster.stockai.data.TrackRecord
import com.soumoster.stockai.data.Verdict
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** One-line result above the top picks; opens the full record. */
@Composable
fun TrackRecordCard(record: TrackRecord, byMomentum: Boolean, onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Track record since ${date(record.firstBuy)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                // The back arrow, turned round: tapping goes further in.
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp).rotate(180f),
                )
            }
            Totals(record)
            Chart(record.curve, Modifier.fillMaxWidth().height(56.dp), axes = false)
            if (byMomentum) {
                Text(
                    if (record.methods.size > 1) {
                        "Includes the earlier Buy Score ranking."
                    } else {
                        "Earlier Buy Score ranking. Momentum has no live results yet."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Totals(record: TrackRecord) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Total("Top picks", record.totalReturn, Gain, dashed = false)
        Total("Nifty 500", record.totalNifty, Benchmark, dashed = true)
    }
}

/** A total with its chart line as the key, so the two aren't told apart by colour alone. */
@Composable
private fun Total(label: String, value: Double, line: Color, dashed: Boolean) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Canvas(Modifier.size(20.dp, 3.dp)) {
                drawLine(
                    line, Offset(0f, center.y), Offset(size.width, center.y), size.height,
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(size.width / 3, size.width / 5)) else null,
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(signedPercent(value, 1), style = MaterialTheme.typography.headlineSmall.tabular)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackRecordScreen(
    record: TrackRecord,
    listState: LazyListState,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // One scale for every row, so bar lengths can be compared. A rare huge move is cut off.
    val scale = record.picks.maxOfOrNull { maxOf(abs(it.result), abs(it.nifty)) }?.coerceIn(0.02, 0.15) ?: 0.15
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Track record") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(padding)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
                    Totals(record)
                    Chart(record.curve, Modifier.fillMaxWidth().height(220.dp).padding(top = 16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf(record.curve.first(), record.curve.last()).forEach {
                            Text(date(it.day), style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                    }
                    Text(
                        "Each day's top ${record.topN}, bought at the next open and held ${record.holdSessions} " +
                            "trading days, after costs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    VerdictCard(record.verdict)
                    if (record.averageReturn != null) {
                        TilePair(
                            signedPercent(record.averageReturn, 1) to "Average pick",
                            signedPercent(record.averageNifty, 1) to "Nifty 500, same days",
                        )
                        if (record.beatNifty != null) {
                            Measure(
                                "Picks that beat the Nifty 500",
                                percent(record.beatNifty, 0),
                                record.beatNifty.toFloat(),
                                Gain,
                                marker = 0.5f,
                                note = "The line marks half.",
                            )
                        }
                    }
                    if (record.methods.size > 1) {
                        Section("By ranking method")
                        record.methods.forEach {
                            Text(it.method, style = MaterialTheme.typography.bodyLarge)
                            TilePair(
                                signedPercent(it.totalReturn, 1) to "Top picks",
                                signedPercent(it.totalNifty, 1) to "Nifty 500",
                            )
                            Text(
                                "${date(it.firstBuy)} to ${date(it.last)}, ${it.closed} finished picks",
                                style = MaterialTheme.typography.bodySmall,
                                color = muted,
                                modifier = Modifier.padding(bottom = 12.dp),
                            )
                        }
                    }
                    Section("Past picks")
                    Text("Bar: the pick. Blue line: the Nifty 500.", style = MaterialTheme.typography.bodySmall, color = muted)
                    Text(notes(record), style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
            items(record.picks) { PastPickRow(it, scale, onClick = { onOpen(it.symbol) }) }
        }
    }
}

/** Two figures to read against each other. */
@Composable
private fun TilePair(first: Pair<String, String>, second: Pair<String, String>) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Tile(first.first, first.second, Modifier.weight(1f).fillMaxHeight())
        Tile(second.first, second.second, Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun VerdictCard(verdict: Verdict) {
    val (color, title, body) = when (verdict) {
        Verdict.AHEAD -> Triple(Gain, "Ahead of the Nifty 500", "By more than luck would usually explain.")
        Verdict.BEHIND -> Triple(
            Loss,
            "Behind the Nifty 500",
            "By more than bad luck would usually explain. Use the picks as names to research, not as a strategy.",
        )
        Verdict.TOO_EARLY -> Triple(Amber, "Too early to call", "A gap this size could still be luck.")
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp)
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(14.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = color)
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun notes(record: TrackRecord): String = buildList {
    val total = record.closed + record.open
    if (record.picks.size < total) add("The latest ${record.picks.size} of $total.")
    add("A stock counts again each day it is picked.")
    add("The Nifty 500 figure leaves out dividends, about 1.3% a year.")
    if (record.couldNotBuy > 0) add("${record.couldNotBuy} left out: locked at the upper limit, so nobody could buy.")
    if (record.noPrice > 0) add("${record.noPrice} left out: no usable prices.")
}.joinToString(" ")

@Composable
private fun PastPickRow(pick: PastPick, scale: Double, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.clickable(onClick = onClick)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        pick.ticker,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        date(pick.bought) + if (pick.closed) " to ${date(pick.last)}" else ", still held",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        signedPercent(pick.result, 1),
                        style = MaterialTheme.typography.titleMedium.tabular,
                        color = changeColor(pick.result),
                    )
                    Text(
                        "Nifty ${signedPercent(pick.nifty, 1)}",
                        style = MaterialTheme.typography.bodySmall.tabular,
                        color = muted,
                    )
                }
            }
            DivergingBar(pick.result, pick.nifty, scale, Modifier.padding(top = 6.dp))
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Value of ₹100 over time, on a scale of round numbers. */
@Composable
private fun Chart(curve: List<CurvePoint>, modifier: Modifier, axes: Boolean = true) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val last = curve.last()
    val description = "Chart: ₹100 following the picks became ₹${decimal(last.picks)}; " +
        "in the Nifty 500 it became ₹${decimal(last.nifty)}."
    val low = curve.minOf { minOf(it.picks, it.nifty) }.coerceAtMost(100.0)
    val high = curve.maxOf { maxOf(it.picks, it.nifty) }.coerceAtLeast(100.0)
    val step = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500).firstOrNull { (high - low) / it <= 4 } ?: 1000
    val bottom = if (axes) floor(low / step) * step else low
    val top = if (axes) maxOf(ceil(high / step) * step, bottom + step) else maxOf(high, low + 1)

    Canvas(modifier.semantics { contentDescription = description }) {
        // Without axes, the only line is where the ₹100 started.
        val lines = if (axes) generateSequence(bottom) { it + step }.takeWhile { it <= top + 1e-9 }.toList() else listOf(100.0)
        val labels = if (axes) lines.map { measurer.measure("₹${decimal(it, 0)}", labelStyle) } else emptyList()
        val left = labels.maxOfOrNull { it.size.width }?.let { it + 8.dp.toPx() } ?: 0f
        val inset = labels.maxOfOrNull { it.size.height }?.let { it / 2f } ?: 2.dp.toPx()
        fun y(value: Double) = (inset + (top - value) / (top - bottom) * (size.height - 2 * inset)).toFloat()
        fun x(i: Int) = left + (size.width - left) * i / (curve.size - 1).coerceAtLeast(1)

        lines.forEachIndexed { i, value ->
            drawLine(grid, Offset(left, y(value)), Offset(size.width, y(value)), 1.dp.toPx())
            if (axes) drawText(labels[i], topLeft = Offset(0f, y(value) - labels[i].size.height / 2f))
        }
        fun plot(color: Color, dash: PathEffect?, value: (CurvePoint) -> Double) {
            val path = Path()
            curve.forEachIndexed { i, p ->
                if (i == 0) path.moveTo(x(i), y(value(p))) else path.lineTo(x(i), y(value(p)))
            }
            drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
        }
        plot(Benchmark, PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))) { it.nifty }
        plot(Gain, null) { it.picks }
    }
}
