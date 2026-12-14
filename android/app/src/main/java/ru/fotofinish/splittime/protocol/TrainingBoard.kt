package ru.fotofinish.splittime.protocol

import kotlin.math.sqrt

/**
 * Сводка «Статистики», как `TrainingStats` на iPhone: попытки, DNF, среднее,
 * медиана, разброс и рейтинг спортсменов.
 */
object TrainingBoard {
    data class Person(
        val bib: Int?,
        val name: String?,
        val times: List<Double>,
        val dnf: Int,
        val dsq: Int,
    ) {
        val attempts: Int get() = times.size + dnf + dsq
        val best: Double? get() = times.minOrNull()
        val average: Double? get() = if (times.isEmpty()) null else times.sum() / times.size
        val twoRunSum: Double?
            get() {
                val bestTwo = times.sorted().take(2)
                return if (bestTwo.size == 2) bestTwo.sum() else null
            }
        val spread: Double?
            get() {
                val avg = average ?: return null
                if (times.size < 2) return null
                val variance = times.sumOf { (it - avg) * (it - avg) } / (times.size - 1)
                return sqrt(variance)
            }
        val trend: Double?
            get() = if (times.size < 2) null else times.last() - times.first()
    }

    data class Summary(
        val attempts: Int,
        val athleteCount: Int,
        val dnf: Int,
        val bestSeconds: Double?,
        val bestBib: Int?,
        val average: Double?,
        val median: Double?,
        val spread: Double?,
        val times: List<Double>,
        val people: List<Person>,
    ) {
        val hasTwoRuns: Boolean get() = people.any { it.twoRunSum != null }

        fun ranked(bySum: Boolean): List<Person> {
            val key: (Person) -> Double = { person ->
                if (bySum) person.twoRunSum ?: Double.POSITIVE_INFINITY else person.best ?: Double.POSITIVE_INFINITY
            }
            return people.sortedWith(compareBy<Person> { if (it.bib == null) 1 else 0 }.thenBy(key).thenBy { it.bib ?: 9999 })
        }
    }

    /** DSQ, DNF и DNS не остаются временем, даже если в строке ещё лежит число секунд. */
    fun countingSeconds(row: ProtocolEntry): Double? {
        val mark = row.display.uppercase()
        if (mark == "DSQ" || mark == "DNF" || mark == "DNS") return null
        return row.seconds
    }

    fun of(items: List<ProtocolEntry>, nameOf: (Int) -> String? = { null }): Summary {
        val withoutTrial = items.filter { it.bib != Cmd.TRIAL_BIB }
        val pool = if (withoutTrial.any { !it.demo }) withoutTrial.filter { !it.demo } else withoutTrial
        val chrono = pool.sortedBy { it.at }
        val order = ArrayList<Int?>()
        val times = HashMap<Int?, ArrayList<Double>>()
        val dnf = HashMap<Int?, Int>()
        val dsq = HashMap<Int?, Int>()
        for (row in chrono) {
            if (row.bib !in order) order.add(row.bib)
            val mark = row.display.uppercase()
            when {
                mark == "DSQ" -> dsq[row.bib] = (dsq[row.bib] ?: 0) + 1
                mark == "DNF" -> dnf[row.bib] = (dnf[row.bib] ?: 0) + 1
                mark == "DNS" -> Unit
                row.seconds != null -> times.getOrPut(row.bib) { ArrayList() }.add(row.seconds)
            }
        }
        val people = order.map { bib ->
            Person(
                bib = bib,
                name = bib?.let(nameOf),
                times = times[bib].orEmpty(),
                dnf = dnf[bib] ?: 0,
                dsq = dsq[bib] ?: 0,
            )
        }
        val allTimes = chrono.mapNotNull { countingSeconds(it) }
        val best = chrono.filter { countingSeconds(it) != null }.minByOrNull { it.seconds!! }
        val sorted = allTimes.sorted()
        val median = when {
            sorted.isEmpty() -> null
            sorted.size % 2 == 1 -> sorted[sorted.size / 2]
            else -> (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
        }
        val average = if (allTimes.isEmpty()) null else allTimes.sum() / allTimes.size
        val spread = if (allTimes.size < 2 || average == null) {
            null
        } else {
            sqrt(allTimes.sumOf { (it - average) * (it - average) } / (allTimes.size - 1))
        }
        return Summary(
            attempts = chrono.count { it.display.uppercase() != "DNS" },
            athleteCount = people.count { it.bib != null },
            dnf = chrono.count { it.display.uppercase() == "DNF" },
            bestSeconds = best?.seconds,
            bestBib = best?.bib,
            average = average,
            median = median,
            spread = spread,
            times = allTimes,
            people = people,
        )
    }
}
