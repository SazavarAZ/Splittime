package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.TrainingBoard

class TrainingBoardTest {
    @Test
    fun boardHasTheIphoneSummaryAndCompareOrder() {
        val rows = listOf(
            entry(1, 1_000, 12, 40.0, "40.00"),
            entry(2, 2_000, 7, 31.0, "31.00"),
            entry(3, 3_000, 12, 36.0, "36.00"),
            entry(4, 4_000, 7, null, "DNF"),
            entry(5, 5_000, 3, null, "DNS"),
            entry(6, 6_000, Cmd.TRIAL_BIB, 9.0, "9.00"),
        )
        val board = TrainingBoard.of(rows) { if (it == 12) "Иванова" else null }
        assertEquals(4, board.attempts)
        assertEquals(3, board.athleteCount)
        assertEquals(1, board.dnf)
        assertEquals(31.0, board.bestSeconds!!, 0.001)
        assertEquals(7, board.bestBib)
        assertEquals(35.666, board.average!!, 0.01)
        assertEquals(36.0, board.median!!, 0.001)
        assertTrue(board.spread!! > 0)
        val ranked = board.ranked(false)
        assertEquals(7, ranked.first().bib)
        assertEquals(2, ranked.first().attempts)
        assertEquals(31.0, ranked.first().best!!, 0.001)
        assertEquals("Иванова", ranked[1].name)
        assertEquals(76.0, ranked[1].twoRunSum!!, 0.001)
        assertEquals(-4.0, ranked[1].trend!!, 0.001)
        assertNull(ranked.last().best)
        assertTrue(board.hasTwoRuns)
    }

    private fun entry(id: Long, at: Long, bib: Int, seconds: Double?, display: String) = ProtocolEntry(
        id = id,
        at = at,
        bib = bib,
        seconds = seconds,
        display = display,
        raw = display,
        manual = false,
        note = "",
        mode = "Лыжи",
        bridgeSeq = null,
        demo = false,
    )
}
