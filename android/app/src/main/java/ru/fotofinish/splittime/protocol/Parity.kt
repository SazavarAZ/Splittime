package ru.fotofinish.splittime.protocol

import com.google.gson.JsonParser
import kotlin.math.floor

/** Подпись строки «Спортсмены»: год, время сегодня, место и цель. */
object TodayCaption {
    fun line(year: Int, best: Double?, place: Int?, goal: Double?): String {
        val parts = ArrayList<String>()
        if (year > 0) parts += year.toString()
        parts += if (best != null) {
            var text = "сегодня " + TimeFormat.format(best)
            if (place != null) text += " · $place место"
            text
        } else {
            "сегодня ещё не ехал"
        }
        if (goal != null && goal > 0.0) parts += "цель " + TimeFormat.format(goal)
        return parts.joinToString(" · ")
    }

    /**
     * Попытки каждого спортсмена — текущая тренировка, если в ней есть его время, иначе последняя
     * сегодняшняя, где время есть. Место — среди всех, кто ехал в той же части дня и том же виде,
     * а не только среди номеров, которые сейчас видны в поиске.
     */
    fun marks(
        bibs: List<Int>,
        results: List<ProtocolEntry>,
        now: Long,
        bounds: TrainingBounds? = null,
    ): Map<Int, Mark> {
        val today = results.filter { row ->
            val bib = row.bib ?: return@filter false
            bib != Cmd.TRIAL_BIB && row.mode !in ShownProtocol.SERVICE && TrainingBounds.sameDay(row.at, now)
        }
        data class Group(val source: TrainingBounds.Key?, val mode: String, val demo: Boolean)
        val bySource = HashMap<TrainingBounds.Key?, HashMap<Int, ArrayList<ProtocolEntry>>>()
        val groups = HashMap<Group, HashMap<Int, ArrayList<ProtocolEntry>>>()
        for (row in today) {
            val bib = row.bib ?: continue
            val source = bounds?.key(row.at)
            bySource.getOrPut(source) { HashMap() }.getOrPut(bib) { ArrayList() }.add(row)
            groups.getOrPut(Group(source, row.mode, row.demo)) { HashMap() }.getOrPut(bib) { ArrayList() }.add(row)
        }
        val day = TrainingBounds.startOfDay(now)
        val current = bounds?.currentStart?.let { TrainingBounds.Key(it, day, null) }
        data class Pick(val rank: Int, val at: Long, val source: TrainingBounds.Key?)
        val chosen = HashMap<Int, Pick>()
        for ((source, byBib) in bySource) {
            for ((bib, runs) in byBib) {
                val at = runs.maxOf { it.at }
                val timed = runs.any { it.countsOnBoard() && it.seconds != null }
                val rank = when {
                    !timed -> 0
                    current != null && source == current -> 2
                    else -> 1
                }
                val previous = chosen[bib]
                if (previous == null || rank > previous.rank || (rank == previous.rank && at > previous.at)) {
                    chosen[bib] = Pick(rank, at, source)
                }
            }
        }
        val shown = HashMap<Int, Group>()
        val attempts = HashMap<Int, List<ProtocolEntry>>()
        val bestOf = HashMap<Int, Double>()
        for ((bib, pick) in chosen) {
            val mine = bySource[pick.source]?.get(bib).orEmpty().sortedBy { it.at }
            val last = mine.lastOrNull { it.countsOnBoard() && it.seconds != null } ?: mine.lastOrNull() ?: continue
            val group = Group(pick.source, last.mode, last.demo)
            shown[bib] = group
            val runs = groups[group]?.get(bib).orEmpty().sortedBy { it.at }
            attempts[bib] = runs
            runs.mapNotNull { row -> if (row.countsOnBoard()) row.seconds else null }.minOrNull()?.let { bestOf[bib] = it }
        }
        val placeOf = HashMap<Int, Int>()
        for ((group, runs) in groups) {
            val ranked = runs.mapNotNull { (bib, list) ->
                list.mapNotNull { row -> if (row.countsOnBoard()) row.seconds else null }.minOrNull()?.let { bib to it }
            }.sortedBy { it.second }
            ranked.forEachIndexed { index, (bib, _) ->
                if (shown[bib] == group) placeOf[bib] = index + 1
            }
        }
        return bibs.associateWith { bib -> Mark(bestOf[bib], placeOf[bib], attempts[bib].orEmpty()) }
    }

    data class Mark(val best: Double?, val place: Int?, val attempts: List<ProtocolEntry> = emptyList())
}

/** Протокол на экране: один день тренировки, один вид, без журнала моста в общем зачёте. */
object ShownProtocol {
    val SERVICE = setOf("Журнал моста", "Копия · протокол на старте")

    fun lastDay(rows: List<ProtocolEntry>): List<ProtocolEntry> {
        if (rows.isEmpty()) return rows
        val last = rows.maxOf { TrainingBounds.startOfDay(it.at) }
        return rows.filter { TrainingBounds.sameDay(it.at, last) }
    }

    fun dropService(rows: List<ProtocolEntry>): List<ProtocolEntry> {
        val real = rows.filter { it.mode !in SERVICE }
        return if (real.isEmpty()) rows else real
    }

    fun modes(rows: List<ProtocolEntry>): List<String> =
        rows.map { it.mode }.filter { it.isNotBlank() && it !in SERVICE }.distinct()

    /**
     * Меню вида, как фильтр «Протокола» на iPhone: «Все виды» первым и только когда в периоде
     * не больше одного настоящего вида, затем все режимы гонки, затем служебные записи по алфавиту.
     */
    fun chips(rows: List<ProtocolEntry>): List<String> {
        val real = modes(rows)
        val kinds = RaceVariant.entries.map { it.title }
        val head = if (real.size <= 1) listOf("Все виды") else emptyList()
        val service = rows.map { it.mode }.filter { it in SERVICE }.distinct().sorted()
        return head + kinds + service
    }

    /** Несколько видов не складываются в один зачёт: «Все» оставляет вид последнего финиша. */
    fun discipline(rows: List<ProtocolEntry>, chosen: String): String {
        if (chosen in SERVICE) return chosen
        if (chosen in RaceVariant.entries.map { it.title }) return chosen
        val modes = modes(rows)
        if (modes.size > 1) {
            if (chosen in modes) return chosen
            return rows.filter { it.mode !in SERVICE }.maxByOrNull { it.at }?.mode ?: modes.first()
        }
        return "Все"
    }

    fun ranked(rows: List<ProtocolEntry>, discipline: String): List<ProtocolEntry> {
        if (discipline in SERVICE) return rows.filter { it.mode == discipline }
        val pool = dropService(rows)
        return if (discipline == "Все" || discipline == "Все виды") pool else pool.filter { it.mode == discipline }
    }
}

/** Подписи меню «Протокола» и «Статистики»: тот же порядок и те же слова, что `StatsView` на iPhone. */
object ProtocolMenu {
    const val EXPORT_ACCESS = "Выгрузить статистику"
    val export = listOf(
        "Excel (.xlsx) — статистика и графики",
        "PDF — протокол с логотипом",
        "CSV — протокол (номера и попытки)",
        "FIS XML — для программ соревнований",
    )
    val exportCloud = listOf(
        "Отправить на Яндекс Диск",
        "Опубликовать протокол (ссылка)",
    )
    const val SHOW_STATS = "Показать статистику"
    const val HIDE_STATS = "Убрать статистику"
    const val COMPARE = "Сравнить"
    const val COMPARE_GO = "Сравнить выбранных"
    const val COMPARE_NEED = "Отметьте двух и больше спортсменов"
    const val COMPARE_TITLE = "Сравнение спортсменов"
    const val CHART = "Время по попыткам"
    const val CHART_AXIS = "попытка"
    const val CHART_NOTE = "Ниже — быстрее."
    const val TRACK_TOUCH = "Коснитесь точки, чтобы увидеть заезд"
    const val TRACK_READ =
        "Как читать: каждая точка — финиш, высота — насколько он медленнее личного лучшего этого спортсмена за выбранный день (0 % — его лучший). Линия — среднее по соседним финишам: растёт — трасса к этому времени стала медленнее у всех, падает — быстрее. Спортсмены с одной попыткой не учитываются: им не с чем сравнить."
    const val TRACK_HINT = "Трасса, например «Склон 2, гигант, 18 ворот»"
    const val WEATHER_HINT = "Погода и снег, например «солнце, жёсткий»"
    const val TEMP_HINT = "Температура, например «−8 °C, снег −10 °C»"
    const val WAX_HINT = "Мазь, подготовка лыж"
    const val WEATHER_BUTTON = "Погода сейчас — подставить автоматически"
    const val WEATHER_BUSY = "Узнаю погоду…"
    const val WEATHER_FOOTER = "Кнопка подставит погоду по месту телефона (нужен интернет). Состояние снега и мазь — вручную."
    const val WEATHER_FILLED =
        "Погода подставлена автоматически по месту телефона (Open-Meteo). Поправьте, если на склоне иначе — сохранится ваш текст."
    const val WEATHER_NO_PLACE = "Не удалось определить место — попробуйте на улице или позже."
    const val WEATHER_OFFLINE = "Нет интернета — погоду можно вписать вручную."
    const val WEATHER_BAD = "Сервис погоды ответил непонятно — попробуйте позже."
    const val PUBLISH_TITLE = "Протокол опубликован"
    const val DISK_ALERT = "Яндекс Диск"
    const val COPY_LINK = "Скопировать ссылку"
    const val SHARE_LINK = "Поделиться"
    val exportIcon = listOf(
        "tablecells",
        "doc.richtext",
        "doc.plaintext",
        "chevron.left.forwardslash.chevron.right",
    )
    val exportCloudIcon = listOf("icloud.and.arrow.up", "link")

    fun publishBody(url: String) =
        "Ссылка на протокол: $url\nПри повторной публикации файл обновится, ссылка останется той же."

    fun trackPoint(label: String, time: String, percent: Double): String =
        label + " · " + time + if (percent < 0.005) " · личный лучший" else " · +${"%.1f".format(java.util.Locale.US, percent)} % к лучшему"
    const val DELETE_PROTOCOL = "Удалить этот протокол"
    const val DELETE_DEMO = "Удалить демо-результаты"
    const val CONDITIONS = "Условия тренировки"
    const val CONDITIONS_EMPTY = "Не записаны: трасса, погода, снег, мазь."
    const val ADD_CONDITIONS = "Добавить"
    const val EDIT_CONDITIONS = "Изменить"
    const val DEMO = "Показать пример тренировки (демо)"
    const val ALL_KINDS = "Все виды"
    const val ATHLETES_BEST = "Спортсмены · по лучшему времени"
    const val ATHLETES_SUM = "Спортсмены · по сумме двух лучших"
    const val BY_BEST = "По лучшей"
    const val BY_SUM = "Сумма 2 лучших"
    const val TRACK = "Ход трассы за тренировку"
    const val BEST = "Лучшее время тренировки"
    const val TREND_FOOTER =
        "Стрелка — прогресс: последняя попытка быстрее первой (зелёная вниз) или медленнее (красная вверх). Нажмите на спортсмена, чтобы увидеть все попытки."

    fun chosenCount(count: Int) = "Выбрано: $count"
    fun attemptsTitle(count: Int) = "Попытки · $count"
    fun allAttemptsTitle(count: Int) = "Все попытки · $count"
    fun chosenTitle(count: Int) = "Только выбранные · $count"

    fun conditionsSummary(parts: List<String>): String {
        val labels = listOf("Трасса", "Погода и снег", "Температура", "Мазь / подготовка", "Заметка")
        return labels.mapIndexedNotNull { index, label ->
            val value = parts.getOrNull(index)?.trim().orEmpty()
            if (value.isEmpty()) null else "$label: $value"
        }.joinToString("; ")
    }

    fun athleteLabel(bib: Int?, name: String?): String {
        if (bib == null) return "без номера"
        val short = "№ ${Cmd.pad(bib, 3)}"
        return if (name.isNullOrBlank()) short else "$short · $name"
    }
}

/**
 * Вкладка «Протокол» открывается на текущей тренировке.
 * Сегодня было пусто — на последнем дне, и переезжает на «Текущую», когда тренировка началась.
 */
object ProtocolWindow {
    data class Opening(val current: Boolean, val day: Long?, val autoDay: Long?)

    fun opening(trainingStart: Long?, hasCurrentItems: Boolean, boardNotEmpty: Boolean, latestDay: Long?): Opening {
        val started = trainingStart != null
        val hasCurrent = if (started) hasCurrentItems else boardNotEmpty
        if (hasCurrent || started) return Opening(true, null, null)
        return Opening(false, latestDay, latestDay)
    }

    fun follow(
        opening: Opening,
        userMoved: Boolean,
        trainingStart: Long?,
        trainingLive: Boolean,
        hasCurrentItems: Boolean,
        boardNotEmpty: Boolean,
    ): Opening {
        val auto = opening.autoDay ?: return opening
        if (userMoved || opening.current || opening.day != auto) return opening.copy(autoDay = null)
        val started = trainingStart != null
        val hasCurrent = if (started) hasCurrentItems || trainingLive else boardNotEmpty
        if (!hasCurrent) return opening
        return Opening(true, null, null)
    }

    /** Части дня режутся по выбранному виду. «Все» — по всем результатам дня. */
    fun partTimes(rows: List<ProtocolEntry>, mode: String): List<Long> {
        val pool = if (mode == "Все") rows else rows.filter { it.mode == mode }
        return pool.filter { it.bib != Cmd.TRIAL_BIB }.map { it.at }
    }
}

/** «Invalid action» после #T или #n пульта — карточка на две минуты. */
object PultRefusal {
    const val CARD_MS = 120_000L

    fun isPult(pultText: String?, pultAt: Long?, phoneAt: Long, now: Long): Boolean {
        if (pultText == null || pultAt == null) return false
        if (now - pultAt >= 4_000) return false
        val text = pultText.trim().lowercase()
        if (text != "#t" && !text.startsWith("#n")) return false
        return phoneAt < pultAt
    }

    fun visible(refusedAt: Long?, now: Long): Boolean =
        refusedAt != null && now - refusedAt in 0 until CARD_MS
}

/**
 * Повторный выбор того же режима трассу не чистит.
 * «СТАРТ» закрывается только после сброса тех, кто реально был на трассе.
 */
object ModeChoice {
    data class Step(val applyVariant: Boolean, val clearCourse: Boolean, val holdMs: Long, val send: Boolean)

    fun step(
        same: Boolean,
        sensorMode: Int?,
        want: Int,
        courseEmpty: Boolean,
        watching: Boolean,
        switching: Boolean,
        commands: Int = 0,
    ): Step {
        if (switching) return Step(false, false, 0, false)
        val sensorDiffers = sensorMode != null && sensorMode != want
        if (same && !sensorDiffers) return Step(false, false, 0, false)
        // «Я смотрю» снимает людей с трассы у себя и датчику ничего не шлёт.
        if (watching) return Step(!same, !same, 0, false)
        val clear = !same && !courseEmpty
        val send = !same || sensorDiffers
        if (send && !courseEmpty && same) return Step(false, false, 0, false)
        // После сброса датчик занят 3 с, затем уходит пачка команд. «СТАРТ» закрыт всё это время.
        val hold = if (clear) lockMs(commands) else 0L
        return Step(!same, clear, hold, send && (courseEmpty || clear))
    }

    /** 3 с после сброса и хвост пачки: 0,4 с между командами и 0,5 с после последней. */
    fun lockMs(commands: Int): Long = 3_000L + 400L * maxOf(0, commands - 1) + 500L
}

/** Ролик трассы: снять заезд, зафиксировать пару, открыть со строки протокола и показать скорость. */
object CourseRuns {
    const val METERS = 30.0
    private const val SLACK_MS = 15_000L

    data class Clip(val file: String, val bib: Int?, val start: Long, val end: Long)

    fun overlaps(clip: Clip, row: ProtocolEntry): Boolean {
        val bib = row.bib
        if (clip.bib != null && bib != null && clip.bib != bib) return false
        val finish = row.at
        val began = row.seconds?.let { finish - (it * 1000.0).toLong() } ?: finish
        val left = maxOf(clip.start - SLACK_MS, began)
        val right = minOf(clip.end + SLACK_MS, finish)
        return right > left
    }

    fun match(clips: List<Clip>, row: ProtocolEntry): Clip? =
        clips.filter { overlaps(it, row) }.maxByOrNull { it.end - it.start }

    fun lock(first: String, second: String): Pair<String, String>? =
        if (first.isBlank() || second.isBlank() || first == second) null else first to second

    fun kmh(seconds: Double?, meters: Double = METERS): Double? {
        if (seconds == null || seconds <= 0.0 || !seconds.isFinite() || meters <= 0.0) return null
        val speed = meters / seconds * 3.6
        return speed.takeIf { it.isFinite() }
    }

    fun speedLine(seconds: Double?, meters: Double = METERS): String? {
        val speed = kmh(seconds, meters) ?: return null
        return "%.2f км/ч".format(java.util.Locale.ROOT, speed)
    }
}

/** Короткий текст сессии с другого телефона: кто на трассе и последние финиши. */
object SessionGlance {
    data class Card(val title: String, val course: List<Int>, val results: List<Pair<Int?, String>>)

    fun card(json: String): Card? {
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return null
        val title = root.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty().ifBlank { "Тренировка" }
        val course = root.getAsJsonArray("onCourse")?.mapNotNull { item ->
            runCatching { item.asJsonObject.get("bib")?.asInt }.getOrNull()
        }.orEmpty()
        val results = root.getAsJsonArray("results")?.mapNotNull { item ->
            val row = item.asJsonObject
            val bib = row.get("athlete")?.takeIf { !it.isJsonNull }?.asInt
            val text = row.get("text")?.asString.orEmpty()
            if (text.isBlank() && bib == null) null else bib to text
        }.orEmpty()
        return Card(title, course, results)
    }

    fun lines(json: String): String {
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return "Сессия ещё не открылась"
        val title = root.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty().ifBlank { "Тренировка" }
        val course = root.getAsJsonArray("onCourse")?.mapNotNull { item ->
            item.asJsonObject.get("bib")?.asInt
        }.orEmpty()
        val results = root.getAsJsonArray("results")?.map { it.asJsonObject }.orEmpty()
        val riding = if (course.isEmpty()) "На трассе никого" else "На трассе: " + course.joinToString(", ") { "№ ${Cmd.pad(it, 3)}" }
        val finishes = results.take(12).joinToString("\n") { row ->
            val bib = row.get("athlete")?.takeIf { !it.isJsonNull }?.asInt
            val text = row.get("text")?.asString.orEmpty()
            "${bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "—"}  $text"
        }
        return listOf(title, riding, finishes).filter { it.isNotBlank() }.joinToString("\n")
    }
}

/** CSV попыток показанной тренировки: номер, имя, попытки, лучшее и худшее. */
object AttemptCsv {
    fun text(
        rows: List<ProtocolEntry>,
        athlete: (Int) -> Athlete?,
        date: String,
        discipline: String,
        conditions: String,
    ): String {
        val usable = rows.filter { it.bib != Cmd.TRIAL_BIB }
        val board = TrainingBoard.of(usable) { bib -> athlete(bib)?.name }
        val byBib = LinkedHashMap<Int?, MutableList<ProtocolEntry>>()
        usable.sortedBy { it.at }.forEach { row -> byBib.getOrPut(row.bib) { ArrayList() }.add(row) }
        val attempts = byBib.values.maxOfOrNull { it.size } ?: 0
        val out = ArrayList<String>()
        out += "Тренировка;$date;$discipline"
        if (conditions.isNotBlank()) out += "Условия;" + conditions.replace(';', ',')
        out += "Спортсменов;${board.athleteCount};Попыток;${board.attempts};Финишей;${board.times.size};Сходов (DNF);${board.dnf}"
        out += ""
        val head = listOf("Номер", "Фамилия Имя", "Год рождения", "Пол", "Разряд", "Клуб") +
            (1..attempts).map { "Попытка $it, с" } +
            listOf("Лучшее, с", "Худшее, с", "Среднее, с", "Сумма 2 лучших, с", "Финишей", "DNF")
        out += head.joinToString(";")
        for (person in board.people) {
            val who = person.bib?.let(athlete)
            val list = byBib[person.bib].orEmpty()
            val cells = ArrayList<String>()
            cells += person.bib?.let { Cmd.pad(it, 3) } ?: "без номера"
            cells += (who?.name ?: person.name.orEmpty()).replace(';', ',')
            cells += who?.birthYear?.takeIf { it > 0 }?.toString().orEmpty()
            cells += who?.gender?.mark.orEmpty()
            cells += who?.rank.orEmpty().replace(';', ',')
            cells += who?.club.orEmpty().replace(';', ',')
            for (index in 0 until attempts) {
                val row = list.getOrNull(index)
                cells += when {
                    row == null -> ""
                    TrainingBoard.countingSeconds(row) != null -> ru(row.seconds!!)
                    else -> row.display.replace(';', ',')
                }
            }
            val worst = person.times.maxOrNull()
            cells += ru(person.best)
            cells += ru(worst)
            cells += ru(person.average)
            cells += ru(person.twoRunSum)
            cells += person.times.size.toString()
            cells += person.dnf.toString()
            out += cells.joinToString(";")
        }
        return out.joinToString("\n")
    }

    private fun ru(seconds: Double?): String {
        if (seconds == null || !seconds.isFinite()) return ""
        val cs = floor(seconds.coerceAtLeast(0.0) * 100 + 0.00001).toInt()
        return "%d,%02d".format(cs / 100, cs % 100)
    }
}
