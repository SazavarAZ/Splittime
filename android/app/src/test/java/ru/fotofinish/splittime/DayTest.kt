package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.BridgeSensorState
import ru.fotofinish.splittime.protocol.CheckState
import ru.fotofinish.splittime.protocol.EditorAccess
import ru.fotofinish.splittime.protocol.FinishEdit
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LiveEdit
import ru.fotofinish.splittime.protocol.PultEvent
import ru.fotofinish.splittime.protocol.RadioCheck
import ru.fotofinish.splittime.protocol.RadioLevel
import ru.fotofinish.splittime.protocol.Readiness
import ru.fotofinish.splittime.protocol.ReadinessInput
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.TodayRoster

class DayTest {
    @Test
    fun todayListFillsTheNextBibAndSkipsWhoIsOut() {
        val roster = TodayRoster()
        assertTrue(roster.upsert(Athlete(4, "Смирнов", "Илья", 2012, Gender.MALE)))
        assertTrue(roster.upsert(Athlete(2, "Орлова", "Анна", 2013, Gender.FEMALE)))
        assertFalse(roster.upsert(Athlete(999, "Пробный", "Заезд", 2010, Gender.MALE)))
        assertEquals(2, roster.nextBib(emptySet()))
        assertEquals(4, roster.nextBib(setOf(2)))
        val (parsed, skipped) = TodayRoster.parse("7; Козлов; Пётр; 2011; м; I; СШОР\nшапка\n8 Орлова Анна 2013 ж")
        assertEquals(listOf(7, 8), parsed.map { it.bib })
        assertEquals(0, skipped)
    }

    @Test
    fun readinessUsesTheSameWarnings() {
        val lost = Readiness.checks(sample(boardSetting = 0, sensor = SensorConfig(number = 1, total = 2, board = 1, battery = 3.2)))
        val board = lost.first { it.id == "scoreboard" }
        assertEquals(CheckState.BAD, board.state)
        assertTrue(board.detail.contains("теряют финиш"))
        val role = Readiness.checks(sample(sensor = SensorConfig(number = 2, total = 2, board = 0)))
        val roles = role.first { it.id == "sensor-roles" }
        assertEquals(CheckState.BAD, roles.state)
        assertTrue(roles.detail.contains("финишный"))
        assertTrue(Readiness.startBlockers(role).any { it.id == "sensor-roles" })
        val weak = Readiness.radioVerdict(listOf(-100), 3)
        assertEquals(RadioLevel.WEAK, weak.second)
        assertTrue(weak.first.contains("-100"))
        val none = Readiness.radioVerdict(emptyList(), 2)
        assertEquals(RadioLevel.NONE, none.second)
        assertTrue(none.first.contains("Нет связи"))
    }

    @Test
    fun editorWaitsThenRemembersAndDenies() {
        val gate = EditorAccess()
        val key = "abcdefghij123456"
        assertEquals(EditorAccess.Decision.WAIT, gate.decide(key, "Финиш · iPad", 1_000))
        assertEquals("Финиш · iPad", gate.pendingName)
        val request = "POST /edit?k=secret HTTP/1.1\r\nContent-Length: 10\r\n\r\n{\"action\":\"hello\",\"by\":\"Финиш · iPad\",\"editor\":\"$key\"}"
        val waiting = LiveEdit.respond(request, "secret", gate, 1_000) { false }
        assertTrue(waiting.contains("403"))
        assertTrue(waiting.contains("wait"))
        gate.answer(allow = true, now = 2_000)
        val allowed = LiveEdit.respond(request, "secret", gate, 3_000) { false }
        assertTrue(allowed.contains("200"))
        gate.answer(allow = false, now = 4_000)
        val other = EditorAccess()
        other.decide("zzzzzzzzzzzzzzzz", "Финиш", 0)
        other.answer(false, 0)
        assertEquals(EditorAccess.Decision.DENIED, other.decide("zzzzzzzzzzzzzzzz", "Финиш", 1_000))
        assertEquals(EditorAccess.Decision.WAIT, other.decide("zzzzzzzzzzzzzzzz", "Финиш", EditorAccess.DENY_MS + 1))
        assertNull(LiveEdit.editUrl("https://example/session.json?k=secret"))
        assertEquals("http://192.168.4.2:8080/edit?k=secret", LiveEdit.editUrl("http://192.168.4.2:8080/session.json?k=secret"))
        val badKey = LiveEdit.respond(request, "other", gate, 3_000) { false }
        assertTrue(badKey.contains("403"))
        assertTrue(badKey.contains("Нет доступа"))
    }

    @Test
    fun pultStartIsAcceptedAndResetIsNotSent() {
        var now = 9_000_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("AA:BB:CC:DD:EE:01")
        c.sensorConfig = SensorConfig(number = 1, total = 2, mode = 0)
        assertTrue(PultEvent.parse("S 7 early a25") is PultEvent.Started)
        c.ingest("@pult online")
        c.ingest("@pult Q 8 10")
        c.ingest("@pult S 7 a40")
        assertEquals(7, c.course.single().bib)
        assertTrue(c.course.single().crossedAt != null)
        assertTrue(c.pultOwnsStarts())
        assertTrue(c.clearCourse().isEmpty())
        assertTrue(c.course.isEmpty())
        c.ingest("@pult K 7:12 9:3")
        assertEquals(listOf(7, 9), c.course.map { it.bib })
        now += 20_000
        c.ingest("@pult F 7 0:20.00")
        assertEquals(7, c.results.single().bib)
        assertTrue(c.course.none { it.bib == 7 })
        assertTrue(c.course.any { it.bib == 9 })
        c.ingest("@pult F 7 0:20.00")
        assertEquals(1, c.results.size)
    }

    @Test
    fun remoteDnfNeedsPermissionAndWatchCannotStart() {
        val c = JudgeConsole()
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.role = ru.fotofinish.splittime.protocol.PhoneRole.WATCH
        val denied = c.planStart(3, false)
        assertTrue(denied is ru.fotofinish.splittime.protocol.StartOutcome.Rejected)
        c.role = ru.fotofinish.splittime.protocol.PhoneRole.START
        c.planStart(3, true)
        c.ingest("Start 1: x")
        val gate = EditorAccess(mapOf("abcdefghij123456" to "Финиш · Android"))
        var applied = false
        val body = """{"action":"dnf","bib":3,"by":"Финиш · Android","editor":"abcdefghij123456"}"""
        val request = "POST /edit?k=secret HTTP/1.1\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n$body"
        val reply = LiveEdit.respond(request, "secret", gate, 0) { edit ->
            applied = c.applyRemoteEdit(edit)
            applied
        }
        assertTrue(reply.contains("200"))
        assertTrue(applied)
        assertEquals("DNF", c.results.single().display)
        assertTrue(c.course.isEmpty())
        val edit = LiveEdit.decode(body)
        assertEquals(FinishEdit("dnf", null, 3, "Финиш · Android", null, "abcdefghij123456"), edit)
    }

    private fun sample(sensor: SensorConfig, boardSetting: Int = 0) = ReadinessInput(
        phase = "ready",
        linkName = "FotoFinish-Bridge · Wi-Fi",
        authFailed = false,
        bridgeKnown = true,
        bridgeConnected = true,
        bridgeTarget = "AA:BB:CC:DD:EE:01",
        sensor = sensor,
        variant = ru.fotofinish.splittime.protocol.RaceVariant.SKI,
        courseEmpty = true,
        canSend = true,
        watching = false,
        pultOwns = false,
        boardSetting = boardSetting,
        radio = RadioCheck.Idle,
        startMac = "AA:BB:CC:DD:EE:01",
        finishMac = null,
        sensorVolts = sensor.battery,
    )
}
