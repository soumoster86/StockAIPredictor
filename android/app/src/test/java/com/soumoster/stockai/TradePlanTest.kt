package com.soumoster.stockai

import com.soumoster.stockai.data.Position
import com.soumoster.stockai.data.SizeLimit
import com.soumoster.stockai.data.Sizing
import com.soumoster.stockai.data.Stock
import com.soumoster.stockai.data.parseRankings
import com.soumoster.stockai.data.plan
import com.soumoster.stockai.data.positionSize
import com.soumoster.stockai.ui.planBasis
import com.soumoster.stockai.ui.sizeNote
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TradePlanTest {
    private fun stock(values: String): Stock =
        parseRankings("Symbol,Probability Up,Price,To Support,To Resistance,Stop,Target\nA.NS,0.5,$values").single()

    /** The Kotlin sizes must equal the Python ones. See android/tools/make_fixtures.py. */
    @Test
    fun `sizes match position_size`() {
        val text = checkNotNull(javaClass.getResource("/expected_positions.json")).readText()
        val cases = JSONArray(text)
        assertTrue(cases.length() > 0)
        val limits = mutableSetOf<SizeLimit>()
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val position = positionSize(
                Sizing(case.getLong("capital"), case.getDouble("riskPercent")),
                case.getDouble("entry"), case.getDouble("stop"),
                case.optDouble("tradedValueCr").takeUnless(Double::isNaN),
            )
            if (case.isNull("shares")) {
                assertNull("$case", position)
                continue
            }
            val limit = when {
                case.getBoolean("cappedByLiquidity") -> SizeLimit.LIQUIDITY
                case.getBoolean("cappedByCapital") -> SizeLimit.CAPITAL
                else -> SizeLimit.RISK
            }
            limits += limit
            assertEquals(
                Position(case.getLong("shares"), case.getDouble("cost"), case.getDouble("loss"), limit), position,
            )
        }
        assertEquals("fixtures cover every limit", SizeLimit.entries.toSet(), limits)
    }

    @Test
    fun `size never rounds up to a share too many`() {
        // 1.0 / 0.1 is 10, but 0.1 is stored as slightly more than a tenth. Python says 9.
        assertEquals(9L, positionSize(Sizing(1, 100.0), 0.1, 1e-300, null)!!.shares)
    }

    @Test
    fun `says where the stop and target come from`() {
        // Support 100 and resistance 130 around a price of 110.
        val levels = stock("110,0.1,${130.0 / 110 - 1},99.5,130").plan!!
        assertTrue(levels.stopAtSupport)
        assertTrue(levels.targetAtResistance)
        assertEquals("The stop is just below support. The target is at resistance.", planBasis(levels))
        val ranges = stock("110,0.1,0.02,104,122").plan!!
        assertFalse(ranges.stopAtSupport)
        assertFalse(ranges.targetAtResistance)
        assertEquals(2.0, ranges.rewardRisk, 1e-9)
    }

    @Test
    fun `no plan without usable levels`() {
        assertNull(stock("110,0.1,0.02,,").plan)
        assertNull(stock("110,0.1,0.02,-3,130").plan)
        assertNull(stock("110,0.1,0.02,111,130").plan)
        assertNull(stock("110,0.1,0.02,100,109").plan)
        assertNull(parseRankings("Symbol,Probability Up,Price\nA.NS,0.5,110").single().plan)
    }

    @Test
    fun `explains a zero size and a cut size`() {
        val stock = stock("1000,,,900,1200")
        val plan = stock.plan!!
        fun note(sizing: Sizing, traded: Double?) =
            sizeNote(stock, plan, sizing, positionSize(sizing, plan.entry, plan.stop, traded)!!)
        assertNull(note(Sizing(), 100.0))
        assertEquals("Even one share would risk ₹100.00, more than your limit of ₹50.", note(Sizing(5_000, 1.0), 100.0))
        assertEquals("One share costs more than your capital.", note(Sizing(900, 50.0), 100.0))
        assertNotNull(note(Sizing(100_000, 30.0), 100.0))
        assertTrue(note(Sizing(), 0.1)!!.startsWith("Limited to 2% of what trades"))
        assertEquals("This stock trades too little to buy even one share safely.", note(Sizing(), 0.001))
    }
}
