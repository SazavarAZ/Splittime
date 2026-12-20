package ru.fotofinish.splittime.protocol

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlin.math.floor
import kotlin.math.pow

/**
 * Разбор потока моста. Соответствует iOS `LineSplitter`, `BridgeMessage`, `SensorReply`,
 * `SensorConfig`, `TimeParser` и `ResultDetector` в FotoFinish/Protocol.swift.
 * Хвост без перевода строки по Wi-Fi не считается строкой, пока не пройдёт 3 с
 * (на iOS `tailFlushDelay(wifi: true)`).
 */
class LineSplitter {
    private var buffer = ByteArray(0)
    val hasPending: Boolean get() = buffer.isNotEmpty()

    fun append(data: ByteArray): List<String> {
        if (data.isEmpty()) return emptyList()
        buffer += data
        val out = ArrayList<String>()
        while (true) {
            val idx = buffer.indexOfFirst { it == 0x0A.toByte() || it == 0x0D.toByte() }
            if (idx < 0) break
            val line = buffer.copyOfRange(0, idx)
            buffer = buffer.copyOfRange(idx + 1, buffer.size)
            out += linesFrom(line)
        }
        return out
    }

    fun flush(): List<String> {
        val rest = buffer
        buffer = ByteArray(0)
        return linesFrom(rest)
    }

    companion object {
        private val bridgeTokens = listOf(
            "@state ", "@dev ", "@scan ", "@err ", "@ok ", "@auth ", "@help",
            "@rec ", "@logged ", "@log ", "@loginfo ", "@pong", "@wifi ",
            "@pult ", "@bat ", "@warn ", "@ts ", "@operator ",
        )

        fun linesFrom(data: ByteArray): List<String> {
            if (data.isEmpty()) return emptyList()
            val text = decode(data).trim { it.isWhitespace() || it.code < 0x20 }
            if (text.isEmpty()) return emptyList()
            return splitGlued(text)
        }

        fun decode(data: ByteArray): String {
            val utf8 = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return try {
                utf8.decode(ByteBuffer.wrap(data)).toString()
            } catch (_: CharacterCodingException) {
                String(data, Charset.forName("windows-1251"))
            }
        }

        fun splitGlued(text: String): List<String> {
            var cut: Int? = null
            for (token in bridgeTokens) {
                var from = 0
                while (true) {
                    val at = text.indexOf(token, from)
                    if (at < 0) break
                    if (at > 0) {
                        if (cut == null || at < cut) cut = at
                        break
                    }
                    from = at + 1
                }
            }
            val at = cut ?: return listOf(text)
            val left = text.substring(0, at).trim()
            val right = text.substring(at)
            return (if (left.isEmpty()) emptyList() else listOf(left)) + splitGlued(right)
        }
    }
}

data class BridgeDevice(val mac: String, val rssi: Int, val name: String)

sealed class BridgeSensorState {
    data object Unknown : BridgeSensorState()
    data class Connecting(val target: String) : BridgeSensorState()
    data class Connected(val target: String) : BridgeSensorState()
    data class Disconnected(val target: String) : BridgeSensorState()
    data class Paused(val target: String) : BridgeSensorState()

    val title: String
        get() = when (this) {
            Unknown -> "Состояние моста уточняется…"
            is Connecting -> "Мост ищет датчик $target…"
            is Connected -> "Датчик подключён к мосту ($target)"
            is Disconnected -> "Мост ищет датчик $target…"
            is Paused -> "Мост отключён от датчика $target"
        }

    val targetOrNull: String?
        get() = when (this) {
            Unknown -> null
            is Connecting -> target.ifEmpty { null }
            is Connected -> target.ifEmpty { null }
            is Disconnected -> target.ifEmpty { null }
            is Paused -> target.ifEmpty { null }
        }

    val isConnected: Boolean get() = this is Connected
}

data class BridgeRecord(
    val seq: Int,
    val epochMs: Long?,
    val athlete: Int?,
    val text: String,
)

data class BridgeBattery(val millivolts: Int, val charging: Boolean) {
    val percent: Int
        get() {
            val table = listOf(
                4150 to 100, 4050 to 90, 3970 to 80, 3880 to 65, 3800 to 50,
                3740 to 40, 3680 to 30, 3620 to 20, 3550 to 10, 3450 to 5, 3300 to 0,
            )
            if (millivolts >= table[0].first) return 100
            for (i in 1 until table.size) {
                if (millivolts >= table[i].first) {
                    val (v1, p1) = table[i - 1]
                    val (v0, p0) = table[i]
                    return p0 + (p1 - p0) * (millivolts - v0) / maxOf(1, v1 - v0)
                }
            }
            return 0
        }

    val isLow: Boolean get() = !charging && percent < 15

    val text: String
        get() = "%d%% · %.2f В".format(java.util.Locale.ROOT, percent, millivolts / 1000.0) + if (charging) " · заряжается" else ""
}

sealed class BridgeMessage {
    data class State(val state: BridgeSensorState) : BridgeMessage()
    data object ScanStarted : BridgeMessage()
    data class ScanFinished(val count: Int) : BridgeMessage()
    data class Device(val device: BridgeDevice) : BridgeMessage()
    data class Error(val text: String) : BridgeMessage()
    data class Ok(val text: String) : BridgeMessage()
    data object AuthOk : BridgeMessage()
    data object AuthFailed : BridgeMessage()
    data object AuthRequired : BridgeMessage()
    data class Record(val record: BridgeRecord) : BridgeMessage()
    data class Logged(val seq: Int, val text: String?) : BridgeMessage()
    data class LogDone(val count: Int, val last: Int) : BridgeMessage()
    data class LogInfo(val last: Int, val used: Int, val total: Int, val id: String?) : BridgeMessage()
    data object Pong : BridgeMessage()
    data class Wifi(val info: String) : BridgeMessage()
    data class Pult(val payload: String) : BridgeMessage()
    data class Battery(val battery: BridgeBattery?) : BridgeMessage()
    data class OperatorRequest(val who: String?) : BridgeMessage()
    data class Stamp(val ms: Long) : BridgeMessage()
    data class Warning(val text: String) : BridgeMessage()
    data class Other(val line: String) : BridgeMessage()

    companion object {
        fun parse(line: String): BridgeMessage? {
            if (!line.startsWith("@")) return null
            val parts = line.split(' ', limit = 4).filter { it.isNotEmpty() }
            val head = parts.firstOrNull() ?: return null
            val arg1 = parts.getOrNull(1).orEmpty()
            val tail = if (parts.size > 2) parts.drop(2).joinToString(" ") else ""
            return when (head) {
                "@state" -> State(
                    when (arg1) {
                        "connected" -> BridgeSensorState.Connected(tail)
                        "connecting" -> BridgeSensorState.Connecting(tail)
                        "paused" -> BridgeSensorState.Paused(tail)
                        else -> BridgeSensorState.Disconnected(tail)
                    }
                )
                "@scan" -> if (arg1 == "start") ScanStarted else ScanFinished(parts.getOrNull(2)?.toIntOrNull() ?: 0)
                "@dev" -> {
                    if (parts.size < 3) Other(line)
                    else Device(
                        BridgeDevice(
                            mac = parts[1],
                            rssi = parts[2].toIntOrNull() ?: -100,
                            name = parts.getOrNull(3) ?: "?",
                        )
                    )
                }
                "@pult" -> Pult(line.removePrefix("@pult").trim())
                "@operator" -> {
                    if (arg1 != "request") Other(line)
                    else OperatorRequest(if (tail == "cancel" || tail.isEmpty()) null else tail)
                }
                "@err" -> Error(line.removePrefix("@err").trim())
                "@ok" -> Ok(line.removePrefix("@ok").trim())
                "@auth" -> when (arg1) {
                    "ok" -> AuthOk
                    "fail" -> AuthFailed
                    "required" -> AuthRequired
                    else -> Other(line)
                }
                "@rec" -> {
                    val p = line.split(' ', limit = 5).filter { it.isNotEmpty() }
                    val seq = p.getOrNull(1)?.toIntOrNull()
                    val ms = p.getOrNull(2)?.toLongOrNull()
                    if (p.size != 5 || seq == null || ms == null) Other(line)
                    else Record(
                        BridgeRecord(
                            seq = seq,
                            epochMs = if (ms > 0) ms else null,
                            athlete = p[3].toIntOrNull(),
                            text = p[4],
                        )
                    )
                }
                "@logged" -> {
                    val p = line.split(' ', limit = 3).filter { it.isNotEmpty() }
                    val seq = arg1.toIntOrNull() ?: return Other(line)
                    Logged(seq, p.getOrNull(2))
                }
                "@log" -> {
                    if (arg1 != "done") Other(line)
                    else {
                        val p = line.split(' ').filter { it.isNotEmpty() }
                        LogDone(p.getOrNull(2)?.toIntOrNull() ?: 0, p.getOrNull(3)?.toIntOrNull() ?: 0)
                    }
                }
                "@pong" -> Pong
                "@warn" -> Warning(line.removePrefix("@warn").trim())
                "@ts" -> arg1.toLongOrNull()?.let { Stamp(it) } ?: Other(line)
                "@bat" -> {
                    if (arg1 == "none") Battery(null)
                    else {
                        val mv = arg1.replace("mV", "").toIntOrNull()
                        if (mv == null) Battery(null) else Battery(BridgeBattery(mv, tail.contains("charging")))
                    }
                }
                "@wifi" -> Wifi(line.removePrefix("@wifi").trim())
                "@loginfo" -> {
                    val p = line.split(' ').filter { it.isNotEmpty() }
                    if (p.size < 4) Other(line)
                    else LogInfo(
                        last = p[1].toIntOrNull() ?: 0,
                        used = p[2].toIntOrNull() ?: 0,
                        total = p[3].toIntOrNull() ?: 0,
                        id = p.getOrNull(4)?.uppercase(),
                    )
                }
                else -> Other(line)
            }
        }
    }
}

data class SensorConfig(
    val group: String? = null,
    val number: Int? = null,
    val total: Int? = null,
    val version: String? = null,
    val board: Int? = null,
    val battery: Double? = null,
    val mode: Int? = null,
    val isAuto: Boolean? = null,
    val displayTime: Int? = null,
    val external: Int? = null,
    val segments: Int? = null,
    val splits: Int? = null,
    val contacts: Int? = null,
) {
    val isStart: Boolean get() = number == 1
    val idText: String? get() = if (number != null && total != null) "$number из $total" else null
    val roleTitle: String
        get() {
            val n = number ?: return "датчик"
            val t = total ?: return "датчик"
            return when {
                t == 1 -> "старт и финиш"
                n == 1 -> "СТАРТ"
                n == t -> "ФИНИШ"
                else -> "промежуточный"
            }
        }
    val boardTitle: String?
        get() = when (board) {
            0 -> "нет"
            1 -> "в конце цепочки"
            2 -> "в начале цепочки"
            3 -> "в начале и в конце"
            else -> null
        }

    companion object {
        fun parse(line: String): SensorConfig? {
            val t = line.trim()
            if (!t.startsWith("z:", ignoreCase = true)) return null
            var c = SensorConfig()
            for (field in t.drop(2).split('_')) {
                val kv = field.split('=', limit = 2).map { it.trim() }
                if (kv.size != 2) continue
                val v = kv[1]
                c = when (kv[0]) {
                    "!" -> c.copy(group = v)
                    "i" -> parseId(v)?.let { c.copy(number = it.first, total = it.second) } ?: c
                    "ver" -> c.copy(version = v)
                    "b" -> c.copy(board = v.toIntOrNull())
                    "Vbat" -> c.copy(battery = v.replace(',', '.').toDoubleOrNull())
                    "p" -> c.copy(displayTime = v.toIntOrNull())
                    "o" -> c.copy(external = v.toIntOrNull())
                    "h" -> c.copy(segments = v.toIntOrNull())
                    "f" -> c.copy(mode = v.toIntOrNull())
                    "a" -> c.copy(isAuto = v == "a")
                    "y" -> c.copy(splits = v.toIntOrNull())
                    "j" -> c.copy(contacts = v.toIntOrNull())
                    else -> c
                }
            }
            return c
        }

        /** «2-2» → (2, 2). Одна буква A–F — номер 10–15, две цифры — обычное число: «12-15» это 12 из 15, не 18 из 21. */
        fun parseId(s: String): Pair<Int, Int>? {
            val p = s.split('-')
            if (p.size != 2) return null
            val n = idNumber(p[0]) ?: return null
            val t = idNumber(p[1]) ?: return null
            return n to t
        }

        private fun idNumber(s: String): Int? = if (s.length == 1) s.toIntOrNull(16) else s.toIntOrNull()
    }
}

sealed class SensorReply {
    data class Finish(val seconds: Double) : SensorReply()
    data class Start(val number: Int?) : SensorReply()
    data class Split(val index: Int, val seconds: Double) : SensorReply()
    data class Config(val config: SensorConfig) : SensorReply()
    data class Id(val number: Int, val total: Int) : SensorReply()
    data class Battery(val volts: Double) : SensorReply()
    data class Version(val text: String) : SensorReply()
    data class Radio(val device: Int?, val rssi: Int, val snr: Double) : SensorReply()
    data object Ok : SensorReply()
    data object InvalidAction : SensorReply()
    data object Err1 : SensorReply()
    data object Err2 : SensorReply()
    data object Other : SensorReply()

    companion object {
        private val finRe = Regex(
            """^(?:fin|res)(?:\s*\d{1,3}(?=\s*:))?\s*:?\s*(\d{1,2})[-:.](\d{1,2})[-:.](\d{1,2})[-:.,](\d{1,3})""",
            RegexOption.IGNORE_CASE,
        )
        private val startRe = Regex("""^start\s*(\d+)?""", RegexOption.IGNORE_CASE)
        private val splitRe = Regex(
            """^(?:t|int\s*)(\d+)\s*:\s*(\d{1,2})[-:.](\d{1,2})[-:.](\d{1,2})[-:.,](\d{1,3})""",
            RegexOption.IGNORE_CASE,
        )
        private val radioRe = Regex(
            """^(?:\((\d+)\))?\s*rssi\s*:\s*(-?\d+)\s*snr\s*:\s*(-?\d+(?:[.,]\d+)?)\s*(?:\((\d+)\))?""",
            RegexOption.IGNORE_CASE,
        )
        private val numRe = Regex("""^num\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
        private val numFinRe = Regex("""(?:fin|res)\s*\d{0,3}\s*:""", RegexOption.IGNORE_CASE)

        fun parse(line: String): SensorReply {
            val t = line.trim()
            val lower = t.lowercase()
            radioRe.find(t)?.let { m ->
                val device = (m.groupValues[1].ifEmpty { m.groupValues[4] }).toIntOrNull()
                val snr = m.groupValues[3].replace(',', '.').toDoubleOrNull() ?: 0.0
                return Radio(device, m.groupValues[2].toIntOrNull() ?: -120, snr)
            }
            finGroups(t)?.let { return Finish(clock(it)) }
            if (lower.startsWith("num")) {
                numFinRe.find(t)?.let { r ->
                    finGroups(t.substring(r.range.first))?.let { return Finish(clock(it)) }
                }
            }
            splitRe.find(t)?.let { m ->
                val g = m.groupValues.drop(1)
                if (g.size == 5) return Split(g[0].toIntOrNull() ?: 0, clock(g.drop(1)))
            }
            if (lower.startsWith("start")) {
                val n = startRe.find(t)?.groupValues?.getOrNull(1)?.toIntOrNull()
                return Start(n)
            }
            SensorConfig.parse(t)?.let { return Config(it) }
            if (lower.startsWith("i=")) {
                SensorConfig.parseId(t.drop(2))?.let { return Id(it.first, it.second) }
            }
            if (lower.startsWith("vbat")) {
                val v = t.dropWhile { it != '=' }.drop(1).trim().replace(',', '.')
                v.toDoubleOrNull()?.let { return Battery(it) }
            }
            if (lower.startsWith("ver=")) return Version(t.drop(4))
            return when (lower) {
                "ok" -> Ok
                "invalid action" -> InvalidAction
                "err1" -> Err1
                "err2" -> Err2
                else -> Other
            }
        }

        fun numBib(line: String): Int? {
            val m = numRe.find(line.trim()) ?: return null
            return m.groupValues.getOrNull(1)?.toIntOrNull()
        }

        private fun finGroups(t: String): List<String>? {
            val m = finRe.find(t) ?: return null
            val g = m.groupValues.drop(1)
            return if (g.size == 4 && g.all { it.isNotEmpty() }) g else null
        }

        private fun clock(g: List<String>): Double {
            val h = g[0].toDoubleOrNull() ?: 0.0
            val m = g[1].toDoubleOrNull() ?: 0.0
            val s = g[2].toDoubleOrNull() ?: 0.0
            val frac = (g[3].toDoubleOrNull() ?: 0.0) / 10.0.pow(g[3].length)
            return h * 3600 + m * 60 + s + frac
        }
    }
}

object TimeFormat {
    const val MAX_SECONDS = 86_400.0
    private const val SLACK_CS = 0.00001
    /** «Sum: 00:00:52:08» челнока и шорт-трека: четыре группы, последняя — сотые. Общий разбор брал первые три и терял их. */
    private val clock4 = Regex("""(?<!\d)(\d{1,2})[-:.](\d{1,2})[-:.](\d{1,2})[-:.,](\d{1,3})(?!\d)""")
    private val loose = Regex("""\d+(?::\d+){0,2}[.,]\d+|\d+(?::\d+){1,2}""")

    fun seconds(line: String): Double? {
        val parsed = SensorReply.parse(line)
        if (parsed is SensorReply.Finish) {
            return parsed.seconds.takeIf { it.isFinite() && it < MAX_SECONDS }
        }
        clock4.find(line)?.groupValues?.let { g ->
            val total = g[1].toInt() * 3600 + g[2].toInt() * 60 + g[3].toInt() + g[4].toInt() / 10.0.pow(g[4].length)
            return total.takeIf { it < MAX_SECONDS }
        }
        val m = loose.find(line) ?: return null
        var total = 0.0
        for (p in m.value.replace(',', '.').split(':')) {
            val v = p.toDoubleOrNull() ?: return null
            total = total * 60 + v
        }
        return total.takeIf { it.isFinite() && it < MAX_SECONDS }
    }

    fun formatGap(seconds: Double): String = if (seconds < 0.005) "—" else "+" + format(seconds)

    fun format(seconds: Double): String {
        val safe = when {
            !seconds.isFinite() -> 0.0
            seconds < 0 -> 0.0
            seconds > MAX_SECONDS -> MAX_SECONDS
            else -> seconds
        }
        val cs = floor(safe * 100 + SLACK_CS).toInt()
        val minutes = cs / 6000
        val rest = cs % 6000
        return if (minutes > 0) "%d:%02d.%02d".format(java.util.Locale.ROOT, minutes, rest / 100, rest % 100)
        else "%d.%02d".format(java.util.Locale.ROOT, rest / 100, rest % 100)
    }

    /** Среднее и медиана: округление до сотых, как `TimeParser.rounded`. */
    fun rounded(seconds: Double): String {
        val safe = seconds.coerceIn(0.0, MAX_SECONDS)
        return format(kotlin.math.round(safe * 100.0) / 100.0)
    }

    /** Строка датчика в его формате: 31.48 → «Fin: 00-00-31-48». */
    fun demoFin(seconds: Double): String {
        val cs = kotlin.math.round(seconds * 100).toInt().coerceAtLeast(0)
        return "Fin: %02d-%02d-%02d-%02d".format(java.util.Locale.ROOT, cs / 360000, (cs / 6000) % 60, (cs / 100) % 60, cs % 100)
    }
}

object ResultDetector {
    private val timePattern = Regex("""\d+[:.,]\d{2}""")

    fun looksLikeTime(line: String): Boolean {
        if (line.trim().startsWith("NUM", ignoreCase = true)) return false
        when (val reply = SensorReply.parse(line)) {
            is SensorReply.Finish -> return reply.seconds.isFinite() && reply.seconds < TimeFormat.MAX_SECONDS
            SensorReply.Other -> Unit
            else -> return false
        }
        val upper = line.uppercase()
        if (line.startsWith("@") || upper.startsWith("ERR") || upper.startsWith("TEST")) return false
        return timePattern.containsMatchIn(line) && TimeFormat.seconds(line) != null
    }

    fun isServiceCommand(cmd: String): Boolean {
        val c = cmd.lowercase()
        if (c.startsWith("?")) return true
        if (c == "#e" || c == "#v" || c == "#r") return true
        if (c.startsWith("#d") || c.startsWith("#w") || c.startsWith("#p") || c.startsWith("#h")) return true
        if (c.startsWith("#!") || c.startsWith("#i")) return true
        if (c.startsWith("#t") && c != "#t") return true
        return false
    }
}

/**
 * Хранилище опоры «@ts» между запусками. Ключи те же, что iOS `BridgeLineDelay`:
 * base, lastMs, at, confirmed, boot («адрес#включение»).
 */
interface DelayStore {
    fun long(key: String): Long?
    fun double(key: String): Double?
    fun boolean(key: String): Boolean
    fun string(key: String): String?
    fun putLong(key: String, value: Long)
    fun putDouble(key: String, value: Double)
    fun putBoolean(key: String, value: Boolean)
    fun putString(key: String, value: String)
    fun remove(key: String)
}

/** Память для тестов и для первого запуска без настроек. */
class MemoryDelayStore : DelayStore {
    private val longs = HashMap<String, Long>()
    private val doubles = HashMap<String, Double>()
    private val bools = HashMap<String, Boolean>()
    private val strings = HashMap<String, String?>()

    override fun long(key: String) = longs[key]
    override fun double(key: String) = doubles[key]
    override fun boolean(key: String) = bools[key] == true
    override fun string(key: String) = strings[key]
    override fun putLong(key: String, value: Long) { longs[key] = value }
    override fun putDouble(key: String, value: Double) { doubles[key] = value }
    override fun putBoolean(key: String, value: Boolean) { bools[key] = value }
    override fun putString(key: String, value: String) { strings[key] = value }
    override fun remove(key: String) {
        longs.remove(key); doubles.remove(key); bools.remove(key); strings.remove(key)
    }
}

/**
 * Опора «@ts» моста 2.8, как iOS `BridgeLineDelay`.
 * Задержка — сдвиг строки минус наименьший сдвиг. Опора подтверждена, когда две строки
 * с тем же наименьшим сдвигом пришли не одной пачкой (разнос не меньше 3 с).
 * Пока мост не назвал себя, прежняя опора не используется. Подтверждённая опора пишется
 * в [store] и возвращается после нового запуска, только если это тот же мост и то же включение.
 */
class LineDelay(private val store: DelayStore? = null) {
    data class Sample(val at: Long, val offset: Double)

    private val samples = ArrayDeque<Sample>()
    private val held = HashMap<String, List<Sample>>()
    private var lastMs: Long? = null
    private var pendingMs: Long? = null
    private var pendingAt: Long? = null
    private var boot: String? = null
    var lastStamped: Boolean = false
        private set
    var lastTrusted: Boolean = false
        private set

    init {
        val saved = store ?: null
        val at = saved?.long(KEY_AT)
        val base = saved?.double(KEY_BASE)
        val id = saved?.string(KEY_BOOT)
        if (saved != null && at != null && base != null && id != null &&
            System.currentTimeMillis() - at < WINDOW_MS
        ) {
            held[id] = if (saved.boolean(KEY_OK)) {
                listOf(Sample(at - CONFIRM_MS, base), Sample(at, base))
            } else {
                listOf(Sample(at, base))
            }
        }
    }

    fun connected() {
        val name = boot
        if (samples.isNotEmpty() && name != null) {
            held[name] = samples.toList()
            if (held.size > 4) {
                val oldest = held.minBy { it.value.lastOrNull()?.at ?: Long.MIN_VALUE }.key
                held.remove(oldest)
            }
        }
        samples.clear()
        boot = null
        lastMs = null
        pendingMs = null
        pendingAt = null
        lastStamped = false
        lastTrusted = false
    }

    /** Адрес платы и номер включения: «id#boot». Тот же мост в том же включении возвращает свою опору. */
    fun identified(id: String, now: Long) {
        if (boot != null && boot != id) samples.clear()
        if (boot != id) {
            held.remove(id)?.let { old ->
                val kept = (old + samples.toList()).filter { now - it.at <= WINDOW_MS }
                samples.clear()
                kept.forEach { samples.addLast(it) }
            }
        }
        boot = id
    }

    fun stamp(ms: Long, at: Long) {
        val previous = lastMs
        if (previous != null && ms + 500 < previous) {
            boot?.let { held.remove(it) }
            samples.clear()
            boot = null
            store?.remove(KEY_AT)
            store?.remove(KEY_BOOT)
        }
        lastMs = ms
        pendingMs = ms
        pendingAt = at
    }

    /** Момент, который надо считать приходом строки на мост. Без отметки — `at`. */
    fun lineArrived(at: Long): Long {
        lastStamped = false
        lastTrusted = false
        val ms = pendingMs ?: return at
        val stampedAt = pendingAt ?: return at
        pendingMs = null
        pendingAt = null
        if (at - stampedAt >= PENDING_MS) return at
        lastStamped = true
        val offset = at / 1000.0 - ms / 1000.0
        while (samples.isNotEmpty() && at - samples.first().at > WINDOW_MS) samples.removeFirst()
        val least = samples.minOfOrNull { it.offset }
        if (least != null && kotlin.math.abs(offset - least) > 3600) samples.clear()
        samples.addLast(Sample(at, offset))
        while (samples.size > 300) samples.removeFirst()
        val base = samples.minOf { it.offset }
        val near = samples.filter { it.offset - base < AGREE_S }
        if (near.size >= 2 && near.maxOf { it.at } - near.minOf { it.at } >= CONFIRM_MS) lastTrusted = true
        store?.let { saved ->
            saved.putDouble(KEY_BASE, base)
            saved.putDouble(KEY_MS, ms.toDouble())
            saved.putLong(KEY_AT, at)
            saved.putBoolean(KEY_OK, lastTrusted)
            val named = boot
            if (named != null) saved.putString(KEY_BOOT, named) else saved.remove(KEY_BOOT)
        }
        val delay = offset - base
        val delaySec = if (delay > MAX_DELAY_S) 0.0 else delay.coerceAtLeast(0.0)
        return at - (delaySec * 1000).toLong()
    }

    companion object {
        const val WINDOW_MS = 1_800_000L
        const val PENDING_MS = 60_000L
        const val CONFIRM_MS = 3_000L
        const val AGREE_S = 0.5
        const val MAX_DELAY_S = 120.0
        const val KEY_BASE = "bridgeDelay.base"
        const val KEY_MS = "bridgeDelay.lastMs"
        const val KEY_AT = "bridgeDelay.at"
        const val KEY_OK = "bridgeDelay.confirmed"
        const val KEY_BOOT = "bridgeDelay.boot"
    }
}
