package com.soumoster.stockai.data

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import org.json.JSONObject

/** One row of rankings_latest.csv. Fractions are fractions (0.05 = 5%), not percentages. */
data class Stock(
    val symbol: String,
    val name: String,
    val price: Double?,
    val dayChange: Double?,
    val probability: Double?,
    val rating: String,
    val accuracy: Double?,
    val baseline: Double?,
    val model: String,
    val risk: Double?,
    val rewardRisk: Double?,
    val toSupport: Double?,
    val toResistance: Double?,
    /** Trade plan levels. Null in files made before the nightly job recorded them. */
    val stop: Double?,
    val target: Double?,
    /** Median daily traded value, in ₹ crore. */
    val tradedValueCr: Double?,
    val priceBand: Double?,
    val buyScore: Double?,
    /** 0–100: how the price trend ranks among liquid stocks. Null in files made before it existed. */
    val momentum: Double?,
    /**
     * The screener's one call: the model's 10-day chance is under its exit level.
     * Older files also say BUY and HOLD; those failed a test and are ignored.
     */
    val sellFlag: Boolean,
) {
    /** "RELIANCE.NS" → "RELIANCE" */
    val ticker: String get() = symbol.substringBeforeLast('.')

    val isIndian: Boolean get() = symbol.endsWith(".NS") || symbol.endsWith(".BO")

    /** `price / support - 1` inverted back to a price level. */
    val support: Double? get() = if (price != null && toSupport != null) price / (1 + toSupport) else null
    val resistance: Double? get() = if (price != null && toResistance != null) price * (1 + toResistance) else null

    /** "Global 10d" → 10. The 1-day model is just called "Global". */
    val horizonDays: Int get() = Regex("""(\d+)d\b""").find(model)?.groupValues?.get(1)?.toInt() ?: 1
}

data class RankingsMeta(
    val generatedAt: Instant,
    val scored: Int,
    val requested: Int,
    /** Trading day the prices run to. Null in files made before the job recorded it. */
    val pricesThrough: LocalDate?,
)

data class Rankings(val meta: RankingsMeta, val stocks: List<Stock>) {
    private val sortedProbabilities = stocks.mapNotNull { it.probability }.sorted()

    val medianProbability: Double? =
        if (sortedProbabilities.isEmpty()) null else quantile(sortedProbabilities, 0.5)

    private val bySymbol = stocks.associateBy { it.symbol }

    /** What the shortlist is ranked on: momentum, or the older model-based rule in older files. */
    val rankedByMomentum: Boolean = stocks.any { it.momentum != null }

    fun find(symbol: String): Stock? = bySymbol[symbol]

    /** The session the scores are based on. Older files don't say, so assume the day they were made. */
    val session: LocalDate = meta.pricesThrough ?: meta.generatedAt.atZone(IndiaTime).toLocalDate()

    /** [quote] unless the rankings already know of a later session. */
    fun current(quote: Quote?): Quote? = quote?.takeIf { it.day >= session }

    /** Share of scored stocks with a lower probability than [stock], 0–1. */
    fun shareBelow(stock: Stock): Double? {
        val p = stock.probability ?: return null
        return sortedProbabilities.count { it < p }.toDouble() / sortedProbabilities.size
    }
}

fun parseMeta(json: String): RankingsMeta {
    val o = JSONObject(json)
    return RankingsMeta(
        generatedAt = Instant.parse(o.getString("generated_at")),
        scored = o.getInt("n_scored"),
        requested = o.optInt("n_requested"),
        pricesThrough = runCatching { LocalDate.parse(o.getString("prices_through")) }.getOrNull(),
    )
}

fun parseRankings(csv: String): List<Stock> {
    val rows = parseCsv(csv)
    val header = rows.firstOrNull() ?: return emptyList()
    val column = header.withIndex().associate { (i, name) -> name.trim() to i }
    require("Symbol" in column && "Probability Up" in column) { "Unexpected rankings format" }

    return rows.drop(1).mapNotNull { row ->
        fun text(name: String) = column[name]?.let(row::getOrNull)?.trim().orEmpty()
        fun number(name: String) = text(name).toDoubleOrNull()?.takeIf(Double::isFinite)

        val symbol = text("Symbol")
        if (symbol.isEmpty()) return@mapNotNull null
        Stock(
            symbol = symbol,
            name = text("Name").ifEmpty { symbol },
            price = number("Price"),
            dayChange = number("Day"),
            probability = number("Probability Up"),
            rating = text("Rating"),
            accuracy = number("Test Acc"),
            baseline = number("Baseline"),
            model = text("Model"),
            risk = number("Risk"),
            rewardRisk = number("Reward Risk"),
            toSupport = number("To Support"),
            toResistance = number("To Resistance"),
            stop = number("Stop"),
            target = number("Target"),
            tradedValueCr = number("Traded Value"),
            priceBand = number("Price Band"),
            buyScore = number("Buy Score"),
            momentum = number("Momentum"),
            sellFlag = text("Screen") == "SELL",
        )
    }
}

/** Minimal RFC 4180 reader: quoted fields, doubled quotes, LF or CRLF, optional BOM. */
internal fun parseCsv(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false

    fun endField() {
        row.add(field.toString())
        field.setLength(0)
    }
    fun endRow() {
        endField()
        if (row.size > 1 || row[0].isNotEmpty()) rows.add(row)
        row = mutableListOf()
    }

    var i = if (text.startsWith('\uFEFF')) 1 else 0
    while (i < text.length) {
        val c = text[i]
        when {
            quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
            c == '"' -> quoted = !quoted
            quoted -> field.append(c)
            c == ',' -> endField()
            c == '\n' -> endRow()
            c != '\r' -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) endRow()
    return rows
}

private const val STALE_AFTER_WEEKDAY_HOURS = 48

/**
 * True when at least one nightly run has been missed. The job runs Monday to Friday, so weekend
 * hours don't count: Friday's rankings are still current on Monday.
 */
fun isStale(generatedAt: Instant, now: Instant): Boolean {
    if (Duration.between(generatedAt, now).toDays() > 14) return true
    var t = generatedAt
    var hours = 0
    while (t < now) {
        val day = t.atZone(ZoneOffset.UTC).dayOfWeek
        if (day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY) hours++
        t = t.plus(1, ChronoUnit.HOURS)
    }
    return hours > STALE_AFTER_WEEKDAY_HOURS
}
