package ru.fotofinish.splittime.protocol

import com.google.gson.JsonParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «Удалить этот протокол»: текущая тренировка выбранного вида целиком,
 * а не только день, который сейчас на экране.
 */
object ProtocolCut {
    fun rows(
        current: Boolean,
        trainingStart: Long?,
        trainingEnd: Long?,
        shown: List<ProtocolEntry>,
        all: List<ProtocolEntry>,
        mode: String?,
    ): List<ProtocolEntry> {
        if (!current || trainingStart == null) return shown
        val kinds = shown.map { it.demo }.toSet()
        val service = mode == null && shown.none { it.mode in ShownProtocol.SERVICE }
        return all.filter { row ->
            inTraining(row.at, trainingStart, trainingEnd) &&
                (mode == null || row.mode == mode) &&
                (kinds.isEmpty() || row.demo in kinds) &&
                !(service && row.mode in ShownProtocol.SERVICE)
        }
    }

    fun note(current: Boolean, going: Boolean, deletable: List<ProtocolEntry>, shown: List<ProtocolEntry>): String {
        if (!current || deletable.size <= shown.size) return ""
        val days = deletable.map { TrainingBounds.startOfDay(it.at) }.toSet().size
        val first = deletable.minOfOrNull { it.at } ?: return ""
        val fmt = SimpleDateFormat("d MMMM", Locale("ru"))
        val word = when {
            days % 10 == 1 && days % 100 != 11 -> "день"
            days % 10 in 2..4 && days % 100 !in 12..14 -> "дня"
            else -> "дней"
        }
        val verb = if (going) "идёт" else "шла"
        return "Тренировка $verb с ${fmt.format(Date(first))} — удалятся результаты за все её дни ($days $word), не только показанный. "
    }

    private fun inTraining(at: Long, start: Long, end: Long?): Boolean {
        if (at < start) return false
        if (end != null && at > end) return false
        return true
    }
}

/** Герой полноэкранного табло — последний результат, с местом и отставанием. */
object BoardFace {
    data class Place(val place: Int, val field: Int, val gap: Double?)

    fun latest(rows: List<ProtocolEntry>): ProtocolEntry? = rows.maxByOrNull { it.at }

    fun list(rows: List<ProtocolEntry>): List<ProtocolEntry> {
        val pool = rows.filter { it.bib != Cmd.TRIAL_BIB }
        val timed = pool.filter { it.countsOnBoard() && it.seconds != null }.sortedBy { it.seconds }
        val rest = pool.filter { it.seconds == null || !it.countsOnBoard() }
        return timed + rest
    }

    fun place(row: ProtocolEntry, pool: List<ProtocolEntry>): Place? {
        val time = row.seconds ?: return null
        if (!row.countsOnBoard()) return null
        val best = HashMap<Int, Double>()
        val anonymous = ArrayList<Double>()
        for (item in pool) {
            if (item.id == row.id || item.mode != row.mode || item.demo != row.demo) continue
            if (!item.countsOnBoard()) continue
            val seconds = item.seconds ?: continue
            val bib = item.bib
            if (bib == null) anonymous += seconds
            else if (bib != row.bib) best[bib] = minOf(best[bib] ?: Double.POSITIVE_INFINITY, seconds)
        }
        val others = best.values + anonymous
        val place = others.count { it < time - 0.0005 } + 1
        val same = pool.filter { it.mode == row.mode && it.demo == row.demo && it.countsOnBoard() && it.seconds != null }
        val field = same.mapNotNull { it.bib }.toSet().size + same.count { it.bib == null }
        val gap = others.minOrNull()?.let { lead -> if (time - lead > 0.0005) time - lead else null }
        return Place(place, maxOf(field, place), gap)
    }

    fun placeLine(place: Place): String =
        if (place.place == 1) "1-е место" else "${place.place}-е место из ${place.field}"

    fun gapLine(gap: Double): String = TimeFormat.formatGap(gap) + " к лучшему"

    /** Имя со строки результата. Живая карточка — только если в строке имени не было. */
    fun label(row: ProtocolEntry, live: String? = null, missingBib: String = "—"): String {
        val name = row.athleteName?.takeIf { it.isNotBlank() } ?: live?.takeIf { it.isNotBlank() }
        val number = row.bib?.let { "№ ${Cmd.pad(it, 3)}" }
        return when {
            number != null && name != null -> "$number · $name"
            number != null -> number
            else -> missingBib
        }
    }

    /** Отставание от самого быстрого финиша того же вида, включая более раннюю попытку этого номера. */
    fun leadGap(row: ProtocolEntry, pool: List<ProtocolEntry>): Double? {
        if (!row.countsOnBoard()) return null
        val time = row.seconds ?: return null
        val best = pool.filter { it.mode == row.mode && it.demo == row.demo && it.countsOnBoard() }
            .mapNotNull { it.seconds }
            .minOrNull() ?: return null
        return time - best
    }

    /** «Лидер: …», когда этот финиш не лучший. Имя — с той строки, где это лучшее время. */
    fun leaderLine(row: ProtocolEntry, pool: List<ProtocolEntry>): String? {
        if (!row.countsOnBoard() || row.seconds == null) return null
        val same = pool.filter { it.mode == row.mode && it.demo == row.demo && it.countsOnBoard() && it.seconds != null }
        val best = same.minOfOrNull { it.seconds!! } ?: return null
        if (row.seconds - best < 0.0005) return null
        val who = same.filter { kotlin.math.abs(it.seconds!! - best) < 0.0005 }.maxByOrNull { it.at } ?: return null
        return "Лидер: ${TimeFormat.format(best)} — ${label(who, missingBib = "Без номера")}"
    }

    /** «Личный рекорд! −0.42» или «+0.40 к личному» относительно более ранних финишей этого номера. */
    fun personalLine(row: ProtocolEntry, pool: List<ProtocolEntry>): String? {
        val bib = row.bib ?: return null
        val time = row.seconds ?: return null
        if (!row.countsOnBoard()) return null
        val earlier = pool.filter { it.bib == bib && it.id != row.id && it.at < row.at && it.countsOnBoard() }
            .mapNotNull { it.seconds }
        val best = earlier.minOrNull() ?: return null
        if (time < best - 0.0005) {
            return "Личный рекорд! −" + "%.2f".format(java.util.Locale.US, best - time)
        }
        return TimeFormat.formatGap(time - best) + " к личному"
    }
}

/** Параллельный старт на общей трассе: номера дорожек без результата, а не пустой список. */
object SharedCourse {
    fun snapshot(
        variant: RaceVariant,
        course: List<Starter>,
        lanes: List<ParallelHeat.Lane>,
        startedAt: Long,
    ): List<Starter> {
        if (variant != RaceVariant.PARALLEL || course.isNotEmpty()) return course
        return lanes.filter { it.resultId == null && it.bib > 0 }.map { Starter(it.bib, startedAt) }
    }
}

/** Низкий заряд датчика, к которому подключён мост. Порог как у iPhone: 3,45 В. */
object SensorCharge {
    const val LOW = 3.45

    fun warning(volts: Double?, role: String?): String? {
        if (volts == null || volts >= LOW) return null
        val who = role?.takeIf { it.isNotBlank() } ?: "подключённый"
        return "Датчик ($who): ${"%.2f".format(java.util.Locale.US, volts)} В — пора заряжать"
    }
}

/** Живой финиш чужой сессии: результаты, кто на трассе, место. */
object CoachLive {
    data class Rider(val bib: Int, val startedAt: Long, val crossedAt: Long?)
    data class Finish(
        val id: String,
        val bib: Int?,
        val text: String,
        val seconds: Double?,
        val at: Long,
        val mode: String,
        val demo: Boolean,
    )
    data class Session(
        val title: String,
        val coach: String,
        val competition: String?,
        val course: List<Rider>,
        val results: List<Finish>,
    )

    fun parse(json: String): Session? {
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return null
        val title = root.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty().ifBlank { "Тренировка" }
        val coach = root.get("coach")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val competition = root.get("competition")?.takeIf { !it.isJsonNull }?.asString
        val course = root.getAsJsonArray("onCourse")?.mapNotNull { item ->
            val row = item.asJsonObject
            val bib = row.get("bib")?.takeIf { !it.isJsonNull }?.asInt ?: return@mapNotNull null
            val started = row.get("startedAt")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
            val crossed = row.get("crossedAt")?.takeIf { !it.isJsonNull }?.asLong
            Rider(bib, started, crossed)
        }.orEmpty()
        val results = root.getAsJsonArray("results")?.mapNotNull { item ->
            val row = item.asJsonObject
            val text = row.get("text")?.asString.orEmpty()
            val bib = row.get("athlete")?.takeIf { !it.isJsonNull }?.asInt
            if (text.isBlank() && bib == null) return@mapNotNull null
            Finish(
                id = row.get("id")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                bib = bib,
                text = text,
                seconds = TimeFormat.seconds(text),
                at = row.get("date")?.takeIf { !it.isJsonNull }?.asLong ?: 0L,
                mode = row.get("mode")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                demo = row.get("demo")?.takeIf { !it.isJsonNull }?.asBoolean ?: false,
            )
        }.orEmpty().sortedByDescending { it.at }
        return Session(title, coach, competition, course, results)
    }

    fun entries(session: Session): List<ProtocolEntry> = session.results.mapIndexed { index, row ->
        ProtocolEntry(
            id = index.toLong() + 1,
            at = row.at,
            bib = row.bib,
            seconds = row.seconds,
            display = row.text.ifBlank { "—" },
            raw = row.text,
            manual = false,
            note = "",
            mode = row.mode,
            bridgeSeq = null,
            demo = row.demo,
            uuid = row.id.ifBlank { null },
        )
    }

    /** Место лучшей попытки номера в том же виде. Список на экране идёт по времени финиша. */
    fun place(row: Finish, all: List<Finish>): Int? {
        val seconds = row.seconds ?: return null
        val bib = row.bib ?: return null
        val best = HashMap<Int, Double>()
        for (item in all) {
            if (item.demo != row.demo || item.mode != row.mode) continue
            val time = item.seconds ?: continue
            val who = item.bib ?: continue
            best[who] = minOf(best[who] ?: Double.POSITIVE_INFINITY, time)
        }
        if (best[bib] != seconds) return null
        return best.values.count { it < seconds - 0.0005 } + 1
    }
}
