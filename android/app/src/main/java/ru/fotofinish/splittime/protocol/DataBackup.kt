package ru.fotofinish.splittime.protocol

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Base64
import java.util.Locale

/**
 * Файл «Копия и перенос данных», как `BackupBundle` на iPhone.
 * Дата — секунды от 2001-01-01, списки — base64 JSON `Stored`. Восстановление ничего не стирает.
 */
object DataBackup {
    const val TITLE = "Копия и перенос данных"
    const val SAVE = "Сохранить копию всех данных…"
    const val RESTORE = "Восстановить из файла…"
    const val SAVE_HEADER = "Сохранить"
    const val RESTORE_HEADER = "Восстановить"
    const val SAVE_FOOTER =
        "Один файл: все результаты, списки спортсменов и условия тренировок. Сохраните его в «Файлы» или отправьте себе — этим же файлом данные переносятся на другой телефон. Видео в копию не входит."
    const val RESTORE_FOOTER =
        "Восстановление ничего не стирает: добавляются только те результаты, которых сейчас нет. Копии за день приложение делает само и хранит семь последних."

    private const val SWIFT_EPOCH_MS = 978_307_200_000L

    data class RosterLists(val master: List<Athlete>, val today: List<Athlete>)

    data class Bundle(
        val name: String,
        val results: List<ProtocolEntry>,
        val rosters: RosterLists?,
        val track: String = "",
        val weather: String = "",
        val temperature: String = "",
        val wax: String = "",
    )

    fun json(
        results: List<ProtocolEntry>,
        master: List<Athlete>,
        today: List<Athlete>,
        createdMs: Long,
        spans: List<Pair<Long, Long>> = emptyList(),
        track: String = "",
        weather: String = "",
        temperature: String = "",
        wax: String = "",
    ): String {
        val root = JsonObject()
        root.addProperty("app", "FotoFinish")
        root.addProperty("version", 1)
        root.addProperty("created", swiftSeconds(createdMs))
        val rows = JsonArray()
        results.forEach { rows.add(resultJson(it)) }
        root.add("results", rows)
        root.addProperty("rosters", Base64.getEncoder().encodeToString(rostersJson(master, today).toByteArray(Charsets.UTF_8)))
        if (track.isNotBlank() || weather.isNotBlank() || temperature.isNotBlank() || wax.isNotBlank()) {
            val day = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(createdMs))
            val cond = JsonObject()
            val one = JsonObject()
            one.addProperty("track", track)
            one.addProperty("weather", weather)
            one.addProperty("temperature", temperature)
            one.addProperty("wax", wax)
            one.addProperty("note", "")
            cond.add(day, one)
            root.add("conditions", cond)
        }
        if (spans.isNotEmpty()) {
            val list = JsonArray()
            spans.forEach { (start, end) ->
                val span = JsonObject()
                span.addProperty("start", swiftSeconds(start))
                span.addProperty("end", swiftSeconds(end))
                list.add(span)
            }
            root.add("trainings", list)
        }
        return root.toString()
    }

    /** Полная копия или просто список результатов (копия за день). null — это не копия СплитТайм. */
    fun read(text: String, name: String = "копия"): Bundle? {
        val root = runCatching { JsonParser.parseString(text) }.getOrNull() ?: return null
        val resultsNode = when {
            root.isJsonArray -> root.asJsonArray
            root.isJsonObject && root.asJsonObject.has("results") -> root.asJsonObject.get("results")?.takeIf { it.isJsonArray }?.asJsonArray
            else -> null
        } ?: return null
        val results = ArrayList<ProtocolEntry>()
        resultsNode.forEach { node ->
            if (node.isJsonObject) resultOf(node.asJsonObject)?.let { results += it }
        }
        if (results.isEmpty() && resultsNode.size() > 0) return null
        var rosters: RosterLists? = null
        var track = ""
        var weather = ""
        var temperature = ""
        var wax = ""
        if (root.isJsonObject) {
            val obj = root.asJsonObject
            obj.get("rosters")?.takeIf { it.isJsonPrimitive }?.asString?.let { encoded ->
                val decoded = runCatching { String(Base64.getDecoder().decode(encoded), Charsets.UTF_8) }.getOrNull()
                if (decoded != null) rosters = rostersOf(decoded)
            }
            obj.get("conditions")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.firstOrNull()?.value
                ?.takeIf { it.isJsonObject }?.asJsonObject?.let { cond ->
                    track = cond.str("track")
                    weather = cond.str("weather")
                    temperature = cond.str("temperature")
                    wax = cond.str("wax")
                }
        }
        return Bundle(name, results, rosters, track, weather, temperature, wax)
    }

    fun newCount(existing: List<ProtocolEntry>, incoming: List<ProtocolEntry>): Int {
        val have = existing.map { ResultIds.of(it) }.toSet()
        return incoming.count { ResultIds.of(it) !in have }
    }

    /** Добавляет только результаты с новым UUID. Прежние строки не меняет и не удаляет. */
    fun merge(existing: List<ProtocolEntry>, incoming: List<ProtocolEntry>): Pair<List<ProtocolEntry>, Int> {
        val have = existing.map { ResultIds.of(it) }.toSet()
        val fresh = incoming.filter { ResultIds.of(it) !in have }
        var next = (existing.maxOfOrNull { it.id } ?: 0L) + 1
        val added = fresh.map { row -> row.copy(id = next++) }
        return existing + added to fresh.size
    }

    fun dayTitle(day: String): String =
        if (day.length == 8) "${day.substring(6, 8)}.${day.substring(4, 6)}.${day.substring(0, 4)}" else day

    private fun resultJson(row: ProtocolEntry): JsonObject {
        val obj = JsonObject()
        obj.addProperty("id", ResultIds.of(row))
        obj.addProperty("date", swiftSeconds(row.at))
        row.bib?.let { obj.addProperty("athlete", it) }
        obj.addProperty("mode", row.mode)
        obj.addProperty("text", row.display)
        if (row.demo) obj.addProperty("demo", true)
        row.bridgeSeq?.let { obj.addProperty("bridgeSeq", it) }
        row.lane?.let { obj.addProperty("lane", it) }
        row.laneName?.let { obj.addProperty("laneName", it) }
        row.run?.let { obj.addProperty("run", it) }
        if (row.manual) obj.addProperty("manual", true)
        row.competitionId?.let { obj.addProperty("competition", it) }
        return obj
    }

    private fun resultOf(obj: JsonObject): ProtocolEntry? {
        val id = obj.get("id")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
        if (!ResultIds.isUuid(id)) return null
        val text = obj.str("text")
        val at = obj.get("date")?.takeIf { it.isJsonPrimitive }?.asDouble?.let { unixMs(it) } ?: return null
        return ProtocolEntry(
            id = 0L,
            at = at,
            bib = obj.get("athlete")?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asInt,
            seconds = TimeFormat.seconds(text),
            display = text,
            raw = "",
            manual = obj.get("manual")?.takeIf { it.isJsonPrimitive }?.asBoolean == true,
            note = "",
            mode = obj.str("mode").ifEmpty { "Лыжи / сноуборд" },
            bridgeSeq = obj.get("bridgeSeq")?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asInt,
            demo = obj.get("demo")?.takeIf { it.isJsonPrimitive }?.asBoolean == true,
            run = obj.get("run")?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asInt,
            lane = obj.get("lane")?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asInt,
            laneName = obj.get("laneName")?.takeIf { it.isJsonPrimitive }?.asString,
            competitionId = obj.get("competition")?.takeIf { it.isJsonPrimitive }?.asString,
            uuid = id,
        )
    }

    private fun rostersJson(master: List<Athlete>, today: List<Athlete>): String {
        val root = JsonObject()
        root.add("temporary", rosterJson("11111111-1111-4111-8111-111111111111", "На сегодня", today))
        root.add("saved", JsonArray())
        root.add("master", rosterJson("22222222-2222-4222-8222-222222222222", "Все спортсмены", master))
        return root.toString()
    }

    private fun rosterJson(id: String, title: String, people: List<Athlete>): JsonObject {
        val roster = JsonObject()
        roster.addProperty("id", id)
        roster.addProperty("title", title)
        val athletes = JsonArray()
        people.forEach { person ->
            val a = JsonObject()
            a.addProperty("bib", person.bib)
            a.addProperty("lastName", person.lastName)
            a.addProperty("firstName", person.firstName)
            a.addProperty("birthYear", person.birthYear)
            a.addProperty("gender", person.gender.mark)
            a.addProperty("rank", person.rank)
            a.addProperty("club", person.club)
            athletes.add(a)
        }
        roster.add("athletes", athletes)
        return roster
    }

    private fun rostersOf(text: String): RosterLists? {
        val root = runCatching { JsonParser.parseString(text) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val today = people(root.get("temporary"))
        val master = people(root.get("master"))
        if (today == null && master == null) return null
        return RosterLists(master.orEmpty(), today.orEmpty())
    }

    private fun people(node: com.google.gson.JsonElement?): List<Athlete>? {
        val roster = node?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val athletes = roster.get("athletes")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        val out = ArrayList<Athlete>()
        athletes.forEach { item ->
            if (!item.isJsonObject) return@forEach
            val a = item.asJsonObject
            val bib = a.get("bib")?.takeIf { it.isJsonPrimitive }?.asInt ?: return@forEach
            val gender = Gender.parse(a.str("gender")) ?: return@forEach
            out += Athlete(
                bib = bib,
                lastName = a.str("lastName"),
                firstName = a.str("firstName"),
                birthYear = a.get("birthYear")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0,
                gender = gender,
                rank = a.str("rank"),
                club = a.str("club"),
            )
        }
        return out
    }

    private fun swiftSeconds(ms: Long): Double = (ms - SWIFT_EPOCH_MS) / 1000.0

    private fun unixMs(value: Double): Long =
        if (value > 100_000_000_000.0) value.toLong() else (value * 1000.0 + SWIFT_EPOCH_MS).toLong()

    private fun JsonObject.str(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asString.orEmpty()
}
