import SwiftUI

/// Формат сетки на вылет.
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

/// Итог одного спортсмена в заезде сетки.
struct HeatEntry: Codable, Equatable {
    /// Параллель: время и статус (DNF, DSQ, DNS) в каждом из двух заездов пары.
    var run1: Double? = nil
    var run1Status: String? = nil
    var run2: Double? = nil
    var run2Status: String? = nil
    /// Сноуборд-кросс: место на финише (1–4) и статус (DNF, DNS, DSQ).
    var place: Int? = nil
    var status: String? = nil
    /// Сноуборд-кросс: время с датчика — только для справки, места решает порядок финиша.
    var time: Double? = nil

    var hasRun1: Bool { run1 != nil || run1Status != nil }
    var hasRun2: Bool { run2 != nil || run2Status != nil }
}

/// Итоги одного заезда сетки (по номерам спортсменов).
struct HeatOutcome: Codable, Equatable {
    var entries: [String: HeatEntry] = [:]

    subscript(bib: Int) -> HeatEntry {
        get { entries[String(bib)] ?? HeatEntry() }
        set { entries[String(bib)] = newValue }
    }
}

/// Сетка на вылет. Посев — по итогам квалификации: `seeds[0]` — первый номер квалификации.
struct Bracket: Codable, Equatable {
    var format: KnockoutFormat
    var size: Int
    var seeds: [Int]
    var outcomes: [String: HeatOutcome] = [:]

    var perHeat: Int { format == .parallel ? 2 : 4 }
    /// Сколько проходят дальше из заезда: в параллели — победитель пары, в сноуборд-кроссе — двое.
    var advance: Int { format == .parallel ? 1 : 2 }

    func seed(of bib: Int) -> Int? { seeds.firstIndex(of: bib).map { $0 + 1 } }

    /// Порядок посева в сетке: соседние элементы встречаются, сильнейшие — как можно позже.
    /// 8 → [1, 8, 4, 5, 2, 7, 3, 6] (пары 1–8, 4–5, 2–7, 3–6).
    static func order(_ n: Int) -> [Int] {
        var list = [1]
        while list.count < n {
            let m = list.count * 2
            list = list.flatMap { [$0, m + 1 - $0] }
        }
        return list
    }

    /// Состав заездов первого круга (номера посева). Параллель — пары 1–32, 16–17 … (ICR 1230.2).
    /// Сноуборд-кросс — четвёрки 1-16-17-32, 8-9-24-25 … для 32 и 1-8-9-16 … для 16 (ICR 5501).
    func firstRoundSeeds() -> [[Int]] {
        if format == .parallel {
            let o = Self.order(size)
            return stride(from: 0, to: o.count, by: 2).map { [o[$0], o[$0 + 1]] }
        }
        let h = size / 4
        return Self.order(h).map { s in [s, 2 * h + 1 - s, 2 * h + s, 4 * h + 1 - s] }
    }

    // MARK: Построение кругов

    enum Slot: Equatable {
        case bib(Int), bye, pending
        var bib: Int? { if case .bib(let b) = self { return b }; return nil }
    }

    struct Heat: Identifiable, Equatable {
        let id: String
        let title: String
        let slots: [Slot]
        let isSmallFinal: Bool
        let isBigFinal: Bool
        /// Участники в порядке итога заезда, если он решён.
        let ranking: [Int]?
        /// Победа без заезда (соперника нет).
        let walkover: Bool
        /// Параллель: сумма двух заездов пары у каждого (для мест проигравших).
        let totals: [Int: Double]
        /// Параллель: отставание, с которым проигравший первый заезд стартует во втором (не больше 0,5 с).
        let penalties: [Int: Double]

        var bibs: [Int] { slots.compactMap(\.bib) }
        var isDecided: Bool { ranking != nil }
    }

    struct Round: Identifiable, Equatable {
        var id: String { title }
        let title: String
        let heats: [Heat]
    }

    static func roundTitle(heats n: Int) -> String {
        switch n {
        case 1: return "Финал"
        case 2: return "1/2 финала"
        default: return "1/\(n) финала"
        }
    }

    func rounds() -> [Round] {
        func slot(_ s: Int) -> Slot { s <= seeds.count ? .bib(seeds[s - 1]) : .bye }
        var slots = firstRoundSeeds().map { $0.map(slot) }
        var out: [Round] = []
        var r = 0
        var small: Heat?
        while !slots.isEmpty {
            let n = slots.count
            if n == 1 {
                var finals = [decide(id: "F-big", title: "Большой финал", slots: slots[0], big: true)]
                if let small { finals.append(small) }
                out.append(Round(title: "Финалы", heats: finals))
                break
            }
            let title = Self.roundTitle(heats: n)
            let heats = slots.enumerated().map { i, s in
                decide(id: "R\(r)-H\(i)", title: "\(title) · заезд \(i + 1)", slots: s)
            }
            out.append(Round(title: title, heats: heats))
            if n == 2 {
                let smallSlots = heats.flatMap { losers(of: $0) }
                if smallSlots.contains(where: { $0 != .bye }) {
                    small = decide(id: "F-small", title: "Малый финал", slots: smallSlots, small: true)
                }
            }
            slots = stride(from: 0, to: n, by: 2).map { winners(of: heats[$0]) + winners(of: heats[$0 + 1]) }
            r += 1
        }
        return out
    }

    /// Кто может продолжать: в сноуборд-кроссе не стартовавший и дисквалифицированный дальше не идут
    /// (место за ними пустое), сошедший — идёт, если мест хватает.
    private func eligible(_ h: Heat, _ ranking: [Int]) -> [Int] {
        guard format == .snowboardCross else { return ranking }
        let o = outcomes[h.id] ?? HeatOutcome()
        return ranking.filter { o[$0].status != "DSQ" && o[$0].status != "DNS" }
    }

    private func winners(of h: Heat) -> [Slot] {
        if let ranking = h.ranking {
            let top = eligible(h, ranking).prefix(advance).map { Slot.bib($0) }
            return top + Array(repeating: .bye, count: advance - top.count)
        }
        return Array(repeating: h.slots.allSatisfy { $0 == .bye } ? .bye : .pending, count: advance)
    }

    /// Кто из полуфинала идёт в малый финал: в параллели — проигравший пары, в сноуборд-кроссе — 3-й и 4-й.
    private func losers(of h: Heat) -> [Slot] {
        let count = perHeat - advance
        if let ranking = h.ranking {
            let ok = eligible(h, ranking)
            let rest = ok.dropFirst(advance).prefix(count).map { Slot.bib($0) }
            return rest + Array(repeating: .bye, count: count - rest.count)
        }
        return Array(repeating: h.slots.filter { $0 != .bye }.count <= advance ? .bye : .pending, count: count)
    }

    private func decide(id: String, title: String, slots: [Slot], big: Bool = false, small: Bool = false) -> Heat {
        let o = outcomes[id] ?? HeatOutcome()
        let bibs = slots.compactMap(\.bib)
        let bySeed = bibs.sorted { (seed(of: $0) ?? 999) < (seed(of: $1) ?? 999) }
        func make(_ ranking: [Int]?, walkover: Bool = false, totals: [Int: Double] = [:],
                  penalties: [Int: Double] = [:]) -> Heat {
            Heat(id: id, title: title, slots: slots, isSmallFinal: small, isBigFinal: big, ranking: ranking,
                 walkover: walkover, totals: totals, penalties: penalties)
        }
        if slots.contains(.pending) { return make(nil) }
        // В финалах заезд нужен всегда, если есть хотя бы двое; в кругах — если участников больше, чем проходят.
        let needRace = (big || small) ? bibs.count >= 2 : bibs.count > advance
        if !needRace { return make(bySeed, walkover: !bibs.isEmpty) }
        if format == .parallel {
            let p = Self.parallel(bySeed[0], bySeed[1], o, seed: { seed(of: $0) ?? 999 })
            return make(p.ranking, totals: p.totals, penalties: p.penalties)
        }
        // Сноуборд-кросс: все участники должны получить место или статус.
        guard bibs.allSatisfy({ o[$0].place != nil || o[$0].status != nil }) else { return make(nil) }
        let statusRank = ["DNF": 0, "DNS": 1, "DSQ": 2]
        let ranking = bibs.sorted { a, b in
            let ea = o[a], eb = o[b]
            // Дисквалифицированный — последним, даже если стоит место.
            let da = ea.status == "DSQ" ? 1 : 0, db = eb.status == "DSQ" ? 1 : 0
            if da != db { return da < db }
            switch (ea.place, eb.place) {
            case let (x?, y?) where x != y: return x < y
            case (_?, nil): return true
            case (nil, _?): return false
            default:
                let sa = statusRank[ea.status ?? ""] ?? 3, sb = statusRank[eb.status ?? ""] ?? 3
                if sa != sb { return sa < sb }
                return (seed(of: a) ?? 999) < (seed(of: b) ?? 999)
            }
        }
        return make(ranking)
    }

    /// Пара в параллели (ICR 1230, правила Кубка мира): проигравший первый заезд стартует во втором
    /// с отставанием, но не больше 0,5 с; сошедший или дисквалифицированный в первом — с 0,5 с.
    /// Побеждает меньшая сумма «штраф + время второго заезда». При равенстве — победитель второго заезда.
    /// Не стартовал — проиграл пару.
    static func parallel(_ a: Int, _ b: Int, _ o: HeatOutcome, seed: (Int) -> Int)
        -> (ranking: [Int]?, totals: [Int: Double], penalties: [Int: Double]) {
        let ea = o[a], eb = o[b]
        var totals: [Int: Double] = [:]
        if let x = ea.run1, let y = ea.run2 { totals[a] = x + y }
        if let x = eb.run1, let y = eb.run2 { totals[b] = x + y }
        let dnsA = ea.run1Status == "DNS" || ea.run2Status == "DNS"
        let dnsB = eb.run1Status == "DNS" || eb.run2Status == "DNS"
        if dnsA != dnsB, (ea.hasRun1 || dnsA), (eb.hasRun1 || dnsB) {
            return (dnsA ? [b, a] : [a, b], totals, [:])
        }
        guard ea.hasRun1, eb.hasRun1 else { return (nil, totals, [:]) }
        var pen: [Int: Double] = [a: 0, b: 0]
        switch (ea.run1, eb.run1) {
        case let (x?, y?):
            if x < y { pen[b] = min(0.5, y - x) } else if y < x { pen[a] = min(0.5, x - y) }
        case (_?, nil): pen[b] = 0.5
        case (nil, _?): pen[a] = 0.5
        default: break
        }
        guard ea.hasRun2, eb.hasRun2 else { return (nil, totals, pen) }
        let winner: Int
        switch (ea.run2, eb.run2) {
        case let (x?, y?):
            let ta = x + pen[a]!, tb = y + pen[b]!
            if abs(ta - tb) > 0.0005 { winner = ta < tb ? a : b }
            else if abs(x - y) > 0.0005 { winner = x < y ? a : b }
            else { winner = seed(a) < seed(b) ? a : b }
        case (_?, nil): winner = a
        case (nil, _?): winner = b
        default:
            if abs(pen[a]! - pen[b]!) > 0.0005 { winner = pen[a]! < pen[b]! ? a : b }
            else { winner = seed(a) < seed(b) ? a : b }
        }
        return (winner == a ? [a, b] : [b, a], totals, pen)
    }

    // MARK: Итоговые места

    struct Standing: Equatable {
        let place: Int?
        let bib: Int
        /// Где выбыл: «Финал», «1/4 финала» …
        let stage: String
    }

    /// Места по итогам сетки: 1–4 — большой финал, дальше малый финал, потом выбывшие по кругам —
    /// от последних к первым. Параллель: проигравшие круга — по сумме двух заездов пары, затем по посеву.
    /// Сноуборд-кросс (ICR 5702.1): по месту в своём заезде, затем по посеву.
    /// Кто ещё в борьбе — без места.
    func standings() -> [Standing] {
        let rs = rounds()
        var out: [Standing] = []
        var placed = Set<Int>()
        func add(_ bibs: [Int], stage: String, ranked: Bool) {
            for b in bibs where !placed.contains(b) {
                placed.insert(b)
                out.append(Standing(place: ranked ? out.count + 1 : nil, bib: b, stage: stage))
            }
        }
        guard let finals = rs.last else { return [] }
        let big = finals.heats.first { $0.isBigFinal }
        let small = finals.heats.first { $0.isSmallFinal }
        if let big { add(big.ranking ?? big.bibs, stage: "Большой финал", ranked: big.isDecided) }
        if let small { add(small.ranking ?? small.bibs, stage: "Малый финал", ranked: small.isDecided) }
        for round in rs.dropLast().reversed() {
            var pool: [(bib: Int, pos: Int, total: Double?)] = []
            var racing: [Int] = []
            for h in round.heats {
                guard let ranking = h.ranking else { racing += h.bibs; continue }
                let through = Set(eligible(h, ranking).prefix(advance))
                for (i, b) in ranking.enumerated() where !through.contains(b) { pool.append((b, i, h.totals[b])) }
            }
            let sorted = pool.sorted { x, y in
                if format == .parallel {
                    switch (x.total, y.total) {
                    case let (p?, q?) where abs(p - q) > 0.0005: return p < q
                    case (_?, nil): return true
                    case (nil, _?): return false
                    default: break
                    }
                } else if x.pos != y.pos {
                    return x.pos < y.pos
                }
                return (seed(of: x.bib) ?? 999) < (seed(of: y.bib) ?? 999)
            }
            // Пока круг не закончен, места выбывших в нём ещё могут сдвинуться — показываем их без места.
            add(sorted.map(\.bib), stage: round.title, ranked: racing.isEmpty)
            add(racing, stage: round.title, ranked: false)
        }
        add(seeds.filter { !placed.contains($0) }, stage: "", ranked: false)
        return out
    }
}

extension Bracket {
    /// Новая сетка: посев — номера по итогам квалификации (лучший первым), `size` — 4, 8, 16 или 32.
    static func make(format: KnockoutFormat, seeds: [Int], size: Int) -> Bracket {
        Bracket(format: format, size: size, seeds: Array(seeds.prefix(size)))
    }

    /// Сейчас идёт: «1/4 финала» или «победитель № 007».
    var statusText: String {
        let rs = rounds()
        if let big = rs.last?.heats.first(where: { $0.isBigFinal }), let w = big.ranking?.first {
            return "победитель № " + String(format: "%03d", w)
        }
        return rs.first { $0.heats.contains { !$0.isDecided } }?.title ?? ""
    }
}

final class BracketStore: ObservableObject {
    static let shared = BracketStore()
    @Published var bracket: Bracket? { didSet { save() } }
    private let defaults: UserDefaults
    /// Новый ключ: прежняя сетка (один заезд в паре) в новом виде не читается.
    private static let key = "bracket.state.v2"

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        if let d = defaults.data(forKey: Self.key) { bracket = try? JSONDecoder().decode(Bracket.self, from: d) }
    }

    private func save() {
        if let b = bracket, let d = try? JSONEncoder().encode(b) { defaults.set(d, forKey: Self.key) }
        else { defaults.removeObject(forKey: Self.key) }
    }

    func setHeat(_ id: String, _ outcome: HeatOutcome) {
        guard var b = bracket else { return }
        b.outcomes[id] = outcome
        bracket = b
    }
}

// MARK: - Интерфейс

private func bibText(_ b: Int) -> String { String(format: "%03d", b) }

/// Итог спортсмена в заезде одной строкой: «31.25 / 30.90» или «2-е место».
enum HeatText {
    static func result(_ e: HeatEntry, format: KnockoutFormat) -> String {
        if format == .parallel {
            let r1 = e.run1Status ?? e.run1.map { TimeParser.format($0) }
            let r2 = e.run2Status ?? e.run2.map { TimeParser.format($0) }
            return [r1, r2].compactMap { $0 }.joined(separator: " / ")
        }
        if let s = e.status { return s }
        return e.place.map { "\($0)-е" } ?? ""
    }
}

/// Цвета в заезде: в параллели — трасса первого заезда (выше посев — красная),
/// в сноуборд-кроссе — майки по посеву (ICR 5205): красная, зелёная, синяя, жёлтая.
enum HeatColors {
    static let sbx: [(String, Color)] = [("Красная", .red), ("Зелёная", .green), ("Синяя", .blue), ("Жёлтая", .yellow)]

    static func color(for bib: Int, in h: Bracket.Heat, bracket b: Bracket) -> Color {
        if b.format == .parallel { return h.bibs.first == bib ? .red : .blue }
        return jersey(for: bib, in: h, bracket: b).1
    }

    static func jersey(for bib: Int, in h: Bracket.Heat, bracket b: Bracket) -> (String, Color) {
        let order = h.bibs.sorted { (b.seed(of: $0) ?? 999) < (b.seed(of: $1) ?? 999) }
        let i = order.firstIndex(of: bib) ?? 0
        return sbx[min(i, sbx.count - 1)]
    }
}

/// Карточка: открыть сетку на вылет (параллель или сноуборд-кросс).
struct BracketCard: View {
    @ObservedObject var store = BracketStore.shared
    @State private var open = false

    var body: some View {
        Card {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    SectionLabel("Сетка на вылет", color: Theme.accent)
                    Text(store.bracket.map { "\($0.format.title) · \($0.size) · " + $0.statusText }
                         ?? "Квалификация → параллель парами или сноуборд-кросс по четыре")
                        .font(.subheadline).foregroundStyle(Theme.text)
                }
                Spacer()
                Button(store.bracket == nil ? "Создать" : "Открыть") { open = true }
                    .buttonStyle(.borderedProminent)
            }
        }
        .sheet(isPresented: $open) { BracketView() }
    }
}

struct BracketView: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var heat: ParallelHeat
    @ObservedObject var store = BracketStore.shared
    @ObservedObject var competitions = CompetitionStore.shared
    @Environment(\.dismiss) private var dismiss
    @AppStorage("bracket.size") private var size = 8
    @AppStorage("bracket.format") private var formatRaw = KnockoutFormat.parallel.rawValue
    @State private var confirmReset = false
    @State private var editing: Bracket.Heat?
    @AppStorage("bracket.tree") private var tree = true
    @AppStorage(SessionRole.storageKey) private var roleRaw = SessionRole.start.rawValue
    /// Роль «Я смотрю»: только просмотр.
    private var watching: Bool { roleRaw == SessionRole.watch.rawValue }

    private var format: KnockoutFormat { KnockoutFormat(rawValue: formatRaw) ?? .parallel }

    /// Квалификация: идёт соревнование — по его итогу (сумма попыток), иначе лучшее время на табло;
    /// если результатов нет — список спортсменов по номерам.
    private var qualification: [Int] {
        if let c = competitions.active {
            let ranked = CompetitionRules.qualification(c, results: results.items, group: { roster.athlete($0)?.group })
            if !ranked.isEmpty { return ranked }
        }
        // Посев — по одному виду гонки (последнего результата) и без демо при настоящих (09.12.2026):
        // челнок за 9,8 с не встаёт первым среди лыжников.
        let board = RaceResult.latestModeOnly(RaceResult.withoutDemoIfReal(results.boardItems))
        let ranked = TrainingStats(board).athletes.filter { TrainingStats.isRanked($0) }.compactMap(\.athlete)
        if !ranked.isEmpty { return ranked }
        return roster.active.athletes.map(\.bib).sorted()
    }

    var body: some View {
        NavigationStack {
            Group {
                if let b = store.bracket, tree {
                    treeView(b)
                } else {
                    List {
                        if let b = store.bracket { bracketSections(b) } else { setupSection }
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle(store.bracket?.format.title ?? "Сетка на вылет")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } }
                if store.bracket != nil {
                    ToolbarItem(placement: .navigationBarLeading) {
                        // В роли «Я смотрю» сетку не перестраивают и итоги заездов не правят.
                        if !watching { Button("Заново", role: .destructive) { confirmReset = true } }
                    }
                    ToolbarItem(placement: .principal) {
                        Picker("Вид", selection: $tree) {
                            Text("Дерево").tag(true)
                            Text("Список").tag(false)
                        }
                        .pickerStyle(.segmented)
                        .frame(width: 170)
                    }
                }
            }
            .confirmationDialog("Удалить сетку и построить заново?", isPresented: $confirmReset, titleVisibility: .visible) {
                Button("Удалить сетку", role: .destructive) { store.bracket = nil }
            }
            .sheet(item: $editing) { h in
                if let b = store.bracket { HeatEditor(heat: h, bracket: b) }
            }
        }
    }

    private var setupSection: some View {
        Section {
            Picker("Формат", selection: $formatRaw) {
                ForEach(KnockoutFormat.allCases) { Text($0.title).tag($0.rawValue) }
            }
            .pickerStyle(.segmented)
            Text(format.subtitle).font(.caption).foregroundStyle(Theme.secondary)
            Picker("Участников", selection: $size) {
                ForEach(format.sizes, id: \.self) { Text("\($0)").tag($0) }
            }
            .pickerStyle(.segmented)
            Text("Посев: " + qualification.prefix(size).enumerated().map { "\($0.offset + 1). \(bibText($0.element))" }.joined(separator: "  "))
                .font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
            Button("Построить сетку") {
                store.bracket = Bracket.make(format: format, seeds: qualification, size: size)
            }
            .disabled(qualification.count < 2 || watching)
        } header: {
            Text("Новая сетка")
        } footer: {
            Text("Посев — по итогу квалификации: идущего соревнования (по лучшей попытке или сумме — как выбрано при старте) или лучшего времени на табло. Если результатов нет — по номерам из списка спортсменов. Не хватает участников — у сильнейших проход без заезда.")
        }
        .listRowBackground(Theme.card)
    }

    @ViewBuilder
    private func bracketSections(_ b: Bracket) -> some View {
        let rounds = b.rounds()
        let table = b.standings().filter { $0.place != nil }
        if !table.isEmpty {
            Section("Места") {
                ForEach(table, id: \.bib) { s in
                    HStack {
                        Text(s.place.map(String.init) ?? "…").font(.headline.monospacedDigit()).frame(width: 30)
                        Text(BibLabel.full(s.bib, roster.name(s.bib))).lineLimit(1)
                        Spacer()
                        Text(s.stage).font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
            }
            .listRowBackground(Theme.card)
        }
        ForEach(rounds.reversed()) { round in
            Section(round.title) {
                ForEach(round.heats) { h in
                    Button { if !watching { editing = h } } label: { heatRow(h, b) }
                        .buttonStyle(.plain)
                        .disabled(h.bibs.count < 2 || h.slots.contains(.pending))
                }
            }
            .listRowBackground(Theme.card)
        }
    }

    /// Дерево: круги колонками слева направо, заезды каждого круга — по высоте своих пар предыдущего.
    private func treeView(_ b: Bracket) -> some View {
        let rounds = b.rounds()
        let first = max(1, rounds.first?.heats.count ?? 1)
        let boxH = CGFloat(b.format == .parallel ? 2 : 4) * 22 + 34
        let height = CGFloat(first) * (boxH + 14)
        let table = b.standings().filter { $0.place != nil }
        return ScrollView([.horizontal, .vertical]) {
            VStack(alignment: .leading, spacing: 16) {
                HStack(alignment: .top, spacing: 18) {
                    ForEach(rounds) { round in
                        VStack(spacing: 6) {
                            Text(round.title).font(.caption.weight(.bold)).foregroundStyle(Theme.secondary)
                            VStack(spacing: 0) {
                                ForEach(round.heats) { h in
                                    let finals = h.isBigFinal || h.isSmallFinal
                                    Button { if !watching { editing = h } } label: { treeBox(h, b) }
                                        .buttonStyle(.plain)
                                        .disabled(h.bibs.count < 2 || h.slots.contains(.pending))
                                        .frame(height: round.heats.count > 1 && !finals
                                               ? height / CGFloat(round.heats.count) : max(boxH + 14, height / 2))
                                }
                            }
                            .frame(height: height, alignment: .center)
                        }
                        .frame(width: 190)
                    }
                }
                if !table.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Места").font(.caption.weight(.bold)).foregroundStyle(Theme.secondary)
                        ForEach(table.prefix(8), id: \.bib) { s in
                            Text("\(s.place.map(String.init) ?? "…"). \(BibLabel.full(s.bib, roster.name(s.bib)))")
                                .font(.subheadline.monospacedDigit()).foregroundStyle(Theme.text)
                        }
                    }
                }
            }
            .padding()
        }
        .background(Theme.background.ignoresSafeArea())
    }

    private func treeBox(_ h: Bracket.Heat, _ b: Bracket) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            HStack {
                Text(h.isBigFinal ? "Большой финал" : h.isSmallFinal ? "Малый финал"
                     : h.title.components(separatedBy: " · ").last ?? h.title)
                    .font(.caption2.weight(.semibold)).foregroundStyle(Theme.secondary)
                Spacer()
                if h.isDecided && !h.walkover {
                    Image(systemName: "checkmark.circle.fill").font(.caption2).foregroundStyle(Theme.best)
                }
            }
            ForEach(Array(h.slots.enumerated()), id: \.offset) { _, slot in
                HStack(spacing: 5) {
                    if let bib = slot.bib {
                        let pos = h.ranking?.firstIndex(of: bib)
                        let through = pos.map { $0 < b.advance } ?? false
                        Circle().fill(HeatColors.color(for: bib, in: h, bracket: b)).frame(width: 8, height: 8)
                        Text(bibText(bib)).font(.caption.monospacedDigit().weight(through ? .bold : .regular))
                        Text(roster.name(bib)?.components(separatedBy: " ").first ?? "").font(.caption2).lineLimit(1)
                        Spacer(minLength: 0)
                        if let pos {
                            Text("\(pos + 1)").font(.caption2.weight(.bold)).foregroundStyle(through ? Theme.best : Theme.secondary)
                        }
                    } else {
                        Text(slot == .pending ? "…" : "—").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                .foregroundStyle(Theme.text)
                .frame(height: 20)
            }
        }
        .padding(8)
        .frame(width: 180, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 10).fill(Theme.card))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(h.isDecided ? Theme.best.opacity(0.5) : Color.clear, lineWidth: 1))
    }

    private func heatRow(_ h: Bracket.Heat, _ b: Bracket) -> some View {
        let o = b.outcomes[h.id] ?? HeatOutcome()
        return VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(h.title).font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
                Spacer()
                if h.walkover { Text("проход без заезда").font(.caption2).foregroundStyle(Theme.secondary) }
                else if h.isDecided { Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.best) }
                else if !h.slots.contains(.pending) && h.bibs.count >= 2 { Text("ввести итог").font(.caption2).foregroundStyle(Theme.accent) }
            }
            ForEach(Array(h.slots.enumerated()), id: \.offset) { i, slot in
                HStack(spacing: 8) {
                    switch slot {
                    case .bib(let bib):
                        let pos = h.ranking?.firstIndex(of: bib)
                        let through = pos.map { $0 < b.advance } ?? false
                        Circle().fill(HeatColors.color(for: bib, in: h, bracket: b)).frame(width: 10, height: 10)
                        Text("№ \(bibText(bib))").monospacedDigit().fontWeight(through ? .bold : .regular)
                        Text(b.seed(of: bib).map { "(\($0))" } ?? "").font(.caption2).foregroundStyle(Theme.secondary)
                        Text(roster.name(bib) ?? "").lineLimit(1).fontWeight(through ? .semibold : .regular)
                        Spacer()
                        Text(HeatText.result(o[bib], format: b.format)).font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                        if let pos { Text("\(pos + 1)").font(.caption.weight(.bold)).foregroundStyle(through ? Theme.best : Theme.secondary) }
                    case .bye:
                        Text(i == 0 ? "—" : "свободно").font(.caption).foregroundStyle(Theme.secondary)
                    case .pending:
                        Text("ждёт победителя").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                .foregroundStyle(Theme.text)
            }
        }
        .padding(.vertical, 2)
    }
}

/// Ввод итога заезда сетки.
struct HeatEditor: View {
    let heat: Bracket.Heat
    let bracket: Bracket
    @EnvironmentObject var lanes: ParallelHeat
    @EnvironmentObject var roster: RosterStore
    @Environment(\.dismiss) private var dismiss
    @State private var outcome = HeatOutcome()
    @State private var texts: [String: String] = [:]

    private var bibs: [Int] { heat.bibs.sorted { (bracket.seed(of: $0) ?? 999) < (bracket.seed(of: $1) ?? 999) } }

    var body: some View {
        NavigationStack {
            Form {
                if bracket.format == .parallel { parallelForm } else { crossForm }
                Section {
                    Button("Очистить итог заезда", role: .destructive) { outcome = HeatOutcome(); texts = [:] }
                }
            }
            .navigationTitle(heat.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Сохранить") {
                        BracketStore.shared.setHeat(heat.id, outcome)
                        dismiss()
                    }
                }
            }
            .onAppear {
                outcome = bracket.outcomes[heat.id] ?? HeatOutcome()
                for b in bibs {
                    if let t = outcome[b].run1 { texts["1-\(b)"] = TimeParser.format(t) }
                    if let t = outcome[b].run2 { texts["2-\(b)"] = TimeParser.format(t) }
                }
            }
        }
    }

    // MARK: Параллель

    /// Трасса в заезде: в первом выше посев — на красной (дорожка 1), во втором — смена трасс.
    private func lane(run: Int, index: Int) -> Int { (index == 0) == (run == 1) ? 1 : 2 }

    private var parallelForm: some View {
        let p = bibs.count == 2 ? Bracket.parallel(bibs[0], bibs[1], outcome, seed: { bracket.seed(of: $0) ?? 999 }) : nil
        return Group {
            ForEach(1...2, id: \.self) { run in
                Section {
                    ForEach(Array(bibs.enumerated()), id: \.element) { i, b in
                        let red = lane(run: run, index: i) == 1
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Circle().fill(red ? Color.red : .blue).frame(width: 10, height: 10)
                                Text("№ \(bibText(b)) · \(roster.name(b) ?? "")").font(.subheadline.weight(.semibold)).lineLimit(1)
                                Spacer()
                                Text(red ? "красная (дор. 1)" : "синяя (дор. 2)").font(.caption).foregroundStyle(Theme.secondary)
                            }
                            HStack {
                                TextField("Время, с", text: timeBinding(run, b)).keyboardType(.decimalPad)
                                    .font(.body.monospacedDigit())
                                statusMenu(status(run, b)) { setStatus(run, b, $0) }
                            }
                        }
                    }
                    if bibs.count == 2 {
                        HStack {
                            Button("На дорожки") {
                                if lanes.laneCount < 2 { lanes.laneCount = 2 }
                                for (i, b) in bibs.enumerated() { _ = lanes.setBib(b, lane: lane(run: run, index: i)) }
                            }
                            Spacer()
                            Button("Время с дорожек") { takeLanes(run) }
                        }
                        .buttonStyle(.bordered)
                        .font(.caption.weight(.semibold))
                    }
                } header: {
                    Text("\(run)-й заезд" + (run == 2 ? " · смена трасс" : ""))
                } footer: {
                    if run == 1, let pen = p?.penalties, let late = pen.first(where: { $0.value > 0 }) {
                        Text("Во втором заезде № \(bibText(late.key)) стартует с отставанием \(String(format: "%.2f", late.value)) с (не больше 0,5 с).")
                    } else if run == 2, let r = p?.ranking {
                        Text("Проходит дальше: № \(bibText(r[0]))" + (roster.name(r[0]).map { " · \($0)" } ?? ""))
                            .foregroundStyle(Theme.best)
                    }
                }
            }
        }
    }

    /// Взять время с дорожек параллельного старта (номера на дорожках должны совпадать).
    private func takeLanes(_ run: Int) {
        for l in lanes.lanes {
            let b = l.bib
            guard bibs.contains(b) else { continue }
            if l.text?.uppercased() == "DNF" { setStatus(run, b, "DNF") }
            else if let s = l.seconds { texts["\(run)-\(b)"] = TimeParser.format(s); setTime(run, b, s) }
        }
    }

    private func timeBinding(_ run: Int, _ b: Int) -> Binding<String> {
        Binding(get: { texts["\(run)-\(b)"] ?? "" }, set: { t in
            texts["\(run)-\(b)"] = t
            // «nan», «inf», отрицательное — не время: такие значения ломали сортировку мест (аудит 08.12).
            setTime(run, b, (TimeParser.seconds(from: t) ?? Double(t.replacingOccurrences(of: ",", with: "."))).flatMap { $0.isFinite && $0 > 0 && $0 < TimeParser.maxSeconds ? $0 : nil })
        })
    }

    private func setTime(_ run: Int, _ b: Int, _ s: Double?) {
        var e = outcome[b]
        if run == 1 { e.run1 = s; if s != nil { e.run1Status = nil } } else { e.run2 = s; if s != nil { e.run2Status = nil } }
        outcome[b] = e
    }

    private func status(_ run: Int, _ b: Int) -> String? { run == 1 ? outcome[b].run1Status : outcome[b].run2Status }

    private func setStatus(_ run: Int, _ b: Int, _ s: String?) {
        var e = outcome[b]
        if run == 1 { e.run1Status = s; if s != nil { e.run1 = nil } } else { e.run2Status = s; if s != nil { e.run2 = nil } }
        if s != nil { texts["\(run)-\(b)"] = "" }
        outcome[b] = e
    }

    private func statusMenu(_ current: String?, set: @escaping (String?) -> Void) -> some View {
        Menu {
            Button("Время") { set(nil) }
            ForEach(["DNF", "DSQ", "DNS"], id: \.self) { s in Button(s) { set(s) } }
        } label: {
            Text(current ?? "статус").font(.caption.weight(.semibold))
                .foregroundStyle(current == nil ? Theme.secondary : Theme.accent)
        }
    }

    // MARK: Сноуборд-кросс

    private var crossForm: some View {
        Section {
            ForEach(bibs, id: \.self) { b in
                let jersey = HeatColors.jersey(for: b, in: heat, bracket: bracket)
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Circle().fill(jersey.1).frame(width: 12, height: 12)
                        Text("№ \(bibText(b)) · \(roster.name(b) ?? "")").font(.subheadline.weight(.semibold)).lineLimit(1)
                        Spacer()
                        let pick = (bibs.firstIndex(of: b) ?? 0) + 1
                        Text("\(jersey.0) · выбор \(pick)").font(.caption).foregroundStyle(Theme.secondary)
                    }
                    HStack {
                        Picker("Место", selection: Binding(get: { outcome[b].place ?? 0 }, set: { v in
                            var e = outcome[b]
                            e.place = v == 0 ? nil : v
                            if v != 0, e.status != "DSQ" { e.status = nil }
                            outcome[b] = e
                        })) {
                            Text("—").tag(0)
                            ForEach(1...bibs.count, id: \.self) { Text("\($0)").tag($0) }
                        }
                        .pickerStyle(.segmented)
                        statusMenu(outcome[b].status) { s in
                            var e = outcome[b]
                            e.status = s
                            if s != nil && s != "DSQ" { e.place = nil }
                            outcome[b] = e
                        }
                    }
                }
            }
        } header: {
            Text("Порядок финиша")
        } footer: {
            let order = HeatPreview.ranking(heat: heat, bracket: bracket, outcome: outcome)
            Text("Майки по посеву (ICR 5205): красная, зелёная, синяя, жёлтая — красная выбирает стартовые ворота первой. Места — по порядку финиша (спорный — по видео финиша). Дальше проходят двое. Сошедший (DNF) проходит, если мест хватает; DNS и DSQ — нет."
                 + (order.map { "\nДальше: " + $0.prefix(bracket.advance).map { "№ \(bibText($0))" }.joined(separator: ", ") } ?? ""))
        }
    }
}

/// Итог заезда «как сейчас введено» — до сохранения.
enum HeatPreview {
    static func ranking(heat: Bracket.Heat, bracket: Bracket, outcome: HeatOutcome) -> [Int]? {
        var b = bracket
        b.outcomes[heat.id] = outcome
        for round in b.rounds() { if let h = round.heats.first(where: { $0.id == heat.id }) { return h.ranking } }
        return nil
    }
}
