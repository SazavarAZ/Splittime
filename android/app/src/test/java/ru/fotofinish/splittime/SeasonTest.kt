package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.Season
import ru.fotofinish.splittime.protocol.StartListBook
import ru.fotofinish.splittime.protocol.TodayRoster

class SeasonTest {
    private val days = mapOf(
        1 to mapOf("2026-12-01 10:00:00|ГС" to 33.0, "2026-12-02 10:00:00|ГС" to 31.5, "2026-12-03 10:00:00|ГС" to 40.0),
        2 to mapOf("2026-12-01 10:00:00|ГС" to 30.0, "2026-12-02 10:00:00|ГС" to 30.0),
        3 to mapOf("2026-12-03 10:00:00|ГС" to 20.0),
    )

    @Test
    fun peerAndGapsByCommonTrainings() {
        val series = Season.compute(1, days, mapOf(1 to 2014, 2 to 2014, 3 to 2012), null)
        assertEquals(2, series.ref)
        assertEquals(listOf(10.0, 5.0), series.gaps.map { Math.round(it.second * 1000) / 1000.0 })
    }

    @Test
    fun coachChoiceWinsAndNoPeerMeansNoRef() {
        assertEquals(3, Season.compute(1, days, mapOf(1 to 2014, 2 to 2014), 3).ref)
        assertNull(Season.compute(1, days, mapOf(1 to 2014), null).ref)
    }

    @Test
    fun demoOnlyWithoutRealResults() {
        assertTrue(Season.days(1, emptyMap(), days).second)
        assertTrue(!Season.days(1, mapOf(9 to mapOf("d|ГС" to 1.0)), days).second)
    }

    @Test
    fun summaryLikeIphone() {
        assertEquals(
            "Отставание от Иванов Пётр в тех же тренировках (2 трен.): сейчас +5,0 %. Ниже пунктира — быстрее ориентира.",
            Season.summary("Иванов Пётр", 2, 5.0, false),
        )
    }

    @Test
    fun csvFromRussianExcel() {
        val text = "№;Фамилия;Имя;Год;Пол\r\n7;Иванов;Пётр;2014;М\r\n"
        for (bytes in listOf(text.toByteArray(charset("windows-1251")), ("﻿$text").toByteArray())) {
            val found = StartListBook.preview(StartListBook.table(bytes)).athletes
            assertEquals(listOf("Иванов Пётр"), found.map { it.name })
            assertEquals(7, found.first().bib)
        }
    }

    @Test
    fun importKeepsNumbersFromFile() {
        val table = StartListBook.table("№;Фамилия;Имя;Год\n;Тестова;Анна;2015\n4;Болотов;Максим;2018\n3;Петров;Иван;2017\n3;Сидоров;Олег;2017".toByteArray())
        val found = StartListBook.preview(table, taken = setOf(1, 2, 4))
        assertEquals(listOf(5, 4, 3, 6), found.athletes.map { it.bib })
        assertEquals(listOf(5, 6), found.assignedBibs)
    }

    @Test
    fun patronymicDroppedAndGenderFromGroup() {
        val found = StartListBook.preview(StartListBook.table("№;ФИО;Год;Группа\n5;Ким Саша Олеговна;2014;Девушки 2014".toByteArray())).athletes.single()
        assertEquals("Ким Саша", found.name)
        assertEquals(Gender.FEMALE, found.gender)
    }

    @Test
    fun importWithoutHeader() {
        val found = StartListBook.preview(StartListBook.table("7; Иванов; Пётр; 2014; М; II; СШОР".toByteArray())).athletes.single()
        assertEquals("007 Иванов Пётр II СШОР", "%03d %s %s %s".format(found.bib, found.name, found.rank, found.club))
    }

    @Test
    fun sampleListIsSelected() {
        val roster = TodayRoster()
        roster.master += Athlete(1, "А", "Б", 2014, Gender.MALE)
        roster.addSample()
        assertEquals(6, roster.activePeople().size)
        assertEquals(1, roster.master.size)
    }
}
