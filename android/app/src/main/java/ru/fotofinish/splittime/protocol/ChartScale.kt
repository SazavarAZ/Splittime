package ru.fotofinish.splittime.protocol

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Деления осей и сглаживание линии, как у Swift Charts на iPhone. */
object ChartScale {
    /** Круглые деления (1, 2, 2,5 и 5 × 10ⁿ) внутри промежутка; `cover` — последнее не ниже `hi`. */
    fun ticks(lo: Double, hi: Double, count: Int, cover: Boolean = false): List<Double> {
        if (hi <= lo || count < 1) return listOf(lo)
        val raw = (hi - lo) / count
        val base = 10.0.pow(floor(log10(raw)))
        val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * base }.minByOrNull { abs(it - raw) } ?: raw
        val from = ceil(lo / step - 1e-9).toLong()
        val to = (if (cover) ceil(hi / step - 1e-9) else floor(hi / step + 1e-9)).toLong()
        return (from..to).map { it * step }
    }

    /** Номера попыток под осью — не больше восьми подписей. */
    fun attempts(count: Int): List<Int> {
        val step = maxOf(1, ceil(count / 8.0).toInt())
        return (1..count step step).toList()
    }

    /** Отметки времени на ровных минутах и часах. */
    fun times(from: Long, to: Long, count: Int): List<Long> {
        val minutes = listOf(1, 2, 5, 10, 15, 20, 30, 60, 120, 180, 240, 360, 720)
        val want = (to - from) / 60_000.0 / count
        val step = (minutes.firstOrNull { it >= want } ?: 1440) * 60_000L
        val zone = java.util.TimeZone.getDefault().getOffset(from).toLong()
        val first = ceil((from + zone) / step.toDouble()).toLong() * step - zone
        return generateSequence(first) { it + step }.takeWhile { it <= to }.toList()
    }

    fun percent(value: Double): String {
        val whole = abs(value - Math.round(value)) < 1e-6
        return if (whole) "+${Math.round(value)}%" else "+${"%.1f".format(java.util.Locale.US, value)}%"
    }

    /** Наклоны монотонной кривой (Фрич — Карлсон): линия не выходит за соседние точки. */
    fun monotoneSlopes(x: List<Double>, y: List<Double>): List<Double> {
        val n = x.size
        if (n < 2) return List(n) { 0.0 }
        val d = (0 until n - 1).map { i -> if (x[i + 1] == x[i]) 0.0 else (y[i + 1] - y[i]) / (x[i + 1] - x[i]) }
        val m = DoubleArray(n)
        m[0] = d.first()
        m[n - 1] = d.last()
        for (i in 1 until n - 1) m[i] = if (d[i - 1] * d[i] <= 0) 0.0 else (d[i - 1] + d[i]) / 2
        for (i in 0 until n - 1) {
            if (d[i] == 0.0) {
                m[i] = 0.0
                m[i + 1] = 0.0
                continue
            }
            val a = m[i] / d[i]
            val b = m[i + 1] / d[i]
            val s = a * a + b * b
            if (s > 9) {
                val t = 3 / kotlin.math.sqrt(s)
                m[i] = t * a * d[i]
                m[i + 1] = t * b * d[i]
            }
        }
        return m.toList()
    }
}
