package ru.fotofinish.splittime.protocol

import kotlin.math.abs

/** Строки PDF-протокола по группам, как `ProtocolTable` на iPhone. Рисует их `ui/PdfReport`. */
class ReportTable(
    items: List<ProtocolEntry>,
    athlete: (Int) -> Athlete?,
    bySum: Boolean,
    val grouping: String = GROUP,
) {
    /** [place] null — без результата. */
    data class Row(
        val place: Int?,
        val bib: Int?,
        val name: String,
        val attempts: List<String>,
        val best: Double?,
        val sum: Double?,
        val gap: Double?,
    )

    data class Group(val title: String, val rows: List<Row>)

    val stats: TrainingBoard.Summary = TrainingBoard.of(items) { bib -> athlete(bib)?.name }

    /** Те же заезды, что в [stats]: без пробного номера, демо — только если настоящих нет. */
    val results: List<ProtocolEntry> = items.filter { it.bib != Cmd.TRIAL_BIB }
        .let { list -> if (list.any { !it.demo }) list.filter { !it.demo } else list }
        .sortedBy { it.at }

    private val byBib: Map<Int?, List<ProtocolEntry>> = results.groupBy { it.bib }
    private val savedNames: Map<Int?, String> = byBib.mapValues { (_, rows) -> rows.mapNotNull { it.athleteName?.ifBlank { null } }.lastOrNull().orEmpty() }

    val bySum: Boolean = bySum && stats.hasTwoRuns && grouping != RUN
    private val maxAttempts = (byBib.values.maxOfOrNull { it.size } ?: 0).coerceAtMost(8)
    val attemptColumns: Int = if (grouping == RUN) 1 else maxAttempts
    val groups: List<Group>

    init {
        fun name(bib: Int?): String {
            if (bib == null) return "без номера"
            val who = athlete(bib)
            return listOf(who?.name?.ifBlank { null } ?: savedNames[bib].orEmpty(), who?.rank.orEmpty(), who?.club.orEmpty())
                .filter { it.isNotBlank() }.joinToString(" · ")
        }

        /** Одинаковое время — одно место на всех: 1, 2, 2, 4. */
        fun places(keys: List<Double?>): List<Int?> {
            var count = 0
            var place = 0
            var previous: Double? = null
            return keys.map { key ->
                if (key == null) return@map null
                count += 1
                if (previous?.let { abs(it - key) > 0.0005 } != false) place = count
                previous = key
                place
            }
        }

        groups = if (grouping == RUN) {
            (0 until maxAttempts).mapNotNull { index ->
                val entries = byBib.filterKeys { it != null }.mapNotNull { (bib, rows) -> rows.getOrNull(index)?.let { bib to it } }
                    .sortedWith(compareBy({ TrainingBoard.countingSeconds(it.second) ?: Double.POSITIVE_INFINITY }, { it.first }))
                val times = entries.map { TrainingBoard.countingSeconds(it.second) }
                val leader = times.filterNotNull().minOrNull()
                val place = places(times)
                val rows = entries.mapIndexed { i, (bib, row) ->
                    Row(place[i], bib, name(bib), listOf(cell(row)), times[i], null, gap(times[i], leader))
                }
                if (rows.isEmpty()) null else Group("Попытка ${index + 1}", rows)
            }
        } else {
            val ranked = stats.ranked(this.bySum)
            fun year(bib: Int?) = bib?.let(athlete)?.birthYear ?: 0
            fun group(bib: Int?) = bib?.let(athlete)?.group.orEmpty()
            val sections: List<Pair<String, List<TrainingBoard.Person>>> = when (grouping) {
                AGE -> ranked.map { year(it.bib) }.distinct().sortedBy { if (it <= 0) Int.MAX_VALUE else it }
                    .map { y -> (if (y <= 0) "Год рождения не указан" else "$y г. р.") to ranked.filter { year(it.bib) == y } }
                BIB, ALL -> listOf("" to ranked)
                else -> ranked.map { group(it.bib) }.distinct().sortedWith(compareBy({ it.isEmpty() }, { it }))
                    .map { g -> g to ranked.filter { group(it.bib) == g } }
            }
            sections.map { (title, members) ->
                // Без номера — не спортсмен: без места и отставания.
                val keys = members.map { if (it.bib == null) null else if (this.bySum) it.twoRunSum else it.best }
                val leader = keys.filterNotNull().minOrNull()
                val place = places(keys)
                val rows = members.mapIndexed { i, person ->
                    Row(place[i], person.bib, name(person.bib), byBib[person.bib].orEmpty().take(8).map(::cell), person.best, person.twoRunSum, gap(keys[i], leader))
                }
                Group(title, if (grouping == BIB) rows.sortedBy { it.bib ?: Int.MAX_VALUE } else rows)
            }.filter { it.rows.isNotEmpty() }
        }
    }

    fun heading(group: Group): String = when {
        grouping != GROUP -> group.title
        group.title.isEmpty() -> "Без группы"
        else -> "Группа: ${group.title}"
    }

    private fun gap(key: Double?, leader: Double?): Double? = if (key == null || leader == null) null else key - leader

    private fun cell(row: ProtocolEntry): String =
        (TrainingBoard.countingSeconds(row)?.let { TimeFormat.format(it) } ?: row.display) + if (row.manual) "*" else ""

    companion object {
        const val GROUP = "По группам"
        const val AGE = "По возрасту"
        const val BIB = "По номерам"
        const val RUN = "По попыткам"
        const val ALL = "Все вместе"
        val groupings = listOf(GROUP, AGE, BIB, RUN)
    }
}
