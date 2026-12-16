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
    /** Старше этого финиш — история (журнал моста, чужая тренировка), а не новость. */
    private const val NEWS_MS = 600_000L

    fun isNews(row: ProtocolEntry, spokenId: Long, now: Long): Boolean =
        row.id > spokenId && !row.demo && now - row.at < NEWS_MS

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

    /** «На старт номер 7, Иванов Пётр». Голос и флаг вызова проверяет экран, как `Announcer.call`. */
    fun callText(bib: Int, name: String?): String =
        "На старт номер $bib" + if (name.isNullOrEmpty()) "" else ", $name"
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
        if (total == null || total <= 0.0) return clockTime(wall) to false
        if (wall >= finishAt) return TimeFormat.format(total) to true
        val elapsed = total + (wall - finishAt) / 1000.0
        val clock = if (elapsed >= 60.0) TimeFormat.format(elapsed) else "%.2f".format(java.util.Locale.ROOT, kotlin.math.max(0.0, elapsed))
        return clock to false
    }

    /** «ЧЧ:мм:сс.сс» — часы кадра, когда итога ещё нет. */
    fun clockTime(wall: Long): String =
        // «SS» в Java — миллисекунды, а не сотые, поэтому сотые считаются отдельно.
        SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(wall)) +
            ".%02d".format(Locale.US, Math.floorMod(wall, 1000L) / 10)
}

/**
 * Плашка времени на кадре, как `CourseVideoExport.label`: масштаб от 1080, шрифт 64,
 * поле 14, плашка снизу по центру на 2,5 % ширины, белый текст или зелёный после финиша.
 */
object VideoStamp {
    const val BAR_ALPHA = 0.55
    const val GREEN_R = 0.3
    const val GREEN_G = 0.9
    const val GREEN_B = 0.4

    data class Label(
        val text: String,
        val finished: Boolean,
        val fontPx: Double,
        val padPx: Double,
        val bottomGapPx: Double,
        val red: Double,
        val green: Double,
        val blue: Double,
    )

    fun scale(width: Int): Double = maxOf(1.0, width / 1080.0)

    fun label(width: Int, total: Double?, finishAt: Long, wall: Long): Label {
        val (text, finished) = FinishVideo.overlay(total, finishAt, wall)
        val scale = scale(width)
        return Label(
            text = text,
            finished = finished,
            fontPx = 64.0 * scale,
            padPx = 14.0 * scale,
            bottomGapPx = width * 0.025,
            red = if (finished) GREEN_R else 1.0,
            green = if (finished) GREEN_G else 1.0,
            blue = if (finished) GREEN_B else 1.0,
        )
    }
}

/** Сравнение с лучшей попыткой этой тренировки и с целью. Демо сравнивается только с демо. */
object RunComparison {
    data class Note(val text: String, val good: Boolean)

    fun notes(now: ProtocolEntry, all: List<ProtocolEntry>, goal: Double?, bounds: TrainingBounds = TrainingBounds.none): List<Note> {
        val time = now.seconds ?: return emptyList()
        val out = ArrayList<Note>()
        val best = bestBefore(now, all, bounds)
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

    /** «цель 1:01.50 · лучшая в тренировке 1:00.98» под номером на экране гонки. */
    fun goalLine(bib: Int, goal: Double?, all: List<ProtocolEntry>, mode: String, bounds: TrainingBounds, now: Long): String {
        val best = all.filter { it.bib == bib && it.mode == mode && !it.demo && bounds.same(it.at, now) }.mapNotNull { it.seconds }.minOrNull()
        return listOfNotNull(
            goal?.let { "цель ${TimeFormat.format(it)}" },
            best?.let { "лучшая в тренировке ${TimeFormat.format(it)}" },
        ).joinToString(" · ").ifEmpty { "Поставить цель на заезд" }
    }

    /** Лучшее время того же номера до этого заезда: тот же режим, то же соревнование, та же тренировка, тот же признак демо. */
    fun bestBefore(now: ProtocolEntry, all: List<ProtocolEntry>, bounds: TrainingBounds = TrainingBounds.none): Double? {
        val bib = now.bib ?: return null
        return all.filter { other ->
            other.bib == bib && other.id != now.id && other.demo == now.demo && other.mode == now.mode &&
                other.competitionId == now.competitionId && other.at < now.at && other.seconds != null &&
                bounds.same(other.at, now.at)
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

/**
 * Ориентир по сезону, как `AthleteBenchmark`: тренер выбирает, с кем сравнивать.
 * Пусто — ровесник с наибольшим числом общих дней. Отставание — проценты, не секунды.
 */
class AthleteBenchmark(
    private val read: () -> String?,
    private val write: (String?) -> Unit,
) {
    data class Candidate(val bib: Int, val year: Int?, val days: Set<String>)

    fun all(): Map<Int, Int> = decode(read())
    fun ref(bib: Int): Int? = all()[bib]

    fun set(bib: Int, ref: Int?) {
        val map = all().toMutableMap()
        val chosen = ref?.takeIf { it != bib }
        if (chosen == null) map.remove(bib) else map[bib] = chosen
        write(encode(map))
    }

    companion object {
        /** Отставание по общим дням, %. Минус — быстрее ориентира. */
        fun gaps(mine: Map<String, Double>, ref: Map<String, Double>): List<Pair<String, Double>> {
            val out = ArrayList<Pair<String, Double>>()
            for (day in mine.keys.sorted()) {
                val m = mine[day] ?: continue
                val r = ref[day] ?: continue
                if (r <= 0.0 || m <= 0.0) continue
                out += day to (m / r - 1.0) * 100.0
            }
            return out
        }

        /** Тот же год, больше всего общих дней; при равенстве — меньший номер. */
        fun peer(bib: Int, year: Int?, candidates: List<Candidate>, myDays: Set<String>): Int? {
            if (year == null) return null
            var best: Int? = null
            var bestCommon = 0
            for (candidate in candidates) {
                if (candidate.bib == bib || candidate.year != year) continue
                val common = candidate.days.intersect(myDays).size
                if (common == 0) continue
                if (common > bestCommon || (common == bestCommon && candidate.bib < (best ?: Int.MAX_VALUE))) {
                    best = candidate.bib
                    bestCommon = common
                }
            }
            return best
        }

        /** Сначала ровесники, потом на год старше и младше. */
        fun sortedOthers(meYear: Int, others: List<Athlete>, meBib: Int): List<Athlete> =
            others.filter { it.bib != meBib }.sortedWith(compareBy<Athlete> { kotlin.math.abs(it.birthYear - meYear) }.thenBy { it.bib })

        fun decode(raw: String?): Map<Int, Int> {
            if (raw.isNullOrBlank()) return emptyMap()
            val out = LinkedHashMap<Int, Int>()
            raw.split(';').forEach { piece ->
                val bits = piece.split('=')
                if (bits.size == 2) {
                    val bib = bits[0].toIntOrNull()
                    val ref = bits[1].toIntOrNull()
                    if (bib != null && ref != null && ref != bib) out[bib] = ref
                }
            }
            return out
        }

        fun encode(map: Map<Int, Int>): String? =
            if (map.isEmpty()) null else map.entries.joinToString(";") { "${it.key}=${it.value}" }
    }
}
