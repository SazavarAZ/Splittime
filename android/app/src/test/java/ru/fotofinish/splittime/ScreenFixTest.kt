package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.BoardPool
import ru.fotofinish.splittime.protocol.BridgeSensorState
import ru.fotofinish.splittime.protocol.ClipCard
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.ModeChoice
import ru.fotofinish.splittime.protocol.ParentsLink
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ProtocolWindow
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.StartQueue
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.TrainingBounds

class ScreenFixTest {
    @Test
    fun boardUsesThisTrainingAndThisMode() {
        val day = TrainingBounds.startOfDay(1_700_000_000_000L)
        val morning = day + 9 * 3_600_000L
        val evening = day + 18 * 3_600_000L
        val bounds = TrainingBounds(
            listOf(
                TrainingBounds.Span(morning, morning + 3_600_000L),
                TrainingBounds.Span(evening, evening + 3_600_000L),
            ),
            currentStart = null,
            currentEnd = null,
        )
        val rows = listOf(
            finish(1, day - 3_600_000L, "Лыжи / сноуборд", 40.0),
            finish(2, morning + 1_000L, "Лыжи / сноуборд", 30.0),
            finish(3, evening + 1_000L, "Челночный бег", 12.0),
            finish(4, evening + 2_000L, "Лыжи / сноуборд", 31.0),
        )
        val shown = BoardPool.of(rows, "Лыжи / сноуборд", null, null, bounds, evening + 3_000L)
        assertEquals(listOf(4L), shown.map { it.id })
        val open = BoardPool.of(rows, "Лыжи / сноуборд", morning, null, bounds, evening + 3_000L)
        assertEquals(listOf(2L, 4L), open.map { it.id })
        assertEquals("31.00", BoardPool.shown(shown.single(), BoardPool.Metric.TIME))
        assertEquals("3.48", BoardPool.shown(shown.single(), BoardPool.Metric.SPEED))
    }

    @Test
    fun protocolOpensOnTheCurrentTrainingAndFollowsAnEmptyStart() {
        val yesterday = 1_700_000_000_000L
        val empty = ProtocolWindow.opening(null, false, false, yesterday)
        assertFalse(empty.current)
        assertEquals(yesterday, empty.day)
        assertEquals(yesterday, empty.autoDay)
        val started = ProtocolWindow.opening(yesterday, false, false, yesterday)
        assertTrue(started.current)
        assertNull(started.autoDay)
        val moved = ProtocolWindow.follow(empty, false, yesterday, true, false, false)
        assertTrue(moved.current)
        assertNull(moved.autoDay)
        val kept = ProtocolWindow.follow(empty, true, yesterday, true, false, false)
        assertFalse(kept.current)
        val ski = finish(1, yesterday, "Лыжи / сноуборд", 30.0)
        val shuttle = finish(2, yesterday + 1_000L, "Челночный бег", 9.0)
        assertEquals(listOf(yesterday + 1_000L), ProtocolWindow.partTimes(listOf(ski, shuttle), "Челночный бег"))
        assertEquals(2, ProtocolWindow.partTimes(listOf(ski, shuttle), "Все").size)
    }

    @Test
    fun startQueueLabelsAndPool() {
        val people = listOf(
            Athlete(3, "Петров", "Пётр", 2014, Gender.MALE),
            Athlete(1, "Иванов", "Иван", 2014, Gender.MALE),
            Athlete(2, "Соколова", "Анна", 2015, Gender.FEMALE),
        )
        assertEquals("Весь список «Все спортсмены»", StartQueue.button(null))
        assertEquals("Вся группа «Ж, 2015 г.р.»", StartQueue.button("Ж, 2015 г.р."))
        assertEquals(listOf(1, 3), StartQueue.fill(people, "М, 2014 г.р."))
        assertEquals(listOf(3), StartQueue.pool(people, "М, 2014 г.р.", listOf(1)).map { it.bib })
    }

    @Test
    fun watchingClearsTheCourseWithoutASensorCommand() {
        val step = ModeChoice.step(false, 1, 2, false, watching = true, switching = false)
        assertTrue(step.clearCourse)
        assertFalse(step.send)
        val same = ModeChoice.step(true, 1, 1, false, watching = true, switching = false)
        assertFalse(same.clearCourse)
        val c = JudgeConsole { 1_700_000_000_000L }
        c.role = PhoneRole.WATCH
        c.course.add(Starter(7, 1_000L))
        assertTrue(c.clearCourse().isEmpty())
        assertTrue(c.course.isEmpty())
    }

    @Test
    fun secondFinishOnAClosedLaneKeepsTheFirstTime() {
        val c = JudgeConsole { 1_700_000_000_000L }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("HC-06")
        c.sensorConfig = SensorConfig(number = 1, total = 2, mode = 3, version = "3.3")
        c.variant = RaceVariant.PARALLEL
        c.heat.setBib(7, 1)
        c.heat.setBib(8, 2)
        c.ingest("Fin2: 00-00-10-00")
        val lane = c.heat.lanes.first { it.id == 1 }
        val seconds = lane.seconds
        val id = lane.resultId
        c.ingest("Fin2: 00-00-12-00")
        val kept = c.heat.lanes.first { it.id == 1 }
        assertEquals(seconds, kept.seconds)
        assertEquals(id, kept.resultId)
        assertEquals("у дорожки уже есть финиш в этом заезде", c.results.last().note)
        assertEquals(7, c.results.last().bib)
        assertNull(c.results.last().lane)
    }

    @Test
    fun parentsLinkAndClipCardSkipTheLocalAddressAndTheFileName() {
        assertEquals(
            "https://storage.yandexcloud.net/bucket/live/index.html",
            ParentsLink.url("bucket", "Live"),
        )
        assertNull(ParentsLink.url("  ", "live"))
        assertEquals("№ 007 · Иванов", ClipCard.title(7, "Иванов"))
        assertEquals("без номера", ClipCard.title(null, "  "))
        assertFalse(ClipCard.title(7, "Иванов").contains(".mp4"))
    }

    private fun finish(id: Long, at: Long, mode: String, seconds: Double) = ProtocolEntry(
        id = id,
        at = at,
        bib = id.toInt(),
        seconds = seconds,
        display = "%.2f".format(java.util.Locale.US, seconds),
        raw = "Fin",
        manual = false,
        note = "",
        mode = mode,
        bridgeSeq = null,
        demo = false,
    )
}
