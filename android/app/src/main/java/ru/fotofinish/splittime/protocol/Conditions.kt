package ru.fotofinish.splittime.protocol

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlin.math.abs

/**
 * Условия тренировок, как `conditionsByDay` на iPhone: у каждой тренировки свои.
 * Ключи: тренировка — «ГГГГ-ММ-ДД|начало в секундах»; после тренировки — «ГГГГ-ММ-ДД|после|конец»;
 * до первой тренировки дня — «ГГГГ-ММ-ДД».
 */
class ConditionsBook(
    private val read: () -> String?,
    private val write: (String?) -> Unit,
    private val readLegacy: () -> Set<String> = { emptySet() },
    private val writeLegacy: (Set<String>) -> Unit = {},
) {
    fun all(): Map<String, SharedConditions> = decode(runCatching { JsonParser.parseString(read().orEmpty()) }.getOrNull())

    /** Дни, у которых условия записаны «на день» прежними версиями: они запасные для тренировок того дня. */
    fun legacyDays(): Set<String> = readLegacy()

    fun at(bounds: TrainingBounds, ms: Long): SharedConditions {
        val book = all()
        book[key(bounds, ms)]?.let { return it }
        val found = bounds.key(ms)
        val day = TrainingBounds.ymd(found.day)
        if (found.trainingStart != null && day in readLegacy()) book[day]?.let { return it }
        return SharedConditions()
    }

    fun set(bounds: TrainingBounds, ms: Long, value: SharedConditions) {
        val book = all().toMutableMap()
        if (value.isEmpty) book.remove(key(bounds, ms)) else book[key(bounds, ms)] = value
        save(book)
    }

    /** Условия из копии: свои записи не меняются. [starts] — начала своих тренировок. */
    fun merge(other: Map<String, SharedConditions>, legacy: Set<String>, starts: List<Long>) {
        val book = all().toMutableMap()
        val fresh = (legacy - readLegacy()).filter { it in other && it !in book }
        if (fresh.isNotEmpty()) writeLegacy(readLegacy() + fresh)
        val mapped = ArrayList<Pair<String, SharedConditions>>()
        other.toSortedMap().forEach { (key, value) ->
            if (value.isEmpty) return@forEach
            if (key !in book) book[key] = value
            // Своя тренировка, начатая в пределах 15 минут от тренировки другого телефона, — та же.
            val parts = key.split("|")
            val start = parts.getOrNull(1)?.toLongOrNull()?.times(1000)
            if (parts.size != 2 || start == null) return@forEach
            val mine = starts.filter { abs(it - start) <= NEAR_MS }.minByOrNull { abs(it - start) } ?: return@forEach
            val local = "${parts[0]}|${mine / 1000}"
            if (local != key) mapped += local to value
        }
        mapped.forEach { (key, value) -> if (key !in book) book[key] = value }
        save(book)
    }

    /**
     * Перенос из прежних сборок Android: условия с главного экрана и из «Протокола» лежали раздельно,
     * ключи были «начало|» и «день|начало-день-конец».
     */
    fun adoptOld(old: Map<String, List<String>>, home: List<String>, bounds: TrainingBounds, now: Long) {
        val book = all().toMutableMap()
        fun put(key: String, list: List<String>) {
            val value = of(list)
            if (!value.isEmpty && key !in book) book[key] = value
        }
        old.forEach { (key, list) ->
            val stamp = key.substringBefore('|').toLongOrNull()?.takeIf { it > 0L } ?: return@forEach
            val part = key.substringAfter('|', "").split('-').mapNotNull { it.toLongOrNull() }
            val day = TrainingBounds.ymd(stamp)
            when {
                part.size == 3 && part[0] > 0L -> put("${TrainingBounds.ymd(part[1])}|${part[0] / 1000}", list)
                part.size == 3 && part[2] > 0L -> put("${TrainingBounds.ymd(part[1])}|после|${part[2] / 1000}", list)
                part.size == 3 -> put(TrainingBounds.ymd(part[1]), list)
                bounds.key(stamp).trainingStart == stamp -> put(key(bounds, stamp), list)
                else -> {
                    put(day, list)
                    writeLegacy(readLegacy() + day)
                }
            }
        }
        put(key(bounds, bounds.currentStart ?: now), home)
        save(book)
    }

    private fun save(book: Map<String, SharedConditions>) = write(if (book.isEmpty()) null else encode(book).toString())

    companion object {
        private const val NEAR_MS = 15 * 60_000L

        fun of(list: List<String>) = SharedConditions(
            list.getOrElse(0) { "" }, list.getOrElse(1) { "" }, list.getOrElse(2) { "" }, list.getOrElse(3) { "" }, list.getOrElse(4) { "" },
        )

        fun key(bounds: TrainingBounds, ms: Long): String {
            val found = bounds.key(ms)
            val day = TrainingBounds.ymd(found.day)
            return when {
                found.trainingStart != null -> "$day|${found.trainingStart / 1000}"
                found.after != null -> "$day|после|${found.after / 1000}"
                else -> day
            }
        }

        /**
         * К какому моменту относятся условия «сейчас»: идущая тренировка; закончена сегодня — она
         * ([last] — её последний результат); иначе — сегодняшний день.
         */
        fun currentAt(start: Long?, end: Long?, last: Long?, now: Long): Long = when {
            start == null || end == null -> now
            TrainingBounds.sameDay(end, now) -> last ?: end
            else -> now
        }

        fun encode(book: Map<String, SharedConditions>) = JsonObject().apply {
            book.toSortedMap().forEach { (key, value) ->
                add(key, JsonObject().apply {
                    addProperty("track", value.track)
                    addProperty("weather", value.weather)
                    addProperty("temperature", value.temperature)
                    addProperty("wax", value.wax)
                    addProperty("note", value.note)
                })
            }
        }

        fun decode(node: com.google.gson.JsonElement?): Map<String, SharedConditions> {
            val out = LinkedHashMap<String, SharedConditions>()
            node?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { (key, item) ->
                val one = item.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                fun text(name: String) = one.get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                out[key] = SharedConditions(text("track"), text("weather"), text("temperature"), text("wax"), text("note"))
            }
            return out
        }
    }
}
