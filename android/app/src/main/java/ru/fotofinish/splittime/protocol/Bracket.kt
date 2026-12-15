package ru.fotofinish.splittime.protocol

import kotlin.math.abs
import kotlin.math.min

/** Сетка на вылет, как iOS `Bracket` в FotoFinish/Bracket.swift. Команд датчику здесь нет. */
enum class KnockoutFormat(val title: String, val short: String, val code: String, val subtitle: String) {
    PARALLEL(
        "Параллель на вылет", "Параллель", "parallel",
        "Пары, два заезда со сменой трасс; проигравший первый стартует с отставанием (до 0,5 с)",
    ),
    SNOWBOARD_CROSS(
        "Сноуборд-кросс", "Кросс", "cross",
        "Заезды по четыре, двое лучших проходят дальше; места — по порядку финиша",
    ),
    ;

    companion object {
        val sizes = listOf(4, 8, 16, 32)

        fun of(code: String?): KnockoutFormat? = entries.firstOrNull { it.code == code }
    }
}

data class HeatEntry(
    val run1: Double? = null,
    val run1Status: String? = null,
    val run2: Double? = null,
    val run2Status: String? = null,
    val place: Int? = null,
    val status: String? = null,
    val time: Double? = null,
) {
    val hasRun1: Boolean get() = run1 != null || run1Status != null
    val hasRun2: Boolean get() = run2 != null || run2Status != null

    companion object {
        /** Поле заезда: время, либо «dnf» / «сход», «dsq», «dns». Пусто — заезда не было. */
        fun fromText(run1: String, run2: String): HeatEntry {
            val (time1, status1) = mark(run1)
            val (time2, status2) = mark(run2)
            return HeatEntry(run1 = time1, run1Status = status1, run2 = time2, run2Status = status2)
        }

        private fun mark(raw: String): Pair<Double?, String?> {
            val text = raw.trim()
            if (text.isEmpty()) return null to null
            return when (text.lowercase()) {
                "dnf", "сход" -> null to "DNF"
                "dsq" -> null to "DSQ"
                "dns" -> null to "DNS"
                else -> AthleteGoals.parse(text) to null
            }
        }
    }
}

class HeatOutcome {
    private val entries = HashMap<String, HeatEntry>()
    operator fun get(bib: Int): HeatEntry = entries[bib.toString()] ?: HeatEntry()
    operator fun set(bib: Int, value: HeatEntry) {
        entries[bib.toString()] = value
    }

    companion object {
        fun of(values: Map<Int, HeatEntry>) = HeatOutcome().apply { values.forEach { (bib, entry) -> this[bib] = entry } }
    }
}

data class Bracket(
    val format: KnockoutFormat,
    val size: Int,
    val seeds: List<Int>,
    val outcomes: MutableMap<String, HeatOutcome> = HashMap(),
) {
    val perHeat: Int get() = if (format == KnockoutFormat.PARALLEL) 2 else 4
    val advance: Int get() = if (format == KnockoutFormat.PARALLEL) 1 else 2

    fun seed(of: Int): Int? = seeds.indexOf(of).takeIf { it >= 0 }?.plus(1)

    fun firstRoundSeeds(): List<List<Int>> {
        if (format == KnockoutFormat.PARALLEL) {
            val order = order(size)
            return order.chunked(2)
        }
        val heats = size / 4
        return order(heats).map { seed ->
            listOf(seed, 2 * heats + 1 - seed, 2 * heats + seed, 4 * heats + 1 - seed)
        }
    }

    fun rounds(): List<Round> {
        fun slot(seed: Int): Slot = if (seed <= seeds.size) Slot.Bib(seeds[seed - 1]) else Slot.Bye
        var slots = firstRoundSeeds().map { heat -> heat.map(::slot) }
        val out = ArrayList<Round>()
        var round = 0
        var small: Heat? = null
        while (slots.isNotEmpty()) {
            val count = slots.size
            if (count == 1) {
                val finals = ArrayList<Heat>()
                finals += decide("F-big", "Большой финал", slots[0], big = true)
                small?.let { finals += it }
                out += Round("Финалы", finals)
                break
            }
            val title = roundTitle(count)
            val heats = slots.mapIndexed { index, heat ->
                decide("R$round-H$index", "$title · заезд ${index + 1}", heat)
            }
            out += Round(title, heats)
            if (count == 2) {
                val smallSlots = heats.flatMap { losers(it) }
                if (smallSlots.any { it != Slot.Bye }) {
                    small = decide("F-small", "Малый финал", smallSlots, small = true)
                }
            }
            slots = (0 until count step 2).map { winners(heats[it]) + winners(heats[it + 1]) }
            round += 1
        }
        return out
    }

    fun standings(): List<Standing> {
        val rounds = rounds()
        val out = ArrayList<Standing>()
        val placed = HashSet<Int>()
        fun add(bibs: List<Int>, stage: String, ranked: Boolean) {
            for (bib in bibs) {
                if (!placed.add(bib)) continue
                out += Standing(if (ranked) out.size + 1 else null, bib, stage)
            }
        }
        val finals = rounds.lastOrNull() ?: return emptyList()
        val big = finals.heats.firstOrNull { it.isBigFinal }
        val small = finals.heats.firstOrNull { it.isSmallFinal }
        if (big != null) add(big.ranking ?: big.bibs, "Большой финал", big.isDecided)
        if (small != null) add(small.ranking ?: small.bibs, "Малый финал", small.isDecided)
        for (round in rounds.dropLast(1).asReversed()) {
            val pool = ArrayList<Triple<Int, Int, Double?>>()
            val racing = ArrayList<Int>()
            for (heat in round.heats) {
                val ranking = heat.ranking
                if (ranking == null) {
                    racing += heat.bibs
                    continue
                }
                val through = eligible(heat, ranking).take(advance).toSet()
                ranking.forEachIndexed { index, bib ->
                    if (bib !in through) pool += Triple(bib, index, heat.totals[bib])
                }
            }
            val sorted = pool.sortedWith { left, right ->
                if (format == KnockoutFormat.PARALLEL) {
                    val byTime = compareTotals(left.third, right.third)
                    if (byTime != 0) return@sortedWith byTime
                } else if (left.second != right.second) {
                    return@sortedWith left.second - right.second
                }
                (seed(left.first) ?: 999) - (seed(right.first) ?: 999)
            }
            add(sorted.map { it.first }, round.title, racing.isEmpty())
            add(racing, round.title, false)
        }
        add(seeds.filter { it !in placed }, "", false)
        return out
    }

    val statusText: String
        get() {
            val rounds = rounds()
            val winner = rounds.lastOrNull()?.heats?.firstOrNull { it.isBigFinal }?.ranking?.firstOrNull()
            if (winner != null) return "победитель № " + winner.toString().padStart(3, '0')
            return rounds.firstOrNull { round -> round.heats.any { !it.isDecided } }?.title.orEmpty()
        }

    private fun eligible(heat: Heat, ranking: List<Int>): List<Int> {
        if (format != KnockoutFormat.SNOWBOARD_CROSS) return ranking
        val outcome = outcomes[heat.id] ?: HeatOutcome()
        return ranking.filter { outcome[it].status != "DSQ" && outcome[it].status != "DNS" }
    }

    private fun winners(heat: Heat): List<Slot> {
        val ranking = heat.ranking
        if (ranking != null) {
            val top = eligible(heat, ranking).take(advance).map { Slot.Bib(it) }
            return top + List(advance - top.size) { Slot.Bye }
        }
        val empty = heat.slots.all { it == Slot.Bye }
        return List(advance) { if (empty) Slot.Bye else Slot.Pending }
    }

    private fun losers(heat: Heat): List<Slot> {
        val count = perHeat - advance
        val ranking = heat.ranking
        if (ranking != null) {
            val rest = eligible(heat, ranking).drop(advance).take(count).map { Slot.Bib(it) }
            return rest + List(count - rest.size) { Slot.Bye }
        }
        val waiting = heat.slots.count { it != Slot.Bye } > advance
        return List(count) { if (waiting) Slot.Pending else Slot.Bye }
    }

    private fun decide(id: String, title: String, slots: List<Slot>, big: Boolean = false, small: Boolean = false): Heat {
        val outcome = outcomes[id] ?: HeatOutcome()
        val bibs = slots.mapNotNull { (it as? Slot.Bib)?.bib }
        val bySeed = bibs.sortedBy { seed(it) ?: 999 }
        fun make(
            ranking: List<Int>?,
            walkover: Boolean = false,
            totals: Map<Int, Double> = emptyMap(),
            penalties: Map<Int, Double> = emptyMap(),
        ) = Heat(id, title, slots, small, big, ranking, walkover, totals, penalties)
        if (slots.any { it == Slot.Pending }) return make(null)
        val needRace = if (big || small) bibs.size >= 2 else bibs.size > advance
        if (!needRace) return make(bySeed, walkover = bibs.isNotEmpty())
        if (format == KnockoutFormat.PARALLEL) {
            val pair = parallel(bySeed[0], bySeed[1], outcome) { seed(it) ?: 999 }
            return make(pair.ranking, totals = pair.totals, penalties = pair.penalties)
        }
        if (!bibs.all { outcome[it].place != null || outcome[it].status != null }) return make(null)
        val statusRank = mapOf("DNF" to 0, "DNS" to 1, "DSQ" to 2)
        val ranking = bibs.sortedWith { left, right ->
            val a = outcome[left]
            val b = outcome[right]
            val disqualified = (if (a.status == "DSQ") 1 else 0) - (if (b.status == "DSQ") 1 else 0)
            if (disqualified != 0) return@sortedWith disqualified
            val place = when {
                a.place != null && b.place != null && a.place != b.place -> a.place - b.place
                a.place != null && b.place == null -> -1
                a.place == null && b.place != null -> 1
                else -> 0
            }
            if (place != 0) return@sortedWith place
            val status = (statusRank[a.status] ?: 3) - (statusRank[b.status] ?: 3)
            if (status != 0) status else (seed(left) ?: 999) - (seed(right) ?: 999)
        }
        return make(ranking)
    }

    /** Заезд «как сейчас введено» — до сохранения. */
    fun preview(heatId: String, outcome: HeatOutcome): Heat? =
        copy(outcomes = HashMap(outcomes).apply { put(heatId, outcome) }).rounds().flatMap { it.heats }.firstOrNull { it.id == heatId }

    sealed class Slot {
        data class Bib(val bib: Int) : Slot()
        data object Bye : Slot()
        data object Pending : Slot()
    }

    data class Heat(
        val id: String,
        val title: String,
        val slots: List<Slot>,
        val isSmallFinal: Boolean,
        val isBigFinal: Boolean,
        val ranking: List<Int>?,
        val walkover: Boolean,
        val totals: Map<Int, Double>,
        val penalties: Map<Int, Double>,
    ) {
        val bibs: List<Int> get() = slots.mapNotNull { (it as? Slot.Bib)?.bib }
        val isDecided: Boolean get() = ranking != null
    }

    data class Round(val title: String, val heats: List<Heat>)
    data class Standing(val place: Int?, val bib: Int, val stage: String)

    data class ParallelResult(
        val ranking: List<Int>?,
        val totals: Map<Int, Double>,
        val penalties: Map<Int, Double>,
    )

    companion object {
        fun order(count: Int): List<Int> {
            var list = listOf(1)
            while (list.size < count) {
                val doubled = list.size * 2
                list = list.flatMap { listOf(it, doubled + 1 - it) }
            }
            return list
        }

        fun make(format: KnockoutFormat, seeds: List<Int>, size: Int) =
            Bracket(format, size, seeds.take(size))

        fun parallel(a: Int, b: Int, outcome: HeatOutcome, seed: (Int) -> Int): ParallelResult {
            val left = outcome[a]
            val right = outcome[b]
            val totals = HashMap<Int, Double>()
            if (left.run1 != null && left.run2 != null) totals[a] = left.run1 + left.run2
            if (right.run1 != null && right.run2 != null) totals[b] = right.run1 + right.run2
            val dnsA = left.run1Status == "DNS" || left.run2Status == "DNS"
            val dnsB = right.run1Status == "DNS" || right.run2Status == "DNS"
            if (dnsA != dnsB && (left.hasRun1 || dnsA) && (right.hasRun1 || dnsB)) {
                return ParallelResult(if (dnsA) listOf(b, a) else listOf(a, b), totals, emptyMap())
            }
            if (!left.hasRun1 || !right.hasRun1) return ParallelResult(null, totals, emptyMap())
            val pen = hashMapOf(a to 0.0, b to 0.0)
            when {
                left.run1 != null && right.run1 != null -> {
                    if (left.run1 < right.run1) pen[b] = min(0.5, right.run1 - left.run1)
                    else if (right.run1 < left.run1) pen[a] = min(0.5, left.run1 - right.run1)
                }
                left.run1 != null -> pen[b] = 0.5
                right.run1 != null -> pen[a] = 0.5
            }
            if (!left.hasRun2 || !right.hasRun2) return ParallelResult(null, totals, pen)
            val winner = when {
                left.run2 != null && right.run2 != null -> {
                    val totalA = left.run2 + pen.getValue(a)
                    val totalB = right.run2 + pen.getValue(b)
                    when {
                        abs(totalA - totalB) > 0.0005 -> if (totalA < totalB) a else b
                        abs(left.run2 - right.run2) > 0.0005 -> if (left.run2 < right.run2) a else b
                        else -> if (seed(a) < seed(b)) a else b
                    }
                }
                left.run2 != null -> a
                right.run2 != null -> b
                abs(pen.getValue(a) - pen.getValue(b)) > 0.0005 -> if (pen.getValue(a) < pen.getValue(b)) a else b
                else -> if (seed(a) < seed(b)) a else b
            }
            return ParallelResult(if (winner == a) listOf(a, b) else listOf(b, a), totals, pen)
        }

        fun roundTitle(heats: Int): String = when (heats) {
            1 -> "Финал"
            2 -> "1/2 финала"
            else -> "1/$heats финала"
        }

        private fun compareTotals(left: Double?, right: Double?): Int = when {
            left != null && right != null && abs(left - right) > 0.0005 -> if (left < right) -1 else 1
            left != null && right == null -> -1
            left == null && right != null -> 1
            else -> 0
        }
    }
}

/** Итог спортсмена в заезде: «31.20 / 30.98», «2-е», «DNF». */
object HeatText {
    fun result(entry: HeatEntry, format: KnockoutFormat): String {
        if (format == KnockoutFormat.PARALLEL) {
            return listOfNotNull(
                entry.run1Status ?: entry.run1?.let(TimeFormat::format),
                entry.run2Status ?: entry.run2?.let(TimeFormat::format),
            ).joinToString(" / ")
        }
        return entry.status ?: entry.place?.let { "$it-е" }.orEmpty()
    }
}
