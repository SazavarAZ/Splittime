package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.BridgeSensorState
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.ModeChoice
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.TimeFormat

/** Строки живого датчика (прошивка 3.3), прогон всех режимов 20.12.2026. */
class LiveSensorTest {
    private var now = 1_700_000_000_000L

    private fun ready(variant: RaceVariant): JudgeConsole {
        val c = JudgeConsole { now }
        c.linkReady = true
        c.bridgeState = BridgeSensorState.Connected("HC-06")
        c.sensorConfig = SensorConfig(number = 1, total = 2, mode = variant.timerMode, version = "3.3")
        c.variant = variant
        return c
    }

    @Test
    fun shuttleSumKeepsHundredths() {
        assertEquals(52.08, TimeFormat.seconds("Sum: 00:00:52:08")!!, 0.0001)
        assertEquals(62.5, TimeFormat.seconds("1:02,50")!!, 0.0001)
        val c = ready(RaceVariant.SHUTTLE)
        c.course.add(Starter(1, now, now))
        now += 51_400
        c.ingest("Int 1: 00:00:51:40")
        now += 680
        c.ingest("Int 2: 00:00:00:68")
        c.ingest("Sum: 00:00:52:08")
        val row = c.results.single()
        assertEquals("52.08", row.display)
        assertEquals(listOf(51.4, 0.68), row.splits)
    }

    @Test
    fun parallelLaneFinishComesOnlyAsNumLine() {
        val c = ready(RaceVariant.PARALLEL)
        c.heat.markStart(now)
        c.ingest("Start 2: 26/12/21  01-46-15")
        now += 16_790
        c.ingest("Num 1 Res: 00:00:16:79")
        c.ingest("Num 1 Res: 00:00:16:79")
        val row = c.results.single()
        assertEquals("16.79", row.display)
        assertEquals(1, row.bib)
        assertEquals(row.id, c.heat.lanes.first().resultId)
    }

    @Test
    fun numLineInOtherModesIsStillARepeat() {
        val c = ready(RaceVariant.SKI)
        c.ingest("Num 5 St: 00-00-01-00 Fin: 00-00-31-48")
        assertTrue(c.results.isEmpty())
    }

    @Test
    fun sensorIsResetBeforeModeChangeOnlyWhenCourseIsEmpty() {
        val c = ready(RaceVariant.SKI)
        assertTrue(c.resetBeforeMode())
        c.course.add(Starter(1, now, now))
        assertFalse(c.resetBeforeMode())
        c.course.clear()
        c.demo = true
        assertFalse(c.resetBeforeMode())
    }

    @Test
    fun sensorGetsTimeToChangeItsNumberBeforeTheMode() {
        val c = ready(RaceVariant.SHORT_TRACK)
        val toShort = c.modeCommands()
        assertEquals(listOf("#i1-1", "#f02"), toShort.take(2))
        assertTrue(Cmd.pauseAfter("#i1-1") >= 4_000)
        assertEquals(400L, Cmd.pauseAfter("#f02"))
        assertTrue(ModeChoice.lockMs(toShort) > 3_000 + 4_500)
    }

    @Test
    fun turnStartNumberIsNotTheBib() {
        val c = ready(RaceVariant.TURN)
        c.planStart(5, true)
        now += 5_000
        c.ingest("Start 1: 26/12/21  03-00-08")
        assertEquals(listOf(5), c.course.map { it.bib })
        assertTrue(c.course.single().crossedAt != null)
        now += 4_000
        c.planStart(6, true)
        now += 5_000
        c.ingest("Start 1: 26/12/21  03-00-18")
        assertEquals(listOf(5, 6), c.course.map { it.bib })
        assertTrue(c.course.all { it.crossedAt != null })
        assertEquals(5, c.nextFinisher())
    }

    @Test
    fun turnStartOneDoesNotPickAForgottenAthleteOne() {
        val c = ready(RaceVariant.TURN)
        c.planStart(5, true)
        now += 5_000
        c.ingest("Start 1: 26/12/21  03-00-08")
        now += 4_000
        c.planStart(1, true)
        now += 4_000
        c.planStart(6, true)
        now += 5_000
        c.ingest("Start 1: 26/12/21  03-00-21")
        assertTrue(c.course.single { it.bib == 6 }.crossedAt != null)
        assertTrue(c.course.filter { it.bib == 1 }.all { it.crossedAt == null })
    }

    @Test
    fun turnGateOpenedWithoutArmingAddsNobody() {
        val c = ready(RaceVariant.TURN)
        c.planStart(7, true)
        now += 5_000
        c.ingest("Start 1: 26/12/21  03-04-25")
        now += 60_000
        c.ingest("Start 2: 26/12/21  03-05-25")
        now += 12_000
        c.ingest("Start 3: 26/12/21  03-05-37")
        assertEquals(listOf(7), c.course.map { it.bib })
        assertTrue(c.banner.orEmpty().contains("без «СТАРТ»"))
        assertEquals(listOf(7), c.strayBibs())
    }

    @Test
    fun turnStartArmedByPultIsKeptWhenItsMessageIsLost() {
        val c = ready(RaceVariant.TURN)
        c.ingest("@pult online")
        c.ingest("Start 4: 26/12/21  03-04-25")
        assertEquals(listOf(4), c.course.map { it.bib })
        assertTrue(c.strayBibs().isEmpty())
    }
}
