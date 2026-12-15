package ru.fotofinish.splittime.protocol

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.roundToInt

/** Заставка и первый запуск, как `SplashView` / `OnboardingView`. */
object FirstRun {
    const val MIN_MS = 1_500L
    const val MAX_MS = 3_000L
    const val PREF = "onboarding.done"
    const val TITLE = "СПЛИТТАЙМ SBL"

    val pages: List<Pair<String, String>> = listOf(
        "Хронометраж тренировок" to
            "Датчик на старте и датчик на финише засекают время.\n" +
            "Мост передаёт его на телефон: здесь номера, протокол, статистика и видео.\n" +
            "Родители видят результаты онлайн — по QR-коду или в Telegram.",
        "Как подключить" to
            "Включите мост и датчики.\n" +
            "Телефон → Настройки → Wi-Fi → «SplitTimeSBL», пароль skiliberty. «Нет интернета» — это нормально.\n" +
            "Вернитесь в приложение и пройдите «Подключение по шагам», а перед стартом — «Пробный заезд».",
        "Второй телефон" to
            "Подключите его к той же сети моста — второй мост не нужен.\n" +
            "Выберите роль: «На финише» или «Я смотрю». Старты даёт ведущий телефон — тот, что начал тренировку.\n" +
            "Править протокол с финиша можно с разрешения старта: телефон спросит один раз.",
    )

    /** Пока мост ещё ищет датчик, заставка держится до трёх секунд. */
    fun waiting(bridgeTitle: String): Boolean =
        bridgeTitle.startsWith("Состояние моста уточняется") || bridgeTitle.startsWith("Мост ищет")

    fun hide(elapsedMs: Long, bridgeTitle: String): Boolean {
        if (elapsedMs < MIN_MS) return false
        if (!waiting(bridgeTitle)) return true
        return elapsedMs >= MAX_MS
    }
}

/** Табло зрителя: лучшее время номера, без DSQ. Android показывает его на весь экран. */
object BoardRank {
    fun ranking(items: List<ProtocolEntry>): List<ProtocolEntry> {
        val kept = items.filter { it.countsOnBoard() && it.seconds != null && !it.demo }
        val named = kept.filter { it.bib != null }
            .groupBy { it.bib }
            .map { (_, rows) -> rows.minBy { it.seconds ?: Double.MAX_VALUE } }
        val anon = kept.filter { it.bib == null }
        return (named + anon).sortedBy { it.seconds }
    }
}

/** Кнопки терминала — те же команды, что `TerminalView`. Новых команд нет. */
object TerminalBook {
    val quick: List<String> = listOf(
        "#T", "#c", "#l", "#e", "#v", "#u", "#f00", "#f01", "#f02", "#f03", "#f04", "#ah", "#aa", "@status", "@scan",
    )
    const val EMPTY = "Здесь будут команды и ответы датчика"
    const val PLACEHOLDER = "Команда, например #n005"
    val boards: List<ScoreboardPlace> = listOf(ScoreboardPlace.NONE, ScoreboardPlace.FINISH, ScoreboardPlace.START)
}

/** Сравнение: место по лучшему времени, разрыв от лидера, без времени — в конце. */
object AthleteCompare {
    data class Attempt(val seconds: Double?, val dnf: Boolean, val dns: Boolean = false)

    data class Row(
        val bib: Int,
        val place: Int?,
        val best: Double?,
        val gap: Double?,
        val tries: Int,
        val average: Double?,
        val spread: Double?,
        val dnf: Int,
    )

    fun rows(selected: Map<Int, List<Attempt>>): List<Row> {
        val built = selected.map { (bib, attempts) ->
            val times = attempts.mapNotNull { it.seconds }
            val best = times.minOrNull()
            val average = if (times.isEmpty()) null else times.average()
            Row(
                bib = bib,
                place = null,
                best = best,
                gap = null,
                tries = attempts.count { !it.dns },
                average = average,
                spread = deviation(times, average),
                dnf = attempts.count { it.dnf },
            )
        }
        val timed = built.filter { it.best != null }.sortedWith(compareBy({ it.best }, { it.bib }))
        val leader = timed.firstOrNull()?.best
        var place = 0
        var shown = 0
        var previous: Double? = null
        val ranked = timed.map { row ->
            shown += 1
            val best = row.best ?: return@map row
            if (previous == null || abs(best - previous!!) >= 0.0005) place = shown
            previous = best
            row.copy(place = place, gap = if (leader == null) null else best - leader)
        }
        val rest = built.filter { it.best == null }.sortedBy { it.bib }
        return ranked + rest
    }

    /** График «Время по попыткам» есть, если хотя бы у одного выбранного больше одной попытки со временем. */
    fun showsGraph(times: Iterable<List<Double>>): Boolean = times.any { it.size > 1 }

    /**
     * Линии графика: каждая попытка со временем, в том числе единственная точка.
     * Серия без времени не рисуется.
     */
    fun chartSeries(lines: List<Pair<String, List<Double>>>): List<Pair<String, List<Double>>> =
        lines.map { (label, times) -> label to times.filter { it.isFinite() } }.filter { it.second.isNotEmpty() }

    /** Номера попыток на оси, как автоматические метки: все, пока их не больше восьми. */
    fun attemptAxis(count: Int): List<Int> {
        if (count <= 0) return emptyList()
        if (count == 1) return listOf(1)
        if (count <= 8) return (1..count).toList()
        val step = ((count - 1) / 7).coerceAtLeast(1)
        val ticks = ArrayList<Int>()
        var mark = 1
        while (mark < count) {
            ticks += mark
            mark += step
        }
        if (ticks.last() != count) ticks += count
        return ticks
    }

    /** Выборочное стандартное отклонение, как `AthleteStats.spread`. */
    fun deviation(times: List<Double>, average: Double?): Double? {
        if (times.size < 2 || average == null) return null
        return kotlin.math.sqrt(times.sumOf { (it - average) * (it - average) } / (times.size - 1))
    }
}

/** Две трассы: оба списка, без демо, новые сверху, не больше 60. */
object TwoCoursesMerge {
    data class Line(val course: Int, val bib: Int?, val text: String, val at: Long, val demo: Boolean)

    fun rows(first: List<Line>, second: List<Line>, limit: Int = 60): List<Line> {
        val a = first.map { it.copy(course = 1) }
        val b = second.map { it.copy(course = 2) }
        return (a + b).filter { !it.demo }.sortedByDescending { it.at }.take(limit)
    }

    private data class File(
        val results: List<Row>? = null,
    )

    private data class Row(
        val athlete: Int? = null,
        val text: String? = null,
        val demo: Boolean = false,
        val date: Long = 0,
    )

    data class Side(val course: Int, val title: String, val coach: String, val onCourse: Int, val rows: List<Line>)

    data class View(val sides: List<Side>, val rows: List<Line>)

    fun side(json: String, course: Int): Side {
        val root = runCatching { com.google.gson.JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return Side(course, "", "", 0, emptyList())
        val title = root.get("title")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val coach = root.get("coach")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val riding = root.getAsJsonArray("onCourse")?.size() ?: 0
        return Side(course, title, coach, riding, fromSession(json, course))
    }

    fun fromSession(json: String, course: Int): List<Line> {
        val file = runCatching { Gson().fromJson(json, File::class.java) }.getOrNull() ?: return emptyList()
        return file.results.orEmpty().map { row ->
            Line(course, row.athlete, row.text.orEmpty(), row.date, row.demo)
        }
    }
}

/** Код тренера → адреса сессии, как `CoachSessionCode.urls`. Сеть здесь не открывается. */
object SessionCodes {
    fun urls(input: String): List<String> {
        val s = input.trim()
        if (s.isEmpty()) return emptyList()
        val lower = s.lowercase()
        if (lower.startsWith("fotofinish://")) {
            val query = s.substringAfter("?", "")
            val items = query.split("&").mapNotNull { part ->
                val name = part.substringBefore("=")
                val value = part.substringAfter("=", "")
                if (name == "l" || name == "c") name to java.net.URLDecoder.decode(value, "UTF-8") else null
            }
            return items.filter { it.first == "l" }.map { it.second } + items.filter { it.first == "c" }.map { it.second }
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return listOf(if (s.substringBefore("?").endsWith(".json")) s else s.trimEnd('/') + "/session.json")
        }
        val words = s.split(" ").filter { it.isNotEmpty() }
        val addr = words.firstOrNull() ?: s
        val ip = addr.takeWhile { it != ':' && it != '/' && it != '?' }
        val octets = ip.split(".")
        if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
            val after = addr.drop(ip.length).dropWhile { it == ':' }
            val digits = after.takeWhile { it.isDigit() }
            val port = digits.ifEmpty { "8080" }
            val key = words.getOrNull(1)
            val base = "http://$ip:$port/session.json"
            return listOf(if (key.isNullOrBlank()) base else "$base?k=$key")
        }
        val parts = s.split("/")
        if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
            return listOf("https://storage.yandexcloud.net/${parts[0]}/coach/${parts[1]}.json")
        }
        return emptyList()
    }

    fun coachLink(pageUrl: String): String {
        val url = pageUrl.trim()
        if (url.isEmpty()) return ""
        val encoded = URLEncoder.encode(url, "UTF-8")
        return "fotofinish://coach?c=$encoded"
    }
}

/** Погода Open-Meteo. Разбор локальный; запрос делает только кнопка на экране условий. */
object WeatherNow {
    data class Now(
        val code: Int,
        val temperature: Double,
        val apparent: Double,
        val humidity: Int,
        val wind: Double,
        val gust: Double,
        val direction: Int,
        val snowfall: Double,
        val elevation: Double?,
    )

    fun url(latitude: Double, longitude: Double): String {
        val lat = "%.4f".format(java.util.Locale.ROOT, latitude)
        val lon = "%.4f".format(java.util.Locale.ROOT, longitude)
        return "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,cloud_cover," +
            "wind_speed_10m,wind_gusts_10m,wind_direction_10m,snowfall&wind_speed_unit=ms&timezone=auto"
    }

    fun parse(json: String): Now? {
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return null
        val current = root.getAsJsonObject("current") ?: return null
        return Now(
            code = current.get("weather_code")?.asInt ?: return null,
            temperature = current.get("temperature_2m")?.asDouble ?: return null,
            apparent = current.get("apparent_temperature")?.asDouble ?: current.get("temperature_2m").asDouble,
            humidity = current.get("relative_humidity_2m")?.asInt ?: 0,
            wind = current.get("wind_speed_10m")?.asDouble ?: 0.0,
            gust = current.get("wind_gusts_10m")?.asDouble ?: 0.0,
            direction = current.get("wind_direction_10m")?.asInt ?: 0,
            snowfall = current.get("snowfall")?.asDouble ?: 0.0,
            elevation = root.get("elevation")?.asDouble,
        )
    }

    fun describe(code: Int): String = when (code) {
        0 -> "ясно"
        1 -> "преимущественно ясно"
        2 -> "переменная облачность"
        3 -> "пасмурно"
        45, 48 -> "туман"
        51, 53, 55 -> "морось"
        56, 57 -> "ледяная морось"
        61, 63, 65 -> "дождь"
        66, 67 -> "ледяной дождь"
        71 -> "небольшой снег"
        73 -> "снег"
        75 -> "сильный снегопад"
        77 -> "снежная крупа"
        80, 81, 82 -> "ливень"
        85, 86 -> "снегопад"
        95 -> "гроза"
        96, 99 -> "гроза с градом"
        else -> "код $code"
    }

    fun compass(degrees: Int): String {
        val names = listOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
        val index = ((degrees % 360 + 360) % 360 / 45.0).roundToInt() % 8
        return names[index]
    }

    fun temperatureText(now: Now): String {
        val temp = degrees(now.temperature)
        if (abs(now.apparent - now.temperature) < 2.0) return temp
        return "$temp, ощущается ${degrees(now.apparent)}"
    }

    private fun degrees(value: Double): String =
        if (value >= 0) "${value.roundToInt()} °C" else "−${kotlin.math.abs(value).roundToInt()} °C"

    fun weatherText(now: Now): String {
        val parts = ArrayList<String>()
        parts += describe(now.code)
        if (now.snowfall >= 0.1) parts += "снег %.1f см/ч".format(java.util.Locale.ROOT, now.snowfall)
        parts += "ветер %.0f м/с %s".format(java.util.Locale.ROOT, now.wind, compass(now.direction))
        if (now.gust >= now.wind + 3) parts += "порывы %.0f м/с".format(java.util.Locale.ROOT, now.gust)
        parts += "влажность ${now.humidity}%"
        return parts.joinToString(", ")
    }
}

/** Причина DSQ, как `DSQSheet`. Время не стирается: это тот же `setDsq`. */
object DsqReason {
    val presets: List<String> = listOf(
        "Пропуск ворот",
        "Неправильное прохождение ворот",
        "Фальстарт",
        "Помощь посторонних",
        "Снаряжение не по правилам",
        "Другое",
    )

    fun text(reason: String, gate: Int, custom: String): String? {
        if (reason == "Другое") return custom.trim().ifEmpty { null }
        if (reason.contains("ворот") && gate > 0) return "$reason $gate"
        return reason
    }
}

/**
 * Старт-лист из текста: порядок строк файла — порядок старта.
 * Заголовок без номера пропускается. xlsx сюда не читается.
 */
object StartList {
    fun athletes(text: String, year: Int = java.time.LocalDate.now().year): List<Athlete> {
        val years = Athlete.validYears(year)
        val out = ArrayList<Athlete>()
        val seen = HashSet<Int>()
        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            val parts = when {
                line.contains('\t') -> line.split('\t')
                line.contains(';') -> line.split(';')
                line.contains(',') -> line.split(',')
                else -> line.split(' ').filter { it.isNotEmpty() }
            }.map { it.trim() }
            val bib = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull()
            if (bib == null) continue
            val born = parts.getOrNull(3)?.filter { it.isDigit() }?.toIntOrNull()
            val gender = parts.getOrNull(4)?.let { Gender.parse(it) }
            if (parts.size < 5 || bib !in 1..998 || born == null || born !in years || gender == null) continue
            if (bib in seen) continue
            val athlete = Athlete(
                bib = bib,
                lastName = parts[1],
                firstName = parts[2],
                birthYear = born,
                gender = gender,
                rank = parts.getOrNull(5).orEmpty(),
                club = parts.getOrNull(6).orEmpty(),
            ).trimmed()
            if (!athlete.complete) continue
            seen += bib
            out += athlete
        }
        return out
    }
}
