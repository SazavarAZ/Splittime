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
    val PALETTE = listOf("2A78D6", "EB6834", "1BAF7A", "EDA100", "E87BA4", "008300", "6250D6", "E34948")

    fun xlsx(items: List<ProtocolEntry>, athlete: (Int) -> Athlete?, period: String, discipline: String): ByteArray {
        val pool = items.filter { !it.demo && it.bib != Cmd.TRIAL_BIB }
        val timed = pool.filter { TrainingBoard.countingSeconds(it) != null && it.bib != null }
        val athletes = pool.groupBy { it.bib }
        val progress = progressRows(timed.groupBy { it.bib }, athlete)
        val attempts = attemptRows(pool, athlete)
        val charts = charts(attempts, progress, timed.mapNotNull { TrainingBoard.countingSeconds(it) })
        val zip = StoredZip()
        zip.add("[Content_Types].xml", contentTypes(charts.size))
        zip.add("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""")
        zip.add("xl/workbook.xml", workbook())
        zip.add("xl/_rels/workbook.xml.rels", rels())
        zip.add(
            "xl/worksheets/sheet1.xml",
            sheet(
                summaryRows(
                    pool.mapNotNull { it.bib }.distinct().size,
                    timed.size,
                    pool.count { it.display.equals("DNF", ignoreCase = true) },
                    period,
                    discipline,
                ),
            ),
        )
        zip.add("xl/worksheets/sheet2.xml", sheet(athleteRows(athletes, athlete)))
        zip.add("xl/worksheets/sheet3.xml", sheet(attempts, drawing = charts.any { it.sheet == 3 }))
        zip.add("xl/worksheets/sheet4.xml", sheet(progress, drawing = charts.any { it.sheet == 4 }))
        charts.forEach { chart ->
            zip.add("xl/worksheets/_rels/sheet${chart.sheet}.xml.rels", drawingRel(chart.number))
            zip.add("xl/drawings/drawing${chart.number}.xml", drawingXml(chart))
            zip.add("xl/drawings/_rels/drawing${chart.number}.xml.rels", chartRel(chart.number))
            zip.add("xl/charts/chart${chart.number}.xml", chartXml(chart))
        }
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
        groups.entries.sortedBy { it.value.mapNotNull { row -> TrainingBoard.countingSeconds(row) }.minOrNull() ?: Double.MAX_VALUE }.forEach { (bib, rows) ->
            val who = bib?.let(athlete)
            val best = rows.mapNotNull { TrainingBoard.countingSeconds(it) }.minOrNull()
            val tries = rows.count { it.display.uppercase() != "DNS" }
            add(listOf(bib?.toString().orEmpty(), who?.name.orEmpty().ifBlank { if (bib == null) "без номера" else "" }, tries.toString(), best?.toString().orEmpty()))
        }
    }

    private fun attemptRows(rows: List<ProtocolEntry>, athlete: (Int) -> Athlete?) = buildList {
        add(listOf("Попытки"))
        add(listOf("№", "Фамилия Имя", "Время, с", "Текст"))
        rows.sortedBy { it.at }.forEach { row ->
            val who = row.bib?.let(athlete)
            add(listOf(row.bib?.toString().orEmpty().ifBlank { "без номера" }, who?.name.orEmpty().ifBlank { if (row.bib == null) "без номера" else "" }, TrainingBoard.countingSeconds(row)?.toString().orEmpty(), row.display))
        }
    }

    private fun progressRows(groups: Map<Int?, List<ProtocolEntry>>, athlete: (Int) -> Athlete?): List<List<String>> {
        val ordered = groups.entries.filter { it.key != null }
            .sortedBy { it.value.minOf { row -> row.seconds ?: Double.MAX_VALUE } }
        val lists = ordered.map { it.value.sortedBy { row -> row.at } }
        val maxAttempts = lists.maxOfOrNull { it.size } ?: 0
        val rows = ArrayList<List<String>>()
        rows += listOf("Прогресс спортсменов по попыткам")
        rows += listOf("Время каждой попытки, с. На графике — до восьми лучших.")
        rows += listOf("Попытка") + ordered.map { (bib, _) -> "№ $bib ${athlete(bib!!)?.name.orEmpty()}".trim() }
        for (attempt in 0 until maxAttempts) {
            rows += listOf((attempt + 1).toString()) + lists.map { list ->
                list.getOrNull(attempt)?.seconds?.toString().orEmpty()
            }
        }
        return rows
    }

    private data class Chart(
        val number: Int,
        val sheet: Int,
        val sheetName: String,
        val title: String,
        val categories: String,
        val series: List<Pair<String, String>>,
        val yMin: Double?,
        val yMax: Double?,
    )

    private fun charts(attempts: List<List<String>>, progress: List<List<String>>, times: List<Double>): List<Chart> {
        val out = ArrayList<Chart>()
        val range = padded(times)
        val attemptLast = attempts.size
        if (attemptLast >= 3) {
            out += Chart(
                1, 3, "Попытки", "Время по попыткам, с",
                "\$A\$3:\$A\$$attemptLast",
                listOf("Результат, с" to "\$C\$3:\$C\$$attemptLast"),
                range?.first, range?.second,
            )
        }
        val progressLast = progress.size
        val names = progress.getOrNull(2).orEmpty().drop(1)
        if (progressLast >= 4 && names.isNotEmpty()) {
            val series = names.take(PALETTE.size).mapIndexed { index, name ->
                val column = ('B' + index)
                name to "\$$column\$4:\$$column\$$progressLast"
            }
            out += Chart(
                out.size + 1, 4, "Прогресс", "Прогресс по попыткам, с",
                "\$A\$4:\$A\$$progressLast",
                series,
                range?.first, range?.second,
            )
        }
        return out
    }

    private fun padded(values: List<Double>): Pair<Double, Double>? {
        if (values.isEmpty()) return null
        val low = values.min()
        val high = values.max()
        val pad = maxOf(0.5, (high - low) * 0.15)
        val min = kotlin.math.floor(maxOf(0.0, low - pad) * 10.0) / 10.0
        val max = kotlin.math.ceil((high + pad) * 10.0) / 10.0
        return min to max
    }

    private fun contentTypes(charts: Int) = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet4.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
${(1..charts).joinToString("") { n ->
        """<Override PartName="/xl/drawings/drawing$n.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>""" +
            """<Override PartName="/xl/charts/chart$n.xml" ContentType="application/vnd.openxmlformats-officedocument.drawingml.chart+xml"/>"""
    }}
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

    private fun sheet(rows: List<List<String>>, drawing: Boolean = false): String {
        val body = rows.mapIndexed { rowIndex, row ->
            val cells = row.mapIndexed { col, value ->
                val ref = ('A' + col) + (rowIndex + 1).toString()
                """<c r="$ref" t="inlineStr"><is><t>${xml(value)}</t></is></c>"""
            }.joinToString("")
            """<row r="${rowIndex + 1}">$cells</row>"""
        }.joinToString("")
        val extra = if (drawing) " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"" else ""
        val anchor = if (drawing) "<drawing r:id=\"rId1\"/>" else ""
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"$extra><sheetData>$body</sheetData>$anchor</worksheet>"""
    }

    private fun drawingRel(number: Int) = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing$number.xml"/>
</Relationships>"""

    private fun chartRel(number: Int) = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/chart" Target="../charts/chart$number.xml"/>
</Relationships>"""

    private fun drawingXml(chart: Chart) = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart"><xdr:twoCellAnchor><xdr:from><xdr:col>0</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>12</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:to><xdr:col>9</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>32</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to><xdr:graphicFrame macro=""><xdr:nvGraphicFramePr><xdr:cNvPr id="2" name="${xml(chart.title)}"/><xdr:cNvGraphicFramePr/></xdr:nvGraphicFramePr><xdr:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></xdr:xfrm><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart"><c:chart r:id="rId1"/></a:graphicData></a:graphic></xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor></xdr:wsDr>"""

    private fun chartXml(chart: Chart): String {
        val sheet = "'" + chart.sheetName.replace("'", "''") + "'"
        val series = chart.series.mapIndexed { index, (name, values) ->
            val color = PALETTE[index % PALETTE.size]
            "<c:ser><c:idx val=\"$index\"/><c:order val=\"$index\"/><c:tx><c:v>${xml(name)}</c:v></c:tx>" +
                "<c:spPr><a:ln w=\"25400\" cap=\"rnd\"><a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill><a:round/></a:ln></c:spPr>" +
                "<c:marker><c:symbol val=\"circle\"/><c:size val=\"6\"/><c:spPr><a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill></c:spPr></c:marker>" +
                "<c:cat><c:strRef><c:f>$sheet!${chart.categories}</c:f></c:strRef></c:cat>" +
                "<c:val><c:numRef><c:f>$sheet!$values</c:f></c:numRef></c:val><c:smooth val=\"0\"/></c:ser>"
        }.joinToString("")
        val limits = (chart.yMax?.let { "<c:max val=\"%.6f\"/>".format(java.util.Locale.ROOT, it) } ?: "") +
            (chart.yMin?.let { "<c:min val=\"%.6f\"/>".format(java.util.Locale.ROOT, it) } ?: "")
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><c:chart><c:title><c:tx><c:rich><a:bodyPr/><a:p><a:r><a:t>${xml(chart.title)}</a:t></a:r></a:p></c:rich></c:tx></c:title><c:plotArea><c:lineChart><c:grouping val="standard"/>$series<c:marker val="1"/><c:axId val="1001"/><c:axId val="1002"/></c:lineChart><c:valAx><c:scaling>$limits</c:scaling></c:valAx></c:plotArea></c:chart></c:chartSpace>"""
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

    /**
     * Цветная страница, как `PDFReport`: оранжевая шапка, тёмная строка колонок,
     * зебра через строку, лучшее время зелёным, серый подвал.
     * PNG логотипа — слева в шапке первой страницы, высота 64, как `TeamLogo.image`.
     */
    fun colored(title: String, rows: List<Row>, created: String, logo: ByteArray? = null): ByteArray {
        val image = logo?.let { PngRgb.decode(it) }
        val chunks = if (rows.isEmpty()) listOf(emptyList()) else rows.chunked(40)
        val streams = chunks.mapIndexed { index, chunk ->
            paint(title, chunk, created, index + 1, chunks.size, if (index == 0) image else null)
        }
        return document(streams, image)
    }

    /** Ширина логотипа в пунктах при высоте 64, как в шапке iOS. */
    fun logoWidth(image: PngRgb.Image): Double = 64.0 * image.width / image.height.coerceAtLeast(1)

    private fun paint(title: String, rows: List<Row>, created: String, page: Int, pages: Int, logo: PngRgb.Image?): String {
        val ops = StringBuilder()
        fun fill(color: String, x: Int, y: Int, w: Int, h: Int) {
            ops.append("$color rg $x $y $w $h re f\n")
        }
        fun text(value: String, x: Int, y: Int, size: Int, color: String) {
            val hex = value.toByteArray(Charsets.UTF_16BE).joinToString("") { "%02X".format(it) }
            ops.append("$color rg BT /F1 $size Tf 1 0 0 1 $x $y Tm <FEFF$hex> Tj ET\n")
        }
        val width = PAGE_W - 2 * MARGIN
        val headerX = if (logo != null) MARGIN + 80 else MARGIN
        val headerW = if (logo != null) width - 80 else width
        if (logo != null) {
            val y = PAGE_H - MARGIN - 64
            ops.append("q ${logoWidth(logo)} 0 0 64 $MARGIN $y cm /Im1 Do Q\n")
        }
        fill("1 0.48 0", headerX, PAGE_H - MARGIN - 28, headerW, 28)
        text(title, headerX + 8, PAGE_H - MARGIN - 20, 16, "1 1 1")
        var y = PAGE_H - MARGIN - 48
        fill("0.15 0.15 0.15", MARGIN, y, width, 16)
        text("Место   №   Спортсмен   Лучшее   Отстав.", MARGIN + 4, y + 4, 8, "1 1 1")
        y -= 18
        rows.forEachIndexed { index, row ->
            if (index % 2 == 1) fill("0.96 0.96 0.96", MARGIN, y, width, 16)
            val line = row.cells.joinToString("   ")
            text(line, MARGIN + 4, y + 4, 9, if (row.green) "0.10 0.62 0.27" else "0 0 0")
            y -= 16
        }
        text(footer(created, page) + if (pages > 1) "" else "", MARGIN, 24, 8, "0.40 0.40 0.40")
        return ops.toString()
    }

    private fun document(streams: List<String>, image: PngRgb.Image? = null): ByteArray {
        val objects = ArrayList<ByteArray>()
        fun add(body: String) = objects.add(body.toByteArray(Charsets.ISO_8859_1))
        val kids = streams.indices.joinToString(" ") { "${it + 3} 0 R" }
        val fontId = 3 + streams.size * 2
        add("<< /Type /Catalog /Pages 2 0 R >>")
        add("<< /Type /Pages /Count ${streams.size} /Kids [$kids] >>")
        streams.forEachIndexed { index, _ ->
            val contentId = 3 + streams.size + index
            val xobj = if (image != null && index == 0) " /XObject << /Im1 ${fontId + 1} 0 R >>" else ""
            add("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $PAGE_W $PAGE_H] /Contents $contentId 0 R /Resources << /Font << /F1 $fontId 0 R >>$xobj >> >>")
        }
        streams.forEach { stream ->
            add("<< /Length ${stream.length} >>\nstream\n$stream\nendstream")
        }
        add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
        if (image != null) objects.add(imageObject(image))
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

    private fun imageObject(image: PngRgb.Image): ByteArray {
        val compressed = deflate(image.rgb)
        val header = ("<< /Type /XObject /Subtype /Image /Width ${image.width} /Height ${image.height} " +
            "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode /Length ${compressed.size} >>\nstream\n")
            .toByteArray(Charsets.ISO_8859_1)
        val footer = "\nendstream".toByteArray(Charsets.ISO_8859_1)
        return header + compressed + footer
    }

    private fun deflate(raw: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(raw)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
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
