package ru.fotofinish.splittime.protocol

import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32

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
        val body = local.fold(ByteArray(0)) { acc, part -> acc + part }
        val dir = central.fold(ByteArray(0)) { acc, part -> acc + part }
        val end = ByteArray(22)
        write(end, 0, 0x06054b50)
        writeShort(end, 8, central.size)
        writeShort(end, 10, central.size)
        write(end, 12, dir.size)
        write(end, 16, body.size)
        return body + dir + end
    }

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

/** Книга Excel с листами iOS «Сводка», «Спортсмены», «Попытки», «Прогресс». Диаграмм в файле нет. */
object TrainingWorkbook {
    val SHEETS = listOf("Сводка", "Спортсмены", "Попытки", "Прогресс")

    fun xlsx(items: List<ProtocolEntry>, athlete: (Int) -> Athlete?, period: String, discipline: String): ByteArray {
        val timed = items.filter { it.seconds != null && it.bib != null && !it.demo }
        val athletes = timed.groupBy { it.bib }
        val zip = StoredZip()
        zip.add("[Content_Types].xml", contentTypes())
        zip.add("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""")
        zip.add("xl/workbook.xml", workbook())
        zip.add("xl/_rels/workbook.xml.rels", rels())
        zip.add("xl/worksheets/sheet1.xml", sheet(summaryRows(athletes.size, timed.size, items.count { it.seconds == null && !it.demo }, period, discipline)))
        zip.add("xl/worksheets/sheet2.xml", sheet(athleteRows(athletes, athlete)))
        zip.add("xl/worksheets/sheet3.xml", sheet(attemptRows(timed, athlete)))
        zip.add("xl/worksheets/sheet4.xml", sheet(progressRows(athletes, athlete)))
        return zip.finish()
    }

    private fun summaryRows(people: Int, finishes: Int, dnf: Int, period: String, discipline: String) = listOf(
        listOf("Статистика тренировки"),
        listOf("СплитТайм SBL · Ski&Board Liberty"),
        listOf("Период", period),
        listOf("Вид гонки", discipline),
        listOf("Спортсменов", people.toString()),
        listOf("Финишей", finishes.toString()),
        listOf("Сходов (DNF)", dnf.toString()),
    )

    private fun athleteRows(groups: Map<Int?, List<ProtocolEntry>>, athlete: (Int) -> Athlete?) = buildList {
        add(listOf("Спортсмены — по лучшему времени"))
        add(listOf("№", "Фамилия Имя", "Попыток", "Лучшее, с"))
        groups.entries.sortedBy { it.value.minOf { row -> row.seconds ?: Double.MAX_VALUE } }.forEach { (bib, rows) ->
            val who = bib?.let(athlete)
            add(listOf(bib?.toString().orEmpty(), who?.name.orEmpty(), rows.size.toString(), rows.minOf { it.seconds ?: 0.0 }.toString()))
        }
    }

    private fun attemptRows(rows: List<ProtocolEntry>, athlete: (Int) -> Athlete?) = buildList {
        add(listOf("Попытки"))
        add(listOf("№", "Фамилия Имя", "Время, с", "Текст"))
        rows.sortedBy { it.at }.forEach { row ->
            val who = row.bib?.let(athlete)
            add(listOf(row.bib?.toString().orEmpty(), who?.name.orEmpty(), row.seconds?.toString().orEmpty(), row.display))
        }
    }

    private fun progressRows(groups: Map<Int?, List<ProtocolEntry>>, athlete: (Int) -> Athlete?) = buildList {
        add(listOf("Прогресс спортсменов по попыткам"))
        val names = groups.keys.filterNotNull().map { bib -> bib.toString() + " " + (athlete(bib)?.name.orEmpty()) }
        add(listOf("Попытка") + names)
    }

    private fun contentTypes() = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet4.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""

    private fun workbook(): String {
        val sheets = SHEETS.mapIndexed { index, name ->
            """<sheet name="${xml(name)}" sheetId="${index + 1}" r:id="rId${index + 1}"/>"""
        }.joinToString("")
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>$sheets</sheets></workbook>"""
    }

    private fun rels() = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet3.xml"/>
<Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet4.xml"/>
</Relationships>"""

    private fun sheet(rows: List<List<String>>): String {
        val body = rows.mapIndexed { rowIndex, row ->
            val cells = row.mapIndexed { col, value ->
                val ref = ('A' + col) + (rowIndex + 1).toString()
                """<c r="$ref" t="inlineStr"><is><t>${xml(value)}</t></is></c>"""
            }.joinToString("")
            """<row r="${rowIndex + 1}">$cells</row>"""
        }.joinToString("")
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$body</sheetData></worksheet>"""
    }

    private fun xml(text: String) = text
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

/**
 * Страницы PDF A4, как iOS `PDFReport`: 595×842 пункта, поле 36, подвал
 * «СплитТайм SBL · Ski&Board Liberty · создано … · стр. N».
 */
object ProtocolPdf {
    const val PAGE_W = 595
    const val PAGE_H = 842
    const val MARGIN = 36
    private const val LINE = 14
    private const val FOOTER = 40

    fun footer(created: String, page: Int) =
        "СплитТайм SBL · Ski&Board Liberty · создано $created · стр. $page"

    fun pages(lines: List<String>): List<List<String>> {
        val room = (PAGE_H - MARGIN - FOOTER) / LINE
        if (lines.isEmpty()) return listOf(emptyList())
        return lines.chunked(room.coerceAtLeast(1))
    }

    /** PDF 1.4. Текст страницы — UTF-16 в операторе Tj, чтобы файл открывался и содержал те же строки. */
    fun bytes(lines: List<String>, created: String): ByteArray {
        val pages = pages(lines)
        val objects = ArrayList<ByteArray>()
        fun add(body: String) = objects.add(body.toByteArray(Charsets.ISO_8859_1))
        val kids = pages.indices.joinToString(" ") { "${it + 3} 0 R" }
        add("<< /Type /Catalog /Pages 2 0 R >>")
        add("<< /Type /Pages /Count ${pages.size} /Kids [$kids] >>")
        pages.forEachIndexed { index, page ->
            val contentId = 3 + pages.size + index
            add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $PAGE_W $PAGE_H] /Contents $contentId 0 R /Resources << /Font << /F1 ${3 + pages.size * 2} 0 R >> >> >>")
        }
        pages.forEachIndexed { index, page ->
            val text = (page + footer(created, index + 1)).joinToString("\n")
            val hex = text.toByteArray(Charsets.UTF_16BE).joinToString("") { "%02X".format(it) }
            val stream = "BT /F1 11 Tf $MARGIN ${PAGE_H - MARGIN} Td <FEFF$hex> Tj ET"
            add("<< /Length ${stream.length} >>\nstream\n$stream\nendstream")
        }
        add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
        val body = StringBuilder("%PDF-1.4\n")
        val offsets = IntArray(objects.size)
        objects.forEachIndexed { index, bytes ->
            offsets[index] = body.length
            body.append("${index + 1} 0 obj\n")
            body.append(String(bytes, Charsets.ISO_8859_1))
            body.append("\nendobj\n")
        }
        val xref = body.length
        body.append("xref\n0 ${objects.size + 1}\n")
        body.append("0000000000 65535 f \n")
        offsets.forEach { body.append("%010d 00000 n \n".format(it)) }
        body.append("trailer << /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF")
        return body.toString().toByteArray(Charsets.ISO_8859_1)
    }

    fun protocolLines(title: String, table: String): List<String> =
        listOf(title, "Протокол результатов") + table.split("\n").filter { it.isNotEmpty() }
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
