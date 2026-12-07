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
