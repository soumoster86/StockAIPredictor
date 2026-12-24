package com.soumoster.stockai

import com.soumoster.stockai.data.Filters
import com.soumoster.stockai.data.Screen
import com.soumoster.stockai.data.parseRankings
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Kotlin shortlist must equal the Python one. See android/tools/make_fixtures.py. */
class ScreenerParityTest {
    private fun resource(name: String) =
        checkNotNull(javaClass.getResource("/$name")) { "missing $name" }.readText()

    @Test
    fun `shortlists match rank_buy_candidates`() {
        val stocks = parseRankings(resource("rankings_sample.csv"))
        val cases = JSONArray(resource("expected_shortlists.json"))
        assertTrue(cases.length() > 0)
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val filters = Filters(
                topPercent = case.getInt("topPercent"),
                maxRisk = case.getDouble("maxRisk"),
                minTurnoverCr = case.getDouble("minTurnoverCr"),
                skipTightBand = case.getBoolean("skipTightBand"),
                requireEdge = case.getBoolean("requireEdge"),
            )
            val expected = case.getJSONArray("symbols").let { a -> List(a.length(), a::getString) }
            assertEquals("$filters", expected, Screen(stocks, filters).shortlist.map { it.symbol })
        }
    }

    @Test
    fun `no stocks gives an empty shortlist`() {
        assertTrue(Screen(emptyList(), Filters()).shortlist.isEmpty())
    }
}
