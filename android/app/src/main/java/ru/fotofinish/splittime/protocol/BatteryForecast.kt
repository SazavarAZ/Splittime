package ru.fotofinish.splittime.protocol

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Прогноз заряда моста, пульта и телефона. Как iOS `BatteryForecast`:
 * наклон по точкам за 2 часа, пока данных меньше 10 минут или заряд не упал на 2 % — прогноза нет.
 * На зарядке тоже нет.
 */
class BatteryForecast {
    data class Sample(val at: Long, val percent: Double)

    private val samples = HashMap<String, ArrayList<Sample>>()
    private val charging = HashSet<String>()

    fun record(key: String, percent: Double, charging: Boolean, at: Long) {
        if (charging) {
            this.charging += key
            samples[key] = ArrayList()
            return
        }
        this.charging -= key
        val list = samples.getOrPut(key) { ArrayList() }
        val last = list.lastOrNull()
        if (last != null && percent > last.percent + 3) list.clear()
        val again = list.lastOrNull()
        if (again != null && at - again.at < MIN_STEP_MS) return
        list += Sample(at, percent)
        list.removeAll { at - it.at > WINDOW_MS }
    }

    /** Часов до 5 %. null — мало данных, зарядка или заряд не падает. */
    fun hoursLeft(key: String): Double? {
        if (key in charging) return null
        val list = samples[key] ?: return null
        if (list.size < 3) return null
        val first = list.first()
        val last = list.last()
        if (last.at - first.at < MIN_SPAN_MS) return null
        if (first.percent - last.percent < 2) return null
        val xs = list.map { (it.at - first.at) / 3_600_000.0 }
        val ys = list.map { it.percent }
        val n = list.size.toDouble()
        val mx = xs.sum() / n
        val my = ys.sum() / n
        var num = 0.0
        var den = 0.0
        for (i in xs.indices) {
            num += (xs[i] - mx) * (ys[i] - my)
            den += (xs[i] - mx) * (xs[i] - mx)
        }
        if (den <= 0) return null
        val perHour = -num / den
        if (perHour <= 0.1) return null
        return max(0.0, min(24.0, (last.percent - FLOOR) / perHour))
    }

    /** «хватит примерно до 14:30 (≈ 3,3 ч)». */
    fun text(key: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        val hours = hoursLeft(key) ?: return null
        val until = CLOCK.format(Instant.ofEpochMilli(now + (hours * 3_600_000).toLong()).atZone(zone))
        val span = if (hours < 1) {
            "≈ ${max(1, (hours * 60).roundToInt())} мин"
        } else {
            "≈ %.1f ч".format(java.util.Locale.ROOT, hours).replace('.', ',')
        }
        return "хватит примерно до $until ($span)"
    }

    companion object {
        const val MIN_STEP_MS = 60_000L
        const val WINDOW_MS = 2 * 3_600_000L
        const val MIN_SPAN_MS = 10 * 60_000L
        const val FLOOR = 5.0
        private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
