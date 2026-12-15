import UIKit

/// Как разбить протокол на разделы.
enum ProtocolGrouping: String, CaseIterable, Identifiable {
    case group, age, bib, run
    var id: String { rawValue }
    var title: String {
        switch self {
        case .group: return "По группам"
        case .age: return "По возрасту"
        case .bib: return "По номерам"
        case .run: return "По попыткам"
        }
    }
}

/// Строки протокола по группам: место, номер, имя, попытки, лучшее, сумма двух попыток, отставание.
/// Общая основа для PDF (и для проверки в тестах).
struct ProtocolTable {
    struct Row: Equatable {
        let place: Int?          // nil — без результата (только DNF)
        let bib: Int?
        let name: String
        let attempts: [String]   // время или «DNF»
        let best: Double?
        let sum: Double?
        let gap: Double?         // от лидера группы (по выбранному рейтингу)
    }
    struct Group: Equatable {
        let title: String        // «» — без группы
        let rows: [Row]
    }

    let groups: [Group]
    let attemptColumns: Int
    let bySum: Bool
    /// Протокол по FIS: время до сотых без округления.
    let fis: Bool
    let grouping: ProtocolGrouping

    /// Заголовок раздела в PDF.
    func heading(_ g: Group) -> String {
        if grouping == .group { return g.title.isEmpty ? "Без группы" : "Группа: \(g.title)" }
        return g.title
    }

    /// Время для протокола: тысячные на тренировке, сотые (FIS) на соревновании.
    func format(_ s: Double) -> String { fis ? FIS.format(s) : TimeParser.format(s) }

    /// - Parameters:
    ///   - bySum: рейтинг по сумме двух лучших попыток (иначе по лучшей).
    ///   - fis: время до сотых (статистику тогда строить с `TrainingStats(_, fis: true)`).
    /// Одинаковое время — одно место на всех (1, 2, 2, 4). Места — внутри каждой группы.
    init(_ s: TrainingStats, bySum: Bool, fis: Bool = false, grouping: ProtocolGrouping = .group) {
        let useSum = bySum && s.hasTwoRuns && grouping != .run
        self.bySum = useSum
        self.fis = fis
        self.grouping = grouping
        let byAthlete = s.attemptsByAthlete
        func fullName(_ a: AthleteStats) -> String {
            let extra = [a.info?.rank ?? "", a.info?.club ?? ""].filter { !$0.isEmpty }
            return ([a.name ?? ""] + extra).filter { !$0.isEmpty }.joined(separator: " · ")
        }

        // По попыткам: отдельная таблица на каждую попытку, места — по времени этой попытки.
        if grouping == .run {
            attemptColumns = 1
            var runs: [Group] = []
            for i in 0..<min(8, s.maxAttempts) {
                let entries = s.athletes.filter { $0.athlete != nil }.compactMap { a -> (AthleteStats, RaceResult)? in
                    let list = byAthlete[a.athlete] ?? []
                    return i < list.count ? (a, list[i]) : nil
                }.sorted { ($0.1.seconds ?? .infinity) < ($1.1.seconds ?? .infinity) }
                let leader = entries.compactMap { $0.1.seconds }.min()
                var count = 0, place = 0
                var prev: Double?
                let rows = entries.map { a, r -> Row in
                    if let v = r.seconds {
                        count += 1
                        if prev.map({ abs($0 - v) > 0.0005 }) ?? true { place = count }
                        prev = v
                    }
                    let cell = (r.seconds.map { fis ? FIS.format($0) : TimeParser.format($0) } ?? r.text) + (r.isManual ? "*" : "")
                    return Row(place: r.seconds == nil ? nil : place, bib: a.athlete, name: fullName(a), attempts: [cell],
                               best: r.seconds, sum: nil, gap: r.seconds.flatMap { x in leader.map { x - $0 } })
                }
                if !rows.isEmpty { runs.append(Group(title: "Попытка \(i + 1)", rows: rows)) }
            }
            groups = runs
            return
        }

        attemptColumns = min(8, s.maxAttempts)
        let ranked = useSum ? s.byTwoRunSum : s.athletes
        var sections: [(String, [AthleteStats])] = []
        switch grouping {
        case .age:
            let years = Set(ranked.map { $0.info?.birthYear ?? 0 }).sorted { ($0 == 0 ? Int.max : $0) < ($1 == 0 ? Int.max : $1) }
            sections = years.map { y in (y == 0 ? "Год рождения не указан" : "\(y) г. р.", ranked.filter { ($0.info?.birthYear ?? 0) == y }) }
        case .bib:
            sections = [("", ranked)]
        default:
            sections = s.groups.map { g in (g, ranked.filter { ($0.group ?? "") == g }) }
        }
        var out: [Group] = []
        for (g, members) in sections {
            let key: (AthleteStats) -> Double? = { useSum ? $0.twoRunSum : $0.best }
            // Без номера — не спортсмен: без места и отставания.
            let leader = members.filter { $0.athlete != nil }.compactMap(key).min()
            var count = 0
            var place = 0
            var prev: Double?
            let rows = members.map { a -> Row in
                let v = a.athlete == nil ? nil : key(a)
                if let v {
                    count += 1
                    if prev.map({ abs($0 - v) > 0.0005 }) ?? true { place = count }
                    prev = v
                }
                let list = byAthlete[a.athlete] ?? []
                let cells = list.prefix(8).map { r in
                    (r.seconds.map { fis ? FIS.format($0) : TimeParser.format($0) } ?? r.text) + (r.isManual ? "*" : "")
                }
                // «Иванов Пётр · II · СШОР» — разряд и клуб, если есть.
                let extra = [a.info?.rank ?? "", a.info?.club ?? ""].filter { !$0.isEmpty }
                let name = ([a.name ?? ""] + extra).filter { !$0.isEmpty }.joined(separator: " · ")
                return Row(place: v == nil ? nil : place, bib: a.athlete, name: name,
                           attempts: Array(cells), best: a.best, sum: a.twoRunSum,
                           gap: v.flatMap { x in leader.map { x - $0 } })
            }
            // По номерам: места остаются по времени, строки идут по возрастанию номера.
            let ordered = grouping == .bib ? rows.sorted { ($0.bib ?? Int.max) < ($1.bib ?? Int.max) } : rows
            out.append(Group(title: g, rows: ordered))
        }
        groups = out
    }
}

/// PDF-протокол тренировки с логотипом Ski&Board Liberty — для родителей, стенда, отчёта.
enum PDFReport {
    private static let page = CGRect(x: 0, y: 0, width: 595, height: 842)   // A4, пункты
    private static let margin: CGFloat = 36
    private static let orange = UIColor(red: 1.0, green: 0.48, blue: 0.0, alpha: 1)
    private static let green = UIColor(red: 0.10, green: 0.62, blue: 0.27, alpha: 1)
    private static let grey = UIColor(white: 0.40, alpha: 1)
    private static let line = UIColor(white: 0.85, alpha: 1)
    private static let zebra = UIColor(white: 0.96, alpha: 1)

    static func make(_ s: TrainingStats, period: String, discipline: String, conditions: String,
                     bySum: Bool, title: String = "Протокол тренировки", fis: Bool = false,
                     grouping: ProtocolGrouping = .group, now: Date = Date()) -> Data {
        let table = ProtocolTable(s, bySum: bySum, fis: fis, grouping: grouping)
        let renderer = UIGraphicsPDFRenderer(bounds: page, format: {
            let f = UIGraphicsPDFRendererFormat()
            f.documentInfo = [kCGPDFContextTitle as String: "Протокол тренировки",
                              kCGPDFContextCreator as String: "СплитТайм SBL · Ski&Board Liberty"]
            return f
        }())
        let df = DateFormatter()
        df.locale = Locale(identifier: "ru_RU")
        df.dateFormat = "d MMMM yyyy, HH:mm"

        return renderer.pdfData { ctx in
            var pageNo = 0
            var y: CGFloat = 0
            let width = page.width - 2 * margin

            func footer() {
                let t = "СплитТайм SBL · Ski&Board Liberty · создано \(df.string(from: now)) · стр. \(pageNo)"
                draw(t, at: CGRect(x: margin, y: page.height - 26, width: width, height: 12), size: 7.5, color: grey, align: .center)
            }
            func newPage() {
                if pageNo > 0 { footer() }
                ctx.beginPage()
                pageNo += 1
                y = margin
            }
            func ensure(_ h: CGFloat) { if y + h > page.height - 40 { newPage() } }

            // Шапка: логотип и заголовок.
            newPage()
            if let logo = TeamLogo.image {
                let h: CGFloat = 64
                let w = h * logo.size.width / max(1, logo.size.height)
                logo.draw(in: CGRect(x: margin, y: y, width: w, height: h))
            }
            draw(title, at: CGRect(x: margin + 80, y: y + 4, width: width - 80, height: 26), size: 20, weight: .bold)
            draw("\(period) · \(discipline)", at: CGRect(x: margin + 80, y: y + 32, width: width - 80, height: 16), size: 11, color: grey)
            let rating = table.bySum ? "Места — по сумме двух лучших попыток" : "Места — по лучшей попытке"
            draw(rating, at: CGRect(x: margin + 80, y: y + 48, width: width - 80, height: 14), size: 9, color: orange, weight: .semibold)
            y += 74
            if !conditions.isEmpty {
                let h = textHeight("Условия: " + conditions, width: width, size: 9.5)
                draw("Условия: " + conditions, at: CGRect(x: margin, y: y, width: width, height: h), size: 9.5)
                y += h + 6
            }
            let summary = "Спортсменов: \(s.athleteCount)   Попыток: \(s.attempts)   Финишей: \(s.times.count)   Сходов (DNF): \(s.dnfCount)"
            draw(summary, at: CGRect(x: margin, y: y, width: width, height: 14), size: 9.5, color: grey)
            y += 20

            // Столбцы.
            let k = table.attemptColumns
            let placeW: CGFloat = 36, bibW: CGFloat = 30, attW: CGFloat = k > 5 ? 40 : 48
            let bestW: CGFloat = 50, sumW: CGFloat = table.bySum || s.hasTwoRuns ? 54 : 0, gapW: CGFloat = 44
            let nameW = max(80, width - placeW - bibW - CGFloat(k) * attW - bestW - sumW - gapW)
            var cols: [(String, CGFloat, NSTextAlignment)] = [("Место", placeW, .center), ("№", bibW, .center), ("Спортсмен", nameW, .left)]
            cols += (0..<k).map { ("\($0 + 1)-я", attW, .right) }
            cols.append(("Лучшее", bestW, .right))
            if sumW > 0 { cols.append(("Сумма 2 лучш.", sumW, .right)) }
            cols.append(("Отстав.", gapW, .right))

            func header() {
                ensure(18)
                var x = margin
                UIColor(white: 0.15, alpha: 1).setFill()
                UIRectFill(CGRect(x: margin, y: y, width: width, height: 16))
                for c in cols {
                    draw(c.0, at: CGRect(x: x + 3, y: y + 3, width: c.1 - 6, height: 11), size: 7.5, color: .white,
                         align: c.2, weight: .semibold)
                    x += c.1
                }
                y += 16
            }

            let bestAll = s.bestResult?.seconds
            for g in table.groups {
                ensure(44)
                if table.groups.count > 1 || !g.title.isEmpty {
                    draw(table.heading(g),
                         at: CGRect(x: margin, y: y, width: width, height: 16), size: 12, color: orange, weight: .bold)
                    y += 18
                }
                header()
                for (i, r) in g.rows.enumerated() {
                    let rowH: CGFloat = 16
                    if y + rowH > page.height - 40 { newPage(); header() }
                    if i % 2 == 1 { zebra.setFill(); UIRectFill(CGRect(x: margin, y: y, width: width, height: rowH)) }
                    var cells: [(String, UIColor, UIFont.Weight)] = [
                        (r.place.map(String.init) ?? "—", .black, .bold),
                        (r.bib.map { String(format: "%03d", $0) } ?? "—", .black, .semibold),
                        (r.name, .black, .regular)]
                    for j in 0..<k {
                        let t = j < r.attempts.count ? r.attempts[j] : ""
                        let isBest = bestAll != nil && TimeParser.seconds(from: t) == bestAll && t.contains(".")
                        cells.append((t, isBest ? green : .black, isBest ? .bold : .regular))
                    }
                    cells.append((r.best.map { table.format($0) } ?? "DNF", r.place == 1 && !table.bySum ? green : .black, .bold))
                    if sumW > 0 { cells.append((r.sum.map { table.format($0) } ?? "—", r.place == 1 && table.bySum ? green : .black, .bold)) }
                    cells.append((r.gap.map { $0 < 0.0005 ? "—" : "+" + String(format: "%.2f", $0) } ?? "", grey, .regular))
                    var x = margin
                    for (c, cell) in zip(cols, cells) {
                        draw(cell.0, at: CGRect(x: x + 3, y: y + 3, width: c.1 - 6, height: 11), size: 8.5, color: cell.1,
                             align: c.2, weight: cell.2)
                        x += c.1
                    }
                    line.setFill()
                    UIRectFill(CGRect(x: margin, y: y + rowH - 0.5, width: width, height: 0.5))
                    y += rowH
                }
                y += 12
            }

            // Итоги.
            ensure(50)
            if let b = s.bestResult, let t = b.seconds {
                draw("Лучшее по всем: \(TimeParser.format(t)) — \(b.athleteLabel)",
                     at: CGRect(x: margin, y: y, width: width, height: 14), size: 10, color: green, weight: .bold)
                y += 16
            }
            if let w = s.worstResult, let t = w.seconds {
                draw("Худшее по всем: \(TimeParser.format(t)) — \(w.athleteLabel)",
                     at: CGRect(x: margin, y: y, width: width, height: 14), size: 10)
                y += 16
            }
            if let v = s.average {
                draw("Среднее по всем: \(TimeParser.rounded(v))", at: CGRect(x: margin, y: y, width: width, height: 14), size: 10, color: grey)
                y += 16
            }
            if s.results.contains(where: \.isDemo) {
                draw("Есть результаты демо-режима.", at: CGRect(x: margin, y: y, width: width, height: 14), size: 9, color: orange)
            }
            if s.results.contains(where: \.isManual) {
                y += 14
                draw("* — изменено судьёй вручную.", at: CGRect(x: margin, y: y, width: width, height: 14), size: 9, color: grey)
            }
            for note in Array(Set(s.results.compactMap(\.heatNote))).sorted() {
                y += 14
                ensure(16)
                draw(note, at: CGRect(x: margin, y: y, width: width, height: 14), size: 9, color: grey)
            }
            // Время с поправкой хода часов расходится с экраном датчика (30,00 → 29,91) — пометить (аудит 08.12.2026).
            if ClockCorrection.isOn, s.results.contains(where: \.isSensorTime) {
                y += 14
                draw("Время датчика — с поправкой хода часов (\(LiveSnapshot.correctionPercent(ClockCorrection.ppm) ?? "") %), на экране датчика — без неё.",
                     at: CGRect(x: margin, y: y, width: width, height: 14), size: 9, color: grey)
            }
            footer()
        }
    }

    private static func attrs(_ size: CGFloat, _ color: UIColor, _ align: NSTextAlignment, _ weight: UIFont.Weight) -> [NSAttributedString.Key: Any] {
        let p = NSMutableParagraphStyle()
        p.alignment = align
        p.lineBreakMode = .byTruncatingTail
        let font = UIFont.monospacedDigitSystemFont(ofSize: size, weight: weight)
        return [.font: font, .foregroundColor: color, .paragraphStyle: p]
    }

    private static func draw(_ text: String, at rect: CGRect, size: CGFloat, color: UIColor = .black,
                             align: NSTextAlignment = .left, weight: UIFont.Weight = .regular) {
        (text as NSString).draw(with: rect, options: [.usesLineFragmentOrigin, .truncatesLastVisibleLine],
                                attributes: attrs(size, color, align, weight), context: nil)
    }

    private static func textHeight(_ text: String, width: CGFloat, size: CGFloat) -> CGFloat {
        let p = NSMutableParagraphStyle()
        p.lineBreakMode = .byWordWrapping
        let r = (text as NSString).boundingRect(with: CGSize(width: width, height: 200), options: .usesLineFragmentOrigin,
                                                attributes: [.font: UIFont.systemFont(ofSize: size), .paragraphStyle: p], context: nil)
        return ceil(r.height)
    }
}

// MARK: - Протокол в формате FIS XML

/// Протокол в формате FIS Data Exchange XML (горные лыжи, индивидуально): `Fisresults` → `Raceheader` + `AL_race`
/// (`AL_classified/AL_ranked` — с местом, `AL_notclassified/AL_notranked` — DNF/DSQ).
/// Кода FIS спортсмена (Fiscode) и кода старта (Codex) в приложении нет — элементы пустые, их заполняет секретарь
/// или программа соревнований. Время — «М:СС.сс» (так в примерах FIS), попытки — Timerun1, Timerun2…
enum FISXMLExport {
    struct Header {
        var date: Date
        var place: String = ""
        var eventName: String = ""
        var discipline: String = "GS"
        var nation: String = "RUS"
        var category: String = ""
        var codex: String = ""
        var type: String = "Unofficial"
    }

    static func make(_ stats: TrainingStats, header h: Header, bySum: Bool) -> String {
        let cal = Calendar(identifier: .gregorian)
        let c = cal.dateComponents([.year, .month, .day], from: h.date)
        // Сезон FIS — по году окончания: с июля начинается следующий.
        let year: Int = c.year ?? 0
        let month: Int = c.month ?? 1
        let day: Int = c.day ?? 0
        let season: Int = month >= 7 ? year + 1 : year
        let genders = Set(stats.athletes.compactMap { $0.info?.gender })
        let raceGender = genders.count == 1 ? (genders.first == .female ? "W" : "M") : "A"
        var x = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<Fisresults>\n"
        x += "  <Raceheader Sector=\"AL\" Gender=\"\(raceGender)\">\n"
        x += "    <Season>\(season)</Season>\n    <Codex>\(e(h.codex))</Codex>\n    <Nation>\(e(h.nation))</Nation>\n"
        x += "    <Discipline>\(e(h.discipline))</Discipline>\n    <Category>\(e(h.category))</Category>\n    <Type>\(e(h.type))</Type>\n"
        x += "    <Racedate><Day>\(day)</Day><Month>\(c.month ?? 0)</Month><Year>\(year)</Year></Racedate>\n"
        if !h.place.isEmpty { x += "    <Place>\(e(h.place))</Place>\n" }
        if !h.eventName.isEmpty { x += "    <Eventname>\(e(h.eventName))</Eventname>\n" }
        x += "  </Raceheader>\n  <AL_race>\n"

        // Места — по сумме попыток (как в протоколе соревнования) или по лучшей.
        let finished = stats.athletes.filter { !$0.times.isEmpty }
        func total(_ a: AthleteStats) -> Double? {
            if !bySum { return a.times.min() }
            if let s = a.twoRunSum { return s }
            return a.times.count == 1 ? a.times[0] : nil
        }
        var ranked: [(AthleteStats, Double)] = []
        for a in finished { if let t = total(a) { ranked.append((a, t)) } }
        ranked.sort { (l: (AthleteStats, Double), r: (AthleteStats, Double)) -> Bool in l.1 < r.1 }
        let leader = ranked.first?.1
        x += "    <AL_classified>\n"
        var rank = 0, prev: Double? = nil
        for (i, (a, t)) in ranked.enumerated() {
            var newPlace = true
            if let p = prev, abs(p - t) <= 0.0005 { newPlace = false }   // равное время — то же место
            if newPlace { rank = i + 1 }
            prev = t
            x += "      <AL_ranked Status=\"QLF\">\n        <Rank>\(rank)</Rank>\n        <Order>\(i + 1)</Order>\n"
            x += "        <Bib>\(a.athlete ?? 0)</Bib>\n" + competitor(a)
            x += "        <AL_result>\n"
            for (k, run) in a.times.enumerated() { x += "          <Timerun\(k + 1)>\(time(run))</Timerun\(k + 1)>\n" }
            x += "          <Totaltime>\(time(t))</Totaltime>\n"
            x += "          <Diff>\(time(t - (leader ?? t)))</Diff>\n"
            x += "        </AL_result>\n      </AL_ranked>\n"
        }
        x += "    </AL_classified>\n    <AL_notclassified>\n"
        let rankedBibs = Set(ranked.map { $0.0.athlete })
        for a in stats.athletes where !rankedBibs.contains(a.athlete) {
            let status = a.dsq > 0 ? "DSQ" : "DNF"
            x += "      <AL_notranked Status=\"\(status)\">\n        <Run>\(a.times.count + 1)</Run>\n"
            x += "        <Bib>\(a.athlete ?? 0)</Bib>\n" + competitor(a)
            if !a.times.isEmpty {
                x += "        <AL_result>\n"
                for (k, run) in a.times.enumerated() { x += "          <Timerun\(k + 1)>\(time(run))</Timerun\(k + 1)>\n" }
                x += "        </AL_result>\n"
            }
            x += "      </AL_notranked>\n"
        }
        x += "    </AL_notclassified>\n  </AL_race>\n</Fisresults>\n"
        return x
    }

    private static func competitor(_ a: AthleteStats) -> String {
        let i = a.info
        var s = "        <Competitor>\n          <Fiscode></Fiscode>\n"
        s += "          <Lastname>\(e((i?.lastName ?? a.name ?? "").uppercased()))</Lastname>\n"
        s += "          <Firstname>\(e(i?.firstName ?? ""))</Firstname>\n"
        if let g = i?.gender { s += "          <Gender>\(g == .female ? "F" : "M")</Gender>\n" }
        s += "          <Nation>RUS</Nation>\n"
        if let y = i?.birthYear, y > 0 { s += "          <Yearofbirth>\(y)</Yearofbirth>\n" }
        if let club = i?.club, !club.isEmpty { s += "          <Clubname>\(e(club))</Clubname>\n" }
        return s + "        </Competitor>\n"
    }

    /// «55.87», «1:49.98» — сотые без округления, как в протоколе.
    static func time(_ s: Double) -> String { TimeParser.format(s) }

    static func e(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
    }
}
