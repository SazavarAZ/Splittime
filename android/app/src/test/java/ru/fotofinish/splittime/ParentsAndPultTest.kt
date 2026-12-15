package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.link.EditServer
import ru.fotofinish.splittime.protocol.Bracket
import ru.fotofinish.splittime.protocol.HeatEntry
import ru.fotofinish.splittime.protocol.HeatOutcome
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.KnockoutFormat
import ru.fotofinish.splittime.protocol.LiveFolder
import ru.fotofinish.splittime.protocol.LivePage
import ru.fotofinish.splittime.protocol.LiveSnap
import ru.fotofinish.splittime.protocol.LiveTable
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ResultMarks
import ru.fotofinish.splittime.protocol.RunComparison
import ru.fotofinish.splittime.protocol.TelegramReply
import ru.fotofinish.splittime.protocol.TelegramText
import ru.fotofinish.splittime.protocol.TrainingBounds

/** «Весь протокол», «Выносной пульт» и «Страница для родителей» — поведение как на iPhone. */
class ParentsAndPultTest {
    private fun entry(id: Long, bib: Int?, seconds: Double?, at: Long = 1_000L * id, note: String = "", demo: Boolean = false, raw: String = "", display: String = seconds?.toString() ?: "DNF") =
        ProtocolEntry(id, at, bib, seconds, display, raw, false, note, "Лыжи / сноуборд", null, demo)

    @Test
    fun folderIsHardToGuessAndOldLinksStay() {
        assertEquals("live", LiveFolder.initial("skiliberty-live"))
        val fresh = LiveFolder.initial("")
        assertTrue(fresh.startsWith("live-") && fresh.length == 15)
        assertFalse(LiveFolder.guessable(fresh))
        assertTrue(LiveFolder.guessable("live"))
        assertTrue(LiveFolder.guessable("Папка"))
        assertTrue(LiveFolder.guessable("live-2026"))
        assertEquals("abc-1", LiveFolder.clean("ABC-1/.."))
    }

    @Test
    fun botEditsThePostAndWritesANewOneOnlyWhenItIsGone() {
        assertEquals(TelegramReply.Edit.DONE, TelegramReply.edit(true, ""))
        assertEquals(TelegramReply.Edit.DONE, TelegramReply.edit(false, "Bad Request: message is not modified"))
        assertEquals(TelegramReply.Edit.GONE, TelegramReply.edit(false, "Bad Request: message to edit not found"))
        assertEquals(TelegramReply.Edit.GONE, TelegramReply.edit(false, "Bad Request: message can't be edited"))
        assertEquals(TelegramReply.Edit.FAILED, TelegramReply.edit(false, "Unauthorized"))
        val chats = TelegramReply.chats(
            """{"ok":true,"result":[{"channel_post":{"chat":{"id":-1001,"title":"Родители"}}},{"message":{"chat":{"id":5,"username":"coach"}}},{"my_chat_member":{"chat":{"id":-1001,"title":"Родители"}}}]}""",
        )
        assertEquals(listOf(TelegramReply.Chat("-1001", "Родители"), TelegramReply.Chat("5", "@coach")), chats)
        assertTrue(TelegramReply.chats("мусор").isEmpty())
    }

    @Test
    fun postFitsTelegramAndKeepsTheLink() {
        val rows = (1..60).map { listOf(it.toString(), "Очень длинная фамилия спортсмена <b>", "31.48") }
        val tables = (1..9).map { LiveTable("Таблица $it", listOf("№", "Спортсмен", "Время"), rows) }
        val text = TelegramText.message(LiveSnap("Тренировка", "Результатов: 60", "10:00:00", tables), "https://example.org/a")
        assertTrue(text.length <= 4096)
        assertTrue(text.endsWith("Подробно: https://example.org/a"))
        assertTrue(text.contains("… ещё 35"))
        assertFalse(text.contains("спортсмена <b>"))
    }

    @Test
    fun parentsSeeOnlyTheCurrentTraining() {
        val old = entry(1, 7, 25.0)
        val now = entry(2, 7, 30.0)
        val snap = LiveSnap.of(LivePage.snapshot(listOf(now, old), emptyList(), { "Иванов" }, { null }, 5_000, boardItems = listOf(now)))
        assertEquals("Тренировка", snap.title)
        assertTrue(snap.subtitle.startsWith("Результатов: 1"))
        assertEquals("30.00", snap.tables.first { it.title == "Лучшее время" }.rows.single()[3])
    }

    @Test
    fun bracketPageHasEveryRound() {
        val bracket = Bracket(KnockoutFormat.PARALLEL, 4, listOf(1, 2, 3, 4))
        val heat = bracket.rounds().first().heats.first()
        bracket.outcomes[heat.id] = HeatOutcome.of(mapOf(heat.bibs[0] to HeatEntry(run1 = 30.0, run2 = 30.0), heat.bibs[1] to HeatEntry(run1 = 31.0, run2 = 31.0)))
        val snap = LiveSnap.of(LivePage.snapshot(emptyList(), emptyList(), { "" }, { null }, 0, bracket = bracket))
        val round = snap.tables.first { it.title == bracket.rounds().first().title }
        assertEquals(listOf("Прошёл", "Спортсмен", "Результат", "Место"), round.columns)
        assertEquals("✓", round.rows.first { it[3] == "1" }[0])
        assertEquals("30.00 / 30.00", round.rows.first { it[3] == "1" }[2])
    }

    @Test
    fun onlyWifiAndHotspotAddressesAreShown() {
        assertEquals("Wi-Fi", EditServer.networkTitle("wlan0"))
        assertEquals("Точка доступа", EditServer.networkTitle("ap0"))
        assertEquals("Точка доступа", EditServer.networkTitle("swlan0"))
        assertNull(EditServer.networkTitle("rmnet_data0"))
        assertNull(EditServer.networkTitle("tun0"))
    }

    @Test
    fun rowMarksFollowTheIphone() {
        val doubtful = entry(1, 7, 30.0, note = JudgeConsole.AMBIGUOUS, raw = "pult 30.00", demo = true)
        assertEquals(listOf("Лучший", "Демо", "С пульта", "Проверить номер"), ResultMarks.of(doubtful, best = true, worst = false).map { it.text })
        val edited = doubtful.copy(note = ResultMarks.edited(doubtful.note, doubtful), manual = true, bib = 8)
        assertEquals("№ 007 · 30.0", ResultMarks.was(edited))
        assertEquals("№ 007 · 30.0", ResultMarks.was(edited.copy(note = ResultMarks.edited(edited.note, edited))))
    }

    @Test
    fun goalLineShowsGoalAndBestOfThisTraining() {
        val rows = listOf(entry(1, 7, 61.0), entry(2, 7, 60.0), entry(3, 8, 20.0), entry(4, 7, 10.0, demo = true))
        val mode = "Лыжи / сноуборд"
        assertEquals("цель 59.00 · лучшая в тренировке 1:00.00", RunComparison.goalLine(7, 59.0, rows, mode, TrainingBounds.none, 5_000))
        assertEquals("Поставить цель на заезд", RunComparison.goalLine(9, null, rows, mode, TrainingBounds.none, 5_000))
    }

    @Test
    fun correctedPultBibIsSentToThePultByItself() {
        var now = 1_000_000L
        val c = JudgeConsole(clock = { now })
        c.ingest("@pult online")
        c.ingest("@pult S 7 a40")
        now += 20_000
        // Датчик уже записал этот финиш под № 8.
        c.results.add(0, entry(1, 8, 20.0, at = now))
        val sent = c.ingest("@pult F 7 0:20.00")
        assertTrue(sent.toString(), sent.any { it.startsWith("@pult W") && "7" in it && "8" in it })
        assertTrue(sent.any { it.startsWith("@pult O") })
        // Номер совпал — поправлять нечего.
        c.results.clear()
        c.ingest("@pult S 9 a30")
        assertTrue(c.ingest("@pult F 9 0:30.00").none { it.startsWith("@pult W") })
    }
}
