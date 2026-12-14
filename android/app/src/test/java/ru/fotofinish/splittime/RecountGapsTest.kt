package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.AthleteForm
import ru.fotofinish.splittime.protocol.AttemptCsv
import ru.fotofinish.splittime.protocol.BoardFace
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.FisXml
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LinkStrip
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ProtocolPdf
import ru.fotofinish.splittime.protocol.RadioCheck
import ru.fotofinish.splittime.protocol.RadioLevel
import ru.fotofinish.splittime.protocol.RosterTemplate
import ru.fotofinish.splittime.protocol.TodayCaption
import ru.fotofinish.splittime.protocol.TodayRoster
import ru.fotofinish.splittime.protocol.TrainingBoard
import ru.fotofinish.splittime.protocol.TrainingWorkbook

class RecountGapsTest {
    @Test
    fun bibZeroIsAcceptedAndADuplicateIsCaught() {
        assertNull(AthleteForm.problem("0", "А", "Б", "2014"))
        assertEquals("Номер 003 уже есть в списке", AthleteForm.problem("3", "А", "Б", "2014", setOf(3)))
        val roster = TodayRoster()
        assertTrue(roster.upsert(Athlete(0, "Нуль", "Ноль", 2014, Gender.MALE)))
        assertFalse(roster.upsert(Athlete(999, "Пробный", "Заезд", 2014, Gender.MALE)))
        roster.addSaved("Утро")
        roster.addSaved("Вечер")
        val first = roster.saved.first().id
        roster.useSaved()
        assertEquals(first, roster.selectedSaved)
        roster.selectedSaved = null
        roster.useSaved()
        assertNull(roster.selectedSaved)
        assertTrue(RosterTemplate.CSV.startsWith("\uFEFF№;Фамилия;Имя;Год;Пол;Разряд;Клуб;Группа"))
    }

    @Test
    fun placeUsesTheWholeSessionNotTheVisibleBibs() {
        val now = 1_700_000_000_000L
        val rows = listOf(
            row(1, now, 7, 31.25),
            row(2, now + 1, 8, 32.0),
        )
        val marks = TodayCaption.marks(listOf(8), rows, now)
        assertEquals(2, marks[8]?.place)
        assertEquals(32.0, marks[8]?.best ?: 0.0, 0.001)
    }

    @Test
    fun dsqDropsTheTimeKeepsTheCheckAndStaysOutOfTheFiles() {
        val race = JudgeConsole()
        race.results.add(row(1, 1, 7, 31.25, note = "Проверить"))
        race.results.add(row(2, 2, 8, 32.0))
        assertTrue(race.setDsq(1, true, "воротца"))
        val dsq = race.results.first { it.id == 1L }
        assertEquals("DSQ", dsq.display)
        assertNull(dsq.seconds)
        assertEquals("Проверить", dsq.note)
        val board = TrainingBoard.of(race.results)
        assertNull(board.people.first { it.bib == 7 }.best)
        assertEquals(8, board.ranked(false).first().bib)
        assertEquals(1, board.people.first { it.bib == 7 }.dsq)
        val csv = AttemptCsv.text(race.results, { null }, "сегодня", "Лыжи", "")
        assertTrue(csv.contains("DSQ"))
        assertFalse(csv.contains("31,25") || csv.contains("31.25"))
        val pdf = ProtocolPdf.standings(race.results, { "" })
        assertEquals("—", pdf.first { it.cells[1] == "007" }.cells[0])
        val grouped = ProtocolPdf.grouped(race.results, "По группам", { "" }, { "М, 2014 г.р." })
        assertTrue(grouped.any { it.cells[0] == "М, 2014 г.р." })
        val fis = FisXml.make(race.results + row(3, 3, null, null, display = "DNF"), { null }, 1_700_000_000_000L)
        assertTrue(fis.contains("Status=\"DSQ\""))
        assertTrue(fis.contains("<Bib>0</Bib>"))
        assertFalse(fis.contains("31.25"))
        val xlsx = String(TrainingWorkbook.xlsx(race.results, { null }, "сегодня", "Лыжи"), Charsets.UTF_8)
        assertTrue(xlsx.contains("DSQ"))
    }

    @Test
    fun fullBoardNamesTheLeaderAndThePersonalRecord() {
        val slow = row(1, 1, 7, 10.50, name = "Иванов")
        val fast = row(2, 2, 8, 10.00, name = "Петров")
        val pool = listOf(slow, fast)
        assertEquals("Лидер: ${ru.fotofinish.splittime.protocol.TimeFormat.format(10.0)} — № 008 · Петров", BoardFace.leaderLine(slow, pool))
        assertEquals(0.5, BoardFace.leadGap(slow, pool)!!, 0.001)
        val again = row(3, 3, 7, 10.10, name = "Иванов")
        assertTrue(BoardFace.personalLine(again, pool + again)!!.startsWith("Личный рекорд"))
    }

    @Test
    fun linkCaptionsUseLiveValues() {
        assertEquals("42%", LinkStrip.charge(42))
        assertEquals("Заряд", LinkStrip.charge(null))
        assertEquals("3.92 В", LinkStrip.sensor(3.92, true))
        assertEquals("Датчик", LinkStrip.sensor(3.92, false))
        assertEquals("слабо", LinkStrip.radio(RadioCheck.Done("слабо", RadioLevel.WEAK)))
        assertEquals("нет", LinkStrip.radio(RadioCheck.Done("нет", RadioLevel.NONE)))
        assertEquals("сбой", LinkStrip.radio(RadioCheck.Stuck))
        assertEquals("Радио", LinkStrip.radio(RadioCheck.Done("хорошо", RadioLevel.GOOD)))
    }

    private fun row(
        id: Long,
        at: Long,
        bib: Int?,
        seconds: Double?,
        note: String = "",
        display: String = seconds?.toString() ?: "DNF",
        name: String? = null,
    ) = ProtocolEntry(id, at, bib, seconds, display, "", false, note, "Лыжи", null, false, athleteName = name)
}
