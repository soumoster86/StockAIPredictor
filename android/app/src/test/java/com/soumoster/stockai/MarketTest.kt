package com.soumoster.stockai

import com.soumoster.stockai.data.ChartRange
import com.soumoster.stockai.data.MarketData
import com.soumoster.stockai.data.PriceHistory
import com.soumoster.stockai.data.PricePoint
import com.soumoster.stockai.data.Quote
import com.soumoster.stockai.data.Rankings
import com.soumoster.stockai.data.TradePlan
import com.soumoster.stockai.data.isMarketOpen
import com.soumoster.stockai.data.parseHistory
import com.soumoster.stockai.data.parseMeta
import com.soumoster.stockai.data.parseQuotes
import com.soumoster.stockai.ui.axisLabel
import com.soumoster.stockai.ui.brokenPlan
import com.soumoster.stockai.ui.fraction
import com.soumoster.stockai.ui.nearest
import com.soumoster.stockai.ui.priceScale
import com.soumoster.stockai.ui.startPrice
import com.soumoster.stockai.ui.withLatest
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketTest {
    // 24 Dec 2026: the NSE opens at 09:15 (…083900) and closes at 15:30 (…106400).
    private val open = 1798083900L
    private val close = 1798106400L

    private fun chart(times: List<Long>, closes: String, start: Long = open) =
        """{"chart":{"result":[{"meta":{"chartPreviousClose":100.0,"currentTradingPeriod":
        {"regular":{"start":$start,"end":${start + close - open}}}},"timestamp":$times,
        "indicators":{"quote":[{"close":$closes}]}}],"error":null}}"""

    @Test
    fun `reads quotes and leaves out stocks without a price`() {
        val quotes = parseQuotes(
            """{"M&M.NS":{"timestamp":[1798106400],"close":[3442.0],"chartPreviousClose":3504.6,"fulldayPrice":3442.0},
            "OLD.NS":{"timestamp":[1798106400],"close":[null,5.0],"chartPreviousClose":null},
            "NONE.NS":{"timestamp":[],"close":[]},"NULL.NS":{"timestamp":null}}""",
        )
        assertEquals(setOf("M&M.NS", "OLD.NS"), quotes.keys)
        assertEquals(-0.01786, quotes["M&M.NS"]!!.change!!, 1e-5)
        assertEquals(LocalDate.of(2026, 12, 24), quotes["M&M.NS"]!!.day)
        assertEquals(5.0, quotes["OLD.NS"]!!.price, 0.0)
        assertNull(quotes["OLD.NS"]!!.change)
    }

    @Test
    fun `asks for twenty stocks at a time and escapes symbols`() {
        val urls = mutableListOf<String>()
        MarketData(fetch = { urls += it; "{}" }).quotes(listOf("M&M.NS") + (1..20).map { "S$it.NS" })
        assertEquals(2, urls.size)
        assertTrue(urls[0].contains("symbols=M%26M.NS,S1.NS,"))
        assertTrue(urls[1].contains("symbols=S20.NS&"))
    }

    @Test
    fun `history skips gaps and knows when the day ends`() {
        val day = parseHistory(chart(listOf(open, open + 300, open + 600), "[101.0,null,99.0]"), oneDay = true)
        assertEquals(listOf(101.0, 99.0), day.points.map { it.price })
        assertEquals(Instant.ofEpochSecond(close), day.sessionEnd)
        assertEquals(100.0, startPrice(day, ChartRange.DAY), 0.0)
        assertEquals(101.0, startPrice(day, ChartRange.YEAR), 0.0)
        // Before the open Yahoo names the next session but still sends the last one's prices.
        val early = parseHistory(chart(listOf(open), "[101.0]", start = open + 86_400), oneDay = true)
        assertNull(early.sessionEnd)
        assertNull(parseHistory(chart(listOf(open), "[101.0]"), oneDay = false).sessionEnd)
    }

    @Test
    fun `an unknown stock or empty history is an error`() {
        val missing = """{"chart":{"result":null,"error":{"code":"Not Found"}}}"""
        assertThrows(IOException::class.java) { parseHistory(missing, false) }
        assertThrows(IOException::class.java) { parseHistory(chart(listOf(open), "[null]"), false) }
    }

    @Test
    fun `history is kept for a while, but not today's for long`() {
        var now = Instant.ofEpochSecond(close)
        var calls = 0
        val market = MarketData(fetch = { calls++; chart(listOf(open), "[101.0]") }, now = { now })
        repeat(2) { market.history("A.NS", ChartRange.YEAR) }
        repeat(2) { market.history("A.NS", ChartRange.DAY) }
        assertEquals(2, calls)
        now = now.plusSeconds(60)
        market.history("A.NS", ChartRange.YEAR)
        market.history("A.NS", ChartRange.DAY)
        assertEquals(3, calls)
    }

    @Test
    fun `market hours are Indian weekdays`() {
        assertTrue(isMarketOpen(Instant.ofEpochSecond(open)))
        assertFalse(isMarketOpen(Instant.ofEpochSecond(open - 60)))
        assertTrue(isMarketOpen(Instant.ofEpochSecond(close)))
        assertFalse(isMarketOpen(Instant.ofEpochSecond(close + 900)))
        assertFalse(isMarketOpen(Instant.parse("2026-12-26T06:00:00Z"))) // Saturday
    }

    @Test
    fun `a quote from before the rankings is not used`() {
        fun rankings(through: String) = Rankings(
            parseMeta("""{"generated_at":"2026-12-25T06:26:29Z","n_scored":0,"prices_through":$through}"""), emptyList(),
        )
        val quote = Quote(10.0, 9.0, Instant.ofEpochSecond(close)) // 24 Dec
        assertNotNull(rankings("\"2026-12-23\"").current(quote))
        assertNotNull(rankings("\"2026-12-24\"").current(quote))
        assertNull(rankings("\"2026-12-28\"").current(quote))
        assertNull(rankings("null").current(quote)) // assumed to run to the 25th
        assertNull(rankings("null").current(null))
    }

    @Test
    fun `says when the price has passed the stop or target`() {
        val plan = TradePlan(100.0, 95.0, 110.0, stopAtSupport = false, targetAtResistance = false)
        assertNull(brokenPlan(plan, null))
        assertNull(brokenPlan(plan, 95.01))
        assertTrue(brokenPlan(plan, 95.0)!!.contains("stop"))
        assertTrue(brokenPlan(plan, 110.0)!!.contains("target"))
    }

    @Test
    fun `gridlines are round numbers around the prices`() {
        assertEquals(Triple(1100.0, 1500.0, 100.0).toString(), rounded(priceScale(1130.0, 1431.0)))
        for ((low, high) in listOf(0.06 to 0.07, 7.15 to 7.15, 74.0 to 90.0, 128_000.0 to 135_101.0, 1.0 to 5000.0)) {
            val (bottom, top, step) = priceScale(low, high)
            assertTrue("$low-$high", bottom <= low + 1e-9 && top >= high - 1e-9 && top > bottom)
            assertTrue("$low-$high", (top - bottom) / step in 0.999..6.001)
        }
        assertEquals("1,300", axisLabel(1_300.0, 50.0))
        assertEquals("7.15", axisLabel(7.15, 0.05))
        assertEquals("0.064", axisLabel(0.064, 0.002))
    }

    private fun rounded(t: Triple<Double, Double, Double>) =
        t.toList().map { Math.round(it * 1e6) / 1e6 }.let { Triple(it[0], it[1], it[2]).toString() }

    @Test
    fun `a long chart ends at the latest price`() {
        val day = 86_400L
        fun at(seconds: Long, price: Double) = PricePoint(Instant.ofEpochSecond(seconds), price)
        val history = PriceHistory(listOf(at(open - day, 1.0), at(open, 2.0)), null, null)
        fun prices(quote: Quote?) = withLatest(history, quote).points.map { it.price }
        assertEquals(listOf(1.0, 2.0), prices(null))
        assertEquals(listOf(1.0, 3.0), prices(Quote(3.0, null, Instant.ofEpochSecond(close))))
        assertEquals(listOf(1.0, 2.0, 3.0), prices(Quote(3.0, null, Instant.ofEpochSecond(close + day))))
        assertEquals(listOf(1.0, 2.0), prices(Quote(3.0, null, Instant.ofEpochSecond(close - day))))
    }

    @Test
    fun `an unfinished day leaves room for the rest of it`() {
        val times = listOf(open, open + (close - open) / 2).map { PricePoint(Instant.ofEpochSecond(it), 1.0) }
        val live = PriceHistory(times, null, Instant.ofEpochSecond(close))
        assertEquals(0.5f, fraction(live, 1), 1e-6f)
        assertEquals(1, nearest(live, 0.9f))
        assertEquals(0, nearest(live, 0.1f))
        assertEquals(1f, fraction(live.copy(sessionEnd = null), 1), 1e-6f)
        assertEquals(1f, fraction(PriceHistory(times.take(1), null, null), 0), 1e-6f)
    }
}
