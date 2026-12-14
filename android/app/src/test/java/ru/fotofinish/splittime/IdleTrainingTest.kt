package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.IdleTraining
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.TrainingBounds

class IdleTrainingTest {
    private val start = 1_000_000L
    private val hour = 3_600_000L

    private fun row(id: Long, at: Long, seconds: Double = 30.0, demo: Boolean = false, competition: String? = null) =
        ProtocolEntry(
            id = id, at = at, bib = 1, seconds = seconds, display = "30.00", raw = "",
            manual = false, note = "", mode = "лыжи", bridgeSeq = null, demo = demo, competitionId = competition,
        )

    @Test
    fun idleEndsAtTheLastRideBeforeTheGap() {
        val ride = start + hour
        val now = ride + IdleTraining.LIMIT_MS + 60_000
        val idle = IdleTraining.endIfIdle(start, null, listOf(ride), now, true)
        assertTrue(idle.ended)
        assertEquals(ride, idle.end)
    }

    @Test
    fun aRideInsideTwoHoursDoesNotEndTheTraining() {
        val ride = start + hour
        val now = ride + hour
        val idle = IdleTraining.endIfIdle(start, null, listOf(ride), now, true)
        assertFalse(idle.ended)
        assertEquals(ride, idle.verified)
    }

    @Test
    fun aLateFinishInsideTwoHoursReopensTheTraining() {
        val end = start + hour
        val late = end + hour
        val reopen = IdleTraining.reopen(
            start, end, true, false, listOf(row(1, late)), emptyList(), emptyList(), end, late + 1_000,
        )
        assertTrue(reopen.reopened)
        assertNull(reopen.shiftedEnd)
    }

    @Test
    fun aForeignTrainingStopsTheReopenAndShiftsTheEnd() {
        val end = start + hour
        val late = end + 10 * 60_000
        val foreign = end + 20 * 60_000
        val past = listOf(TrainingBounds.Span(foreign, foreign + hour))
        val reopen = IdleTraining.reopen(
            start, end, true, false, listOf(row(1, late)), emptyList(), past, end, late + 1_000,
        )
        assertFalse(reopen.reopened)
        assertEquals(late, reopen.shiftedEnd)
    }

    @Test
    fun aSeriesAfterAnotherGapIsOfferedAsANewTraining() {
        val end = start + hour
        val series = end + IdleTraining.LIMIT_MS + hour
        val later = IdleTraining.runsAfter(
            start, end, true, false, listOf(row(7, series)), emptyList(), emptyList(), null, emptySet(), series + 1_000,
        )
        assertEquals(series - 30_000, later.start)
        assertEquals(listOf(7L), later.resultIds)
    }

    @Test
    fun dismissedSeriesIsNotOfferedAgain() {
        val end = start + hour
        val series = end + IdleTraining.LIMIT_MS + hour
        val later = IdleTraining.runsAfter(
            start, end, true, false, listOf(row(7, series)), emptyList(), emptyList(), series, setOf(7L), series + 1_000,
        )
        assertNull(later.start)
    }
}
