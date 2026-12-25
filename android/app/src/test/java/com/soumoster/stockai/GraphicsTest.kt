package com.soumoster.stockai

import com.soumoster.stockai.data.Exclusion
import com.soumoster.stockai.data.Filters
import com.soumoster.stockai.ui.position
import com.soumoster.stockai.ui.riskSegments
import com.soumoster.stockai.ui.shortlistChecks
import org.junit.Assert.assertEquals
import org.junit.Test

class GraphicsTest {
    @Test
    fun `a price outside its levels stays on the rail`() {
        assertEquals(0.25f, position(105.0, 100.0, 120.0))
        assertEquals(0f, position(90.0, 100.0, 120.0))
        assertEquals(1f, position(130.0, 100.0, 120.0))
        assertEquals(0.5f, position(100.0, 100.0, 100.0))
    }

    @Test
    fun `risk fills whole blocks out of ten`() {
        assertEquals(6, riskSegments(6.2))
        assertEquals(0, riskSegments(-1.0))
        assertEquals(10, riskSegments(12.0))
    }

    @Test
    fun `every reason a stock is left out shows as a failed check`() {
        val strict = Filters(requireEdge = true)
        for (byMomentum in listOf(true, false)) {
            val entry = if (byMomentum) Exclusion.MOMENTUM else Exclusion.PROBABILITY
            val all = setOf(entry, Exclusion.RISK, Exclusion.TURNOVER, Exclusion.PRICE_BAND, Exclusion.EDGE)
            assertEquals(listOf(false, false, false, false, false), shortlistChecks(all, byMomentum, strict).map { it.first })
            assertEquals(List(5) { true }, shortlistChecks(emptySet(), byMomentum, strict).map { it.first })
        }
    }

    @Test
    fun `filters that are off are not listed`() {
        val loose = Filters(minTurnoverCr = 0.0, skipTightBand = false)
        assertEquals(2, shortlistChecks(emptySet(), true, loose).size)
    }
}
