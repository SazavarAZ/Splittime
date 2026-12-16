package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.ConditionsBook
import ru.fotofinish.splittime.protocol.DataBackup
import ru.fotofinish.splittime.protocol.SharedConditions
import ru.fotofinish.splittime.protocol.TrainingBounds
import ru.fotofinish.splittime.protocol.TrainingLog
import java.util.Calendar

/** Условия у каждой тренировки свои и целиком переезжают с копией, как на iPhone. */
class ConditionsBookTest {
    private val hour = 3600_000L
    private fun at(day: Int, h: Int, m: Int = 0) = Calendar.getInstance().run { clear(); set(2026, 11, day, h, m); timeInMillis }
    private val morning = TrainingBounds.Span(at(14, 9), at(14, 11))
    private val evening = at(14, 18)
    private fun bounds() = TrainingBounds(listOf(morning), evening, null)

    private class Store {
        var text: String? = null
        var legacy: Set<String> = emptySet()
        val book = ConditionsBook({ text }, { text = it }, { legacy }, { legacy = it })
    }

    @Test
    fun morningAndEveningAreSeparateAndSurviveTheEndOfTraining() {
        val s = Store()
        s.book.set(bounds(), at(14, 10), SharedConditions(track = "склон A"))
        s.book.set(bounds(), at(14, 19), SharedConditions(track = "склон B", note = "заметка"))
        assertEquals("склон A", s.book.at(bounds(), morning.start).track)
        // Вечерняя стала прошлой, началась новая: условия остались при своей, в новую не перешли.
        val later = TrainingBounds(listOf(morning, TrainingBounds.Span(evening, evening + hour)), at(15, 9), null)
        assertEquals("склон B", s.book.at(later, evening + 1).track)
        assertEquals("заметка", s.book.at(later, evening + 1).note)
        assertTrue(s.book.at(later, at(15, 10)).isEmpty)
        assertEquals("2026-12-14|${evening / 1000}", ConditionsBook.key(later, evening))
        assertEquals("2026-12-14|после|${morning.end / 1000}", ConditionsBook.key(later, at(14, 12)))
        assertEquals("2026-12-14", ConditionsBook.key(later, at(14, 8)))
        s.book.set(bounds(), at(14, 10), SharedConditions())
        assertFalse(s.text!!.contains("склон A"))
    }

    @Test
    fun currentConditionsBelongToTheTrainingThatEndedToday() {
        val now = at(14, 20)
        assertEquals(now, ConditionsBook.currentAt(evening, null, null, now))
        assertEquals(at(14, 19), ConditionsBook.currentAt(evening, at(14, 19, 30), at(14, 19), now))
        assertEquals(now, ConditionsBook.currentAt(at(13, 9), at(13, 11), at(13, 10), now))
    }

    @Test
    fun copyCarriesConditionsAndTrainingBounds() {
        val a = Store()
        a.book.set(bounds(), at(14, 10), SharedConditions("склон A", "солнце", "−8 °C", "LF6", "две\nстроки"))
        a.book.set(bounds(), at(14, 19), SharedConditions(track = "склон B"))
        val spans = listOf(morning.start + 123 to morning.end + 457, evening to evening + hour)
        val text = DataBackup.json(emptyList(), emptyList(), emptyList(), at(14, 20), spans, a.book.all(), a.book.legacyDays())
        val copy = DataBackup.read(text)!!
        assertEquals(a.book.all(), copy.conditions)
        assertEquals(spans, copy.trainings!!.map { it.start to it.end })
        assertEquals(emptySet<String>(), copy.legacyDays)
        // Чистый телефон: утро и вечер на месте.
        var past: String? = null
        val log = TrainingLog({ past }, { past = it })
        log.merge(copy.trainings!!, null, null)
        val b = Store()
        b.book.merge(copy.conditions, copy.legacyDays, log.past().map { it.start })
        assertEquals("две\nстроки", b.book.at(log.bounds(null, null), at(14, 10)).note)
        assertEquals("склон B", b.book.at(log.bounds(null, null), at(14, 18, 30)).track)
    }

    @Test
    fun copyDoesNotReplaceOwnConditionsAndFindsTheSameTrainingNearby() {
        val own = TrainingBounds(emptyList(), morning.start + 5 * 60_000, null)
        val other = mapOf("2026-12-14|${morning.start / 1000}" to SharedConditions(track = "чужая"))
        val s = Store()
        s.book.merge(other, emptySet(), listOf(own.currentStart!!))
        assertEquals("чужая", s.book.at(own, at(14, 10)).track)
        val mine = Store()
        mine.book.set(own, at(14, 10), SharedConditions(track = "своя"))
        mine.book.merge(other, emptySet(), listOf(own.currentStart!!))
        assertEquals("своя", mine.book.at(own, at(14, 10)).track)
    }

    @Test
    fun dayRecordsOfOldCopiesStayAsReserve() {
        val text = """{"results":[],"conditions":{"2026-12-14":{"track":"на день","weather":"","temperature":"","wax":"","note":""}}}"""
        val copy = DataBackup.read(text)!!
        assertEquals(setOf("2026-12-14"), copy.legacyDays)
        val s = Store()
        s.book.merge(copy.conditions, copy.legacyDays, emptyList())
        assertEquals("на день", s.book.at(bounds(), at(14, 10)).track)
    }

    @Test
    fun oldAndroidRecordsMoveToTheirTrainings() {
        val s = Store()
        val day = TrainingBounds.startOfDay(at(14, 9))
        s.book.adoptOld(
            mapOf("$day|${morning.start}-$day-0" to listOf("утро", "", "", "", ""), "0|" to listOf("ничья", "", "", "", "")),
            listOf("вечер", "", "", "", ""), bounds(), at(14, 20),
        )
        assertEquals("утро", s.book.at(bounds(), at(14, 10)).track)
        assertEquals("вечер", s.book.at(bounds(), at(14, 19)).track)
        assertEquals(2, s.book.all().size)
    }
}
