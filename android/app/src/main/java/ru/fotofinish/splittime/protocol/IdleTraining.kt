package ru.fotofinish.splittime.protocol

/**
 * Конец тренировки сам, как iPhone `ResultsStore.endIfIdle` / `reopenIfContinued` /
 * `runsAfterAutoEnd`: непрерывная цепочка стартов и финишей, чужая тренировка поверх,
 * поздние заезды той же тренировки.
 */
object IdleTraining {
    const val LIMIT_MS = 2L * 3600_000
    const val CLOCK_SLACK_MS = 5L * 60_000
    const val MAX_RUN_MS = 30L * 60_000

    data class Chain(val end: Long, val broken: Boolean)

    data class Idle(val ended: Boolean, val end: Long, val verified: Long?)

    data class Reopen(val reopened: Boolean, val shiftedEnd: Long?, val verified: Long?)

    data class Later(val resultIds: List<Long>, val riders: Int, val start: Long?)

    fun activeUntil(start: Long, activities: List<Long>, now: Long = Long.MAX_VALUE, limit: Long = LIMIT_MS): Chain {
        var end = start
        val latest = if (now == Long.MAX_VALUE) now else now + CLOCK_SLACK_MS
        for (at in activities.filter { it >= start && it <= latest }.sorted()) {
            if (at - end > limit) return Chain(end, true)
            end = at
        }
        return Chain(end, false)
    }

    fun activityInstants(row: ProtocolEntry): List<Long> {
        val raw = row.dsqFrom?.let { TimeFormat.seconds(it) } ?: row.seconds
        if (raw != null && raw > 0 && raw * 1000 <= MAX_RUN_MS) {
            return listOf(row.at, row.at - (raw * 1000).toLong())
        }
        return listOf(row.at)
    }

    fun ownActivityDates(rows: List<ProtocolEntry>): List<Long> {
        val own = rows
        val real = own.filter { !it.demo }
        return (if (real.isEmpty()) own else real).flatMap { activityInstants(it) }
    }

    fun endIfIdle(start: Long, verifiedUntil: Long?, activities: List<Long>, now: Long, active: Boolean): Idle {
        if (!active) return Idle(false, start, verifiedUntil)
        val floor = maxOf(start, verifiedUntil ?: start)
        val chain = activeUntil(floor, activities, now)
        if (chain.broken || now - chain.end > LIMIT_MS) return Idle(true, chain.end, chain.end)
        val raised = if (chain.end > (verifiedUntil ?: Long.MIN_VALUE)) chain.end else verifiedUntil
        return Idle(false, start, raised)
    }

    fun ownAfter(
        rows: List<ProtocolEntry>,
        end: Long,
        now: Long,
        past: List<TrainingBounds.Span>,
        includeService: Boolean,
    ): List<ProtocolEntry> {
        val latest = now + CLOCK_SLACK_MS
        return rows.filter { row ->
            if (row.at <= end || row.at > latest || row.demo || row.competitionId != null) return@filter false
            if (!includeService && row.mode == JudgeConsole.JOURNAL) return@filter false
            val inside = past.any { row.at in it.start..it.end }
            !inside
        }
    }

    fun reopen(
        trainingStart: Long,
        end: Long?,
        autoEnded: Boolean,
        active: Boolean,
        rows: List<ProtocolEntry>,
        starts: List<Long>,
        past: List<TrainingBounds.Span>,
        verifiedUntil: Long?,
        now: Long,
    ): Reopen {
        if (end == null || !autoEnded || active) return Reopen(false, null, verifiedUntil)
        val late = ownAfter(rows, end, now, past, true).flatMap { activityInstants(it) }.filter { it > end } +
            starts.filter { it > end && it <= now + CLOCK_SLACK_MS }
        val first = late.minOrNull() ?: return Reopen(false, null, verifiedUntil)
        if (first - end > LIMIT_MS) return Reopen(false, null, verifiedUntil)
        val foreign = past.filter { it.start != trainingStart && it.start > end }.minOfOrNull { it.start }
        if (foreign != null) {
            val chain = activeUntil(end, late.filter { it < foreign }, Long.MAX_VALUE)
            if (chain.end <= end) return Reopen(false, null, verifiedUntil)
            return Reopen(false, chain.end, verifiedUntil)
        }
        return Reopen(true, null, maxOf(end, verifiedUntil ?: end))
    }

    fun runsAfter(
        trainingStart: Long,
        end: Long?,
        autoEnded: Boolean,
        active: Boolean,
        rows: List<ProtocolEntry>,
        starts: List<Long>,
        past: List<TrainingBounds.Span>,
        dismissedAt: Long?,
        dismissedIds: Set<Long>,
        now: Long,
    ): Later {
        if (end == null || !autoEnded || active) return Later(emptyList(), 0, null)
        var from = maxOf(end, dismissedAt ?: Long.MIN_VALUE)
        past.filter { it.start != trainingStart && it.start > end && it.start <= now }.maxOfOrNull { it.end }?.let {
            from = maxOf(from, it)
        }
        fun runStart(row: ProtocolEntry) = activityInstants(row).min()
        val own = ownAfter(rows, end, now, past, false).filter { row ->
            row.id !in dismissedIds && row.at > from && runStart(row) > from
        }
        val fresh = starts.filter { it > from && it <= now + CLOCK_SLACK_MS && now - it <= LIMIT_MS }
        val all = (own.map { runStart(it) } + own.map { it.at } + fresh).sorted()
        var first = all.firstOrNull() ?: return Later(emptyList(), 0, null)
        for (i in 0 until all.lastIndex) {
            if (all[i + 1] - all[i] > LIMIT_MS) first = all[i + 1]
        }
        val foreignAfter = past.any { it.start != trainingStart && it.start > end }
        if (first - end <= LIMIT_MS && !foreignAfter) return Later(emptyList(), 0, null)
        return Later(own.filter { it.at >= first }.map { it.id }, fresh.count { it >= first }, first)
    }
}
