package com.soumoster.stockai.data

/**
 * Port of `rank_buy_candidates` in model.py, with the web screener's defaults. ScreenerParityTest
 * checks it against the Python output; regenerate its fixtures with android/tools/make_fixtures.py.
 */
data class Filters(
    /** Shortlist the top N percent of the liquid universe by probability. */
    val topPercent: Int = 5,
    val maxRisk: Double = 8.0,
    val minTurnoverCr: Double = 1.0,
    val skipTightBand: Boolean = true,
    val requireEdge: Boolean = false,
    val show: Int = 8,
)

private const val TIGHT_BAND = 0.05

enum class Exclusion { PROBABILITY, RISK, TURNOVER, PRICE_BAND, EDGE }

/** The filters applied to one rankings file. The probability cutoff depends on that day's stocks. */
class Screen(stocks: List<Stock>, private val filters: Filters) {
    private val cutoff: Double? = stocks
        .filter(::isLiquid)
        .mapNotNull { it.probability }
        .sorted()
        .takeIf { it.isNotEmpty() }
        ?.let { quantile(it, 1.0 - filters.topPercent / 100.0) }

    /** Every stock that passes, best Buy Score first. Not capped at [Filters.show]. */
    val shortlist: List<Stock> = stocks
        .filter { exclusions(it).isEmpty() }
        .sortedByDescending { it.buyScore ?: Double.NEGATIVE_INFINITY }

    /** The part of the shortlist the app shows. */
    val topPicks: List<Stock> = shortlist.take(filters.show)

    /** Why a stock is not on the shortlist; empty when it is. */
    fun exclusions(s: Stock): Set<Exclusion> = buildSet {
        if (cutoff == null || s.probability == null || s.probability < cutoff) add(Exclusion.PROBABILITY)
        if (s.risk == null || s.risk > filters.maxRisk) add(Exclusion.RISK)
        if (!isLiquid(s)) add(Exclusion.TURNOVER)
        if (filters.skipTightBand && s.priceBand != null && s.priceBand <= TIGHT_BAND) add(Exclusion.PRICE_BAND)
        if (filters.requireEdge && (s.accuracy == null || s.baseline == null || s.accuracy < s.baseline)) {
            add(Exclusion.EDGE)
        }
    }

    private fun isLiquid(s: Stock) =
        filters.minTurnoverCr <= 0 || (s.tradedValueCr ?: 0.0) >= filters.minTurnoverCr
}

/** Linear-interpolated quantile of ascending [sorted], rounding the same way NumPy does. */
internal fun quantile(sorted: List<Double>, q: Double): Double {
    val position = (sorted.size - 1) * q
    val i = position.toInt()
    val a = sorted[i]
    val b = sorted[minOf(i + 1, sorted.lastIndex)]
    val t = position - i
    return if (t < 0.5) a + (b - a) * t else b - (b - a) * (1 - t)
}
