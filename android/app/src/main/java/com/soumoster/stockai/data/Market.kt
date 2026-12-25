package com.soumoster.stockai.data

import java.io.IOException
import java.net.URLEncoder
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

val IndiaTime: ZoneId = ZoneId.of("Asia/Kolkata")

/** The latest traded price. Yahoo can run behind the exchange, so [time] is always shown. */
data class Quote(val price: Double, val previousClose: Double?, val time: Instant) {
    val change: Double? get() = previousClose?.let { price / it - 1 }
    val day: LocalDate get() = time.atZone(IndiaTime).toLocalDate()
}

enum class ChartRange(val label: String, val period: String, internal val range: String, internal val interval: String) {
    DAY("1D", "today", "1d", "5m"),
    MONTH("1M", "over 1 month", "1mo", "1d"),
    HALF_YEAR("6M", "over 6 months", "6mo", "1d"),
    YEAR("1Y", "over 1 year", "1y", "1d"),
    FIVE_YEARS("5Y", "over 5 years", "5y", "1wk"),
}

data class PricePoint(val time: Instant, val price: Double)

data class PriceHistory(
    val points: List<PricePoint>,
    /** Close before the first point: what a day's move is measured from. */
    val previousClose: Double?,
    /** When trading ends, on a one-day chart of a session still under way or just over. */
    val sessionEnd: Instant?,
)

/** Fits Yahoo's own limit for one request. */
private const val QUOTES_PER_REQUEST = 20

/** Latest prices and price history from Yahoo Finance's public chart data. The functions block. */
class MarketData(
    private val fetch: (String) -> String,
    private val now: () -> Instant = Instant::now,
) {
    private class Saved(val history: PriceHistory, val at: Instant)

    private val histories = ConcurrentHashMap<Pair<String, ChartRange>, Saved>()

    /** Stocks Yahoo has no price for are left out. */
    fun quotes(symbols: Collection<String>): Map<String, Quote> =
        symbols.distinct().chunked(QUOTES_PER_REQUEST).fold(emptyMap()) { all, part ->
            // Five-minute steps, because a whole-day step carries the opening time.
            all + parseQuotes(fetch("$BASE/spark?symbols=${part.joinToString(",", transform = ::encode)}&range=1d&interval=5m"))
        }

    fun history(symbol: String, range: ChartRange): PriceHistory {
        val key = symbol to range
        val keepFor = if (range == ChartRange.DAY) Duration.ofSeconds(50) else Duration.ofMinutes(30)
        histories[key]?.takeIf { Duration.between(it.at, now()) < keepFor }?.let { return it.history }
        val history = parseHistory(
            fetch("$BASE/chart/${encode(symbol)}?range=${range.range}&interval=${range.interval}"),
            oneDay = range == ChartRange.DAY,
        )
        histories[key] = Saved(history, now())
        return history
    }

    private fun encode(symbol: String) = URLEncoder.encode(symbol, "UTF-8")

    private companion object {
        const val BASE = "https://query1.finance.yahoo.com/v8/finance"
    }
}

fun parseQuotes(json: String): Map<String, Quote> {
    val root = JSONObject(json)
    return buildMap {
        for (symbol in root.keys()) {
            val o = root.optJSONObject(symbol) ?: continue
            val times = o.optJSONArray("timestamp") ?: continue
            if (times.length() == 0) continue
            val price = o.positive("fulldayPrice") ?: o.optJSONArray("close")?.lastPrice() ?: continue
            put(
                symbol,
                Quote(price, o.positive("chartPreviousClose"), Instant.ofEpochSecond(times.getLong(times.length() - 1))),
            )
        }
    }
}

fun parseHistory(json: String, oneDay: Boolean): PriceHistory {
    val result = JSONObject(json).getJSONObject("chart").optJSONArray("result")?.optJSONObject(0)
        ?: throw IOException("No price history")
    val times = result.optJSONArray("timestamp") ?: throw IOException("No price history")
    val closes = result.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0).getJSONArray("close")
    val points = (0 until minOf(times.length(), closes.length())).mapNotNull { i ->
        // Gaps are null.
        closes.optDouble(i).takeIf { it.isFinite() && it > 0 }?.let { PricePoint(Instant.ofEpochSecond(times.getLong(i)), it) }
    }
    if (points.isEmpty()) throw IOException("No price history")
    val meta = result.getJSONObject("meta")
    val session = meta.optJSONObject("currentTradingPeriod")?.optJSONObject("regular")
    val sessionEnd = session?.takeIf { oneDay }?.let {
        val start = Instant.ofEpochSecond(it.optLong("start"))
        val end = Instant.ofEpochSecond(it.optLong("end"))
        // Before the open, Yahoo pairs the coming session with the last one's prices.
        end.takeIf { points.first().time >= start && points.first().time < end }
    }
    return PriceHistory(points, meta.positive("chartPreviousClose"), sessionEnd)
}

private fun JSONObject.positive(name: String): Double? = optDouble(name).takeIf { it.isFinite() && it > 0 }

private fun JSONArray.lastPrice(): Double? =
    (length() - 1 downTo 0).firstNotNullOfOrNull { i -> optDouble(i).takeIf { it.isFinite() && it > 0 } }

/** NSE trading hours, with time for the closing price to settle. Holidays count as open. */
fun isMarketOpen(now: Instant): Boolean {
    val t = now.atZone(IndiaTime)
    return t.dayOfWeek != DayOfWeek.SATURDAY && t.dayOfWeek != DayOfWeek.SUNDAY &&
        t.toLocalTime() >= LocalTime.of(9, 15) && t.toLocalTime() < LocalTime.of(15, 45)
}
