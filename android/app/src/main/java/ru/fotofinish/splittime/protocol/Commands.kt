package ru.fotofinish.splittime.protocol

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Текстовые команды датчика — те же, что собирает iOS `Cmd` в FotoFinish/Commands.swift.
 * Мост ESP32 пересылает строки с «#» на датчик, а строки с «@» обрабатывает сам.
 */
object Cmd {
    const val sync = "#T"
    const val reset = "#c"
    const val laser = "#l"
    const val dnf = "#u"
    const val battery = "#e"
    const val version = "#v"
    const val radio = "#r"
    const val query = "?z"

    /** № 999 в приложении — пробный заезд, спортсмену его не дают. */
    const val TRIAL_BIB = 999

    fun date(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "#d" + DATE.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun time(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "#t" + TIME.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    fun group(n: Int) = "#!" + pad(n, 4)
    fun sensorId(number: Int, total: Int) = "#i$number-$total"

    /**
     * Сколько ждать после команды, прежде чем слать следующую. После смены номера (#i) датчик ещё 2 с отвечает на #f
     * «Invalid action», через 4 с принимает; после «Сброса» занят 2–3 с (живой датчик, прошивка 3.3, 20.12.2026).
     */
    fun pauseAfter(command: String): Long = when {
        command.startsWith("#i") -> 4_500L
        command == reset -> 3_000L
        else -> 400L
    }

    /** За сколько уйдёт вся пачка: паузы между командами, без хвоста после последней. */
    fun spanMs(commands: List<String>): Long = commands.dropLast(1).sumOf(::pauseAfter)

    fun board(code: Int) = "#b${code.coerceIn(0, 3)}"
    fun width(cm: Int) = "#w" + pad(cm, 3)
    fun mode(raw: Int) = "#f" + pad(raw, 2)
    fun segments(n: Int) = "#h" + pad(n, 2)
    fun auto(isAuto: Boolean) = if (isAuto) "#aa" else "#ah"
    fun splits(betweenSensors: Boolean) = if (betweenSensors) "#y1" else "#y0"
    fun displayTime(seconds: Int) = "#p" + pad(seconds, 2)
    fun athlete(bib: Int) = "#n" + pad(bib, 3)
    fun sensor(code: Int) = "#o$code"
    fun contacts(normallyOpen: Boolean) = if (normallyOpen) "#j1" else "#j0"

    fun pad(value: Int, width: Int): String {
        val s = value.coerceAtLeast(0).toString()
        return if (s.length >= width) s else "0".repeat(width - s.length) + s
    }

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yy.MM.dd", java.util.Locale.ROOT)
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH.mm.ss", java.util.Locale.ROOT)
}

enum class LineEnding(val title: String, val suffix: String) {
    CRLF("CR+LF", "\r\n"),
    LF("LF", "\n"),
    CR("CR", "\r"),
    NONE("Нет", "");

    companion object {
        fun fromStored(raw: String?): LineEnding = entries.firstOrNull { it.name == raw } ?: CRLF
    }
}

/** «192.168.4.1» или «192.168.4.1:8888» — как WiFiLink.parse на iOS. */
fun parseBridgeAddress(text: String, defaultHost: String = DEFAULT_HOST, defaultPort: Int = DEFAULT_PORT): Pair<String, Int> {
    val t = text.trim()
    val colon = t.lastIndexOf(':')
    if (colon > 0) {
        val port = t.substring(colon + 1).toIntOrNull()
        val host = t.substring(0, colon)
        if (port != null && port in 1..65535 && host.isNotEmpty() && !host.contains(':')) {
            return host to port
        }
    }
    return (t.ifEmpty { defaultHost }) to defaultPort
}

const val DEFAULT_HOST = "192.168.4.1"
const val DEFAULT_PORT = 8888
const val BRIDGE_NAME = "FotoFinish-Bridge · Wi-Fi"
const val BONJOUR_TYPE = "_fotofinish._tcp"

enum class TimerMode(val raw: Int, val title: String, val subtitle: String) {
    CLASSIC(0, "Classic", "Классический старт/финиш"),
    SHUTTLE(1, "Shuttle", "Челночный бег"),
    SHORT_TRACK(2, "Short track", "Шорт-трек (один датчик в системе)"),
    PARALLEL(3, "Parallel", "Параллельный старт"),
    TURN(4, "Turn", "Последовательный старт");

    companion object {
        fun fromRaw(raw: Int?): TimerMode? = entries.firstOrNull { it.raw == raw }
    }
}

object ExternalSensor {
    val options: List<Pair<Int, String>> = listOf(
        1 to "Только оптический сенсор",
        2 to "Калитка с фиксацией",
        3 to "Калитка без фиксации",
        4 to "Стартовый пистолет",
        5 to "Оптический сенсор И калитка с фиксацией",
        6 to "Оптический сенсор И калитка без фиксации",
        7 to "Оптический сенсор ИЛИ калитка с фиксацией",
        8 to "Оптический сенсор ИЛИ калитка без фиксации",
        9 to "Выносной звуковой оповещатель",
        10 to "Штекер калитки в разъёме → калитка с фиксацией",
        11 to "Разъём свободен → оптический сенсор",
        12 to "Все датчики финишные (старт от калитки/пистолета)",
    )
}

/**
 * Заводской пароль моста, как `BLEManager.defaultBridgePassword` на iPhone.
 * Пустая сохранённая строка — то же, что ничего не сохранено: снова заводской.
 */
object BridgePassword {
    const val FACTORY = "skiliberty"

    fun load(saved: String?): String = saved?.takeIf { it.isNotEmpty() } ?: FACTORY
}

sealed interface PasswordChange {
    data object Sending : PasswordChange
    data object Done : PasswordChange
    /** Связь пропала до ответа: каким пароль остался, неизвестно. */
    data object LinkLost : PasswordChange
    data class Refused(val why: String) : PasswordChange
}

/** Ответ моста на `@setpass`. Любой другой «@ok» (на `@time`, «@wifi», чужую команду) смену пароля не подтверждает. */
object PasswordReply {
    fun accepted(line: String): Boolean = line.trim().removePrefix("@ok").trim().startsWith("пароль установлен") && line.trim().startsWith("@ok")

    fun refused(line: String): Boolean {
        val t = line.trim()
        return t.startsWith("@err") && listOf("парол", "оператор", "force", "@admin").any { t.contains(it) }
    }
}

fun maskSecrets(text: String, password: String = ""): String {
    var s = text.trim()
    if (password.length >= 4) s = s.replace(password, "•••••")
    val lower = s.lowercase()
    val heads = listOf("@auth ", "@setpass ", "@admin ", "@wifi appass ")
    for (head in heads) {
        if (lower.startsWith(head)) return s.substring(0, head.trimEnd().length) + " •••••"
    }
    if (lower.startsWith("@wifi sta ")) return "@wifi sta •••••"
    return s
}
