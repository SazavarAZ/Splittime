package ru.fotofinish.splittime.protocol

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Условия тренировки в сессии: `TrainingConditions` на iPhone. */
data class SharedConditions(val track: String = "", val weather: String = "", val temperature: String = "", val wax: String = "", val note: String = "") {
    val isEmpty: Boolean get() = list.all { it.isBlank() }
    val list: List<String> get() = listOf(track, weather, temperature, wax, note)
    val summary: String
        get() = listOf("Трасса" to track, "Погода и снег" to weather, "Температура" to temperature, "Мазь / подготовка" to wax, "Заметка" to note)
            .filter { it.second.isNotBlank() }.joinToString("; ") { "${it.first}: ${it.second.trim()}" }
}

/**
 * Данные общей сессии: то же, что `CoachSessionPayload` на iPhone. Даты — миллисекунды.
 * Карточка спортсмена пишется целиком: без разряда и клуба iPhone сессию не читает.
 */
data class SharedSession(
    val title: String,
    val coach: String,
    val updated: Long,
    val results: List<ProtocolEntry>,
    val onCourse: List<Starter> = emptyList(),
    val conditions: SharedConditions = SharedConditions(),
    val competition: String? = null,
    val roster: List<Athlete> = emptyList(),
    val today: List<Int> = emptyList(),
    /** null — прежняя версия на ведущем телефоне: границ тренировок в сессии нет. */
    val trainings: List<TrainingBounds.Span>? = null,
    /** Кто последним правил строку: идентификатор → «Финиш · iPad». */
    val editedBy: Map<String, String> = emptyMap(),
    /** Строки, у которых номер под вопросом. */
    val doubtful: Set<String> = emptySet(),
) {
    /** Что сравнивают перед выгрузкой в облако: всё, кроме отметки времени. */
    fun content(): String = copy(updated = 0).json()

    /** Границы для «Сохранить к себе»; прежняя версия их не шлёт — одна тренировка, если всё уложилось в 12 часов. */
    fun spansForImport(): List<TrainingBounds.Span> {
        trainings?.let { return it }
        val from = results.minOfOrNull { it.at } ?: return emptyList()
        val to = results.maxOf { it.at }
        return if (to - from < 12 * 3_600_000L) listOf(TrainingBounds.Span(from, to)) else emptyList()
    }

    fun nameOf(bib: Int): String? = results.firstOrNull { it.bib == bib && !it.athleteName.isNullOrBlank() }?.athleteName
        ?: roster.firstOrNull { it.bib == bib }?.name?.takeIf { it.isNotBlank() }

    /** Место лучшей попытки номера среди того же вида и отдельно для демо. */
    fun places(): Map<String, Int> {
        val best = HashMap<Pair<String, Boolean>, HashMap<Int, Double>>()
        results.forEach { row ->
            val bib = row.bib ?: return@forEach
            val time = row.seconds ?: return@forEach
            best.getOrPut(row.mode to row.demo) { HashMap() }.merge(bib, time, ::minOf)
        }
        return results.mapNotNull { row ->
            val group = best[row.mode to row.demo] ?: return@mapNotNull null
            if (row.seconds == null || group[row.bib] != row.seconds) return@mapNotNull null
            ResultIds.of(row) to group.values.count { it < row.seconds - 0.0005 } + 1
        }.toMap()
    }

    /** «Челночный бег · демо» — только когда видов несколько или есть и демо, и настоящие. */
    fun kindTag(row: ProtocolEntry): String? = listOfNotNull(
        row.mode.takeIf { results.distinctBy { it.mode }.size > 1 },
        "демо".takeIf { row.demo && results.any { !it.demo } },
    ).joinToString(" · ").ifEmpty { null }

    fun json(): String {
        val root = JsonObject()
        root.addProperty("version", 1)
        root.addProperty("title", title)
        root.addProperty("coach", coach)
        root.addProperty("updated", updated)
        root.add("results", array(results) { row -> resultJson(row) })
        root.add("onCourse", array(onCourse) { rider ->
            JsonObject().apply {
                addProperty("bib", rider.bib)
                addProperty("startedAt", rider.armedAt)
                rider.crossedAt?.let { addProperty("crossedAt", it) }
                if (rider.passedOver) addProperty("passedOver", true)
            }
        })
        root.add("conditions", JsonObject().apply {
            addProperty("track", conditions.track)
            addProperty("weather", conditions.weather)
            addProperty("temperature", conditions.temperature)
            addProperty("wax", conditions.wax)
            addProperty("note", conditions.note)
        })
        competition?.let { root.addProperty("competition", it) }
        root.add("roster", array(roster, ::athleteJson))
        root.add("today", JsonArray().apply { today.forEach { add(it) } })
        trainings?.let { spans ->
            root.add("trainings", array(spans) { span ->
                JsonObject().apply { addProperty("start", span.start); addProperty("end", span.end) }
            })
        }
        return root.toString()
    }

    private fun resultJson(row: ProtocolEntry) = JsonObject().apply {
        addProperty("id", ResultIds.of(row))
        addProperty("date", row.at)
        row.bib?.let { addProperty("athlete", it) }
        addProperty("mode", row.mode)
        addProperty("text", row.display)
        if (row.demo) addProperty("demo", true)
        row.lane?.let { addProperty("lane", it) }
        row.laneName?.let { addProperty("laneName", it) }
        val card = roster.firstOrNull { it.bib == row.bib }
        when {
            card != null && (row.athleteName.isNullOrBlank() || row.athleteName == card.name) -> add("info", athleteJson(card))
            row.bib != null && !row.athleteName.isNullOrBlank() -> add("info", athleteJson(Athlete(row.bib, row.athleteName, "", card?.birthYear ?: 0, card?.gender ?: Gender.MALE)))
        }
        row.splits?.takeIf { it.isNotEmpty() }?.let { list -> add("splits", JsonArray().apply { list.forEach { add(it) } }) }
        row.run?.let { addProperty("run", it) }
        row.competitionId?.takeIf(ResultIds::isUuid)?.let { addProperty("competition", it) }
        row.dsqFrom?.let { addProperty("dsqFrom", it) }
        row.dsqReason?.let { addProperty("dsqReason", it) }
        row.backup?.let { addProperty("backup", it) }
        val remote = Regex("с финиша · ([^;]+)").find(row.note)?.groupValues?.get(1)?.trim()
        if (row.manual || row.note.contains("с финиша")) {
            addProperty("manual", true)
            ResultMarks.was(row)?.let { addProperty("manualFrom", it) }
            if (remote != null) {
                add("history", JsonArray().apply {
                    add(JsonObject().apply { addProperty("date", row.at); addProperty("by", remote); addProperty("what", "номер с финиша") })
                })
            }
        }
        ResultMarks.bibCheck(row)?.let { addProperty("bibCheck", it) }
    }

    companion object {
        private fun <T> array(list: List<T>, one: (T) -> JsonElement) = JsonArray().apply { list.forEach { add(one(it)) } }

        private fun athleteJson(a: Athlete) = JsonObject().apply {
            addProperty("bib", a.bib)
            addProperty("lastName", a.lastName)
            addProperty("firstName", a.firstName)
            addProperty("birthYear", a.birthYear)
            addProperty("gender", a.gender.mark)
            addProperty("rank", a.rank)
            addProperty("club", a.club)
        }

        private fun JsonObject.part(key: String): JsonElement? = get(key)?.takeIf { !it.isJsonNull }
        private fun JsonObject.str(key: String): String? = part(key)?.takeIf { it.isJsonPrimitive }?.asString
        private fun JsonObject.long(key: String): Long? = part(key)?.takeIf { it.isJsonPrimitive }?.asDouble?.toLong()
        private fun JsonObject.int(key: String): Int? = long(key)?.toInt()
        private fun JsonObject.flag(key: String): Boolean = part(key)?.takeIf { it.isJsonPrimitive }?.asBoolean == true
        private fun JsonObject.rows(key: String): List<JsonObject>? =
            part(key)?.takeIf { it.isJsonArray }?.asJsonArray?.filter { it.isJsonObject }?.map { it.asJsonObject }

        private fun athleteOf(a: JsonObject): Athlete? = a.int("bib")?.let { bib -> Athlete(
            bib = bib,
            lastName = a.str("lastName").orEmpty(),
            firstName = a.str("firstName").orEmpty(),
            birthYear = a.int("birthYear") ?: 0,
            gender = Gender.parse(a.str("gender").orEmpty()) ?: Gender.MALE,
            rank = a.str("rank").orEmpty(),
            club = a.str("club").orEmpty(),
        ) }

        /** null — не сессия: на ведущем телефоне выключено «Делиться этой сессией». */
        fun decode(text: String): SharedSession? = runCatching {
            val root = JsonParser.parseString(text).asJsonObject
            val rows = root.rows("results") ?: return@runCatching null
            val edited = HashMap<String, String>()
            val doubtful = HashSet<String>()
            val results = rows.mapIndexedNotNull { index, row ->
                val id = row.str("id") ?: return@mapIndexedNotNull null
                val shown = row.str("text").orEmpty()
                val by = row.rows("history")?.lastOrNull()?.str("by")
                if (row.flag("manual") && by != null) edited[id] = by
                val check = row.str("bibCheck")
                if (check != null) doubtful += id
                val dsq = row.str("dsqFrom")
                ProtocolEntry(
                    id = index + 1L,
                    at = row.long("date") ?: 0L,
                    bib = row.int("athlete"),
                    seconds = if (dsq != null) null else TimeFormat.seconds(shown),
                    display = DataBackup.shown(shown).ifBlank { "—" },
                    raw = shown,
                    manual = row.flag("manual"),
                    note = if (by != null) "номер с финиша · $by" else "",
                    mode = row.str("mode").orEmpty(),
                    bridgeSeq = null,
                    demo = row.flag("demo"),
                    run = row.int("run"),
                    lane = row.int("lane"),
                    laneName = row.str("laneName"),
                    competitionId = row.str("competition"),
                    uuid = id,
                    backup = row.part("backup")?.asDouble,
                    dsqFrom = dsq?.let(DataBackup::shown),
                    dsqReason = row.str("dsqReason"),
                    splits = row.part("splits")?.asJsonArray?.map { it.asDouble },
                    athleteName = row.part("info")?.asJsonObject?.let(::athleteOf)?.name?.takeIf { it.isNotBlank() },
                )
            }.sortedByDescending { it.at }
            val cond = root.part("conditions")?.asJsonObject
            SharedSession(
                title = root.str("title").orEmpty().ifBlank { "Тренировка" },
                coach = root.str("coach").orEmpty(),
                updated = root.long("updated") ?: 0L,
                results = results,
                onCourse = root.rows("onCourse").orEmpty().mapNotNull { rider ->
                    Starter(rider.int("bib") ?: return@mapNotNull null, rider.long("startedAt") ?: 0L, rider.long("crossedAt"), rider.flag("passedOver"))
                },
                conditions = SharedConditions(
                    cond?.str("track").orEmpty(), cond?.str("weather").orEmpty(), cond?.str("temperature").orEmpty(),
                    cond?.str("wax").orEmpty(), cond?.str("note").orEmpty(),
                ),
                competition = root.str("competition"),
                roster = root.rows("roster").orEmpty().mapNotNull(::athleteOf),
                today = root.part("today")?.asJsonArray?.map { it.asInt }.orEmpty(),
                trainings = root.rows("trainings")?.mapNotNull { span ->
                    TrainingBounds.Span(span.long("start") ?: return@mapNotNull null, span.long("end") ?: return@mapNotNull null)
                },
                editedBy = edited,
                doubtful = doubtful,
            )
        }.getOrNull()
    }
}
