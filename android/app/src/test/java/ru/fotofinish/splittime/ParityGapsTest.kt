package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.AttemptCsv
import ru.fotofinish.splittime.protocol.CourseRuns
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.ModeChoice
import ru.fotofinish.splittime.protocol.ParallelHeat
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.PultRefusal
import ru.fotofinish.splittime.protocol.SessionGlance
import ru.fotofinish.splittime.protocol.ShownProtocol
import ru.fotofinish.splittime.protocol.TodayCaption
import ru.fotofinish.splittime.protocol.TodayRoster

class ParityGapsTest {
    @Test
    fun exclusiveQueueKeepsRemovedBibsOffAndBareNumbers() {
        val roster = TodayRoster()
        roster.upsert(Athlete(1, "А", "Б", 2011, Gender.MALE))
        roster.upsert(Athlete(2, "В", "Г", 2012, Gender.FEMALE))
        roster.rememberOrder(listOf(2, 7), exclusive = true)
        assertEquals(listOf(2, 7), roster.queue().map { it.bib })
        assertEquals("", roster.queue()[1].name)
        roster.move(7, "first")
        assertEquals(listOf(7, 2), roster.queue().map { it.bib })
        roster.rememberOrder(emptyList())
        assertFalse(roster.exclusiveOrder)
        assertEquals(listOf(1, 2), roster.queue().map { it.bib })
    }

    @Test
    fun severalModesAndTheBridgeJournalAreNotOneRanking() {
        val day = 1_700_000_000_000L
        val next = day + 86_400_000L
        val rows = listOf(
            row(1, day, 1, 40.0, "Слалом"),
            row(2, next, 1, 30.0, "Слалом"),
            row(3, next + 5_000, 2, 31.0, "Гигант"),
            row(4, next + 2_000, 999, 9.0, "Слалом"),
            row(5, next + 3_000, 3, 12.0, "Журнал моста"),
            row(6, next + 4_000, 4, 11.0, "Копия · протокол на старте"),
        )
        val last = ShownProtocol.lastDay(rows)
        assertEquals(listOf(2L, 3L, 4L, 5L, 6L), last.map { it.id })
        assertEquals(listOf("Слалом", "Гигант"), ShownProtocol.modes(last))
        assertEquals("Гигант", ShownProtocol.discipline(last, "Все"))
        val ranked = ShownProtocol.ranked(last, "Слалом")
        assertEquals(listOf(2L, 4L), ranked.map { it.id })
        val onlyJournal = ShownProtocol.ranked(listOf(row(7, day, 3, 12.0, "Журнал моста")), "Все")
        assertEquals(1, onlyJournal.size)
    }

    @Test
    fun pasteOfZeroRowsIsNotASavedList() {
        val (list, skipped) = TodayRoster.parse("не строка")
        assertTrue(list.isEmpty())
        assertEquals(0, skipped)
    }

    @Test
    fun todayCaptionShowsTimePlaceAndGoal() {
        val now = 1_700_000_000_000L
        val rows = listOf(
            row(1, now, 7, 31.25, "Слалом"),
            row(2, now + 1, 8, 32.0, "Слалом"),
            row(3, now - 86_400_000L, 9, 10.0, "Слалом"),
        )
        val marks = TodayCaption.marks(listOf(7, 8, 9), rows, now)
        assertEquals(31.25, marks[7]?.best ?: 0.0, 0.001)
        assertEquals(1, marks[7]?.place)
        assertEquals(2, marks[8]?.place)
        assertNull(marks[9]?.best)
        val line = TodayCaption.line(2014, 31.25, 1, 30.0)
        assertTrue(line.contains("2014"))
        assertTrue(line.contains("сегодня"))
        assertTrue(line.contains("1 место"))
        assertTrue(line.contains("цель"))
        assertTrue(TodayCaption.line(2014, null, null, null).contains("ещё не ехал"))
    }

    @Test
    fun pultRefusalStaysTwoMinutes() {
        val now = 10_000L
        assertTrue(PultRefusal.isPult("#t", 9_000, 1_000, now))
        assertTrue(PultRefusal.isPult("#n 12", 9_000, 1_000, now))
        assertFalse(PultRefusal.isPult("#t", 5_000, 1_000, now))
        assertFalse(PultRefusal.isPult("#s", 9_000, 1_000, now))
        assertFalse(PultRefusal.isPult("#t", 9_000, 9_500, now))
        assertTrue(PultRefusal.visible(now, now + 119_000))
        assertFalse(PultRefusal.visible(now, now + 120_000))
    }

    @Test
    fun sameModeDoesNotClearOrHoldStart() {
        val same = ModeChoice.step(same = true, sensorMode = 1, want = 1, courseEmpty = false, watching = false, switching = false)
        assertFalse(same.clearCourse)
        assertFalse(same.send)
        assertEquals(0L, same.holdMs)
        val switching = ModeChoice.step(same = false, sensorMode = 1, want = 2, courseEmpty = true, watching = false, switching = true)
        assertFalse(switching.send)
        assertEquals(0L, switching.holdMs)
        val changed = ModeChoice.step(same = false, sensorMode = 1, want = 2, courseEmpty = false, watching = false, switching = false)
        assertTrue(changed.clearCourse)
        assertEquals(ModeChoice.lockMs(0), changed.holdMs)
    }

    @Test
    fun courseRunsLockAndSpeedAndMatch() {
        assertNull(CourseRuns.lock("a.mp4", "a.mp4"))
        assertEquals("a.mp4" to "b.mp4", CourseRuns.lock("a.mp4", "b.mp4"))
        val speed = CourseRuns.kmh(30.0)
        assertEquals(3.6, speed ?: 0.0, 0.001)
        val line = CourseRuns.speedLine(30.0).orEmpty()
        assertTrue(line.contains("км/ч"))
        assertTrue(line.startsWith("3"))
        val clip = CourseRuns.Clip("run.mp4", 7, 1_000, 31_000)
        val hit = row(1, 31_000, 7, 30.0, "Слалом")
        val miss = row(2, 31_000, 8, 30.0, "Слалом")
        assertEquals("run.mp4", CourseRuns.match(listOf(clip), hit)?.file)
        assertNull(CourseRuns.match(listOf(clip), miss))
    }

    @Test
    fun attemptCsvDropsTheTrialBibAndUsesOneMode() {
        val rows = listOf(
            row(1, 1_000, 7, 31.25, "Слалом"),
            row(2, 2_000, 999, 12.0, "Слалом"),
        )
        val text = AttemptCsv.text(rows, { bib -> Athlete(bib, "Иванов", "Пётр", 2012, Gender.MALE) }, "2026-12-14", "Слалом", "")
        assertTrue(text.contains("007"))
        assertFalse(text.contains("999"))
        assertTrue(text.contains("31,25"))
    }

    @Test
    fun parallelPlaceAndGap() {
        val heat = ParallelHeat()
        heat.lanes[0].seconds = 32.0
        heat.lanes[1].seconds = 30.5
        val first = heat.place(2)
        val second = heat.place(1)
        assertEquals(1, first?.first)
        assertEquals(0.0, first?.second ?: 1.0, 0.001)
        assertEquals(2, second?.first)
        assertEquals(1.5, second?.second ?: 0.0, 0.001)
    }

    @Test
    fun sessionGlanceReadsTheBridgePage() {
        val json = """{"title":"Вечер","onCourse":[{"bib":7}],"results":[{"athlete":7,"text":"31.25"}]}"""
        val text = SessionGlance.lines(json)
        assertTrue(text.contains("Вечер"))
        assertTrue(text.contains("007"))
        assertTrue(text.contains("31.25"))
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
