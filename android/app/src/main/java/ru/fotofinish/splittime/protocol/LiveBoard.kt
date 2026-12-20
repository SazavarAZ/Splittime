package ru.fotofinish.splittime.protocol

/**
 * Состояние экрана блокировки, как `LiveActivityController.makeState` на iPhone:
 * кто на трассе с бегущим временем и последний финиш с местом.
 * Dynamic Island — форма iPhone, на Android её нет. Текст карточки тот же, что `LockScreenView`.
 */
object LiveBoard {
    const val QUIET_MS = 20L * 60L * 1000L
    const val ENABLED_KEY = "s.liveActivity"
    const val NOTIFICATION_ID = 8
    /** Звук созданного канала поменять нельзя, поэтому беззвучный — под новым именем. */
    const val CHANNEL_ID = "live-board-quiet"
    const val OLD_CHANNEL_ID = "live-board"

    data class Place(val place: Int, val gap: Double?)

    data class Card(
        val title: String,
        val onCourse: Int,
        val courseBib: Int?,
        val courseStart: Long?,
        val lastBib: Int?,
        val lastName: String?,
        val lastTime: String?,
        val lastPlace: Int?,
        val lastGap: String?,
    )

    fun sameKind(items: List<ProtocolEntry>): List<ProtocolEntry> {
        val last = items.maxByOrNull { it.at } ?: return items
        return items.filter { it.demo == last.demo }
    }

    fun pool(items: List<ProtocolEntry>, competition: Competition?): List<ProtocolEntry> {
        if (competition != null) {
            return items.filter { it.competitionId == competition.id && it.run == competition.run && !it.demo }
        }
        return sameKind(items)
    }

    fun place(of: ProtocolEntry, pool: List<ProtocolEntry>): Place? {
        val time = of.seconds ?: return null
        val best = HashMap<Int, Double>()
        val anonymous = ArrayList<Double>()
        for (item in pool) {
            if (item.id == of.id || item.mode != of.mode || item.demo != of.demo) continue
            val seconds = item.seconds ?: continue
            val bib = item.bib
            if (bib != null) {
                if (bib != of.bib) best[bib] = minOf(best[bib] ?: Double.POSITIVE_INFINITY, seconds)
            } else {
                anonymous += seconds
            }
        }
        val others = best.values + anonymous
        val place = others.count { it < time - 0.0005 } + 1
        val gap = others.minOrNull()?.let { lead -> if (time - lead > 0.0005) time - lead else null }
        return Place(place, gap)
    }

    fun make(
        items: List<ProtocolEntry>,
        competition: Competition?,
        onCourse: List<Starter>,
        variantTitle: String,
        nameOf: (Int) -> String?,
        now: Long,
    ): Card? {
        val pool = pool(items, competition)
        val last = pool.maxByOrNull { it.at }
        val first = onCourse.firstOrNull()
        val recent = last?.let { now - it.at < QUIET_MS } == true
        if (first == null && !recent) return null
        val ranked = last?.let { place(it, pool) }
        return Card(
            title = competition?.let { "${it.name} · попытка ${it.run}" } ?: "Тренировка · $variantTitle",
            onCourse = onCourse.size,
            courseBib = first?.bib,
            courseStart = first?.let { it.crossedAt ?: it.armedAt },
            lastBib = last?.bib,
            lastName = last?.bib?.let(nameOf),
            lastTime = last?.let { row -> row.seconds?.let { TimeFormat.format(it) } ?: row.display.uppercase() },
            lastPlace = ranked?.place,
            lastGap = ranked?.gap?.let { TimeFormat.formatGap(it) },
        )
    }

    /** Строки карточки блокировки: заголовок, трасса, последний финиш. */
    fun lines(card: Card, now: Long): List<String> {
        val out = ArrayList<String>()
        out += card.title
        out += if (card.onCourse > 0) "НА ТРАССЕ · ${card.onCourse}" else "ТРАССА СВОБОДНА"
        card.courseBib?.let { out += "№${Cmd.pad(it, 3)}" }
        card.courseStart?.let { start ->
            val seconds = ((now - start) / 1000.0).coerceAtLeast(0.0)
            out += TimeFormat.format(seconds)
        }
        out += "ПОСЛЕДНИЙ ФИНИШ"
        if (card.lastTime != null) {
            val who = listOfNotNull(
                card.lastBib?.let { "№${Cmd.pad(it, 3)}" },
                card.lastName?.takeIf { it.isNotBlank() },
            ).joinToString(" ")
            if (who.isNotEmpty()) out += who
            out += card.lastTime
            val tail = listOfNotNull(card.lastPlace?.let { "$it-е" }, card.lastGap).joinToString(" ")
            if (tail.isNotEmpty()) out += tail
        } else {
            out += "—"
        }
        return out
    }
}
