package ru.fotofinish.splittime
import org.junit.Assert.*
import org.junit.Test
import ru.fotofinish.splittime.protocol.*

/** Полная проверка 16.12.2026: случаи, где Android расходился с правилами iPhone. */
class RaceCheckTest {
    private var now = 1_790_000_000_000L
    private fun c(v: RaceVariant = RaceVariant.SKI) = JudgeConsole { now }.apply { variant = v; linkReady = true }
    private fun send(o: StartOutcome) = assertTrue(o.toString(), o is StartOutcome.Send)
    private fun JudgeConsole.go(bib: Int, n: Int = bib) { send(planStart(bib, true)); now += 1500; ingest("Start $n") }
    private fun meet(attempts: Int = 2, list: List<Int> = listOf(1, 2, 3)) = Competition("11111111-1111-1111-1111-111111111111", "К", attempts, 0, list)

    @Test fun p01_twoEqualTimesWithinTwoMinutes() {
        val c = c(RaceVariant.TURN)
        c.go(1); now += 20_000; c.go(2)
        now += 11_000; c.ingest("Fin: 00-00-32-50")
        now += 21_500; c.ingest("Fin: 00-00-32-50")
        assertEquals(2, c.results.size)
    }
    @Test fun p02_pultThenSensorOneRow() {
        val c = c(); c.go(5); now += 31_480
        c.ingest("@pult F 5 31.482"); now += 300; c.ingest("Fin: 00-00-31-48")
        assertEquals(1, c.results.size)
    }
    @Test fun p03_sensorThenPultTwoAthletesSameTime() {
        val c = c(RaceVariant.TURN); c.go(1); now += 20_000; c.go(2)
        now += 10_000; c.ingest("Fin: 00-00-31-48"); c.ingest("@pult F 1 31.482")
        now += 21_500; c.ingest("@pult F 2 31.484")
        assertEquals(2, c.results.size)
    }
    @Test fun p04_undoKeepsOthersCrossing() {
        val c = c(RaceVariant.TURN); c.go(1); now += 10_000
        send(c.planStart(2, true)); now += 500
        c.manualFinish(1); now += 1000; c.ingest("Start 2"); now += 1000; c.undo()
        assertNotNull(c.course.first { it.bib == 2 }.crossedAt)
    }
    @Test fun p05_undoDoesNotReturnFinished() {
        val c = c(RaceVariant.TURN); c.go(1); now += 30_000; c.go(2); now += 5_000
        send(c.planStart(3, true)); now += 1000
        val start1 = c.course.first { it.bib == 1 }.crossedAt!!
        val run = (now - start1) / 1000
        c.ingest("Fin: 00-00-%02d-00".format(run)); now += 1000; c.undo()
        assertTrue("курс: " + c.course.map { it.bib }, c.course.none { it.bib == 1 })
    }
    @Test fun p06_pultDnfUnknownRider() {
        val c = c(); c.ingest("@pult N 7")
        assertEquals(1, c.results.count { it.bib == 7 && it.display == "DNF" })
    }
    @Test fun p07_freshJournalStartAddsRider() {
        val c = c(); c.ingest("@loginfo 2 1 100 AB")
        c.ingest("@rec 1 ${now - 60_000} 5 Start 1"); c.ingest("@rec 2 ${now - 28_500} 5 Fin: 00-00-31-50")
        assertEquals(5, c.results.single().bib)
    }
    @Test fun p08_lateSyncNoDuplicate() {
        val c = c(); c.go(5); now += 31_500; c.ingest("Fin: 00-00-31-50")
        val at = now; now += 900_000
        c.ingest("@loginfo 1 1 100 AB"); c.ingest("@rec 1 $at 5 Fin: 00-00-31-50")
        assertEquals(1, c.results.size)
    }
    @Test fun p09_lateSyncAfterDsqNoDuplicate() {
        val c = c(); c.go(5); now += 31_500; c.ingest("@logged 1 Fin: 00-00-31-50")
        c.setDsq(c.results.single().id, true, "ворота"); val at = now; now += 900_000
        c.ingest("@rec 1 $at 5 Fin: 00-00-31-50")
        assertEquals(1, c.results.size)
    }
    @Test fun p10_secondFinishGetsNextRun() {
        val c = c(); c.competition = meet(); c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00")
        now += 60_000; c.go(1); now += 29_000; c.ingest("Fin: 00-00-29-00")
        assertEquals(listOf(2, 1), c.results.map { it.run })
    }
    @Test fun p11_finishReplacesDns() {
        val c = c(); c.competition = meet(); c.markDidNotStart(1); now += 5000
        c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00")
        val m = c.competition!!
        assertEquals("30.00", CompetitionRules.result(c.results, 1, 1, m.id)!!.display)
    }
    @Test fun p12_editBibInCompetitionNoClash() {
        val c = c(); c.competition = meet(); c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00")
        now += 9000; c.go(2); now += 29_000; c.ingest("Fin: 00-00-29-00")
        c.editResult(c.results.first { it.bib == 2 }.id, "1", "29.00")
        assertEquals(2, c.results.filter { it.bib == 1 }.map { it.run }.distinct().size)
    }
    @Test fun p13_demoNotInCompetition() {
        val c = c(); c.demo = true; c.competition = meet(); c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00")
        assertNull(c.results.single().competitionId)
    }
    @Test fun p14_oldJournalNotInCompetition() {
        val c = c(); c.competition = meet(); c.trainingStart = { now - 3_600_000 }
        c.ingest("@loginfo 1 1 100 AB"); c.ingest("@rec 1 ${now - 86_400_000} 1 Fin: 00-00-30-00")
        assertNull(c.results.single().competitionId)
    }
    @Test fun p15_staleSplitsNotAttached() {
        val c = c(RaceVariant.TIME_TRIAL); c.go(1); now += 10_000; c.ingest("Int 1: 00-00-10-00")
        c.recordDnf(1); now += 60_000; c.go(2); now += 12_000; c.ingest("Int 1: 00-00-12-00"); now += 10_000; c.ingest("Fin: 00-00-22-00")
        assertEquals(listOf(12.0), c.results.first { it.bib == 2 }.splits)
    }
    @Test fun p16_swapMovesNames() {
        val c = c(RaceVariant.TURN); c.nameOf = { mapOf(1 to "Иван", 2 to "Пётр")[it] }
        c.go(1); now += 20_000; c.go(2); now += 10_000; c.ingest("Fin: 00-00-30-00"); now += 20_000; c.ingest("Fin: 00-00-28-50")
        c.swapBibs(c.results[0].id, c.results[1].id)
        assertEquals(mapOf(1 to "Иван", 2 to "Пётр"), c.results.associate { it.bib to it.athleteName })
    }
    @Test fun p17_editBibMovesName() {
        val c = c(); c.nameOf = { mapOf(1 to "Иван", 2 to "Пётр")[it] }
        c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00"); c.editResult(c.results[0].id, "2", "30.00")
        assertEquals("Пётр", c.results[0].athleteName)
    }
    @Test fun p18_turnCorrectionSingleDrop() {
        val c = c(RaceVariant.TURN); c.go(1); now += 30_000; c.go(2); now += 10_000; c.go(3)
        val s1 = c.course.first { it.bib == 1 }.crossedAt!!
        now += 5000; val run = (now - s1) / 1000
        c.ingest("Fin: 00-00-%02d-00".format(run))
        assertEquals(1, c.results.first().bib)
        c.editResult(c.results.first().id, "2", c.results.first().display)
        assertEquals(listOf(1, 3), c.course.map { it.bib })
        var drops = c.recordDnf(1).count { it == Cmd.dnf }
        drops += c.ingest("DNF").count { it == Cmd.dnf }
        assertEquals(1, drops)
    }
    @Test fun p19_shortTrackBibEditMovesLap() {
        val c = c(RaceVariant.SHORT_TRACK); c.go(1); now += 1000; c.ingest("@pult S 2")
        now += 9000; c.ingest("Fin: 00-00-10-00")
        val r = c.results.first(); val other = if (r.bib == 1) 2 else 1
        val before = c.course.first { it.bib == r.bib }.crossedAt
        c.editResult(r.id, "$other", r.display)
        assertEquals(before, c.course.first { it.bib == other }.crossedAt)
    }
    @Test fun p20_burstLateFinishKeepsTime() {
        val c = c(); val base = now
        repeat(3) { i -> // часы датчика равны часам телефона
            val t = java.text.SimpleDateFormat("yy/MM/dd HH-mm-ss").format(java.util.Date(now + 1500))
            send(c.planStart(i + 1, true)); now += 1500; c.ingest("Start ${i + 1}: $t"); now += 30_000; c.ingest("Fin: 00-00-30-%02d".format(i)); now += 20_000
        }
        send(c.planStart(9, true)); now += 1500
        val start = now; val t = java.text.SimpleDateFormat("yy/MM/dd HH-mm-ss").format(java.util.Date(start))
        now += 45_000; c.ingest("Start 9: $t"); now += 10; c.ingest("Fin: 00-00-33-00", burst = true)
        val r = c.results.first { it.raw.endsWith("33-00") }
        assertEquals(9, r.bib); assertFalse(r.note, r.note.contains("Проверить")); assertTrue("момент ${r.at - start}", kotlin.math.abs(r.at - start - 33_000) < 1500)
    }
    @Test fun p21_pultRestartShortTrack() {
        val c = c(RaceVariant.SHORT_TRACK); c.ingest("@pult S 4"); val a = c.course[0].crossedAt
        now += 120_000; c.ingest("@pult S 4"); assertNotEquals(a, c.course[0].crossedAt)
    }
    @Test fun p22_reverseEditAfterTwoMinutes() {
        val c = c(RaceVariant.TURN); c.go(1); now += 8_000; c.go(2)
        val s1 = c.course.first { it.bib == 1 }.crossedAt!!; now += 20_000
        c.ingest("Fin: 00-00-%02d-00".format((now - s1) / 1000)); val id = c.results[0].id
        now += 200_000; c.editResult(id, "2", c.results[0].display); now += 5000; c.editResult(id, "1", c.results[0].display)
        assertEquals(listOf(2), c.course.map { it.bib })
    }
    @Test fun p23_undoDnfParallelLane() {
        val c = c(RaceVariant.PARALLEL); c.heat.setBib(4, 1); send(c.planStart(4, true)); now += 3000; c.recordDnf(4); now += 1000; c.undo()
        assertNull(c.heat.lanes.first { it.bib == 4 }.resultId)
    }
    @Test fun p24_videoClockHundredths() = assertTrue(FinishVideo.clockTime(1_790_000_000_345L), FinishVideo.clockTime(1_790_000_000_345L).endsWith(".34"))
    @Test fun p25_handTimeRange() { val c = c(); c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00")
        assertFalse(c.editResult(c.results[0].id, "1", "1:75.00")); assertFalse(c.editResult(c.results[0].id, "1", "0.00")); assertTrue(c.editResult(c.results[0].id, "1", "30")) }
    @Test fun p26_remoteDnfImmediate() { val c = c(RaceVariant.TURN); c.bridgeState = BridgeSensorState.Connected("x"); c.go(1); now += 5000
        c.applyRemoteEdit(FinishEdit(action = "dnf", id = null, bib = 1, reason = null, by = "Финиш")); assertEquals(1, c.results.size) }
    @Test fun p27_unknownDateNotInCompetition() { val c = c(); c.competition = meet(); c.ingest("@loginfo 1 1 100 AB"); c.ingest("@rec 1 0 1 Fin: 00-00-30-00"); assertNull(c.results.single().competitionId) }

    @Test fun q01_badMinutesRejected() { val c = c(); c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00"); assertFalse(c.editResult(c.results[0].id, "1", "1:75.00")) }
    @Test fun q02_zeroRejected() { val c = c(); c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00"); assertFalse(c.editResult(c.results[0].id, "1", "0.00")) }
    @Test fun q03_wholeSecondsAccepted() { val c = c(); c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00"); assertTrue(c.editResult(c.results[0].id, "1", "30")) }
    private fun copy(c: JudgeConsole) = DataBackup.read(DataBackup.json(c.results, emptyList(), emptyList(), now))!!
    @Test fun q04_backupKeepsDsq() { val c = c(); c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00"); c.setDsq(c.results[0].id, true, "ворота")
        val r = copy(c).results.single(); assertEquals("ворота", r.dsqReason); assertEquals("30.00", r.dsqFrom) }
    @Test fun q05_backupKeepsNameSplitsNote() { val c = c(RaceVariant.TIME_TRIAL); c.nameOf = { "Иван" }; c.go(1); now += 10_000; c.ingest("Int 1: 00-00-10-00"); now += 20_000; c.ingest("Fin: 00-00-30-00")
        val r = copy(c).results.single(); assertEquals("Иван", r.athleteName); assertEquals(listOf(10.0), r.splits) }
    @Test fun q06_iphoneFileShowsTime() {
        val t = """[{"id":"AAAAAAAA-1111-4111-8111-111111111111","date":800000000.5,"athlete":5,"mode":"Лыжи / сноуборд","text":"Fin: 00-00-31-48"}]"""
        assertEquals("31.48", DataBackup.read(t)!!.results.single().display) }
    @Test fun q07_restoreKeepsOrder() {
        val a = c(); a.go(1); now += 30_000; a.ingest("Fin: 00-00-30-00"); val old = DataBackup.read(DataBackup.json(a.results, emptyList(), emptyList(), now))!!
        now += 3_600_000; val b = c(); b.go(2); now += 30_000; b.ingest("Fin: 00-00-31-00"); now += 600_000; b.go(3); now += 32_000; b.ingest("Fin: 00-00-32-00")
        b.importRace(b.exportRace().copy(results = DataBackup.merge(b.results, old.results).first))
        val newer = c(); newer.go(4); now += 30_000; newer.ingest("Fin: 00-00-33-00")
        b.importRace(b.exportRace().copy(results = DataBackup.merge(b.results, newer.results).first))
        assertEquals(b.results.map { it.at }.sortedDescending(), b.results.map { it.at }) }
    @Test fun q08_journalFinishOfPreviousHeat() {
        val c = c(RaceVariant.PARALLEL); c.heat.setBib(1, 1); c.heat.setBib(2, 2); send(c.planStart(1, true)); now += 10_000; val at = now
        c.ingest("Fin2: 00-00-09-00"); now += 2000; c.heat.nextHeat(now); now += 60_000
        c.ingest("@loginfo 9 1 100 AB"); c.ingest("@rec 9 $at 1 Fin3: 00-00-09-50")
        assertNull(c.heat.lanes.first { it.id == 2 }.resultId); assertNotEquals(4, c.results.first { it.raw.startsWith("Fin3") }.bib) }
    @Test fun q09_shortTrackHandLap() { val c = c(RaceVariant.SHORT_TRACK); c.go(1); now += 10_000; val cmds = c.manualFinish(1)
        assertEquals(listOf(1), c.course.map { it.bib }); assertTrue(cmds.toString(), cmds.isEmpty()) }
    @Test fun q10_deletedThenSameLiveKept() { val c = c(RaceVariant.TURN); c.go(1); now += 20_000; c.go(2); now += 12_500
        c.ingest("Fin: 00-00-32-50"); c.deleteResult(c.results[0].id); assertEquals(0, c.results.size) }
    @Test fun q11_pultThenSensorSkiRemovesWrong() {
        val c = c(RaceVariant.TURN); c.go(1); now += 25_000; c.go(2); now += 5_000
        val s = c.course.first { it.bib == 1 }.crossedAt!!; val run = (now - s) / 1000
        c.ingest("@pult F 1 $run.001"); now += 200; c.ingest("Fin: 00-00-%02d-00".format(run))
        assertEquals(listOf(2), c.course.map { it.bib }); assertEquals(1, c.results.size) }

    @Test fun r01_loggedThenLive() { val c = c(RaceVariant.TURN); c.go(1); now += 20_000; c.go(2); now += 10_000
        c.ingest("@logged 5 Fin: 00-00-31-50"); now += 300; c.ingest("Fin: 00-00-31-50")
        assertEquals(1, c.results.size); assertEquals(5, c.results[0].bridgeSeq); assertEquals(listOf(2), c.course.map { it.bib }) }
    @Test fun r02_equalTimesBothLogged() { val c = c(RaceVariant.TURN); c.go(1); now += 20_000; c.go(2); now += 11_000
        c.ingest("Fin: 00-00-32-50"); c.ingest("@logged 5 Fin: 00-00-32-50"); now += 21_500; c.ingest("Fin: 00-00-32-50"); c.ingest("@logged 6 Fin: 00-00-32-50")
        assertEquals(listOf(6, 5), c.results.map { it.bridgeSeq }); assertEquals(listOf(2, 1), c.results.map { it.bib }) }
    @Test fun r03_pultSensorLoggedOneRow() { val c = c(); c.go(5); now += 31_480; c.ingest("@pult F 5 31.482"); now += 300
        c.ingest("Fin: 00-00-31-48"); c.ingest("@logged 9 Fin: 00-00-31-48"); now += 60_000; c.ingest("@rec 9 ${now - 60_000} 5 Fin: 00-00-31-48")
        assertEquals(1, c.results.size); assertEquals(9, c.results[0].bridgeSeq); assertEquals("", c.results[0].note) }
    @Test fun r04_dnfOfFirstRunSurvivesSecond() { val c = c(); c.competition = meet().copy(dnfContinue = true); c.go(1); now += 3000; c.recordDnf(1)
        c.competition = c.competition!!.copy(run = 2); now += 60_000; c.go(1); now += 30_000; c.ingest("Fin: 00-00-30-00")
        assertEquals(listOf(2 to "30.00", 1 to "DNF"), c.results.map { it.run to it.display }) }
    @Test fun r05_undoDnfReturnsDns() { val c = c(); c.competition = meet(); c.markDidNotStart(1); now += 5000; c.go(1); now += 3000; c.recordDnf(1); c.undo()
        assertEquals(listOf("DNS" to 1), c.results.map { it.display to it.run }); assertEquals(listOf(1), c.course.map { it.bib }) }
    @Test fun r06_pultDnfRepeat() { val c = c(); c.ingest("@pult N 7"); now += 5000; c.ingest("@pult N 7"); assertEquals(1, c.results.size) }
    @Test fun r07_undoStartReturnsForcedOff() { val c = c(); c.go(1); now += 5000; send(c.planStart(2, true)); now += 1000; c.undo()
        assertTrue(c.undone); assertEquals(listOf(1), c.course.map { it.bib }); assertTrue(c.gateWaiting()) }
    @Test fun r08_undoHandLap() { val c = c(RaceVariant.SHORT_TRACK); c.go(1); val was = c.course[0]; now += 10_000; c.manualFinish(1); c.undo()
        assertEquals(listOf(was), c.course.toList()); assertEquals(0, c.results.size) }
    @Test fun r09_bibOnlyEditKeepsThousandths() { val c = c(); c.go(1); now += 31_480; c.ingest("@pult F 1 31.489"); c.editResult(c.results[0].id, "2", "31.48")
        assertEquals(31.489, c.results[0].seconds!!, 1e-9) }
    @Test fun r10_remoteDnfWithoutRider() { val c = c(); assertTrue(c.applyRemoteEdit(FinishEdit("dnf", bib = 9, by = "Финиш"))); assertTrue(c.applyRemoteEdit(FinishEdit("dnf", bib = 9, by = "Финиш")))
        assertEquals(1, c.results.size) }
    @Test fun r11_dnfSentByJournalOnce() { val c = c(RaceVariant.TURN); c.go(1); now += 5000; c.go(2); now += 3000; c.ingest("DNF"); c.ingest("@logged 4 DNF")
        assertEquals(1, c.results.size); assertEquals(listOf(2), c.course.map { it.bib }) }

    @Test fun r12_pultOfNextRiderWithSameTime() { val c = c(); c.go(1); now += 12_000; c.ingest("Fin: 00-00-12-00"); now += 20_000
        c.go(2); now += 12_000; c.ingest("@pult F 2 12.000"); now += 600; c.ingest("Fin: 00-00-12-00")
        assertEquals(listOf(2, 1), c.results.map { it.bib }); assertEquals(listOf("", ""), c.results.map { it.note }); assertTrue(c.course.isEmpty()) }
    @Test fun r13_sensorOfNextRiderAfterPultOnlyRow() { val c = c(); c.go(1); now += 12_000; c.ingest("@pult F 1 12.000"); now += 20_000
        c.go(2); now += 12_000; c.ingest("Fin: 00-00-12-00")
        assertEquals(listOf(2, 1), c.results.map { it.bib }); assertEquals(listOf("", ""), c.results.map { it.note }) }

    @Test fun r14_pultDoesNotTakeOldRowWithoutBib() { val c = c(); c.ingest("Fin: 00-00-12-00"); now += 30_000
        c.go(3); now += 12_000; c.ingest("@pult F 3 12.000"); now += 600; c.ingest("Fin: 00-00-12-00")
        assertEquals(listOf(3, null), c.results.map { it.bib }); assertEquals(2, c.results.size); assertTrue(c.course.isEmpty()) }
}
