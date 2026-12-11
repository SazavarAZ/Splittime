package ru.fotofinish.splittime.protocol

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

/**
 * Момент старта по часам датчика в строке «Start n: гг/мм/дд чч-мм-сс».
 * Сдвиг — медиана последних стартов. Как iOS `SensorStartClock`.
 */
class SensorStartClock(private val zone: TimeZone = TimeZone.getDefault()) {
    private val samples = ArrayDeque<Pair<Long, Double>>()
    private var lastMedian: Pair<Long, Double>? = null
    private val lateRun = ArrayDeque<Pair<Long, Double>>()

    fun reset() {
        samples.clear()
        lastMedian = null
        lateRun.clear()
    }

    fun crossing(line: String, receivedAt: Long, learn: Boolean = true, trusted: Boolean = false): Long {
        val stamp = stampOf(line, zone) ?: return receivedAt
        val offset = (receivedAt - stamp) / 1000.0
        while (samples.isNotEmpty() && receivedAt - samples.first().first > WINDOW_MS) samples.removeFirst()
        while (lateRun.isNotEmpty() && receivedAt - lateRun.first().first > WINDOW_MS) lateRun.removeFirst()
        val median = medianOf() ?: lastMedian?.takeIf { receivedAt - it.first <= FALLBACK_MS }?.second
        if (median != null) {
            val expected = stamp + (median * 1000).toLong()
            val late = (receivedAt - expected) / 1000.0
            if (!learn) return if (late > LATE_AFTER) expected else receivedAt
            if (abs(late) > CLOCK_RESET || late < -LATE_AFTER) {
                samples.clear()
                lateRun.clear()
            } else if (late > LATE_AFTER) {
                lateRun.addLast(receivedAt to offset)
                val offs = lateRun.map { it.second }
                val spread = (lateRun.last().first - lateRun.first().first) / 1000.0
                val agree = (offs.maxOrNull() ?: 0.0) - (offs.minOrNull() ?: 0.0)
                val enough = lateRun.size >= (if (trusted) 2 else 3) && spread >= RUN_SPREAD && agree <= RUN_AGREE
                if (!enough) {
                    if (lateRun.size >= 2 && agree > RUN_AGREE) {
                        val last = lateRun.last()
                        lateRun.clear()
                        lateRun.addLast(last)
                    }
                    return expected
                }
                samples.clear()
                samples.addAll(lateRun)
                lateRun.clear()
                val sorted = samples.map { it.second }.sorted()
                lastMedian = receivedAt to sorted[sorted.size / 2]
                return receivedAt
            } else {
                lateRun.clear()
            }
        } else if (!learn) {
            return receivedAt
        }
        samples.addLast(receivedAt to offset)
        while (samples.size > 6) samples.removeFirst()
        val sorted = samples.map { it.second }.sorted()
        lastMedian = receivedAt to sorted[sorted.size / 2]
        return receivedAt
    }

    private fun medianOf(): Double? {
        if (samples.isEmpty()) return null
        val sorted = samples.map { it.second }.sorted()
        return if (sorted.size % 2 == 1) sorted[sorted.size / 2]
        else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
    }

    companion object {
        const val WINDOW_MS = 240_000L
        const val FALLBACK_MS = 600_000L
        const val LATE_AFTER = 1.5
        const val RUN_SPREAD = 3.0
        const val RUN_AGREE = 1.2
        const val CLOCK_RESET = 120.0
        private val STAMP = Regex("""(\d{2})/(\d{2})/(\d{2})\s+(\d{1,2})-(\d{2})-(\d{2})""")

        fun stampOf(line: String, zone: TimeZone = TimeZone.getDefault()): Long? {
            val m = STAMP.find(line) ?: return null
            val v = (1..6).map { m.groupValues[it].toInt() }
            val cal = Calendar.getInstance(zone)
            cal.clear()
            cal.set(2000 + v[0], v[1] - 1, v[2], v[3], v[4], v[5])
            return cal.timeInMillis
        }
    }
}

/** Голос финиша: «Номер 12. 31 и 25. Второе место.» Как iOS `Announcer`. */
object Announcer {
    private val ORDINALS = listOf(
        "первое", "второе", "третье", "четвёртое", "пятое",
        "шестое", "седьмое", "восьмое", "девятое", "десятое",
    )

    fun timeWords(seconds: Double): String {
        val cs = kotlin.math.floor(seconds * 100 + FisTime.SLACK_CS).toInt().coerceAtLeast(0)
        val minutes = cs / 6000
        val sec = (cs % 6000) / 100
        val hundredths = "%02d".format(cs % 100)
        return if (minutes > 0) "$minutes мин $sec и $hundredths" else "$sec и $hundredths"
    }

    fun placeWords(place: Int): String =
        if (place in 1..ORDINALS.size) ORDINALS[place - 1] + " место" else "место $place"

    fun resultText(bib: Int?, seconds: Double?, display: String, place: Int?): String {
        val parts = ArrayList<String>()
        if (bib != null) parts += "Номер $bib"
        if (seconds != null) {
            parts += timeWords(seconds)
            if (place != null) parts += if (place == 1) "лучшее время" else placeWords(place)
        } else {
            parts += when (display.uppercase()) {
                "DNF" -> "сошёл"
                "DSQ" -> "дисквалификация"
                "DNS" -> "не стартовал"
                else -> display
            }
        }
        return parts.joinToString(". ") + if (parts.isEmpty()) "" else "."
    }
}

/**
 * Окно ролика финиша: 3 с до и 2 с после, время кадра от итога датчика.
 * Сама камера в файл здесь не пишется — это не команда моста.
 */
object FinishVideo {
    const val PRE_ROLL_MS = 3_000L
    const val POST_ROLL_MS = 2_000L

    data class Segment(val start: Long, val end: Long)

    fun window(finishAt: Long): LongRange = (finishAt - PRE_ROLL_MS)..(finishAt + POST_ROLL_MS)

    fun covering(segments: List<Segment>, finishAt: Long): List<Segment> {
        val from = finishAt - PRE_ROLL_MS
        val to = finishAt + POST_ROLL_MS
        return segments.filter { it.end > from && it.start < to }
    }

    /** Время заезда на кадре: финиш приходится на 3-ю секунду ролика. */
    fun raceTime(clipTime: Double, total: Double, preRoll: Double = 3.0): Double = total + (clipTime - preRoll)
}

/** Сравнение с лучшим сегодня и с целью. Демо в счёт не идёт. */
object RunComparison {
    data class Note(val text: String, val good: Boolean)

    fun notes(now: ProtocolEntry, all: List<ProtocolEntry>, goal: Double?): List<Note> {
        val out = ArrayList<Note>()
        val best = all.filter { it.bib == now.bib && it.id != now.id && !it.demo && it.seconds != null && sameDay(it.at, now.at) }
            .minOfOrNull { it.seconds!! }
        val mine = now.seconds
        if (best != null && mine != null) {
            val delta = mine - best
            val good = delta < -0.0005
            val sign = if (delta > 0) "+" else ""
            out += Note("$sign%.2f к лучшей в тренировке".format(delta), good)
        }
        if (goal != null && mine != null) {
            val good = mine <= goal + 0.0005
            out += Note(if (good) "цель ${TimeFormat.format(goal)} выполнена" else "цель ${TimeFormat.format(goal)}", good)
        }
        return out
    }

    private fun sameDay(a: Long, b: Long): Boolean = kotlin.math.abs(a - b) < 18 * 3_600_000
}
