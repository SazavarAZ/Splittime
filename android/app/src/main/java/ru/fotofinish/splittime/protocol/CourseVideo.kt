package ru.fotofinish.splittime.protocol

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.util.Locale

/** Ролик трассы, как `CourseClip` на iPhone: файл, время первого кадра по часам телефона, длительность. */
data class CourseClip(
    val file: String,
    val start: Long,
    val duration: Double,
    val bib: Int? = null,
    /** Старт спортсмена, известный в момент съёмки (если результат ещё не пришёл). */
    val runStart: Long? = null,
) {
    val end: Long get() = start + (duration * 1000).toLong()

    companion object {
        fun encode(clips: List<CourseClip>): String = Gson().toJson(clips)

        fun decode(text: String): List<CourseClip> = runCatching {
            JsonParser.parseString(text).asJsonArray.map { item ->
                val row = item.asJsonObject
                CourseClip(
                    file = row.get("file").asString,
                    start = row.get("start").asLong,
                    duration = row.get("duration").asDouble,
                    bib = row.get("bib")?.takeIf { !it.isJsonNull }?.asInt,
                    runStart = row.get("runStart")?.takeIf { !it.isJsonNull }?.asLong,
                )
            }
        }.getOrDefault(emptyList())
    }
}

/** Привязка ролика к результату: тот же номер, заезд пересекается с роликом по времени (`CourseClipMatch`). */
object CourseClipMatch {
    private const val SLACK_MS = 5_000L

    /** Насколько старт при съёмке может отличаться от старта по результату (часы телефона и датчика). */
    private const val START_TOLERANCE_MS = 1_500L

    /** Заезд результата: [финиш − время, финиш]. */
    fun run(row: ProtocolEntry): Pair<Long, Long>? {
        val seconds = row.seconds ?: return null
        if (seconds <= 0) return null
        return row.at - (seconds * 1000).toLong() to row.at
    }

    /**
     * Один результат на ролик. С номером — заезд этого номера с наибольшим пересечением. Без номера — только
     * однозначно: старт при съёмке совпал ровно с одним заездом, а если он не известен — пересёкся ровно один.
     */
    fun result(clip: CourseClip, items: List<ProtocolEntry>): ProtocolEntry? {
        val found = items.mapNotNull { row ->
            if (clip.bib != null && row.bib != clip.bib) return@mapNotNull null
            if (row.at < clip.start - SLACK_MS) return@mapNotNull null
            val (from, to) = run(row) ?: return@mapNotNull null
            val overlap = minOf(to, clip.end + SLACK_MS) - maxOf(from, clip.start - SLACK_MS)
            if (overlap > 0) Triple(row, overlap, from) else null
        }
        if (clip.bib != null) return found.maxByOrNull { it.second }?.first
        val near = clip.runStart?.let { start -> found.filter { kotlin.math.abs(it.third - start) <= START_TOLERANCE_MS } } ?: found
        return near.singleOrNull()?.first
    }

    /** Момент старта для отсчёта времени на видео. */
    fun runStart(clip: CourseClip, row: ProtocolEntry?): Long? = row?.let { run(it)?.first } ?: clip.runStart

    /** Ролики этого результата: те, для которых именно он — результат ролика. */
    fun clips(row: ProtocolEntry, clips: List<CourseClip>, items: List<ProtocolEntry>): List<CourseClip> {
        val (from, to) = run(row) ?: return emptyList()
        return clips.filter { clip ->
            (clip.bib == null || clip.bib == row.bib) && clip.end > from - SLACK_MS && clip.start < to + SLACK_MS &&
                result(clip, items)?.id == row.id
        }
    }
}

/** Надпись поверх кадра в момент `wall` (по часам телефона). */
data class CourseOverlay(
    val title: String,
    val clock: String,
    val finished: Boolean,
    val detail: String? = null,
    val result: String? = null,
) {
    companion object {
        fun make(clip: CourseClip, row: ProtocolEntry?, runStart: Long?, wall: Long, name: String? = null): CourseOverlay {
            val title = ProtocolMenu.athleteLabel(clip.bib ?: row?.bib, row?.athleteName ?: name)
            if (runStart == null) {
                return CourseOverlay(title, FinishVideo.clockTime(wall), false, "старт не известен — время суток")
            }
            val e = (wall - runStart) / 1000.0
            if (e < 0) return CourseOverlay(title, "старт через " + "%.1f".format(Locale.ROOT, -e), false)
            val total = row?.seconds
            if (total != null && e >= total) {
                return CourseOverlay(title, TimeFormat.format(total), true, splits(row, total), TimeFormat.format(total))
            }
            return CourseOverlay(title, running(e), false, splits(row, e))
        }

        /** «12.34», после минуты — «1:02.34». */
        fun running(seconds: Double): String =
            if (seconds >= 60) TimeFormat.format(seconds) else "%.2f".format(Locale.ROOT, maxOf(0.0, seconds))

        /** Отсечки, уже пройденные к моменту `e`. */
        private fun splits(row: ProtocolEntry?, e: Double): String? = row?.splits.orEmpty()
            .mapIndexedNotNull { i, t -> if (t <= e + 0.0001) "t${i + 1} " + TimeFormat.format(t) else null }
            .joinToString(" · ").ifEmpty { null }

        /** Время на ролике финиша: до финиша идёт, с финиша стоит итог. */
        fun finish(total: Double?, finishAt: Long, wall: Long): CourseOverlay {
            val (clock, done) = FinishVideo.overlay(total, finishAt, wall)
            return CourseOverlay("", clock, done)
        }

        /** Что сейчас поверх камеры финиша: 4 секунды — последний итог, иначе время едущего. */
        fun live(now: Long, course: List<Starter>, last: ProtocolEntry?, nameOf: (Int) -> String?): CourseOverlay? {
            val seconds = last?.seconds
            if (last != null && seconds != null && now - last.at in 0 until 4_000) {
                return CourseOverlay(ProtocolMenu.athleteLabel(last.bib, last.athleteName), TimeFormat.format(seconds), true)
            }
            val rider = course.firstOrNull() ?: return null
            return CourseOverlay(ProtocolMenu.athleteLabel(rider.bib, nameOf(rider.bib)), running((now - (rider.crossedAt ?: rider.armedAt)) / 1000.0), false)
        }
    }
}

/** Пара роликов одного спортсмена: лучшая попытка и самая свежая из остальных (`CourseVideosView.athletePairs`). */
data class ClipPair(val bib: Int, val a: CourseClip, val b: CourseClip, val detail: String) {
    companion object {
        fun of(clips: List<CourseClip>, items: List<ProtocolEntry>, bounds: TrainingBounds): List<ClipPair> =
            clips.filter { it.bib != null }.groupBy { it.bib!! }.mapNotNull { (bib, all) ->
                // Только одна тренировка и один вид гонки: другой день или склон не сравниваются.
                val sorted = all.groupBy { bounds.key(it.start) to CourseClipMatch.result(it, items)?.mode.orEmpty() }.values
                    .filter { it.size >= 2 }.maxByOrNull { group -> group.maxOf { it.start } }?.sortedBy { it.start } ?: return@mapNotNull null
                fun time(clip: CourseClip) = CourseClipMatch.result(clip, items)?.seconds
                fun label(clip: CourseClip) = time(clip)?.let { TrainingSummaryPage.ruSeconds(it) } ?: ClipCard.clock(clip.start)
                val best = sorted.filter { time(it) != null }.minByOrNull { time(it)!! } ?: sorted[sorted.size - 2]
                val other = sorted.last { it.file != best.file }
                ClipPair(bib, best, other, "A — лучшая ${label(best)} · B — ${label(other)} · роликов ${sorted.size}")
            }.sortedBy { it.bib }
    }
}
