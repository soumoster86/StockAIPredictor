package com.soumoster.stockai

import com.soumoster.stockai.data.Changes
import com.soumoster.stockai.data.Filters
import com.soumoster.stockai.data.Rankings
import com.soumoster.stockai.data.Stock
import com.soumoster.stockai.data.changesBetween
import com.soumoster.stockai.data.parseMeta
import com.soumoster.stockai.data.parseRankings
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangesTest {
    // Top 20% of ten stocks by probability is two stocks.
    private val filters = Filters(topPercent = 20, show = 1)

    private fun rankings(vararg rows: String): Rankings {
        val filler = (1..8).map { "F$it.NS,0.1,10,100,0.0" }
        val csv = (listOf("Symbol,Probability Up,Buy Score,Price,Day,Risk,Traded Value") +
            (rows.toList() + filler).map { "$it,5,10" }).joinToString("\n")
        val meta = parseMeta("""{"generated_at":"2026-12-24T12:30:00Z","n_scored":10}""")
        return Rankings(meta, parseRankings(csv))
    }

    private fun changes(old: Rankings, new: Rankings, vararg watch: String): Changes =
        changesBetween(old, new, filters, watch.toSet())

    private val before = rankings("A.NS,0.6,70,100,0.01", "B.NS,0.5,60,100,0.01")

    @Test
    fun `nothing changed means nothing to report`() {
        val none = changes(before, before, "A.NS", "F1.NS")
        assertTrue(none.newPicks.isEmpty())
        assertTrue(none.watchlist.isEmpty())
    }

    @Test
    fun `only stocks new to the visible picks are reported`() {
        val after = rankings("A.NS,0.6,50,101,0.01", "B.NS,0.5,60,101,0.01")
        assertEquals(listOf("B.NS"), changes(before, after).newPicks.map(Stock::symbol))
    }

    @Test
    fun `watched stocks report joining, leaving and big moves`() {
        val after = rankings("A.NS,0.05,70,94,-0.06", "B.NS,0.5,60,101,0.01", "C.NS,0.6,65,100,0.0")
        val result = changes(before, after, "A.NS", "B.NS", "C.NS", "GONE.NS").watchlist
        assertEquals(
            listOf("A: left the shortlist, down 6.0% to ₹94.00", "C: joined the shortlist"),
            result.map { it.describe() },
        )
    }

    @Test
    fun `the same session published twice does not repeat a big move`() {
        val moved = rankings("A.NS,0.6,70,106,0.06", "B.NS,0.5,60,100,0.01")
        assertEquals("A: up 6.0% to ₹106.00", changes(before, moved, "A.NS").watchlist.single().describe())
        assertTrue(changes(moved, moved, "A.NS").watchlist.isEmpty())
    }

    @Test
    fun `price date is optional`() {
        val json = """{"generated_at":"2026-12-24T12:30:00Z","n_scored":1,"prices_through":%s}"""
        assertEquals(LocalDate.of(2026, 12, 24), parseMeta(json.format("\"2026-12-24\"")).pricesThrough)
        assertNull(parseMeta(json.format("null")).pricesThrough)
    }
}
