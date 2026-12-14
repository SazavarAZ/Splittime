package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.AthleteCompare
import ru.fotofinish.splittime.protocol.BoardRank
import ru.fotofinish.splittime.protocol.DsqReason
import ru.fotofinish.splittime.protocol.FirstRun
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.SessionCodes
import ru.fotofinish.splittime.protocol.StartList
import ru.fotofinish.splittime.protocol.TerminalBook
import ru.fotofinish.splittime.protocol.TwoCoursesMerge
import ru.fotofinish.splittime.protocol.WeatherNow

class ExtraScreensTest {
    @Test
    fun splashWaitsForTheBridgeThenLeaves() {
        assertFalse(FirstRun.hide(1_000, "Состояние моста уточняется…"))
        assertFalse(FirstRun.hide(2_000, "Мост ищет датчик AA…"))
        assertTrue(FirstRun.hide(3_000, "Мост ищет датчик AA…"))
        assertTrue(FirstRun.hide(1_500, "Датчик подключён к мосту (AA)"))
        assertEquals("Хронометраж тренировок", FirstRun.pages[0].first)
        assertEquals("Как подключить", FirstRun.pages[1].first)
        assertTrue(FirstRun.pages[1].second.contains("SplitTimeSBL"))
        assertEquals("Второй телефон", FirstRun.pages[2].first)
    }

    @Test
    fun boardKeepsTheBestTimeAndDropsDsq() {
        val rows = BoardRank.ranking(
            listOf(
                finish(1, 1, 40.0),
                finish(2, 1, 32.0, display = "DSQ"),
                finish(3, 1, 33.5),
                finish(4, 2, 31.0),
                finish(5, null, 30.0),
                finish(6, null, 29.0, demo = true),
            ),
        )
        assertEquals(listOf(5L, 4L, 3L), rows.map { it.id })
    }

    @Test
    fun terminalButtonsMatchTheIphone() {
        assertEquals(listOf("#T", "#c", "#l", "#e", "#v", "#u", "#f00", "#f01", "#f02", "#f03", "#f04", "#ah", "#aa", "@status", "@scan"), TerminalBook.quick)
        assertEquals("Здесь будут команды и ответы датчика", TerminalBook.EMPTY)
    }

    @Test
    fun comparePutsTheLeaderFirstAndTheGapFromThem() {
        val rows = AthleteCompare.rows(
            mapOf(
                1 to listOf(AthleteCompare.Attempt(40.0, false), AthleteCompare.Attempt(42.0, false)),
                2 to listOf(AthleteCompare.Attempt(40.0002, false)),
                3 to listOf(AthleteCompare.Attempt(null, true)),
            ),
        )
        assertEquals(1, rows[0].place)
        assertEquals(1, rows[1].place)
        assertEquals(0.0, rows[0].gap!!, 0.0001)
        assertNull(rows[2].place)
        assertEquals(1, rows[2].dnf)
        assertEquals(41.0, rows[0].average!!, 0.001)
        assertEquals(kotlin.math.sqrt(2.0), rows[0].spread!!, 0.0001)
        assertEquals(2, rows[0].tries)
        val withDns = AthleteCompare.rows(
            mapOf(7 to listOf(AthleteCompare.Attempt(40.0, false), AthleteCompare.Attempt(null, false, dns = true))),
        )
        assertEquals(1, withDns.single().tries)
        assertTrue(AthleteCompare.showsGraph(listOf(listOf(40.0, 42.0), listOf(40.0))))
        assertFalse(AthleteCompare.showsGraph(listOf(listOf(40.0), emptyList())))
        assertEquals(listOf("№ 007" to listOf(40.0)), AthleteCompare.chartSeries(listOf("№ 007" to listOf(40.0), "№ 008" to emptyList())))
        assertEquals(listOf(1, 2, 3), AthleteCompare.attemptAxis(3))
    }

    @Test
    fun twoCoursesDropDemoAndKeepTheNewerSixty() {
        val first = (1..40).map { TwoCoursesMerge.Line(9, it, "$it", it.toLong(), it == 3) }
        val second = listOf(TwoCoursesMerge.Line(9, 7, "7", 100, false))
        val rows = TwoCoursesMerge.rows(first, second)
        assertEquals(2, rows.first().course)
        assertEquals(7, rows.first().bib)
        assertTrue(rows.none { it.demo })
        assertTrue(rows.all { it.course == 1 || it.course == 2 })
        assertTrue(rows.size <= 60)
    }

    @Test
    fun sessionCodeBecomesAnAddressWithoutARequest() {
        assertEquals(
            listOf("https://storage.yandexcloud.net/bucket/coach/code.json"),
            SessionCodes.urls("bucket/code"),
        )
        assertEquals(
            listOf("http://192.168.4.2:8080/session.json?k=abcd"),
            SessionCodes.urls("192.168.4.2 abcd"),
        )
        assertTrue(SessionCodes.coachLink("https://example/page").startsWith("fotofinish://coach?c="))
        assertEquals("", SessionCodes.coachLink("  "))
    }

    @Test
    fun weatherTextMatchesTheOpenMeteoFields() {
        val now = WeatherNow.parse(
            """{"elevation":180.0,"current":{"temperature_2m":-8.2,"apparent_temperature":-13.4,"relative_humidity_2m":80,"weather_code":71,"wind_speed_10m":4.2,"wind_gusts_10m":9.1,"wind_direction_10m":20,"snowfall":0.4}}""",
        )!!
        assertEquals("небольшой снег", WeatherNow.describe(now.code))
        assertEquals("С", WeatherNow.compass(now.direction))
        assertEquals("СВ", WeatherNow.compass(40))
        assertEquals("−8 °C, ощущается −13 °C", WeatherNow.temperatureText(now))
        assertTrue(WeatherNow.weatherText(now).contains("снег 0.4 см/ч"))
        assertTrue(WeatherNow.url(55.7558, 37.6173).contains("latitude=55.7558"))
        assertTrue(WeatherNow.url(55.7558, 37.6173).contains("wind_speed_unit=ms"))
    }

    @Test
    fun dsqReasonAddsTheGateAndRejectsABlankCustom() {
        assertEquals("Пропуск ворот 3", DsqReason.text("Пропуск ворот", 3, ""))
        assertEquals("Фальстарт", DsqReason.text("Фальстарт", 4, ""))
        assertNull(DsqReason.text("Другое", 0, "  "))
        assertEquals("Обгон", DsqReason.text("Другое", 0, " Обгон "))
    }

    @Test
    fun startListKeepsTheFileOrderAndSkipsTheHeader() {
        val text = """
            №;Фамилия;Имя;Год;Пол
            20;Прозоров;Петр;2012;М
            11;Прозоров;Лев;2016;М
            20;Прозоров;Петр;2012;М
        """.trimIndent()
        val bibs = StartList.athletes(text).map { it.bib }
        assertEquals(listOf(20, 11), bibs)
        assertEquals(Gender.MALE, StartList.athletes(text).first().gender)
    }

    private fun finish(id: Long, bib: Int?, seconds: Double, display: String = "", demo: Boolean = false) = ProtocolEntry(
        id = id,
        at = id,
        bib = bib,
        seconds = seconds,
        display = display.ifEmpty { seconds.toString() },
        raw = "",
        manual = false,
        note = if (display == "DSQ") "DSQ" else "",
        mode = "ski",
        bridgeSeq = null,
        demo = demo,
        dsqReason = if (display == "DSQ") "ворот" else null,
    )
}
