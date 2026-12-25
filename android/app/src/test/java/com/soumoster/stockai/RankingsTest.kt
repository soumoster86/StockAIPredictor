package com.soumoster.stockai

import com.soumoster.stockai.data.isStale
import com.soumoster.stockai.data.parseRankings
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RankingsTest {
    @Test
    fun `reads quoted names, blanks, BOM and CRLF`() {
        val stock = parseRankings(
            "\uFEFFName,Symbol,Price,Probability Up,Price Band,Model,To Support\r\n" +
                "\"Foo, \"\"Bar\"\" Ltd\",M&M.NS,110.0,0.5,,Global 10d,0.1\r\n",
        ).single()
        assertEquals("Foo, \"Bar\" Ltd", stock.name)
        assertEquals("M&M", stock.ticker)
        assertNull(stock.priceBand)
        assertNull(stock.risk)
        assertEquals(10, stock.horizonDays)
        assertEquals(100.0, stock.support!!, 1e-9)
    }

    @Test
    fun `nan and inf count as missing`() {
        val stock = parseRankings("Symbol,Probability Up,Risk,Model\nA.NS,NaN,Infinity,Global").single()
        assertNull(stock.probability)
        assertNull(stock.risk)
        assertEquals(1, stock.horizonDays)
    }

    @Test
    fun `an unexpected file is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { parseRankings("<html>\nnope") }
    }

    @Test
    fun `weekends do not make rankings stale`() {
        val friday = Instant.parse("2026-12-18T22:00:00Z")
        assertFalse(isStale(friday, Instant.parse("2026-12-22T09:00:00Z"))) // late Monday run
        assertTrue(isStale(friday, Instant.parse("2026-12-23T09:00:00Z")))  // Monday's was missed
    }

    @Test
    fun `a missed midweek run is stale`() {
        val tuesday = Instant.parse("2026-12-15T18:00:00Z")
        assertFalse(isStale(tuesday, Instant.parse("2026-12-17T09:00:00Z")))
        assertTrue(isStale(tuesday, Instant.parse("2026-12-18T09:00:00Z")))
        assertTrue(isStale(tuesday, Instant.parse("2027-12-18T09:00:00Z")))
    }

    @Test
    fun onlySellIsReadFromTheScreenColumn() {
        val csv = "Symbol,Probability Up,Screen\n" +
            "A.NS,0.40,SELL\nB.NS,0.60,BUY\nC.NS,0.50,HOLD\nD.NS,0.50,-\n"
        assertEquals(listOf("A.NS"), parseRankings(csv).filter { it.sellFlag }.map { it.symbol })
        assertEquals(false, parseRankings("Symbol,Probability Up\nA.NS,0.40\n").single().sellFlag)
    }
}
