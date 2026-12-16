package ru.fotofinish.splittime.protocol

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Книга Excel: листы, стили и диаграммы, как `XLSX` на iPhone. Без сторонних библиотек. */
internal object Xlsx {
    val PALETTE = listOf("2A78D6", "EB6834", "1BAF7A", "EDA100", "E87BA4", "008300", "6250D6", "E34948")

    /** Порядок — индексы в styles.xml. */
    enum class Style { NORMAL, HEADER, TITLE, SECONDS, DATE_TIME, BOLD, BEST, BORDERED, SUBTITLE }

    sealed interface Value {
        data object Empty : Value
        data class Text(val text: String) : Value
        data class Number(val value: Double) : Value
        data class Moment(val ms: Long) : Value
    }

    data class Cell(val value: Value, val style: Style)

    data class Series(val name: String, val values: String, val color: String)

    data class Chart(
        val bars: Boolean,
        val title: String,
        val categories: String,
        val series: List<Series>,
        val xTitle: String,
        val yTitle: String,
        val col: Int,
        val row: Int,
        val width: Int,
        val height: Int,
        val yMin: Double? = null,
        val yMax: Double? = null,
    )

    class Sheet(val name: String, var widths: List<Int> = emptyList(), val freezeRows: Int = 0) {
        val rows = ArrayList<List<Cell>>()
        var chart: Chart? = null

        fun row(vararg cells: Cell) { rows += cells.toList() }
        fun row(cells: List<Cell>) { rows += cells }
        fun blank() { rows += emptyList<Cell>() }
    }

    /** Пределы оси времени: чуть шире данных, чтобы линии не сливались. */
    fun paddedRange(values: List<Double>): Pair<Double, Double>? {
        if (values.isEmpty()) return null
        val low = values.min()
        val high = values.max()
        val pad = max(0.5, (high - low) * 0.15)
        return floor(max(0.0, low - pad) * 10) / 10 to ceil((high + pad) * 10) / 10
    }

    fun column(index: Int): String {
        var n = index + 1
        val out = StringBuilder()
        while (n > 0) {
            out.insert(0, 'A' + (n - 1) % 26)
            n = (n - 1) / 26
        }
        return out.toString()
    }

    /** Дата Excel: дни с 30.12.1899 в местном времени. */
    fun excelDate(ms: Long): Double = (ms + TimeZone.getDefault().getOffset(ms)) / 86_400_000.0 + 25_569

    private fun number(value: Double) = if (value.isFinite()) String.format(Locale.ROOT, "%.6f", value) else "0"

    private fun esc(text: String) = buildString {
        text.forEach { ch ->
            when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                // Управляющие символы недопустимы в XML.
                ch.code < 0x20 && ch != '\t' && ch != '\n' && ch != '\r' -> Unit
                else -> append(ch)
            }
        }
    }

    private const val HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    private const val OFFICE = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PACKAGE = "http://schemas.openxmlformats.org/package/2006"
    private const val DRAWING = "http://schemas.openxmlformats.org/drawingml/2006"

    fun build(sheets: List<Sheet>): ByteArray {
        val zip = StoredZip()
        val charts = sheets.count { it.chart != null }
        zip.add("[Content_Types].xml", buildString {
            val part = "application/vnd.openxmlformats-officedocument"
            append(HEAD).append("<Types xmlns=\"$PACKAGE/content-types\">")
            append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            fun add(path: String, type: String) = append("<Override PartName=\"$path\" ContentType=\"$type\"/>")
            add("/xl/workbook.xml", "$part.spreadsheetml.sheet.main+xml")
            add("/xl/styles.xml", "$part.spreadsheetml.styles+xml")
            add("/docProps/core.xml", "application/vnd.openxmlformats-package.core-properties+xml")
            sheets.indices.forEach { add("/xl/worksheets/sheet${it + 1}.xml", "$part.spreadsheetml.worksheet+xml") }
            (1..charts).forEach {
                add("/xl/drawings/drawing$it.xml", "$part.drawing+xml")
                add("/xl/charts/chart$it.xml", "$part.drawingml.chart+xml")
            }
            append("</Types>")
        })
        zip.add("_rels/.rels", rels(listOf(
            "$OFFICE/officeDocument" to "xl/workbook.xml",
            "$PACKAGE/relationships/metadata/core-properties" to "docProps/core.xml",
        )))
        zip.add("docProps/core.xml", HEAD +
            "<cp:coreProperties xmlns:cp=\"$PACKAGE/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:dcterms=\"http://purl.org/dc/terms/\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">" +
            "<dc:title>Статистика тренировки</dc:title><dc:creator>СплитТайм SBL · Ski&amp;Board Liberty</dc:creator></cp:coreProperties>")
        zip.add("xl/workbook.xml", HEAD +
            "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"$OFFICE\"><sheets>" +
            sheets.withIndex().joinToString("") { (i, sheet) ->
                "<sheet name=\"${esc(sheet.name.take(31))}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>"
            } + "</sheets></workbook>")
        zip.add("xl/_rels/workbook.xml.rels", rels(
            sheets.indices.map { "$OFFICE/worksheet" to "worksheets/sheet${it + 1}.xml" } + ("$OFFICE/styles" to "styles.xml"),
        ))
        zip.add("xl/styles.xml", STYLES)
        var drawing = 0
        sheets.forEachIndexed { i, sheet ->
            zip.add("xl/worksheets/sheet${i + 1}.xml", sheetXml(sheet))
            val chart = sheet.chart ?: return@forEachIndexed
            drawing += 1
            zip.add("xl/worksheets/_rels/sheet${i + 1}.xml.rels", rels(listOf("$OFFICE/drawing" to "../drawings/drawing$drawing.xml")))
            zip.add("xl/drawings/drawing$drawing.xml", drawingXml(chart))
            zip.add("xl/drawings/_rels/drawing$drawing.xml.rels", rels(listOf("$OFFICE/chart" to "../charts/chart$drawing.xml")))
            zip.add("xl/charts/chart$drawing.xml", chartXml(chart, sheet.name))
        }
        return zip.finish()
    }

    private fun rels(items: List<Pair<String, String>>) = HEAD + "<Relationships xmlns=\"$PACKAGE/relationships\">" +
        items.withIndex().joinToString("") { (i, item) ->
            "<Relationship Id=\"rId${i + 1}\" Type=\"${item.first}\" Target=\"${item.second}\"/>"
        } + "</Relationships>"

    private fun sheetXml(sheet: Sheet) = buildString {
        append(HEAD).append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"$OFFICE\">")
        if (sheet.freezeRows > 0) {
            append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"${sheet.freezeRows}\" topLeftCell=\"A${sheet.freezeRows + 1}\" ")
            append("activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
        }
        if (sheet.widths.isNotEmpty()) {
            append("<cols>")
            sheet.widths.forEachIndexed { i, w -> append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>") }
            append("</cols>")
        }
        append("<sheetData>")
        sheet.rows.forEachIndexed { r, row ->
            append("<row r=\"${r + 1}\">")
            row.forEachIndexed { c, cell ->
                append("<c r=\"${column(c)}${r + 1}\"")
                if (cell.style != Style.NORMAL) append(" s=\"${cell.style.ordinal}\"")
                when (val value = cell.value) {
                    Value.Empty -> append("/>")
                    is Value.Number -> append("><v>${number(value.value)}</v></c>")
                    is Value.Moment -> append("><v>${number(excelDate(value.ms))}</v></c>")
                    is Value.Text -> append(" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(value.text)}</t></is></c>")
                }
            }
            append("</row>")
        }
        append("</sheetData>")
        if (sheet.chart != null) append("<drawing r:id=\"rId1\"/>")
        append("</worksheet>")
    }

    private fun drawingXml(c: Chart) = HEAD +
        "<xdr:wsDr xmlns:xdr=\"$DRAWING/spreadsheetDrawing\" xmlns:a=\"$DRAWING/main\" xmlns:r=\"$OFFICE\" xmlns:c=\"$DRAWING/chart\">" +
        "<xdr:twoCellAnchor><xdr:from><xdr:col>${c.col}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>${c.row}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>" +
        "<xdr:to><xdr:col>${c.col + c.width}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>${c.row + c.height}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>" +
        "<xdr:graphicFrame macro=\"\"><xdr:nvGraphicFramePr><xdr:cNvPr id=\"2\" name=\"${esc(c.title)}\"/><xdr:cNvGraphicFramePr/></xdr:nvGraphicFramePr>" +
        "<xdr:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/></xdr:xfrm>" +
        "<a:graphic><a:graphicData uri=\"$DRAWING/chart\"><c:chart r:id=\"rId1\"/></a:graphicData></a:graphic>" +
        "</xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor></xdr:wsDr>"

    private fun richTitle(text: String, size: Int) =
        "<c:title><c:tx><c:rich><a:bodyPr/><a:p><a:pPr><a:defRPr sz=\"$size\" b=\"1\"/></a:pPr><a:r><a:rPr lang=\"ru-RU\" sz=\"$size\" b=\"1\"/>" +
            "<a:t>${esc(text)}</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>"

    private fun chartXml(c: Chart, sheet: String): String {
        val name = esc("'" + sheet.replace("'", "''") + "'")
        fun fill(color: String) = "<a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill>"
        val series = c.series.withIndex().joinToString("") { (i, s) ->
            "<c:ser><c:idx val=\"$i\"/><c:order val=\"$i\"/><c:tx><c:v>${esc(s.name)}</c:v></c:tx>" +
                (if (c.bars) {
                    "<c:spPr>${fill(s.color)}</c:spPr><c:invertIfNegative val=\"0\"/>" +
                        "<c:dLbls><c:numFmt formatCode=\"0.00\" sourceLinked=\"0\"/><c:spPr><a:noFill/><a:ln><a:noFill/></a:ln></c:spPr>" +
                        "<c:txPr><a:bodyPr/><a:lstStyle/><a:p><a:pPr><a:defRPr sz=\"800\"/></a:pPr><a:endParaRPr lang=\"ru-RU\"/></a:p></c:txPr>" +
                        "<c:showLegendKey val=\"0\"/><c:showVal val=\"1\"/><c:showCatName val=\"0\"/><c:showSerName val=\"0\"/>" +
                        "<c:showPercent val=\"0\"/><c:showBubbleSize val=\"0\"/></c:dLbls>"
                } else {
                    "<c:spPr><a:ln w=\"25400\" cap=\"rnd\">${fill(s.color)}<a:round/></a:ln></c:spPr>" +
                        "<c:marker><c:symbol val=\"circle\"/><c:size val=\"6\"/><c:spPr>${fill(s.color)}<a:ln w=\"12700\">${fill("FFFFFF")}</a:ln></c:spPr></c:marker>"
                }) +
                "<c:cat><c:strRef><c:f>$name!${c.categories}</c:f></c:strRef></c:cat>" +
                "<c:val><c:numRef><c:f>$name!${s.values}</c:f></c:numRef></c:val>" +
                (if (c.bars) "" else "<c:smooth val=\"0\"/>") + "</c:ser>"
        }
        val axes = "<c:axId val=\"1001\"/><c:axId val=\"1002\"/>"
        val plot = if (c.bars) {
            "<c:barChart><c:barDir val=\"col\"/><c:grouping val=\"clustered\"/><c:varyColors val=\"0\"/>$series<c:gapWidth val=\"60\"/>$axes</c:barChart>"
        } else {
            "<c:lineChart><c:grouping val=\"standard\"/><c:varyColors val=\"0\"/>$series<c:marker val=\"1\"/>$axes</c:lineChart>"
        }
        val legend = if (c.series.size > 1) "<c:legend><c:legendPos val=\"r\"/><c:overlay val=\"0\"/></c:legend>" else ""
        val limits = c.yMax?.let { "<c:max val=\"${number(it)}\"/>" }.orEmpty() + c.yMin?.let { "<c:min val=\"${number(it)}\"/>" }.orEmpty()
        val axisText = "<c:txPr><a:bodyPr/><a:lstStyle/><a:p><a:pPr><a:defRPr sz=\"900\">${fill("595959")}</a:defRPr></a:pPr><a:endParaRPr lang=\"ru-RU\"/></a:p></c:txPr>"
        return HEAD + "<c:chartSpace xmlns:c=\"$DRAWING/chart\" xmlns:a=\"$DRAWING/main\" xmlns:r=\"$OFFICE\">" +
            "<c:roundedCorners val=\"0\"/><c:chart>${richTitle(c.title, 1300)}<c:autoTitleDeleted val=\"0\"/><c:plotArea><c:layout/>$plot" +
            "<c:catAx><c:axId val=\"1001\"/><c:scaling><c:orientation val=\"minMax\"/></c:scaling><c:delete val=\"0\"/><c:axPos val=\"b\"/>${richTitle(c.xTitle, 900)}" +
            "<c:numFmt formatCode=\"General\" sourceLinked=\"1\"/><c:majorTickMark val=\"none\"/><c:minorTickMark val=\"none\"/><c:tickLblPos val=\"low\"/>" +
            "<c:spPr><a:ln>${fill("BFBFBF")}</a:ln></c:spPr>$axisText" +
            "<c:crossAx val=\"1002\"/><c:crosses val=\"autoZero\"/><c:auto val=\"1\"/><c:lblAlgn val=\"ctr\"/><c:lblOffset val=\"100\"/><c:noMultiLvlLbl val=\"0\"/></c:catAx>" +
            "<c:valAx><c:axId val=\"1002\"/><c:scaling><c:orientation val=\"minMax\"/>$limits</c:scaling><c:delete val=\"0\"/><c:axPos val=\"l\"/>" +
            "<c:majorGridlines><c:spPr><a:ln w=\"6350\">${fill("E6E6E6")}</a:ln></c:spPr></c:majorGridlines>${richTitle(c.yTitle, 900)}" +
            "<c:numFmt formatCode=\"0.0\" sourceLinked=\"0\"/><c:majorTickMark val=\"none\"/><c:minorTickMark val=\"none\"/><c:tickLblPos val=\"nextTo\"/>" +
            "<c:spPr><a:ln><a:noFill/></a:ln></c:spPr>$axisText<c:crossAx val=\"1001\"/><c:crosses val=\"autoZero\"/><c:crossBetween val=\"between\"/></c:valAx>" +
            "</c:plotArea>$legend<c:plotVisOnly val=\"1\"/><c:dispBlanksAs val=\"gap\"/></c:chart></c:chartSpace>"
    }

    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts count="2"><numFmt numFmtId="164" formatCode="0.00"/><numFmt numFmtId="165" formatCode="dd.mm.yyyy hh:mm:ss"/></numFmts><fonts count="5"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font><font><b/><sz val="16"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font><font><sz val="10"/><color rgb="FF7F7F7F"/><name val="Calibri"/></font></fonts><fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFFF7A00"/><bgColor indexed="64"/></patternFill></fill><fill><patternFill patternType="solid"><fgColor rgb="FFD9F7E1"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left/><right/><top/><bottom style="thin"><color rgb="FFDDDDDD"/></bottom><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="9"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf><xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/><xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/><xf numFmtId="0" fontId="3" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1"/><xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"><alignment horizontal="left"/></xf><xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
}

/** Отчёт о тренировке, как `TrainingReport.workbook` на iPhone: те же листы, столбцы и графики. */
object TrainingWorkbook {
    val SHEETS = listOf("Протокол", "Сводка", "Спортсмены", "Попытки", "Прогресс")
    val PALETTE = Xlsx.PALETTE

    private class Person(val bib: Int?, val name: String?, val rows: List<ProtocolEntry>) {
        val times = rows.mapNotNull { time(it) }
        val dnf = rows.count { it.display.uppercase() == "DNF" }
        val attempts = times.size + dnf + rows.count { it.display.uppercase() == "DSQ" }
        val best = times.minOrNull()
        val worst = times.maxOrNull()
        val average = average(times)
        val trend = if (times.size > 1) times.last() - times.first() else null
        val twoRunSum = times.sorted().take(2).takeIf { it.size == 2 }?.sum()
        val ranked = bib != null && best != null
        val title = number(bib) + name?.let { " · $it" }.orEmpty()
    }

    private fun time(row: ProtocolEntry) = TrainingBoard.countingSeconds(row)
    private fun number(bib: Int?) = bib?.let { String.format(Locale.ROOT, "%03d", it) } ?: "—"
    private fun label(bib: Int?, name: String?) =
        if (bib == null) "без номера" else "№ ${number(bib)}" + name?.let { " · $it" }.orEmpty()

    private fun average(times: List<Double>) = if (times.isEmpty()) null else times.sum() / times.size

    private fun median(times: List<Double>): Double? {
        val sorted = times.sorted()
        val half = sorted.size / 2
        return if (sorted.isEmpty()) null else if (sorted.size % 2 == 1) sorted[half] else (sorted[half - 1] + sorted[half]) / 2
    }

    private fun spread(times: List<Double>): Double? {
        val mean = average(times)?.takeIf { times.size > 1 } ?: return null
        return sqrt(times.sumOf { (it - mean) * (it - mean) } / (times.size - 1))
    }

    private fun txt(text: String, style: Xlsx.Style = Xlsx.Style.BORDERED) = Xlsx.Cell(Xlsx.Value.Text(text), style)
    private fun num(value: Number, style: Xlsx.Style = Xlsx.Style.BORDERED) = Xlsx.Cell(Xlsx.Value.Number(value.toDouble()), style)
    private fun moment(ms: Long) = Xlsx.Cell(Xlsx.Value.Moment(ms), Xlsx.Style.DATE_TIME)
    private val empty = Xlsx.Cell(Xlsx.Value.Empty, Xlsx.Style.BORDERED)
    private fun headers(titles: List<String>) = titles.map { txt(it, Xlsx.Style.HEADER) }
    private fun round(value: Double) = Math.round(value * 100) / 100.0

    /**
     * Время в ячейке — ровно то, что напечатано в протоколе (сотые без округления).
     * [rounded] — расчётные величины; отрицательный «Прогресс» тоже округляется.
     */
    private fun sec(value: Double?, style: Xlsx.Style = Xlsx.Style.SECONDS, rounded: Boolean = false) = when {
        value == null -> empty
        value < 0 || rounded -> num(round(value), style)
        else -> num(FisTime.hundredths(value), style)
    }

    fun xlsx(
        items: List<ProtocolEntry>,
        athlete: (Int) -> Athlete?,
        period: String,
        discipline: String,
        conditions: String = "",
        now: Long = System.currentTimeMillis(),
    ): ByteArray {
        val withoutTrial = items.filter { it.bib != Cmd.TRIAL_BIB }
        val results = (if (withoutTrial.any { !it.demo }) withoutTrial.filter { !it.demo } else withoutTrial).sortedBy { it.at }
        fun nameOf(row: ProtocolEntry) = row.athleteName?.ifBlank { null } ?: row.bib?.let(athlete)?.name?.ifBlank { null }
        val people = results.groupBy { it.bib }.map { (bib, rows) -> Person(bib, rows.mapNotNull { nameOf(it) }.lastOrNull(), rows) }
        // Результаты без номера — не спортсмен: всегда в конце и без места.
        val ranked = people.sortedWith(
            compareBy<Person> { it.bib == null }.thenBy { it.best ?: Double.POSITIVE_INFINITY }.thenBy { it.bib ?: 9999 },
        )
        val byBib = people.sortedBy { it.bib ?: Int.MAX_VALUE }
        val book = Book(results, ranked, byBib, "$period · $discipline", ::nameOf, athlete)
        return Xlsx.build(
            listOf(book.protocol(), book.summary(period, discipline, conditions, now), book.athletes(), book.attempts(), book.progress()) +
                book.personal(),
        )
    }

    private class Book(
        val results: List<ProtocolEntry>,
        val ranked: List<Person>,
        val byBib: List<Person>,
        val subtitle: String,
        val nameOf: (ProtocolEntry) -> String?,
        val athlete: (Int) -> Athlete?,
    ) {
        val times = results.mapNotNull { time(it) }
        val best = times.minOrNull()
        val worst = times.maxOrNull()
        val bestRow = results.firstOrNull { best != null && time(it) == best }
        val worstRow = results.lastOrNull { worst != null && time(it) == worst }
        val range = Xlsx.paddedRange(times)
        fun mark(value: Double?) = if (value != null && value == best) Xlsx.Style.BEST else Xlsx.Style.SECONDS
        fun label(row: ProtocolEntry) = label(row.bib, nameOf(row))

        /** Номера по порядку, попытки в столбцах, лучшее и худшее у каждого и по всем. */
        fun protocol() = Xlsx.Sheet("Протокол", freezeRows = 4).apply {
            val k = byBib.maxOfOrNull { it.rows.size } ?: 0
            row(txt("Протокол тренировки", Xlsx.Style.TITLE))
            row(txt(subtitle, Xlsx.Style.SUBTITLE))
            row(txt("Зелёным — лучшее время тренировки. У каждого спортсмена справа — его лучшее, худшее и среднее.", Xlsx.Style.SUBTITLE))
            row(headers(listOf("Спортсмен") + (1..k).map { "Попытка $it, с" } + listOf(
                "Лучшее, с", "Худшее, с", "Среднее, с", "Финишей", "DNF", "Сумма 2 лучших, с", "Год рождения", "Пол", "Разряд", "Клуб",
            )))
            widths = listOf(26) + List(k) { 12 } + listOf(11, 11, 11, 9, 7, 13, 13, 6, 9, 18)
            byBib.forEach { a ->
                val card = a.bib?.let(athlete)
                row(listOf(txt(a.title, Xlsx.Style.BOLD)) + (0 until k).map { i ->
                    val one = a.rows.getOrNull(i)
                    val t = one?.let { time(it) }
                    if (one == null) empty else if (t != null) sec(t, mark(t)) else txt(one.display)
                } + listOf(
                    sec(a.best, mark(a.best)), sec(a.worst), sec(a.average, rounded = true),
                    num(a.times.size), num(a.dnf), sec(a.twoRunSum),
                    card?.let { num(it.birthYear) } ?: txt(""), txt(card?.gender?.mark.orEmpty()), txt(card?.rank.orEmpty()), txt(card?.club.orEmpty()),
                ))
            }
            val last = 4 + byBib.size
            blank()
            bestRow?.let { row(txt("Лучшее по всем", Xlsx.Style.BOLD), sec(best, Xlsx.Style.BEST), txt(label(it))) }
            worstRow?.let { row(txt("Худшее по всем", Xlsx.Style.BOLD), sec(worst), txt(label(it))) }
            average(times)?.let { row(txt("Среднее по всем", Xlsx.Style.BOLD), num(it, Xlsx.Style.SECONDS)) }
            if (best != null && worst != null) row(txt("Разница", Xlsx.Style.BOLD), num(worst - best, Xlsx.Style.SECONDS))
            if (best != null) {
                val cb = Xlsx.column(k + 1)
                val cw = Xlsx.column(k + 2)
                chart = Xlsx.Chart(
                    true, "Лучшее и худшее время у каждого, с", "\$A\$5:\$A\$$last",
                    listOf(
                        Xlsx.Series("Лучшее, с", "\$$cb\$5:\$$cb\$$last", PALETTE[2]),
                        Xlsx.Series("Худшее, с", "\$$cw\$5:\$$cw\$$last", PALETTE[1]),
                    ),
                    "Спортсмен", "Время, с", 0, last + 7, max(8, min(k + 6, 14)), 20, yMin = 0.0,
                )
            }
        }

        fun summary(period: String, discipline: String, conditions: String, now: Long) = Xlsx.Sheet("Сводка", listOf(34, 34)).apply {
            val date = SimpleDateFormat("d MMMM yyyy, HH:mm", Locale("ru", "RU"))
            fun kv(key: String, value: Xlsx.Cell) = row(txt(key, Xlsx.Style.BOLD), value)
            row(txt("Статистика тренировки", Xlsx.Style.TITLE))
            row(txt("СплитТайм SBL · Ski&Board Liberty", Xlsx.Style.SUBTITLE))
            blank()
            kv("Период", txt(period))
            kv("Вид гонки", txt(discipline))
            if (conditions.isNotBlank()) kv("Условия", txt(conditions))
            if (results.isNotEmpty()) {
                kv("Первая и последняя попытка", txt("${date.format(Date(results.first().at))} — ${date.format(Date(results.last().at))}"))
            }
            kv("Спортсменов", num(ranked.count { it.bib != null }))
            kv("Попыток всего", num(results.count { it.display.uppercase() != "DNS" }))
            kv("Финишей", num(times.size))
            kv("Сходов (DNF)", num(results.count { it.display.uppercase() == "DNF" }))
            if (best != null) kv("Лучшее время, с", sec(best, Xlsx.Style.BEST))
            bestRow?.takeIf { it.bib != null }?.let { kv("Лучшее время показал", txt(label(it))) }
            average(times)?.let { kv("Среднее время, с", num(round(it), Xlsx.Style.SECONDS)) }
            median(times)?.let { kv("Медиана, с", num(it, Xlsx.Style.SECONDS)) }
            if (worst != null) kv("Худшее время, с", sec(worst))
            spread(times)?.let { kv("Разброс (стандартное отклонение), с", num(it, Xlsx.Style.SECONDS)) }
            if (best != null && worst != null) kv("Разница лучшего и худшего, с", num(worst - best, Xlsx.Style.SECONDS))
            if (results.any { it.demo }) kv("Примечание", txt("Есть результаты демо-режима"))
            blank()
            row(txt("Создано ${date.format(Date(now))}", Xlsx.Style.SUBTITLE))
        }

        fun athletes() = Xlsx.Sheet("Спортсмены", listOf(8, 26, 9, 9, 7, 11, 11, 11, 11, 11, 12, 12, 13), 3).apply {
            row(txt("Спортсмены — по лучшему времени", Xlsx.Style.TITLE))
            row(txt(subtitle, Xlsx.Style.SUBTITLE))
            row(headers(listOf(
                "Место", "Спортсмен", "Попыток", "Финишей", "DNF", "Лучшее, с", "Среднее, с", "Медиана, с", "Худшее, с",
                "Разброс, с", "Последнее, с", "Прогресс, с", "Отставание от лидера, с",
            )))
            val leader = ranked.firstOrNull { it.ranked }?.best
            ranked.forEachIndexed { i, a ->
                val gap = if (a.bib != null && a.best != null && leader != null) a.best - leader else null
                row(
                    if (a.ranked) num(i + 1) else txt("—"), txt(a.title, Xlsx.Style.BOLD),
                    num(a.attempts), num(a.times.size), num(a.dnf),
                    sec(a.best, if (i == 0) Xlsx.Style.BEST else Xlsx.Style.SECONDS), sec(a.average, rounded = true),
                    sec(median(a.times), rounded = true), sec(a.worst), sec(spread(a.times)), sec(a.times.lastOrNull()), sec(a.trend), sec(gap),
                )
            }
            val last = 3 + ranked.size
            blank()
            row(txt("Прогресс — последняя попытка минус первая: меньше нуля значит, спортсмен стал быстрее. Разброс — стандартное отклонение времени.", Xlsx.Style.SUBTITLE))
            if (ranked.isNotEmpty()) {
                chart = Xlsx.Chart(
                    true, "Лучшее время спортсменов, с", "\$B\$4:\$B\$$last",
                    listOf(Xlsx.Series("Лучшее, с", "\$F\$4:\$F\$$last", PALETTE[0])),
                    "Спортсмен", "Время, с", 0, last + 3, 10, 20, yMin = 0.0,
                )
            }
        }

        fun attempts() = Xlsx.Sheet("Попытки", listOf(6, 20, 24, 9, 13, 9, 15, 17, 20, 8), 3).apply {
            row(txt("Все попытки по порядку", Xlsx.Style.TITLE))
            row(txt(subtitle, Xlsx.Style.SUBTITLE))
            row(headers(listOf(
                "№", "Время", "Спортсмен", "Попытка", "Результат, с", "Статус", "Отставание от лучшего, с",
                "Отставание от личного лучшего, с", "Вид гонки", "Демо",
            )))
            val numbers = HashMap<Int?, Int>()
            val personal = ranked.associate { it.bib to it.best }
            results.forEachIndexed { i, one ->
                val attempt = (numbers[one.bib] ?: 0) + 1
                numbers[one.bib] = attempt
                val t = time(one)
                val own = personal[one.bib]
                row(
                    num(i + 1), moment(one.at), txt(number(one.bib) + nameOf(one)?.let { " · $it" }.orEmpty(), Xlsx.Style.BOLD),
                    num(attempt), sec(t, mark(t)), txt(if (t == null) one.display else "финиш"),
                    sec(if (t != null && best != null) t - best else null), sec(if (t != null && own != null) t - own else null),
                    txt(one.mode), txt(if (one.demo) "да" else ""),
                )
            }
            val last = 3 + results.size
            if (results.isNotEmpty()) {
                chart = Xlsx.Chart(
                    false, "Время по попыткам, с", "\$A\$4:\$A\$$last",
                    listOf(Xlsx.Series("Результат, с", "\$E\$4:\$E\$$last", PALETTE[0])),
                    "Попытка по порядку", "Время, с", 0, last + 2, 9, 20, range?.first, range?.second,
                )
            }
        }

        /** Строки — номер попытки, столбцы — спортсмены; на графике восемь лучших. */
        fun progress() = Xlsx.Sheet("Прогресс", listOf(10) + List(ranked.size) { 11 }, 3).apply {
            row(txt("Прогресс спортсменов по попыткам", Xlsx.Style.TITLE))
            row(txt("Время каждой попытки, с. Пустая ячейка — DNF или попытки не было. На графике — 8 лучших.", Xlsx.Style.SUBTITLE))
            row(headers(listOf("Попытка") + ranked.map { "№ ${it.title}" }))
            val count = ranked.maxOfOrNull { it.rows.size } ?: 0
            for (k in 0 until count) {
                row(listOf(txt("${k + 1}", Xlsx.Style.BOLD)) + ranked.map { a -> sec(a.rows.getOrNull(k)?.let { time(it) }) })
            }
            val last = 3 + count
            val charted = ranked.take(PALETTE.size).withIndex().filter { it.value.best != null }
            if (count > 0 && charted.isNotEmpty()) {
                chart = Xlsx.Chart(
                    false, "Прогресс по попыткам, с", "\$A\$4:\$A\$$last",
                    charted.map { (i, a) ->
                        val c = Xlsx.column(i + 1)
                        Xlsx.Series("№ ${a.title}", "\$$c\$4:\$$c\$$last", PALETTE[i])
                    },
                    "Попытка", "Время, с", 0, last + 2, max(8, min(ranked.size + 1, 12)), 22, range?.first, range?.second,
                )
            }
        }

        /** Лист на каждого спортсмена, не больше сорока: его попытки и график. */
        fun personal() = byBib.take(40).map { a ->
            Xlsx.Sheet("№ ${number(a.bib)}", listOf(12, 14, 22, 20), 3).apply {
                row(txt("Спортсмен № ${a.title}", Xlsx.Style.TITLE))
                row(txt(subtitle, Xlsx.Style.SUBTITLE))
                row(headers(listOf("Попытка", "Время, с", "Отставание от личного лучшего, с", "Время попытки")))
                a.rows.forEachIndexed { i, one ->
                    val t = time(one)
                    row(
                        txt("${i + 1}", Xlsx.Style.BOLD),
                        if (t == null) txt(one.display) else sec(t, if (t == a.best) Xlsx.Style.BEST else Xlsx.Style.SECONDS),
                        sec(if (t != null && a.best != null) t - a.best else null), moment(one.at),
                    )
                }
                val last = 3 + a.rows.size
                blank()
                a.best?.let { row(txt("Лучшее", Xlsx.Style.BOLD), sec(it, Xlsx.Style.BEST)) }
                a.worst?.let { row(txt("Худшее", Xlsx.Style.BOLD), sec(it)) }
                a.average?.let { row(txt("Среднее", Xlsx.Style.BOLD), num(it, Xlsx.Style.SECONDS)) }
                a.trend?.let { row(txt("Прогресс (последняя − первая)", Xlsx.Style.BOLD), num(it, Xlsx.Style.SECONDS)) }
                row(txt("Финишей / DNF", Xlsx.Style.BOLD), txt("${a.times.size} / ${a.dnf}"))
                val own = Xlsx.paddedRange(a.times)
                if (own != null) {
                    chart = Xlsx.Chart(
                        false, "№ ${number(a.bib)} — время по попыткам, с", "\$A\$4:\$A\$$last",
                        listOf(Xlsx.Series("Время, с", "\$B\$4:\$B\$$last", PALETTE[0])),
                        "Попытка", "Время, с", 5, 2, 9, 18, own.first, own.second,
                    )
                }
            }
        }
    }
}
