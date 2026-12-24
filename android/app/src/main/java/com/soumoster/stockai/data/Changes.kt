package com.soumoster.stockai.data

import kotlin.math.abs

/** A one-day move this large on a watched stock is worth a notification. */
const val BIG_MOVE = 0.05

enum class ShortlistChange { JOINED, LEFT }

data class WatchlistChange(
    val stock: Stock,
    val shortlist: ShortlistChange?,
    /** Set when the latest session moved the price by [BIG_MOVE] or more. */
    val bigMove: Double?,
)

data class Changes(val newPicks: List<Stock>, val watchlist: List<WatchlistChange>)

/** What is new in [current]. Both sides use today's [filters], so editing filters isn't a change. */
fun changesBetween(
    previous: Rankings,
    current: Rankings,
    filters: Filters,
    watchlist: Set<String>,
): Changes {
    val before = Screen(previous.stocks, filters)
    val after = Screen(current.stocks, filters)
    val oldPicks = before.topPicks.mapTo(HashSet()) { it.symbol }
    val oldShortlist = before.shortlist.mapTo(HashSet()) { it.symbol }
    val newShortlist = after.shortlist.mapTo(HashSet()) { it.symbol }

    return Changes(
        newPicks = after.topPicks.filter { it.symbol !in oldPicks },
        watchlist = watchlist.sorted().mapNotNull { symbol ->
            val stock = current.find(symbol) ?: return@mapNotNull null
            val old = previous.find(symbol)
            // The job can publish the same session twice; don't report its move again.
            val sameSession = old != null && old.price == stock.price && old.dayChange == stock.dayChange
            val change = WatchlistChange(
                stock = stock,
                shortlist = when {
                    symbol in newShortlist && symbol !in oldShortlist -> ShortlistChange.JOINED
                    symbol !in newShortlist && symbol in oldShortlist -> ShortlistChange.LEFT
                    else -> null
                },
                bigMove = stock.dayChange?.takeIf { abs(it) >= BIG_MOVE && !sameSession },
            )
            change.takeIf { it.shortlist != null || it.bigMove != null }
        },
    )
}
