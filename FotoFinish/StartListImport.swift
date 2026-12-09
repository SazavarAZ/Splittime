import Compression
import Foundation
import SwiftUI
import UniformTypeIdentifiers

// Импорт старт-листа из файла: Excel (.xlsx) или CSV/TXT (разделитель «;», «,» или табуляция).
// Столбцы узнаются по заголовкам («№», «Фамилия», «Имя», «ФИО», «Год рождения», «Дата рождения», «Пол»,
// «Разряд», «Клуб/Команда», «Группа»), без заголовков — порядок как при вставке:
// номер; фамилия; имя; год; пол; разряд; клуб. Порядок строк в файле = порядок старта.

enum StartListImport {
    struct Outcome: Equatable {
        /// Спортсмены в порядке строк файла.
        var athletes: [Athlete] = []
        /// Пропущенные строки с причиной: «Строка 7: нет года рождения».
        var skipped: [String] = []
        /// Пол определён по фамилии (в файле не было) — проверить.
        var guessedGender: [Int] = []
        /// Номера, выданные автоматически (в файле номера не было или он повторялся).
        var assignedBibs: [Int] = []
        /// Узнанные столбцы — для подсказки: «№, Фамилия, Имя, Год, Пол».
        var columns: [String] = []
    }

    enum Field: String, CaseIterable {
        case bib = "№", last = "Фамилия", first = "Имя", fio = "ФИО", year = "Год", gender = "Пол",
             rank = "Разряд", club = "Клуб", group = "Группа", rowNo = "№ п/п"
    }

    enum ImportError: LocalizedError {
        case unreadable, emptyFile, noSheet
        var errorDescription: String? {
            switch self {
            case .unreadable: return "Файл не удалось прочитать. Сохраните его в Excel как .xlsx или CSV."
            case .emptyFile: return "В файле нет строк."
            case .noSheet: return "В книге Excel не найден лист с данными."
            }
        }
    }

    // MARK: Файл → строки таблицы

    static func rows(from data: Data) throws -> [[String]] {
        if data.count > 4, data.prefix(2) == Data([0x50, 0x4B]) {   // «PK» — ZIP, значит .xlsx
            return try XLSXReader.firstSheetRows(data)
        }
        guard let text = decodeText(data) else { throw ImportError.unreadable }
        // Протокол федерации с колонками фиксированной ширины (судейская программа под Windows).
        if FederationProtocol.looksLike(text) { return FederationProtocol.rows(text) }
        let rows = csvRows(text)
        guard !rows.isEmpty else { throw ImportError.emptyFile }
        return rows
    }

    /// UTF-8 (с BOM или без), иначе Windows-1251 — так сохраняет CSV русский Excel.
    static func decodeText(_ data: Data) -> String? {
        var d = data
        if d.starts(with: [0xEF, 0xBB, 0xBF]) { d = d.dropFirst(3) }
        if let s = String(data: d, encoding: .utf8) { return s }
        if let s = String(data: d, encoding: .windowsCP1251) { return s }
        return String(data: d, encoding: .isoLatin1)
    }

    /// CSV с кавычками; разделитель — тот из «;», табуляции и «,», которого больше в первой строке.
    static func csvRows(_ text: String) -> [[String]] {
        let firstLine = text.split(whereSeparator: \.isNewline).first.map(String.init) ?? ""
        func count(_ ch: Character) -> Int {
            var n = 0, quoted = false
            for c in firstLine { if c == "\"" { quoted.toggle() } else if c == ch && !quoted { n += 1 } }
            return n
        }
        let candidates: [Character] = [";", "\t", ","]
        let sep = candidates.max { count($0) < count($1) }.flatMap { count($0) > 0 ? $0 : nil } ?? ";"

        var rows: [[String]] = []
        var row: [String] = []
        var field = ""
        var quoted = false
        var chars = Array(text.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n"))
        if chars.last != "\n" { chars.append("\n") }
        var i = 0
        while i < chars.count {
            let c = chars[i]
            if quoted {
                if c == "\"" {
                    if i + 1 < chars.count, chars[i + 1] == "\"" { field.append("\""); i += 1 } else { quoted = false }
                } else {
                    field.append(c)
                }
            } else if c == "\"" && field.isEmpty {
                quoted = true
            } else if c == sep {
                row.append(field); field = ""
            } else if c == "\n" {
                row.append(field); field = ""
                if row.contains(where: { !$0.trimmingCharacters(in: .whitespaces).isEmpty }) { rows.append(row) }
                row = []
            } else {
                field.append(c)
            }
            i += 1
        }
        return rows
    }

    // MARK: Заголовки

    static func normalize(_ s: String) -> String {
        let lower = s.lowercased().replacingOccurrences(of: "ё", with: "е")
        let kept = lower.map { ch -> Character in ch.isLetter || ch.isNumber || ch == "№" || ch == "/" ? ch : " " }
        return String(kept).split(separator: " ").joined(separator: " ")
    }

    /// Какое поле в этом заголовке. nil — столбец не нужен.
    static func field(forHeader raw: String) -> Field? {
        let h = normalize(raw)
        guard !h.isEmpty else { return nil }
        if h.contains("п/п") || h == "пп" || h == "№ пп" { return .rowNo }
        if h.contains("фио") || (h.contains("фамилия") && h.contains("имя"))
            || ["спортсмен", "участник", "athlete", "full name", "name surname", "competitor"].contains(h) { return .fio }
        if h.contains("фамил") || h.contains("surname") || h.contains("last name") || h == "lastname" { return .last }
        if h == "имя" || h.contains("first name") || h == "firstname" || h == "name" { return .first }
        if h.contains("рожд") || ["год", "г р", "гр", "yob", "born", "birth", "birth year", "dob", "year"].contains(h)
            || h.contains("date of birth") || h.contains("birthdate") { return .year }
        if h.hasPrefix("пол") || ["gender", "sex", "м/ж", "мж"].contains(h) { return .gender }
        if h.contains("разряд") || h.contains("звание") || h.contains("квалиф") || h == "rank" { return .rank }
        if h.contains("клуб") || h.contains("команд") || h.contains("школ") || h.contains("организац")
            || h.contains("club") || h.contains("team") { return .club }
        if h.contains("групп") || h.contains("категор") || h == "class" || h == "age group" { return .group }
        if h.contains("номер") || h.hasPrefix("№") || ["bib", "no", "nr", "n", "ст №", "старт №"].contains(h) { return .bib }
        return nil
    }

    /// Строка заголовка среди первых 10 строк: узнаны имя (или ФИО) и ещё хотя бы одно поле.
    static func headerMap(_ rows: [[String]]) -> (row: Int, map: [Field: Int])? {
        for (r, row) in rows.prefix(10).enumerated() {
            var map: [Field: Int] = [:]
            for (i, cell) in row.enumerated() {
                guard let f = field(forHeader: cell), map[f] == nil else { continue }
                map[f] = i
            }
            let hasName = map[.fio] != nil || map[.last] != nil
            if hasName && map.count >= 2 { return (r, map) }
        }
        return nil
    }

    // MARK: Значения

    /// Год рождения: «2014», «14», «12.03.2014», «2014-03-12», число-дата Excel (41700).
    static func year(_ raw: String) -> Int? {
        let s = raw.trimmingCharacters(in: .whitespaces)
        guard !s.isEmpty else { return nil }
        let valid = Athlete.validYears
        // Четыре цифры подряд — год.
        let digits = s.split(whereSeparator: { !$0.isNumber })
        if let four = digits.first(where: { $0.count == 4 }).flatMap({ Int($0) }), valid.contains(four) { return four }
        // Число-дата Excel: дни от 30.12.1899.
        if let serial = Double(s.replacingOccurrences(of: ",", with: ".")), serial >= 2000, serial < 80000 {
            let date = Date(timeIntervalSince1970: (serial - 25569) * 86400)
            var cal = Calendar(identifier: .gregorian)
            cal.timeZone = TimeZone(identifier: "UTC")!
            let y = cal.component(.year, from: date)
            return valid.contains(y) ? y : nil
        }
        // Две цифры: «14» → 2014, «98» → 1998; в дате «12.03.14» — последняя группа.
        if let last = digits.last, last.count == 2, let two = Int(last), digits.count == 1 || digits.count == 3 {
            let now = Calendar(identifier: .gregorian).component(.year, from: Date()) % 100
            let y = two <= now ? 2000 + two : 1900 + two
            return valid.contains(y) ? y : nil
        }
        return nil
    }

    /// Пол: «М/Ж», «муж/жен», «юноши/девушки», «мальчики/девочки», «M/F/W», группы «М14», «Ж12», «U12 girls».
    static func gender(_ raw: String) -> Gender? {
        let t = normalize(raw)
        guard !t.isEmpty else { return nil }
        for w in ["жен", "дев", "girl", "women", "woman", "female", "lady", "ladies"] where t.contains(w) { return .female }
        for w in ["муж", "мал", "юнош", "boy", "men", "man", "male"] where t.contains(w) { return .male }
        return Gender.parse(t)
    }

    /// Пол по русской фамилии: «-ова», «-ева», «-ина», «-ая», «-ская» — женский, иначе мужской.
    static func genderByLastName(_ last: String) -> Gender {
        let l = last.lowercased().replacingOccurrences(of: "ё", with: "е")
        let female = ["ова", "ева", "ина", "ына", "ая", "яя"]
        return female.contains(where: { l.hasSuffix($0) }) ? .female : .male
    }

    static func bib(_ raw: String) -> Int? {
        let s = raw.trimmingCharacters(in: .whitespaces)
        if let d = Double(s.replacingOccurrences(of: ",", with: ".")), d == d.rounded(), (1...999).contains(Int(d)) { return Int(d) }
        let digits = s.filter(\.isNumber)
        guard !digits.isEmpty, digits.count <= 3, let n = Int(digits), (1...999).contains(n) else { return nil }
        return n
    }

    /// «Иванов Пётр Сергеевич» → («Иванов», «Пётр»).
    static func splitFIO(_ raw: String) -> (String, String) {
        let parts = raw.split(whereSeparator: { $0 == " " || $0 == "\u{00A0}" }).map(String.init)
        return (parts.first ?? "", parts.count > 1 ? parts[1] : "")
    }

    // MARK: Строки → спортсмены

    /// `taken` — номера, которые уже заняты (у новых без номера будут свободные).
    static func athletes(from rows: [[String]], taken: Set<Int> = []) -> Outcome {
        var out = Outcome()
        guard !rows.isEmpty else { return out }
        func cell(_ row: [String], _ i: Int?) -> String {
            guard let i, i < row.count else { return "" }
            return row[i].trimmingCharacters(in: .whitespacesAndNewlines)
        }

        let header = headerMap(rows)
        let map: [Field: Int]
        let dataRows: ArraySlice<[String]>
        let firstRow: Int
        if let header {
            map = header.map
            dataRows = rows.dropFirst(header.row + 1)
            firstRow = header.row + 2
            let order: [Field] = [.bib, .fio, .last, .first, .year, .gender, .rank, .club, .group]
            out.columns = order.filter { map[$0] != nil }.map(\.rawValue)
        } else {
            // Без заголовков — как вставка: номер; фамилия; имя; год; пол; разряд; клуб.
            map = [.bib: 0, .last: 1, .first: 2, .year: 3, .gender: 4, .rank: 5, .club: 6]
            dataRows = rows[...]
            firstRow = 1
            out.columns = ["№", "Фамилия", "Имя", "Год", "Пол", "Разряд", "Клуб (по порядку, без заголовков)"]
        }

        var used = taken
        var inFile = Set<Int>()
        var pendingNoBib: [(index: Int, line: Int)] = []

        for (offset, row) in dataRows.enumerated() {
            let line = firstRow + offset
            var last = cell(row, map[.last]), first = cell(row, map[.first])
            if map[.fio] != nil {
                let (l, f) = splitFIO(cell(row, map[.fio]))
                if last.isEmpty { last = l }
                if first.isEmpty { first = f }
            } else if first.isEmpty, last.contains(" ") {
                // Фамилия и имя в одном столбце «Фамилия».
                (last, first) = splitFIO(last)
            }
            if last.isEmpty && first.isEmpty { continue }          // пустая или служебная строка
            // Строка-заголовок посреди файла («Девушки 2014») без года и номера — пропускаем молча.
            guard let y = year(cell(row, map[.year])) else {
                out.skipped.append("Строка \(line): \(last) \(first) — нет года рождения")
                continue
            }
            guard !first.isEmpty else {
                out.skipped.append("Строка \(line): \(last) — нет имени")
                continue
            }
            var g = gender(cell(row, map[.gender])) ?? gender(cell(row, map[.group]))
            if g == nil {
                g = genderByLastName(last)
                out.guessedGender.append(out.athletes.count)
            }
            var b = bib(cell(row, map[.bib]))
            if let n = b, inFile.contains(n) { b = nil }            // повтор номера в файле
            let a = Athlete(bib: b ?? 0, lastName: last, firstName: first, birthYear: y, gender: g ?? .male,
                            rank: cell(row, map[.rank]), club: cell(row, map[.club])).trimmed()
            if let n = b {
                inFile.insert(n)
                used.insert(n)
            } else {
                pendingNoBib.append((out.athletes.count, line))
            }
            out.athletes.append(a)
        }

        // Номера тем, у кого их не было: свободные по порядку.
        var next = 1
        for p in pendingNoBib {
            while used.contains(next) && next < 999 { next += 1 }
            out.athletes[p.index].bib = next
            used.insert(next)
            out.assignedBibs.append(next)
        }
        out.guessedGender = out.guessedGender.map { out.athletes[$0].bib }
        return out
    }

    static func load(_ url: URL, taken: Set<Int>) throws -> Outcome {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let data = try Data(contentsOf: url)
        return athletes(from: try rows(from: data), taken: taken)
    }

    static var fileTypes: [UTType] {
        var t: [UTType] = [.commaSeparatedText, .tabSeparatedText, .plainText, .spreadsheet]
        if let x = UTType(filenameExtension: "xlsx") { t.append(x) }
        return t
    }
}

// MARK: - Чтение .xlsx (ZIP + XML) без сторонних библиотек

enum XLSXReader {
    struct Entry { let name: String; let method: UInt16; let compressed: Int; let size: Int; let offset: Int }

    static func u16(_ d: Data, _ o: Int) -> Int { Int(d[d.startIndex + o]) | Int(d[d.startIndex + o + 1]) << 8 }
    static func u32(_ d: Data, _ o: Int) -> Int { u16(d, o) | u16(d, o + 2) << 16 }

    /// Оглавление ZIP (центральный каталог).
    static func entries(_ d: Data) throws -> [Entry] {
        guard d.count >= 22 else { throw StartListImport.ImportError.unreadable }
        var eocd = -1
        var i = d.count - 22
        let stop = max(0, d.count - 22 - 65_535)
        while i >= stop {
            if u32(d, i) == 0x06054b50 { eocd = i; break }
            i -= 1
        }
        guard eocd >= 0 else { throw StartListImport.ImportError.unreadable }
        let count = u16(d, eocd + 10)
        var p = u32(d, eocd + 16)
        var out: [Entry] = []
        for _ in 0..<count {
            guard p + 46 <= d.count, u32(d, p) == 0x02014b50 else { break }
            let method = UInt16(u16(d, p + 10))
            let csize = u32(d, p + 20), usize = u32(d, p + 24)
            let nlen = u16(d, p + 28), elen = u16(d, p + 30), clen = u16(d, p + 32)
            let local = u32(d, p + 42)
            let nameData = d.subdata(in: (d.startIndex + p + 46)..<(d.startIndex + p + 46 + nlen))
            let name = String(data: nameData, encoding: .utf8) ?? ""
            out.append(Entry(name: name, method: method, compressed: csize, size: usize, offset: local))
            p += 46 + nlen + elen + clen
        }
        return out
    }

    static func content(_ d: Data, _ e: Entry) throws -> Data {
        let o = e.offset
        guard o + 30 <= d.count, u32(d, o) == 0x04034b50 else { throw StartListImport.ImportError.unreadable }
        let start = o + 30 + u16(d, o + 26) + u16(d, o + 28)
        guard start + e.compressed <= d.count else { throw StartListImport.ImportError.unreadable }
        let raw = d.subdata(in: (d.startIndex + start)..<(d.startIndex + start + e.compressed))
        switch e.method {
        case 0: return raw
        case 8: return try inflate(raw, size: e.size)
        default: throw StartListImport.ImportError.unreadable
        }
    }

    /// Распаковка DEFLATE (у Apple COMPRESSION_ZLIB — «сырой» DEFLATE, как в ZIP).
    static func inflate(_ src: Data, size: Int) throws -> Data {
        guard size > 0 else { return Data() }
        var dst = Data(count: size)
        let n = dst.withUnsafeMutableBytes { (out: UnsafeMutableRawBufferPointer) -> Int in
            src.withUnsafeBytes { (inp: UnsafeRawBufferPointer) -> Int in
                compression_decode_buffer(out.bindMemory(to: UInt8.self).baseAddress!, size,
                                          inp.bindMemory(to: UInt8.self).baseAddress!, src.count,
                                          nil, COMPRESSION_ZLIB)
            }
        }
        guard n > 0 else { throw StartListImport.ImportError.unreadable }
        return dst.prefix(n)
    }

    /// Ячейки первого листа книги, по строкам; пустые ячейки — "".
    static func firstSheetRows(_ d: Data) throws -> [[String]] {
        let list = try entries(d)
        func file(_ name: String) throws -> Data? {
            guard let e = list.first(where: { $0.name == name }) else { return nil }
            return try content(d, e)
        }
        // Первый лист по книге и связям; иначе sheet1.xml или первый попавшийся.
        var sheetPath: String?
        if let wb = try file("xl/workbook.xml"), let rels = try file("xl/_rels/workbook.xml.rels") {
            let firstID = SimpleXML.attributes(of: "sheet", in: wb).first?["r:id"]
            let target = SimpleXML.attributes(of: "Relationship", in: rels).first { $0["Id"] == firstID }?["Target"]
            if let t = target {
                sheetPath = t.hasPrefix("/") ? String(t.dropFirst()) : (t.hasPrefix("xl/") ? t : "xl/" + t)
            }
        }
        let sheets = list.map(\.name).filter { $0.hasPrefix("xl/worksheets/") && $0.hasSuffix(".xml") }.sorted()
        let path = sheetPath.flatMap { p in list.contains { $0.name == p } ? p : nil }
            ?? (sheets.contains("xl/worksheets/sheet1.xml") ? "xl/worksheets/sheet1.xml" : sheets.first)
        guard let path, let sheet = try file(path) else { throw StartListImport.ImportError.noSheet }
        let shared = try file("xl/sharedStrings.xml").map(SharedStringsParser.parse) ?? []
        let rows = SheetParser.parse(sheet, shared: shared)
        guard rows.contains(where: { $0.contains { !$0.isEmpty } }) else { throw StartListImport.ImportError.emptyFile }
        return rows
    }

    /// «AB12» → 27 (номер столбца с нуля).
    static func columnIndex(_ ref: String) -> Int {
        var n = 0
        for ch in ref.uppercased() {
            guard let a = ch.asciiValue, a >= 65, a <= 90 else { break }
            n = n * 26 + Int(a - 64)
        }
        return max(0, n - 1)
    }
}

/// Атрибуты всех элементов с этим именем — для workbook.xml и .rels.
enum SimpleXML {
    final class Collector: NSObject, XMLParserDelegate {
        let element: String
        var found: [[String: String]] = []
        init(_ element: String) { self.element = element }
        func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName q: String?,
                    attributes: [String: String] = [:]) {
            if name == element || q == element { found.append(attributes) }
        }
    }

    static func attributes(of element: String, in data: Data) -> [[String: String]] {
        let p = XMLParser(data: data)
        let c = Collector(element)
        p.delegate = c
        p.parse()
        return c.found
    }
}

/// xl/sharedStrings.xml: по строке на <si>, все <t> внутри склеиваются (кроме фонетики <rPh>).
final class SharedStringsParser: NSObject, XMLParserDelegate {
    private var out: [String] = []
    private var current = ""
    private var inT = false
    private var inPhonetic = false

    static func parse(_ data: Data) -> [String] {
        let p = XMLParser(data: data)
        let s = SharedStringsParser()
        p.delegate = s
        p.parse()
        return s.out
    }

    func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName q: String?,
                attributes: [String: String] = [:]) {
        switch name {
        case "si": current = ""
        case "rPh": inPhonetic = true
        case "t": inT = !inPhonetic
        default: break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) { if inT { current += string } }

    func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName q: String?) {
        switch name {
        case "si": out.append(current)
        case "rPh": inPhonetic = false
        case "t": inT = false
        default: break
        }
    }
}

/// Лист: <row><c r="B3" t="s"><v>5</v></c> …
final class SheetParser: NSObject, XMLParserDelegate {
    private let shared: [String]
    private var rows: [[String]] = []
    private var row: [String] = []
    private var rowIndex = 0
    private var col = 0
    private var type = ""
    private var text = ""
    private var capture = false

    init(shared: [String]) { self.shared = shared }

    static func parse(_ data: Data, shared: [String]) -> [[String]] {
        let p = XMLParser(data: data)
        let s = SheetParser(shared: shared)
        p.delegate = s
        p.parse()
        return s.rows
    }

    func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName q: String?,
                attributes a: [String: String] = [:]) {
        switch name {
        case "row":
            // Пропущенные пустые строки — оставляем пустыми, чтобы номера строк совпадали с Excel.
            let r = a["r"].flatMap(Int.init) ?? (rowIndex + 1)
            while rows.count < r - 1 { rows.append([]) }
            rowIndex = r
            row = []
        case "c":
            col = a["r"].map(XLSXReader.columnIndex) ?? row.count
            type = a["t"] ?? ""
            text = ""
        case "v", "t":
            capture = true
        default: break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) { if capture { text += string } }

    func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName q: String?) {
        switch name {
        case "v", "t": capture = false
        case "c":
            var value = text
            switch type {
            case "s": value = Int(text).flatMap { $0 < shared.count ? shared[$0] : nil } ?? ""
            case "b": value = text == "1" ? "ИСТИНА" : "ЛОЖЬ"
            default:
                // «2014.0» → «2014».
                if let d = Double(text), d == d.rounded(), abs(d) < 1e12 { value = String(Int(d)) }
            }
            while row.count < col { row.append("") }
            if row.count == col { row.append(value) } else { row[col] = value }
        case "row":
            rows.append(row)
        default: break
        }
    }
}

// MARK: - Окно предпросмотра

/// Что нашлось в файле и кнопки «Добавить» / «Заменить».
struct StartListImportPreview: View {
    let fileName: String
    let outcome: StartListImport.Outcome
    /// Подписи кнопок и действия: (заголовок, действие).
    let addTitle: String
    let replaceTitle: String
    let onAdd: () -> Void
    let onReplace: () -> Void
    var existing: Set<Int> = []
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Label("Найдено спортсменов: \(outcome.athletes.count)", systemImage: "person.3.fill")
                        .font(.headline)
                    if !outcome.columns.isEmpty {
                        Text("Столбцы: " + outcome.columns.joined(separator: ", "))
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    let updated = outcome.athletes.filter { existing.contains($0.bib) }.count
                    if updated > 0 {
                        Text("С такими же номерами уже есть: \(updated) — при «\(addTitle)» их карточки обновятся.")
                            .font(.footnote).foregroundStyle(Theme.wait)
                    }
                } header: {
                    Text(fileName)
                }
                if !outcome.assignedBibs.isEmpty || !outcome.guessedGender.isEmpty || !outcome.skipped.isEmpty {
                    Section("Проверьте") {
                        if !outcome.assignedBibs.isEmpty {
                            Label("Номера выданы автоматически: \(outcome.assignedBibs.count) (в файле не было или повторялись)",
                                  systemImage: "number")
                        }
                        if !outcome.guessedGender.isEmpty {
                            Label("Пол определён по фамилии: \(outcome.guessedGender.count)", systemImage: "person.fill.questionmark")
                        }
                        ForEach(outcome.skipped.prefix(20), id: \.self) { s in
                            Label(s, systemImage: "exclamationmark.triangle").foregroundStyle(Theme.wait)
                        }
                        if outcome.skipped.count > 20 { Text("… и ещё \(outcome.skipped.count - 20)").foregroundStyle(.secondary) }
                    }
                    .font(.footnote)
                }
                Section("Порядок старта как в файле") {
                    ForEach(Array(outcome.athletes.enumerated()), id: \.offset) { i, a in
                        HStack(spacing: 10) {
                            Text("\(i + 1).").font(.caption.monospacedDigit()).foregroundStyle(.secondary).frame(width: 28, alignment: .trailing)
                            Text(String(format: "%03d", a.bib)).font(.body.monospacedDigit().weight(.bold)).foregroundStyle(Theme.accent)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(a.name)
                                Text(a.details + (outcome.guessedGender.contains(a.bib) ? " · пол?" : ""))
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Импорт старт-листа")
            .navigationBarTitleDisplayMode(.inline)
            .safeAreaInset(edge: .bottom) {
                VStack(spacing: 8) {
                    Button { onReplace(); dismiss() } label: {
                        Text(replaceTitle).font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent).tint(Theme.accent)
                    Button { onAdd(); dismiss() } label: {
                        Text(addTitle).frame(maxWidth: .infinity).padding(.vertical, 4)
                    }
                    .buttonStyle(.bordered)
                }
                .disabled(outcome.athletes.isEmpty)
                .padding()
                .background(.bar)
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
            }
        }
    }
}

/// Кнопка «Импорт из Excel или CSV» + выбор файла + предпросмотр.
struct StartListImportButton: View {
    /// Номера, которые уже есть (для номеров «без номера» в файле — свободные).
    let taken: Set<Int>
    let addTitle: String
    let replaceTitle: String
    let onAdd: ([Athlete]) -> Void
    let onReplace: ([Athlete]) -> Void

    @State private var picking = false
    @State private var preview: Loaded?
    @State private var error: String?
    @State private var template: ShareItem?

    /// Пустой шаблон для заполнения в Excel: только строка заголовков, которые узнаёт импорт.
    /// С BOM и «;» — так русский Excel открывает файл сразу столбцами.
    static let templateCSV = "\u{FEFF}№;Фамилия;Имя;Год;Пол;Разряд;Клуб;Группа\r\n"

    private func shareTemplate() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Список спортсменов — шаблон.csv")
        do {
            try Data(Self.templateCSV.utf8).write(to: url, options: .atomic)
            template = ShareItem(items: [url])
        } catch {
            self.error = "Не удалось записать файл шаблона."
        }
    }

    struct Loaded: Identifiable {
        let id = UUID()
        let name: String
        let outcome: StartListImport.Outcome
    }

    var body: some View {
        // Вторая строка формы: пустой шаблон, чтобы заполнить список по форме и импортировать обратно.
        Button { shareTemplate() } label: {
            Label("Скачать пустой шаблон CSV", systemImage: "arrow.down.doc")
        }
        .sheet(item: $template) { ShareSheet(items: $0.items) }
        Button { picking = true } label: {
            Label("Импорт из Excel или CSV…", systemImage: "tablecells.badge.ellipsis")
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: StartListImport.fileTypes) { result in
            switch result {
            case .success(let url):
                do {
                    let o = try StartListImport.load(url, taken: taken)
                    if o.athletes.isEmpty {
                        error = "В файле не найдено ни одного спортсмена с фамилией, именем и годом рождения."
                            + (o.skipped.isEmpty ? "" : "\n\n" + o.skipped.prefix(5).joined(separator: "\n"))
                    } else {
                        preview = Loaded(name: url.lastPathComponent, outcome: o)
                    }
                } catch {
                    self.error = error.localizedDescription
                }
            case .failure(let e):
                error = e.localizedDescription
            }
        }
        .sheet(item: $preview) { p in
            StartListImportPreview(fileName: p.name, outcome: p.outcome, addTitle: addTitle, replaceTitle: replaceTitle,
                                   onAdd: { onAdd(p.outcome.athletes) }, onReplace: { onReplace(p.outcome.athletes) },
                                   existing: taken)
        }
        .alert("Импорт не удался", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text((error ?? "") + "\n\nНужны столбцы: № (необязательно), Фамилия и Имя (или ФИО), Год или Дата рождения, Пол (необязательно), Разряд, Клуб.")
        }
    }
}
