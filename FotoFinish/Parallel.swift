import SwiftUI

/// Параллельный старт: один старт и до 14 финишей. У каждой дорожки свой номер спортсмена,
/// результат с финиша записывается номеру своей дорожки.
///
/// Дорожка определяется по номеру финишного датчика в строке датчика (если датчик его присылает),
/// иначе результат идёт на первую дорожку без результата — дорожку можно поправить касанием.
final class ParallelHeat: ObservableObject {
    /// Как обозначены дорожки: номерами (до 14) или цветами (до 4: красная, синяя, жёлтая, зелёная).
    enum LaneStyle: String, CaseIterable, Identifiable {
        case number, color
        var id: String { rawValue }
        var title: String { self == .number ? "Номера" : "Цвета" }
    }

    static let colorNames = ["Красная", "Синяя", "Жёлтая", "Зелёная"]
    static let colors: [Color] = [.red, .blue, .yellow, .green]

    struct Lane: Codable, Identifiable, Equatable {
        var id: Int                 // номер дорожки, с 1
        var bib: Int
        var resultID: UUID?
        var seconds: Double?
        var text: String?
        /// Цвет дорожки (0 — красная, 1 — синяя, 2 — жёлтая, 3 — зелёная), выбирается вручную.
        var colorIndex: Int? = nil
    }

    @Published private(set) var lanes: [Lane] = [] { didSet { save() } }
    @Published private(set) var heat = 1 { didSet { defaults.set(heat, forKey: Keys.heat) } }

    @Published var style: LaneStyle {
        didSet {
            defaults.set(style.rawValue, forKey: Keys.style)
            if laneCount > maxLanes { laneCount = maxLanes }
            normalizeColors()
        }
    }

    /// Номерами — до 14 дорожек, цветами — до 4.
    var maxLanes: Int { style == .color ? 4 : 14 }

    /// Сколько дорожек (финишных датчиков): 1…14 (цветами — 1…4).
    @Published var laneCount: Int {
        didSet {
            // Присваивать @Published внутри его же didSet можно только один раз — иначе бесконечный цикл.
            let clamped = min(maxLanes, max(1, laneCount))
            if clamped != laneCount { laneCount = clamped; return }
            defaults.set(laneCount, forKey: Keys.count)
            resize()
        }
    }

    /// Подрежим «Все датчики на ФИНИШЕ»: датчик № 1 тоже финишный (дорожка = номер датчика).
    /// Обычно датчик № 1 — СТАРТ, финиши — датчики № 2…15 (дорожка = номер датчика − 1).
    @Published var allOnFinish: Bool {
        didSet { defaults.set(allOnFinish, forKey: Keys.allOnFinish) }
    }

    private let defaults: UserDefaults
    private enum Keys {
        static let lanes = "par.lanes", count = "par.count", allOnFinish = "par.allOnFinish", heat = "par.heat",
                   style = "par.style"
    }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let st = LaneStyle(rawValue: defaults.string(forKey: Keys.style) ?? "") ?? .number
        style = st
        laneCount = min(st == .color ? 4 : 14, max(1, defaults.object(forKey: Keys.count) as? Int ?? 2))
        allOnFinish = defaults.bool(forKey: Keys.allOnFinish)
        heat = max(1, defaults.object(forKey: Keys.heat) as? Int ?? 1)
        if let data = defaults.data(forKey: Keys.lanes),
           let saved = try? JSONDecoder().decode([Lane].self, from: data) {
            lanes = saved
        }
        resize()
    }

    private func save() {
        if let data = try? JSONEncoder().encode(lanes) { defaults.set(data, forKey: Keys.lanes) }
    }

    private func resize() {
        if lanes.count > laneCount { lanes.removeLast(lanes.count - laneCount) }
        while lanes.count < laneCount {
            let next = (lanes.last?.bib ?? 0) + 1
            lanes.append(Lane(id: lanes.count + 1, bib: next))
        }
        normalizeColors()
    }

    /// Цветами: у каждой дорожки свой цвет, без повторов. Выбранные вручную сохраняются,
    /// остальным — по порядку из свободных (красная, синяя, жёлтая, зелёная).
    private func normalizeColors() {
        guard style == .color else { return }
        var used = Set<Int>()
        var fixed = lanes
        for i in fixed.indices {
            if let c = fixed[i].colorIndex, (0..<4).contains(c), !used.contains(c) { used.insert(c) }
            else { fixed[i].colorIndex = nil }
        }
        for i in fixed.indices where fixed[i].colorIndex == nil {
            let preferred = fixed[i].id - 1
            let c = (0..<4).contains(preferred) && !used.contains(preferred)
                ? preferred : (0..<4).first { !used.contains($0) }
            fixed[i].colorIndex = c
            if let c { used.insert(c) }
        }
        if fixed != lanes { lanes = fixed }
    }

    /// Индекс цвета дорожки: выбранный вручную, иначе по порядку (1 — красная, 2 — синяя, …).
    func colorIndex(_ lane: Int) -> Int? {
        guard style == .color else { return nil }
        if let c = lanes.first(where: { $0.id == lane })?.colorIndex, (0..<4).contains(c) { return c }
        return (1...4).contains(lane) ? lane - 1 : nil
    }

    /// Название дорожки: «Красная» или «Дорожка 2».
    func name(_ lane: Int) -> String {
        colorIndex(lane).map { Self.colorNames[$0] } ?? "Дорожка \(lane)"
    }

    /// Цвет дорожки (для цветных — её цвет, для номерных — акцентный).
    func color(_ lane: Int) -> Color {
        colorIndex(lane).map { Self.colors[$0] } ?? Theme.accent
    }

    /// Назначить дорожке цвет вручную. Если этот цвет уже у другой дорожки — цвета меняются местами.
    func setColor(_ index: Int, lane: Int) {
        guard (0..<4).contains(index), let i = lanes.firstIndex(where: { $0.id == lane }) else { return }
        let old = colorIndex(lane)
        if let j = lanes.firstIndex(where: { $0.id != lane && colorIndex($0.id) == index }) {
            lanes[j].colorIndex = old
        }
        lanes[i].colorIndex = index
    }

    /// Сменить номер дорожки. Возвращает id уже записанного результата этой дорожки —
    /// его номер в протоколе тоже надо поправить.
    @discardableResult
    func setBib(_ bib: Int, lane: Int) -> UUID? {
        guard let i = lanes.firstIndex(where: { $0.id == lane }) else { return nil }
        lanes[i].bib = min(999, max(0, bib))
        return lanes[i].resultID
    }

    /// Новый заезд с теми же номерами: результаты дорожек очищаются (в протоколе они остаются).
    func newHeat() {
        guard lanes.contains(where: { $0.resultID != nil }) else { return }
        previous = lanes
        clearResults()
        heat += 1
    }

    // MARK: Опоздавший финиш прошлого заезда

    /// Когда нажали «Старт готов» этого заезда (между запусками не хранится).
    private(set) var heatStartedAt: Date?
    /// Дорожки прошлого заезда — номера и результаты до «Старт готов» / «Следующий заезд».
    private(set) var previous: [Lane] = []
    /// Запас на доставку «Старт готов» до датчика и неточность часов.
    static let heatSlack: TimeInterval = 1.0

    /// «Старт готов» нажат в демо-режиме: этот момент — не старт тренировки.
    private var heatStartDemo = false
    /// «Старт готов» нажат: финиши, стартовавшие раньше, — из прошлого заезда.
    func markStart(at now: Date = Date(), demo: Bool = false) { heatStartedAt = now; heatStartDemo = demo }
    /// Настоящий «Старт готов» — для 2 часов без заездов. Демо (и после выключения демо) не продлевает и не
    /// продолжает тренировку (проверка 09.12.2026).
    var realHeatStart: Date? { heatStartDemo ? nil : heatStartedAt }

    /// Финиш, стартовавший в `start`, — из прошлого заезда (строка опоздала и пришла после «Старт готов»).
    /// Раньше такой финиш занимал дорожку нового заезда: тем же людям второе время, а после «Следующий заезд» —
    /// чужим номерам (аудит 08.12.2026).
    func belongsToPrevious(start: Date) -> Bool {
        guard let s = heatStartedAt, !previous.isEmpty else { return false }
        return start < s.addingTimeInterval(-Self.heatSlack)
    }

    /// Дорожка прошлого заезда для такой строки: по номеру датчика, иначе первая без результата.
    func previousLane(for line: String) -> Lane? {
        if let n = Self.sensorNumber(in: line) {
            let id = allOnFinish ? n : n - 1
            if let l = previous.first(where: { $0.id == id }) { return l }
        }
        return previous.first { $0.resultID == nil }
    }

    /// Опоздавший финиш записан дорожке прошлого заезда.
    func recordPrevious(_ result: RaceResult, lane: Int) {
        guard let i = previous.firstIndex(where: { $0.id == lane }) else { return }
        previous[i].resultID = result.id
        previous[i].seconds = TimeParser.seconds(from: result.text)
        previous[i].text = result.text
    }

    /// У дорожки в этом заезде уже есть результат.
    func hasResult(lane: Int) -> Bool { lanes.first { $0.id == lane }?.resultID != nil }

    func clearResults() {
        for i in lanes.indices { lanes[i].resultID = nil; lanes[i].seconds = nil; lanes[i].text = nil }
    }

    /// Следующий заезд: номера сдвигаются на число дорожек (1,2 → 3,4), результаты очищаются.
    func nextHeat() {
        previous = lanes
        let step = lanes.count
        for i in lanes.indices {
            lanes[i].bib = min(999, lanes[i].bib + step)
            lanes[i].resultID = nil; lanes[i].seconds = nil; lanes[i].text = nil
        }
        heat += 1
    }

    // MARK: Финиш

    /// Номер финишного датчика из строки датчика, если он там есть:
    /// «Fin2: …», «Fin 2: …», «F02 …», «D2: …», «N2=…», «#2 …», «[2] …».
    static func sensorNumber(in line: String) -> Int? {
        let patterns = [#"^\s*(?:Fin|FIN|fin|Res|RES|res|F|D|N|S)\s*0?(\d{1,2})\s*[:=\s]"#, #"#\s*0?(\d{1,2})\b"#, #"\[\s*0?(\d{1,2})\s*\]"#]
        for p in patterns {
            guard let re = try? NSRegularExpression(pattern: p),
                  let m = re.firstMatch(in: line, range: NSRange(line.startIndex..., in: line)),
                  let r = Range(m.range(at: 1), in: line), let n = Int(line[r]), (1...15).contains(n) else { continue }
            return n
        }
        return nil
    }

    /// На какую дорожку записать финиш: по номеру датчика, иначе — первая дорожка без результата.
    func laneFor(line: String) -> Int? {
        if let s = Self.sensorNumber(in: line) {
            let lane = allOnFinish ? s : s - 1
            if lanes.contains(where: { $0.id == lane }) { return lane }
        }
        return lanes.first(where: { $0.resultID == nil })?.id
    }

    func bib(lane: Int) -> Int? { lanes.first(where: { $0.id == lane })?.bib }

    /// Дорожка определилась по номеру финишного датчика в строке (а не «первая свободная»).
    /// Дорожка для финиша из журнала моста: только параллельный старт, только свежая запись, только по номеру
    /// финишного датчика в строке и только если у этой дорожки в текущем заезде ещё нет результата.
    static func journalLane(_ line: String, fresh: Bool, variant: RaceVariant, heat: ParallelHeat?) -> Int? {
        guard variant == .parallel, fresh, let heat, heat.laneIsFromSensor(line: line),
              let lane = heat.laneFor(line: line),
              heat.lanes.first(where: { $0.id == lane })?.resultID == nil else { return nil }
        return lane
    }

    func laneIsFromSensor(line: String) -> Bool {
        guard let s = Self.sensorNumber(in: line) else { return false }
        let lane = allOnFinish ? s : s - 1
        return lanes.contains { $0.id == lane }
    }

    /// Записать результат дорожке (после того как он сохранён в протокол).
    func record(_ result: RaceResult, lane: Int) {
        guard let i = lanes.firstIndex(where: { $0.id == lane }) else { return }
        lanes[i].resultID = result.id
        lanes[i].seconds = TimeParser.seconds(from: result.text)
        lanes[i].text = result.text
    }

    /// Дорожка этого номера, если финиша на ней в этом заезде ещё нет.
    func waitingLane(bib: Int) -> Int? {
        lanes.first { $0.bib == bib && $0.resultID == nil }?.id
    }

    /// Финиш отметил DNF спортсмену с номером `bib`: его дорожка получает DNF и больше не «ждёт финиша».
    /// Иначе следующий финиш без номера датчика лёг бы на эту (первую свободную) дорожку — с чужим номером.
    /// Возвращает дорожку, если она была.
    @discardableResult
    func recordDNF(_ result: RaceResult, bib: Int) -> Int? {
        guard let lane = waitingLane(bib: bib) else { return nil }
        record(result, lane: lane)
        return lane
    }

    /// Результат дорожки изменили (DNF / DSQ с финиша) — обновить то, что показано на дорожке.
    func refresh(_ result: RaceResult) {
        guard let i = lanes.firstIndex(where: { $0.resultID == result.id }) else { return }
        lanes[i].seconds = TimeParser.seconds(from: result.text)
        lanes[i].text = result.text
    }

    /// Перенести результат на другую дорожку (если дорожка определилась неверно).
    /// Результаты дорожек меняются местами; возвращает (id результата, номер, дорожка) для протокола.
    func move(fromLane a: Int, toLane b: Int) -> [(id: UUID, bib: Int, lane: Int)] {
        guard a != b, let i = lanes.firstIndex(where: { $0.id == a }),
              let j = lanes.firstIndex(where: { $0.id == b }) else { return [] }
        let ri = (lanes[i].resultID, lanes[i].seconds, lanes[i].text)
        lanes[i].resultID = lanes[j].resultID; lanes[i].seconds = lanes[j].seconds; lanes[i].text = lanes[j].text
        lanes[j].resultID = ri.0; lanes[j].seconds = ri.1; lanes[j].text = ri.2
        var out: [(id: UUID, bib: Int, lane: Int)] = []
        if let id = lanes[i].resultID { out.append((id, lanes[i].bib, lanes[i].id)) }
        if let id = lanes[j].resultID { out.append((id, lanes[j].bib, lanes[j].id)) }
        return out
    }

    /// «дорожка 1 быстрее на 0,32», когда время есть хотя бы у двух дорожек.
    func cardGapLine(of source: [Lane]? = nil) -> String? {
        HeatGap.cardLine(clocks(source ?? lanes))
    }

    /// В протокол: оба времени и разница. Пока времени одно — пометку снимаем.
    func writeProtocol(_ source: [Lane], into results: ResultsStore) {
        let line = HeatGap.protocolLine(clocks(source))
        results.setHeatNotes(source.compactMap { lane in lane.resultID.map { ($0, line) } })
    }

    private func clocks(_ source: [Lane]) -> [LaneClock] {
        source.compactMap { lane in
            lane.seconds.map { LaneClock(lane: lane.id, name: name(lane.id), seconds: $0) }
        }
    }

    /// Место в заезде (1 — лучший) и отставание от лучшего.
    func place(lane: Int) -> (place: Int, gap: Double)? {
        let times = lanes.compactMap(\.seconds).sorted()
        guard let t = lanes.first(where: { $0.id == lane })?.seconds, let best = times.first,
              let idx = times.firstIndex(of: t) else { return nil }
        return (idx + 1, t - best)
    }
}

/// Карточка дорожек на вкладке «Тренировка» в режиме «Параллельный старт».
struct ParallelLanesCard: View {
    @EnvironmentObject var heat: ParallelHeat
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var roster: RosterStore
    @State private var editLane: Int?
    @State private var bibText = ""
    @State private var moveLane: Int?

    var body: some View {
        Card {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    SectionLabel("Дорожки · заезд \(heat.heat)", color: Theme.accent)
                    Spacer()
                    Stepper("\(heat.laneCount)", value: $heat.laneCount, in: 1...heat.maxLanes)
                        .fixedSize()
                        .font(.subheadline.weight(.semibold))
                }
                Picker("Дорожки", selection: $heat.style) {
                    ForEach(ParallelHeat.LaneStyle.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                ForEach(heat.lanes) { lane in laneRow(lane) }
                if let gap = heat.cardGapLine() {
                    Text(gap)
                        .font(.headline.monospacedDigit())
                        .foregroundStyle(Theme.accent)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                Toggle("Все датчики на финише", isOn: $heat.allOnFinish)
                    .font(.footnote)
                HStack(spacing: 10) {
                    Button {
                        heat.nextHeat()
                    } label: {
                        Label("Следующий заезд", systemImage: "forward.fill")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    Button {
                        heat.clearResults()
                    } label: {
                        Label("Очистить", systemImage: "eraser")
                    }
                    .buttonStyle(.bordered)
                }
                .font(.subheadline.weight(.semibold))
                Text("Номер — касанием. Результат пришёл не на ту дорожку — коснитесь времени и выберите дорожку. Цветами — до 4 дорожек. Цвет дорожки меняется касанием по кружку; если цвет занят другой дорожкой, они меняются цветами. «Старт готов» начинает новый заезд с теми же номерами, «Следующий заезд» — со следующими. Финиш, стартовавший до «Старт готов» (строка опоздала), уходит прошлому заезду с пометкой.")
                    .font(.caption2)
                    .foregroundStyle(Theme.secondary)
            }
        }
        .alert("Номер: \(heat.name(editLane ?? 0))", isPresented: Binding(get: { editLane != nil }, set: { if !$0 { editLane = nil } })) {
            TextField("Номер", text: $bibText).keyboardType(.numberPad)
            Button("Готово") {
                if let l = editLane, let n = Int(bibText), (1...998).contains(n), let id = heat.setBib(n, lane: l) {
                    results.setAthlete(min(999, max(0, n)), for: id)
                }
                editLane = nil
            }
            Button("Отмена", role: .cancel) { editLane = nil }
        }
        .confirmationDialog("Перенести результат: \(heat.name(moveLane ?? 0))", isPresented: Binding(get: { moveLane != nil }, set: { if !$0 { moveLane = nil } }), titleVisibility: .visible) {
            ForEach(heat.lanes.filter { $0.id != moveLane }) { l in
                let title: String = heat.name(l.id) + " · " + BibLabel.full(l.bib, roster.name(l.bib))
                Button(title) {
                    if let from = moveLane {
                        for m in heat.move(fromLane: from, toLane: l.id) {
                            results.setAthlete(m.bib, for: m.id)
                            results.setLane(m.lane, name: heat.name(m.lane), for: m.id)
                        }
                        heat.writeProtocol(heat.lanes, into: results)
                    }
                    moveLane = nil
                }
            }
            Button("Отмена", role: .cancel) { moveLane = nil }
        }
    }

    private func laneRow(_ lane: ParallelHeat.Lane) -> some View {
        HStack(spacing: 12) {
            if heat.style == .color {
                Menu {
                    ForEach(0..<4, id: \.self) { c in
                        Button {
                            heat.setColor(c, lane: lane.id)
                        } label: {
                            Label(ParallelHeat.colorNames[c],
                                  systemImage: heat.colorIndex(lane.id) == c ? "checkmark.circle.fill" : "circle.fill")
                        }
                    }
                } label: {
                    VStack(spacing: 3) {
                        Circle().fill(heat.color(lane.id)).frame(width: 30, height: 30)
                            .overlay(Circle().stroke(Color.white.opacity(0.6), lineWidth: 1.5))
                        Text(heat.name(lane.id)).font(.caption2.weight(.semibold)).foregroundStyle(heat.color(lane.id))
                    }
                    .frame(width: 60)
                }
            } else {
                Text("\(lane.id)")
                    .font(.headline.monospacedDigit())
                    .frame(width: 32, height: 32)
                    .background(Circle().fill(Theme.cardHighlight))
                    .foregroundStyle(Theme.accent)
            }
            Button {
                bibText = String(lane.bib)
                editLane = lane.id
            } label: {
                VStack(alignment: .leading, spacing: 1) {
                    Text(String(format: "№ %03d", lane.bib))
                        .font(Theme.digits(24))
                        .foregroundStyle(Theme.text)
                    if let n = roster.name(lane.bib) {
                        Text(n).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                    }
                }
            }
            .buttonStyle(.plain)
            Spacer()
            if let t = lane.seconds {
                Button { moveLane = lane.id } label: {
                    VStack(alignment: .trailing, spacing: 2) {
                        Text(TimeParser.format(t))
                            .font(Theme.digits(22))
                            .foregroundStyle(heat.place(lane: lane.id)?.place == 1 ? Theme.best : Theme.text)
                        if let p = heat.place(lane: lane.id) {
                            Text(p.place == 1 ? "1-й" : "\(p.place)-й · +" + String(format: "%.2f", p.gap))
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(Theme.secondary)
                        }
                    }
                }
                .buttonStyle(.plain)
            } else if let text = lane.text {
                Text(text).font(.subheadline).foregroundStyle(Theme.secondary)
            } else {
                Text("ждём финиш").font(.footnote).foregroundStyle(Theme.secondary)
            }
        }
    }
}
