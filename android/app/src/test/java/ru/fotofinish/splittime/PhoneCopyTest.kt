package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.Announcer
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.CrashReports
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.DataBackup
import ru.fotofinish.splittime.protocol.FisXml
import ru.fotofinish.splittime.protocol.GuideBook
import ru.fotofinish.splittime.protocol.GuideMenu
import ru.fotofinish.splittime.protocol.HandFinish
import ru.fotofinish.splittime.protocol.ModeInfo
import ru.fotofinish.splittime.protocol.MoreBack
import ru.fotofinish.splittime.protocol.ScreenMap
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LiveBoard
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.ReceiptRibbon
import ru.fotofinish.splittime.protocol.SharedConditions
import ru.fotofinish.splittime.protocol.StartInterval
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.YandexDiskApi
import java.io.File
import java.net.URLEncoder

/** Оставшиеся куски iPhone: Диск, экран блокировки, лента, интервал, инструкции, отчёты, ручной финиш. */
class PhoneCopyTest {
    @Test
    fun yandexDiskUsesTheSameOauthAndPaths() {
        assertNull(YandexDiskApi.authorizeUrl("  "))
        val url = YandexDiskApi.authorizeUrl("client")!!
        assertTrue(url.startsWith("https://oauth.yandex.ru/authorize?"))
        assertTrue(url.contains("response_type=token"))
        assertTrue(url.contains("client_id=client"))
        assertTrue(url.contains("force_confirm=yes"))
        assertTrue(url.contains(URLEncoder.encode(YandexDiskApi.REDIRECT, Charsets.UTF_8.name()).replace("+", "%20")))
        assertEquals("tok", YandexDiskApi.token("https://oauth.yandex.ru/verification_code#access_token=tok&expires_in=1"))
        assertEquals("a b", YandexDiskApi.token("https://oauth.yandex.ru/verification_code#access_token=a%20b"))
        assertEquals(YandexDiskApi.Reply.Ok, YandexDiskApi.interpret(201, ""))
        assertEquals(YandexDiskApi.Reply.Ok, YandexDiskApi.interpret(409, "", setOf(409)))
        assertTrue(YandexDiskApi.interpret(401, "") is YandexDiskApi.Reply.Unauthorized)
        val upload = YandexDiskApi.uploadGet("app:/Тренировка/a.csv")
        assertEquals("GET", upload.method)
        assertTrue(upload.url.contains("overwrite=true"))
        assertTrue(upload.url.startsWith("https://cloud-api.yandex.net/v1/disk/resources/upload?"))
        assertEquals("PUT", YandexDiskApi.folderPut("day").method)
        assertEquals("PUT", YandexDiskApi.publishPut("app:/day/a.pdf").method)
        assertTrue(YandexDiskApi.publicGet("app:/day/a.pdf").url.contains("fields=public_url"))
        assertEquals("app:/day/a.csv", YandexDiskApi.filePath("day", "a.csv", true))
        assertEquals("app:/day — a.csv", YandexDiskApi.filePath("day", "a.csv", false))
        assertEquals("OAuth secret", YandexDiskApi.authorization("secret"))
        assertEquals("https://disk.yandex.ru/i/x", YandexDiskApi.publicUrl("""{"public_url":"https://disk.yandex.ru/i/x"}"""))
        assertEquals("https://up", YandexDiskApi.href("""{"href":"https://up","method":"PUT"}"""))
        assertTrue(YandexDiskApi.NOT_SIGNED_IN.contains("Яндекс Диск"))
        assertEquals("Тренировка 2026-12-13 09-00", YandexDiskApi.folderName("2026-12-13", "09-00"))
    }

    @Test
    fun lockScreenCardMatchesTheLiveActivity() {
        val items = listOf(
            row(1, 1_000, 7, 30.0),
            row(2, 2_000, 8, 31.0),
        )
        val card = LiveBoard.make(
            items, null, listOf(Starter(9, 2_500, 2_600)), "Лыжи / сноуборд",
            { bib -> if (bib == 8) "Иванов" else null }, 3_000,
        )!!
        assertEquals("Тренировка · Лыжи / сноуборд", card.title)
        assertEquals(1, card.onCourse)
        assertEquals(9, card.courseBib)
        assertEquals(2_600L, card.courseStart)
        assertEquals(8, card.lastBib)
        assertEquals("Иванов", card.lastName)
        assertEquals(2, card.lastPlace)
        assertEquals(TimeFormat.formatGap(1.0), card.lastGap)
        val lines = LiveBoard.lines(card, 3_600)
        assertEquals("Тренировка · Лыжи / сноуборд", lines[0])
        assertEquals("НА ТРАССЕ · 1", lines[1])
        assertEquals("№009", lines[2])
        assertTrue(lines.contains("ПОСЛЕДНИЙ ФИНИШ"))
        assertTrue(lines.any { it.contains("№008") && it.contains("Иванов") })
        assertNull(LiveBoard.make(items, null, emptyList(), "Лыжи", { null }, 2_000 + LiveBoard.QUIET_MS))
        val demo = items + row(3, 4_000, 1, 10.0, demo = true)
        assertTrue(LiveBoard.sameKind(demo).all { it.demo })
        val competition = ru.fotofinish.splittime.protocol.Competition(
            id = "c", name = "Слалом", attempts = 2, reverseTop = 0, startList = listOf(7), run = 1,
        )
        val pooled = LiveBoard.pool(listOf(row(1, 1, 7, 30.0).copy(competitionId = "c", run = 1), row(2, 2, 8, 20.0)), competition)
        assertEquals(listOf(7), pooled.map { it.bib })
        val titled = LiveBoard.make(pooled, competition, emptyList(), "Лыжи", { null }, 1_000)!!
        assertEquals("Слалом · попытка 1", titled.title)
    }

    @Test
    fun ribbonMatchesTheAirPrintLines() {
        val who = Athlete(17, "Тестов", "П.", 2014, Gender.MALE)
        val lines = ReceiptRibbon.lines(listOf(row(1, 1, 17, 30.5))) { if (it == 17) who else null }
        assertEquals("1. №017 Тестов П.\t${TimeFormat.format(30.5)}", lines.single())
        assertEquals(58 * 72.0 / 25.4, ReceiptRibbon.Width.MM58.points(), 0.001)
        assertEquals(80 * 72.0 / 25.4, ReceiptRibbon.Width.MM80.points(), 0.001)
        assertEquals(32, ReceiptRibbon.Width.MM58.dashes())
        assertEquals(44, ReceiptRibbon.Width.MM80.dashes())
        assertEquals(8, ReceiptRibbon.Width.MM58.fontSize())
        assertEquals(10, ReceiptRibbon.Width.MM80.fontSize())
    }

    @Test
    fun intervalCallAndBeepsFollowTheIphoneClock() {
        assertNull(StartInterval.secondsLeft(null, 0, 0))
        assertNull(StartInterval.secondsLeft(0, 1_000, 1_000))
        assertNull(StartInterval.secondsLeft(30, null, 0))
        assertEquals(10.0, StartInterval.secondsLeft(30, 0, 20_000)!!, 0.001)
        val call = StartInterval.tick(30, 0, 20_000, 7, null, null)
        assertEquals(10, call.second)
        assertTrue(call.call)
        assertFalse(call.beep)
        val same = StartInterval.tick(30, 0, 20_100, 7, call.second, call.calledFor)
        assertFalse(same.call)
        assertFalse(same.beep)
        val beep = StartInterval.tick(30, 0, 25_000, 7, null, call.calledFor)
        assertTrue(beep.beep)
        assertFalse(beep.call)
        val fin = StartInterval.tick(30, 0, 30_000, 7, null, call.calledFor)
        assertTrue(fin.final)
        assertFalse(fin.beep)
        val short = StartInterval.tick(5, 0, 0, 4, null, null)
        assertTrue(short.call)
        assertTrue(short.beep)
        assertEquals("Следующий старт через 10 с", StartInterval.caption(30, 0, 20_000).text)
        assertEquals("urgent", StartInterval.caption(30, 0, 26_000).tone)
        assertEquals("Интервал 30 с — после первого старта", StartInterval.caption(30, null, 0).text)
        assertEquals("Можно стартовать", StartInterval.caption(30, 0, 31_000).text)
        assertEquals("На старт номер 7, Иванов", Announcer.callText(7, "Иванов"))
        val race = JudgeConsole(clock = { 1_000_000L })
        race.planStart(4, true)
        assertEquals(1_000_000L, race.lastIntervalStart)
    }

    @Test
    fun guidesCarryTheIphoneProse() {
        assertEquals(GuideMenu.groups, GuideBook.groups.map { it.first })
        assertEquals(27, GuideBook.all.size)
        assertEquals(201, GuideBook.all.sumOf { it.steps.size })
        val step = GuideBook.find("quick")!!.steps.first { it.title == "Как устроена система" }
        assertTrue(step.text.startsWith("Датчик фото-финиша"))
        assertTrue(GuideBook.find("flash")!!.tips.any { it.contains("Unable to verify") })
        assertEquals("Решение проблем", GuideBook.find("trouble")!!.title)
    }

    @Test
    fun crashReportsKeepNamesOutAndRateLimit() {
        val gate = CrashReports.Gate()
        assertTrue(gate.allow(CrashReports.Problem.BRIDGE_LOST, 0))
        assertFalse(gate.allow(CrashReports.Problem.BRIDGE_LOST, 60_000))
        assertTrue(gate.allow(CrashReports.Problem.SENSOR_LOST, 60_000))
        assertTrue(gate.allow(CrashReports.Problem.BRIDGE_LOST, 120_000))
        val full = CrashReports.Gate()
        repeat(CrashReports.MAX_PER_LAUNCH) { index ->
            assertTrue(full.allow(CrashReports.Problem.BRIDGE_LOST, index * CrashReports.MIN_INTERVAL_MS))
        }
        assertFalse(full.allow(CrashReports.Problem.SENSOR_LOST, CrashReports.MAX_PER_LAUNCH * CrashReports.MIN_INTERVAL_MS))
        val event = CrashReports.quiet(CrashReports.Problem.DISK_UPLOAD, "HTTP 507", "abc")
        assertTrue(event.body.contains(CrashReports.Problem.DISK_UPLOAD.title))
        assertTrue(event.body.contains("HTTP 507"))
        assertTrue(event.body.contains("\"kind\":\"quiet\""))
        assertFalse(event.body.contains("Иванов"))
        assertFalse(event.body.contains("disk.yandex"))
        assertFalse(event.body.contains("oauth"))
        assertTrue(event.url.contains("/api/4512556055134208/store/"))
        assertTrue(event.auth.contains("e877852e7ad98f4b8777ec681be5a95c"))
        assertEquals(CrashReports.TEST_MESSAGE, CrashReports.test("t").body.let { it.substringAfter("\"message\":\"").substringBefore('"') })
        val dir = File("build/crash-queue-test")
        CrashReports.write(dir, event)
        assertTrue(File(dir, "abc.json").readText().contains("HTTP 507"))
    }

    @Test
    fun observerManualFinishStaysOnThePhone() {
        val race = JudgeConsole(clock = { 10_000L })
        race.variant = RaceVariant.TURN
        race.observer = true
        race.role = PhoneRole.FINISH
        race.course.add(Starter(7, 5_000L, 6_000L))
        val cmds = race.manualFinish(7)
        assertTrue(cmds.none { it.startsWith("#") || it.startsWith("@") })
        assertEquals(7, race.results.single().bib)
        assertTrue(race.results.single().manual)
        assertEquals("ручной финиш с телефона", race.results.single().note)
        assertNull(HandFinish.commands(PhoneRole.WATCH, observer = true, recorded = listOf("#u")))
        assertEquals(emptyList<String>(), HandFinish.commands(PhoneRole.FINISH, observer = true, recorded = listOf("#u")))
        assertEquals(listOf("#u"), HandFinish.commands(PhoneRole.START, observer = false, recorded = listOf("#u")))
        val ski = JudgeConsole(clock = { 10_000L })
        ski.observer = true
        ski.role = PhoneRole.FINISH
        ski.course.add(Starter(3, 1_000L, 2_000L))
        assertTrue(ski.manualFinish(3).isEmpty())
        assertEquals(3, ski.results.single().bib)
    }

    @Test
    fun screenMapMatchesTheIphoneDestinations() {
        assertEquals("Тренировка", ScreenMap.opens("Тренировка", "панель"))
        assertEquals("Протокол", ScreenMap.opens("Протокол", "панель"))
        assertEquals("Спортсмены", ScreenMap.opens("Спортсмены", "панель"))
        assertEquals("Ещё", ScreenMap.opens("Ещё", "панель"))
        assertEquals("Режим гонки", ScreenMap.opens("Сменить", "Тренировка"))
        assertEquals("Новая гонка или тренировка", ScreenMap.opens("Новая гонка или тренировка", "Тренировка"))
        assertEquals("Режим гонки", ScreenMap.opens("Режим", "Новая гонка или тренировка"))
        assertEquals("На сегодня", ScreenMap.opens("Список на тренировку", "Новая гонка или тренировка"))
        assertEquals("На сегодня", ScreenMap.opens("Кто сегодня участвует · новый спортсмен", "Спортсмены"))
        assertEquals("Список спортсменов", ScreenMap.opens("Списки спортсменов и данные", "Спортсмены"))
        assertEquals("Режим гонки", ScreenMap.opens("Режим гонки", "Гонка и спортсмены"))
        assertEquals("Тренировка", ScreenMap.opens("Выбрать этот режим", "Режим гонки"))
        assertEquals("Условия", ScreenMap.opens("Условия", "Тренировка и соревнование"))
        assertEquals("Видео трассы", ScreenMap.opens("Видео", "Тренировка и соревнование"))
        assertEquals("Общая сессия для тренеров", ScreenMap.opens("Тренерам", "Тренировка и соревнование"))
        assertEquals("Страница для родителей", ScreenMap.opens("Страница, Яндекс Облако, Telegram", "Результаты и данные"))
        assertEquals("Результаты для родителей", ScreenMap.opens("Как это работает", "Результаты и данные"))
        assertEquals(DataBackup.TITLE, ScreenMap.opens("Копия и перенос данных", "Результаты и данные"))
        assertEquals("Сохранить копию всех данных…", DataBackup.SAVE)
        assertEquals("Восстановить из файла…", DataBackup.RESTORE)
        assertEquals("файл FIS XML", ScreenMap.opens("FIS XML — для программ соревнований", "Протокол"))
        assertEquals(
            listOf("Страница для родителей", "Список спортсменов", "Статистика", "Тренировка и соревнование", "Пробный заезд", "Готовность", "Пульт", "Настройки"),
            ScreenMap.hops.filter { it.from == "Ещё" && it.control != "?" }.map { it.control },
        )
        assertEquals(listOf("settings"), MoreBack.popStack(listOf("settings", "trial")))
        assertEquals(listOf("settings", "race"), MoreBack.popStack(listOf("settings", "race", "modes")))
        assertEquals(listOf("hub"), MoreBack.popStack(listOf("hub", "connect")))
        assertEquals("Выбрать этот режим", ModeInfo.chooseTitle(false))
        assertEquals("Перейти к этому режиму", ModeInfo.chooseTitle(true))
        assertTrue(ModeInfo.details(RaceVariant.SKI).first().startsWith("Режим Classic"))
        assertTrue(ModeInfo.equipment(RaceVariant.PARALLEL).contains("14"))
        val athlete = Athlete(1, "Прозорова", "Мирослава", 2014, Gender.FEMALE)
        val xml = FisXml.make(listOf(row(1, 1_000L, 1, 31.48), row(2, 2_000L, Cmd.TRIAL_BIB, 12.0)), { if (it == 1) athlete else null }, 1_700_000_000_000L)
        assertTrue(xml.contains("<Fisresults>"))
        assertTrue(xml.contains("<Bib>1</Bib>"))
        assertTrue(xml.contains("<Lastname>ПРОЗОРОВА</Lastname>"))
        assertTrue(xml.contains("<Totaltime>31.48</Totaltime>"))
        assertFalse(xml.contains("<Bib>999</Bib>"))
        assertFalse(xml.contains("Fiscode>1"))
    }

    @Test
    fun backupFileMatchesTheIphoneBundleAndDoesNotErase() {
        val athlete = Athlete(10, "Новосельский", "Роман", 2012, Gender.MALE)
        val row = row(4, 1_700_000_000_000L, 10, 31.48).copy(uuid = "00000000-0000-4000-8000-00000000000a")
        val text = DataBackup.json(listOf(row), listOf(athlete), listOf(athlete), 1_700_000_000_000L, conditions = mapOf("2023-11-14" to SharedConditions(track = "крутая")))
        assertTrue(text.contains("\"app\":\"FotoFinish\""))
        val read = DataBackup.read(text, "FotoFinish-копия.json")!!
        assertEquals(1, read.results.size)
        assertEquals(10, read.results[0].bib)
        assertEquals("31.48", read.results[0].display)
        assertEquals("крутая", read.conditions.values.single().track)
        assertEquals(listOf(athlete.bib), read.rosters!!.today.map { it.bib })
        assertEquals(1, DataBackup.newCount(emptyList(), read.results))
        val (kept, added) = DataBackup.merge(listOf(row), read.results)
        assertEquals(0, added)
        assertEquals(1, kept.size)
        val day = """[{"id":"00000000-0000-4000-8000-00000000000b","date":726076800,"athlete":11,"mode":"Лыжи / сноуборд","text":"12.00"}]"""
        val daily = DataBackup.read(day, "копия за день")!!
        assertEquals(11, daily.results.single().bib)
        assertNull(daily.rosters)
        assertNull(DataBackup.read("не копия", "x"))
        assertEquals("13.12.2026", DataBackup.dayTitle("20261213"))
    }

    private fun row(id: Long, at: Long, bib: Int, seconds: Double, demo: Boolean = false) = ProtocolEntry(
        id, at, bib, seconds, TimeFormat.format(seconds), "", false, "", "Лыжи / сноуборд", null, demo,
    )
}
