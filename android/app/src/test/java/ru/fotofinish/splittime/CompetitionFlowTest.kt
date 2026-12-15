package ru.fotofinish.splittime

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Bracket
import ru.fotofinish.splittime.protocol.Competition
import ru.fotofinish.splittime.protocol.CompetitionRules
import ru.fotofinish.splittime.protocol.HeatEntry
import ru.fotofinish.splittime.protocol.HeatOutcome
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.KnockoutFormat
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.ui.conditionsValue
import ru.fotofinish.splittime.ui.heatLane

class CompetitionFlowTest {
    private var time = 1_700_000_000_000L
    private fun console(attempts: Int = 2, best: Boolean = false, list: List<Int> = listOf(1, 2, 3)) = JudgeConsole { time++ }.apply {
        competition = Competition("c1", "Кубок", attempts, 0, list, ranksByBest = best, format = "parallel")
    }

    @Test
    fun missedAttemptIsWrittenIntoTheChosenRun() {
        val c = console()
        c.competition = c.competition!!.copy(run = 2)
        assertTrue(c.addCompetitionResult(2, 1, "31.47"))
        val row = c.results.single()
        assertEquals(1, row.run)
        assertEquals("c1", row.competitionId)
        assertTrue(row.manual)
        assertEquals(31.47, row.seconds!!, 0.0001)
        assertTrue(c.addCompetitionResult(3, 1, "dnf"))
        assertEquals("DNF", c.results.first { it.bib == 3 }.display)
        assertFalse(c.addCompetitionResult(3, 1, "быстро"))
        assertFalse(c.addCompetitionResult(3, 5, "31.0"))
        c.role = PhoneRole.WATCH
        assertFalse(c.addCompetitionResult(1, 1, "31.0"))
    }

    @Test
    fun rerunReturnsTheAthleteToTheQueue() {
        val c = console()
        c.addCompetitionResult(1, 1, "30.00")
        val meet = c.competition!!
        assertEquals(listOf(2, 3), CompetitionRules.waiting(meet, c.results, emptyList()))
        assertTrue(c.markRerun(c.results.single().id))
        assertEquals(listOf(1, 2, 3), CompetitionRules.waiting(meet, c.results, emptyList()))
        assertNull(c.results.single().competitionId)
        assertTrue(c.results.single().note.contains("перезаезд: попытка 1"))
    }

    @Test
    fun seedingFollowsTheQualificationTotal() {
        val c = console()
        c.addCompetitionResult(1, 1, "30.00")
        c.addCompetitionResult(1, 2, "33.00")
        c.addCompetitionResult(2, 1, "31.00")
        c.addCompetitionResult(2, 2, "31.50")
        c.addCompetitionResult(3, 1, "29.00")
        val groups = { bib: Int -> if (bib == 1) "М" else "Ж" }
        assertEquals(listOf(2, 1), CompetitionRules.qualification(c.competition!!, c.results, groups))
        val best = c.competition!!.copy(ranksByBest = true)
        assertEquals(listOf(3, 1, 2), CompetitionRules.qualification(best, c.results, groups))
    }

    @Test
    fun seedingWithoutCompetitionUsesTheLastDisciplineOnly() {
        val rows = listOf(row(1, 1, 9.8, "Челнок"), row(2, 2, 32.0, "Лыжи"), row(3, 3, 31.0, "Лыжи"), row(4, 2, 30.5, "Лыжи"), row(5, 999, 5.0, "Лыжи"), row(6, 7, 1.0, "Лыжи", demo = true))
        assertEquals(listOf(2, 3), CompetitionRules.seeds(rows))
        assertEquals(emptyList<Int>(), CompetitionRules.seeds(emptyList()))
    }

    @Test
    fun competitionAndBracketSurviveARestart() {
        val gson = Gson()
        val meet = Competition("c1", "Кубок", 3, 16, listOf(5, 4), run = 2, group = "Ж, 2014 г.р.", interval = 30, format = "cross").withStartList(listOf(5, 4, 9))
        assertEquals(meet, gson.fromJson(gson.toJson(meet), Competition::class.java))
        val grid = Bracket.make(KnockoutFormat.PARALLEL, listOf(1, 2, 3, 4), 4)
        val heat = grid.rounds().first().heats.first()
        grid.outcomes[heat.id] = HeatOutcome.of(mapOf(heat.bibs[0] to HeatEntry(run1 = 20.0, run2 = 20.0), heat.bibs[1] to HeatEntry(run1 = 21.0, run2 = 21.0)))
        val back = gson.fromJson(gson.toJson(grid), Bracket::class.java)
        assertEquals(grid.rounds(), back.rounds())
        assertEquals(heat.bibs[0], back.rounds().first().heats.first().ranking?.first())
    }

    @Test
    fun heatPreviewDoesNotTouchTheSavedBracket() {
        val grid = Bracket.make(KnockoutFormat.SNOWBOARD_CROSS, listOf(1, 2, 3, 4), 4)
        val heat = grid.rounds().first().heats.first()
        val typed = HeatOutcome.of(heat.bibs.withIndex().associate { (index, bib) -> bib to HeatEntry(place = 4 - index) })
        assertEquals(heat.bibs.reversed(), grid.preview(heat.id, typed)?.ranking)
        assertNull(grid.rounds().first().heats.first().ranking)
        assertNotEquals(grid, grid.copy(outcomes = hashMapOf(heat.id to typed)))
    }

    @Test
    fun lanesSwapInTheSecondRunAndConditionsShowTwoValues() {
        assertEquals(listOf(1, 2, 2, 1), listOf(heatLane(1, 0), heatLane(1, 1), heatLane(2, 0), heatLane(2, 1)))
        assertEquals("Склон 2, −5", conditionsValue(listOf("Склон 2", "солнце", "−5", "")))
        assertEquals("солнце", conditionsValue(listOf("", " солнце ", "", "")))
        assertEquals("добавить", conditionsValue(emptyList()))
    }

    private fun row(at: Long, bib: Int, seconds: Double, mode: String, demo: Boolean = false) = ProtocolEntry(
        id = at, at = at, bib = bib, seconds = seconds, display = "$seconds", raw = "", manual = false, note = "", mode = mode, bridgeSeq = null, demo = demo,
    )
}
