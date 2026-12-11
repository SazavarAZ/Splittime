package ru.fotofinish.splittime

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.BibRecognition
import ru.fotofinish.splittime.protocol.BleLink
import ru.fotofinish.splittime.protocol.Bracket
import ru.fotofinish.splittime.protocol.FinishClip
import ru.fotofinish.splittime.protocol.HeatEntry
import ru.fotofinish.splittime.protocol.HeatOutcome
import ru.fotofinish.splittime.protocol.KeepAlivePolicy
import ru.fotofinish.splittime.protocol.KnockoutFormat
import ru.fotofinish.splittime.protocol.LineDelay
import ru.fotofinish.splittime.protocol.MemoryDelayStore
import ru.fotofinish.splittime.protocol.ProtocolPdf
import ru.fotofinish.splittime.protocol.ScoreboardJob
import ru.fotofinish.splittime.protocol.ScoreboardPlace
import ru.fotofinish.splittime.protocol.StableReading
import ru.fotofinish.splittime.protocol.TrainingWorkbook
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

    private fun line(delay: LineDelay, seconds: Double, at: Long): Long {
        delay.stamp((seconds * 1000).toLong(), at)
        return delay.lineArrived(at)
    }
}
