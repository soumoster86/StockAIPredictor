package com.soumoster.stockai

import com.soumoster.stockai.data.MismatchedRankingsException
import com.soumoster.stockai.data.RankingsRepository
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RankingsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val requests = mutableListOf<String>()
    private var meta = meta("2026-12-23T19:00:00Z", 2)
    private var csv = "Symbol,Probability Up\nA.NS,0.4\nB.NS,0.5\n"
    private var offline = false
    private lateinit var repository: RankingsRepository

    private fun meta(time: String, scored: Int) = """{"generated_at":"$time","n_scored":$scored,"n_requested":9}"""

    /** A new instance starts with nothing in memory, like a restarted app. */
    private fun newRepository() =
        RankingsRepository(File(folder.root, "rankings"), "https://example.test") { url ->
            if (offline) throw IOException("offline")
            requests += url.substringAfterLast('/')
            if (url.endsWith(".json")) meta else csv
        }

    private fun saved() = newRepository().apply { loadCached() }.rankings.value

    @Before
    fun setUp() {
        repository = newRepository()
    }

    @Test
    fun `downloads, then reads the saved copy offline`() {
        assertNull(saved())
        val first = repository.refresh()
        assertNull(first.previous)
        assertTrue(first.isNew)
        assertSame(first.current, repository.rankings.value)
        offline = true
        assertEquals(first.current, saved())
        assertThrows(IOException::class.java) { repository.refresh() }
        assertEquals(first.current, saved())
    }

    @Test
    fun `skips the CSV when nothing is new`() {
        repository.refresh()
        requests.clear()
        assertFalse(newRepository().refresh().isNew)
        assertEquals(listOf("rankings_meta.json"), requests)
    }

    @Test
    fun `a restarted app compares new rankings with the saved ones`() {
        val first = repository.refresh().current
        meta = meta("2026-12-24T19:00:00Z", 2)
        val update = newRepository().refresh()
        assertEquals(first, update.previous)
        assertTrue(update.isNew)
    }

    @Test
    fun `a half-published update keeps the saved copy`() {
        val first = repository.refresh().current
        meta = meta("2026-12-24T19:00:00Z", 3)
        assertThrows(MismatchedRankingsException::class.java) { repository.refresh() }
        assertEquals(first, saved())
        assertSame(first, repository.rankings.value)
        csv += "C.NS,0.6\n"
        assertEquals(3, repository.refresh().current.stocks.size)
    }

    @Test
    fun `a damaged saved copy is ignored`() {
        repository.refresh()
        File(folder.root, "rankings/rankings_meta.json").writeText("{")
        assertNull(saved())
        assertTrue(newRepository().refresh().isNew)
    }
}
