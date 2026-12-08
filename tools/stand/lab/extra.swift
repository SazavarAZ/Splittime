import Foundation

/// Статистика одного спортсмена за выбранную тренировку.
struct AthleteStats: Identifiable, Equatable {
    var id: Int { athlete ?? -1 }
    let athlete: Int?
    /// Время попыток в порядке выполнения.
    let times: [Double]
    let dnf: Int
    /// Карточка спортсмена (из последнего результата, где она есть).
    var info: Athlete? = nil
    var name: String? { info?.name }
    var group: String? { info?.group }
    /// Сумма двух лучших попыток (при двух попытках — обеих). nil, если финишей меньше двух.
    var twoRunSum: Double? = nil
    /// Дисквалификации (DSQ) — попытка была, времени нет.
    var dsq: Int = 0

    var label: String { BibLabel.full(athlete, name) }

    /// Попытки: любой заезд, кроме DNS (не стартовал).
    var attempts: Int { times.count + dnf + dsq }
    var best: Double? { times.min() }
    var worst: Double? { times.max() }
    var last: Double? { times.last }
    var average: Double? { times.isEmpty ? nil : times.reduce(0, +) / Double(times.count) }

    /// Стандартное отклонение — насколько стабильно бежит спортсмен.
    var spread: Double? {
        guard times.count > 1, let avg = average else { return nil }
        let v = times.reduce(0) { $0 + ($1 - avg) * ($1 - avg) } / Double(times.count - 1)
        return v.squareRoot()
    }

    /// Прогресс: последняя попытка минус первая (меньше нуля — стал быстрее).
    var trend: Double? {
        guard times.count > 1, let first = times.first, let last = times.last else { return nil }
        return last - first
    }
}

/// Сводка тренировки.
struct TrainingStats {
    let results: [RaceResult]          // в хронологическом порядке
    let athletes: [AthleteStats]       // по лучшему времени

    /// - Parameter fis: время до сотых без округления (протокол соревнования по правилам FIS).
    init(_ items: [RaceResult], fis: Bool = false) {
        let chrono = items.sorted { $0.date < $1.date }
        results = chrono
        var order: [Int?] = []
        var times: [Int?: [Double]] = [:]
        var dnf: [Int?: Int] = [:]
        var dsq: [Int?: Int] = [:]
        var infos: [Int?: Athlete] = [:]
        for r in chrono {
            if !order.contains(r.athlete) { order.append(r.athlete) }
            if let i = r.info { infos[r.athlete] = i }
            if let s = r.seconds {
                times[r.athlete, default: []].append(fis ? FIS.hundredths(s) : s)
            } else if r.text.uppercased() == "DNF" {
                dnf[r.athlete, default: 0] += 1
            } else if r.text.uppercased() == "DSQ" {
                dsq[r.athlete, default: 0] += 1
            }
        }
        athletes = order
            .map { a -> AthleteStats in
                let best2 = (times[a] ?? []).sorted().prefix(2)
                let sum: Double? = best2.count == 2 ? best2.reduce(0, +) : nil
                return AthleteStats(athlete: a, times: times[a] ?? [], dnf: dnf[a] ?? 0,
                                    info: infos[a], twoRunSum: sum, dsq: dsq[a] ?? 0)
            }
            // Результаты без номера — не спортсмен: в рейтинге всегда в конце и без места.
            .sorted { ($0.athlete == nil ? 1 : 0, $0.best ?? .infinity, $0.athlete ?? 9999)
                    < ($1.athlete == nil ? 1 : 0, $1.best ?? .infinity, $1.athlete ?? 9999) }
    }

    /// Место в рейтинге есть только у спортсменов с номером и результатом.
    static func isRanked(_ a: AthleteStats, bySum: Bool = false) -> Bool {
        a.athlete != nil && (bySum ? a.twoRunSum : a.best) != nil
    }

    /// Рейтинг по сумме двух лучших попыток (у кого меньше двух финишей — в конце).
    var byTwoRunSum: [AthleteStats] {
        athletes.sorted { ($0.athlete == nil ? 1 : 0, $0.twoRunSum ?? .infinity, $0.athlete ?? 9999)
                        < ($1.athlete == nil ? 1 : 0, $1.twoRunSum ?? .infinity, $1.athlete ?? 9999) }
    }

    /// Есть ли у кого-нибудь две попытки — тогда сумма имеет смысл.
    var hasTwoRuns: Bool { athletes.contains { $0.twoRunSum != nil } }

    /// Группы спортсменов в порядке появления («» — без группы).
    var groups: [String] {
        var out: [String] = []
        for a in byBib { let g = a.group ?? ""; if !out.contains(g) { out.append(g) } }
        return out.sorted { ($0.isEmpty ? 1 : 0, $0) < ($1.isEmpty ? 1 : 0, $1) }
    }

    var times: [Double] { results.compactMap(\.seconds) }
    /// Попытки — любой заезд, кроме DNS (так же, как у каждого спортсмена).
    var attempts: Int { results.filter { $0.text.uppercased() != "DNS" }.count }
    var dnfCount: Int { results.filter { $0.text.uppercased() == "DNF" }.count }
    var athleteCount: Int { athletes.filter { $0.athlete != nil }.count }

    var bestResult: RaceResult? {
        results.filter { $0.seconds != nil }.min { $0.seconds! < $1.seconds! }
    }

    var average: Double? {
        let t = times
        return t.isEmpty ? nil : t.reduce(0, +) / Double(t.count)
    }

    var median: Double? {
        let t = times.sorted()
        guard !t.isEmpty else { return nil }
        return t.count % 2 == 1 ? t[t.count / 2] : (t[t.count / 2 - 1] + t[t.count / 2]) / 2
    }

    var spread: Double? {
        let t = times
        guard t.count > 1, let avg = average else { return nil }
        return (t.reduce(0) { $0 + ($1 - avg) * ($1 - avg) } / Double(t.count - 1)).squareRoot()
    }

    var start: Date? { results.first?.date }
    var end: Date? { results.last?.date }

    /// Дни, в которые были результаты (тренировки), новые сверху.
    static func trainingDays(_ items: [RaceResult], calendar: Calendar = .current) -> [Date] {
        Array(Set(items.map { calendar.startOfDay(for: $0.date) })).sorted(by: >)
    }

    // MARK: Протокол тренировки (номера по порядку, попытки в столбцах)

    /// Спортсмены по возрастанию номера (без номера — в конце).
    var byBib: [AthleteStats] {
        athletes.sorted { ($0.athlete ?? Int.max) < ($1.athlete ?? Int.max) }
    }

    /// Попытки каждого спортсмена в порядке выполнения (включая DNF).
    var attemptsByAthlete: [Int?: [RaceResult]] { Dictionary(grouping: results, by: \.athlete) }

    var maxAttempts: Int { attemptsByAthlete.values.map(\.count).max() ?? 0 }

    var worstResult: RaceResult? {
        results.filter { $0.seconds != nil }.max { $0.seconds! < $1.seconds! }
    }

    /// Секунды с запятой — так Excel с русскими настройками читает их как числа.
    static func ruSeconds(_ v: Double?) -> String {
        guard let v else { return "" }
        // Сотые без округления — как на экране и в протоколе.
        let cs = Int((max(0, v) * 100 + TimeParser.slackCS).rounded(.down))
        return String(format: "%d,%02d", cs / 100, cs % 100)
    }

    /// Удобный протокол для Excel/Numbers: дата, номера по порядку, время каждой попытки,
    /// лучшее/худшее/среднее у каждого, внизу лучшее и худшее по всем.
    func protocolCSV(date: String, discipline: String, conditions: String = "") -> String {
        let f = Self.ruSeconds
        let k = maxAttempts
        let byAthlete = attemptsByAthlete
        var rows: [String] = []
        rows.append("Тренировка;\(date);\(discipline)")
        if !conditions.isEmpty { rows.append("Условия;" + conditions.replacingOccurrences(of: ";", with: ",")) }
        rows.append("Спортсменов;\(athleteCount);Попыток;\(attempts);Финишей;\(times.count);Сходов (DNF);\(dnfCount)")
        rows.append("")
        rows.append((["Номер", "Фамилия Имя", "Год рождения", "Пол", "Разряд", "Клуб"] + (0..<k).map { "Попытка \($0 + 1), с" }
                     + ["Лучшее, с", "Худшее, с", "Среднее, с", "Сумма 2 лучших, с", "Финишей", "DNF"]).joined(separator: ";"))
        func esc(_ t: String?) -> String { CSVText.safe((t ?? "").replacingOccurrences(of: ";", with: ",")) }
        for a in byBib {
            let list = byAthlete[a.athlete] ?? []
            let i = a.info
            var cells = [a.athlete.map { String(format: "%03d", $0) } ?? "без номера", esc(i?.name),
                         i.flatMap { $0.birthYear > 0 ? String($0.birthYear) : nil } ?? "", i?.gender.rawValue ?? "", esc(i?.rank), esc(i?.club)]
            for i in 0..<k {
                guard i < list.count else { cells.append(""); continue }
                let r = list[i]
                cells.append(r.seconds.map { f($0) } ?? r.text.replacingOccurrences(of: ";", with: ","))
            }
            cells += [f(a.best), f(a.worst), f(a.average), f(a.twoRunSum), String(a.times.count), String(a.dnf)]
            rows.append(cells.joined(separator: ";"))
        }
        rows.append("")
        if let b = bestResult {
            rows.append("Лучшее по всем;\(f(b.seconds));" + esc(b.athleteLabel))
        }
        if let w = worstResult {
            rows.append("Худшее по всем;\(f(w.seconds));" + esc(w.athleteLabel))
        }
        if let v = average { rows.append("Среднее по всем;\(f(v))") }
        return "\u{FEFF}" + rows.joined(separator: "\r\n") + "\r\n"
    }

    /// Таблица статистики для Excel.
    func csv(title: String) -> String {
        func f(_ v: Double?) -> String { v.map { TimeParser.format($0) } ?? "" }
        var rows = [title, "Спортсмен;Имя;Попыток;DNF;Лучшее;Среднее;Худшее;Разброс;Последнее;Прогресс"]
        for a in athletes {
            rows.append([a.athlete.map { String(format: "%03d", $0) } ?? "—", CSVText.safe((a.name ?? "").replacingOccurrences(of: ";", with: ",")),
                         String(a.attempts), String(a.dnf),
                         f(a.best), f(a.average), f(a.worst), a.spread.map { String(format: "%.2f", $0) } ?? "",
                         f(a.last), a.trend.map { String(format: "%+.2f", $0) } ?? ""].joined(separator: ";"))
        }
        return "\u{FEFF}" + rows.joined(separator: "\r\n") + "\r\n"
    }
}

import Foundation

/// Соревнование: 2 или 3 попытки, старт-лист из списка спортсменов, после попытки — обратный порядок
/// для первых N (задаётся вручную), остальные — по результату. Места — по сумме двух лучших попыток.
struct Competition: Codable, Identifiable, Equatable {
    var id = UUID()
    var name: String
    var date = Date()
    var attempts: Int                 // 2 или 3; в сетке на вылет квалификация может быть из 1
    var reverseTop: Int               // сколько лучших стартуют в обратном порядке (0 — без переворота)
    var startList: [Int]              // порядок старта первой попытки (номера)
    /// Сошедшие (DNF / DSQ) стартуют в следующей попытке — после финишировавших, по старт-листу.
    var dnfContinue: Bool? = nil
    var run = 1                       // текущая попытка
    var ended: Date? = nil
    /// Интервал старта, секунды (nil или 0 — без интервала).
    var interval: Int? = nil
    /// Формат: nil — «Слалом / гигант» (сумма попыток); иначе попытки — квалификация, затем сетка на вылет.
    var knockout: KnockoutFormat? = nil
    /// Добавлены уже во время соревнования: номер → с какой попытки стартует (в конце порядка этой попытки).
    var joined: [Int: Int]? = nil
    /// Соревнование только для одной группы («М, 2014 г.р.»); nil — все группы, места внутри каждой.
    var group: String? = nil
    /// Квалификация к сетке на вылет: true — по лучшей попытке, иначе по сумме попыток.
    var qualBest: Bool? = nil

    var isActive: Bool { ended == nil }
    var formatTitle: String { knockout.map { "\($0.title): квалификация" } ?? "Слалом / гигант" }
    /// Места по лучшей попытке (одна попытка или квалификация «лучшая»), иначе — по сумме.
    var ranksByBest: Bool { attempts == 1 || (knockout != nil && qualBest == true) }
    /// «по сумме двух попыток», «по лучшей из трёх» — для протокола.
    var rankingTitle: String {
        if attempts == 1 { return "одна попытка" }
        if ranksByBest { return attempts == 2 ? "по лучшей из двух попыток" : "по лучшей из трёх попыток" }
        return attempts == 2 ? "по сумме двух попыток" : "по сумме двух лучших из трёх"
    }
}

/// Правила FIS для протокола: время — до сотых без округления (31.479 → 31.47).
enum FIS {
    static func hundredths(_ s: Double) -> Double { (s * 100 + TimeParser.slackCS).rounded(.down) / 100 }

    /// «31.47», «1:02.50».
    static func format(_ s: Double) -> String {
        let cs = Int((s * 100 + TimeParser.slackCS).rounded(.down))   // запас — от ошибок сложения сотых
        let m = cs / 6000, rest = cs % 6000
        let sec = String(format: "%d.%02d", rest / 100, rest % 100)
        return m > 0 ? "\(m):" + (rest < 1000 ? "0" : "") + sec : sec
    }
}

/// Порядок старта и рейтинг соревнования (без интерфейса — проверяется тестами).
enum CompetitionRules {
    /// Результат спортсмена в попытке `run` (последняя запись, если их несколько).
    static func result(_ results: [RaceResult], bib: Int, run: Int) -> RaceResult? {
        results.last { $0.athlete == bib && $0.run == run }
    }

    /// Сумма попыток 1…`upTo` у тех, кто финишировал во всех них.
    static func total(_ results: [RaceResult], bib: Int, upTo: Int) -> Double? {
        var sum = 0.0
        for r in 1...max(1, upTo) {
            guard let s = result(results, bib: bib, run: r)?.seconds else { return nil }
            sum += FIS.hundredths(s)
        }
        return sum
    }

    /// Порядок старта попытки `run`. Первая — по старт-листу. Следующие — финишировавшие во всех
    /// предыдущих попытках, по сумме времени: первые `reverseTop` — в обратном порядке, затем остальные по результату.
    /// Сошедшие (DNF / DSQ) стартуют в конце, по старт-листу, — если это выбрано в настройках соревнования;
    /// иначе, как и не стартовавшие (DNS), в следующую попытку не стартуют.
    static func order(_ c: Competition, results: [RaceResult], run: Int) -> [Int] {
        guard run > 1 else { return c.startList }
        let late = c.startList.filter { c.joined?[$0] == run }
        var timed: [(bib: Int, time: Double)] = []
        for bib in c.startList {
            if let t = total(results, bib: bib, upTo: run - 1) { timed.append((bib: bib, time: t)) }
        }
        timed.sort { a, b in abs(a.time - b.time) > 0.0005 ? a.time < b.time : a.bib < b.bib }
        let ranked: [Int] = timed.map { $0.bib }
        var n = min(max(0, c.reverseTop), ranked.count)
        // FIS: показавшие то же время, что и последний в обратной группе, тоже входят в неё.
        while n > 0, n < timed.count, abs(timed[n].time - timed[n - 1].time) < 0.0005 { n += 1 }
        var out = Array(ranked.prefix(n).reversed()) + ranked.dropFirst(n)
        if c.dnfContinue == true {
            // Сошедшие в прошлой попытке (или раньше), но не снятые: стартовали в ней, а результата нет.
            let dropped = c.startList.filter { bib in
                guard !out.contains(bib), let r = result(results, bib: bib, run: run - 1) else { return false }
                return ["DNF", "DSQ"].contains(r.text.uppercased())
            }
            out += dropped
        }
        // Добавленные во время этой попытки — в конце, по старт-листу.
        out += late.filter { !out.contains($0) }
        return out
    }

    /// Кто в текущей попытке ещё не стартовал (нет результата в этой попытке и не на трассе).
    static func waiting(_ c: Competition, results: [RaceResult], onCourse: [Int]) -> [Int] {
        order(c, results: results, run: c.run).filter { bib in
            result(results, bib: bib, run: c.run) == nil && !onCourse.contains(bib)
        }
    }

    /// Строка протокола соревнования: место (внутри группы), результаты попыток, итог.
    struct Standing: Equatable {
        let bib: Int
        let group: String
        let place: Int?
        /// Результат каждой попытки 1…attempts (nil — ещё нет).
        let runs: [RaceResult?]
        /// Итог для места: сумма или лучшее, до сотых (FIS).
        let total: Double?
    }

    /// Итог спортсмена: по лучшей попытке или по сумме двух лучших (при двух попытках — обеих).
    static func total(_ c: Competition, runs: [RaceResult?]) -> Double? {
        let times = runs.compactMap { $0?.seconds }.map(FIS.hundredths)
        if c.ranksByBest { return times.min() }
        let need = min(2, c.attempts)
        guard times.count >= need else { return nil }
        return times.sorted().prefix(need).reduce(0, +)
    }

    /// Протокол соревнования: все из старт-листа (и с результатами), по группам и итогу.
    /// Равный итог — одно место (1, 2, 2, 4); без итога — в конце, без места, по старт-листу.
    /// `group` — группа спортсмена по номеру (из списка спортсменов или карточки в результате).
    static func standings(_ c: Competition, results: [RaceResult], group: (Int) -> String?) -> [Standing] {
        let mine = results.filter { $0.competition == c.id }
        var bibs = c.startList
        for r in mine.sorted(by: { $0.date < $1.date }) { if let b = r.athlete, !bibs.contains(b) { bibs.append(b) } }
        func groupOf(_ b: Int) -> String {
            group(b) ?? mine.last { $0.athlete == b && $0.info != nil }?.info?.group ?? ""
        }
        let rows: [(bib: Int, group: String, runs: [RaceResult?], total: Double?, idx: Int)] = bibs.enumerated().map { i, b in
            let runs = (1...max(1, c.attempts)).map { result(mine, bib: b, run: $0) }
            return (b, c.group ?? groupOf(b), runs, total(c, runs: runs), i)
        }
        let groups = c.group.map { [$0] } ?? Array(Set(rows.map(\.group))).sorted { ($0.isEmpty ? 1 : 0, $0) < ($1.isEmpty ? 1 : 0, $1) }
        var out: [Standing] = []
        for g in groups {
            let members = rows.filter { $0.group == g }.sorted { a, b in
                switch (a.total, b.total) {
                case let (x?, y?): return abs(x - y) > 0.0005 ? x < y : a.idx < b.idx
                case (_?, nil): return true
                case (nil, _?): return false
                default: return a.idx < b.idx
                }
            }
            var place = 0, count = 0
            var prev: Double?
            for m in members {
                var p: Int? = nil
                if let t = m.total {
                    count += 1
                    if prev.map({ abs($0 - t) > 0.0005 }) ?? true { place = count }
                    prev = t
                    p = place
                }
                out.append(Standing(bib: m.bib, group: g, place: p, runs: m.runs, total: m.total))
            }
        }
        return out
    }

    /// Посев в сетку на вылет: все с итогом квалификации, по итогу (без деления на группы).
    static func qualification(_ c: Competition, results: [RaceResult], group: (Int) -> String?) -> [Int] {
        standings(c, results: results, group: group).filter { $0.total != nil }
            .enumerated()
            .sorted { a, b in abs(a.element.total! - b.element.total!) > 0.0005 ? a.element.total! < b.element.total! : a.offset < b.offset }
            .map(\.element.bib)
    }

    /// Сколько попыток уже использовал спортсмен (любой заезд, кроме DNS).
    static func usedAttempts(_ results: [RaceResult], bib: Int) -> Int {
        results.filter { $0.athlete == bib && $0.text.uppercased() != "DNS" }.count
    }
}

/// Текущее соревнование и прошедшие (их названия — для протоколов).
final class CompetitionStore: ObservableObject {
    static let shared = CompetitionStore()

    @Published var active: Competition? { didSet { save() } }
    @Published private(set) var past: [Competition] = []

    private let defaults: UserDefaults
    private static let key = "competition.state"

    private struct Saved: Codable { var active: Competition?; var past: [Competition] }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        if let d = defaults.data(forKey: Self.key), let s = try? JSONDecoder().decode(Saved.self, from: d) {
            active = s.active
            past = s.past
        }
    }

    private func save() {
        if let d = try? JSONEncoder().encode(Saved(active: active, past: past)) { defaults.set(d, forKey: Self.key) }
    }

    func start(_ c: Competition) { active = c }

    /// Изменить старт-лист идущего соревнования. В первой попытке меняется порядок старта;
    /// в следующих новые номера стартуют в конце текущей попытки.
    func setStartList(_ list: [Int]) {
        guard var c = active else { return }
        let added = list.filter { !c.startList.contains($0) }
        if c.run > 1, !added.isEmpty {
            var j = c.joined ?? [:]
            for b in added { j[b] = c.run }
            c.joined = j
        }
        c.startList = list
        active = c
    }

    func nextRun() {
        guard var c = active, c.run < c.attempts else { return }
        c.run += 1
        active = c
    }

    func end(now: Date = Date()) {
        guard var c = active else { return }
        c.ended = now
        past.insert(c, at: 0)
        past = Array(past.prefix(30))
        active = nil
    }

    func name(of id: UUID?) -> String? {
        guard let id else { return nil }
        return active?.id == id ? active?.name : past.first { $0.id == id }?.name
    }
}

// MARK: - Начать соревнование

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
enum ModeSetup {
    /// Номер датчика в системе до перехода на шорт-трек — чтобы вернуть его при уходе с шорт-трека.
    static let savedNumKey = "s.sensorNum.beforeShortTrack"
    static let savedTotalKey = "s.sensorTotal.beforeShortTrack"

    /// Какой номер датчика вернуть при уходе с шорт-трека (по умолчанию «№ 1 из 2»).
    static var restoreID: (num: Int, total: Int) {
        let d = UserDefaults.standard
        let num = d.object(forKey: savedNumKey) as? Int ?? 1
        let total = max(2, d.object(forKey: savedTotalKey) as? Int ?? 2)
        return (min(num, total), total)
    }

    /// Шорт-трек оставил в системе один датчик (#i1-1) — для других режимов номер надо вернуть.
    /// `sensorTotal` — что сообщил сам датчик (?z). Настройки приложения меняются сразу, а команды уходят через
    /// 3 с: если датчик их не принял (канал у пульта, обрыв), он остался «№ 1 из 1», а приложение считало номер
    /// возвращённым и больше его не слало — лыжи после шорт-трека ломались (аудит 08.12.2026).
    static func needsRestore(for variant: RaceVariant, sensorTotal: Int? = nil) -> Bool {
        variant != .shortTrack
            && ((UserDefaults.standard.object(forKey: SettingKey.sensorTotal) as? Int ?? 2) == 1 || sensorTotal == 1)
    }

    /// Что уйдёт на датчик при настройке режима (без изменения настроек) — для подписи.
    static func preview(_ variant: RaceVariant, sensorTotal: Int? = nil) -> [String] {
        var list = commands(for: variant)
        if needsRestore(for: variant, sensorTotal: sensorTotal) { list.insert(Cmd.sensorId(restoreID.num, of: restoreID.total), at: 0) }
        return list
    }

    /// Настроить режим: запоминает режим и номер датчика в настройках и возвращает команды для датчика.
    /// На шорт-трек: запоминает прежний номер (например, № 1 из 2) и ставит № 1 из 1.
    /// С шорт-трека на другой режим: возвращает прежний номер (по умолчанию № 1 из 2).
    static func apply(_ variant: RaceVariant, sensorTotal: Int? = nil) -> [String] {
        let d = UserDefaults.standard
        let list = preview(variant, sensorTotal: sensorTotal)
        let num = d.object(forKey: SettingKey.sensorNum) as? Int ?? 1
        let total = d.object(forKey: SettingKey.sensorTotal) as? Int ?? 2
        if variant == .shortTrack {
            if total != 1 {
                d.set(num, forKey: savedNumKey)
                d.set(total, forKey: savedTotalKey)
            }
            d.set(1, forKey: SettingKey.sensorNum)
            d.set(1, forKey: SettingKey.sensorTotal)
        } else if total == 1 {
            let r = restoreID
            d.set(r.num, forKey: SettingKey.sensorNum)
            d.set(r.total, forKey: SettingKey.sensorTotal)
        }
        d.set(variant.timerMode.rawValue, forKey: SettingKey.mode)
        return list
    }

    static func commands(for variant: RaceVariant) -> [String] {
        let d = UserDefaults.standard
        let isAuto = d.bool(forKey: SettingKey.auto)
        let segments = d.object(forKey: SettingKey.segments) as? Int ?? 2
        let splits = d.bool(forKey: SettingKey.splits)
        let displayTime = d.object(forKey: SettingKey.displayTime) as? Int ?? 6
        var list: [String] = []
        if variant == .shortTrack { list.append(Cmd.sensorId(1, of: 1)) }
        list.append(Cmd.mode(variant.timerMode))
        // Лыжи: всегда ручной подрежим. Режим «По времени» с «Авто» оставлял датчик взводить старт самому —
        // пересечение луча без «СТАРТ» на телефоне давало отсчёт без номера (07.12.2026).
        if variant == .ski { list.append(Cmd.auto(false)); return list }
        if variant == .shuttle { list.append(Cmd.segments(segments)) }
        list.append(Cmd.auto(isAuto))
        if isAuto || variant == .shortTrack { list.append(Cmd.displayTime(displayTime)) }
        if variant == .timeTrial { list.append(Cmd.splits(splits)) }
        return list
    }
}
enum KnockoutFormat: String, Codable, CaseIterable, Identifiable {
    /// Параллель на вылет (ICR 1230): пары, два заезда со сменой трасс.
    case parallel
    /// Сноуборд-кросс (ICR 5501, 5702): заезды по четыре, двое проходят дальше.
    case snowboardCross

    var id: String { rawValue }
    var title: String { self == .parallel ? "Параллель на вылет" : "Сноуборд-кросс" }
    /// Для переключателей: помещается в сегмент.
    var short: String { self == .parallel ? "Параллель" : "Кросс" }
    var subtitle: String {
        self == .parallel ? "Пары, два заезда со сменой трасс; проигравший первый стартует с отставанием (до 0,5 с)"
                          : "Заезды по четыре, двое лучших проходят дальше; места — по порядку финиша"
    }
    var sizes: [Int] { self == .parallel ? [4, 8, 16, 32] : [4, 8, 16, 32] }
}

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
