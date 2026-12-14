package ru.fotofinish.splittime.protocol

import kotlin.math.ceil
import kotlin.math.min

/**
 * Отсчёт интервала старта на телефоне, как `StartInterval` и `IntervalCaller` на iPhone.
 * Это не команда пульту: пульт по-прежнему получает `@pult Z` / `I`.
 */
object StartInterval {
    const val CALL_KEY = "s.voiceCall"
    const val BEEPS_KEY = "s.intervalBeeps"

    fun secondsLeft(interval: Int?, lastStart: Long?, now: Long): Double? {
        if (interval == null || interval <= 0 || lastStart == null) return null
        return (lastStart + interval * 1000L - now) / 1000.0
    }

    data class Caption(val text: String, val tone: String)

    fun caption(interval: Int?, lastStart: Long?, now: Long): Caption {
        if (interval == null || interval <= 0) return Caption("", "")
        val left = secondsLeft(interval, lastStart, now)
        if (left != null && left > 0) {
            val sec = ceil(left).toInt()
            return Caption("Следующий старт через $sec с", if (sec <= 5) "urgent" else "wait")
        }
        return if (lastStart == null) {
            Caption("Интервал $interval с — после первого старта", "soon")
        } else {
            Caption("Можно стартовать", "go")
        }
    }

    data class Tick(
        val second: Int?,
        val calledFor: Long?,
        val call: Boolean,
        val beep: Boolean,
        val final: Boolean,
    )

    /**
     * Один шаг таймера 0,25 с. Вызов — один раз на старт, когда секунд осталось не больше порога.
     * Короткие сигналы на 5…1, длинный на 0. Повтор той же секунды ничего не делает.
     */
    fun tick(
        interval: Int?,
        lastStart: Long?,
        now: Long,
        nextBib: Int?,
        lastSecond: Int?,
        calledFor: Long?,
    ): Tick {
        val left = secondsLeft(interval, lastStart, now)
        if (interval == null || interval <= 0 || left == null || left <= -1.0) {
            return Tick(null, calledFor, call = false, beep = false, final = false)
        }
        val sec = ceil(left).toInt()
        if (sec == lastSecond) return Tick(sec, calledFor, call = false, beep = false, final = false)
        val callAt = if (interval <= 6) interval else min(10, interval - 1)
        val call = sec <= callAt && sec > 0 && calledFor != lastStart && nextBib != null
        return Tick(
            second = sec,
            calledFor = if (call) lastStart else calledFor,
            call = call,
            beep = sec in 1..5,
            final = sec == 0,
        )
    }
}

/**
 * Ручной «ФИНИШ». У `FinishEdit.Action` на iPhone нет действия «финиш»,
 * поэтому время остаётся на этом телефоне и в `POST /edit` не уходит.
 * «Я смотрю» финиш не пишет. Наблюдатель не шлёт `#u` и `#c`.
 */
object HandFinish {
    fun commands(role: PhoneRole, observer: Boolean, recorded: List<String>): List<String>? {
        if (role == PhoneRole.WATCH) return null
        if (observer) return emptyList()
        return recorded
    }
}
