import Foundation

// Протоколы федерации в текстовом виде с колонками фиксированной ширины (так их печатают
// судейские программы под Windows, кодировка Windows-1251):
//   № п/п  Старт.№  Категория  Фамилия Имя   Год   Разряд  Территория   Клуб   Тренер
// Длинные территория, клуб и тренер переносятся на следующие строки без номера — такие строки пропускаются.

enum FederationProtocol {
    /// Строка участника: п/п, стартовый номер, категория, фамилия и имя, год, разряд, остальное.
    private static let rowRe = try! NSRegularExpression(
        pattern: #"^\s*(\d{1,4})\s+(\d{1,4})\s+(\S+)\s+([А-ЯЁA-Z][^\s\d]*(?:\s+[А-ЯЁA-Z][^\s\d]*){1,2}?)\s+((?:19|20)\d\d)\s+(\S+)(.*)$"#)

    private static func match(_ line: String) -> [String]? {
        let ns = line as NSString
        guard let m = rowRe.firstMatch(in: line, range: NSRange(location: 0, length: ns.length)) else { return nil }
        return (1..<m.numberOfRanges).map { m.range(at: $0).location == NSNotFound ? "" : ns.substring(with: m.range(at: $0)) }
    }

    /// Похоже ли на протокол с колонками: не меньше трёх строк участников и почти нет разделителей CSV.
    static func looksLike(_ text: String) -> Bool {
        let lines = text.components(separatedBy: .newlines)
        let hits = lines.lazy.filter { match($0) != nil }.prefix(3).count
        let separators = text.filter { $0 == ";" || $0 == "\t" }.count
        return hits >= 3 && separators < hits
    }

    /// Таблица для общего импорта старт-листа: заголовок + строки участников в порядке протокола.
    static func rows(_ text: String) -> [[String]] {
        var out: [[String]] = [["№", "Фамилия", "Имя", "Год", "Разряд", "Клуб"]]
        for line in text.components(separatedBy: .newlines) {
            guard let g = match(line) else { continue }
            let fio = g[3].split(separator: " ", omittingEmptySubsequences: true).map(String.init)
            // После разряда: территория и клуб разделены двумя и более пробелами.
            let rest = g[6].components(separatedBy: "  ").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
            let club = rest.count > 1 ? rest[1] : (rest.first ?? "")
            out.append([g[1], fio.first ?? "", fio.dropFirst().joined(separator: " "), g[4], g[5], club])
        }
        return out
    }

    // MARK: Выгрузка результатов в той же раскладке

    struct Line: Equatable {
        var place: Int?
        var bib: Int?
        var name: String
        var year: String
        var rank: String
        var club: String
        var result: String
        var gap: String
    }

    /// Лучшее время каждого спортсмена; без времени (DNF, DSQ) — в конце без места.
    static func lines(_ items: [RaceResult]) -> [Line] {
        var best: [Int: RaceResult] = [:]
        var noTime: [Int: RaceResult] = [:]
        for r in items {
            guard let bib = r.athlete else { continue }
            if let s = r.seconds {
                if best[bib]?.seconds.map({ s < $0 }) ?? true { best[bib] = r }
            } else if noTime[bib] == nil {
                noTime[bib] = r
            }
        }
        let ranked = best.values.sorted { ($0.seconds ?? 0, $0.athlete ?? 0) < ($1.seconds ?? 0, $1.athlete ?? 0) }
        let lead = ranked.first?.seconds
        func line(_ r: RaceResult, place: Int?) -> Line {
            let a = r.info
            return Line(place: place, bib: r.athlete, name: r.name ?? "", year: a.map { $0.birthYear > 0 ? String($0.birthYear) : "" } ?? "",
                        rank: a?.rank ?? "", club: a?.club ?? "",
                        result: r.seconds.map { TimeParser.format($0) } ?? r.text,
                        gap: zip2(r.seconds, lead).map { $0 - $1 > 0.0005 ? "+" + TimeParser.format($0 - $1) : "" } ?? "")
        }
        var out: [Line] = []
        var place = 0
        var prev: Double?
        for (i, r) in ranked.enumerated() {
            if prev.map({ abs($0 - (r.seconds ?? 0)) > 0.0005 }) ?? true { place = i + 1 }
            prev = r.seconds
            out.append(line(r, place: place))
        }
        for r in noTime.values.sorted(by: { ($0.athlete ?? 0) < ($1.athlete ?? 0) }) where best[r.athlete ?? -1] == nil {
            out.append(line(r, place: nil))
        }
        return out
    }

    private static func zip2(_ a: Double?, _ b: Double?) -> (Double, Double)? {
        guard let a, let b else { return nil }
        return (a, b)
    }

    private static func pad(_ s: String, _ w: Int, right: Bool = false) -> String {
        let t = s.count > w ? String(s.prefix(w)) : s
        let fill = String(repeating: " ", count: max(0, w - t.count))
        return right ? fill + t : t + fill
    }

    /// Текст протокола результатов с колонками фиксированной ширины.
    static func text(_ items: [RaceResult], title: String, date: Date = Date()) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "d MMMM yyyy"
        var out = [title, "Протокол результатов · \(f.string(from: date))", ""]
        out.append(pad("Место", 6) + pad("Ст.№", 6) + pad("Фамилия Имя", 28) + pad("Год", 6) + pad("Разряд", 8)
                   + pad("Клуб", 28) + pad("Результат", 11, right: true) + pad("Отстав.", 10, right: true))
        out.append(String(repeating: "-", count: 103))
        for l in lines(items) {
            out.append(pad(l.place.map(String.init) ?? "", 6) + pad(l.bib.map { String(format: "%03d", $0) } ?? "", 6)
                       + pad(l.name, 28) + pad(l.year, 6) + pad(l.rank, 8) + pad(l.club, 28)
                       + pad(l.result, 11, right: true) + pad(l.gap, 10, right: true))
        }
        return out.joined(separator: "\r\n") + "\r\n"
    }

    /// Файл в Windows-1251, как у судейских программ (если символ не кодируется — UTF-8).
    static func export(_ items: [RaceResult], title: String) -> URL? {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd_HH-mm"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Протокол_\(f.string(from: Date())).txt")
        let s = text(items, title: title)
        guard let data = s.data(using: .windowsCP1251) ?? s.data(using: .utf8) else { return nil }
        return (try? data.write(to: url, options: .atomic)) != nil ? url : nil
    }
}
