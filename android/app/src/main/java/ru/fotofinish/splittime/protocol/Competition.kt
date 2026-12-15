package ru.fotofinish.splittime.protocol

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Время FIS: до сотых без округления вверх (31.479 → 31.47). Как iOS `FIS`. */
object FisTime {
    const val SLACK_CS = 0.00001

    fun hundredths(seconds: Double): Double {
        val safe = if (seconds.isFinite()) seconds else 0.0
        return kotlin.math.floor(safe * 100 + SLACK_CS) / 100.0
    }

    fun format(seconds: Double): String {
        val safe = if (seconds.isFinite()) seconds.coerceIn(0.0, TimeFormat.MAX_SECONDS) else 0.0
        val cs = kotlin.math.floor(safe * 100 + SLACK_CS).toInt()
        val minutes = cs / 6000
        val rest = cs % 6000
        val sec = "%d.%02d".format(rest / 100, rest % 100)
        return if (minutes > 0) "$minutes:" + (if (rest < 1000) "0" else "") + sec else sec
    }
}

data class Competition(
    val id: String,
    val name: String,
    val attempts: Int,
    val reverseTop: Int,
    val startList: List<Int>,
    val dnfContinue: Boolean = false,
    val run: Int = 1,
    val ended: Boolean = false,
    val ranksByBest: Boolean = attempts == 1,
    val joined: Map<Int, Int> = emptyMap(),
    val group: String? = null,
    /** Интервал старта, секунды. null или 0 — без отсчёта на телефоне. */
    val interval: Int? = null,
    /** null — слалом по времени. «parallel» и «cross» — сетка на вылет. */
    val format: String? = null,
) {
    val knockout: KnockoutFormat? get() = KnockoutFormat.of(format)

    /** «Слалом / гигант (время)» или формат сетки. */
    val formatTitle: String get() = knockout?.title ?: "Слалом / гигант"

    val rankingTitle: String
        get() = when {
            attempts == 1 -> "одна попытка"
            ranksByBest && attempts == 2 -> "по лучшей из двух попыток"
            ranksByBest -> "по лучшей из трёх попыток"
            attempts == 2 -> "по сумме двух попыток"
            else -> "по сумме двух лучших из трёх"
        }

    /**
     * Новый старт-лист. В первой попытке меняется порядок.
     * Со второй новые номера помечаются как присоединившиеся к текущей попытке и стартуют в конце.
     */
    fun withStartList(bibs: List<Int>): Competition {
        val added = bibs.filter { it !in startList }
        val next = joined.toMutableMap()
        if (run > 1) added.forEach { next[it] = run }
        return copy(startList = bibs, joined = next)
    }
}

data class Standing(
    val bib: Int,
    val group: String,
    val place: Int?,
    val runs: List<ProtocolEntry?>,
    val total: Double?,
)

/**
 * Порядок старта и места. Как iOS `CompetitionRules`: следующие попытки — по сумме предыдущих,
 * первые `reverseTop` в обратном порядке, равное время последнего тоже входит в обратную группу.
 */
object CompetitionRules {
    fun result(results: List<ProtocolEntry>, bib: Int, run: Int, competitionId: String): ProtocolEntry? =
        results.lastOrNull { it.bib == bib && it.run == run && it.competitionId == competitionId }

    fun sum(results: List<ProtocolEntry>, bib: Int, upTo: Int, competitionId: String): Double? {
        var total = 0.0
        for (run in 1..maxOf(1, upTo)) {
            val row = result(results, bib, run, competitionId) ?: return null
            val seconds = if (row.countsOnBoard()) row.seconds else null
            if (seconds == null) return null
            total += FisTime.hundredths(seconds)
        }
        return total
    }

    fun order(c: Competition, results: List<ProtocolEntry>, run: Int): List<Int> {
        if (run <= 1) return c.startList
        val late = c.startList.filter { c.joined[it] == run }
        val timed = c.startList.mapNotNull { bib ->
            sum(results, bib, run - 1, c.id)?.let { bib to it }
        }.sortedWith(compareBy<Pair<Int, Double>> { it.second }.thenBy { it.first })
        var n = minOf(maxOf(0, c.reverseTop), timed.size)
        while (n > 0 && n < timed.size && abs(timed[n].second - timed[n - 1].second) < 0.0005) n += 1
        val ranked = timed.map { it.first }
        val out = ArrayList<Int>()
        out += ranked.take(n).asReversed()
        out += ranked.drop(n)
        if (c.dnfContinue) {
            val dropped = c.startList.filter { bib ->
                if (bib in out) return@filter false
                val row = result(results, bib, run - 1, c.id) ?: return@filter false
                row.display.uppercase() == "DNF" || row.display.uppercase() == "DSQ"
            }
            out += dropped
        }
        out += late.filter { it !in out }
        return out
    }

    fun waiting(c: Competition, results: List<ProtocolEntry>, onCourse: List<Int>): List<Int> =
        order(c, results, c.run).filter { bib ->
            result(results, bib, c.run, c.id) == null && bib !in onCourse
        }

    fun total(c: Competition, runs: List<ProtocolEntry?>): Double? {
        val times = runs.mapNotNull { row -> row?.takeIf { it.countsOnBoard() }?.seconds }.map { FisTime.hundredths(it) }
        if (c.ranksByBest) return times.minOrNull()
        val need = minOf(2, c.attempts)
        if (times.size < need) return null
        return times.sorted().take(need).sum()
    }

    fun standings(c: Competition, results: List<ProtocolEntry>, groupOf: (Int) -> String?): List<Standing> {
        val mine = results.filter { it.competitionId == c.id }
        val bibs = c.startList.toMutableList()
        mine.sortedBy { it.at }.forEach { row ->
            val bib = row.bib ?: return@forEach
            if (bib !in bibs) bibs += bib
        }
        val rows = bibs.mapIndexed { index, bib ->
            val runs = (1..maxOf(1, c.attempts)).map { result(mine, bib, it, c.id) }
            val group = c.group ?: groupOf(bib).orEmpty()
            Quint(bib, group, runs, total(c, runs), index)
        }
        val groups = c.group?.let { listOf(it) } ?: rows.map { it.group }.distinct().sortedBy { if (it.isEmpty()) "я" else it }
        val out = ArrayList<Standing>()
        for (group in groups) {
            val members = rows.filter { it.group == group }.sortedWith { a, b ->
                when {
                    a.total != null && b.total != null -> {
                        if (abs(a.total - b.total) > 0.0005) a.total.compareTo(b.total) else a.index - b.index
                    }
                    a.total != null -> -1
                    b.total != null -> 1
                    else -> a.index - b.index
                }
            }
            var place = 0
            var count = 0
            var prev: Double? = null
            for (member in members) {
                val shown = member.total?.let { time ->
                    count += 1
                    if (prev == null || abs(prev!! - time) > 0.0005) place = count
                    prev = time
                    place
                }
                out += Standing(member.bib, group, shown, member.runs, member.total)
            }
        }
        return out
    }

    /** Посев в сетку: все с итогом квалификации по итогу, без деления на группы. */
    fun qualification(c: Competition, results: List<ProtocolEntry>, groupOf: (Int) -> String?): List<Int> =
        standings(c, results, groupOf).filter { it.total != null }
            .sortedWith { a, b -> if (abs(a.total!! - b.total!!) > 0.0005) a.total.compareTo(b.total) else 0 }
            .map { it.bib }

    /** Посев без соревнования: лучшее время каждого по виду последнего результата, без демо при настоящих. */
    fun seeds(board: List<ProtocolEntry>): List<Int> {
        val real = if (board.any { !it.demo }) board.filter { !it.demo } else board
        val mode = real.maxByOrNull { it.at }?.mode ?: return emptyList()
        return real.filter { it.mode == mode && it.countsOnBoard() && it.bib != null && it.bib != Cmd.TRIAL_BIB }
            .groupBy { it.bib!! }
            .entries
            .sortedBy { (_, rows) -> rows.minOf { it.seconds!! } }
            .map { it.key }
    }

    private data class Quint(
        val bib: Int,
        val group: String,
        val runs: List<ProtocolEntry?>,
        val total: Double?,
        val index: Int,
    )
}

/** Текст протокола федерации с колонками фиксированной ширины. Как iOS `FederationProtocol.text`. */
object FederationProtocol {
    data class Line(
        val place: Int?,
        val bib: Int?,
        val name: String,
        val year: String,
        val rank: String,
        val club: String,
        val result: String,
        val gap: String,
    )

    fun lines(items: List<ProtocolEntry>, athlete: (Int) -> Athlete?): List<Line> {
        val best = LinkedHashMap<Int, ProtocolEntry>()
        val noTime = LinkedHashMap<Int, ProtocolEntry>()
        for (row in items) {
            val bib = row.bib ?: continue
            val seconds = row.seconds
            if (seconds != null) {
                val had = best[bib]?.seconds
                if (had == null || seconds < had) best[bib] = row
            } else if (bib !in noTime) {
                noTime[bib] = row
            }
        }
        val ranked = best.values.sortedWith(compareBy<ProtocolEntry> { it.seconds ?: 0.0 }.thenBy { it.bib ?: 0 })
        val lead = ranked.firstOrNull()?.seconds
        fun line(row: ProtocolEntry, place: Int?): Line {
            val who = row.bib?.let(athlete)
            val gap = if (row.seconds != null && lead != null && row.seconds - lead > 0.0005) {
                "+" + TimeFormat.format(row.seconds - lead)
            } else ""
            return Line(
                place, row.bib, who?.name ?: "",
                who?.birthYear?.takeIf { it > 0 }?.toString().orEmpty(),
                who?.rank.orEmpty(), who?.club.orEmpty(),
                row.seconds?.let { TimeFormat.format(it) } ?: row.display, gap,
            )
        }
        val out = ArrayList<Line>()
        var place = 0
        var prev: Double? = null
        ranked.forEachIndexed { index, row ->
            if (prev == null || abs((row.seconds ?: 0.0) - prev!!) > 0.0005) place = index + 1
            prev = row.seconds
            out += line(row, place)
        }
        noTime.values.sortedBy { it.bib ?: 0 }.forEach { row ->
            if (row.bib !in best) out += line(row, null)
        }
        return out
    }

    fun text(items: List<ProtocolEntry>, title: String, at: Long, athlete: (Int) -> Athlete?, zone: ZoneId = ZoneId.systemDefault()): String {
        val date = DATE.format(Instant.ofEpochMilli(at).atZone(zone))
        val out = ArrayList<String>()
        out += title
        out += "Протокол результатов · $date"
        out += ""
        out += pad("Место", 6) + pad("Ст.№", 6) + pad("Фамилия Имя", 28) + pad("Год", 6) + pad("Разряд", 8) +
            pad("Клуб", 28) + pad("Результат", 11, right = true) + pad("Отстав.", 10, right = true)
        out += "-".repeat(103)
        lines(items, athlete).forEach { line ->
            out += pad(line.place?.toString().orEmpty(), 6) +
                pad(line.bib?.let { "%03d".format(it) }.orEmpty(), 6) +
                pad(line.name, 28) + pad(line.year, 6) + pad(line.rank, 8) + pad(line.club, 28) +
                pad(line.result, 11, right = true) + pad(line.gap, 10, right = true)
        }
        return out.joinToString("\r\n") + "\r\n"
    }

    private fun pad(value: String, width: Int, right: Boolean = false): String {
        val text = if (value.length > width) value.substring(0, width) else value
        val fill = " ".repeat(maxOf(0, width - text.length))
        return if (right) fill + text else text + fill
    }

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru"))
}
