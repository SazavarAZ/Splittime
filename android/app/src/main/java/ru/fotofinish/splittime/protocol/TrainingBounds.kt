package ru.fotofinish.splittime.protocol

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Границы тренировок, как iOS `TrainingBounds`. Две тренировки одного дня — разные точки сезона:
 * ключ «ГГГГ-ММ-ДД ЧЧ:ММ:СС» — день результата и время начала тренировки.
 * Вне тренировок в конце ключа «~».
 */
class TrainingBounds(
    past: List<Span>,
    val currentStart: Long?,
    currentEnd: Long?,
) {
    data class Span(val start: Long, val end: Long)

    /** `trainingStart == null` — вне тренировок. `after` — конец тренировки этого дня до момента. */
    data class Key(val trainingStart: Long?, val day: Long, val after: Long?)

    private val spans: List<Span>
    private val openEnd: Long
    private val maxLength: Long

    init {
        val closed = ArrayList<Span>()
        past.filter { it.end >= it.start }.forEach { closed += it }
        if (currentStart != null && currentEnd != null && currentEnd >= currentStart) {
            closed += Span(currentStart, currentEnd)
        }
        spans = closed.sortedBy { it.start }
        openEnd = currentEnd ?: Long.MAX_VALUE
        maxLength = spans.maxOfOrNull { it.end - it.start } ?: 0L
    }

    fun key(ms: Long): Key {
        val day = startOfDay(ms)
        if (currentStart != null && ms >= currentStart && ms <= openEnd) return Key(currentStart, day, null)
        val last = lastStarted(ms) ?: return Key(null, day, null)
        val horizon = day - maxLength
        var after: Long? = null
        var j = last
        while (j >= 0 && spans[j].start >= horizon) {
            val span = spans[j]
            if (span.end >= ms) return Key(span.start, day, null)
            if (span.end >= day) after = maxOf(after ?: span.end, span.end)
            j -= 1
        }
        return Key(null, day, after)
    }

    fun same(a: Long, b: Long): Boolean = key(a) == key(b)

    /** Части дня, в которых есть результаты: тренировки и промежутки вне них, по времени. */
    fun parts(day: Long, times: List<Long>): List<Key> {
        val firstAt = LinkedHashMap<Key, Long>()
        for (ms in times) {
            if (!sameDay(ms, day)) continue
            val found = key(ms)
            val known = firstAt[found]
            if (known == null || ms < known) firstAt[found] = ms
        }
        return firstAt.entries.sortedBy { it.value }.map { it.key }
    }

    /** «Тренировка 9:00–11:00», «Тренировка с 18:00», «Вне тренировок, после 11:00». */
    fun title(key: Key): String {
        val clock = SimpleDateFormat("H:mm", Locale("ru", "RU"))
        val both = SimpleDateFormat("dd.MM H:mm", Locale("ru", "RU"))
        fun at(ms: Long) = if (sameDay(ms, key.day)) clock.format(Date(ms)) else both.format(Date(ms))
        val start = key.trainingStart ?: return key.after?.let { "Вне тренировок, после ${at(it)}" } ?: "Вне тренировок"
        val span = spans.firstOrNull { it.start == start }
        return if (span != null && span.end > span.start && span.end < Long.MAX_VALUE) {
            "Тренировка ${at(start)}–${at(span.end)}"
        } else {
            "Тренировка с ${at(start)}"
        }
    }

    fun seasonKey(ms: Long): String {
        val found = key(ms)
        val day = ymd(found.day)
        val clock = when {
            found.trainingStart == null -> (found.after?.let { hms(it) } ?: "00:00:00") + "~"
            sameDay(found.trainingStart, found.day) -> hms(found.trainingStart)
            else -> "00:00:00"
        }
        return "$day $clock"
    }

    private fun lastStarted(ms: Long): Int? {
        var lo = 0
        var hi = spans.lastIndex
        var found: Int? = null
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (spans[mid].start <= ms) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    companion object {
        val none = TrainingBounds(emptyList(), null, null)

        fun startOfDay(ms: Long): Long {
            val cal = Calendar.getInstance()
            cal.timeInMillis = ms
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }

        fun sameDay(a: Long, b: Long): Boolean = ymd(a) == ymd(b)

        fun ymd(ms: Long): String = stamp("yyyy-MM-dd", ms)
        fun hms(ms: Long): String = stamp("HH:mm:ss", ms)

        fun decode(raw: String?): List<Span> {
            if (raw.isNullOrBlank()) return emptyList()
            val out = ArrayList<Span>()
            raw.split(';').forEach { piece ->
                val bits = piece.split(',')
                if (bits.size == 2) {
                    val start = bits[0].toLongOrNull()
                    val end = bits[1].toLongOrNull()
                    if (start != null && end != null && end >= start) out += Span(start, end)
                }
            }
            return out
        }

        fun encode(spans: List<Span>): String? =
            if (spans.isEmpty()) null else spans.joinToString(";") { "${it.start},${it.end}" }

        private fun stamp(pattern: String, ms: Long): String =
            SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(ms))
    }
}

/** Прошлые тренировки в настройках телефона, не больше 1000, как `training.past`. */
class TrainingLog(
    private val read: () -> String?,
    private val write: (String?) -> Unit,
) {
    fun past(): List<TrainingBounds.Span> = TrainingBounds.decode(read())

    fun remember(span: TrainingBounds.Span) {
        if (span.end < span.start) return
        val sorted = (past().filter { it.start != span.start } + span).sortedBy { it.start }
        val kept = if (sorted.size > 1000) sorted.takeLast(1000) else sorted
        write(TrainingBounds.encode(kept))
    }

    /** Тренировки из чужой сессии: добавить те, что не пересекают свои; ту же — продлить. */
    fun merge(other: List<TrainingBounds.Span>, currentStart: Long?, currentEnd: Long?) {
        val list = past().toMutableList()
        val current = currentStart?.let { TrainingBounds.Span(it, currentEnd ?: Long.MAX_VALUE) }
        fun overlaps(t: TrainingBounds.Span, skip: Int = -1) =
            (list.filterIndexed { i, _ -> i != skip } + listOfNotNull(current)).any { it.end > it.start && it.start < t.end && t.start < it.end }
        other.sortedBy { it.start }.filter { it.end >= it.start && it.start != currentStart }.forEach { t ->
            val same = list.indexOfFirst { it.start == t.start }
            if (same >= 0) {
                if (t.end > list[same].end && !overlaps(t, same)) list[same] = t
            } else if (!overlaps(t)) list += t
        }
        list.sortBy { it.start }
        write(TrainingBounds.encode(list.takeLast(1000)))
    }

    /** Убрать записанную тренировку с этим началом: она снова идёт. */
    fun drop(start: Long) {
        val left = past().filter { it.start != start }
        write(TrainingBounds.encode(left))
    }

    /** Новая тренировка. Прошлая, если была, закрывается `now` либо своим концом. */
    fun begin(now: Long, currentStart: Long?, currentEnd: Long?): Long {
        if (currentStart != null) remember(TrainingBounds.Span(currentStart, maxOf(currentEnd ?: now, currentStart)))
        return now
    }

    /** Конец идущей тренировки. Повторный вызов и отсутствие начала ничего не пишут. Часы назад — конец не раньше начала. */
    fun finish(now: Long, currentStart: Long?, alreadyEnded: Boolean): Long? {
        if (currentStart == null || alreadyEnded) return null
        val end = maxOf(now, currentStart)
        remember(TrainingBounds.Span(currentStart, end))
        return end
    }

    fun bounds(currentStart: Long?, currentEnd: Long?): TrainingBounds =
        TrainingBounds(past(), currentStart, currentEnd)
}
