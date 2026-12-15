package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.ChartScale

class ChartScaleTest {
    @Test
    fun roundTicksLikeIphone() {
        // Снимок iPhone «№ 007»: 28.69…30.13 с подписями 28.50, 29.00, 29.50, 30.00.
        val pad = (30.13 - 28.69) * 0.15
        assertEquals(listOf(28.5, 29.0, 29.5, 30.0), ChartScale.ticks(28.69 - pad, 30.13 + pad, 4))
        assertTrue(ChartScale.ticks(0.0, 7.3, 4, cover = true).last() >= 7.3)
    }

    @Test
    fun attemptLabelsStayReadable() {
        assertEquals(listOf(1, 2, 3, 4, 5, 6), ChartScale.attempts(6))
        assertTrue(ChartScale.attempts(40).size <= 8)
    }

    @Test
    fun timeMarksAreInsideAndFew() {
        val from = 1_797_310_606_414L
        val marks = ChartScale.times(from, from + 50 * 60_000, 4)
        assertTrue(marks.isNotEmpty() && marks.size <= 5)
        assertTrue(marks.all { it in from..from + 50 * 60_000 })
    }

    @Test
    fun curveIsFlatAtTurns() {
        val m = ChartScale.monotoneSlopes(listOf(0.0, 1.0, 2.0), listOf(0.0, 5.0, 1.0))
        assertEquals(0.0, m[1], 1e-9)
    }
}
