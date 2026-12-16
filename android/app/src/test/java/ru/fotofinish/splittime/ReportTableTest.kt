package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ReportTable

class ReportTableTest {
    private val people = listOf(
        Athlete(1, "Иванов", "Пётр", 2014, Gender.entries.first(), "II", "СШОР"),
        Athlete(2, "Петров", "Олег", 2014, Gender.entries.first()),
        Athlete(3, "Сидоров", "Лев", 2012, Gender.entries.first()),
    ).associateBy { it.bib }

    private var id = 0L
    private fun run(bib: Int?, seconds: Double?, text: String = "", manual: Boolean = false) = ProtocolEntry(
        ++id, id, bib, seconds, text, "", manual, "", "Лыжи", null, false,
    )

    private val items = listOf(
        run(1, 30.0), run(2, 30.0), run(3, 29.0), run(1, 31.0), run(2, null, "DNF"), run(3, 28.5, manual = true), run(999, 5.0), run(null, 7.0),
    )

    private fun table(grouping: String = ReportTable.GROUP, bySum: Boolean = false) = ReportTable(items, { people[it] }, bySum, grouping)

    @Test
    fun groupsRankInsideThemselvesAndTiesShareThePlace() {
        val table = table()
        assertEquals(3, table.groups.size)
        assertEquals("Без группы", table.heading(table.groups.last()))
        val tied = table.groups.first { it.rows.size == 2 }
        assertEquals(listOf<Int?>(1, 1), tied.rows.map { it.place })
        assertEquals("Иванов Пётр · II · СШОР", tied.rows.first().name)
        assertEquals(listOf("30.00", "31.00"), tied.rows.first().attempts)
        assertEquals("DNF", tied.rows.last().attempts.last())
        assertEquals(null, table.groups.last().rows.single().place)
        assertTrue(table.groups.flatMap { it.rows }.any { "28.50*" in it.attempts })
        assertFalse(table.groups.flatMap { it.rows }.any { it.bib == 999 })
    }

    @Test
    fun otherGroupingsFollowTheIphone() {
        assertEquals(listOf("2012 г. р.", "2014 г. р.", "Год рождения не указан"), table(ReportTable.AGE).groups.map { it.title })
        assertEquals(listOf(1, 2, 3, null), table(ReportTable.BIB).groups.single().rows.map { it.bib })
        val runs = table(ReportTable.RUN)
        assertEquals(listOf("Попытка 1", "Попытка 2"), runs.groups.map { it.title })
        assertEquals(listOf(1, 2, 2), runs.groups.first().rows.map { it.place })
        assertEquals(listOf(1, 2, null), runs.groups.last().rows.map { it.place })
    }

    @Test
    fun sumRankingLeavesThoseWithoutTwoRunsUnplaced() {
        val group = table(bySum = true).groups.first { it.rows.size == 2 }
        assertEquals(listOf(1 to 1, 2 to null), group.rows.map { it.bib to it.place })
    }
}
