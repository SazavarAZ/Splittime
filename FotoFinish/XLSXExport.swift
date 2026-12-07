import Foundation

// Экспорт тренировки в Excel (.xlsx) без сторонних библиотек:
// .xlsx — это ZIP-архив с XML-файлами (листы, стили, диаграммы).

// MARK: - ZIP (без сжатия)

struct ZipWriter {
    private var data = Data()
    private var central = Data()
    private var count: UInt16 = 0

    private static let crcTable: [UInt32] = (0..<256).map { i -> UInt32 in
        var c = UInt32(i)
        for _ in 0..<8 { c = (c & 1) != 0 ? 0xEDB88320 ^ (c >> 1) : c >> 1 }
        return c
    }

    static func crc32(_ d: Data) -> UInt32 {
        var c: UInt32 = 0xFFFFFFFF
        for b in d { c = crcTable[Int((c ^ UInt32(b)) & 0xFF)] ^ (c >> 8) }
        return c ^ 0xFFFFFFFF
    }

    mutating func add(_ path: String, _ text: String) {
        add(path, Data(text.utf8))
    }

    mutating func add(_ path: String, _ content: Data) {
        let name = Data(path.utf8)
        let crc = Self.crc32(content)
        let offset = UInt32(data.count)
        let size = UInt32(content.count)
        // Время 01.01.2026 00:00 (DOS-формат) — фиксированное, чтобы файл был воспроизводимым.
        let dosTime: UInt16 = 0, dosDate: UInt16 = UInt16(((2026 - 1980) << 9) | (1 << 5) | 1)

        var local = Data()
        local.le32(0x04034b50); local.le16(20); local.le16(0x0800) // флаг UTF-8 в именах
        local.le16(0); local.le16(dosTime); local.le16(dosDate)
        local.le32(crc); local.le32(size); local.le32(size)
        local.le16(UInt16(name.count)); local.le16(0)
        data.append(local); data.append(name); data.append(content)

        var cd = Data()
        cd.le32(0x02014b50); cd.le16(20); cd.le16(20); cd.le16(0x0800)
        cd.le16(0); cd.le16(dosTime); cd.le16(dosDate)
        cd.le32(crc); cd.le32(size); cd.le32(size)
        cd.le16(UInt16(name.count)); cd.le16(0); cd.le16(0); cd.le16(0); cd.le16(0)
        cd.le32(0); cd.le32(offset)
        central.append(cd); central.append(name)
        count += 1
    }

    func finish() -> Data {
        var out = data
        let cdOffset = UInt32(out.count)
        out.append(central)
        var end = Data()
        end.le32(0x06054b50); end.le16(0); end.le16(0)
        end.le16(count); end.le16(count)
        end.le32(UInt32(central.count)); end.le32(cdOffset); end.le16(0)
        out.append(end)
        return out
    }
}

private extension Data {
    mutating func le16(_ v: UInt16) { var x = v.littleEndian; Swift.withUnsafeBytes(of: &x) { append(contentsOf: $0) } }
    mutating func le32(_ v: UInt32) { var x = v.littleEndian; Swift.withUnsafeBytes(of: &x) { append(contentsOf: $0) } }
}

// MARK: - Книга Excel

/// Значение ячейки.
enum XCell {
    case empty
    case text(String)
    case number(Double)
    case date(Date)
}

/// Стили ячеек (индексы в styles.xml).
enum XStyle: Int {
    case normal = 0, header = 1, title = 2, seconds = 3, dateTime = 4, bold = 5, best = 6, bordered = 7, subtitle = 8
}

struct XSheet {
    let name: String
    var rows: [[(XCell, XStyle)]] = []
    var widths: [Double] = []
    var freezeRows = 0
    var chart: XChart?

    mutating func row(_ cells: (XCell, XStyle)...) { rows.append(cells) }
    mutating func row(_ cells: [(XCell, XStyle)]) { rows.append(cells) }
    mutating func blank() { rows.append([]) }
}

struct XChart {
    enum Kind { case bar, line }
    struct Series {
        let name: String
        let values: String      // диапазон, например $E$4:$E$10
        let color: String       // RRGGBB
    }
    let kind: Kind
    let title: String
    let categories: String      // диапазон подписей
    let series: [Series]
    let xTitle: String
    let yTitle: String
    /// Где разместить: колонка и строка левого верхнего угла (с нуля), ширина и высота в ячейках.
    let col: Int, row: Int, width: Int, height: Int
    /// Пределы оси значений (nil — автоматически).
    var yMin: Double? = nil
    var yMax: Double? = nil

    /// Пределы для времени: чуть шире данных, чтобы линии не сливались.
    static func paddedRange(_ values: [Double]) -> (Double, Double)? {
        guard let lo = values.min(), let hi = values.max() else { return nil }
        let pad = max(0.5, (hi - lo) * 0.15)
        return ((max(0, lo - pad) * 10).rounded(.down) / 10, ((hi + pad) * 10).rounded(.up) / 10)
    }
}

enum XLSX {
    /// Категориальная палитра (фиксированный порядок, проверена на различимость при дальтонизме).
    static let palette = ["2A78D6", "EB6834", "1BAF7A", "EDA100", "E87BA4", "008300", "6250D6", "E34948"]

    static func build(_ sheets: [XSheet]) -> Data {
        var zip = ZipWriter()
        let charts = sheets.enumerated().filter { $0.element.chart != nil }

        var types = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">\
        <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>\
        <Default Extension="xml" ContentType="application/xml"/>\
        <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>\
        <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>\
        <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
        """
        for i in sheets.indices {
            types += "<Override PartName=\"/xl/worksheets/sheet\(i + 1).xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
        }
        for (n, _) in charts.enumerated() {
            types += "<Override PartName=\"/xl/drawings/drawing\(n + 1).xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>"
            types += "<Override PartName=\"/xl/charts/chart\(n + 1).xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawingml.chart+xml\"/>"
        }
        types += "</Types>"
        zip.add("[Content_Types].xml", types)

        zip.add("_rels/.rels", rels([
            ("rId1", "officeDocument", "xl/workbook.xml", nil),
            ("rId2", "", "docProps/core.xml", "http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties")
        ]))
        zip.add("docProps/core.xml", """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">\
        <dc:title>Статистика тренировки</dc:title><dc:creator>СплитТайм SBL · Ski&amp;Board Liberty</dc:creator></cp:coreProperties>
        """)

        var wb = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>
        """
        var wbRels: [(String, String, String, String?)] = []
        for (i, s) in sheets.enumerated() {
            wb += "<sheet name=\"\(esc(String(s.name.prefix(31))))\" sheetId=\"\(i + 1)\" r:id=\"rId\(i + 1)\"/>"
            wbRels.append(("rId\(i + 1)", "worksheet", "worksheets/sheet\(i + 1).xml", nil))
        }
        wb += "</sheets></workbook>"
        wbRels.append(("rId\(sheets.count + 1)", "styles", "styles.xml", nil))
        zip.add("xl/workbook.xml", wb)
        zip.add("xl/_rels/workbook.xml.rels", rels(wbRels))
        zip.add("xl/styles.xml", styles)

        var drawingNo = 0
        for (i, s) in sheets.enumerated() {
            zip.add("xl/worksheets/sheet\(i + 1).xml", sheetXML(s, hasDrawing: s.chart != nil))
            if let chart = s.chart {
                drawingNo += 1
                zip.add("xl/worksheets/_rels/sheet\(i + 1).xml.rels",
                        rels([("rId1", "drawing", "../drawings/drawing\(drawingNo).xml", nil)]))
                zip.add("xl/drawings/drawing\(drawingNo).xml", drawingXML(chart))
                zip.add("xl/drawings/_rels/drawing\(drawingNo).xml.rels",
                        rels([("rId1", "chart", "../charts/chart\(drawingNo).xml", nil)]))
                zip.add("xl/charts/chart\(drawingNo).xml", chartXML(chart, sheet: s.name))
            }
        }
        return zip.finish()
    }

    // MARK: XML

    static func esc(_ s: String) -> String {
        var out = ""
        for ch in s.unicodeScalars {
            switch ch {
            case "&": out += "&amp;"
            case "<": out += "&lt;"
            case ">": out += "&gt;"
            case "\"": out += "&quot;"
            default:
                // Управляющие символы недопустимы в XML.
                if ch.value < 0x20 && ch != "\t" && ch != "\n" && ch != "\r" { continue }
                out.unicodeScalars.append(ch)
            }
        }
        return out
    }

    static func column(_ i: Int) -> String {
        var n = i + 1, s = ""
        while n > 0 {
            let r = (n - 1) % 26
            s = String(UnicodeScalar(65 + r)!) + s
            n = (n - 1) / 26
        }
        return s
    }

    static func number(_ v: Double) -> String {
        v.isFinite ? String(format: "%.6f", v) : "0"
    }

    /// Дата Excel: дни с 30.12.1899 в местном времени.
    static func excelDate(_ d: Date) -> Double {
        let local = d.timeIntervalSince1970 + Double(TimeZone.current.secondsFromGMT(for: d))
        return local / 86400 + 25569
    }

    private static func rels(_ items: [(String, String, String, String?)]) -> String {
        var s = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
        for (id, type, target, full) in items {
            let t = full ?? "http://schemas.openxmlformats.org/officeDocument/2006/relationships/\(type)"
            s += "<Relationship Id=\"\(id)\" Type=\"\(t)\" Target=\"\(target)\"/>"
        }
        return s + "</Relationships>"
    }

    private static func sheetXML(_ s: XSheet, hasDrawing: Bool) -> String {
        var x = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
        if s.freezeRows > 0 {
            x += "<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"\(s.freezeRows)\" topLeftCell=\"A\(s.freezeRows + 1)\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>"
        }
        if !s.widths.isEmpty {
            x += "<cols>"
            for (i, w) in s.widths.enumerated() {
                x += "<col min=\"\(i + 1)\" max=\"\(i + 1)\" width=\"\(w)\" customWidth=\"1\"/>"
            }
            x += "</cols>"
        }
        x += "<sheetData>"
        for (r, row) in s.rows.enumerated() {
            x += "<row r=\"\(r + 1)\">"
            for (c, (value, style)) in row.enumerated() {
                let ref = "\(column(c))\(r + 1)"
                let st = style == .normal ? "" : " s=\"\(style.rawValue)\""
                switch value {
                case .empty: x += "<c r=\"\(ref)\"\(st)/>"
                case .number(let v): x += "<c r=\"\(ref)\"\(st)><v>\(number(v))</v></c>"
                case .date(let d): x += "<c r=\"\(ref)\"\(st)><v>\(number(excelDate(d)))</v></c>"
                case .text(let t):
                    x += "<c r=\"\(ref)\"\(st) t=\"inlineStr\"><is><t xml:space=\"preserve\">\(esc(t))</t></is></c>"
                }
            }
            x += "</row>"
        }
        x += "</sheetData>"
        if hasDrawing { x += "<drawing r:id=\"rId1\"/>" }
        return x + "</worksheet>"
    }

    private static func drawingXML(_ c: XChart) -> String {
        """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart">\
        <xdr:twoCellAnchor><xdr:from><xdr:col>\(c.col)</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>\(c.row)</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>\
        <xdr:to><xdr:col>\(c.col + c.width)</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>\(c.row + c.height)</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>\
        <xdr:graphicFrame macro=""><xdr:nvGraphicFramePr><xdr:cNvPr id="2" name="\(esc(c.title))"/><xdr:cNvGraphicFramePr/></xdr:nvGraphicFramePr>\
        <xdr:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></xdr:xfrm>\
        <a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/chart"><c:chart r:id="rId1"/></a:graphicData></a:graphic>\
        </xdr:graphicFrame><xdr:clientData/></xdr:twoCellAnchor></xdr:wsDr>
        """
    }

    private static func richTitle(_ t: String, size: Int) -> String {
        "<c:title><c:tx><c:rich><a:bodyPr/><a:p><a:pPr><a:defRPr sz=\"\(size)\" b=\"1\"/></a:pPr><a:r><a:rPr lang=\"ru-RU\" sz=\"\(size)\" b=\"1\"/><a:t>\(esc(t))</a:t></a:r></a:p></c:rich></c:tx><c:overlay val=\"0\"/></c:title>"
    }

    private static func chartXML(_ c: XChart, sheet: String) -> String {
        let sn = "'" + sheet.replacingOccurrences(of: "'", with: "''") + "'"
        var series = ""
        for (i, s) in c.series.enumerated() {
            series += "<c:ser><c:idx val=\"\(i)\"/><c:order val=\"\(i)\"/><c:tx><c:v>\(esc(s.name))</c:v></c:tx>"
            switch c.kind {
            case .bar:
                series += "<c:spPr><a:solidFill><a:srgbClr val=\"\(s.color)\"/></a:solidFill></c:spPr><c:invertIfNegative val=\"0\"/>"
                series += "<c:dLbls><c:numFmt formatCode=\"0.00\" sourceLinked=\"0\"/><c:spPr><a:noFill/><a:ln><a:noFill/></a:ln></c:spPr><c:txPr><a:bodyPr/><a:lstStyle/><a:p><a:pPr><a:defRPr sz=\"800\"/></a:pPr><a:endParaRPr lang=\"ru-RU\"/></a:p></c:txPr><c:showLegendKey val=\"0\"/><c:showVal val=\"1\"/><c:showCatName val=\"0\"/><c:showSerName val=\"0\"/><c:showPercent val=\"0\"/><c:showBubbleSize val=\"0\"/></c:dLbls>"
            case .line:
                series += "<c:spPr><a:ln w=\"25400\" cap=\"rnd\"><a:solidFill><a:srgbClr val=\"\(s.color)\"/></a:solidFill><a:round/></a:ln></c:spPr>"
                series += "<c:marker><c:symbol val=\"circle\"/><c:size val=\"6\"/><c:spPr><a:solidFill><a:srgbClr val=\"\(s.color)\"/></a:solidFill><a:ln w=\"12700\"><a:solidFill><a:srgbClr val=\"FFFFFF\"/></a:solidFill></a:ln></c:spPr></c:marker>"
            }
            series += "<c:cat><c:strRef><c:f>\(sn)!\(c.categories)</c:f></c:strRef></c:cat>"
            series += "<c:val><c:numRef><c:f>\(sn)!\(s.values)</c:f></c:numRef></c:val>"
            if c.kind == .line { series += "<c:smooth val=\"0\"/>" }
            series += "</c:ser>"
        }
        let plot: String
        switch c.kind {
        case .bar:
            plot = "<c:barChart><c:barDir val=\"col\"/><c:grouping val=\"clustered\"/><c:varyColors val=\"0\"/>\(series)<c:gapWidth val=\"60\"/><c:axId val=\"1001\"/><c:axId val=\"1002\"/></c:barChart>"
        case .line:
            plot = "<c:lineChart><c:grouping val=\"standard\"/><c:varyColors val=\"0\"/>\(series)<c:marker val=\"1\"/><c:axId val=\"1001\"/><c:axId val=\"1002\"/></c:lineChart>"
        }
        let legend = c.series.count > 1
            ? "<c:legend><c:legendPos val=\"r\"/><c:overlay val=\"0\"/></c:legend>"
            : ""
        var yLimits = ""
        if let v = c.yMax { yLimits += "<c:max val=\"\(number(v))\"/>" }
        if let v = c.yMin { yLimits += "<c:min val=\"\(number(v))\"/>" }
        let axisText = "<c:txPr><a:bodyPr/><a:lstStyle/><a:p><a:pPr><a:defRPr sz=\"900\"><a:solidFill><a:srgbClr val=\"595959\"/></a:solidFill></a:defRPr></a:pPr><a:endParaRPr lang=\"ru-RU\"/></a:p></c:txPr>"
        return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <c:chartSpace xmlns:c="http://schemas.openxmlformats.org/drawingml/2006/chart" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">\
        <c:roundedCorners val="0"/><c:chart>\(richTitle(c.title, size: 1300))<c:autoTitleDeleted val="0"/><c:plotArea><c:layout/>\(plot)\
        <c:catAx><c:axId val="1001"/><c:scaling><c:orientation val="minMax"/></c:scaling><c:delete val="0"/><c:axPos val="b"/>\(richTitle(c.xTitle, size: 900))\
        <c:numFmt formatCode="General" sourceLinked="1"/><c:majorTickMark val="none"/><c:minorTickMark val="none"/><c:tickLblPos val="low"/>\
        <c:spPr><a:ln><a:solidFill><a:srgbClr val="BFBFBF"/></a:solidFill></a:ln></c:spPr>\(axisText)\
        <c:crossAx val="1002"/><c:crosses val="autoZero"/><c:auto val="1"/><c:lblAlgn val="ctr"/><c:lblOffset val="100"/><c:noMultiLvlLbl val="0"/></c:catAx>\
        <c:valAx><c:axId val="1002"/><c:scaling><c:orientation val="minMax"/>\(yLimits)</c:scaling><c:delete val="0"/><c:axPos val="l"/>\
        <c:majorGridlines><c:spPr><a:ln w="6350"><a:solidFill><a:srgbClr val="E6E6E6"/></a:solidFill></a:ln></c:spPr></c:majorGridlines>\(richTitle(c.yTitle, size: 900))\
        <c:numFmt formatCode="0.0" sourceLinked="0"/><c:majorTickMark val="none"/><c:minorTickMark val="none"/><c:tickLblPos val="nextTo"/>\
        <c:spPr><a:ln><a:noFill/></a:ln></c:spPr>\(axisText)<c:crossAx val="1001"/><c:crosses val="autoZero"/><c:crossBetween val="between"/></c:valAx>\
        </c:plotArea>\(legend)<c:plotVisOnly val="1"/><c:dispBlanksAs val="gap"/></c:chart></c:chartSpace>
        """
    }

    static let styles = """
    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
    <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">\
    <numFmts count="2"><numFmt numFmtId="164" formatCode="0.00"/><numFmt numFmtId="165" formatCode="dd.mm.yyyy hh:mm:ss"/></numFmts>\
    <fonts count="5"><font><sz val="11"/><name val="Calibri"/></font>\
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>\
    <font><b/><sz val="16"/><name val="Calibri"/></font>\
    <font><b/><sz val="11"/><name val="Calibri"/></font>\
    <font><sz val="10"/><color rgb="FF7F7F7F"/><name val="Calibri"/></font></fonts>\
    <fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>\
    <fill><patternFill patternType="solid"><fgColor rgb="FFFF7A00"/><bgColor indexed="64"/></patternFill></fill>\
    <fill><patternFill patternType="solid"><fgColor rgb="FFD9F7E1"/><bgColor indexed="64"/></patternFill></fill></fills>\
    <borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border>\
    <border><left/><right/><top/><bottom style="thin"><color rgb="FFDDDDDD"/></bottom><diagonal/></border></borders>\
    <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>\
    <cellXfs count="9">\
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>\
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>\
    <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>\
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>\
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>\
    <xf numFmtId="0" fontId="3" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1"/>\
    <xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>\
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"><alignment horizontal="left"/></xf>\
    <xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1"/>\
    </cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>
    """
}

// MARK: - Отчёт о тренировке

private typealias XC = (XCell, XStyle)
private func txt(_ s: String, _ st: XStyle = .bordered) -> XC { (XCell.text(s), st) }
private func num(_ v: Double, _ st: XStyle = .bordered) -> XC { (XCell.number(v), st) }
/// Время в секундах или пустая ячейка.
private func sec(_ v: Double?, _ st: XStyle = .seconds) -> XC {
    guard let v else { return (XCell.empty, XStyle.bordered) }
    return (XCell.number(v), st)
}
private func headers(_ titles: [String]) -> [XC] { titles.map { txt($0, .header) } }
private func bib(_ a: Int?) -> String { a.map { String(format: "%03d", $0) } ?? "—" }
/// «007 · Иванов Пётр» — номер с именем из списка спортсменов.
private func bibName(_ a: AthleteStats) -> String { a.name.map { bib(a.athlete) + " · " + $0 } ?? bib(a.athlete) }

enum TrainingReport {
    /// Книга Excel: «Сводка», «Спортсмены», «Попытки», «Прогресс» — с диаграммами.
    static func workbook(_ s: TrainingStats, period: String, discipline: String, conditions: String = "",
                         now: Date = Date()) -> Data {
        let best = s.bestResult?.seconds
        let dateFmt = DateFormatter()
        dateFmt.locale = Locale(identifier: "ru_RU")
        dateFmt.dateFormat = "d MMMM yyyy, HH:mm"

        // 1. Сводка
        var summary = XSheet(name: "Сводка", widths: [34, 34])
        summary.row(txt("Статистика тренировки", .title))
        summary.row(txt("СплитТайм SBL · Ski&Board Liberty", .subtitle))
        summary.blank()
        func kv(_ k: String, _ v: XCell, _ st: XStyle = .bordered) { summary.row([txt(k, .bold), (v, st)]) }
        kv("Период", .text(period))
        kv("Вид гонки", .text(discipline))
        if !conditions.isEmpty { kv("Условия", .text(conditions)) }
        if let a = s.start, let b = s.end { kv("Первая и последняя попытка", .text("\(dateFmt.string(from: a)) — \(dateFmt.string(from: b))")) }
        kv("Спортсменов", .number(Double(s.athleteCount)))
        kv("Попыток всего", .number(Double(s.attempts)))
        kv("Финишей", .number(Double(s.times.count)))
        kv("Сходов (DNF)", .number(Double(s.dnfCount)))
        if let best { kv("Лучшее время, с", .number(best), .best) }
        if let b = s.bestResult, b.athlete != nil { kv("Лучшее время показал", .text(b.athleteLabel)) }
        if let v = s.average { kv("Среднее время, с", .number(v), .seconds) }
        if let v = s.median { kv("Медиана, с", .number(v), .seconds) }
        if let v = s.times.max() { kv("Худшее время, с", .number(v), .seconds) }
        if let v = s.spread { kv("Разброс (стандартное отклонение), с", .number(v), .seconds) }
        if let b = best, let w = s.times.max() { kv("Разница лучшего и худшего, с", .number(w - b), .seconds) }
        if s.results.contains(where: \.isDemo) { kv("Примечание", .text("Есть результаты демо-режима")) }
        summary.blank()
        summary.row(txt("Создано \(dateFmt.string(from: now))", .subtitle))

        // 2. Спортсмены
        var athletes = XSheet(name: "Спортсмены", widths: [8, 26, 9, 9, 7, 11, 11, 11, 11, 11, 12, 12, 13], freezeRows: 3)
        athletes.row(txt("Спортсмены — по лучшему времени", .title))
        athletes.row(txt("\(period) · \(discipline)", .subtitle))
        athletes.row(headers(["Место", "Спортсмен", "Попыток", "Финишей", "DNF", "Лучшее, с", "Среднее, с", "Медиана, с", "Худшее, с",
                              "Разброс, с", "Последнее, с", "Прогресс, с", "Отставание от лидера, с"]))
        let ranked = s.athletes
        for (i, a) in ranked.enumerated() {
            let sorted = a.times.sorted()
            let median: Double? = sorted.isEmpty ? nil
                : sorted.count % 2 == 1 ? sorted[sorted.count / 2] : (sorted[sorted.count / 2 - 1] + sorted[sorted.count / 2]) / 2
            var gap: Double?
            if a.athlete != nil, let b = a.best, let leader = ranked.first(where: { TrainingStats.isRanked($0) })?.best { gap = b - leader }
            let place: XC = TrainingStats.isRanked(a) ? num(Double(i + 1)) : txt("—")
            let row: [XC] = [
                place, txt(bibName(a), .bold),
                num(Double(a.attempts)), num(Double(a.times.count)), num(Double(a.dnf)),
                sec(a.best, i == 0 ? .best : .seconds), sec(a.average), sec(median), sec(a.worst),
                sec(a.spread), sec(a.last), sec(a.trend), sec(gap)
            ]
            athletes.row(row)
        }
        let aLast = 3 + ranked.count
        athletes.blank()
        athletes.row(txt("Прогресс — последняя попытка минус первая: меньше нуля значит, спортсмен стал быстрее. Разброс — стандартное отклонение времени.", .subtitle))
        if !ranked.isEmpty {
            athletes.chart = XChart(kind: .bar, title: "Лучшее время спортсменов, с", categories: "$B$4:$B$\(aLast)",
                                    series: [.init(name: "Лучшее, с", values: "$F$4:$F$\(aLast)", color: XLSX.palette[0])],
                                    xTitle: "Спортсмен", yTitle: "Время, с",
                                    col: 0, row: aLast + 3, width: 10, height: 20, yMin: 0)
        }

        // 3. Попытки
        var attempts = XSheet(name: "Попытки", widths: [6, 20, 24, 9, 13, 9, 15, 17, 20, 8], freezeRows: 3)
        attempts.row(txt("Все попытки по порядку", .title))
        attempts.row(txt("\(period) · \(discipline)", .subtitle))
        attempts.row(headers(["№", "Время", "Спортсмен", "Попытка", "Результат, с", "Статус", "Отставание от лучшего, с",
                              "Отставание от личного лучшего, с", "Вид гонки", "Демо"]))
        var attemptNo: [Int?: Int] = [:]
        let personalBest = Dictionary(uniqueKeysWithValues: ranked.map { ($0.athlete, $0.best) })
        for (i, r) in s.results.enumerated() {
            attemptNo[r.athlete, default: 0] += 1
            let t = r.seconds
            var gapBest: Double?, gapPersonal: Double?
            if let t, let b = best { gapBest = t - b }
            if let t, let pb = personalBest[r.athlete] ?? nil { gapPersonal = t - pb }
            let isBest = t != nil && t == best
            let row: [XC] = [
                num(Double(i + 1)), (XCell.date(r.date), XStyle.dateTime), txt(r.name.map { bib(r.athlete) + " · " + $0 } ?? bib(r.athlete), .bold),
                num(Double(attemptNo[r.athlete] ?? 1)), sec(t, isBest ? .best : .seconds),
                txt(t == nil ? r.text : "финиш"), sec(gapBest), sec(gapPersonal),
                txt(r.mode), txt(r.isDemo ? "да" : "")
            ]
            attempts.row(row)
        }
        let rLast = 3 + s.results.count
        if !s.results.isEmpty {
            attempts.chart = XChart(kind: .line, title: "Время по попыткам, с", categories: "$A$4:$A$\(rLast)",
                                    series: [.init(name: "Результат, с", values: "$E$4:$E$\(rLast)", color: XLSX.palette[0])],
                                    xTitle: "Попытка по порядку", yTitle: "Время, с",
                                    col: 0, row: rLast + 2, width: 9, height: 20,
                                    yMin: XChart.paddedRange(s.times)?.0, yMax: XChart.paddedRange(s.times)?.1)
        }

        // 4. Прогресс: строки — номер попытки, столбцы — спортсмены (8 лучших на графике)
        var progress = XSheet(name: "Прогресс", freezeRows: 3)
        progress.row(txt("Прогресс спортсменов по попыткам", .title))
        progress.row(txt("Время каждой попытки, с. Пустая ячейка — DNF или попытки не было. На графике — 8 лучших.", .subtitle))
        var perAthlete: [Int?: [Double?]] = [:]
        for r in s.results { perAthlete[r.athlete, default: []].append(r.seconds) }
        let maxAttempts = perAthlete.values.map(\.count).max() ?? 0
        progress.row(headers(["Попытка"] + ranked.map { "№ " + bibName($0) }))
        progress.widths = [10] + Array(repeating: 11, count: ranked.count)
        for k in 0..<maxAttempts {
            var row: [XC] = [txt("\(k + 1)", .bold)]
            for a in ranked {
                let list = perAthlete[a.athlete] ?? []
                row.append(sec(k < list.count ? list[k] : nil))
            }
            progress.row(row)
        }
        let pLast = 3 + maxAttempts
        let charted = ranked.prefix(XLSX.palette.count).enumerated().filter { $0.element.best != nil }
        if maxAttempts > 0, !charted.isEmpty {
            progress.chart = XChart(kind: .line, title: "Прогресс по попыткам, с", categories: "$A$4:$A$\(pLast)",
                                    series: charted.map { (i, a) -> XChart.Series in
                                        let c = XLSX.column(i + 1)
                                        return XChart.Series(name: "№ " + bibName(a),
                                                             values: "$\(c)$4:$\(c)$\(pLast)", color: XLSX.palette[i])
                                    },
                                    xTitle: "Попытка", yTitle: "Время, с",
                                    col: 0, row: pLast + 2, width: max(8, min(ranked.count + 1, 12)), height: 22,
                                    yMin: XChart.paddedRange(s.times)?.0, yMax: XChart.paddedRange(s.times)?.1)
        }

        // 0. Протокол: номера по порядку, попытки в столбцах, лучшее/худшее у каждого и по всем
        var proto = XSheet(name: "Протокол", freezeRows: 4)
        let k = s.maxAttempts
        let byAthlete = s.attemptsByAthlete
        let worst = s.worstResult?.seconds
        proto.row(txt("Протокол тренировки", .title))
        proto.row(txt("\(period) · \(discipline)", .subtitle))
        proto.row(txt("Зелёным — лучшее время тренировки. У каждого спортсмена справа — его лучшее, худшее и среднее.", .subtitle))
        proto.row(headers(["Спортсмен"] + (0..<k).map { "Попытка \($0 + 1), с" }
                          + ["Лучшее, с", "Худшее, с", "Среднее, с", "Финишей", "DNF", "Сумма 2 лучших, с", "Год рождения", "Пол", "Разряд", "Клуб"]))
        proto.widths = [26] + Array(repeating: 12, count: k) + [11, 11, 11, 9, 7, 13, 13, 6, 9, 18]
        let bibs = s.byBib
        for a in bibs {
            let list = byAthlete[a.athlete] ?? []
            var row: [XC] = [txt(bibName(a), .bold)]
            for i in 0..<k {
                guard i < list.count else { row.append((XCell.empty, XStyle.bordered)); continue }
                let r = list[i]
                if let t = r.seconds { row.append(sec(t, t == best ? .best : .seconds)) } else { row.append(txt(r.text)) }
            }
            row += [sec(a.best, a.best != nil && a.best == best ? .best : .seconds), sec(a.worst), sec(a.average),
                    num(Double(a.times.count)), num(Double(a.dnf)), sec(a.twoRunSum),
                    a.info.map { num(Double($0.birthYear)) } ?? txt(""), txt(a.info?.gender.rawValue ?? ""),
                    txt(a.info?.rank ?? ""), txt(a.info?.club ?? "")]
            proto.row(row)
        }
        let protoLast = 4 + bibs.count
        proto.blank()
        if let b = s.bestResult, let t = b.seconds {
            proto.row([txt("Лучшее по всем", .bold), (XCell.number(t), XStyle.best), txt(b.athleteLabel)])
        }
        if let w = s.worstResult, let t = w.seconds {
            proto.row([txt("Худшее по всем", .bold), (XCell.number(t), XStyle.seconds), txt(w.athleteLabel)])
        }
        if let v = s.average { proto.row([txt("Среднее по всем", .bold), (XCell.number(v), XStyle.seconds)]) }
        if let b = best, let w = worst { proto.row([txt("Разница", .bold), (XCell.number(w - b), XStyle.seconds)]) }
        if !bibs.isEmpty, bibs.contains(where: { $0.best != nil }) {
            let cb = XLSX.column(k + 1), cw = XLSX.column(k + 2)
            proto.chart = XChart(kind: .bar, title: "Лучшее и худшее время у каждого, с", categories: "$A$5:$A$\(protoLast)",
                                 series: [.init(name: "Лучшее, с", values: "$\(cb)$5:$\(cb)$\(protoLast)", color: XLSX.palette[2]),
                                          .init(name: "Худшее, с", values: "$\(cw)$5:$\(cw)$\(protoLast)", color: XLSX.palette[1])],
                                 xTitle: "Спортсмен", yTitle: "Время, с",
                                 col: 0, row: protoLast + 7, width: max(8, min(k + 6, 14)), height: 20, yMin: 0)
        }

        // 5. Лист на каждого спортсмена: его попытки и график
        var personal: [XSheet] = []
        for a in bibs.prefix(40) where !(byAthlete[a.athlete] ?? []).isEmpty {
            let list = byAthlete[a.athlete] ?? []
            var sh = XSheet(name: "№ " + bib(a.athlete), widths: [12, 14, 22, 20], freezeRows: 3)
            sh.row(txt("Спортсмен № " + bibName(a), .title))
            sh.row(txt("\(period) · \(discipline)", .subtitle))
            sh.row(headers(["Попытка", "Время, с", "Отставание от личного лучшего, с", "Время попытки"]))
            for (i, r) in list.enumerated() {
                let t = r.seconds
                var gap: Double?
                if let t, let pb = a.best { gap = t - pb }
                sh.row([txt("\(i + 1)", .bold),
                        t.map { sec($0, $0 == a.best ? .best : .seconds) } ?? txt(r.text),
                        sec(gap), (XCell.date(r.date), XStyle.dateTime)])
            }
            let last = 3 + list.count
            sh.blank()
            if let v = a.best { sh.row([txt("Лучшее", .bold), (XCell.number(v), XStyle.best)]) }
            if let v = a.worst { sh.row([txt("Худшее", .bold), (XCell.number(v), XStyle.seconds)]) }
            if let v = a.average { sh.row([txt("Среднее", .bold), (XCell.number(v), XStyle.seconds)]) }
            if let v = a.trend { sh.row([txt("Прогресс (последняя − первая)", .bold), (XCell.number(v), XStyle.seconds)]) }
            sh.row([txt("Финишей / DNF", .bold), txt("\(a.times.count) / \(a.dnf)")])
            if a.times.count > 0 {
                sh.chart = XChart(kind: .line, title: "№ \(bib(a.athlete)) — время по попыткам, с", categories: "$A$4:$A$\(last)",
                                  series: [.init(name: "Время, с", values: "$B$4:$B$\(last)", color: XLSX.palette[0])],
                                  xTitle: "Попытка", yTitle: "Время, с",
                                  col: 5, row: 2, width: 9, height: 18,
                                  yMin: XChart.paddedRange(a.times)?.0, yMax: XChart.paddedRange(a.times)?.1)
            }
            personal.append(sh)
        }

        return XLSX.build([proto, summary, athletes, attempts, progress] + personal)
    }
}
