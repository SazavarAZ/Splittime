package ru.fotofinish.splittime.protocol

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Текст протокола в Windows-1251, как файл iOS `FederationProtocol.export`. Некодируемый символ — весь файл в UTF-8. */
object Windows1251 {
    private val charset: Charset = Charset.forName("windows-1251")

    fun encode(text: String): ByteArray {
        val encoder = charset.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            val buffer = encoder.encode(java.nio.CharBuffer.wrap(text))
            val out = ByteArray(buffer.remaining())
            buffer.get(out)
            out
        } catch (_: CharacterCodingException) {
            text.toByteArray(Charsets.UTF_8)
        }
    }
}

/** ZIP без сжатия, как iOS `ZipWriter`: фиксированные дата 01.01.2026 и флаг UTF-8 в именах. */
class StoredZip {
    private val local = ArrayList<ByteArray>()
    private val central = ArrayList<ByteArray>()
    private var offset = 0

    fun add(path: String, text: String) = add(path, text.toByteArray(Charsets.UTF_8))

    fun add(path: String, content: ByteArray) {
        val name = path.toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(content) }.value.toInt()
        val localHeader = ByteArray(30 + name.size)
        write(localHeader, 0, 0x04034b50)
        writeShort(localHeader, 4, 20)
        writeShort(localHeader, 6, 0x0800)
        writeShort(localHeader, 10, 0)
        writeShort(localHeader, 12, DOS_DATE)
        write(localHeader, 14, crc)
        write(localHeader, 18, content.size)
        write(localHeader, 22, content.size)
        writeShort(localHeader, 26, name.size)
        name.copyInto(localHeader, 30)
        local += localHeader
        local += content
        val centralHeader = ByteArray(46 + name.size)
        write(centralHeader, 0, 0x02014b50)
        writeShort(centralHeader, 4, 20)
        writeShort(centralHeader, 6, 20)
        writeShort(centralHeader, 8, 0x0800)
        writeShort(centralHeader, 12, 0)
        writeShort(centralHeader, 14, DOS_DATE)
        write(centralHeader, 16, crc)
        write(centralHeader, 20, content.size)
        write(centralHeader, 24, content.size)
        writeShort(centralHeader, 28, name.size)
        write(centralHeader, 42, offset)
        name.copyInto(centralHeader, 46)
        central += centralHeader
        offset += localHeader.size + content.size
    }

    fun finish(): ByteArray {
        val body = join(local)
        val dir = join(central)
        val end = ByteArray(22)
        write(end, 0, 0x06054b50)
        writeShort(end, 8, central.size)
        writeShort(end, 10, central.size)
        write(end, 12, dir.size)
        write(end, 16, body.size)
        return body + dir + end
    }

    private fun join(parts: List<ByteArray>): ByteArray =
        ByteArrayOutputStream(parts.sumOf { it.size }).apply { parts.forEach { write(it, 0, it.size) } }.toByteArray()

    private fun write(buf: ByteArray, at: Int, value: Int) {
        buf[at] = value.toByte()
        buf[at + 1] = (value shr 8).toByte()
        buf[at + 2] = (value shr 16).toByte()
        buf[at + 3] = (value shr 24).toByte()
    }

    private fun writeShort(buf: ByteArray, at: Int, value: Int) {
        buf[at] = value.toByte()
        buf[at + 1] = (value shr 8).toByte()
    }

    companion object {
        private const val DOS_DATE = ((2026 - 1980) shl 9) or (1 shl 5) or 1
    }
}

/**
 * Страницы PDF A4, как iOS `PDFReport`: 595×842 пункта, поле 36, подвал
 * «СплитТайм SBL · Ski&Board Liberty · создано … · стр. N».
 */
object ProtocolPdf {
    const val PAGE_W = 595
    const val PAGE_H = 842
    const val MARGIN = 36

    fun footer(created: String, page: Int) =
        "СплитТайм SBL · Ski&Board Liberty · создано $created · стр. $page"

    /** Строка протокола. Первая — лучшее время, её рисуем зелёным. */
    data class Row(val cells: List<String>, val green: Boolean = false)

    /**
     * Места протокола: одинаковое время делит место, следующее пропускается.
     * Колонки: место, номер, имя, лучшее, отставание.
     */
    fun standings(items: List<ProtocolEntry>, name: (Int) -> String, bySum: Boolean = false): List<Row> {
        data class Person(val bib: Int?, val key: Double?, val shown: String)
        val real = items.filter { !it.demo && it.bib != Cmd.TRIAL_BIB }
        val people = ArrayList<Person>()
        for ((bib, rows) in real.filter { it.bib != null }.groupBy { it.bib }) {
            val times = rows.mapNotNull { TrainingBoard.countingSeconds(it) }
            val key = when {
                times.isEmpty() -> null
                !bySum -> times.min()
                else -> times.sorted().take(2).takeIf { it.size >= 2 }?.sum()
            }
            val shown = if (key != null) TimeFormat.format(key) else rows.lastOrNull()?.display.orEmpty()
            people += Person(bib, key, shown)
        }
        for (row in real.filter { it.bib == null }) {
            val seconds = TrainingBoard.countingSeconds(row)
            people += Person(null, seconds, if (seconds != null) TimeFormat.format(seconds) else row.display)
        }
        val ranked = people.filter { it.key != null }.sortedWith(compareBy<Person> { it.key!! }.thenBy { it.bib ?: Int.MAX_VALUE })
        val leader = ranked.firstOrNull()?.key
        var place = 1
        val timed = ranked.mapIndexed { index, person ->
            if (index > 0 && kotlin.math.abs(person.key!! - ranked[index - 1].key!!) > 0.0005) place = index + 1
            val gap = if (leader == null || person.key!! - leader < 0.0005) "—" else "+${"%.2f".format(java.util.Locale.ROOT, person.key - leader)}"
            val bibText = person.bib?.let { "%03d".format(it) } ?: "—"
            val who = person.bib?.let(name).orEmpty().ifBlank { if (person.bib == null) "без номера" else "" }
            Row(listOf(place.toString(), bibText, who, person.shown, gap), green = place == 1)
        }
        val rest = people.filter { it.key == null }.map { person ->
            val bibText = person.bib?.let { "%03d".format(it) } ?: "—"
            val who = person.bib?.let(name).orEmpty().ifBlank { if (person.bib == null) "без номера" else "" }
            Row(listOf("—", bibText, who, person.shown, ""), green = false)
        }
        return timed + rest
    }

    /** Те же строки, с заголовками групп. «По номерам» и «По попыткам» — другой порядок. */
    fun grouped(
        items: List<ProtocolEntry>,
        mode: String,
        name: (Int) -> String,
        groupOf: (Int) -> String,
        bySum: Boolean = false,
    ): List<Row> {
        val real = items.filter { it.bib != Cmd.TRIAL_BIB && !it.demo }
        return when (mode) {
            "По номерам" -> standings(real, name, bySum).sortedBy { it.cells.getOrNull(1) ?: "" }
            "По попыткам" -> real.sortedBy { it.at }.map { row ->
                val who = if (row.bib == null) "без номера" else name(row.bib)
                Row(listOf(row.run?.toString() ?: "", row.bib?.let { "%03d".format(it) } ?: "—", who, row.display, ""))
            }
            else -> real.groupBy { row ->
                if (row.bib == null) "Без номера" else groupOf(row.bib).ifBlank { "Без группы" }
            }.toSortedMap().flatMap { (key, rows) ->
                listOf(Row(listOf(key, "", "", "", ""))) + standings(rows, name, bySum)
            }
        }
    }
}

/** Номер с камеры и ролик финиша: решения iOS `BibRecognition`, `StableReading`, `FinishVideoRecorder`. */
object BibRecognition {
    fun numbers(lines: List<String>): List<Int> {
        val out = ArrayList<Int>()
        for (line in lines) {
            val token = StringBuilder()
            fun take() {
                if (token.isNotEmpty() && token.length <= 3) {
                    val value = token.toString().toIntOrNull()
                    if (value != null && value in 1..999) out += value
                }
                token.clear()
            }
            for (ch in line) {
                if (ch.isDigit()) token.append(ch) else take()
            }
            take()
        }
        return out
    }

    fun pick(numbers: List<Int>, known: Set<Int>): Int? {
        if (known.isNotEmpty()) return numbers.firstOrNull { it in known }
        return numbers.firstOrNull()
    }
}

class StableReading(private val need: Int = 3) {
    var value: Int? = null
        private set
    var count: Int = 0
        private set

    fun feed(number: Int?): Int? {
        if (number == null) {
            count = 0
            value = null
            return null
        }
        if (number == value) count += 1 else {
            value = number
            count = 1
        }
        return if (count >= need) number else null
    }
}

object FinishClip {
    const val PRE_MS = 3_000L
    const val POST_MS = 2_000L
    const val SEGMENT_MS = 2_000L
    const val KEEP_MS = 14_000L

    fun fileName(resultId: Long) = "$resultId.mp4"
    fun fileName(publicId: String) = if (publicId.endsWith(".mp4")) publicId else "$publicId.mp4"

    fun window(at: Long) = at - PRE_MS to at + POST_MS

    /** Куски по 2 с, которые пересекают окно «3 с до — 2 с после». */
    fun covering(segments: List<Pair<Long, Long>>, at: Long): List<Pair<Long, Long>> {
        val (from, to) = window(at)
        return segments.filter { it.second > from && it.first < to }
    }

    fun dropOlderThan(segments: List<Pair<Long, Long>>, now: Long): List<Pair<Long, Long>> =
        segments.filter { now - it.second <= KEEP_MS }
}

/**
 * Bluetooth iPhone: UART к мосту `FotoFinish-Bridge` или напрямую к датчику.
 * По умолчанию связь — Wi-Fi. Поиск BLE 15 с, затем Wi-Fi, если устройства FotoFinish нет.
 * Хвост без перевода строки: 3 с по Wi-Fi, 0,35 с по Bluetooth напрямую.
 */
object BleLink {
    const val BRIDGE_PREFIX = "FotoFinish-Bridge"
    const val SCAN_MS = 15_000L
    val writeOrder = listOf(
        "0000ffe1-0000-1000-8000-00805f9b34fb",
        "6e400002-b5a3-f393-e0a9-e50e24dcca9e",
        "49535343-8841-43f4-a8d4-ecbe34729bb3",
        "0000fff2-0000-1000-8000-00805f9b34fb",
    )

    fun isBridge(name: String?): Boolean = name?.startsWith(BRIDGE_PREFIX) == true

    fun tailFlushMs(wifi: Boolean): Long = if (wifi) 3_000L else 350L

    fun fallBackToWifi(scanningBle: Boolean, connected: Boolean, names: List<String>): Boolean =
        scanningBle && !connected && names.none { it.contains("FotoFinish", ignoreCase = true) }

    /** Первый записываемый канал в порядке профилей iOS, иначе любой записываемый. */
    fun pickWrite(writable: List<String>): String? {
        val folded = writable.map { it.lowercase() }
        return writeOrder.firstOrNull { it in folded } ?: folded.firstOrNull()
    }
}

/** Что делает служба связи, когда гаснет экран. Сама служба только исполняет это. */
object KeepAlivePolicy {
    const val NOTIFICATION_ID = 7
    const val CHANNEL_ID = "bridge"
    const val FOREGROUND_TYPE = "dataSync"
    val locks = listOf("partial-wake", "wifi-high-perf")

    enum class Start { STICKY }
    enum class Screen { HOLD }

    fun start(): Start = Start.STICKY
    fun onScreenOff(): Screen = Screen.HOLD
    fun onScreenOn(): Screen = Screen.HOLD
}
