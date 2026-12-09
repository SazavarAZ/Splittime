import SwiftUI

// MARK: - Цель на заезд и лучшее за тренировку

/// Цель спортсмена на заезд (время, с) — на тренировку (09.12.2026): вечером на другом склоне утренняя цель
/// ничего не значит, поэтому с новой тренировкой цель сбрасывается. Тренировка не идёт (ещё не начали, уже
/// закончили, или её не закончили вчера) — цель на день; при «Новая тренировка» цели дня переходят в неё.
/// Так цель, заданная заранее, не пропадает на старте, а после «Закончить» не всплывает старая.
/// `on:` — явно на день (для проверок и старых записей).
enum AthleteGoals {
    static let keyPrefix = "athlete.goals."

    static func key(for day: Date) -> String {
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"; f.locale = Locale(identifier: "en_US_POSIX")
        return keyPrefix + f.string(from: day)
    }
    static func trainingKey(_ start: Date) -> String {
        keyPrefix + "training." + String(Int(start.timeIntervalSince1970))
    }
    /// Ключ целей: идущая тренировка, начатая сегодня, — по её началу, иначе — сегодняшний день.
    static func currentKey(now: Date = Date(), _ d: UserDefaults = .standard) -> String {
        if let start = d.object(forKey: ResultsStore.trainingKey) as? Date, start != .distantPast,
           d.object(forKey: ResultsStore.trainingEndKey) == nil, Calendar.current.isDate(start, inSameDayAs: now) {
            return trainingKey(start)
        }
        return key(for: now)
    }
    /// Новая тренировка: цели, заданные сегодня на день, переходят в неё (и на день больше не числятся).
    static func adoptDayGoals(intoTrainingAt start: Date, _ d: UserDefaults = .standard) {
        let dayKey = key(for: start)
        guard let raw = d.dictionary(forKey: dayKey) as? [String: Double], !raw.isEmpty else { return }
        let tk = trainingKey(start)
        var merged = (d.dictionary(forKey: tk) as? [String: Double]) ?? [:]
        for (k, v) in raw where merged[k] == nil { merged[k] = v }
        d.set(merged, forKey: tk)
        d.removeObject(forKey: dayKey)
    }
    private static func storeKey(_ day: Date?, _ d: UserDefaults) -> String { day.map(key(for:)) ?? currentKey(d) }

    static func all(on day: Date? = nil, _ d: UserDefaults = .standard) -> [Int: Double] {
        guard let raw = d.dictionary(forKey: storeKey(day, d)) as? [String: Double] else { return [:] }
        return Dictionary(uniqueKeysWithValues: raw.compactMap { k, v in Int(k).map { ($0, v) } })
    }
    static func goal(_ bib: Int, on day: Date? = nil, _ d: UserDefaults = .standard) -> Double? { all(on: day, d)[bib] }
    static func set(_ bib: Int, _ seconds: Double?, on day: Date? = nil, _ d: UserDefaults = .standard) {
        let k = storeKey(day, d)
        var raw = (d.dictionary(forKey: k) as? [String: Double]) ?? [:]
        raw[String(bib)] = seconds.flatMap { $0 > 0 ? $0 : nil }
        d.set(raw, forKey: k)
        AthletePrefsSignal.shared.bump()
    }
}

/// Цель или ориентир спортсмена изменились: экраны, которые их показывают (карточка спортсмена, список,
/// стартовый блок), перерисовываются. Сами значения лежат в UserDefaults, за которыми SwiftUI не следит, —
/// раньше новый ориентир в карточке не показывался, пока её не открыть заново (09.12.2026).
final class AthletePrefsSignal: ObservableObject {
    static let shared = AthletePrefsSignal()
    @Published private(set) var version = 0
    func bump() {
        if Thread.isMainThread { version += 1 } else { DispatchQueue.main.async { self.version += 1 } }
    }
}

/// С кем сравнивать спортсмена по сезону: тренер выбирает сам (ровесник или чуть старше), а не лидер дня —
/// иначе 2014 год сравнивался бы с 2011-м. Пусто — ровесник: тот, кто чаще ездил в тех же тренировках.
enum AthleteBenchmark {
    static let key = "athlete.benchmark"

    static func all(_ d: UserDefaults = .standard) -> [Int: Int] {
        guard let raw = d.dictionary(forKey: key) as? [String: Int] else { return [:] }
        return Dictionary(uniqueKeysWithValues: raw.compactMap { k, v in Int(k).map { ($0, v) } })
    }
    static func ref(_ bib: Int, _ d: UserDefaults = .standard) -> Int? { all(d)[bib] }
    static func set(_ bib: Int, _ ref: Int?, _ d: UserDefaults = .standard) {
        var raw = (d.dictionary(forKey: key) as? [String: Int]) ?? [:]
        raw[String(bib)] = (ref == bib) ? nil : ref
        d.set(raw, forKey: key)
        AthletePrefsSignal.shared.bump()
    }

    /// Отставание по общим дням: лучшая попытка спортсмена против лучшей попытки ориентира в тот же день, %.
    /// Только дни, где ездили оба: один день — одна трасса, поэтому сравнение честное. Минус — быстрее ориентира.
    static func gaps(mine: [String: Double], ref: [String: Double]) -> [(day: String, gap: Double)] {
        // Простыми шагами — длинную цепочку компилятор Swift проверяет слишком долго.
        var out: [(day: String, gap: Double)] = []
        for d in mine.keys.sorted() {
            guard let m = mine[d], let r = ref[d], r > 0 else { continue }
            let gap: Double = (m / r - 1) * 100
            out.append((day: d, gap: gap))
        }
        return out
    }

    /// Ровесник по умолчанию: тот же год рождения, больше всего общих дней, при равенстве — ближе по времени сегодня.
    static func peer(for bib: Int, year: Int?, candidates: [(bib: Int, year: Int?, days: Set<String>)], myDays: Set<String>) -> Int? {
        guard let year else { return nil }
        // Простыми шагами — цепочку filter/map/sorted с кортежами компилятор Swift проверял слишком долго.
        var best: Int? = nil
        var bestCommon = 0
        for c in candidates where c.bib != bib && c.year == year {
            let common: Int = c.days.intersection(myDays).count
            guard common > 0 else { continue }
            if common > bestCommon || (common == bestCommon && c.bib < (best ?? Int.max)) {
                best = c.bib
                bestCommon = common
            }
        }
        return best
    }
}

/// Чем заезд хорош: лучшее за эту тренировку и цель.
struct RunNote: Equatable {
    let text: String
    let good: Bool
}

enum RunComparison {
    /// Одна и та же тренировка: тот же режим, то же соревнование (или оба — не соревнование) и та же тренировка
    /// по её границам (`TrainingBounds`). Время с разных тренировок не сравниваем — даже в один день: утром один
    /// склон, вечером другой. Без записанных границ — как раньше, по дню.
    static func sameTraining(_ a: RaceResult, _ b: RaceResult, bounds: TrainingBounds = .none,
                             calendar: Calendar = .current) -> Bool {
        a.mode == b.mode && a.competition == b.competition && bounds.same(a.date, b.date, calendar: calendar)
    }

    /// Лучшее время спортсмена на этой же тренировке до заезда `r`. Демо сравнивается только с демо, настоящий —
    /// только с настоящими (09.12.2026: демо-финиш сравнивался с настоящим временем).
    static func bestToday(before r: RaceResult, in all: [RaceResult], bounds: TrainingBounds = .none) -> Double? {
        guard let bib = r.athlete else { return nil }
        var best: Double? = nil
        for x in all where x.athlete == bib && x.id != r.id && x.isDemo == r.isDemo {
            guard x.date < r.date, sameTraining(x, r, bounds: bounds), let s = x.seconds else { continue }
            best = Swift.min(best ?? s, s)
        }
        return best
    }

    static func notes(for r: RaceResult, all: [RaceResult], goal: Double?, bounds: TrainingBounds = .none) -> [RunNote] {
        guard let t = r.seconds else { return [] }
        var out: [RunNote] = []
        if let pb = bestToday(before: r, in: all, bounds: bounds) {
            if t < pb - 0.0005 {
                out.append(RunNote(text: "Лучшая попытка тренировки: −" + TimeParser.format(pb - t), good: true))
            } else {
                out.append(RunNote(text: TimeParser.formatGap(t - pb) + " к лучшей в тренировке " + TimeParser.format(pb), good: false))
            }
        }
        if let g = goal {
            out.append(t <= g + 0.0005 ? RunNote(text: "Цель " + TimeParser.format(g) + " выполнена", good: true)
                                       : RunNote(text: "+" + TimeParser.format(t - g) + " до цели " + TimeParser.format(g), good: false))
        }
        return out
    }
}

/// Окно «Цель на заезд»: время в виде 1:01.50 или 61.5; пусто — убрать цель.
struct GoalEditor: View {
    let bib: Int
    let name: String
    /// Состав для выбора ориентира (ровесники — сверху).
    var others: [Athlete] = []
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var ref = 0
    @State private var loaded = false

    /// Сначала ровесники, потом на год старше и младше и так далее.
    private var sortedOthers: [Athlete] {
        let me = others.first { $0.bib == bib }?.birthYear ?? 0
        return others.filter { $0.bib != bib }.sorted {
            let a = abs($0.birthYear - me), b = abs($1.birthYear - me)
            return a != b ? a < b : $0.bib < $1.bib
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Например 1:01.50", text: $text)
                        .keyboardType(.numbersAndPunctuation)
                        .font(Theme.digits(28))
                } header: {
                    Text("№ \(bib) \(name)")
                } footer: {
                    Text("Цель — на эту тренировку: с новой тренировкой сбросится сама; заданная до начала тренировки перейдёт в неё. На финише рядом со временем: «цель выполнена» или сколько не хватило, и разница с лучшей попыткой этой тренировки. Пусто — без цели.")
                }
                if !others.isEmpty {
                    Section {
                        Picker("Сравнивать с", selection: $ref) {
                            Text("Ровесник (выберет приложение)").tag(0)
                            ForEach(sortedOthers) { a in
                                Text("\(String(format: "%03d", a.bib)) \(a.name) · \(String(a.birthYear))").tag(a.bib)
                            }
                        }
                    } header: {
                        Text("Ориентир по сезону")
                    } footer: {
                        Text("Ориентир сохраняется сразу, как только выбран. Прогресс считается не по секундам (трассы разные), а по отставанию от ориентира в тех же тренировках, в процентах. Выберите ровесника или чуть старше — сравнивать 2014 год с 2011-м нечестно. Родители на своей странице могут выбрать другого.")
                    }
                    // Выбор из списка выглядит как готовое действие, и раньше его теряли, закрыв окно смахиванием или
                    // «Отменой» вместо «Сохранить»: в карточке оставался прежний ориентир (09.12.2026).
                    .onChange(of: ref) { new in
                        if loaded { AthleteBenchmark.set(bib, new == 0 ? nil : new) }
                    }
                }
            }
            .navigationTitle("Цель и ориентир")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Сохранить") {
                        let t = text.trimmingCharacters(in: .whitespaces)
                        AthleteGoals.set(bib, t.isEmpty ? nil : GoalEditor.parse(t))
                        AthleteBenchmark.set(bib, ref == 0 ? nil : ref)
                        dismiss()
                    }
                }
            }
            .onAppear {
                text = AthleteGoals.goal(bib).map(TimeParser.format) ?? ""
                ref = AthleteBenchmark.ref(bib) ?? 0
                DispatchQueue.main.async { loaded = true }
            }
        }
        .presentationDetents([.medium, .large])
        // Цель набрана, но не сохранена — смахиванием окно не закрыть, только «Сохранить» или «Отмена».
        .interactiveDismissDisabled(loaded && text.trimmingCharacters(in: .whitespaces) != (AthleteGoals.goal(bib).map(TimeParser.format) ?? ""))
    }

    /// «1:01.50», «61.5», «61,5» → секунды.
    static func parse(_ s: String) -> Double? {
        let t = s.replacingOccurrences(of: ",", with: ".")
        let parts = t.split(separator: ":")
        if parts.count == 2, let m = Double(parts[0]), let sec = Double(parts[1]), sec < 60 { return m * 60 + sec }
        if parts.count == 1, let sec = Double(parts[0]) { return sec }
        return nil
    }
}

/// Крупное табло последнего результата выбранной гонки.
struct LastResultCard: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var results: ResultsStore
    /// Цель поменяли после финиша — подпись «цель выполнена / до цели» обновляется сразу.
    @ObservedObject private var prefs = AthletePrefsSignal.shared
    let mode: String
    @AppStorage(SettingKey.metric) private var metric = ResultMetric.time
    @AppStorage(SettingKey.distance) private var distance = 30.0
    @State private var showBoard = false

    var body: some View {
        let items = results.items(for: mode)
        let stats = ResultStats(items)
        let last = items.first
        Card(padding: 20) {
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    SectionLabel("Последний результат", color: Theme.accent)
                        .lineLimit(1)
                        .layoutPriority(1)
                    Spacer(minLength: 4)
                    if let last, stats.isBest(last) { SectionLabel("Лучший", color: Theme.best).lineLimit(1) }
                    Button { showBoard = true } label: {
                        Label("Табло", systemImage: "rectangle.inset.filled")
                            .font(.caption.weight(.bold))
                            .lineLimit(1)
                            .fixedSize()
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                    .accessibilityLabel("Табло на весь экран")
                }
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(last?.display(metric, distance: distance) ?? "--.---")
                        .font(Theme.digits(64))
                        .foregroundStyle(last.map { stats.isBest($0) ? Theme.best : Theme.text } ?? Theme.secondary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.4)
                    if metric == .speed, last?.seconds != nil {
                        Text("км/ч").font(.headline).foregroundStyle(Theme.secondary)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .center)
                HStack {
                    Text(last?.athleteLabel ?? "Ждём результат")
                        .font(.headline)
                        .foregroundStyle(Theme.text)
                        .lineLimit(1)
                    Spacer()
                    if let last, let gap = stats.gap(last), gap > 0.0005 {
                        Text(TimeParser.formatGap(gap) + " к лучшему")
                            .font(.subheadline.weight(.semibold).monospacedDigit())
                            .foregroundStyle(Theme.worst)
                    }
                }
                // Цель и лучшее за эту тренировку — крупно, сразу под временем.
                if let last {
                    let notes = RunComparison.notes(for: last, all: results.items,
                                                    goal: last.athlete.flatMap { AthleteGoals.goal($0) },
                                                    bounds: results.bounds)
                    if !notes.isEmpty {
                        HStack(spacing: 8) {
                            ForEach(notes, id: \.text) { n in
                                Text(n.text)
                                    .font(.subheadline.weight(.bold).monospacedDigit())
                                    .padding(.horizontal, 10).padding(.vertical, 5)
                                    .background(Capsule().fill((n.good ? Theme.best : Theme.secondary).opacity(0.18)))
                                    .foregroundStyle(n.good ? Theme.best : Theme.text)
                                    .lineLimit(1).minimumScaleFactor(0.7)
                            }
                        }
                    }
                }
                if let info = last?.info {
                    Text(info.details).font(.caption).foregroundStyle(Theme.secondary)
                }
                if !ble.lastReceived.isEmpty, ble.lastReceived != last?.text {
                    Text("Датчик: \(ble.lastReceived)")
                        .font(.caption.monospaced())
                        .foregroundStyle(Theme.secondary)
                        .lineLimit(1)
                }
            }
        }
        .fullScreenCover(isPresented: $showBoard) { FullScreenBoard(mode: mode) }
    }
}

/// Табло результатов гонки: несколько строк, переключатели и переход к протоколу.
struct ResultsBoardCard: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var hub: HubController
    let mode: String
    var limit = 6
    /// Роль «Я смотрю»: табло без кнопки удаления результатов.
    var readOnly = false
    @AppStorage(SettingKey.metric) private var metric = ResultMetric.time
    @AppStorage(SettingKey.distance) private var distance = 30.0
    @AppStorage(SettingKey.order) private var order = ResultOrder.ranking
    @State private var showBoard = false
    @State private var confirmDelete = false

    var body: some View {
        let items = results.items(for: mode)
        let stats = ResultStats(items)
        let ordered = order.apply(items)
        Card {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    SectionLabel("Результаты · \(items.count)")
                    Spacer()
                    if !readOnly {
                        Button { confirmDelete = true } label: { Image(systemName: "trash") }
                            .tint(Theme.worst)
                            .disabled(results.boardDeletion(mode: mode).isEmpty)
                            .accessibilityLabel("Удалить результаты текущей тренировки")
                            .padding(.trailing, 10)
                    }
                    Button { showBoard = true } label: {
                        Image(systemName: "arrow.up.left.and.arrow.down.right")
                    }
                    .accessibilityLabel("Табло на весь экран")
                }
                HStack(spacing: 8) {
                    Picker("Порядок", selection: $order) {
                        ForEach(ResultOrder.allCases) { Text($0.title).tag($0) }
                    }
                    Picker("Показывать", selection: $metric) {
                        ForEach(ResultMetric.allCases) { Text($0.title).tag($0) }
                    }
                }
                .pickerStyle(.segmented)

                if items.isEmpty {
                    if results.isTrainingActive || CompetitionStore.shared.active != nil {
                        Text("Ждём первый финиш: лучший — зелёным, худший — красным, справа — отставание.")
                            .font(.footnote).foregroundStyle(Theme.secondary).padding(.vertical, 6)
                    } else {
                        EmptyAction(text: "Результатов пока нет.", button: "Начать тренировку", systemImage: "plus.circle.fill") {
                            hub.goTraining()
                        }
                    }
                }
                ForEach(Array(ordered.prefix(limit).enumerated()), id: \.element.id) { i, r in
                    ResultRow(result: r, rank: i + 1, stats: stats, metric: metric, distance: distance)
                    if i < min(limit, ordered.count) - 1 {
                        Divider().overlay(Theme.text.opacity(0.08))
                    }
                }
                NavigationLink {
                    ResultsView(mode: mode)
                } label: {
                    HStack {
                        Text("Весь протокол")
                        Spacer()
                        Image(systemName: "chevron.right")
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Theme.accent)
                    .padding(.top, 4)
                }
            }
        }
        .fullScreenCover(isPresented: $showBoard) { FullScreenBoard(mode: mode) }
        .confirmationDialog("Удалить результаты текущей тренировки?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Удалить \(results.boardDeletion(mode: mode).count) — насовсем", role: .destructive) {
                results.removeBoardItems(mode: mode)
            }
        } message: {
            Text((results.trainingStart == .distantPast ? "Тренировку не начинали — удалятся результаты за сегодня. " : "")
                 + "Они пропадут с табло и не останутся в «Статистике». Чтобы сохранить тренировку в истории, нажмите «Закончить тренировку».")
        }
    }
}

/// Круглая кнопка управления датчиком.
struct RoundAction: View {
    let title: String
    let code: String
    let systemImage: String
    let color: Color
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(systemName: systemImage)
                    .font(.system(size: 22, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 62, height: 62)
                    .background(Circle().fill(color.gradient))
                Text(title).font(.caption.weight(.semibold)).foregroundStyle(Theme.text)
                Text(code).font(.caption2.monospaced()).foregroundStyle(Theme.secondary)
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
    }
}

/// Большая кнопка на всю ширину.
struct BigButton: View {
    let title: String
    let subtitle: String
    let systemImage: String
    let color: Color
    /// «В перчатках» — выше и крупнее.
    var large = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: systemImage)
                    .font(large ? .largeTitle.weight(.bold) : .title2.weight(.bold))
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(large ? .title.weight(.heavy) : .title3.weight(.heavy))
                    Text(subtitle).font(.caption.monospaced()).opacity(0.85)
                }
                Spacer(minLength: 0)
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 18)
            .frame(maxWidth: .infinity, minHeight: large ? 96 : 70)
            .background(RoundedRectangle(cornerRadius: UI.radius, style: .continuous).fill(color.gradient))
        }
        .buttonStyle(.plain)
    }
}

/// Номер спортсмена со степпером и отправкой #n.
struct AthleteCard: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var roster: RosterStore
    @AppStorage(SettingKey.athlete) private var athlete = 1

    var body: some View {
        Card {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    SectionLabel("Спортсмен")
                    Text(String(format: "№ %03d", athlete))
                        .font(Theme.digits(32))
                        .foregroundStyle(Theme.text)
                    if let n = roster.name(athlete) {
                        Text(n).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.secondary).lineLimit(1)
                    }
                }
                Spacer()
                Stepper("", value: $athlete, in: 0...999).labelsHidden()
                Button {
                    ble.send(Cmd.athlete(athlete))
                } label: {
                    Text(Cmd.athlete(athlete)).font(.body.monospaced().weight(.semibold))
                }
                .buttonStyle(.borderedProminent)
                // Пульт ведёт старты — номер с телефона подменил бы номер, взведённый пультом (07.12.2026).
                .disabled(!ble.canSendToSensor || ble.pultHoldsSensor)
            }
        }
    }
}

/// Плашка демо-режима: предложить демо, если датчика нет, и показать, что демо включено.
struct DemoBanner: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var hub: HubController

    var body: some View {
        if ble.demoMode {
            HStack(spacing: 10) {
                Image(systemName: "play.circle.fill").font(.title3)
                VStack(alignment: .leading, spacing: 2) {
                    Text("ДЕМО-РЕЖИМ").font(.caption.weight(.heavy)).tracking(1.5)
                    Text("Датчик не нужен: старт и финиш имитируются, время — как на настоящей трассе.")
                        .font(.caption2)
                }
                Spacer()
                Button("Выключить") { ble.demoMode = false }
                    .font(.caption.weight(.bold))
                    .buttonStyle(.bordered)
                    .tint(.white)
            }
            .foregroundStyle(.white)
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Theme.accent.gradient))
        } else if !ble.canSendToSensor {
            HStack(spacing: 10) {
                Image(systemName: "antenna.radiowaves.left.and.right").font(.title3).foregroundStyle(Theme.accent)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Датчик не подключён").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                    Text((ble.sensorUnavailableReason ?? "Подключите его в меню «?» → «Датчик».") + " Или попробуйте приложение в демо-режиме.")
                        .font(.caption2).foregroundStyle(Theme.secondary)
                }
                Spacer()
                VStack(spacing: 6) {
                    Button("Подключить") { hub.open(.sensor) }
                        .font(.subheadline.weight(.bold))
                        .buttonStyle(.borderedProminent)
                    Button("Демо") { ble.demoMode = true }
                        .font(.caption.weight(.bold))
                        .buttonStyle(.bordered)
                }
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Theme.card))
        }
    }
}
