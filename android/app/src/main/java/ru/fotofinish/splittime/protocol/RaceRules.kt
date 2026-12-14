package ru.fotofinish.splittime.protocol

import kotlin.math.abs
import kotlin.math.round

/**
 * Резервное время телефона и поправка хода часов. Как `BackupTime` и `ClockCorrection` на iPhone.
 * Резерв — от сообщения датчика о старте до сообщения о финише. «Проверить» — если расхождение
 * больше 1,5 с и ещё 2 % от резерва. Поправка не больше ±20 000 ppm и не округляется до тысячных.
 */
object BackupTime {
    const val TOLERANCE = 1.5

    fun runTime(crossedAt: Long?, finishedAt: Long): Double? {
        if (crossedAt == null) return null
        val t = (finishedAt - crossedAt) / 1000.0
        return if (t > 0 && t < 24 * 3600) t else null
    }

    fun isSuspicious(sensor: Double, backup: Double): Boolean =
        abs(sensor - backup) > TOLERANCE + 0.02 * backup
}

object ClockCorrection {
    fun clamped(v: Double): Double = if (v.isFinite()) v.coerceIn(-20_000.0, 20_000.0) else 0.0

    fun apply(seconds: Double, ppm: Double): Double {
        if (ppm == 0.0 || !seconds.isFinite()) return seconds
        val p = clamped(ppm)
        return round(seconds * (1 - p / 1_000_000.0) * 1_000_000_000.0) / 1_000_000_000.0
    }
}

/** DSQ в местах, на странице родителей и в сумме соревнования не считается: секунды на это время пустые. */
fun ProtocolEntry.countsOnBoard(): Boolean =
    seconds != null && !display.equals("DSQ", ignoreCase = true)

/** Сколько попыток уже есть у номера в этом соревновании. DNS не считается, как `CompetitionRules.usedAttempts`. */
fun CompetitionRules.usedAttempts(results: List<ProtocolEntry>, competitionId: String, bib: Int): Int =
    results.count { it.bib == bib && it.competitionId == competitionId && !it.display.equals("DNS", ignoreCase = true) }

/**
 * Демо-финиш повторяет `demoTimeRange` и `demoFinishesPerStart`: параллель — по финишу на дорожку.
 */
object DemoFinish {
    fun perStart(variant: RaceVariant, lanes: Int): Int =
        if (variant == RaceVariant.PARALLEL) maxOf(1, lanes) else 1

    fun rangeMs(variant: RaceVariant): LongRange = when (variant) {
        RaceVariant.SKI -> 25_000L..45_000L
        RaceVariant.TIME_TRIAL, RaceVariant.TURN -> 10_000L..14_000L
        RaceVariant.SHUTTLE -> 8_000L..16_000L
        RaceVariant.PARALLEL -> 6_000L..9_000L
        RaceVariant.SHORT_TRACK -> 9_000L..12_000L
    }
}

/**
 * Стартовавший уходит в конец очереди. Следующий номер без очереди — на единицу больше, не дальше 998.
 * Как `moveInQueue` и `nextBib = bib + 1` на iPhone.
 */
object QueueAdvance {
    fun afterStart(roster: TodayRoster, bib: Int): Int {
        if (roster.queue().any { it.bib == bib }) roster.move(bib, "last")
        return (bib + 1).coerceIn(1, 998)
    }
}
