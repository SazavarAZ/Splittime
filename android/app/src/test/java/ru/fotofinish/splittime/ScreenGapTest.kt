package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.Competition
import ru.fotofinish.splittime.protocol.FisTime
import ru.fotofinish.splittime.protocol.FisXml
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.ModeChoice
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.RosterSource
import ru.fotofinish.splittime.protocol.ShownProtocol
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.TodayRoster

class ScreenGapTest {
    @Test
    fun emptyCourseModeChangeDoesNotHoldStart() {
        val empty = ModeChoice.step(same = false, sensorMode = 0, want = 1, courseEmpty = true, watching = false, switching = false)
        assertEquals(0L, empty.holdMs)
        assertFalse(empty.clearCourse)
        val occupied = ModeChoice.step(same = false, sensorMode = 0, want = 1, courseEmpty = false, watching = false, switching = false)
        assertEquals(7_000L, occupied.holdMs)
        assertTrue(occupied.clearCourse)
    }

    @Test
    fun laterAttemptMarksNewBibsAsJoined() {
        val meet = Competition("id", "Клуб", 2, 0, listOf(1), run = 2)
        val next = meet.withStartList(listOf(1, 7))
        assertEquals(2, next.joined[7])
        assertNull(next.joined[1])
        val first = meet.copy(run = 1).withStartList(listOf(1, 7))
        assertTrue(first.joined.isEmpty())
    }

    @Test
    fun pasteWritesOneList() {
        val roster = TodayRoster()
        roster.upsert(Athlete(1, "Иванов", "Иван", 2012, Gender.MALE))
        val wrote = roster.writeMaster(listOf(Athlete(2, "Петров", "Пётр", 2013, Gender.MALE)))
        assertEquals(1, wrote)
        assertEquals(listOf(1), roster.today.map { it.bib })
        assertEquals(listOf(1, 2), roster.master.map { it.bib })
        roster.writeToday(listOf(Athlete(3, "Сидоров", "Сидор", 2014, Gender.MALE)))
        assertEquals(listOf(1, 3), roster.today.map { it.bib })
        assertFalse(roster.master.any { it.bib == 3 })
        roster.addSaved("Группа 2014")
        assertEquals(RosterSource.SAVED, roster.source)
        roster.writeSaved(roster.selectedSaved!!, listOf(Athlete(4, "Орлов", "Олег", 2014, Gender.MALE)), replace = false)
        assertEquals(listOf(4), roster.activePeople().map { it.bib })
        assertEquals(listOf(1, 3), roster.today.map { it.bib })
        assertFalse(roster.master.any { it.bib == 4 })
    }

    @Test
    fun deletedJournalLineDoesNotReturn() {
        val now = 1_700_000_000_000L
        val old = now - 700_000L
        val console = JudgeConsole { now }
        console.ingest("@rec 4 $old 7 31.48")
        assertEquals(1, console.results.size)
        console.deleteResult(console.results.single().id)
        assertTrue(console.results.isEmpty())
        console.ingest("@rec 4 $old 7 31.48")
        assertTrue(console.results.isEmpty())
        assertTrue(console.wasDeleted(4, "31.48", old))
    }

    @Test
    fun protocolChipsFollowTheShownKinds() {
        val day = 1_700_000_000_000L
        val one = listOf(row(1, day, 1, 30.0, "Слалом"))
        val chips = ShownProtocol.chips(one)
        RaceVariant.entries.forEach { kind -> assertTrue(chips.contains(kind.title)) }
        assertTrue(chips.contains("Все виды"))
        val both = one + row(2, day + 1, 2, 31.0, "Гигант") + row(3, day + 2, 3, 12.0, "Журнал моста")
        val many = ShownProtocol.chips(both)
        assertFalse(many.contains("Все виды"))
        assertTrue(many.contains("Журнал моста"))
        assertEquals(listOf(3L), ShownProtocol.ranked(both, "Журнал моста").map { it.id })
    }

    @Test
    fun lastRiderDnfWaitsOutTheUndoWindow() {
        val now = 1_700_000_000_000L
        val console = JudgeConsole { now }
        console.linkReady = true
        console.course.add(Starter(4, now - 20_000, now - 20_000))
        val sent = console.recordDnf(4)
        assertFalse(sent.contains(Cmd.reset))
        assertEquals("DNF", console.results.single().display)
    }

    @Test
    fun fisUsesHundredthsAndTheSumOfTwoBest() {
        assertEquals(31.47, FisTime.hundredths(31.479), 0.0)
        val at = 1_700_000_000_000L
        val rows = listOf(
            row(1, at, 7, 31.479, "Гигант"),
            row(2, at + 1, 7, 40.0, "Гигант"),
            row(3, at + 2, 7, 50.0, "Гигант"),
            row(4, at, 8, 20.0, "Гигант"),
        )
        val summed = FisXml.make(rows, { null }, at, bySum = true)
        assertTrue(summed.contains("<Totaltime>1:11.47</Totaltime>"))
        assertTrue(summed.contains("<Timerun1>31.47</Timerun1>"))
        val single = FisXml.make(listOf(row(1, at, 7, 31.479, "Гигант")), { null }, at, bySum = true)
        assertTrue(single.contains("<Totaltime>31.47</Totaltime>"))
    }

    private fun row(id: Long, at: Long, bib: Int, seconds: Double, mode: String) = ProtocolEntry(
        id = id,
        at = at,
        bib = bib,
        seconds = seconds,
        display = "%.2f".format(seconds),
        raw = "",
        manual = false,
        note = "",
        mode = mode,
        bridgeSeq = null,
        demo = false,
    )
}
