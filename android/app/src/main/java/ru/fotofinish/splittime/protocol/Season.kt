package ru.fotofinish.splittime.protocol

import java.util.Locale

/**
 * Прогресс по сезону, как `SeasonSeries` на iPhone: в каждой общей тренировке и режиме — отставание лучшей
 * попытки спортсмена от лучшей попытки ориентира, в процентах. Секунды разных дней не сравниваются.
 */
object Season {
    data class Series(val ref: Int?, val gaps: List<Pair<String, Double>>)

    /** Лучшая попытка каждого по тренировкам и режимам. `demo` — только демо-результаты. */
    fun perDay(all: List<ProtocolEntry>, bounds: TrainingBounds, demo: Boolean = false): Map<Int, Map<String, Double>> {
        val out = HashMap<Int, HashMap<String, Double>>()
        for (row in all) {
            val bib = row.bib ?: continue
            val seconds = row.seconds ?: continue
            if (row.demo != demo || bib == Cmd.TRIAL_BIB || row.mode in ShownProtocol.SERVICE || !row.countsOnBoard()) continue
            val key = bounds.seasonKey(row.at) + "|" + row.mode
            val mine = out.getOrPut(bib) { HashMap() }
            mine[key] = minOf(mine[key] ?: Double.POSITIVE_INFINITY, seconds)
        }
        return out
    }

    /** Пока нет ни одного настоящего результата — демо. С первым настоящим демо не входит ни у кого. */
    fun days(bib: Int, real: Map<Int, Map<String, Double>>, demo: Map<Int, Map<String, Double>>): Pair<Map<Int, Map<String, Double>>, Boolean> =
        if (real.isEmpty() && !demo[bib].isNullOrEmpty()) demo to true else real to false

    /** Ориентир (выбранный тренером или ровесник) и отставание по общим тренировкам. */
    fun compute(bib: Int, days: Map<Int, Map<String, Double>>, years: Map<Int, Int>, benchmark: Int?): Series {
        val mine = days[bib].orEmpty()
        val ref = benchmark ?: AthleteBenchmark.peer(
            bib,
            years[bib],
            days.map { (other, byDay) -> AthleteBenchmark.Candidate(other, years[other], byDay.keys) },
            mine.keys,
        ) ?: return Series(null, emptyList())
        return Series(ref, AthleteBenchmark.gaps(mine, days[ref].orEmpty()))
    }

    /** «Отставание от … сейчас +5,3 %». */
    fun summary(refName: String, count: Int, last: Double, demo: Boolean): String {
        val number = "%.1f".format(Locale.US, last).replace('.', ',')
        val sign = if (last > 0) "+" else ""
        return "Отставание от $refName в тех же тренировках ($count трен.): сейчас $sign$number %. Ниже пунктира — быстрее ориентира." +
            if (demo) " По демо-результатам." else ""
    }
}
