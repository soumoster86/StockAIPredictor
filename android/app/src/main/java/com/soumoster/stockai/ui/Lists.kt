package com.soumoster.stockai.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soumoster.stockai.LoadError
import com.soumoster.stockai.R
import com.soumoster.stockai.data.Rankings
import com.soumoster.stockai.data.Screen
import com.soumoster.stockai.data.Stock
import com.soumoster.stockai.data.TrackRecord
import com.soumoster.stockai.data.isStale
import java.time.Instant

enum class Sort(val label: String, val order: Comparator<Stock>) {
    MOMENTUM("Momentum", compareByDescending { it.momentum ?: -1.0 }),
    PROBABILITY("Probability", compareByDescending { it.probability ?: -1.0 }),
    BUY_SCORE("Buy Score", compareByDescending { it.buyScore ?: -1.0 }),
    DAY("Day change", compareByDescending { it.dayChange ?: Double.NEGATIVE_INFINITY }),
    NAME("Name", compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
}

fun defaultSort(rankings: Rankings) = if (rankings.rankedByMomentum) Sort.MOMENTUM else Sort.PROBABILITY

/** Digits that line up in columns. */
val TextStyle.tabular: TextStyle get() = copy(fontFeatureSettings = "tnum")

@Composable
fun changeColor(change: Double?): Color = when {
    change == null || change == 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
    change > 0 -> Gain
    else -> Loss
}

@Composable
fun TopPicks(
    screen: Screen,
    trackRecord: TrackRecord?,
    listState: LazyListState,
    onOpen: (String) -> Unit,
    onOpenTrackRecord: () -> Unit,
    onEditFilters: () -> Unit,
) {
    val shown = screen.topPicks
    if (shown.isEmpty()) {
        Message(
            title = "No stocks pass your filters",
            body = "Try a higher top percentage or risk limit.",
            action = "Edit filters",
            onAction = onEditFilters,
        )
        return
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                "${shown.size} of ${screen.shortlist.size} shortlisted, " +
                    (if (screen.byMomentum) "strongest price trend first. " else "best Buy Score first. ") +
                    "Reviewing every two weeks is enough.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (trackRecord != null) item { TrackRecordCard(trackRecord, screen.byMomentum, onOpenTrackRecord) }
        itemsIndexed(shown, key = { _, s -> s.symbol }) { i, stock ->
            StockRow(stock, rank = i + 1, onClick = { onOpen(stock.symbol) })
        }
        item {
            Text(
                "Research leads, not advice. " + if (screen.byMomentum) {
                    "In tests on 2018 to 2026 this ranking beat the Nifty 500, but it trailed in three of " +
                        "those years and once fell by more than a third."
                } else {
                    "In the 2020–26 backtest this kind of shortlist trailed the Nifty 500."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
fun AllStocks(
    rankings: Rankings,
    query: String,
    onQuery: (String) -> Unit,
    sort: Sort,
    onSort: (Sort) -> Unit,
    listState: LazyListState,
    onOpen: (String) -> Unit,
) {
    val results = remember(rankings, query, sort) {
        val q = query.trim()
        rankings.stocks
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.symbol.contains(q, ignoreCase = true) }
            // Typing a full symbol puts that stock first whatever the order.
            .sortedWith(compareByDescending<Stock> { it.ticker.equals(q, ignoreCase = true) }.then(sort.order))
    }
    // Back to the top for a new search or order, but not when returning from a stock.
    var shownFor by remember { mutableStateOf(query to sort) }
    LaunchedEffect(query, sort) {
        if (shownFor != query to sort) {
            shownFor = query to sort
            listState.scrollToItem(0)
        }
    }

    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text("Name or symbol") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear search")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Sort.entries.filter { it != Sort.MOMENTUM || rankings.rankedByMomentum }.forEach {
                FilterChip(selected = sort == it, onClick = { onSort(it) }, label = { Text(it.label) })
            }
        }
        if (results.isEmpty()) {
            Message(
                title = "No match for “${query.trim()}”",
                body = "Only stocks scored in the latest nightly run are listed. " +
                    "Newly listed companies need about two years of prices first.",
            )
        } else {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(results, key = { it.symbol }) { stock ->
                    StockRow(stock, rank = null, onClick = { onOpen(stock.symbol) })
                }
            }
        }
    }
}

@Composable
fun Watchlist(
    rankings: Rankings,
    watchlist: Set<String>,
    listState: LazyListState,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    if (watchlist.isEmpty()) {
        Message(
            title = "Your watchlist is empty",
            body = "Open a stock and tap the star to follow it here.",
        )
        return
    }
    val scored = watchlist.mapNotNull(rankings::find).sortedWith(defaultSort(rankings).order)
    val missing = watchlist.filter { rankings.find(it) == null }.sorted()
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        items(scored, key = { it.symbol }) { stock ->
            StockRow(stock, rank = null, onClick = { onOpen(stock.symbol) })
        }
        items(missing, key = { it }) { symbol ->
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(symbol.substringBeforeLast('.'), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Not scored in the latest run",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onRemove(symbol) }) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun StockRow(stock: Stock, rank: Int?, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.clickable(onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (rank != null) {
                Text(
                    "$rank",
                    style = MaterialTheme.typography.titleMedium.tabular,
                    color = muted,
                    modifier = Modifier.widthIn(min = 32.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stock.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stock.ticker,
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
                Spacer(Modifier.height(4.dp))
                // Wraps between figures, never inside one, at large font sizes.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(
                        stock.momentum?.let { "Momentum ${decimal(it, 0)}" } ?: "Score ${decimal(stock.buyScore, 0)}",
                        "Chance ${percent(stock.probability)}",
                        "Risk ${decimal(stock.risk)}",
                    ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium.tabular) }
                    if (stock.sellFlag) {
                        Text(
                            "SELL flag",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Loss,
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(stock.money(stock.price), style = MaterialTheme.typography.titleMedium.tabular)
                Text(
                    signedPercent(stock.dayChange),
                    style = MaterialTheme.typography.bodyMedium.tabular,
                    color = changeColor(stock.dayChange),
                )
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Says so when the numbers on screen may be out of date; nothing otherwise. */
@Composable
fun StatusBanner(rankings: Rankings, error: LoadError?) {
    val stale = isStale(rankings.meta.generatedAt, Instant.now())
    val text = when {
        error == LoadError.OFFLINE -> "Couldn't reach GitHub. Showing the last saved rankings."
        error == LoadError.UPDATING -> "New rankings are being published. Pull down to retry in a few minutes."
        error == LoadError.UNREADABLE -> "The latest rankings couldn't be read. Showing the last saved ones."
        stale -> "These rankings are out of date: the nightly run has been missed."
        else -> return
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = Amber,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun FirstLoadFailed(error: LoadError?, onRetry: () -> Unit) {
    when (error) {
        LoadError.UPDATING -> Message(
            "New rankings are being published", "This takes a few minutes.", "Try again", onRetry,
        )
        LoadError.UNREADABLE -> Message(
            "The rankings couldn't be read", "The file on GitHub may have changed format.", "Try again", onRetry,
        )
        else -> Message(
            "Couldn't download the rankings", "Check your internet connection.", "Try again", onRetry,
        )
    }
}

@Composable
private fun Message(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    // Scrollable so pull-to-refresh still works when there is no list.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PaddingValues(32.dp, 96.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) Button(onClick = onAction, modifier = Modifier.padding(top = 8.dp)) { Text(action) }
    }
}
