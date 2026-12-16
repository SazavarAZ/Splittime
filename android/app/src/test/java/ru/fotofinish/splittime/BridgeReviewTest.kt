package ru.fotofinish.splittime

import java.io.File
import java.nio.file.Files
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.PasswordChange
import ru.fotofinish.splittime.protocol.PasswordReply
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.SafeFile
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.TimeFormat

/** Ошибки связи с мостом и хранения из разбора 9ac7a69. */
class BridgeReviewTest {
    private var now = 50_000_000_000L
    private fun console() = JudgeConsole { now }.apply {
        variant = RaceVariant.TIME_TRIAL
        currentBib = 12
        autoIncrement = true
    }

    @Test
    fun sensorNumberAboveNineIsDecimal() {
        assertEquals(12 to 15, SensorConfig.parseId("12-15"))
        assertEquals(1 to 12, SensorConfig.parseId("1-12"))
        assertEquals(10 to 10, SensorConfig.parseId("10-10"))
        assertEquals(2 to 2, SensorConfig.parseId("2-2"))
        // Одна буква по описанию датчика — 10–15.
        assertEquals(1 to 12, SensorConfig.parseId("1-C"))
        assertNull(SensorConfig.parseId("1C-2"))
    }

    @Test
    fun gapInJournalIsRequestedFromTheGap() {
        val c = console()
        c.ingest("@logged 5 Fin: 00-00-31-48")
        assertEquals(5, c.syncedSeq)
        now += 60_000
        val ask = c.ingest("@logged 8 Fin: 00-00-32-10")
        assertTrue(ask.contains("@loginfo"))
        assertEquals(5, c.syncedSeq)
        assertEquals(2, c.results.size)
        assertEquals(listOf("@log 5"), c.ingest("@loginfo 8 100 1000 AB"))
        c.ingest("@rec 6 ${now - 40_000} - Fin: 00-00-33-33")
        c.ingest("@rec 7 ${now - 30_000} - Fin: 00-00-34-44")
        c.ingest("@rec 8 $now - Fin: 00-00-32-10")
        c.ingest("@log done 3 8")
        assertEquals(8, c.syncedSeq)
        assertEquals(4, c.results.size)
        assertFalse(c.logSyncing)
        assertTrue(c.ingest("@logged 9 Fin: 00-00-35-55").isEmpty())
        assertEquals(9, c.syncedSeq)
    }

    @Test
    fun journalLoadingEndsAfterSilence() {
        val c = console()
        c.ingest("@loginfo 3 100 1000 AB")
        assertTrue(c.logSyncing)
        now += 11_000
        assertFalse(c.logSyncing)
    }

    @Test
    fun loggedWithoutTextTagsTheLiveFinishInOrder() {
        val c = console()
        c.addCompetitionResult(3, 1, "30.00")
        c.ingest("Fin: 00-00-31-48")
        now += 1_000
        c.ingest("Fin: 00-00-32-10")
        c.ingest("@logged 7")
        c.ingest("@logged 8")
        assertEquals(7, c.results.first { it.raw.endsWith("31-48") }.bridgeSeq)
        assertEquals(8, c.results.first { it.raw.endsWith("32-10") }.bridgeSeq)
        // Лишний номер не садится ни на чью строку, повтор из журнала не двоит финиш.
        c.ingest("@logged 9")
        assertTrue(c.results.none { it.bridgeSeq == 9 })
        c.ingest("@rec 8 $now - Fin: 00-00-32-10")
        assertEquals(1, c.results.count { it.raw.endsWith("32-10") })
    }

    @Test
    fun loggedWithoutTextIgnoresManualAndOldRows() {
        val c = console()
        c.ingest("Fin: 00-00-31-48")
        now += 130_000
        c.ingest("@logged 7")
        assertTrue(c.results.none { it.bridgeSeq != null })
    }

    @Test
    fun sensorResetClearsPultCourse() {
        val c = console()
        assertNull(c.pultResetAfter("#c"))
        c.ingest("@pult online 3950mV")
        assertEquals("@pult C", c.pultResetAfter("#c"))
        assertNull(c.pultResetAfter("#T"))
        c.pultCommandAt = now - 500
        assertNull(c.pultResetAfter("#c"))
    }

    @Test
    fun onlyPasswordReplyConfirmsNewPassword() {
        assertTrue(PasswordReply.accepted("@ok пароль установлен"))
        for (line in listOf("@ok time", "@ok phones 2 authed 1", "@ok observer", "@ok operator phone", "@ok системный пароль установлен", "@ok пароль снят", "@ok wifi")) {
            assertFalse(line, PasswordReply.accepted(line))
        }
        assertTrue(PasswordReply.refused("@err пароль короче 6"))
        assertFalse(PasswordReply.refused("@err датчик занят"))
    }

    @Test
    fun brokenWriteKeepsThePreviousFile() {
        val dir = Files.createTempDirectory("safe").toFile()
        val file = File(dir, "race.json")
        SafeFile.write(file, "старый")
        // Обрыв: временный файл не дописан, на место не встал.
        File(dir, "race.json.tmp").writeText("нов")
        assertEquals("старый", file.readText())
        SafeFile.write(file, "новый")
        assertEquals("новый", file.readText())
        assertFalse(File(dir, "race.json.tmp").exists())
        repeat(5) { SafeFile.setAside(file, "2026121$it") }
        assertEquals(3, dir.listFiles { f -> f.name.startsWith("race-damaged-") }!!.size)
        dir.deleteRecursively()
    }

    @Test
    fun digitsStayAsciiInAnyLocale() {
        val before = Locale.getDefault()
        try {
            for (tag in listOf("ar-EG-u-nu-arab", "fa-IR-u-nu-arabext", "bn-BD-u-nu-beng")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                val ascii = Regex("[#dt0-9:.]+")
                assertTrue(tag, ascii.matches(Cmd.date(1_800_000_000_000)))
                assertTrue(tag, ascii.matches(Cmd.time(1_800_000_000_000)))
                assertTrue(tag, ascii.matches(TimeFormat.format(91.48)))
                assertTrue(tag, TimeFormat.demoFin(31.48).all { it.code < 128 })
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    private fun linked(old: String) = console().apply {
        password = old
        onLinkReady()
        noteSent("@auth $old")
        ingest("@auth ok")
    }

    @Test
    fun oldBridgeAsksToLogInBeforeConfirmingNewPassword() {
        val c = linked("staryy1")
        c.startPasswordChange("novyy22")
        c.noteSent("@setpass novyy22")
        // Старый пароль здесь не уходит: мост уже сменил его.
        assertTrue(c.ingest("@auth required").isEmpty())
        assertEquals(listOf("@auth novyy22"), c.passwordChangeReply("@ok пароль установлен"))
        c.noteSent("@auth novyy22")
        c.ingest("@auth ok")
        assertEquals("novyy22", c.password)
        assertNull(c.rejectedPassword)
        assertFalse(c.authFailed)
        c.onLinkLost()
        c.onLinkReady()
        assertTrue(c.readyCommands().any { it.second == "@auth novyy22" })
    }

    @Test
    fun newBridgeNeedsNoSecondLogin() {
        val c = linked("staryy1")
        c.startPasswordChange("novyy22")
        assertTrue(c.passwordChangeReply("@ok time").isEmpty())
        assertEquals("staryy1", c.password)
        assertTrue(c.passwordChangeReply("@ok пароль установлен").isEmpty())
        assertEquals("novyy22", c.password)
        // Требование после подтверждения — тоже новым паролем.
        assertEquals(listOf("@auth novyy22"), c.ingest("@auth required"))
    }

    @Test
    fun lateFailureOfOldPasswordDoesNotRejectTheNewOne() {
        val c = linked("staryy1")
        c.noteSent("@auth staryy1")
        c.startPasswordChange("novyy22")
        c.passwordChangeReply("@ok пароль установлен")
        assertEquals(listOf("@auth novyy22"), c.ingest("@auth fail"))
        assertNull(c.rejectedPassword)
        assertFalse(c.authFailed)
        // А отказ самому новому паролю — настоящий.
        c.noteSent("@auth novyy22")
        assertTrue(c.ingest("@auth fail").isEmpty())
        assertEquals("novyy22", c.rejectedPassword)
        assertTrue(c.authFailed)
    }

    @Test
    fun refusedOrSilentChangeLogsInWithTheOldPassword() {
        val c = linked("staryy1")
        c.startPasswordChange("novyy22")
        c.ingest("@auth required")
        assertEquals(listOf("@auth staryy1"), c.passwordChangeReply("@err пароль моста не короче 6 символов"))
        c.startPasswordChange("novyy22")
        c.ingest("@auth required")
        assertEquals(listOf("@auth staryy1"), c.endPasswordChange())
        assertEquals("staryy1", c.password)
    }

    @Test
    fun silentLogInfoFallsBackToLog() {
        val c = console()
        c.onLinkReady()
        c.ingest("@logged 5 Fin: 00-00-31-48")
        c.noteSent("@loginfo")
        now += 1_000
        assertNull(c.overdueLogRequest())
        now += 1_000
        assertEquals("@log 5", c.overdueLogRequest())
        assertTrue(c.logSyncing)
        assertNull(c.overdueLogRequest())
        // Мост ответил — запасной запрос не нужен.
        c.noteSent("@loginfo")
        c.ingest("@loginfo 5 100 1000 AB")
        now += 2_000
        assertNull(c.overdueLogRequest())
        // Связь оборвалась — тоже.
        c.noteSent("@loginfo")
        c.onLinkLost()
        now += 2_000
        assertNull(c.overdueLogRequest())
    }

    @Test
    fun restartedJournalWithoutLogInfoIsLoadedFromStart() {
        val c = console()
        c.ingest("@logged 9 Fin: 00-00-31-48")
        assertEquals(listOf("@log 0"), c.ingest("@log done 0 2"))
        c.ingest("@rec 2 $now - Fin: 00-00-32-10")
        assertTrue(c.ingest("@log done 1 2").isEmpty())
        assertEquals(2, c.syncedSeq)
        assertFalse(c.logSyncing)
    }

    @Test
    fun rejectedPasswordIsNotRepeatedAfterManualAttempt() {
        val c = linked("staryy1")
        c.noteSent("@auth staryy1")
        c.ingest("@auth fail")
        assertEquals("staryy1", c.rejectedPassword)
        // Другой пароль из терминала тоже не подошёл: отвергнутый сам не повторяется, иначе мост заблокирует вход.
        c.noteSent("@auth drugoy3")
        assertTrue(c.ingest("@auth fail").isEmpty())
        assertTrue(c.authFailed)
    }

    @Test
    fun lostAuthReplyDoesNotHideNextFailure() {
        val c = linked("staryy1")
        c.noteSent("@auth staryy1")   // ответ потерялся
        now += 20_000
        c.password = "drugoy3"
        c.noteSent("@auth drugoy3")
        c.ingest("@auth fail")
        assertTrue(c.authFailed)
        assertEquals("drugoy3", c.rejectedPassword)
    }

    @Test
    fun laterDemandToLogInIsAnsweredAgain() {
        val c = linked("staryy1")
        c.startPasswordChange("novyy22")
        c.ingest("@auth required")
        c.passwordChangeReply("@ok пароль установлен").forEach { c.noteSent(it) }
        c.ingest("@auth ok")
        // Пароль потом сменил другой телефон: отказ должен стать виден, а не потеряться.
        assertEquals(listOf("@auth novyy22"), c.ingest("@auth required"))
    }

    @Test
    fun repeatedJournalDoesNotDoubleStartOrFinish() {
        val c = console()
        c.onLinkReady()
        repeat(2) {
            c.ingest("@rec 1 ${now - 60_000} 12 Start 1: 26/12/16 12-00-00")
            c.ingest("@rec 2 ${now - 28_000} 12 Fin: 00-00-31-48")
            c.ingest("@log done 2 2")
        }
        assertEquals(1, c.results.size)
        assertTrue(c.course.isEmpty())
    }

    @Test
    fun passwordChangeOutcomeIsShown() {
        val c = linked("staryy1")
        c.startPasswordChange("novyy22")
        assertEquals(PasswordChange.Sending, c.passwordChange)
        c.passwordChangeReply("@err снять пароль можно только по USB-кабелю")
        assertEquals(PasswordChange.Refused("снять пароль можно только по USB-кабелю"), c.passwordChange)
        c.startPasswordChange("novyy22")
        c.onLinkLost()
        assertEquals(PasswordChange.LinkLost, c.passwordChange)
        assertNull(c.pendingPassword)
        c.onLinkReady()
        c.startPasswordChange("novyy22")
        c.passwordChangeReply("@ok пароль установлен")
        assertEquals(PasswordChange.Done, c.passwordChange)
    }
}
