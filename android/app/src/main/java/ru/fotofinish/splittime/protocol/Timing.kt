package ru.fotofinish.splittime.protocol

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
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
    const val SEGMENT_MS = 2_000L
    const val KEEP_MS = 14_000L
    /** После финиша iOS ждёт post-roll и ещё 0,3 с, затем закрывает кусок. */
    const val SPLICE_WAIT_MS = POST_ROLL_MS + 300L

    data class Segment(val start: Long, val end: Long)

    /** Кусок файла, который попадает в ролик: от fromMs до toMs внутри файла, на шкале ролика с timelineMs. */
    data class Slice(val index: Int, val fromMs: Long, val toMs: Long, val timelineMs: Long)

    fun window(finishAt: Long): LongRange = (finishAt - PRE_ROLL_MS)..(finishAt + POST_ROLL_MS)

    fun covering(segments: List<Segment>, finishAt: Long): List<Segment> {
        val from = finishAt - PRE_ROLL_MS
        val to = finishAt + POST_ROLL_MS
        return segments.filter { it.end > from && it.start < to }
    }

    /**
     * Те же отрезки, что `FinishVideoRecorder.compose`: у каждого куска берётся пересечение
     * с окном «3 с до — 2 с после», по порядку, без дыр на шкале ролика.
     */
    fun splice(segments: List<Segment>, finishAt: Long): List<Slice> {
        val from = finishAt - PRE_ROLL_MS
        val to = finishAt + POST_ROLL_MS
        val out = ArrayList<Slice>()
        var cursor = 0L
        segments.forEachIndexed { index, segment ->
            val duration = segment.end - segment.start
            val startInFile = maxOf(0L, from - segment.start)
            val endInFile = minOf(duration, to - segment.start)
            if (endInFile > startInFile) {
                out += Slice(index, startInFile, endInFile, cursor)
                cursor += endInFile - startInFile
            }
        }
        return out
    }

    /** Время заезда на кадре: финиш приходится на 3-ю секунду ролика. */
    fun raceTime(clipTime: Double, total: Double, preRoll: Double = 3.0): Double = total + (clipTime - preRoll)

    /**
     * Подпись кадра, как `FinishVideoClock.overlay`: до финиша идёт время заезда, с финиша стоит итог.
     * Возвращает текст и признак «финиш уже был».
     */
    fun overlay(total: Double?, finishAt: Long, wall: Long): Pair<String, Boolean> {
        if (total == null || total <= 0.0) return "" to false
        if (wall >= finishAt) return TimeFormat.format(total) to true
        val elapsed = total + (wall - finishAt) / 1000.0
        val clock = if (elapsed >= 60.0) TimeFormat.format(elapsed) else "%.2f".format(kotlin.math.max(0.0, elapsed))
        return clock to false
    }
}

/** Сравнение с лучшей попыткой этой тренировки и с целью. Демо сравнивается только с демо. */
object RunComparison {
    data class Note(val text: String, val good: Boolean)

    fun notes(now: ProtocolEntry, all: List<ProtocolEntry>, goal: Double?): List<Note> {
        val time = now.seconds ?: return emptyList()
        val out = ArrayList<Note>()
        val best = bestBefore(now, all)
        if (best != null) {
            if (time < best - 0.0005) {
                out += Note("Лучшая попытка тренировки: −${TimeFormat.format(best - time)}", true)
            } else {
                out += Note(
                    "${TimeFormat.formatGap(time - best)} к лучшей в тренировке ${TimeFormat.format(best)}",
                    false,
                )
            }
        }
        if (goal != null) {
            val met = time <= goal + 0.0005
            out += Note(
                if (met) "Цель ${TimeFormat.format(goal)} выполнена" else "+${TimeFormat.format(time - goal)} до цели ${TimeFormat.format(goal)}",
                met,
            )
        }
        return out
    }

    /** Лучшее время того же номера до этого заезда: тот же режим, то же соревнование, тот же день, тот же признак демо. */
    fun bestBefore(now: ProtocolEntry, all: List<ProtocolEntry>): Double? {
        val bib = now.bib ?: return null
        return all.filter { other ->
            other.bib == bib && other.id != now.id && other.demo == now.demo && other.mode == now.mode &&
                other.competitionId == now.competitionId && other.at < now.at && other.seconds != null &&
                AthleteGoals.sameDay(other.at, now.at)
        }.minOfOrNull { it.seconds!! }
    }
}

/**
 * Цель на заезд, как `AthleteGoals`: на день, пока тренировка не начата; с «Новая тренировка»
 * дневные цели переходят в неё и с дня снимаются. После «Закончить» ключ тренировки больше не читается.
 */
class AthleteGoals(
    private val read: (String) -> String?,
    private val write: (String, String?) -> Unit,
) {
    fun goal(bib: Int, start: Long?, open: Boolean, now: Long = System.currentTimeMillis()): Double? =
        decode(read(currentKey(now, start, open)))[bib]

    fun set(bib: Int, text: String, start: Long?, open: Boolean, now: Long = System.currentTimeMillis()) {
        val key = currentKey(now, start, open)
        val map = decode(read(key)).toMutableMap()
        val seconds = parse(text)
        if (seconds == null || seconds <= 0.0) map.remove(bib) else map[bib] = seconds
        write(key, encode(map))
    }

    /** Дневные цели, заданные до старта, переходят в тренировку и с дня снимаются. */
    fun adopt(start: Long) {
        val dayKey = dayKey(start)
        val raw = decode(read(dayKey))
        if (raw.isEmpty()) return
        val training = trainingKey(start)
        val merged = decode(read(training)).toMutableMap()
        raw.forEach { (bib, seconds) -> if (bib !in merged) merged[bib] = seconds }
        write(training, encode(merged))
        write(dayKey, null)
    }

    companion object {
        fun dayKey(ms: Long) = "athlete.goals.${stamp(ms)}"
        fun trainingKey(start: Long) = "athlete.goals.training.${start / 1000}"

        fun currentKey(now: Long, start: Long?, open: Boolean): String {
            if (start != null && open && sameDay(start, now)) return trainingKey(start)
            return dayKey(now)
        }

        fun sameDay(a: Long, b: Long): Boolean = stamp(a) == stamp(b)

        /** «1:01.50», «61.5», «61,5» → секунды. Пусто — цели нет. */
        fun parse(raw: String): Double? {
            val text = raw.trim().replace(',', '.')
            if (text.isEmpty()) return null
            val parts = text.split(':')
            if (parts.size == 2) {
                val minutes = parts[0].toDoubleOrNull() ?: return null
                val seconds = parts[1].toDoubleOrNull() ?: return null
                if (seconds >= 60.0) return null
                return minutes * 60.0 + seconds
            }
            if (parts.size == 1) return parts[0].toDoubleOrNull()
            return null
        }

        private fun stamp(ms: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(ms))

        fun decode(raw: String?): Map<Int, Double> {
            if (raw.isNullOrBlank()) return emptyMap()
            val out = LinkedHashMap<Int, Double>()
            raw.split(';').forEach { piece ->
                val bits = piece.split('=')
                if (bits.size == 2) {
                    val bib = bits[0].toIntOrNull()
                    val seconds = bits[1].toDoubleOrNull()
                    if (bib != null && seconds != null && seconds > 0.0) out[bib] = seconds
                }
            }
            return out
        }

        fun encode(map: Map<Int, Double>): String? =
            if (map.isEmpty()) null else map.entries.joinToString(";") { "${it.key}=${it.value}" }
    }
}
