package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.Competition
import ru.fotofinish.splittime.protocol.FisTime
import ru.fotofinish.splittime.protocol.FisXml
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.ModeChoice
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.RosterSource
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.ShownProtocol
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.TodayRoster

class ScreenGapTest {
    @Test
    fun emptyCourseModeChangeDoesNotHoldStart() {
        val empty = ModeChoice.step(same = false, sensorMode = 0, want = 1, courseEmpty = true, watching = false, switching = false)
        assertEquals(0L, empty.holdMs)
        assertFalse(empty.clearCourse)
        val occupied = ModeChoice.step(same = false, sensorMode = 0, want = 1, courseEmpty = false, watching = false, switching = false)
        assertEquals(ModeChoice.lockMs(0), occupied.holdMs)
        assertTrue(occupied.clearCourse)
    }

    @Test
    fun laterAttemptMarksNewBibsAsJoined() {
        val meet = Competition("id", "Клуб", 2, 0, listOf(1), run = 2)
        val next = meet.withStartList(listOf(1, 7))
        assertEquals(2, next.joined[7])
        assertNull(next.joined[1])
        val first = meet.copy(run = 1).withStartList(listOf(1, 7))
        assertTrue(first.joined.isEmpty())
    }

    @Test
    fun pasteWritesOneList() {
        val roster = TodayRoster()
        roster.upsert(Athlete(1, "Иванов", "Иван", 2012, Gender.MALE))
        val wrote = roster.writeMaster(listOf(Athlete(2, "Петров", "Пётр", 2013, Gender.MALE)))
        assertEquals(1, wrote)
        assertEquals(listOf(1), roster.today.map { it.bib })
        assertEquals(listOf(1, 2), roster.master.map { it.bib })
        roster.writeToday(listOf(Athlete(3, "Сидоров", "Сидор", 2014, Gender.MALE)))
        assertEquals(listOf(1, 3), roster.today.map { it.bib })
        assertFalse(roster.master.any { it.bib == 3 })
        roster.addSaved("Группа 2014")
        assertEquals(RosterSource.SAVED, roster.source)
        roster.writeSaved(roster.selectedSaved!!, listOf(Athlete(4, "Орлов", "Олег", 2014, Gender.MALE)), replace = false)
        assertEquals(listOf(4), roster.activePeople().map { it.bib })
        assertEquals(listOf(1, 3), roster.today.map { it.bib })
        assertFalse(roster.master.any { it.bib == 4 })
    }

    @Test
    fun deletedJournalLineDoesNotReturn() {
        val now = 1_700_000_000_000L
        val old = now - 700_000L
        val console = JudgeConsole { now }
        console.ingest("@rec 4 $old 7 31.48")
        assertEquals(1, console.results.size)
        console.deleteResult(console.results.single().id)
        assertTrue(console.results.isEmpty())
        console.ingest("@rec 4 $old 7 31.48")
        assertTrue(console.results.isEmpty())
        assertTrue(console.wasDeleted(4, "31.48", old))
    }

    @Test
    fun protocolMenuMatchesTheIphoneOrder() {
        val day = 1_700_000_000_000L
        val one = ShownProtocol.chips(listOf(row(1, day, 1, 30.0, "Лыжи / сноуборд")))
        assertEquals(
            listOf("Все виды") + RaceVariant.entries.map { it.title },
            one,
        )
        val both = listOf(
            row(1, day, 1, 30.0, "Лыжи / сноуборд"),
            row(2, day + 1, 2, 31.0, "По времени"),
            row(3, day + 2, 3, 12.0, "Копия · протокол на старте"),
            row(4, day + 3, 4, 11.0, "Журнал моста"),
        )
        assertEquals(
            RaceVariant.entries.map { it.title } + listOf("Журнал моста", "Копия · протокол на старте"),
            ShownProtocol.chips(both),
        )
        assertEquals(
            listOf(
                "Excel (.xlsx) — статистика и графики",
                "PDF — протокол с логотипом",
                "CSV — протокол (номера и попытки)",
                "FIS XML — для программ соревнований",
            ),
            ProtocolMenu.export,
        )
        assertEquals(
            listOf("Отправить на Яндекс Диск", "Опубликовать протокол (ссылка)"),
            ProtocolMenu.exportCloud,
        )
        assertEquals("Выгрузить статистику", ProtocolMenu.EXPORT_ACCESS)
        assertEquals("Показать статистику", ProtocolMenu.SHOW_STATS)
        assertEquals("Убрать статистику", ProtocolMenu.HIDE_STATS)
        assertEquals("Сравнить выбранных", ProtocolMenu.COMPARE_GO)
        assertEquals("Время по попыткам", ProtocolMenu.CHART)
        assertEquals("попытка", ProtocolMenu.CHART_AXIS)
        assertEquals("Ниже — быстрее.", ProtocolMenu.CHART_NOTE)
        assertEquals(ProtocolMenu.export.size, ProtocolMenu.exportIcon.size)
        assertEquals(ProtocolMenu.exportCloud.size, ProtocolMenu.exportCloudIcon.size)
        assertTrue(ProtocolMenu.publishBody("https://disk.example/p").contains("При повторной публикации файл обновится, ссылка останется той же."))
        assertEquals("Коснитесь точки, чтобы увидеть заезд", ProtocolMenu.TRACK_TOUCH)
        assertTrue(ProtocolMenu.TRACK_READ.startsWith("Как читать:"))
        assertEquals("№ 007 · Иванов · 31.48 · личный лучший", ProtocolMenu.trackPoint("№ 007 · Иванов", "31.48", 0.0))
        assertEquals("№ 007 · Иванов · 32.10 · +1.5 % к лучшему", ProtocolMenu.trackPoint("№ 007 · Иванов", "32.10", 1.5))
        assertEquals("Удалить этот протокол", ProtocolMenu.DELETE_PROTOCOL)
        assertEquals("Не записаны: трасса, погода, снег, мазь.", ProtocolMenu.CONDITIONS_EMPTY)
        assertEquals("Трасса: гигант; Погода и снег: солнце", ProtocolMenu.conditionsSummary(listOf("гигант", "солнце", "", "", "")))
    }

    @Test
    fun protocolChipsFollowTheShownKinds() {
        val day = 1_700_000_000_000L
        val one = listOf(row(1, day, 1, 30.0, "Слалом"))
        val chips = ShownProtocol.chips(one)
        RaceVariant.entries.forEach { kind -> assertTrue(chips.contains(kind.title)) }
        assertTrue(chips.contains("Все виды"))
        val both = one + row(2, day + 1, 2, 31.0, "Гигант") + row(3, day + 2, 3, 12.0, "Журнал моста")
        val many = ShownProtocol.chips(both)
        assertFalse(many.contains("Все виды"))
        assertTrue(many.contains("Журнал моста"))
        assertEquals(listOf(3L), ShownProtocol.ranked(both, "Журнал моста").map { it.id })
    }

    @Test
    fun lastRiderDnfWaitsOutTheUndoWindow() {
        val now = 1_700_000_000_000L
        val console = JudgeConsole { now }
        console.linkReady = true
        console.course.add(Starter(4, now - 20_000, now - 20_000))
        val sent = console.recordDnf(4)
        assertFalse(sent.contains(Cmd.reset))
        assertEquals("DNF", console.results.single().display)
    }

    @Test
    fun fisUsesHundredthsAndTheSumOfTwoBest() {
        assertEquals(31.47, FisTime.hundredths(31.479), 0.0)
        val at = 1_700_000_000_000L
        val rows = listOf(
            row(1, at, 7, 31.479, "Гигант"),
            row(2, at + 1, 7, 40.0, "Гигант"),
            row(3, at + 2, 7, 50.0, "Гигант"),
            row(4, at, 8, 20.0, "Гигант"),
        )
        val summed = FisXml.make(rows, { null }, at, bySum = true)
        assertTrue(summed.contains("<Totaltime>1:11.47</Totaltime>"))
        assertTrue(summed.contains("<Timerun1>31.47</Timerun1>"))
        val single = FisXml.make(listOf(row(1, at, 7, 31.479, "Гигант")), { null }, at, bySum = true)
        assertTrue(single.contains("<Totaltime>31.47</Totaltime>"))
        val named = FisXml.make(rows, { null }, at, event = "Гигант")
        assertTrue(named.contains("<Eventname>Гигант</Eventname>"))
        val every = FisXml.make(rows, { null }, at, event = "Все виды")
        assertFalse(every.contains("Eventname"))
    }

    @Test
    fun modeLockIsThreeSecondsPlusTheCommandTail() {
        assertEquals(3_500L, ModeChoice.lockMs(0))
        assertEquals(3_900L, ModeChoice.lockMs(2))
    }

    @Test
    fun protocolCutRemovesTheWholeTrainingOfTheMode() {
        val start = 1_700_000_000_000L
        val day = 86_400_000L
        val shown = listOf(row(1, start + 1_000, 7, 30.0, "Гигант"))
        val later = row(2, start + day + 1_000, 8, 31.0, "Гигант")
        val other = row(3, start + 2_000, 9, 32.0, "Слалом")
        val journal = row(4, start + 3_000, 10, 33.0, "Журнал моста")
        val all = shown + later + other + journal
        val ski = ru.fotofinish.splittime.protocol.ProtocolCut.rows(true, start, null, shown, all, "Гигант")
        assertEquals(listOf(1L, 2L), ski.map { it.id })
        val open = ru.fotofinish.splittime.protocol.ProtocolCut.rows(true, start, null, shown + other, all, null)
        assertEquals(listOf(1L, 2L, 3L), open.map { it.id })
        val note = ru.fotofinish.splittime.protocol.ProtocolCut.note(true, true, ski, shown)
        assertTrue(note.contains("идёт"))
        assertTrue(note.contains("2 дня"))
        assertTrue(note.contains("не только показанный"))
    }

    @Test
    fun boardHeroIsTheLatestResultWithPlaceAndGap() {
        val leader = row(1, 100, 7, 30.0, "Гигант")
        val second = row(2, 200, 8, 31.25, "Гигант")
        val dnf = ProtocolEntry(3, 300, 9, null, "DNF", "", false, "", "Гигант", null, false)
        val demo = row(4, 50, 7, 10.0, "Гигант").copy(demo = true)
        val rows = listOf(leader, second, dnf, demo)
        assertEquals(3L, ru.fotofinish.splittime.protocol.BoardFace.latest(rows)?.id)
        val place = ru.fotofinish.splittime.protocol.BoardFace.place(second, rows)
        assertEquals(2, place?.place)
        assertEquals(2, place?.field)
        assertEquals("2-е место из 2", place?.let { ru.fotofinish.splittime.protocol.BoardFace.placeLine(it) })
        assertEquals("+1.25 к лучшему", place?.gap?.let { ru.fotofinish.splittime.protocol.BoardFace.gapLine(it) })
        val listed = ru.fotofinish.splittime.protocol.BoardFace.list(rows)
        assertEquals(listOf(4L, 1L, 2L, 3L), listed.map { it.id })
    }

    @Test
    fun sharedParallelCourseKeepsUnfinishedLanes() {
        val heat = ru.fotofinish.splittime.protocol.ParallelHeat()
        heat.setBib(12, 1)
        heat.setBib(13, 2)
        val filled = ru.fotofinish.splittime.protocol.SharedCourse.snapshot(
            RaceVariant.PARALLEL,
            emptyList(),
            heat.lanes,
            5_000,
        )
        assertEquals(listOf(12, 13), filled.map { it.bib })
        val occupied = listOf(Starter(4, 1, 1))
        assertEquals(occupied, ru.fotofinish.splittime.protocol.SharedCourse.snapshot(RaceVariant.PARALLEL, occupied, heat.lanes, 5_000))
        assertTrue(ru.fotofinish.splittime.protocol.SharedCourse.snapshot(RaceVariant.SKI, emptyList(), heat.lanes, 5_000).isEmpty())
    }

    @Test
    fun rosterQueueIsTheOpenList() {
        val roster = TodayRoster()
        roster.upsert(Athlete(1, "Иванов", "Иван", 2012, Gender.MALE, club = "Эталон"))
        roster.writeToday(listOf(Athlete(9, "Новиков", "Ной", 2013, Gender.MALE, club = "Только сегодня")))
        assertEquals(listOf(1, 9), roster.checklist().map { it.bib })
        assertEquals("Только сегодня", roster.card(9)?.club)
        roster.setToday(9, false)
        assertFalse(roster.today.any { it.bib == 9 })
        roster.markAllToday(true)
        assertEquals(listOf(1), roster.today.map { it.bib })
        roster.markAllToday(false)
        assertTrue(roster.today.isEmpty())
        val pasted = TodayRoster.parse("7;Иванов;Пётр;2012;М;1 юн;Лыжная свобода").first.single()
        assertEquals("Лыжная свобода", pasted.club)
        roster.addSaved("Группа")
        val id = roster.selectedSaved!!
        assertEquals(1, roster.writeInto(id, listOf(pasted)))
        assertEquals(listOf(7), roster.card(7)?.let { listOf(it.bib) })
        assertEquals("Лыжная свобода", roster.card(7)?.club)
        assertTrue(roster.today.isEmpty())
        assertTrue(roster.master.none { it.bib == 7 })
    }

    @Test
    fun sensorWarningUsesTheIphoneThreshold() {
        assertNull(ru.fotofinish.splittime.protocol.SensorCharge.warning(3.45, "Старт"))
        assertEquals(
            "Датчик (Старт): 3.44 В — пора заряжать",
            ru.fotofinish.splittime.protocol.SensorCharge.warning(3.44, "Старт"),
        )
        assertEquals(
            "Датчик (подключённый): 3.10 В — пора заряжать",
            ru.fotofinish.splittime.protocol.SensorCharge.warning(3.10, null),
        )
    }

    @Test
    fun coachSessionIsALiveFinish() {
        val json = """{"title":"Утро","coach":"Анна","competition":null,"onCourse":[{"bib":4,"startedAt":10,"crossedAt":null}],"results":[{"id":"abc","date":20,"athlete":4,"mode":"Гигант","text":"31.25","demo":false},{"id":"def","date":30,"athlete":5,"mode":"Гигант","text":"30.00","demo":false}]}"""
        val session = ru.fotofinish.splittime.protocol.CoachLive.parse(json)!!
        assertEquals("Утро", session.title)
        assertEquals(4, session.course.single().bib)
        assertEquals(listOf(5, 4), session.results.map { it.bib })
        assertEquals(1, ru.fotofinish.splittime.protocol.CoachLive.place(session.results.first { it.bib == 5 }, session.results))
        assertEquals(2, ru.fotofinish.splittime.protocol.CoachLive.place(session.results.first { it.bib == 4 }, session.results))
    }

    private fun row(id: Long, at: Long, bib: Int, seconds: Double, mode: String) = ProtocolEntry(
        id = id,
        at = at,
        bib = bib,
        seconds = seconds,
        display = "%.2f".format(seconds),
        raw = "",
        manual = false,
        note = "",
        mode = mode,
        bridgeSeq = null,
        demo = false,
    )
}
