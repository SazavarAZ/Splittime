package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.link.EditServer
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.ClipPair
import ru.fotofinish.splittime.protocol.CourseClip
import ru.fotofinish.splittime.protocol.CourseClipMatch
import ru.fotofinish.splittime.protocol.CourseOverlay
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.SharedConditions
import ru.fotofinish.splittime.protocol.SharedSession
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.TrainingBounds

class SessionAndVideoTest {
    private val base = 1_765_800_000_000L

    private fun row(id: Long, bib: Int?, finishSec: Double, seconds: Double?, splits: List<Double>? = null) = ProtocolEntry(
        id, base + (finishSec * 1000).toLong(), bib, seconds, seconds?.let { "%.2f".format(java.util.Locale.ROOT, it) } ?: "DNF", "", false, "", "Слалом", null, false,
        splits = splits,
    )

    @Test
    fun sessionSurvivesTheTripAndKeepsTheWholeCard() {
        val session = SharedSession(
            "Утро", "Анна", 5, listOf(row(1, 7, 40.0, 31.25, listOf(10.5, 20.0)), row(2, 8, 80.0, 30.0), row(3, 7, 120.0, 33.0)),
            listOf(Starter(9, base, base + 500)), SharedConditions(track = "Юг", wax = "синяя"),
            roster = listOf(Athlete(7, "Иванов", "Пётр", 2012, Gender.MALE)), today = listOf(7), trainings = listOf(TrainingBounds.Span(1, 2)),
        )
        val json = session.json()
        // Без этих полей iPhone не читает карточку и отбрасывает всю сессию.
        assertTrue(json.contains("\"rank\"") && json.contains("\"club\""))
        val back = SharedSession.decode(json)!!
        assertEquals("Утро", back.title)
        assertEquals(listOf(30.0, 31.25, 33.0), back.results.mapNotNull { it.seconds }.sorted())
        assertEquals(listOf(10.5, 20.0), back.results.first { it.bib == 7 && it.seconds == 31.25 }.splits)
        assertEquals(base + 500, back.onCourse.single().crossedAt)
        assertEquals("Трасса: Юг; Мазь / подготовка: синяя", back.conditions.summary)
        assertEquals("Иванов Пётр", back.nameOf(7))
        assertEquals(listOf(2, 1), listOf(7, 8).map { bib -> back.places().filterKeys { key -> back.results.any { it.uuid == key && it.bib == bib } }.values.single() })
        assertNull(SharedSession.decode("{}"))
        assertNull(SharedSession.decode("не json"))
    }

    @Test
    fun requestBodyIsCountedInBytes() {
        val body = "{\"by\":\"Финиш\"}".toByteArray()
        val head = "POST /edit HTTP/1.1\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray()
        assertTrue(EditServer.complete(head + body))
        assertFalse(EditServer.complete(head + body.copyOf(body.size - 3)))
        assertFalse(EditServer.complete("POST /edit".toByteArray()))
    }

    @Test
    fun clipWithABibTakesTheBestOverlapAndWithoutOneOnlyTheOnlyRun() {
        val first = row(1, 7, 40.0, 30.0)
        val second = row(2, 8, 70.0, 30.0)
        val clip = CourseClip("a.mp4", base + 12_000, 25.0)
        assertEquals(1L, CourseClipMatch.result(clip.copy(bib = 7), listOf(first, second))?.id)
        assertNull(CourseClipMatch.result(clip.copy(bib = 9), listOf(first, second)))
        // Оба заезда задевают ролик, старт не известен — чужое время не прилипает.
        assertNull(CourseClipMatch.result(clip, listOf(first, second)))
        assertEquals(1L, CourseClipMatch.result(clip.copy(runStart = base + 10_400), listOf(first, second))?.id)
        assertEquals(1L, CourseClipMatch.result(clip, listOf(first))?.id)
        assertEquals(listOf(clip), CourseClipMatch.clips(first, listOf(clip), listOf(first)))
    }

    @Test
    fun overlayFollowsTheRun() {
        val run = row(1, 7, 40.0, 30.0, listOf(12.0))
        val clip = CourseClip("a.mp4", base, 60.0, 7)
        val start = CourseClipMatch.runStart(clip, run)
        fun at(sec: Double) = CourseOverlay.make(clip, run, start, base + (sec * 1000).toLong(), "Иванов")
        assertEquals("старт через 5.0", at(5.0).clock)
        assertEquals("5.00", at(15.0).clock)
        assertNull(at(15.0).detail)
        assertTrue(at(23.0).detail!!.startsWith("t1 "))
        assertTrue(at(41.0).finished)
        assertEquals(at(41.0).clock, at(50.0).clock)
        assertEquals("старт не известен — время суток", CourseOverlay.make(clip, null, null, base).detail)
    }

    @Test
    fun clipsAreKeptOnDiskAndPairedByAthlete() {
        val a = CourseClip("a.mp4", base + 10_000, 30.0, 7, base + 10_000)
        val b = CourseClip("b.mp4", base + 100_000, 30.0, 7)
        val c = CourseClip("c.mp4", base + 200_000, 30.0)
        assertEquals(listOf(a, b, c), CourseClip.decode(CourseClip.encode(listOf(a, b, c))))
        assertTrue(CourseClip.decode("мусор").isEmpty())
        val rows = listOf(row(1, 7, 40.0, 30.0), row(2, 7, 131.0, 31.0))
        val pair = ClipPair.of(listOf(c, b, a), rows, TrainingBounds.none).single()
        assertEquals("a.mp4" to "b.mp4", pair.a.file to pair.b.file)
    }
}
