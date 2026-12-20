package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.BridgeSensorState
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.StartOutcome

class RaceTest {
    private fun ready(now: Long = 1_700_000_000_000L): JudgeConsole {
        var clock = now
        val c = JudgeConsole { clock }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("HC-06")
        c.sensorConfig = SensorConfig(number = 1, total = 2, mode = 0, version = "3.3")
        return c
    }

    @Test
    fun startAfterShortTrackSendsSensorIdBeforeTheBib() {
        val c = ready()
        c.sensorConfig = SensorConfig(number = 1, total = 1, mode = 0, version = "3.3")
        val outcome = c.planStart(4, force = true) as StartOutcome.Send
        assertEquals(listOf(Cmd.reset, "#i1-2", "#f00", "#ah", "#n004", "#T"), outcome.commands)
    }

    @Test
    fun startSendsBibAndSync() {
        val c = ready()
        val outcome = c.planStart(12, force = false) as StartOutcome.Send
        assertEquals(listOf("#n012", "#T"), outcome.commands)
        assertEquals(12, c.course.single().bib)
        assertNull(c.course.single().crossedAt)
        assertTrue(c.planStart(13, force = false) is StartOutcome.Rejected)
    }

    @Test
    fun trialBibRejected() {
        val c = ready()
        val outcome = c.planStart(999, force = false) as StartOutcome.Rejected
        assertTrue(outcome.reason.contains("999"))
        assertTrue(c.course.isEmpty())
    }

    @Test
    fun finishGoesToCrossedAthlete() {
        val c = ready()
        c.planStart(7, force = false)
        c.ingest("Start 1: 26/12/11 12-00-00")
        assertTrue(c.course.single().crossedAt != null)
        val t = c.course.single().crossedAt!!
        val later = object {
            var now = t + 31_480
        }
        val timed = JudgeConsole { later.now }
        timed.linkReady = true
        timed.bridgeState = c.bridgeState
        timed.sensorConfig = c.sensorConfig
        timed.course.addAll(c.course)
        timed.ingest("Fin: 00-00-31-48")
        assertEquals(7, timed.results.single().bib)
        assertEquals("31.48", timed.results.single().display)
        assertTrue(timed.course.isEmpty())
    }

    @Test
    fun twoStartersMatchedByTime() {
        var now = 5_000_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        c.variant = RaceVariant.TURN
        c.planStart(1, false)
        c.ingest("Start 1: x")
        val first = c.course.single().crossedAt!!
        now = first + 8_000
        c.planStart(2, false)
        c.ingest("Start 2: x")
        now = first + 40_000
        c.ingest("Fin: 00-00-40-00")
        assertEquals(1, c.results.single().bib)
        assertTrue(c.course.any { it.bib == 2 })
    }

    @Test
    fun closeStartsAreFlagged() {
        var now = 5_000_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.sensorConfig = SensorConfig(mode = 4)
        c.variant = RaceVariant.TURN
        c.planStart(1, false)
        c.ingest("Start 1: x")
        val first = c.course.single { it.bib == 1 }.crossedAt!!
        now = first + 1_000
        c.planStart(2, true)
        c.ingest("Start 2: x")
        now = first + 30_000
        c.ingest("Fin: 00-00-30-20")
        assertTrue(c.results.single().note.contains("Проверить"))
    }

    @Test
    fun numLineDoesNotAddFinish() {
        val c = ready()
        c.planStart(5, false)
        c.ingest("Start 1: x")
        val crossed = c.course.single().crossedAt!!
        val timed = JudgeConsole { crossed + 10_000 }
        timed.course.addAll(c.course)
        timed.sensorConfig = c.sensorConfig
        timed.ingest("Fin: 00-00-10-00")
        assertEquals(1, timed.results.size)
        timed.ingest("Num 9 St: 00-00-01-00 Fin: 00-00-10-00")
        assertEquals(1, timed.results.size)
        assertTrue(timed.results.single().note.contains("009"))
    }

    @Test
    fun duplicateFinishIgnored() {
        var now = 9_000_000L
        val c = JudgeConsole { now }
        c.sensorConfig = SensorConfig(mode = 0)
        c.planStart(4, false)
        c.ingest("Start 1: x")
        now = c.course.single().crossedAt!! + 12_500
        c.ingest("Fin: 00-00-12-50")
        c.ingest("Fin: 00-00-12-50")
        assertEquals(1, c.results.size)
    }

    @Test
    fun classicOverrideWhenSomeoneIsRunning() {
        var now = 3_000_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.sensorConfig = SensorConfig(mode = 0, number = 1, total = 2)
        c.planStart(1, false)
        c.ingest("Start 1: x")
        now += 5_000
        val blocked = c.planStart(2, force = false)
        assertTrue(blocked is StartOutcome.NeedOverride)
        assertEquals(1, c.course.size)
        val forced = c.planStart(2, force = true) as StartOutcome.Send
        assertEquals(listOf("#n002", "#T"), forced.commands)
        assertTrue(c.course.none { it.bib == 1 })
    }

    @Test
    fun turnDnfOfSecondDoesNotSendClearNow() {
        var now = 20_000_000L
        val c = JudgeConsole { now }
        c.variant = RaceVariant.TURN
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        arm(c, 1)
        c.ingest("Start 1: x")
        now += 4_000
        arm(c, 2)
        c.ingest("Start 2: x")
        val second = c.recordDnf(2)
        assertTrue(Cmd.dnf !in second)
        assertEquals("DNF", c.results.single().display)
        assertEquals(2, c.results.single().bib)
        assertTrue(c.ghosts.any { it.bib == 2 })
        val firstStart = c.course.single().crossedAt!!
        now = firstStart + 50_000
        val follow = c.ingest("Fin: 00-00-50-00")
        assertEquals(1, c.results.first { it.bib == 1 }.bib)
        assertEquals(listOf(Cmd.dnf), follow)
        assertTrue(c.ingest("DNF").isEmpty())
        assertEquals(1, c.results.count { it.display == "DNF" })
    }

    @Test
    fun outOfOrderTurnStartPutsTheFirstSensorHeadFirst() {
        var now = 40_000_000L
        val c = JudgeConsole { now }
        c.variant = RaceVariant.TURN
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        arm(c, 1)
        arm(c, 2)
        c.ingest("Start 2: x")
        now += 3_000
        c.ingest("Start 1: x")
        assertEquals(listOf(2, 1), c.course.map { it.bib })
        assertEquals(2, c.nextFinisher())
        assertEquals(2, c.sensorHead())
        assertEquals(listOf(Cmd.dnf), c.recordDnf(2))
        assertTrue(c.results.isEmpty())
    }

    @Test
    fun turnHeadDnfWaitsForSensorReply() {
        var now = 30_000_000L
        val c = JudgeConsole { now }
        c.variant = RaceVariant.TURN
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.sensorConfig = SensorConfig(mode = 4)
        arm(c, 8)
        c.ingest("Start 8: x")
        assertEquals(listOf(Cmd.dnf), c.recordDnf(8))
        assertTrue(c.results.isEmpty())
        c.ingest("DNF")
        assertEquals(8, c.results.single().bib)
        assertEquals("DNF", c.results.single().display)
        assertTrue(c.course.isEmpty())
    }

    @Test
    fun rejectedPasswordIsNotSentAgain() {
        val c = ready()
        c.password = "secret1"
        c.onLinkReady()
        assertTrue(c.readyCommands().any { it.second == "@auth secret1" })
        c.ingest("@auth fail")
        assertEquals("secret1", c.rejectedPassword)
        c.onLinkReady()
        assertTrue(c.readyCommands().none { it.second.startsWith("@auth") })
        assertTrue(c.authFailed)
    }

    @Test
    fun freshJournalFinishIsImportedAndOldIsHistory() {
        var now = 50_000_000_000L
        val c = JudgeConsole { now }
        c.planStart(3, false)
        c.ingest("Start 1: x")
        val crossed = c.course.single().crossedAt!!
        now = crossed + 20_000
        c.ingest("@rec 6 $crossed 3 Fin: 00-00-20-00".replace("$crossed", (crossed - 20_000 + 20_000).toString()))
        // запись со временем финиша «сейчас» и номером журнала
        c.results.clear()
        c.course.clear()
        c.course.add(ru.fotofinish.splittime.protocol.Starter(3, now - 15_000, now - 15_000))
        c.ingest("@rec 7 $now 3 Fin: 00-00-15-00")
        assertEquals(3, c.results.single().bib)
        val before = c.results.size
        c.ingest("@rec 8 ${now - 11 * 60_000} 3 Fin: 00-00-15-00")
        c.ingest("@rec 9 $now 999 Fin: 00-00-10-00")
        assertEquals(before + 1, c.results.size)
        assertEquals(c.variant.title, c.results.first { it.bridgeSeq == 8 }.mode)
        assertTrue(c.results.first { it.bridgeSeq == 8 }.note.contains("мост"))
        assertEquals(3, c.results.first { it.bridgeSeq == 8 }.bib)
    }

    @Test
    fun skiModeCommandsAreManual() {
        val c = ready()
        assertEquals(listOf("#f00", "#ah"), c.modeCommands(RaceVariant.SKI))
        c.variant = RaceVariant.TURN
        assertEquals("#f04", c.modeCommands().first())
    }

    @Test
    fun undoStartRemovesWaitingAthlete() {
        val c = ready()
        c.planStart(15, false)
        assertEquals(listOf(Cmd.reset), c.undo())
        assertTrue(c.course.isEmpty())
    }

    private fun arm(c: JudgeConsole, bib: Int) {
        val outcome = c.planStart(bib, force = true)
        assertTrue(outcome is StartOutcome.Send)
    }
}
