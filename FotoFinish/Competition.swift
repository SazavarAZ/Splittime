import SwiftUI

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
        let cs = Int((min(max(0, s.isFinite ? s : 0), TimeParser.maxSeconds) * 100 + TimeParser.slackCS).rounded(.down))   // запас — от ошибок сложения сотых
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

struct CompetitionSetupView: View {
    /// В окне «Тренировка и соревнование» — без своей навигации, кнопка «Начать соревнование» внизу формы.
    var embedded = false
    @EnvironmentObject var hub: HubController
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var ble: BLEManager
    @ObservedObject var store = CompetitionStore.shared
    @Environment(\.dismiss) private var dismiss

    @State private var name = "Соревнование"
    @AppStorage("comp.attempts") private var attempts = 2
    @AppStorage("comp.reverseTop") private var reverseTop = 16
    @AppStorage("comp.dnfContinue") private var dnfContinue = false
    @AppStorage("comp.interval") private var interval = 0
    @AppStorage("comp.format") private var formatRaw = ""
    @AppStorage("comp.qualBest") private var qualBest = true
    /// «» — все группы.
    @State private var group = ""

    private var groups: [String] { Array(Set(roster.active.athletes.map(\.group))).sorted() }

    /// Весь список (или только выбранная группа) по номерам.
    private var defaultList: [Int] { list(of: group) }
    private func list(of group: String) -> [Int] {
        roster.active.athletes.filter { group.isEmpty || $0.group == group }.map(\.bib).sorted()
    }

    private var knockout: KnockoutFormat? { KnockoutFormat(rawValue: formatRaw) }

    /// Старт-лист первой попытки: сначала — весь активный список по номерам, дальше правится здесь же.
    @State private var startList: [Int] = []
    @State private var startListLoaded = false

    private var orderFooter: String {
        let base = "После попытки первые по сумме времени стартуют в обратном порядке (лучший — последним из них), остальные — по результату. "
        let dnf = dnfContinue
            ? "Сошедшие (DNF, DSQ) стартуют последними, по старт-листу; в протоколе они без места, если у них меньше двух финишей."
            : "Сошедшие (DNF, DSQ) в следующую попытку не стартуют."
        return base + dnf
    }

    @State private var showMore = false

    /// «Интервал 30 с · обратный порядок 16 · сошедшие не стартуют».
    private var moreSummary: String {
        var parts = [interval == 0 ? "без интервала" : "интервал \(interval) с"]
        if attempts > 1 {
            parts.append(reverseTop == 0 ? "без переворота" : "обратный \(reverseTop)")
            parts.append(dnfContinue ? "сошедшие стартуют" : "сошедшие не стартуют")
        }
        return parts.joined(separator: " · ")
    }

    private var previewRanking: String {
        var c = Competition(name: "", attempts: attempts, reverseTop: 0, startList: [])
        c.knockout = knockout
        c.qualBest = knockout != nil ? qualBest : nil
        return c.rankingTitle
    }

    @AppStorage(SessionRole.storageKey) private var roleRaw = SessionRole.start.rawValue
    /// Роль «Я смотрю»: только просмотр.
    private var watching: Bool { roleRaw == SessionRole.watch.rawValue }

    /// В роли «Я смотрю» соревнование не начинают: это и запись, и сброс датчика.
    private var canStart: Bool { !watching && !startList.isEmpty && !name.trimmingCharacters(in: .whitespaces).isEmpty }

    var body: some View {
        if embedded {
            form
        } else {
            NavigationStack {
                form
                    .navigationTitle("Новое соревнование")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Начать") { start() }.disabled(!canStart)
                        }
                    }
            }
        }
    }

    private var form: some View {
            Form {
                if embedded { RosterSettingsSection() }
                Section("Название") {
                    TextField("Например, Кубок школы — слалом", text: $name)
                }
                if groups.count > 1 {
                    Section {
                        Picker("Группа", selection: $group) {
                            Text("Все группы").tag("")
                            ForEach(groups, id: \.self) { Text($0).tag($0) }
                        }
                    } header: {
                        Text("Группа")
                    } footer: {
                        Text(group.isEmpty ? "Места — внутри каждой группы." : "Только эта группа в старт-листе и протоколе.")
                    }
                }
                Section {
                    Picker("Формат", selection: $formatRaw) {
                        Text("Время").tag("")
                        ForEach(KnockoutFormat.allCases) { Text($0.short).tag($0.rawValue) }
                    }
                    .pickerStyle(.segmented)
                } header: {
                    Text("Формат")
                } footer: {
                    InfoFooter(short: knockout.map { "\($0.title): квалификация, затем сетка." } ?? "Слалом / гигант: места по сумме попыток.",
                               full: knockout.map { "Попытки ниже — квалификация на время. По её итогу строится сетка: \($0.subtitle.lowercased())." }
                               ?? "Слалом / гигант: места по сумме попыток. Время в протоколе — до сотых без округления (FIS), равное время — одно место.")
                }
                Section {
                    Picker("Попыток", selection: $attempts) {
                        if knockout != nil { Text("1").tag(1) }
                        Text("2").tag(2)
                        Text("3").tag(3)
                    }
                    .pickerStyle(.segmented)
                    if knockout != nil && attempts > 1 {
                        Picker("Зачёт квалификации", selection: $qualBest) {
                            Text("Лучшая попытка").tag(true)
                            Text("Сумма попыток").tag(false)
                        }
                        .pickerStyle(.segmented)
                    }
                } header: {
                    Text(knockout == nil ? "Попытки" : "Попытки квалификации")
                } footer: {
                    InfoFooter(short: attempts == 1 ? "Одна попытка." : "Места \(previewRanking).", full: attemptsFooter)
                }
                Section {
                    Button { withAnimation { showMore.toggle() } } label: {
                        HStack {
                            Text("Дополнительно").foregroundStyle(Theme.text)
                            Spacer()
                            Text(moreSummary).font(.footnote).foregroundStyle(Theme.secondary).lineLimit(1)
                            Image(systemName: showMore ? "chevron.up" : "chevron.down").font(.caption.weight(.bold)).foregroundStyle(Theme.accent)
                        }
                    }
                }
                if showMore {
                Section {
                    Stepper(interval == 0 ? "Без интервала" : "Интервал старта \(interval) с", value: $interval, in: 0...180, step: 5)
                    HStack {
                        ForEach([0, 30, 40, 60], id: \.self) { n in
                            Button(n == 0 ? "Нет" : "\(n) с") { interval = n }
                                .buttonStyle(.bordered)
                                .tint(interval == n ? Theme.accent : .gray)
                        }
                    }
                } header: {
                    Text("Интервал старта")
                } footer: {
                    InfoFooter(short: "Отсчёт до следующего старта на карточке.",
                               full: "Обратный отсчёт до следующего старта на карточке соревнования. С голосом (Настройки → Звук и голос): вызов следующего на старт и сигналы за 5 секунд.")
                }
                }
                if showMore && attempts > 1 {
                Section {
                    Stepper(reverseTop == 0 ? "Без переворота" : "Первые \(reverseTop) — в обратном порядке",
                            value: $reverseTop, in: 0...99)
                    HStack {
                        ForEach([0, 8, 16, 32], id: \.self) { n in
                            Button(n == 0 ? "Нет" : "\(n)") { reverseTop = n }
                                .buttonStyle(.bordered)
                                .tint(reverseTop == n ? Theme.accent : .gray)
                        }
                    }
                    Toggle("Сошедшие стартуют в следующей попытке", isOn: $dnfContinue)
                } header: {
                    Text("Порядок следующей попытки")
                } footer: {
                    InfoFooter(short: dnfContinue ? "Сошедшие стартуют последними." : "Сошедшие не стартуют.", full: orderFooter)
                }
                }
                Section {
                    NavigationLink {
                        StartListEditor(list: $startList, group: group.isEmpty ? nil : group)
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(startList.isEmpty ? "Составить старт-лист" : "Изменить старт-лист")
                            if !startList.isEmpty {
                                Text(startList.prefix(20).map { String(format: "%03d", $0) }.joined(separator: "  ")
                                     + (startList.count > 20 ? " …" : ""))
                                    .font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                            }
                        }
                    }
                } header: {
                    Text("Старт-лист первой попытки · \(startList.count)")
                } footer: {
                    InfoFooter(short: group.isEmpty ? "Весь список «\(roster.active.title)» по номерам." : "Группа «\(group)» по номерам.",
                               full: "Сначала — \(group.isEmpty ? "весь список «\(roster.active.title)»" : "группа «\(group)» из списка «\(roster.active.title)»") по номерам. Можно добавить спортсмена или номер прямо здесь, убрать, поменять порядок или провести жеребьёвку. Во время соревнования старт-лист тоже можно править.")
                }
                if embedded {
                    Section {
                        BeamCheckCard()
                            .listRowBackground(Color.clear)
                        Button { start() } label: {
                            Label("Начать соревнование", systemImage: "flag.checkered")
                                .font(.headline).frame(maxWidth: .infinity).padding(.vertical, 6)
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(!canStart)
                        .listRowBackground(Color.clear)
                    } footer: {
                        Text(watching ? "Роль «Я смотрю»: начать соревнование нельзя. Смените роль на вкладке «Тренировка»."
                                      : "Табло и «На трассе» — заново, дальше — вкладка «Тренировка».")
                    }
                }
            }
            .onAppear {
                guard !startListLoaded else { return }
                startListLoaded = true
                startList = defaultList
            }
            .onChange(of: group) { g in startList = list(of: g) }
            .onChange(of: formatRaw) { raw in
                // Одна попытка — только для квалификации к сетке на вылет.
                if KnockoutFormat(rawValue: raw) == nil && attempts < 2 { attempts = 2 }
            }
            .onChange(of: roster.activeTitle) { _ in
                // Сменили список спортсменов на этой же вкладке — старт-лист заново по нему.
                if embedded { startList = defaultList }
            }
            .scrollContentBackground(.hidden)
    }

    private var attemptsFooter: String {
        if attempts == 1 { return "Одна попытка квалификации: посев в сетку — по её времени." }
        let places = attempts == 2 ? "двух попыток" : "двух лучших попыток из трёх"
        if knockout == nil { return "У каждого не больше \(attempts) попыток. Места — по сумме \(places)." }
        return qualBest ? "Квалификация из \(attempts == 2 ? "двух" : "трёх") попыток, посев в сетку — по лучшей из них (сноуборд-кросс, ICR 5501)."
                        : "Квалификация из \(attempts == 2 ? "двух" : "трёх") попыток, посев в сетку — по сумме \(places)."
    }

    private func start() {
        guard !SessionRole.isWatching else { return }
        BeamCheck.shared.close()
        var c = Competition(name: name.trimmingCharacters(in: .whitespaces),
                            attempts: knockout == nil ? max(2, attempts) : attempts,
                            reverseTop: reverseTop, startList: startList, dnfContinue: dnfContinue)
        c.interval = interval > 0 ? interval : nil
        c.knockout = knockout
        c.group = group.isEmpty ? nil : group
        c.qualBest = knockout != nil && attempts > 1 ? qualBest : nil
        if knockout != nil { BracketStore.shared.bracket = nil }
        // Соревнование — отдельная «тренировка»: табло и «На трассе» начинаются заново.
        results.startNewTraining(deletePrevious: false)
        session.clearCourse()
        // Пока пульт ведёт старты, сброс не шлём — он снял бы взвод пульта (07.12.2026).
        if !ble.pultHoldsSensor { ble.send(Cmd.reset) }
        store.start(c)
        if let first = c.startList.first { session.nextBib = first }
        if embedded { hub.goTraining() } else { dismiss() }
    }
}

// MARK: - Карточка соревнования (внизу главного экрана)

/// «Следующий старт через 0:12» / «Можно стартовать» — интервал старта соревнования.
struct IntervalCountdown: View {
    let interval: Int
    let lastStart: Date?

    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.25)) { ctx in
            let left = StartInterval.secondsLeft(interval: interval, lastStart: lastStart, now: ctx.date)
            HStack {
                Image(systemName: "timer")
                if let left, left > 0 {
                    Text("Следующий старт через \(Int(left.rounded(.up))) с")
                        .monospacedDigit()
                } else {
                    Text(lastStart == nil ? "Интервал \(interval) с — после первого старта" : "Можно стартовать")
                }
                Spacer()
            }
            .font(.subheadline.weight(.bold))
            .foregroundStyle((left ?? 0) > 0 ? (left! <= 5 ? Theme.worst : Theme.accent) : Theme.best)
            .padding(10)
            .background(RoundedRectangle(cornerRadius: 10).fill(Theme.background.opacity(0.5)))
        }
    }
}

struct CompetitionCard: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var ble: BLEManager
    @ObservedObject var store = CompetitionStore.shared
    @State private var confirmEnd = false
    @State private var confirmNextRun = false
    @State private var share: ShareItem?
    @State private var openBracket = false
    @State private var openStartList = false
    @State private var openProtocol = false
    @AppStorage(SessionRole.storageKey) private var roleRaw = SessionRole.start.rawValue
    /// Роль «Я смотрю»: только просмотр.
    private var watching: Bool { roleRaw == SessionRole.watch.rawValue }

    private func nextWaiting(_ c: Competition) -> Int? {
        CompetitionRules.waiting(c, results: results.items.filter { $0.competition == c.id },
                                 onCourse: session.onCourse.map(\.bib)).first
    }

    var body: some View {
        if let c = store.active {
            card(c)
                .intervalCaller(interval: c.interval, lastStart: session.lastStartAt, next: nextWaiting(c),
                                name: { roster.name($0) })
                .sheet(isPresented: $openBracket) { BracketView() }
                .sheet(isPresented: $openStartList) { LiveStartListSheet() }
                .sheet(isPresented: $openProtocol) { CompetitionProtocolView() }
                .confirmationDialog("Начать попытку \(c.run + 1)?", isPresented: $confirmNextRun, titleVisibility: .visible) {
                    Button("Начать попытку \(c.run + 1)") { nextRun() }
                } message: {
                    Text(nextRunMessage(c))
                }
                .confirmationDialog("Закончить «\(c.name)»?", isPresented: $confirmEnd, titleVisibility: .visible) {
                    Button("Выгрузить протокол и закончить") { exportPDF(c); end() }
                    Button("Закончить", role: .destructive) { end() }
                } message: {
                    Text("Результаты останутся в протоколе и «Статистике».")
                }
                .sheet(item: $share) { ShareSheet(items: $0.items) }
        }
    }

    private func nextRunMessage(_ c: Competition) -> String {
        let order = c.reverseTop > 0
            ? "Первые \(c.reverseTop) по сумме времени стартуют в обратном порядке, остальные — по результату."
            : "Порядок — по результату после попытки \(c.run)."
        let dnf = c.dnfContinue == true ? " Сошедшие — в конце." : " Сошедшие не стартуют."
        return order + dnf
    }

    private func card(_ c: Competition) -> some View {
        let mine: [RaceResult] = results.items.filter { $0.competition == c.id }
        let order: [Int] = CompetitionRules.order(c, results: mine, run: c.run)
        let waiting: [Int] = CompetitionRules.waiting(c, results: mine, onCourse: session.onCourse.map(\.bib))
        let started: Int = order.count - waiting.count
        return Card(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                SectionLabel("Соревнование", color: Theme.accent)
                Text(c.name).font(.headline).foregroundStyle(Theme.text)
                if let g = c.group {
                    Text("Группа: \(g)").font(.caption.weight(.semibold)).foregroundStyle(Theme.accent)
                }
                Text((c.attempts == 1 ? "Квалификация, одна попытка" : "\(c.knockout == nil ? "Попытка" : "Квалификация, попытка") \(c.run) из \(c.attempts)")
                     + " · стартовали \(started) из \(order.count)")
                    .font(.caption).foregroundStyle(Theme.secondary)
                if let interval = c.interval, !waiting.isEmpty {
                    IntervalCountdown(interval: interval, lastStart: session.lastStartAt)
                }
                nextBlock(waiting, c)
                // Старт-лист здесь правят — зрителю он не открывается (кто следующий, видно строкой выше).
                if !watching {
                    Button { openStartList = true } label: {
                        Label("Старт-лист · \(c.startList.count)", systemImage: "list.number").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                }
                if let k = c.knockout {
                    Button { openBracket = true } label: {
                        Label("Сетка: \(k.title.lowercased())", systemImage: "trophy").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                }
                actions(c, hasResults: !mine.isEmpty)
            }
        }
    }

    @ViewBuilder
    private func nextBlock(_ waiting: [Int], _ c: Competition) -> some View {
        if let next = waiting.first {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Следующий по старт-листу").font(.caption2).foregroundStyle(Theme.secondary)
                    Text(BibLabel.full(next, roster.name(next))).font(.subheadline.weight(.bold)).foregroundStyle(Theme.text)
                }
                Spacer()
                if !watching {
                    Button("В блок") { session.nextBib = next }
                        .buttonStyle(.bordered)
                    Button("DNS") { markDNS(next, c) }
                        .buttonStyle(.bordered).tint(Theme.worst)
                }
            }
            if waiting.count > 1 {
                let rest: String = waiting.dropFirst().prefix(6).map { String(format: "%03d", $0) }.joined(separator: " · ")
                Text("Дальше: " + rest)
                    .font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
            }
        } else {
            let text: String = session.onCourse.isEmpty ? "Все стартовали в этой попытке." : "Все стартовали, на трассе ещё \(session.onCourse.count)."
            Text(text).font(.subheadline).foregroundStyle(Theme.best)
        }
    }

    @ViewBuilder
    private func actions(_ c: Competition, hasResults: Bool) -> some View {
        if c.run < c.attempts && !watching {
            Button { confirmNextRun = true } label: {
                Label("Попытка \(c.run + 1)", systemImage: "arrow.uturn.forward")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
        }
        Button { openProtocol = true } label: {
            Label("Протокол соревнования", systemImage: "list.bullet.rectangle").frame(maxWidth: .infinity)
        }
        .buttonStyle(.bordered)
        if watching {
            Text("Роль «Я смотрю»: только просмотр. Начать попытку, отметить DNS, поправить протокол или закончить соревнование можно, сменив роль на вкладке «Тренировка».")
                .font(.caption2).foregroundStyle(Theme.secondary)
        } else {
            HoldButton(title: "Закончить соревнование", systemImage: "flag.checkered") { end() }
            Text("Протокол (PDF) — в «Протоколе соревнования». Результаты останутся в «Статистике».")
                .font(.caption2).foregroundStyle(Theme.secondary)
        }
    }

    private func markDNS(_ bib: Int, _ c: Competition) {
        guard !SessionRole.isWatching else { return }
        results.addManual("DNS", athlete: bib, mode: session.variant.title)
    }

    private func nextRun() {
        guard !SessionRole.isWatching else { return }
        store.nextRun()
        guard let c = store.active else { return }
        let mine = results.items.filter { $0.competition == c.id }
        if let first = CompetitionRules.order(c, results: mine, run: c.run).first { session.nextBib = first }
    }

    private func end() {
        guard !SessionRole.isWatching else { return }
        store.end()
        results.endTraining()
        let hadRiders: Bool = !session.onCourse.isEmpty
        session.clearCourse()
        // Как у «Закончить тренировку»: датчик тоже забывает, кто едет (07.12.2026).
        ble.resetAfterClearingCourse(hadRiders: hadRiders, watching: false)
    }

    private func exportPDF(_ c: Competition) {
        if let url = CompetitionPDF.make(c, results: results) { share = ShareItem(items: [url]) }
    }
}

// MARK: - Старт-лист: составить перед соревнованием или поправить прямо по ходу

/// Редактор старт-листа: добавить спортсмена (карточка) или просто номер, убрать, перетащить,
/// взять весь список, жеребьёвка, по номерам. Новый спортсмен сохраняется и в активный список спортсменов.
struct StartListEditor: View {
    @Binding var list: [Int]
    /// Соревнование уже идёт и попытка не первая: новые номера стартуют в конце текущей попытки.
    var lateRun: Int? = nil
    /// Соревнование для одной группы — предлагать только её.
    var group: String? = nil
    @EnvironmentObject var roster: RosterStore
    @State private var bibText = ""
    @State private var newAthlete: Athlete?
    @State private var confirmReplace = false

    private var nextFreeBib: Int {
        let taken = Set(list).union(roster.active.athletes.map(\.bib))
        return (1...999).first { !taken.contains($0) } ?? 999
    }

    private var pool: [Athlete] { roster.active.athletes.filter { group == nil || $0.group == group } }

    private var notInList: [Athlete] {
        pool.filter { !list.contains($0.bib) }.sorted { $0.bib < $1.bib }
    }

    private var poolTitle: String { group.map { "«\($0)»" } ?? "«\(roster.active.title)»" }

    var body: some View {
        List {
            Section {
                HStack {
                    TextField("Номер", text: $bibText)
                        .keyboardType(.numberPad)
                        .font(.body.monospacedDigit())
                        .onSubmit(addBib)
                    Button("Добавить номер", action: addBib)
                        .disabled(Int(bibText).map { !(1...999).contains($0) || list.contains($0) } ?? true)
                }
                Button {
                    newAthlete = Athlete(bib: nextFreeBib, lastName: "", firstName: "", birthYear: 0, gender: .male)
                } label: {
                    Label("Новый спортсмен…", systemImage: "person.badge.plus")
                }
                // Файл старт-листа: спортсмены попадают в «Спортсмены», порядок старта — как в файле.
                StartListImportButton(taken: Set(roster.active.athletes.map(\.bib)).union(list),
                                      addTitle: "Добавить в конец старт-листа",
                                      replaceTitle: lateRun == nil ? "Заменить старт-лист" : "Добавить в конец старт-листа") { a in
                    storeAthletes(a)
                    for b in a.map(\.bib) where !list.contains(b) { list.append(b) }
                } onReplace: { a in
                    storeAthletes(a)
                    if lateRun == nil {
                        list = a.map(\.bib)
                    } else {
                        for b in a.map(\.bib) where !list.contains(b) { list.append(b) }
                    }
                }
            } header: {
                Text("Добавить")
            } footer: {
                Text(lateRun.map { "Идёт попытка \($0): добавленные стартуют в конце этой попытки." }
                     ?? "Номер без карточки тоже можно — имя добавите потом в «Спортсменах».")
            }

            if !notInList.isEmpty {
                Section("Из \(group == nil ? "списка" : "группы") \(poolTitle), ещё не в старт-листе") {
                    ForEach(notInList) { a in
                        Button { list.append(a.bib) } label: {
                            HStack {
                                Text(String(format: "%03d", a.bib)).monospacedDigit().foregroundStyle(Theme.accent)
                                Text(a.name).foregroundStyle(Theme.text)
                                Spacer()
                                Image(systemName: "plus.circle.fill").foregroundStyle(Theme.accent)
                            }
                        }
                    }
                }
            }

            Section {
                if list.isEmpty {
                    Text("Пока пусто").foregroundStyle(Theme.secondary)
                }
                ForEach(Array(list.enumerated()), id: \.element) { i, bib in
                    HStack {
                        Text("\(i + 1)").font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary).frame(width: 26, alignment: .trailing)
                        Text(String(format: "%03d", bib)).font(.headline.monospacedDigit()).foregroundStyle(Theme.accent)
                        Text(roster.name(bib) ?? "без карточки").foregroundStyle(roster.name(bib) == nil ? Theme.secondary : Theme.text)
                    }
                }
                .onDelete { list.remove(atOffsets: $0) }
                .onMove { list.move(fromOffsets: $0, toOffset: $1) }
            } header: {
                Text("Порядок старта · \(list.count)")
            } footer: {
                Text("Порядок — перетаскиванием («Править»), убрать — смахнуть влево.")
            }

            if lateRun == nil {
                Section {
                    Button { list.sort() } label: { Label("По возрастанию номера", systemImage: "arrow.up.arrow.down") }
                    Button { list.shuffle() } label: { Label("Жеребьёвка (случайный порядок)", systemImage: "shuffle") }
                    Button { confirmReplace = true } label: {
                        Label(group == nil ? "Весь список \(poolTitle)" : "Вся группа \(poolTitle)", systemImage: "list.number")
                    }
                    .disabled(pool.isEmpty)
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background.ignoresSafeArea())
        .navigationTitle("Старт-лист")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { EditButton() }
        .confirmationDialog("Заменить старт-лист всем списком по номерам?", isPresented: $confirmReplace, titleVisibility: .visible) {
            Button("Заменить") { list = pool.map(\.bib).sorted() }
        }
        .sheet(item: $newAthlete) { a in
            AthleteForm(title: "Новый спортсмен", athlete: a,
                        takenBibs: Set(roster.active.athletes.map(\.bib))) { saved in
                roster.upsertActive(saved)
                if !list.contains(saved.bib) { list.append(saved.bib) }
            }
        }
    }

    /// Карточки из файла — в текущий список спортсменов (если предварительный не выбран — во временный).
    private func storeAthletes(_ a: [Athlete]) {
        if roster.activeID == nil { roster.source = .temporary }
        roster.update(roster.activeID) { r in a.forEach { r.upsert($0) } }
    }

    private func addBib() {
        guard let b = Int(bibText.trimmingCharacters(in: .whitespaces)), (1...999).contains(b), !list.contains(b) else { return }
        list.append(b)
        bibText = ""
    }
}

/// Старт-лист идущего соревнования (из карточки соревнования).
struct LiveStartListSheet: View {
    @ObservedObject var store = CompetitionStore.shared
    @Environment(\.dismiss) private var dismiss
    @State private var list: [Int] = []

    var body: some View {
        NavigationStack {
            StartListEditor(list: $list, lateRun: (store.active?.run ?? 1) > 1 ? store.active?.run : nil,
                            group: store.active?.group)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Готово") { store.setStartList(list); dismiss() }
                    }
                }
        }
        .onAppear { list = store.active?.startList ?? [] }
    }
}

/// PDF-протокол соревнования.
enum CompetitionPDF {
    static func make(_ c: Competition, results: ResultsStore) -> URL? {
        let mine = results.items.filter { $0.competition == c.id }
        guard !mine.isEmpty else { return nil }
        let df = DateFormatter()
        df.locale = Locale(identifier: "ru_RU")
        df.dateFormat = "d MMMM yyyy"
        let parts = [c.formatTitle, c.group.map { "группа \($0)" }, "\(c.attempts) \(c.attempts == 1 ? "попытка" : "попытки"), места \(c.rankingTitle)"]
        let data = PDFReport.make(TrainingStats(mine, fis: true), period: "\(c.name) · \(df.string(from: c.date))",
                                  discipline: parts.compactMap { $0 }.joined(separator: " · "),
                                  // Условия той тренировки, где было соревнование, а не идущей сейчас (09.12.2026).
                                  conditions: results.conditions(for: mine.map(\.date).min() ?? c.date).summary,
                                  bySum: !c.ranksByBest, title: "Протокол соревнования", fis: true)
        let safe = c.name.replacingOccurrences(of: "/", with: "-")
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Протокол — \(safe).pdf")
        return (try? data.write(to: url, options: .atomic)) != nil ? url : nil
    }
}

// MARK: - Протокол соревнования: свой экран

/// Протокол идущего соревнования: места по группам, все попытки, итог. Коснитесь попытки — исправить
/// время, статус или номер вручную (или вписать время, если результата нет).
struct CompetitionProtocolView: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var roster: RosterStore
    @ObservedObject var store = CompetitionStore.shared
    @Environment(\.dismiss) private var dismiss
    @State private var editing: EditTarget?
    @State private var share: ShareItem?
    @AppStorage(SessionRole.storageKey) private var roleRaw = SessionRole.start.rawValue
    /// Роль «Я смотрю»: только просмотр.
    private var watching: Bool { roleRaw == SessionRole.watch.rawValue }

    struct EditTarget: Identifiable {
        let id = UUID()
        let result: RaceResult?
        let bib: Int
        let run: Int
    }

    var body: some View {
        NavigationStack {
            Group {
                if let c = store.active { content(c) } else {
                    Text("Соревнование закончено.").foregroundStyle(Theme.secondary)
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Протокол")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } }
                ToolbarItem(placement: .navigationBarLeading) {
                    Button {
                        if let c = store.active, let url = CompetitionPDF.make(c, results: results) { share = ShareItem(items: [url]) }
                    } label: { Label("PDF", systemImage: "square.and.arrow.up") }
                    .disabled(store.active.map { c in !results.items.contains { $0.competition == c.id } } ?? true)
                }
            }
            .sheet(item: $editing) { t in
                if let r = t.result {
                    ResultEditSheet(result: r)
                } else {
                    ResultEditSheet(result: nil, newBib: t.bib, competition: store.active?.id, run: t.run)
                }
            }
            .sheet(item: $share) { ShareSheet(items: $0.items) }
        }
    }

    private func content(_ c: Competition) -> some View {
        let rows = CompetitionRules.standings(c, results: results.items, group: { roster.athlete($0)?.group })
        let groups = rows.reduce(into: [String]()) { if !$0.contains($1.group) { $0.append($1.group) } }
        return List {
            Section {
                VStack(alignment: .leading, spacing: 4) {
                    Text(c.name).font(.headline).foregroundStyle(Theme.text)
                    Text([c.formatTitle, c.group.map { "группа \($0)" },
                          c.attempts == 1 ? "одна попытка" : "попытка \(c.run) из \(c.attempts)"].compactMap { $0 }.joined(separator: " · "))
                        .font(.caption).foregroundStyle(Theme.secondary)
                    Text("Места \(c.rankingTitle). Время до сотых (FIS), равный итог — одно место.")
                        .font(.caption2).foregroundStyle(Theme.secondary)
                }
            } footer: {
                Text(watching
                     ? "Роль «Я смотрю»: протокол только для просмотра. Чтобы исправить попытку, смените роль на вкладке «Тренировка»."
                     : "Коснитесь попытки — исправить время, статус или номер. Пустую попытку можно вписать вручную (луч не сработал). Исправленное помечено карандашом и попадает в протокол с пометкой «изменено вручную».")
            }
            .listRowBackground(Theme.card)
            ForEach(groups, id: \.self) { g in
                Section(g.isEmpty ? "Без группы" : g) {
                    ForEach(rows.filter { $0.group == g }, id: \.bib) { row in
                        protocolRow(row, c)
                    }
                }
                .listRowBackground(Theme.card)
            }
        }
    }

    private func protocolRow(_ row: CompetitionRules.Standing, _ c: Competition) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Text(row.place.map(String.init) ?? "—")
                    .font(.headline.monospacedDigit())
                    .foregroundStyle(row.place == 1 ? Theme.best : Theme.text)
                    .frame(width: 30, alignment: .leading)
                Text(BibLabel.full(row.bib, roster.name(row.bib)))
                    .font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
                Spacer()
                Text(row.total.map(FIS.format) ?? "")
                    .font(.subheadline.monospacedDigit().weight(.bold)).foregroundStyle(Theme.text)
            }
            HStack(spacing: 6) {
                ForEach(Array(row.runs.enumerated()), id: \.offset) { i, r in
                    Button { if !watching { editing = EditTarget(result: r, bib: row.bib, run: i + 1) } } label: { chip(r, run: i + 1) }
                        .buttonStyle(.borderless)
                        .disabled(r == nil && i + 1 > c.run)
                }
            }
            .padding(.leading, 38)
        }
        .padding(.vertical, 2)
    }

    private func chip(_ r: RaceResult?, run: Int) -> some View {
        HStack(spacing: 3) {
            Text("\(run):").foregroundStyle(Theme.secondary)
            Text(r.map { $0.seconds.map(FIS.format) ?? $0.text } ?? "—")
                .foregroundStyle(r?.seconds != nil ? Theme.text : (r == nil ? Theme.secondary : Theme.worst))
            if r?.isManual == true {
                Image(systemName: "pencil").font(.caption2).foregroundStyle(.purple)
                    .accessibilityLabel("изменено вручную")
            }
        }
        .font(.caption.monospacedDigit())
        .padding(.horizontal, 8).padding(.vertical, 4)
        .background(Capsule().fill(Theme.background.opacity(0.6)))
    }
}
