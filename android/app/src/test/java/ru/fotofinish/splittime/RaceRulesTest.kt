package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.BackupTime
import ru.fotofinish.splittime.protocol.BridgeSensorState
import ru.fotofinish.splittime.protocol.ClockCorrection
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.Competition
import ru.fotofinish.splittime.protocol.CompetitionRules
import ru.fotofinish.splittime.protocol.DemoFinish
import ru.fotofinish.splittime.protocol.DemoSensor
import ru.fotofinish.splittime.protocol.FinishEdit
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.PultQueueItem
import ru.fotofinish.splittime.protocol.QueueAdvance
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.SensorSettings
import ru.fotofinish.splittime.protocol.StartOutcome
import ru.fotofinish.splittime.protocol.TodayRoster
import ru.fotofinish.splittime.protocol.countsOnBoard
import ru.fotofinish.splittime.protocol.usedAttempts

class RaceRulesTest {
    private fun ready(now: Long = 1_700_000_000_000L): JudgeConsole {
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("HC-06")
        c.sensorConfig = SensorConfig(number = 1, total = 2, mode = 0, version = "3.3")
        return c
    }

    @Test
    fun backupMarksAGapBeyondOneAndAHalfSecondsPlusTwoPercent() {
        assertFalse(BackupTime.isSuspicious(31.48, 32.0))
        assertTrue(BackupTime.isSuspicious(31.48, 39.0))
        var now = 40_000L
        val c = ready(0)
        c.clock = { now }
        c.course.add(ru.fotofinish.splittime.protocol.Starter(4, 1_000, 1_000))
        c.ingest("Fin: 00-00-31-48")
        val row = c.results.single()
        assertEquals(4, row.bib)
        assertEquals(39.0, row.backup)
        assertTrue(row.note.contains("Проверить"))
    }

    @Test
    fun ppmCorrectsTheShownTimeAndLeavesZeroAlone() {
        assertEquals(30.0, ClockCorrection.apply(30.0, 0.0), 0.0)
        val corrected = ClockCorrection.apply(30.0, 2680.0)
        assertEquals(29.9196, corrected, 0.0000001)
        val c = ready(30_000)
        c.clockPpm = 2680.0
        c.course.add(ru.fotofinish.splittime.protocol.Starter(1, 0, 0))
        c.ingest("Fin: 00-00-30-00")
        assertEquals(corrected, c.results.single().seconds)
    }

    @Test
    fun intermediateSplitIsStoredOnTheFinish() {
        val c = ready()
        c.variant = RaceVariant.TIME_TRIAL
        c.planStart(6, true)
        c.ingest("Start 1: 26/12/13 12-00-00")
        c.ingest("Int 1: 00-00-05-00")
        c.ingest("Fin: 00-00-12-00")
        assertEquals(listOf(5.0), c.results.single().splits)
    }

    @Test
    fun emptyCourseFinishUsesTheCurrentBib() {
        val c = ready()
        c.variant = RaceVariant.TIME_TRIAL
        c.currentBib = 10
        c.ingest("Fin: 00-00-12-00")
        val row = c.results.single()
        assertEquals(10, row.bib)
        assertTrue(row.note.contains("текущий"))
    }

    @Test
    fun observerFinishStaysUnnumberedExceptInTurn() {
        val ski = ready()
        ski.observer = true
        ski.planStart(4, true)
        ski.ingest("Start 1: 26/12/13 12-00-00")
        ski.ingest("Fin: 00-00-20-00")
        assertNull(ski.results.single().bib)
        assertEquals(4, ski.course.single().bib)

        val turn = ready()
        turn.observer = true
        turn.variant = RaceVariant.TURN
        turn.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        turn.planStart(4, true)
        turn.ingest("Start 4: 26/12/13 12-00-00")
        turn.ingest("Fin: 00-00-20-00")
        assertEquals(4, turn.results.single().bib)
    }

    @Test
    fun dnfIsNotAFinishRival() {
        var now = 10_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.variant = RaceVariant.TURN
        c.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        c.planStart(1, true)
        c.ingest("Start 1: a")
        now += 4_000
        c.planStart(2, true)
        c.ingest("Start 2: b")
        c.recordDnf(1)
        now += 20_000
        c.ingest("Fin: 00-00-20-00")
        assertFalse(c.results.last().note.contains("001"))
    }

    @Test
    fun correctedBibInTurnPutsThePreviousAthleteBack() {
        var now = 10_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.variant = RaceVariant.TURN
        c.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        c.planStart(1, true)
        c.ingest("Start 1: a")
        now += 8_000
        c.planStart(2, true)
        c.ingest("Start 2: b")
        now += 30_000
        c.ingest("Fin: 00-00-38-00")
        val row = c.results.single()
        assertEquals(1, row.bib)
        assertTrue(c.editResult(row.id, "2", row.display))
        assertTrue(c.course.any { it.bib == 1 })
        assertFalse(c.course.any { it.bib == 2 })
    }

    @Test
    fun missedPultStartStillPutsTheBibOnCourse() {
        val c = ready()
        c.pult.queue += PultQueueItem(8, 10)
        c.ingest("Start 8: 26/12/13 12-00-00")
        assertEquals(8, c.course.single().bib)
        assertNotNull(c.course.single().crossedAt)
        assertEquals(c.course.single().crossedAt, c.lastIntervalStart)
    }

    @Test
    fun attemptLimitBlocksStart() {
        val c = ready()
        c.competition = Competition(id = "cup", name = "Кубок", attempts = 1, reverseTop = 0, startList = listOf(5))
        c.results.add(ProtocolEntry(1, 1, 5, 30.0, "30.00", "", false, "", "лыжи", null, false, competitionId = "cup"))
        val blocked = c.planStart(5, true) as StartOutcome.Rejected
        assertTrue(blocked.reason.contains("попыт"))
        assertEquals(1, CompetitionRules.usedAttempts(c.results, "cup", 5))
        assertTrue(c.course.isEmpty())
    }

    @Test
    fun queueMovesTheStarterToTheEnd() {
        val roster = TodayRoster()
        roster.upsert(Athlete(1, "Один", "Анна", 2012, Gender.FEMALE))
        roster.upsert(Athlete(2, "Два", "Борис", 2012, Gender.MALE))
        assertEquals(2, QueueAdvance.afterStart(roster, 1))
        assertEquals(listOf(2, 1), roster.queue().map { it.bib })
        assertEquals(2, roster.nextBib(emptySet()))
    }

    @Test
    fun cancelledArmDiscardsTheNextCrossing() {
        var now = 50_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.variant = RaceVariant.SHUTTLE
        c.sensorConfig = SensorConfig(mode = 1, number = 1, total = 2)
        c.planStart(1, true)
        c.ingest("Start 1: a")
        val first = c.course.single().crossedAt
        now += 5_000
        c.planStart(2, true)
        c.undo()
        now += 1_000
        c.ingest("Start 9: b")
        assertEquals(listOf(1), c.course.map { it.bib })
        assertEquals(first, c.course.single().crossedAt)
    }

    @Test
    fun pultDnfWaitsSixtySecondsInTurn() {
        var now = 80_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.variant = RaceVariant.TURN
        c.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        c.planStart(1, true)
        c.ingest("Start 1: a")
        now += 5_000
        c.planStart(2, true)
        c.ingest("Start 2: b")
        c.ingest("@pult N 1")
        c.ingest("DNF")
        assertEquals(1, c.results.count { it.display == "DNF" })
        assertEquals(1, c.results.single { it.display == "DNF" }.bib)
        assertTrue(c.course.any { it.bib == 2 })
    }

    @Test
    fun observerNeverSendsDropInTurn() {
        val c = ready()
        c.observer = true
        c.variant = RaceVariant.TURN
        c.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        c.planStart(4, true)
        c.ingest("Start 4: a")
        val cmds = c.manualFinish(4)
        assertTrue(cmds.none { it == Cmd.dnf })
        assertTrue(c.ghosts.any { it.byLeader && it.bib == 4 })
    }

    @Test
    fun lateFinishFromThePreviousHeatKeepsThatLaneBib() {
        var now = 20_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.variant = RaceVariant.PARALLEL
        c.sensorConfig = SensorConfig(mode = 3, number = 1, total = 2)
        c.heat.setBib(11, 1)
        c.heat.setBib(12, 2)
        c.heat.markStart(1_000)
        c.heat.nextHeat()
        c.heat.markStart(20_000)
        c.ingest("Fin: 00-00-15-00")
        assertEquals(11, c.results.single().bib)
        assertNull(c.heat.lanes.first { it.id == 1 }.resultId)
    }

    @Test
    fun parallelDnfFreesTheLaneForTheNextFinish() {
        val c = ready()
        c.variant = RaceVariant.PARALLEL
        c.sensorConfig = SensorConfig(mode = 3, number = 1, total = 2)
        c.heat.setBib(7, 1)
        c.heat.setBib(8, 2)
        c.course.add(ru.fotofinish.splittime.protocol.Starter(7, 1, 1))
        c.recordDnf(7)
        assertNotNull(c.heat.lanes.first { it.id == 1 }.resultId)
        c.ingest("Fin: 00-00-08-00")
        assertEquals(8, c.results.last().bib)
        assertEquals(2, c.results.last().lane)
    }

    @Test
    fun dsqKeepsTheTimeStoresTheReasonAndDropsThePlace() {
        val c = ready()
        c.results.add(ProtocolEntry(1, 1, 3, 31.25, "31.25", "Fin", false, "", "лыжи", null, false))
        c.results.add(ProtocolEntry(2, 2, 4, 32.00, "32.00", "Fin", false, "", "лыжи", null, false))
        assertTrue(c.setDsq(1, true, "воротца"))
        val dsq = c.results.first { it.id == 1L }
        assertEquals("DSQ", dsq.display)
        assertEquals(31.25, dsq.seconds)
        assertEquals("31.25", dsq.dsqFrom)
        assertEquals("воротца", dsq.dsqReason)
        assertFalse(dsq.countsOnBoard())
        val total = CompetitionRules.total(
            Competition("c", "Кубок", 1, 0, listOf(3, 4)),
            listOf(dsq, null),
        )
        assertNull(total)
        assertTrue(c.applyRemoteEdit(FinishEdit(action = "dsq", id = "2", reason = "фальстарт")))
        val remote = c.results.first { it.id == 2L }
        assertEquals("DSQ", remote.display)
        assertEquals(32.00, remote.seconds)
        assertEquals("фальстарт", remote.dsqReason)
    }

    @Test
    fun demoFinishFollowsTheModeAndParallelEmitsOnePerLane() {
        assertEquals(25_000L..45_000L, DemoFinish.rangeMs(RaceVariant.SKI))
        assertEquals(6_000L..9_000L, DemoFinish.rangeMs(RaceVariant.PARALLEL))
        assertEquals(1, DemoFinish.perStart(RaceVariant.SKI, 2))
        assertEquals(2, DemoFinish.perStart(RaceVariant.PARALLEL, 2))
        assertEquals(DemoSensor.Kind.ID, DemoSensor.kind("?i"))
        assertEquals("i=1-2", DemoSensor.ID_REPLY)
    }

    @Test
    fun intervalRestartsOnTurnAndPultStarts() {
        var now = 90_000L
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("x")
        c.variant = RaceVariant.TURN
        c.sensorConfig = SensorConfig(mode = 4, number = 1, total = 2)
        c.planStart(3, true)
        val armed = c.lastIntervalStart
        now += 2_000
        c.ingest("Start 3: a")
        assertEquals(c.course.single().crossedAt, c.lastIntervalStart)
        assertTrue(c.lastIntervalStart != armed)
        c.ingest("@pult S 9 a20")
        assertEquals(9, c.course.last().bib)
        assertEquals(c.course.last().crossedAt, c.lastIntervalStart)
    }

    @Test
    fun resetGoesImmediatelyAfterTheLastManualFinishAndDidNotStart() {
        val finish = ready()
        finish.planStart(5, true)
        assertEquals(listOf(Cmd.reset), finish.manualFinish(5))
        val dns = ready()
        dns.planStart(6, true)
        assertEquals(listOf(Cmd.reset), dns.didNotStart(6))
    }

    @Test
    fun leavingShortTrackRestoresTheSavedSensorId() {
        val c = ready()
        c.settings = SensorSettings(sensorNum = 1, sensorTotal = 2)
        c.variant = RaceVariant.SHORT_TRACK
        val toShort = c.applyMode()
        assertEquals(Cmd.sensorId(1, 1), toShort.first())
        assertEquals(1, c.settings.sensorTotal)
        c.variant = RaceVariant.SKI
        val back = c.applyMode()
        assertEquals(Cmd.sensorId(1, 2), back.first())
        assertEquals(1, c.settings.sensorNum)
        assertEquals(2, c.settings.sensorTotal)
    }

    @Test
    fun clearResultsRemovesOnlyTheNamedRows() {
        val c = ready()
        c.planStart(1, true)
        c.manualFinish(1)
        c.planStart(2, true)
        c.manualFinish(2)
        assertEquals(2, c.results.size)
        val drop = c.results.first().id
        val kept = c.results.last().id
        c.clearResults(setOf(drop))
        assertEquals(listOf(kept), c.results.map { it.id })
    }

    @Test
    fun shortTrackLapWithNoMarkIsNotGuessed() {
        val c = ready()
        c.variant = RaceVariant.SHORT_TRACK
        c.sensorConfig = SensorConfig(mode = 2, number = 1, total = 1)
        c.planStart(3, true)
        c.ingest("Fin: 00-00-10-00")
        val row = c.results.single()
        assertEquals(3, row.bib)
        assertFalse(row.note.contains("Проверить"))
    }
}
