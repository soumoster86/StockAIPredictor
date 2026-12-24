package com.soumoster.stockai

import com.soumoster.stockai.data.MethodResult
import com.soumoster.stockai.data.Rankings
import com.soumoster.stockai.data.RankingsMeta
import com.soumoster.stockai.data.TrackRecordRepository
import com.soumoster.stockai.data.Verdict
import com.soumoster.stockai.data.parseTrackRecord
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackRecordTest {
    @get:Rule
    val folder = TemporaryFolder()

    // Cut from a file written by scripts/update_track_record.py.
    private val sample = checkNotNull(javaClass.getResource("/track_record_sample.json")).readText()
    private var served: String? = sample
    private var downloads = 0

    private fun repository() = TrackRecordRepository(folder.root, "https://example.test") {
        downloads++
        served ?: throw IOException("offline")
    }

    private fun rankings(generatedAt: String) =
        Rankings(RankingsMeta(Instant.parse(generatedAt), 0, 0, null), emptyList())

    @Test
    fun `reads the file the nightly job writes`() {
        val record = parseTrackRecord(sample)
        assertEquals(LocalDate.of(2026, 10, 5), record.firstBuy)
        assertEquals(8 to 10, record.topN to record.holdSessions)
        assertEquals(-0.02457, record.totalReturn, 0.0)
        assertEquals(0.08151, record.totalNifty, 0.0)
        assertEquals(Verdict.TOO_EARLY, record.verdict)
        assertEquals(6, record.curve.size)
        assertEquals("DELHIVERY", record.picks.first().ticker)
    }

    @Test
    fun `reads results by ranking method when present`() {
        assertEquals(emptyList<MethodResult>(), parseTrackRecord(sample).methods)
        val method = """{"method":"Momentum","first_buy":"2026-12-28","last":"2027-01-08","closed":8,
            "total_return":0.02,"total_nifty":0.01}"""
        val record = parseTrackRecord(sample.replaceFirst("\"curve\":", "\"methods\": [$method], \"curve\":"))
        assertEquals("Momentum" to 8, record.methods.single().let { it.method to it.closed })
        assertEquals(LocalDate.of(2027, 1, 8), record.methods.single().last)
    }

    @Test
    fun `averages are missing until a pick has finished`() {
        val record = parseTrackRecord(sample.replace(Regex(""""(avg_\w+|beat_nifty)": [-\d.]+"""), "\"$1\": null"))
        assertNull(record.averageReturn)
        assertNull(record.beatNifty)
    }

    @Test
    fun `downloads only when the rankings are newer`() {
        val updated = parseTrackRecord(sample).updatedAt
        val first = repository()
        first.refresh(rankings(updated.minusSeconds(60).toString()))
        first.refresh(rankings(updated.minusSeconds(60).toString()))
        assertEquals(1, downloads)
        repository().refresh(rankings(updated.minusSeconds(60).toString())) // restarted app
        assertEquals(1, downloads)
        first.refresh(rankings(updated.plusSeconds(60).toString()))
        assertEquals(2, downloads)
    }

    @Test
    fun `a failed or unreadable download keeps the saved record`() {
        val first = repository()
        first.refresh(rankings("2026-12-24T07:00:00Z"))
        val saved = first.record.value
        for (bad in listOf(null, "404: Not Found", "{}")) {
            served = bad
            assertThrows(Exception::class.java) { first.refresh(rankings("2027-01-01T07:00:00Z")) }
            assertEquals(saved, first.record.value)
            assertEquals(saved, repository().apply { loadCached() }.record.value)
        }
    }
}
