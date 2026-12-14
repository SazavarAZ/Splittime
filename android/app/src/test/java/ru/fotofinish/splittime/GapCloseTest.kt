package ru.fotofinish.splittime

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.AthleteForm
import ru.fotofinish.splittime.protocol.AthleteBenchmark
import ru.fotofinish.splittime.protocol.BuiltinRoster
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.GoalSave
import ru.fotofinish.splittime.protocol.StartBib
import ru.fotofinish.splittime.protocol.StartTools
import ru.fotofinish.splittime.protocol.TodayRoster
import ru.fotofinish.splittime.protocol.AthleteGoals
import ru.fotofinish.splittime.protocol.BridgeSensorState
import ru.fotofinish.splittime.protocol.FinishEdit
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LiveEdit
import ru.fotofinish.splittime.protocol.LivePage
import ru.fotofinish.splittime.protocol.PngRgb
import ru.fotofinish.splittime.protocol.TeamLogo
import ru.fotofinish.splittime.ui.JudgeTab
import ru.fotofinish.splittime.ui.UiState
import ru.fotofinish.splittime.ui.screenText
import ru.fotofinish.splittime.protocol.StampFace
import ru.fotofinish.splittime.protocol.TrainingBounds
import ru.fotofinish.splittime.protocol.TrainingLog
import ru.fotofinish.splittime.protocol.TrainingSummaryPage
import java.io.File
import java.util.Calendar
import ru.fotofinish.splittime.protocol.BibRecognition
import ru.fotofinish.splittime.protocol.BleLink
import ru.fotofinish.splittime.protocol.Bracket
import ru.fotofinish.splittime.protocol.FinishClip
import ru.fotofinish.splittime.protocol.FinishVideo
import ru.fotofinish.splittime.protocol.HeatEntry
import ru.fotofinish.splittime.protocol.HeatOutcome
import ru.fotofinish.splittime.protocol.KeepAlivePolicy
import ru.fotofinish.splittime.protocol.KnockoutFormat
import ru.fotofinish.splittime.protocol.LineDelay
import ru.fotofinish.splittime.protocol.MemoryDelayStore
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ResultIds
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.SessionPage
import ru.fotofinish.splittime.protocol.ProtocolPdf
import ru.fotofinish.splittime.protocol.RunComparison
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.VideoStamp
import ru.fotofinish.splittime.protocol.ScoreboardJob
import ru.fotofinish.splittime.protocol.ScoreboardPlace
import ru.fotofinish.splittime.protocol.StableReading
import ru.fotofinish.splittime.protocol.TrainingWorkbook
import ru.fotofinish.splittime.protocol.GuideMenu
import ru.fotofinish.splittime.protocol.HubMenu
import ru.fotofinish.splittime.protocol.AthleteSearch
import ru.fotofinish.splittime.protocol.MoreBack
import ru.fotofinish.splittime.protocol.MoreMenu
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolTable
import ru.fotofinish.splittime.protocol.SensorSettings
import ru.fotofinish.splittime.protocol.SensorSetup
import ru.fotofinish.splittime.protocol.SettingsMenu
import ru.fotofinish.splittime.protocol.VolumeStart
import ru.fotofinish.splittime.protocol.Windows1251
import java.nio.charset.Charset

class GapCloseTest {
    @Test
    fun lineDelaySurvivesRelaunchForTheSameBridge() {
        val store = MemoryDelayStore()
        val t0 = System.currentTimeMillis() - 600_000
        var delay = LineDelay(store)
        delay.connected()
        delay.identified("AA#7", t0)
        line(delay, 300.0, t0)
        line(delay, 310.0, t0 + 10_000)
        assertTrue(delay.lastTrusted)

        delay = LineDelay(store)
        delay.connected()
        delay.identified("AA#7", t0 + 400_000)
        val atLate = t0 + 400_000
        val late = line(delay, 300.0 + 400 - 9, atLate)
        assertTrue(kotlin.math.abs(atLate - late - 9_000) < 50)
        assertTrue(delay.lastTrusted)

        val other = LineDelay(store)
        other.connected()
        other.identified("CC#1", t0 + 30_000)
        assertEquals("AA#7", store.string(LineDelay.KEY_BOOT))
        val fresh = LineDelay(store)
        fresh.connected()
        fresh.identified("CC#1", t0 + 40_000)
        val at = t0 + 40_000
        val arrived = line(fresh, 300.0 + 40 - 60, at)
        assertEquals(at, arrived)
        assertFalse(fresh.lastTrusted)
    }

    @Test
    fun scoreboardWritesBothSensorsThenReturns() {
        assertEquals(
            "Датчики настраивает телефон оператора",
            ScoreboardJob.reject(false, true, true, true, false, true, 1, "BB", "AA"),
        )
        val job = ScoreboardJob(ScoreboardPlace.FINISH, "AA", "BB")
        assertEquals(listOf("#b1"), job.start())
        assertEquals(listOf("@connect BB"), job.onConfig(1, 1))
        assertEquals(listOf("?z"), job.onLinked("bb"))
        assertEquals(listOf("#b1"), job.onConfig(0, 2))
        assertEquals(listOf("@connect AA"), job.onConfig(1, 2))
        job.onLinked("AA")
        assertEquals(ScoreboardJob.Phase.DONE, job.phase)
        assertTrue(job.success!!.contains("Оба датчика"))
        assertTrue(job.success!!.contains("b1"))
    }

    @Test
    fun bracketMatchesTheIphoneHeatsAndPenalty() {
        assertEquals(listOf(1, 8, 4, 5, 2, 7, 3, 6), Bracket.order(8))
        assertEquals(
            listOf(1, 16, 8, 9, 4, 13, 5, 12, 2, 15, 7, 10, 3, 14, 6, 11),
            Bracket.order(16),
        )
        assertEquals(
            listOf(listOf(1, 4, 5, 8), listOf(2, 3, 6, 7)),
            Bracket(KnockoutFormat.SNOWBOARD_CROSS, 8, emptyList()).firstRoundSeeds(),
        )
        val outcome = HeatOutcome()
        outcome[1] = HeatEntry(run1 = 20.0, run2 = 20.6)
        outcome[2] = HeatEntry(run1 = 20.8, run2 = 20.0)
        val pair = Bracket.parallel(1, 2, outcome) { it }
        assertEquals(0.5, pair.penalties[2] ?: 0.0, 1e-9)
        assertEquals(listOf(2, 1), pair.ranking)
        val grid = Bracket(KnockoutFormat.PARALLEL, 8, listOf(11, 12, 13, 14, 15, 16))
        val first = grid.rounds()[0].heats
        assertEquals(listOf(11), first[0].ranking)
        assertTrue(first[0].walkover)
        assertEquals(listOf(14, 15), first[1].bibs)
    }

    @Test
    fun exportsAreWindows1251XlsxAndA4Pdf() {
        val bytes = Windows1251.encode("Старт")
        assertArrayEquals(byteArrayOf(0xD1.toByte(), 0xF2.toByte(), 0xE0.toByte(), 0xF0.toByte(), 0xF2.toByte()), bytes)
        val xlsx = TrainingWorkbook.xlsx(emptyList(), { null }, "сегодня", "Лыжи")
        assertEquals("PK", String(xlsx.copyOf(2), Charsets.US_ASCII))
        val xml = String(xlsx, Charset.forName("ISO-8859-1"))
        TrainingWorkbook.SHEETS.forEach { name ->
            val asZip = String(name.toByteArray(Charsets.UTF_8), Charset.forName("ISO-8859-1"))
            assertTrue(xml.contains(asZip))
        }
        val pdf = ProtocolPdf.bytes(listOf("Протокол"), "11 декабря 2026, 23:00")
        val text = String(pdf, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4"))
        assertTrue(text.contains("0 0 595 842"))
        assertEquals(
            "СплитТайм SBL · Ski&Board Liberty · создано 11 декабря 2026, 23:00 · стр. 1",
            ProtocolPdf.footer("11 декабря 2026, 23:00", 1),
        )
    }

    @Test
    fun cameraBibAndClipFollowTheIphoneRules() {
        assertEquals(listOf(17, 17), BibRecognition.numbers(listOf("№ 17", "017")))
        assertEquals(12, BibRecognition.pick(listOf(4, 12), setOf(12)))
        assertNull(BibRecognition.pick(listOf(4), setOf(12)))
        val stable = StableReading()
        assertNull(stable.feed(7))
        assertNull(stable.feed(7))
        assertEquals(7, stable.feed(7))
        assertEquals("42.mp4", FinishClip.fileName(42))
        val segments = listOf(0L to 2_000L, 2_000L to 4_000L, 4_000L to 6_000L, 6_000L to 8_000L)
        assertEquals(listOf(2_000L to 4_000L, 4_000L to 6_000L, 6_000L to 8_000L), FinishClip.covering(segments, 5_000))
        assertEquals(350L, BleLink.tailFlushMs(false))
        assertEquals(3_000L, BleLink.tailFlushMs(true))
        assertTrue(BleLink.isBridge("FotoFinish-Bridge"))
        assertFalse(BleLink.isBridge("HC-06"))
        assertEquals(
            "0000ffe1-0000-1000-8000-00805f9b34fb",
            BleLink.pickWrite(listOf("0000fff2-0000-1000-8000-00805f9b34fb", "0000ffe1-0000-1000-8000-00805f9b34fb")),
        )
        assertTrue(BleLink.fallBackToWifi(true, false, listOf("Наушники")))
        assertFalse(BleLink.fallBackToWifi(true, false, listOf("FotoFinish-Bridge")))
    }

    @Test
    fun keepAliveHoldsTheLinkWhenTheScreenTurnsOff() {
        assertEquals(KeepAlivePolicy.Start.STICKY, KeepAlivePolicy.start())
        assertEquals(KeepAlivePolicy.Screen.HOLD, KeepAlivePolicy.onScreenOff())
        assertEquals(KeepAlivePolicy.Screen.HOLD, KeepAlivePolicy.onScreenOn())
        assertEquals("dataSync", KeepAlivePolicy.FOREGROUND_TYPE)
        assertTrue(KeepAlivePolicy.locks.contains("partial-wake"))
        assertTrue(KeepAlivePolicy.locks.contains("wifi-high-perf"))
        assertEquals(7, KeepAlivePolicy.NOTIFICATION_ID)
    }

    @Test
    fun finishClipSplicesTheTwoSecondPiecesAroundTheFinish() {
        val segments = listOf(
            FinishVideo.Segment(0, 2_000),
            FinishVideo.Segment(2_000, 4_000),
            FinishVideo.Segment(4_000, 6_000),
            FinishVideo.Segment(6_000, 8_000),
        )
        val slices = FinishVideo.splice(segments, 5_000)
        assertEquals(3, slices.size)
        assertEquals(1, slices[0].index)
        assertEquals(0L, slices[0].fromMs)
        assertEquals(2_000L, slices[0].toMs)
        assertEquals(0L, slices[0].timelineMs)
        assertEquals(2_000L, slices[1].timelineMs)
        assertEquals(3, slices[2].index)
        assertEquals(0L, slices[2].fromMs)
        assertEquals(1_000L, slices[2].toMs)
        assertEquals(4_000L, slices[2].timelineMs)
        val partial = FinishVideo.splice(listOf(FinishVideo.Segment(0, 2_000)), 3_500)
        assertEquals(500L, partial.single().fromMs)
        assertEquals(2_000L, partial.single().toMs)
        assertEquals("30.00" to false, FinishVideo.overlay(31.0, 10_000, 9_000))
        assertEquals(TimeFormat.format(31.0) to true, FinishVideo.overlay(31.0, 10_000, 10_000))
        assertEquals(2_300L, FinishVideo.SPLICE_WAIT_MS)
    }

    @Test
    fun heatResultTypedOnTheBracketDecidesThePair() {
        val grid = Bracket.make(KnockoutFormat.PARALLEL, listOf(1, 2, 3, 4), 4)
        val heat = grid.rounds().first().heats.first { it.ranking == null }
        assertEquals("R0-H0", heat.id)
        val outcome = HeatOutcome()
        outcome[heat.bibs[0]] = HeatEntry.fromText("20.00", "20.00")
        outcome[heat.bibs[1]] = HeatEntry.fromText("21.0", "21,0")
        grid.outcomes[heat.id] = outcome
        val decided = grid.rounds().first().heats.first { it.id == heat.id }
        assertEquals(heat.bibs[0], decided.ranking?.first())
        assertEquals("DNF", HeatEntry.fromText("dnf", "19.0").run1Status)
        val cross = Bracket.make(KnockoutFormat.SNOWBOARD_CROSS, listOf(1, 2, 3, 4), 4)
        val board = cross.rounds().first().heats.first { it.ranking == null }
        val places = HeatOutcome()
        board.bibs.forEachIndexed { index, bib -> places[bib] = HeatEntry.fromPlace((index + 1).toString()) }
        cross.outcomes[board.id] = places
        assertEquals(board.bibs, cross.rounds().first().heats.first { it.id == board.id }.ranking)
    }

    @Test
    fun workbookChartsAndColoredPdfMatchTheIphoneLayout() {
        val at = System.currentTimeMillis()
        val items = listOf(
            entry(1, at, 7, 30.0),
            entry(2, at + 1_000, 7, 29.5),
            entry(3, at + 2_000, 8, 31.0),
            entry(4, at + 3_000, 9, 30.0),
        )
        val xlsx = TrainingWorkbook.xlsx(items, { null }, "сегодня", "Лыжи")
        val xml = String(xlsx, Charset.forName("ISO-8859-1"))
        assertTrue(xml.contains("xl/charts/chart1.xml"))
        assertTrue(xml.contains("xl/charts/chart2.xml"))
        assertTrue(xml.contains("c:lineChart"))
        assertTrue(xml.contains("2A78D6"))
        assertTrue(xml.contains("EB6834"))
        val title = String("Прогресс по попыткам, с".toByteArray(Charsets.UTF_8), Charset.forName("ISO-8859-1"))
        assertTrue(xml.contains(title))
        val tied = ProtocolPdf.standings(
            listOf(entry(1, at, 1, 30.0), entry(2, at + 1, 2, 30.0), entry(3, at + 2, 3, 31.0)),
            { "" },
        )
        assertEquals(listOf("1", "1", "3"), tied.map { it.cells[0] })
        val rows = ProtocolPdf.standings(items, { "Иванов" })
        assertTrue(rows.first().green)
        val pdf = ProtocolPdf.colored("Кубок", rows, "11.12.2026")
        val text = String(pdf, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4"))
        assertTrue(text.contains("0 0 595 842"))
        assertTrue(text.contains("1 0.48 0 rg"))
        assertTrue(text.contains("0.15 0.15 0.15 rg"))
        assertTrue(text.contains("0.96 0.96 0.96 rg"))
        assertTrue(text.contains("0.10 0.62 0.27 rg"))
        assertTrue(text.contains("0.40 0.40 0.40 rg"))
    }

    @Test
    fun raceGoalFollowsTheTrainingAndTheFinishNote() {
        val book = HashMap<String, String?>()
        val goals = AthleteGoals({ book[it] }, { key, value -> if (value == null) book.remove(key) else book[key] = value })
        val now = System.currentTimeMillis()
        assertEquals(61.5, AthleteGoals.parse("1:01.50")!!, 0.001)
        assertNull(AthleteGoals.parse("1:60"))
        goals.set(12, "1:01.50", null, false, now)
        assertEquals(61.5, goals.goal(12, null, false, now)!!, 0.001)
        goals.adopt(now)
        assertNull(goals.goal(12, null, false, now))
        assertEquals(61.5, goals.goal(12, now, true, now)!!, 0.001)
        assertNull(goals.goal(12, now, false, now))
        val earlier = entry(1, now - 60_000, 12, 31.0)
        val better = entry(2, now - 30_000, 12, 30.5)
        val later = entry(3, now, 12, 10.0)
        val demo = entry(4, now - 50_000, 12, 5.0, demo = true)
        val met = RunComparison.notes(better, listOf(earlier, better, later, demo), 31.5)
        assertEquals("Лучшая попытка тренировки: −${TimeFormat.format(0.5)}", met[0].text)
        assertTrue(met[0].good)
        assertEquals("Цель ${TimeFormat.format(31.5)} выполнена", met[1].text)
        val missed = RunComparison.notes(entry(5, now - 10_000, 12, 33.0), listOf(earlier), 31.5)
        assertEquals("+2.00 к лучшей в тренировке 31.00", missed[0].text)
        assertFalse(missed[0].good)
        assertEquals("+1.50 до цели 31.50", missed[1].text)
        val onlyDemo = RunComparison.notes(entry(6, now, 12, 40.0), listOf(demo), null)
        assertTrue(onlyDemo.isEmpty())
    }

    @Test
    fun finishFrameStampMatchesTheIphoneLabel() {
        val before = VideoStamp.label(1920, 31.0, 10_000, 9_000)
        assertEquals("30.00", before.text)
        assertFalse(before.finished)
        assertEquals(1.0, before.red, 0.001)
        assertEquals(64.0 * 1920 / 1080, before.fontPx, 0.001)
        assertEquals(14.0 * 1920 / 1080, before.padPx, 0.001)
        assertEquals(1920 * 0.025, before.bottomGapPx, 0.001)
        assertEquals(VideoStamp.BAR_ALPHA, 0.55, 0.001)
        val after = VideoStamp.label(720, 31.0, 10_000, 10_000)
        assertEquals(TimeFormat.format(31.0), after.text)
        assertTrue(after.finished)
        assertEquals(VideoStamp.GREEN_R, after.red, 0.001)
        assertEquals(VideoStamp.GREEN_G, after.green, 0.001)
        assertEquals(VideoStamp.GREEN_B, after.blue, 0.001)
        assertEquals(64.0, after.fontPx, 0.001)
        assertEquals(18.0, after.bottomGapPx, 0.001)
        assertTrue(FinishVideo.overlay(null, 0, 1_700_000_000_000).first.matches(Regex("\\d{2}:\\d{2}:\\d{2}\\.\\d{2}")))
    }

    @Test
    fun seasonBenchmarkPicksAPeerAndReportsThePercentGap() {
        val book = HashMap<String, String?>()
        val marks = AthleteBenchmark({ book["k"] }, { book["k"] = it })
        marks.set(12, 12)
        assertNull(marks.ref(12))
        marks.set(12, 7)
        assertEquals(7, marks.ref(12))
        val mine = mapOf("2026-12-11|лыжи" to 32.0, "2026-12-10|лыжи" to 30.0)
        val ref = mapOf("2026-12-11|лыжи" to 40.0)
        val gaps = AthleteBenchmark.gaps(mine, ref)
        assertEquals(1, gaps.size)
        assertEquals(-20.0, gaps.single().second, 0.001)
        val candidates = listOf(
            AthleteBenchmark.Candidate(2, 2014, setOf("a", "b")),
            AthleteBenchmark.Candidate(3, 2014, setOf("a")),
            AthleteBenchmark.Candidate(4, 2011, setOf("a", "b", "c")),
        )
        assertEquals(2, AthleteBenchmark.peer(1, 2014, candidates, setOf("a", "b")))
        assertEquals(3, AthleteBenchmark.peer(1, 2014, listOf(candidates[1], AthleteBenchmark.Candidate(5, 2014, setOf("a"))), setOf("a")))
        assertNull(AthleteBenchmark.peer(1, null, candidates, setOf("a")))
        val others = AthleteBenchmark.sortedOthers(
            2014,
            listOf(Athlete(9, "А", "", 2012, Gender.MALE), Athlete(3, "Б", "", 2014, Gender.MALE), Athlete(1, "Я", "", 2014, Gender.MALE)),
            1,
        )
        assertEquals(listOf(3, 9), others.map { it.bib })
    }

    @Test
    fun parentPageMatchesTheIphoneAndResultIdsAreUuids() {
        val html = LivePage.html()
        assertTrue(html.contains("fetch('data.json'"))
        assertTrue(html.contains("Мой спортсмен"))
        assertTrue(html.contains("SKI&amp;BOARD LIBERTY"))
        assertTrue(html.contains(LivePage.OK))
        assertTrue(html.contains("2000"))
        assertFalse(html.contains("__REFRESH"))
        assertEquals("−0,27", LivePage.correctionPercent(2680.0))
        assertNull(LivePage.correctionPercent(0.0))
        var now = 5_000_000L
        val console = JudgeConsole { now }
        console.linkReady = true
        console.bridgeState = BridgeSensorState.Connected("x")
        console.sensorConfig = SensorConfig(number = 1, total = 2, mode = 0, version = "3.3")
        console.planStart(7, false)
        console.ingest("Start 1: x")
        val crossed = console.course.single().crossedAt!!
        now = crossed + 31_480
        console.ingest("Fin: 00-00-31-48")
        val row = console.results.single()
        assertTrue(ResultIds.isUuid(row.uuid!!))
        assertEquals(row.uuid, ResultIds.of(row))
        val session = SessionPage.json("Тренировка", "Старт", now, console.results, emptyList(), null, emptyList(), emptyList())
        assertTrue(session.contains(row.uuid!!))
        assertTrue(console.applyRemoteEdit(FinishEdit("bib", row.uuid, 8, "Финиш")))
        assertEquals(8, console.results.single().bib)
        val old = entry(4, now, 4, 40.0)
        assertEquals(ResultIds.stable(4), ResultIds.of(old))
        val data = LivePage.snapshot(console.results, emptyList(), { "Иванов" }, { 2014 }, now)
        assertTrue(data.contains("\"title\":\"Тренировка\""))
        assertTrue(data.contains("008"))
        assertTrue(data.contains("Иванов"))
        assertTrue(data.contains("Лучшее время"))
        val gate = ru.fotofinish.splittime.protocol.EditorAccess(mapOf("abcdefghij123456" to "Финиш"))
        val reply = LiveEdit.respond(
            "GET /data.json?k=secret HTTP/1.1\r\n\r\n",
            "secret",
            gate,
            now,
            pageHtml = html,
            dataJson = data,
        ) { false }
        assertTrue(reply.contains("200"))
        assertTrue(reply.contains("Лучшее время"))
        val page = LiveEdit.respond("GET /?k=secret HTTP/1.1\r\n\r\n", "secret", gate, now, pageHtml = html, dataJson = data) { false }
        assertTrue(page.contains("Мой спортсмен"))
        assertFalse(page.contains("<table><tr><th>Номер</th>"))
    }

    @Test
    fun seasonChartSplitsTwoTrainingsOnTheSameDay() {
        val base = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        fun at(hours: Double) = base + (hours * 3_600_000.0).toLong()
        val morning = TrainingBounds.Span(at(9.0), at(11.0))
        val bounds = TrainingBounds(listOf(morning), at(18.0), null)
        assertEquals(at(9.0), bounds.key(at(10.0)).trainingStart)
        assertEquals(at(18.0), bounds.key(at(19.0)).trainingStart)
        assertNull(bounds.key(at(8.0)).trainingStart)
        assertEquals(at(11.0), bounds.key(at(12.0)).after)
        assertFalse(bounds.same(at(10.0), at(19.0)))
        assertTrue(TrainingBounds.none.same(at(10.0), at(19.0)))
        assertEquals(TrainingBounds.ymd(at(10.0)) + " 09:00:00", bounds.seasonKey(at(10.0)))
        assertEquals(TrainingBounds.ymd(at(19.0)) + " 18:00:00", bounds.seasonKey(at(19.0)))
        assertTrue(bounds.seasonKey(at(12.0)).endsWith("11:00:00~"))
        assertEquals(TrainingBounds.ymd(at(30.0)) + " 00:00:00", bounds.seasonKey(at(30.0)))
        val items = listOf(
            entry(1, at(10.0), 7, 25.0),
            entry(2, at(18.5), 7, 40.0),
            entry(3, at(19.0), 7, 39.0),
            entry(4, at(10.0), 8, 24.0),
            entry(5, at(19.0), 8, 38.0),
        )
        assertEquals(40.0, RunComparison.bestBefore(items[2], items, bounds)!!, 0.001)
        assertEquals(25.0, RunComparison.bestBefore(items[2], items)!!, 0.001)
        val json = LivePage.snapshot(
            items, emptyList(), { "" }, { null }, at(20.0),
            benchmarks = mapOf(7 to 8), bounds = bounds,
        )
        assertTrue(json.contains("09:00:00|лыжи"))
        assertTrue(json.contains("18:00:00|лыжи"))
        assertTrue(json.contains("4.2"))
        assertTrue(json.contains("2.6"))
        val book = HashMap<String, String?>()
        val log = TrainingLog({ book["past"] }, { book["past"] = it })
        assertNull(log.finish(at(10.0), null, false))
        log.begin(at(9.0), null, null)
        assertEquals(at(11.0), log.finish(at(11.0), at(9.0), false))
        assertNull(log.finish(at(12.0), at(9.0), true))
        assertEquals(listOf(TrainingBounds.Span(at(9.0), at(11.0))), log.past())
        assertEquals(at(13.0), log.finish(at(12.5), at(13.0), false))
    }

    @Test
    fun clubLogoIsDrawnInThePdfHeader() {
        assertEquals(600 to 300, TeamLogo.fitted(1200, 600))
        assertEquals(100 to 50, TeamLogo.fitted(100, 50))
        assertEquals(1 to 1, TeamLogo.fitted(0, 40))
        val file = File("src/main/res/raw/club_logo.png")
        assertTrue(file.exists())
        val image = PngRgb.decode(file.readBytes())
        assertTrue(image != null)
        assertEquals(484, image!!.width)
        assertEquals(560, image.height)
        val pixel = (280 * image.width + 242) * 3
        assertEquals(0, image.rgb[pixel].toInt() and 0xFF)
        assertEquals(0x76, image.rgb[pixel + 1].toInt() and 0xFF)
        assertEquals(0xBE, image.rgb[pixel + 2].toInt() and 0xFF)
        val rows = listOf(ProtocolPdf.Row(listOf("1", "007", "Иванов", "25.00", "—"), green = true))
        val pdf = String(ProtocolPdf.colored("Кубок", rows, "11.12.2026", file.readBytes()), Charsets.ISO_8859_1)
        assertTrue(pdf.contains("/Subtype /Image"))
        assertTrue(pdf.contains("/Width 484"))
        assertTrue(pdf.contains("/Height 560"))
        assertTrue(pdf.contains("/Im1 Do"))
        assertTrue(pdf.contains("1 0.48 0 rg"))
        assertEquals(64.0 * 484 / 560, ProtocolPdf.logoWidth(image), 0.001)
    }

    @Test
    fun trainingPageCarriesTheClubLogoAndTheStampUsesHeros() {
        val logo = File("src/main/res/raw/club_logo.png").readBytes()
        val at = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 18, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val items = listOf(
            entry(1, at, 7, 31.48),
            entry(2, at + 60_000, 7, 30.0),
            entry(3, at + 120_000, 8, 40.0),
            ProtocolEntry(4, at + 180_000, 9, null, "DNS", "DNS", false, "", "лыжи", null, false),
            entry(5, at + 200_000, 8, 33.0).copy(mode = "сноуборд"),
        )
        val page = TrainingSummaryPage.build(items, "лыжи", at, { bib -> if (bib == 7) "Иванов" else "" }, logo)
        assertTrue(page != null)
        assertEquals("31,48", TrainingSummaryPage.ruSeconds(31.48))
        assertEquals("№ 007 · Иванов", page!!.rows.first { it.bib == 7 }.label)
        assertEquals(30.0, page.rows.first { it.bib == 7 }.best!!, 0.001)
        assertEquals(2, page.rows.first { it.bib == 7 }.attempts)
        assertTrue(page.rows.none { it.bib == 9 })
        assertTrue(page.html.contains("data:image/png;base64,"))
        assertTrue(page.html.contains("class=\"logo\""))
        assertTrue(page.html.contains("Лучшее время"))
        assertTrue(page.html.contains("Ski&amp;Board Liberty"))
        assertTrue(page.html.contains("protocol.pdf"))
        assertTrue(page.text.startsWith("Тренировка "))
        assertEquals(
            "https://storage.yandexcloud.net/bucket/live/t/${page.fileDay}/index.html",
            TrainingSummaryPage.archiveUrl("bucket", "live", page.fileDay),
        )
        val bare = TrainingSummaryPage.html("11 декабря 2026, 18:05", "лыжи", page.rows, null)
        assertFalse(bare.contains("<img"))
        val font = File("src/main/assets/fonts/texgyreheros-bold.otf")
        assertTrue(font.exists())
        assertTrue(String(font.readBytes(), Charsets.ISO_8859_1).contains("TeX Gyre Heros"))
        assertEquals("fonts/texgyreheros-bold.otf", StampFace.ASSET)
        assertEquals("HelveticaNeue-Bold", StampFace.IPHONE_FONT)
        assertEquals("TeX Gyre Heros", StampFace.FAMILY)
    }

    @Test
    fun bottomTabsMatchTheIphoneBar() {
        assertEquals(
            listOf(
                "Тренировка" to "figure.skiing.downhill",
                "Протокол" to "list.number",
                "Спортсмены" to "person.2.fill",
                "Ещё" to "square.grid.2x2.fill",
            ),
            JudgeTab.entries.map { it.title to it.symbol },
        )
    }

    @Test
    fun athleteSearchUsesTheBibOnScreenAndBackLeavesParents() {
        val list = BuiltinRoster.parse(File("src/main/assets/BuiltinRoster.csv").readText())
        fun hits(query: String) = list.filter { AthleteSearch.matches(it.name, it.bib, query) }.map { it.bib }
        assertEquals(listOf(1), hits("001"))
        assertEquals("Прозорова Мирослава", list.first { it.bib == 1 }.name)
        assertTrue(hits("0").containsAll(listOf(1, 10, 20)))
        assertTrue(hits("прозорова").containsAll(listOf(1, 23)))
        assertEquals(listOf(1), hits("Мирослава"))
        assertEquals(listOf(10), hits("Новосельский"))
        assertTrue(hits("нет такого").isEmpty())
        assertEquals(list.map { it.bib }, hits("  "))
        assertEquals(MoreBack.Place(null, null), MoreBack.pop("parents", null))
        assertEquals(MoreBack.Place("settings", null), MoreBack.pop("settings", "phone"))
        assertEquals(MoreBack.Place(null, null), MoreBack.pop("settings", null))
        assertEquals(MoreBack.Place(null, null), MoreBack.pop(null, null))
    }

    @Test
    fun builtinRosterMatchesTheIphoneList() {
        val bundled = File("src/main/assets/BuiltinRoster.csv").readText().trim().replace("\r\n", "\n")
        val iphone = File("../../FotoFinish/BuiltinRoster.csv").readText().trim().replace("\r\n", "\n")
        assertEquals(iphone, bundled)
        val list = BuiltinRoster.parse(bundled)
        assertEquals(46, list.size)
        assertEquals(Athlete(1, "Прозорова", "Мирослава", 2020, Gender.FEMALE, "", "Лыжная свобода"), list.first())
        assertEquals(Athlete(10, "Новосельский", "Роман", 2016, Gender.MALE, "3 юн", "Лыжная свобода"), list.first { it.bib == 10 })
        assertEquals(Athlete(46, "Веселитская", "Елена", 2001, Gender.FEMALE, "", "ГАУ ЛО ЦСП"), list.last())
        assertFalse(list.any { it.club.contains("г.р.") })
        val installed = BuiltinRoster.install(emptyList(), emptyList(), null, list)
        assertTrue(installed.applied)
        assertEquals(list, installed.master)
        assertTrue(installed.today.isEmpty())
        val kept = BuiltinRoster.install(installed.master, listOf(list.first()), BuiltinRoster.VERSION, list)
        assertFalse(kept.applied)
        assertEquals(listOf(list.first()), kept.today)
        val replaced = BuiltinRoster.install(
            listOf(Athlete(7, "Иванов", "Иван", 2010, Gender.MALE)),
            listOf(Athlete(7, "Иванов", "Иван", 2010, Gender.MALE)),
            null,
            list,
        )
        assertTrue(replaced.replaced)
        assertTrue(replaced.today.isEmpty())
        assertEquals("Прозорова", replaced.master.first().lastName)
        val (parsed, skipped) = TodayRoster.parse("10;Новосельский;Роман;2016;М;3 юн;Лыжная свобода;М, 2016 г.р.")
        assertEquals(0, skipped)
        assertEquals("Лыжная свобода", parsed.single().club)
        assertEquals("3 юн", parsed.single().rank)
    }

    @Test
    fun deadControlsFollowTheIphoneHandlers() {
        assertEquals(listOf(StartTools.CAMERA to StartTools.CAMERA_LABEL), StartTools.aboveKeypad(true))
        assertEquals(
            listOf(StartTools.CAMERA to StartTools.CAMERA_LABEL, StartTools.KEYPAD to StartTools.KEYPAD_LABEL),
            StartTools.aboveKeypad(false),
        )
        assertEquals("camera.viewfinder", StartTools.CAMERA)
        assertEquals("circle.grid.3x3.fill", StartTools.KEYPAD)
        assertTrue(StartTools.keypadShown(false, true))
        assertFalse(StartTools.keypadShown(false, false))
        assertTrue(StartTools.keypadShown(true, false))
        assertEquals("#T", Cmd.sync)
        assertEquals("#l", Cmd.laser)
        assertEquals(1, StartBib.shown("", null, 1))
        assertEquals(4, StartBib.shown("", 4, 1))
        assertEquals(12, StartBib.shown("12", 4, 1))
        assertEquals("Сначала наберите номер", GoalSave.message(0, "1:01.50"))
        assertEquals("Не разобрал время. Например 1:01.50", GoalSave.message(7, "1:60"))
        assertEquals("Цель № 007: 1:01.50", GoalSave.message(7, "1:01.50"))
        assertEquals("Цель № 007 снята", GoalSave.message(7, " "))
        assertTrue(GoalSave.keeps("1:01.50"))
        assertFalse(GoalSave.keeps("1:60"))
        assertEquals("Номер — от 0 до 999", AthleteForm.problem("", "А", "Б", "2014"))
        assertEquals("Заполните фамилию", AthleteForm.problem("1", " ", "Б", "2014"))
        assertEquals("Заполните имя", AthleteForm.problem("1", "А", "", "2014"))
        assertEquals("Год рождения — четыре цифры, например 2014", AthleteForm.problem("1", "А", "Б", ""))
        assertEquals("Номер 999 — пробный заезд, в список не ставится.", AthleteForm.problem("999", "А", "Б", "2014"))
        assertNull(AthleteForm.problem("1", "А", "Б", "2014"))
        assertEquals(Gender.MALE, Gender.parse("М"))
        assertEquals(Gender.FEMALE, Gender.parse("Ж"))
    }

    @Test
    fun initialUiStateDoesNotPassNullIntoNonNullText() {
        val names = listOf(
            "linkTitle", "bridgeTitle", "sensorLine", "entry", "hostText", "password",
            "draftBib", "draftLast", "draftFirst", "draftYear", "draftGender", "trialText",
            "competitionLine", "standings", "pultQueue", "bracketText", "goalLine", "benchmarkLine",
        )
        val state = UiState(
            linkTitle = screenText(null),
            bridgeTitle = screenText(null),
            sensorLine = screenText(null),
            entry = screenText(null),
            hostText = screenText(null),
            password = screenText(null),
            draftBib = screenText(null),
            draftLast = screenText(null),
            draftFirst = screenText(null),
            draftYear = screenText(null),
            draftGender = screenText(null),
            trialText = screenText(null),
            competitionLine = screenText(null),
            standings = screenText(null),
            pultQueue = screenText(null),
            bracketText = screenText(null),
            goalLine = screenText(null),
            benchmarkLine = screenText(null),
        )
        for (name in names) {
            val field = UiState::class.java.getDeclaredField(name)
            field.isAccessible = true
            val value = field.get(state)
            assertTrue("$name is null", value != null)
            assertTrue(value is String)
            assertEquals("", value)
        }
    }

    @Test
    fun menusMatchTheIphoneAndTrialBibStaysOut() {
        assertEquals(
            listOf("Страница для родителей", "Список спортсменов", "Статистика", "Тренировка и соревнование", "Пробный заезд", "Готовность", "Настройки"),
            MoreMenu.tiles(false).map { it.title },
        )
        assertEquals("Пульт", MoreMenu.tiles(true)[6].title)
        assertEquals(
            listOf("Пробный заезд", "Мост и связь", "Датчик", "Часы и диагностика", "Гонка и спортсмены", "Этот телефон"),
            SettingsMenu.before().map { it.title },
        )
        assertEquals(listOf("Готовность системы", "Звук и голос"), SettingsMenu.during(false).map { it.title })
        assertEquals("Выносной пульт", SettingsMenu.during(true)[1].title)
        assertEquals(listOf("Результаты и данные"), SettingsMenu.after().map { it.title })
        assertEquals(
            listOf("Инструкции", "Настройки", "Датчик", "Страница для родителей"),
            HubMenu.tiles.map { it.title },
        )
        assertEquals(
            listOf("Начало работы", "Подключение", "Тренировка и гонка", "Соревнования", "Результаты и данные", "Если что-то не так"),
            GuideMenu.groups,
        )
        val withLidar = SensorSetup.allCommands(listOf("#f00", "#ah"), SensorSettings(), 300)
        assertTrue(withLidar.containsAll(listOf("#b0", "#o1", "#j1", "#w300")))
        assertTrue(withLidar.none { it.startsWith("#!") || it.startsWith("#i") })
        assertTrue(SensorSetup.allCommands(listOf("#f00"), SensorSettings(), null).none { it.startsWith("#w") })
        val csv = ProtocolTable.csv(listOf(entry(1, 1, 7, 31.25), entry(2, 2, 999, 12.0)))
        assertTrue(csv.startsWith("Номер;Время;Режим;Примечание"))
        assertTrue(csv.contains("7;"))
        assertFalse(csv.contains("999"))
        val race = JudgeConsole()
        race.results.add(entry(1, 1, 12, 31.25))
        assertTrue(race.setDsq(1, true))
        assertEquals("DSQ", race.results.single().display)
        assertNull(race.results.single().seconds)
        assertEquals("31.25", race.results.single().dsqFrom)
        assertTrue(race.setDsq(1, false))
        assertEquals(31.25, race.results.single().seconds)
        assertEquals(TimeFormat.format(31.25), race.results.single().display)
        race.results.add(entry(2, 2, 999, 10.0))
        assertFalse(race.setDsq(2, true))
        assertFalse(race.swapBibs(1, 2))
        assertTrue(race.editResult(1, "14", "31.50"))
        assertEquals(14, race.results.first { it.id == 1L }.bib)
        assertEquals(TimeFormat.format(31.50), race.results.first { it.id == 1L }.display)
        assertFalse(race.editResult(1, "999", "31.50"))
        race.role = PhoneRole.WATCH
        assertFalse(race.setDsq(1, true))
        assertFalse(race.editResult(1, "15", "31.50"))
        assertEquals(VolumeStart.Action.IGNORE, VolumeStart.action(false, true, true, true))
        assertEquals(VolumeStart.Action.IGNORE, VolumeStart.action(true, false, true, true))
        assertEquals(VolumeStart.Action.IGNORE, VolumeStart.action(true, true, false, true))
        assertEquals(VolumeStart.Action.START, VolumeStart.action(true, true, true, true))
        assertEquals(VolumeStart.Action.DNF, VolumeStart.action(true, true, true, false))
    }

    private fun entry(id: Long, at: Long, bib: Int, seconds: Double, demo: Boolean = false) = ProtocolEntry(
        id, at, bib, seconds, seconds.toString(), "", false, "", "лыжи", null, demo,
    )

    private fun line(delay: LineDelay, seconds: Double, at: Long): Long {
        delay.stamp((seconds * 1000).toLong(), at)
        return delay.lineArrived(at)
    }
}
