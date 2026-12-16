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
        "Восстановление ничего не стирает: добавляются только те результаты, которых сейчас нет (например, удалённые по ошибке). Копии за день (результаты и списки спортсменов) приложение делает само и хранит семь последних."

    private const val SWIFT_EPOCH_MS = 978_307_200_000L

    data class RosterLists(val master: List<Athlete>, val today: List<Athlete>)

    data class Bundle(
        val name: String,
        val results: List<ProtocolEntry>,
        val rosters: RosterLists?,
        /** Условия по тренировкам: ключи как в [ConditionsBook]. */
        val conditions: Map<String, SharedConditions> = emptyMap(),
        /** Границы тренировок. null — копия снята до того, как их стали сохранять. */
        val trainings: List<TrainingBounds.Span>? = null,
        private val legacyConditionDays: Set<String>? = null,
    ) {
        /** Какие записи «на день» из копии — прежние, как `BackupBundle.legacyDays`. */
        val legacyDays: Set<String>
            get() {
                legacyConditionDays?.let { return it }
                val days = conditions.keys.filter { !it.contains("|") }.toSet()
                return if (trainings == null) days else days.filter { it < "2026-12-09" }.toSet()
            }
    }

    fun json(
        results: List<ProtocolEntry>,
        master: List<Athlete>,
        today: List<Athlete>,
        createdMs: Long,
        spans: List<Pair<Long, Long>> = emptyList(),
        conditions: Map<String, SharedConditions> = emptyMap(),
        legacyConditionDays: Set<String> = emptySet(),
    ): String {
        val root = JsonObject()
        root.addProperty("app", "FotoFinish")
        root.addProperty("version", 1)
        root.addProperty("created", swiftSeconds(createdMs))
        val rows = JsonArray()
        val cards = (today + master).associateBy { it.bib }
        results.forEach { rows.add(resultJson(it, cards)) }
        root.add("results", rows)
        root.addProperty("rosters", Base64.getEncoder().encodeToString(rostersJson(master, today).toByteArray(Charsets.UTF_8)))
        if (conditions.isNotEmpty()) root.add("conditions", ConditionsBook.encode(conditions))
        root.add("legacyConditionDays", JsonArray().apply { legacyConditionDays.sorted().forEach { add(it) } })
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
        var conditions: Map<String, SharedConditions> = emptyMap()
        var trainings: List<TrainingBounds.Span>? = null
        var legacy: Set<String>? = null
        val results = ArrayList<ProtocolEntry>()
        resultsNode.forEach { node ->
            if (node.isJsonObject) resultOf(node.asJsonObject)?.let { results += it }
        }
        if (results.isEmpty() && resultsNode.size() > 0) return null
        var rosters: RosterLists? = null
        if (root.isJsonObject) {
            val obj = root.asJsonObject
            obj.get("rosters")?.takeIf { it.isJsonPrimitive }?.asString?.let { encoded ->
                val decoded = runCatching { String(Base64.getDecoder().decode(encoded), Charsets.UTF_8) }.getOrNull()
                if (decoded != null) rosters = rostersOf(decoded)
            }
            conditions = ConditionsBook.decode(obj.get("conditions"))
            legacy = obj.get("legacyConditionDays")?.takeIf { it.isJsonArray }?.asJsonArray
                ?.filter { it.isJsonPrimitive }?.map { it.asString }?.toSet()
            trainings = obj.get("trainings")?.takeIf { it.isJsonArray }?.asJsonArray?.mapNotNull { node ->
                val span = node.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                runCatching {
                    TrainingBounds.Span(unixMs(span.get("start").asDouble), unixMs(span.get("end").asDouble))
                }.getOrNull()
            }
        }
        return Bundle(name, results, rosters, conditions, trainings, legacy)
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
        // Протокол — от новых к старым: новая строка ищет в нём своё место.
        return (existing + added).sortedByDescending { it.at } to fresh.size
    }

    fun dayTitle(day: String): String =
        if (day.length == 8) "${day.substring(6, 8)}.${day.substring(4, 6)}.${day.substring(0, 4)}" else day

    private fun resultJson(row: ProtocolEntry, cards: Map<Int, Athlete>): JsonObject {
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
        row.dsqFrom?.let { obj.addProperty("dsqFrom", it) }
        row.dsqReason?.let { obj.addProperty("dsqReason", it) }
        row.backup?.let { obj.addProperty("backup", it) }
        row.splits?.takeIf { it.isNotEmpty() }?.let { list -> obj.add("splits", JsonArray().apply { list.forEach { add(it) } }) }
        ResultMarks.was(row)?.let { obj.addProperty("manualFrom", it) }
        ResultMarks.bibCheck(row)?.let { obj.addProperty("bibCheck", it) }
        if (row.fromPult) obj.addProperty("fromPult", true)
        if (row.fromLog == true) obj.addProperty("fromBridgeLog", true)
        if (row.paired == true) obj.addProperty("paired", true)
        if (row.bib != null && !row.athleteName.isNullOrBlank()) {
            val card = cards[row.bib]
            val who = if (card != null && card.name == row.athleteName) card
            else Athlete(row.bib, row.athleteName, "", card?.birthYear ?: 0, card?.gender ?: Gender.MALE)
            obj.add("info", athleteJson(who))
        }
        // Поля только этой программы: iPhone незнакомые пропускает, а здесь строка возвращается без потерь.
        if (row.raw.isNotEmpty()) obj.addProperty("raw", row.raw)
        if (row.note.isNotEmpty()) obj.addProperty("note", row.note)
        row.seconds?.let { obj.addProperty("seconds", it) }
        return obj
    }

    private fun resultOf(obj: JsonObject): ProtocolEntry? {
        val id = obj.get("id")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
        if (!ResultIds.isUuid(id)) return null
        val text = obj.str("text")
        val seconds = obj.num("seconds") ?: TimeFormat.seconds(text)
        val dsqFrom = obj.str("dsqFrom").ifEmpty { null }?.let { from -> shown(from) }
        val info = obj.get("info")?.takeIf { it.isJsonObject }?.asJsonObject
        val at = obj.get("date")?.takeIf { it.isJsonPrimitive }?.asDouble?.let { unixMs(it) } ?: return null
        return ProtocolEntry(
            id = 0L,
            at = at,
            bib = obj.get("athlete")?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asInt,
            seconds = seconds,
            display = shown(text),
            raw = obj.str("raw").ifEmpty {
                val line = obj.str("dsqFrom").ifEmpty { text }
                if (obj.flag("fromPult")) ProtocolEntry.PULT_RAW + line else if (SensorReply.parse(line) is SensorReply.Finish) line else ""
            },
            manual = obj.get("manual")?.takeIf { it.isJsonPrimitive }?.asBoolean == true,
            note = obj.str("note").ifEmpty { noteOf(obj) },
            mode = obj.str("mode").ifEmpty { "Лыжи / сноуборд" },
            bridgeSeq = obj.get("bridgeSeq")?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asInt,
            demo = obj.get("demo")?.takeIf { it.isJsonPrimitive }?.asBoolean == true,
            run = obj.get("run")?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asInt,
            lane = obj.get("lane")?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asInt,
            laneName = obj.get("laneName")?.takeIf { it.isJsonPrimitive }?.asString,
            competitionId = obj.get("competition")?.takeIf { it.isJsonPrimitive }?.asString,
            uuid = id,
            backup = obj.num("backup"),
            dsqFrom = dsqFrom,
            dsqReason = obj.str("dsqReason").ifEmpty { null },
            splits = obj.get("splits")?.takeIf { it.isJsonArray }?.asJsonArray?.mapNotNull { item ->
                runCatching { item.asDouble }.getOrNull()
            }?.ifEmpty { null },
            athleteName = info?.let { card -> listOf(card.str("lastName"), card.str("firstName")).filter { it.isNotEmpty() }.joinToString(" ") }
                ?.ifBlank { null },
            paired = if (obj.flag("paired")) true else null,
            fromLog = if (obj.flag("fromBridgeLog")) true else null,
        )
    }

    /** iPhone хранит строку датчика целиком: на экран — время из неё. */
    internal fun shown(text: String): String =
        if (SensorReply.parse(text) is SensorReply.Finish) TimeFormat.seconds(text)?.let { TimeFormat.format(it) } ?: text else text

    /** Пометки iPhone в виде примечания этой программы: вопрос о номере и «было» до первой правки. */
    private fun noteOf(obj: JsonObject): String {
        val check = obj.str("bibCheck").let { if (it.isEmpty() || it.startsWith("пульт дал №")) it else "Проверить номер: $it" }
        val was = obj.str("manualFrom").let { if (it.isEmpty()) "" else "было: $it; изменено вручную" }
        return listOf(check, was).filter { it.isNotEmpty() }.joinToString("; ")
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
        people.forEach { athletes.add(athleteJson(it)) }
        roster.add("athletes", athletes)
        return roster
    }

    private fun athleteJson(person: Athlete): JsonObject {
        val a = JsonObject()
        a.addProperty("bib", person.bib)
        a.addProperty("lastName", person.lastName)
        a.addProperty("firstName", person.firstName)
        a.addProperty("birthYear", person.birthYear)
        a.addProperty("gender", person.gender.mark)
        a.addProperty("rank", person.rank)
        a.addProperty("club", person.club)
        return a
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
        if (value > 100_000_000_000.0) value.toLong() else Math.round(value * 1000.0) + SWIFT_EPOCH_MS

    private fun JsonObject.flag(key: String): Boolean = get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean == true

    private fun JsonObject.num(key: String): Double? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble?.takeIf { it.isFinite() }

    private fun JsonObject.str(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asString.orEmpty()
}
