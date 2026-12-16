package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Announcer
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.ParallelHeat
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.StartListBook

/** Ошибки, найденные проверкой ветки ui/iphone-parity. */
class ReviewFixesTest {
    private fun timeTrial(now: () -> Long) = JudgeConsole { now() }.apply {
        variant = RaceVariant.TIME_TRIAL
        currentBib = 12
        autoIncrement = true
    }

    @Test
    fun lateJournalFinishGetsNoForeignBib() {
        val now = 50_000_000_000L
        val c = timeTrial { now }
        c.ingest("@rec 5 ${now - 5 * 60_000} 7 Fin: 00-00-31-48")
        val row = c.results.single()
        assertNull(row.bib)
        assertTrue(row.note.startsWith("Проверить номер"))
        assertEquals(12, c.currentBib)
    }

    @Test
    fun recentJournalFinishTakesCurrentBibButDoesNotAdvanceIt() {
        val now = 50_000_000_000L
        val c = timeTrial { now }
        c.ingest("@rec 5 ${now - 5_000} 7 Fin: 00-00-31-48")
        assertEquals(12, c.results.single().bib)
        assertEquals(12, c.currentBib)
    }

    @Test
    fun liveFinishAdvancesCurrentBib() {
        val c = timeTrial { 50_000_000_000L }
        c.ingest("Fin: 00-00-31-48")
        assertEquals(12, c.results.single().bib)
        assertEquals(13, c.currentBib)
    }

    @Test
    fun newPairDoesNotInheritLaneTimes() {
        val heat = ParallelHeat()
        heat.seat(mapOf(1 to 5, 2 to 8))
        heat.record(1, 30.0, "30.00", 1)
        heat.record(2, 31.0, "31.00", 2)
        val number = heat.heat
        // Та же расстановка ещё раз — время на месте.
        heat.seat(mapOf(1 to 5, 2 to 8))
        assertEquals("30.00", heat.lanes.first { it.bib == 5 }.text)
        // Спортсмены поменялись дорожками — новый заезд.
        heat.seat(mapOf(1 to 8, 2 to 5))
        assertTrue(heat.lanes.all { it.text == null && it.resultId == null })
        assertEquals(number + 1, heat.heat)
    }

    @Test
    fun onlyFreshFinishIsNews() {
        val now = 1_000_000_000L
        fun row(id: Long, at: Long, demo: Boolean = false) = ProtocolEntry(id, at, 7, 30.0, "30.00", "x", false, "", "", null, demo)
        assertTrue(Announcer.isNews(row(1, now), 0, now))
        assertFalse(Announcer.isNews(row(1, now), 1, now))
        assertFalse(Announcer.isNews(row(2, now - 11 * 60_000), 1, now))
        assertFalse(Announcer.isNews(row(2, now, demo = true), 1, now))
    }

    @Test
    fun csvKeepsQuotedCells() {
        val text = "№;Фамилия;Имя;Год;Пол;Клуб\r\n7;Иванов;Иван;2012;м;\"СШОР \"\"Снег\"\"; Москва\"\r\n"
        assertEquals("СШОР \"Снег\"; Москва", StartListBook.preview(StartListBook.table(text.toByteArray())).athletes.single().club)
        val comma = "№,Фамилия,Имя,Год,Клуб\n7,Иванов,Иван,2012,\"Снег, Москва\"\n"
        assertEquals("Снег, Москва", StartListBook.preview(StartListBook.table(comma.toByteArray())).athletes.single().club)
    }
}
