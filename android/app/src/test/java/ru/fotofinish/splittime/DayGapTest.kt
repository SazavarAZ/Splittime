package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.BatteryForecast
import ru.fotofinish.splittime.protocol.Competition
import ru.fotofinish.splittime.protocol.CompetitionRules
import ru.fotofinish.splittime.protocol.DemoSensor
import ru.fotofinish.splittime.protocol.FederationProtocol
import ru.fotofinish.splittime.protocol.FinishVideo
import ru.fotofinish.splittime.protocol.FisTime
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LineDelay
import ru.fotofinish.splittime.protocol.OperatorGate
import ru.fotofinish.splittime.protocol.ParallelHeat
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.PultCommands
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.S3Signer
import ru.fotofinish.splittime.protocol.SensorStartClock
import ru.fotofinish.splittime.protocol.SensorSwapJob
import ru.fotofinish.splittime.protocol.SessionPage
import ru.fotofinish.splittime.protocol.Announcer
import ru.fotofinish.splittime.protocol.BridgeBattery
import ru.fotofinish.splittime.protocol.CheckState
import ru.fotofinish.splittime.protocol.RadioCheck
import ru.fotofinish.splittime.protocol.Readiness
import ru.fotofinish.splittime.protocol.ReadinessInput
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.TelegramText
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TodayRoster
import ru.fotofinish.splittime.protocol.TrialRun
import java.util.TimeZone

class DayGapTest {
    @Test
    fun batteryForecastMatchesTheIphoneSlope() {
        val f = BatteryForecast()
        val t0 = 1_000_000_000L
        for (i in 0..6) {
            f.record("bridge", 80 - i * 10.0 / 6.0, false, t0 + i * 300_000L)
        }
        val hours = f.hoursLeft("bridge") ?: error("прогноз")
        assertEquals(3.25, hours, 0.05)
        assertTrue(f.text("bridge", t0)!!.contains("хватит примерно до"))
        val g = BatteryForecast()
        g.record("phone", 90.0, false, t0)
        g.record("phone", 85.0, false, t0 + 120_000)
        assertNull(g.hoursLeft("phone"))
        f.record("bridge", 60.0, true, t0 + 4_000_000)
        assertNull(f.hoursLeft("bridge"))
    }

    @Test
    fun pultStartListSkipsCourseTrialAndDuplicates() {
        assertEquals(listOf(5, 9), PultCommands.startList(listOf(5, 3, 5, 999, 7, 0, 9), false, listOf(3), setOf(7)))
        assertEquals(listOf(5, 3), PultCommands.startList(listOf(5, 3, 7), true, listOf(3), setOf(7)))
        val many = (1..80).toList()
        assertEquals(60, PultCommands.startList(many, true, emptyList(), emptySet()).size)
        assertEquals(10, PultCommands.startList(many, false, (200 until 250).toList(), emptySet()).size)
        assertEquals(listOf("@pult L r 5 9"), PultCommands.planStartList(listOf(5, 9), true, emptyList(), emptySet(), true))
        assertEquals("@pult O 7:12", PultCommands.courseCommand(listOf(7 to 12)))
        assertTrue(PultCommands.courseCommand(List(40) { it to 3000 }).length < 230)
    }

    @Test
    fun trialRunStaysOutOfTheProtocol() {
        val t = TrialRun()
        assertFalse(t.consume("Start 1: 26/12/07 10-00-00", 0))
        t.armAt(1_000)
        assertTrue(t.consume("Start 1: 26/12/07 10-00-00", 2_000))
        assertTrue(t.consume("Fin: 00-00-12-34", 14_000))
        assertTrue(t.phase is TrialRun.Phase.Done)
        assertTrue(t.covers("Fin: 00-00-12-34", 14_000))
        assertFalse(t.covers("Fin: 00-00-15-00", 14_000))
        assertTrue(t.coversPult(0, "0:12.34", 14_000))
        assertFalse(t.coversPult(0, "0:15.00", 14_000))
        assertFalse(t.coversPult(7, "0:12.34", 14_000))
        val early = TrialRun()
        early.armAt(1_000)
        assertTrue(early.coversPult(0, "0:12.34", 2_000))
        assertFalse(TrialRun().coversPult(0, "0:12.34", 2_000))
        assertFalse(TrialRun.verdict(0.25).first)
        assertTrue(TrialRun.verdict(12.34).first)
        val c = JudgeConsole { 5_000_000 }
        c.linkReady = true
        c.trial.armAt(5_000_000)
        c.ingest("Fin: 00-00-01-20")
        assertTrue(c.results.isEmpty())
    }

    /** Стартовый луч сработал сам: время пошло сразу после взвода, финиш — по пересечению (17.12.2026). */
    @Test
    fun trialRunWarnsAboutSelfTriggeredStart() {
        fun run(delay: Long, demo: Boolean = false) = TrialRun().apply {
            armAt(1_000, demo)
            assertTrue(consume("Start 1: 26/12/17 10-00-00", 1_000 + delay))
        }
        assertTrue(run(600).startedEarly)
        assertTrue(run(3_000).startedEarly)
        assertFalse(run(5_000).startedEarly)
        assertFalse(run(1_400, demo = true).startedEarly)
        val t = run(600)
        assertTrue(t.consume("Start 1: 26/12/17 10-00-00", 9_000))
        assertTrue(t.startedEarly)
        assertEquals(TrialRun.EARLY_START_TEXT, TrialRun.step(t.phase, 9_500, null, false, t.startedEarly).warning)
        assertTrue(t.consume("Fin: 00-00-12-00", 13_000))
        val bad = TrialRun.step(t.phase, 13_000, null, false, t.startedEarly)
        assertEquals(false, bad.ok)
        assertEquals("12.00 с. " + TrialRun.EARLY_START_TEXT, bad.message)
        val late = run(6_000)
        assertTrue(late.consume("Fin: 00-00-12-00", 19_000))
        assertEquals(true, TrialRun.step(late.phase, 19_000, null, false, late.startedEarly).ok)
        val both = TrialRun.verdict(0.25, true).second
        assertTrue(both.contains("финишный луч") && both.contains(TrialRun.EARLY_START_TEXT))
        t.armAt(20_000)
        assertFalse(t.startedEarly)
    }

    @Test
    fun demoTrialStartOpensTheGateWithoutABridge() {
        assertEquals(DemoSensor.Kind.SYNC, DemoSensor.kind("#T"))
        assertEquals(DemoSensor.Kind.OK, DemoSensor.kind("#n999"))
        assertEquals(DemoSensor.Kind.OK, DemoSensor.kind("#t12.00.00"))
        assertNull(TrialRun.blocked(true, false, false, true, false, false, false))
        assertEquals("Нет связи с датчиком", TrialRun.blocked(false, false, false, true, false, false, false))
        val blocked = "На трассе спортсмены — дождитесь финиша"
        val held = TrialRun.step(TrialRun.Phase.Idle, 0, blocked, true)
        assertFalse(held.canArm)
        assertEquals("Взвести старт", held.armTitle)
        assertEquals(blocked, held.block)
        val c = JudgeConsole { 5_000_000 }
        c.demo = true
        c.linkReady = false
        c.trial.armAt(5_000_000)
        val line = DemoSensor.startLine(1, 5_000_000)
        assertTrue(line.startsWith("Start 1:"))
        c.ingest(line)
        val running = c.trial.phase as TrialRun.Phase.Running
        assertEquals(5_000_000L, running.at)
        assertTrue(c.course.isEmpty())
        assertTrue(c.results.isEmpty())
        val step = TrialRun.step(running, 5_002_500, blocked, true)
        assertEquals("2.5", step.clock)
        assertEquals("Старт засчитан. Пересеките финишный луч", step.message)
        assertTrue(step.demoFinish)
        assertFalse(step.canArm)
        assertEquals("", step.block)
        c.ingest(TimeFormat.demoFin(12.34))
        val done = c.trial.phase as TrialRun.Phase.Done
        assertEquals(12.34, done.seconds, 0.001)
        assertTrue(c.course.isEmpty())
        assertTrue(c.results.isEmpty())
        assertTrue(c.results.none { it.bib == 999 })
        val verdict = TrialRun.step(done, 5_020_000, null, true)
        assertTrue(verdict.message.startsWith("12.34"))
        assertTrue(verdict.canArm)
        assertEquals("Ещё раз", verdict.armTitle)
    }

    @Test
    fun parallelLaneComesFromTheFinishSensor() {
        val heat = ParallelHeat()
        heat.laneCount = 3
        heat.setBib(11, 1)
        heat.setBib(12, 2)
        assertEquals(2, ParallelHeat.journalLane("Fin3: 00-00-31-48", true, RaceVariant.PARALLEL, heat))
        assertNull(ParallelHeat.journalLane("Fin:  00-00-31-48", true, RaceVariant.PARALLEL, heat))
        assertNull(ParallelHeat.journalLane("Fin3: 00-00-31-48", false, RaceVariant.PARALLEL, heat))
        assertNull(ParallelHeat.journalLane("Fin3: 00-00-31-48", true, RaceVariant.SKI, heat))
        val c = JudgeConsole { 8_000_000 }
        c.variant = RaceVariant.PARALLEL
        c.heat.setBib(4, 1)
        c.heat.setBib(5, 2)
        c.ingest("Fin2: 00-00-31-48")
        assertEquals(4, c.results.single().bib)
        assertEquals(1, c.results.single().lane)
    }

    @Test
    fun competitionReversesTheTopAndTiesShareAPlace() {
        val c = Competition("id", "Слалом", 2, 2, listOf(1, 2, 3, 4))
        val results = listOf(
            row(1, 1, 30.0),
            row(2, 1, 28.0),
            row(3, 1, 28.0),
            row(4, 1, 40.0),
        )
        assertEquals(listOf(3, 2, 1, 4), CompetitionRules.order(c, results, 2))
        val standings = CompetitionRules.standings(c.copy(attempts = 1, ranksByBest = true), results) { "" }
        assertEquals(1, standings.first { it.bib == 2 }.place)
        assertEquals(1, standings.first { it.bib == 3 }.place)
        assertEquals(3, standings.first { it.bib == 1 }.place)
        assertEquals(31.47, FisTime.hundredths(31.479), 1e-9)
        assertEquals("1:02.50", FisTime.format(62.5))
        val text = FederationProtocol.text(results, "Гигант", 1_700_000_000_000L, athlete = { bib ->
            Athlete(bib, "Иванов", "Иван", 2012, Gender.MALE, "I", "СШОР")
        })
        assertTrue(text.contains("Место"))
        assertTrue(text.contains("002"))
    }

    @Test
    fun lineDelayTrustsTwoSamplesThreeSecondsApart() {
        val delay = LineDelay()
        delay.stamp(1_000, 10_000)
        val first = delay.lineArrived(10_100)
        assertFalse(delay.lastTrusted)
        assertEquals(10_100, first)
        delay.stamp(4_200, 13_200)
        delay.lineArrived(13_300)
        assertTrue(delay.lastTrusted)
    }

    @Test
    fun lateStartLineUsesTheSensorClock() {
        val zone = TimeZone.getTimeZone("UTC")
        val clock = SensorStartClock(zone)
        val line = "Start 1: 26/12/07 10-00-00"
        val stamp = SensorStartClock.stampOf(line, zone) ?: error("stamp")
        val arrived = stamp + 2_000
        assertEquals(arrived, clock.crossing(line, arrived))
        val late = clock.crossing("Start 1: 26/12/07 10-00-10", stamp + 20_000, learn = true)
        assertTrue(late < stamp + 20_000)
    }

    @Test
    fun swapNeedsTheOtherSensorAndOperator() {
        assertEquals(
            "Роли датчиков меняет телефон оператора",
            SensorSwapJob.reject(false, true, true, true, false, true, "AA", "BB"),
        )
        val job = SensorSwapJob("AA:BB:CC:DD:EE:01", "AA:BB:CC:DD:EE:02", 2)
        assertEquals(listOf("#i2-2"), job.start())
        assertEquals(listOf("@connect AA:BB:CC:DD:EE:02"), job.onConfig(2, "AA:BB:CC:DD:EE:01"))
        assertEquals(listOf("#i1-2"), job.onLinked("aa:bb:cc:dd:ee:02"))
        assertEquals(SensorSwapJob.Phase.DONE, job.onConfig(1, "AA:BB:CC:DD:EE:02").let { job.phase })
    }

    @Test
    fun clockRetriesOnceThenRefuses() {
        val c = JudgeConsole { 1_000 }
        c.beginClock()
        c.ingest("Invalid action")
        assertTrue(c.clockNeedsRetry)
        c.clockNeedsRetry = false
        c.ingest("Invalid action")
        assertEquals("refused", c.clockPhase)
        assertFalse(c.clockNeedsRetry)
    }

    @Test
    fun announcerVideoAndCloudUseTheIphoneWords() {
        val said = Announcer.resultText(12, 31.25, "31.25", 2)
        assertTrue(said.startsWith("Номер 12."))
        assertTrue(said.contains("31 и 25"))
        assertTrue(said.contains("второе место"))
        val window = FinishVideo.window(10_000)
        assertEquals(7_000L, window.first)
        assertEquals(12_000L, window.last)
        val parts = FinishVideo.covering(listOf(FinishVideo.Segment(6_000, 8_000), FinishVideo.Segment(0, 1_000)), 10_000)
        assertEquals(1, parts.size)
        assertEquals(31.0, FinishVideo.raceTime(3.0, 31.0), 0.001)
        val signed = S3Signer.put("bucket", "live/session.json", "{}".toByteArray(), "key", "secret", "20261211T120000Z")
        assertTrue(signed.authorization.startsWith("AWS4-HMAC-SHA256 Credential=key/"))
        assertTrue(signed.url.contains("storage.yandexcloud.net"))
        assertTrue(TelegramText.table(listOf("№", "Время"), listOf(listOf("7", "31.48"))).contains("31.48"))
        val page = SessionPage.json("Тренировка", "Старт", 10, emptyList(), emptyList(), null, emptyList(), listOf(7))
        assertTrue(page.contains("\"today\":[7]"))
        assertEquals("@connect AA force", OperatorGate.bridgeCommand("@connect AA", 2, false))
        assertNull(OperatorGate.bridgeCommand("@connect AA", 2, true))
    }

    @Test
    fun queueMoveAndShortTrackLateLap() {
        val roster = TodayRoster()
        roster.upsert(Athlete(1, "А", "Б", 2011, Gender.MALE))
        roster.upsert(Athlete(2, "В", "Г", 2012, Gender.FEMALE))
        roster.upsert(Athlete(3, "Д", "Е", 2013, Gender.MALE))
        roster.move(3, "first")
        assertEquals(3, roster.queue().first().bib)
        roster.move(3, "right")
        assertEquals(listOf(1, 3, 2), roster.queue().map { it.bib })
        val c = JudgeConsole { 50_000 }
        c.variant = RaceVariant.SHORT_TRACK
        c.course.add(ru.fotofinish.splittime.protocol.Starter(24, 1_000, 40_000, marks = listOf(10_000)))
        c.lapForTest(24, 20_000)
        assertEquals(40_000L, c.course.single().crossedAt)
        assertTrue(c.course.single().marks.contains(20_000))
    }

    @Test
    fun readinessShowsJournalClockAndBattery() {
        val checks = Readiness.checks(
            ReadinessInput(
                phase = "ready",
                linkName = "мост",
                authFailed = false,
                bridgeKnown = true,
                bridgeConnected = true,
                bridgeTarget = "AA",
                sensor = SensorConfig(number = 2, total = 2, board = 0, battery = 3.7),
                variant = RaceVariant.SKI,
                courseEmpty = true,
                canSend = true,
                watching = false,
                pultOwns = false,
                boardSetting = 0,
                radio = RadioCheck.Idle,
                startMac = "AA",
                finishMac = "BB",
                sensorVolts = 3.7,
                bridgeBattery = BridgeBattery(3700, false),
                bridgeForecast = "хватит примерно до 18:00 (≈ 3,2 ч)",
                phonePercent = 80,
                pultKnown = true,
                pultOnline = true,
                journalKnown = true,
                journalPending = 4,
                journalLast = 12,
                clockPhase = "notSet",
            ),
        )
        val journal = checks.first { it.id == "journal" }
        assertEquals("Не загружено записей: 4", journal.detail)
        assertEquals("Догрузить", journal.action)
        val clock = checks.first { it.id == "clock" }
        assertEquals("Поставить", clock.action)
        assertTrue(clock.detail.contains("#c"))
        val bridge = checks.first { it.id == "bridge-bat" }
        assertTrue(bridge.detail.contains("хватит примерно до 18:00"))
        assertEquals(CheckState.OK, checks.first { it.id == "phone-bat" }.state)
        assertEquals("Поменять местами", checks.first { it.id == "sensor-roles" }.action)
        assertTrue(Readiness.startBlockers(checks).none { it.id == "journal" || it.id == "clock" })
    }

    private fun row(bib: Int, run: Int, seconds: Double) = ProtocolEntry(
        id = bib * 10L + run, at = run * 1000L, bib = bib, seconds = seconds,
        display = FisTime.format(seconds), raw = "", manual = false, note = "",
        mode = "Слалом", bridgeSeq = null, demo = false, run = run, competitionId = "id",
    )
}
