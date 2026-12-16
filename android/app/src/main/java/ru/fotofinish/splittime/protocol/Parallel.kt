package ru.fotofinish.splittime.protocol

/**
 * Параллельный старт: до 14 дорожек номерами или 4 цветами.
 * Дорожка — по номеру финишного датчика в строке, иначе первая без результата.
 * Как iOS `ParallelHeat`.
 */
class ParallelHeat {
    enum class Style { NUMBER, COLOR }

    data class Lane(
        val id: Int,
        var bib: Int,
        var resultId: Long? = null,
        var seconds: Double? = null,
        var text: String? = null,
        var colorIndex: Int? = null,
    )

    var style = Style.NUMBER
        set(value) {
            field = value
            if (laneCount > maxLanes) laneCount = maxLanes else resize()
        }
    var allOnFinish = false
    var heat = 1
        private set
    val lanes = ArrayList<Lane>()
    private var previous = ArrayList<Lane>()
    var heatStartedAt: Long? = null
        private set

    var laneCount: Int = 2
        set(value) {
            field = value.coerceIn(1, maxLanes)
            resize()
        }

    val maxLanes: Int get() = if (style == Style.COLOR) 4 else 14

    init {
        resize()
    }

    fun name(lane: Int): String {
        val color = colorIndex(lane)
        return if (color != null) COLOR_NAMES[color] else "Дорожка $lane"
    }

    fun colorIndex(lane: Int): Int? {
        if (style != Style.COLOR) return null
        val stored = lanes.firstOrNull { it.id == lane }?.colorIndex
        if (stored != null && stored in 0..3) return stored
        return if (lane in 1..4) lane - 1 else null
    }

    /** Цвет дорожки вручную. Занятый другой дорожкой — цвета меняются местами. */
    fun setColor(index: Int, lane: Int) {
        val row = lanes.firstOrNull { it.id == lane } ?: return
        if (index !in 0..3) return
        val old = colorIndex(lane)
        lanes.firstOrNull { it.id != lane && colorIndex(it.id) == index }?.colorIndex = old
        row.colorIndex = index
    }

    /** Что переживает перезапуск: дорожки, номера, результаты и номер заезда. */
    data class Saved(val color: Boolean, val allOnFinish: Boolean, val heat: Int, val lanes: List<Lane>)

    fun saved() = Saved(style == Style.COLOR, allOnFinish, heat, lanes.map { it.copy() })

    fun restore(data: Saved) {
        if (data.lanes.isEmpty()) return
        style = if (data.color) Style.COLOR else Style.NUMBER
        allOnFinish = data.allOnFinish
        heat = data.heat.coerceAtLeast(1)
        lanes.clear()
        lanes += data.lanes
        laneCount = data.lanes.size
    }

    fun setBib(bib: Int, lane: Int): Long? {
        val row = lanes.firstOrNull { it.id == lane } ?: return null
        row.bib = bib.coerceIn(0, 999)
        return row.resultId
    }

    /** Новая пара на дорожки. Время прошлого заезда остаётся в протоколе, а не у новых номеров. */
    fun seat(bibs: Map<Int, Int>, now: Long = System.currentTimeMillis()) {
        if (laneCount < 2) laneCount = 2
        if (bibs.any { (lane, bib) -> bib(lane) != bib }) newHeat(now)
        bibs.forEach { (lane, bib) -> setBib(bib, lane) }
    }

    fun bib(lane: Int): Int? = lanes.firstOrNull { it.id == lane }?.bib

    fun markStart(at: Long) {
        heatStartedAt = at
    }

    fun belongsToPrevious(start: Long): Boolean {
        val began = heatStartedAt ?: return false
        if (previous.isEmpty()) return false
        return start < began - HEAT_SLACK_MS
    }

    fun nextHeat(now: Long = System.currentTimeMillis()) {
        previous = ArrayList(lanes.map { it.copy() })
        val step = lanes.size
        lanes.forEach { lane ->
            lane.bib = minOf(999, lane.bib + step)
            lane.resultId = null
            lane.seconds = null
            lane.text = null
        }
        heat += 1
        // Граница заезда: финиш, стартовавший раньше, остаётся прошлому.
        heatStartedAt = now
    }

    fun newHeat(now: Long = System.currentTimeMillis()) {
        if (lanes.none { it.resultId != null }) return
        previous = ArrayList(lanes.map { it.copy() })
        lanes.forEach {
            it.resultId = null
            it.seconds = null
            it.text = null
        }
        heat += 1
        heatStartedAt = now
    }

    fun laneFor(line: String): Int? {
        val sensor = sensorNumber(line)
        if (sensor != null) {
            val lane = if (allOnFinish) sensor else sensor - 1
            if (lanes.any { it.id == lane }) return lane
        }
        return lanes.firstOrNull { it.resultId == null }?.id
    }

    fun laneIsFromSensor(line: String): Boolean {
        val sensor = sensorNumber(line) ?: return false
        val lane = if (allOnFinish) sensor else sensor - 1
        return lanes.any { it.id == lane }
    }

    /** Место в заезде (1 — лучший) и отставание от лучшего. */
    fun place(lane: Int): Pair<Int, Double>? {
        val times = lanes.mapNotNull { it.seconds }.sorted()
        val mine = lanes.firstOrNull { it.id == lane }?.seconds ?: return null
        val best = times.firstOrNull() ?: return null
        val index = times.indexOfFirst { kotlin.math.abs(it - mine) < 0.0005 }
        if (index < 0) return null
        return (index + 1) to (mine - best)
    }

    /** Поменять результат двух дорожек. Номера на дорожках остаются. */
    fun move(from: Int, to: Int) {
        val a = lanes.firstOrNull { it.id == from } ?: return
        val b = lanes.firstOrNull { it.id == to } ?: return
        val id = a.resultId
        val seconds = a.seconds
        val text = a.text
        a.resultId = b.resultId
        a.seconds = b.seconds
        a.text = b.text
        b.resultId = id
        b.seconds = seconds
        b.text = text
    }

    fun record(resultId: Long, seconds: Double?, text: String, lane: Int) {
        val row = lanes.firstOrNull { it.id == lane } ?: return
        row.resultId = resultId
        row.seconds = seconds
        row.text = text
    }

    /** Запись отменили — дорожка снова ждёт финиша. */
    fun release(resultId: Long) {
        lanes.filter { it.resultId == resultId }.forEach { row ->
            row.resultId = null
            row.seconds = null
            row.text = null
        }
    }

    fun recordDnf(resultId: Long, text: String, bib: Int): Int? {
        val lane = lanes.firstOrNull { it.bib == bib && it.resultId == null }?.id ?: return null
        record(resultId, null, text, lane)
        return lane
    }

    /** Дорожка прошлого заезда: финиш, стартовавший до «Старт готов» нового, ей и остаётся. */
    fun previousLane(line: String): Lane? {
        if (previous.isEmpty()) return null
        val sensor = sensorNumber(line)
        if (sensor != null) {
            val lane = if (allOnFinish) sensor else sensor - 1
            previous.firstOrNull { it.id == lane }?.let { return it }
        }
        return previous.firstOrNull { it.resultId == null }
    }

    fun recordPrevious(resultId: Long, seconds: Double?, text: String, lane: Int) {
        val row = previous.firstOrNull { it.id == lane } ?: return
        row.resultId = resultId
        row.seconds = seconds
        row.text = text
    }

    private fun resize() {
        if (lanes.size > laneCount) {
            while (lanes.size > laneCount) lanes.removeAt(lanes.lastIndex)
        }
        while (lanes.size < laneCount) {
            val next = (lanes.lastOrNull()?.bib ?: 0) + 1
            lanes += Lane(lanes.size + 1, next)
        }
        if (style == Style.COLOR) normalizeColors()
    }

    private fun normalizeColors() {
        val used = HashSet<Int>()
        lanes.forEach { lane ->
            val color = lane.colorIndex
            if (color != null && color in 0..3 && color !in used) used += color else lane.colorIndex = null
        }
        lanes.forEach { lane ->
            if (lane.colorIndex != null) return@forEach
            val preferred = lane.id - 1
            val color = if (preferred in 0..3 && preferred !in used) preferred else (0..3).firstOrNull { it !in used }
            lane.colorIndex = color
            if (color != null) used += color
        }
    }

    companion object {
        val COLOR_NAMES = listOf("Красная", "Синяя", "Жёлтая", "Зелёная")
        const val HEAT_SLACK_MS = 1_000L
        private val PATTERNS = listOf(
            Regex("""(?i)^\s*(?:Fin|Res|F|D|N|S)\s*0?(\d{1,2})\s*[:=\s]"""),
            Regex("""#\s*0?(\d{1,2})\b"""),
            Regex("""\[\s*0?(\d{1,2})\s*]"""),
        )

        fun sensorNumber(line: String): Int? {
            for (pattern in PATTERNS) {
                val n = pattern.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: continue
                if (n in 1..15) return n
            }
            return null
        }

        fun journalLane(line: String, fresh: Boolean, variant: RaceVariant, heat: ParallelHeat?, at: Long? = null): Int? {
            if (variant != RaceVariant.PARALLEL || !fresh || heat == null) return null
            if (!heat.laneIsFromSensor(line)) return null
            val lane = heat.laneFor(line) ?: return null
            if (heat.lanes.firstOrNull { it.id == lane }?.resultId != null) return null
            // Запись сделана до старта этого заезда — финиш прошлого, у новых дорожек другие номера.
            val began = heat.heatStartedAt
            if (at != null && began != null && at < began) return null
            return lane
        }
    }
}
