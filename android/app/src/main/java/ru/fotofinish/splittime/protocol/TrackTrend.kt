package ru.fotofinish.splittime.protocol

/**
 * Ход трассы, как `TrackTrend` на iPhone: каждый финиш в процентах к личному лучшему
 * этого номера в том же режиме. По горизонтали — время дня.
 */
object TrackTrend {
    data class Point(val at: Long, val bib: Int, val seconds: Double, val percent: Double)

    fun points(results: List<ProtocolEntry>): List<Point> {
        data class Key(val bib: Int, val mode: String)
        val byAthlete = LinkedHashMap<Key, ArrayList<ProtocolEntry>>()
        for (row in results) {
            if (row.seconds == null || row.bib == null || row.demo) continue
            byAthlete.getOrPut(Key(row.bib, row.mode)) { ArrayList() }.add(row)
        }
        val out = ArrayList<Point>()
        for ((key, list) in byAthlete) {
            if (list.size < 2) continue
            val best = list.mapNotNull { it.seconds }.minOrNull() ?: continue
            if (best <= 0.0) continue
            for (row in list) {
                val seconds = row.seconds ?: continue
                out += Point(row.at, key.bib, seconds, (seconds / best - 1.0) * 100.0)
            }
        }
        return out.sortedBy { it.at }
    }

    fun smooth(points: List<Point>, window: Int = 5): List<Pair<Long, Double>> {
        if (points.size < 3) return emptyList()
        val half = maxOf(1, window / 2)
        return points.indices.map { index ->
            val lo = maxOf(0, index - half)
            val hi = minOf(points.lastIndex, index + half)
            val slice = points.subList(lo, hi + 1)
            points[index].at to slice.sumOf { it.percent } / slice.size
        }
    }

    fun verdict(points: List<Point>): String? {
        if (points.size < 6) return null
        val third = points.size / 3
        val first = points.take(third).sumOf { it.percent } / third
        val last = points.takeLast(third).sumOf { it.percent } / third
        val delta = last - first
        if (kotlin.math.abs(delta) < 0.5) return "Трасса держалась ровно: к концу разница меньше 0,5 %."
        val shown = "%.1f".format(java.util.Locale.US, kotlin.math.abs(delta)).replace('.', ',')
        return if (delta > 0) {
            "К концу тренировки медленнее на $shown % — трасса разбилась или накопилась усталость."
        } else {
            "К концу тренировки быстрее на $shown % — раскатались или трасса подмёрзла."
        }
    }
}
