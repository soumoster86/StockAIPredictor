package com.soumoster.stockai

import com.soumoster.stockai.data.Backup
import com.soumoster.stockai.data.Filters
import com.soumoster.stockai.data.MAX_CAPITAL
import com.soumoster.stockai.data.NotificationSettings
import com.soumoster.stockai.data.Sizing
import com.soumoster.stockai.data.ThemeMode
import com.soumoster.stockai.data.initials
import com.soumoster.stockai.data.parseBackup
import com.soumoster.stockai.data.profileName
import com.soumoster.stockai.data.toJson
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    @Test
    fun `everything comes back as it was saved`() {
        val saved = Backup(
            watchlist = setOf("M&M.NS", "SBC.NS"),
            filters = Filters(7, 6.5, 25.0, skipTightBand = false, requireEdge = true, show = 12),
            sizing = Sizing(750_000, 1.75),
            notifications = NotificationSettings(picks = true, watchlist = false),
            theme = ThemeMode.LIGHT,
            name = "Zoë \"Z\" D’Souza",
            photo = byteArrayOf(0, -1, 127),
        )
        val back = parseBackup(saved.toJson())
        assertEquals(saved.watchlist, back.watchlist)
        assertEquals(saved.filters, back.filters)
        assertEquals(saved.sizing, back.sizing)
        assertEquals(saved.notifications, back.notifications)
        assertEquals(saved.theme, back.theme)
        assertEquals(saved.name, back.name)
        assertArrayEquals(saved.photo, back.photo)
    }

    @Test
    fun `an empty profile stays empty`() {
        val back = parseBackup(
            Backup(emptySet(), Filters(), Sizing(), NotificationSettings(), ThemeMode.DARK, null, null).toJson(),
        )
        assertNull(back.name)
        assertNull(back.photo)
        assertTrue(back.watchlist.isEmpty())
    }

    @Test
    fun `other files and newer backups are refused`() {
        for (text in listOf("", "PK\u0003\u0004", "[]", "{}", """{"app":"expense"}""")) {
            assertThrows(IOException::class.java) { parseBackup(text) }
        }
        val newer = assertThrows(IOException::class.java) { parseBackup("""{"app":"stockai-screener","version":2}""") }
        assertTrue(newer.message!!.contains("newer"))
    }

    @Test
    fun `missing and impossible values become usable ones`() {
        val back = parseBackup(
            """{"app":"stockai-screener","version":1,"watchlist":["", "A.NS", null],
            "filters":{"topPercent":900,"maxRisk":-4,"minTurnoverCr":"x","show":0},
            "sizing":{"capital":-5,"riskPercent":80},"theme":"PINK","profile":{"name":"  ","photo":"%%%"}}""",
        )
        assertEquals(Filters(topPercent = 20, maxRisk = 3.0, show = 3), back.filters)
        assertEquals(Sizing(1, 3.0), back.sizing)
        assertEquals(ThemeMode.DARK, back.theme)
        assertEquals(setOf("A.NS"), back.watchlist)
        assertNull(back.name)
        assertNull(back.photo)
        assertEquals(MAX_CAPITAL, parseBackup("""{"app":"stockai-screener","sizing":{"capital":99999999999999}}""").sizing.capital)
    }

    @Test
    fun `names are tidied and shortened to initials`() {
        assertEquals("Asha Rao", profileName("  Asha   Rao "))
        assertNull(profileName("   "))
        assertEquals(40, profileName("x".repeat(60))!!.length)
        assertEquals("AR", initials("asha k rao"))
        assertEquals("A", initials("Asha"))
        assertEquals("😀B", initials("😀 bee"))
    }
}
