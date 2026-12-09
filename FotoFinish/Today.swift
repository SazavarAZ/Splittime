import SwiftUI

/// Что сегодня: тренировка или соревнование.
enum TodayKind: String, CaseIterable, Identifiable {
    case training, competition
    var id: String { rawValue }
    var title: String { self == .training ? "Тренировка" : "Соревнование" }
}

/// Вкладка «Сегодня»: сверху выбор «Тренировка / Соревнование», ниже — все настройки под выбранное.
struct TodayView: View {
    /// Открыто окном (из «Ещё» или с «Тренировки»): слева «Закрыть» вместо «?».
    var asSheet = false
    @EnvironmentObject var hub: HubController
    @AppStorage(SettingKey.todayKind) private var kindRaw = TodayKind.training.rawValue
    @ObservedObject private var competitions = CompetitionStore.shared

    private var kind: TodayKind {
        competitions.active != nil ? .competition : (TodayKind(rawValue: kindRaw) ?? .training)
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Сегодня", selection: Binding(get: { kind.rawValue }, set: { kindRaw = $0 })) {
                    ForEach(TodayKind.allCases) { Text($0.title).tag($0.rawValue) }
                }
                .pickerStyle(.segmented)
                .disabled(competitions.active != nil)
                .padding(.horizontal)
                .padding(.vertical, 10)
                if competitions.active != nil {
                    Text("Идёт соревнование — тренировку можно начать, когда оно закончится.")
                        .font(.caption).foregroundStyle(Theme.secondary)
                        .padding(.horizontal).padding(.bottom, 6)
                }
                switch kind {
                case .training: TrainingSettingsView()
                case .competition:
                    if competitions.active != nil {
                        ScrollView {
                            VStack(spacing: 12) {
                                CompetitionCard()
                                RosterChip()
                                NavigationLink {
                                    CourseVideosView()
                                } label: {
                                    Label("Видео трассы", systemImage: "video.fill")
                                        .frame(maxWidth: .infinity)
                                }
                                .buttonStyle(.bordered)
                                NavigationLink {
                                    CoachSessionView()
                                } label: {
                                    Label("Общая сессия для тренеров", systemImage: "person.2.wave.2.fill")
                                        .frame(maxWidth: .infinity)
                                }
                                .buttonStyle(.bordered)
                            }
                            .padding()
                        }
                    } else {
                        CompetitionSetupView(embedded: true)
                    }
                }
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Тренировка и соревнование")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    if asSheet { Button("Закрыть") { hub.todayOpen = false } } else { GuidesButton() }
                }
                ToolbarItem(placement: .navigationBarTrailing) { StatusBadge() }
            }
        }
    }
}

/// Куда ведут плитки и строки окна «Тренировка и соревнование».
enum TodayDest: Hashable { case roster, mode, pult, video, parents, coaches }

/// «Сегодня» для тренировки: сверху состояние и одна главная кнопка, ниже — три строки подготовки
/// (спортсмены, режим, условия) и плитки инструментов. Подробности и пояснения — внутри разделов.
struct TrainingSettingsView: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var hub: HubController
    @AppStorage(SettingKey.raceVariant) private var variantRaw = RaceVariant.ski.rawValue
    @AppStorage(SettingKey.voice) private var voice = false
    @State private var showConditions = false
    /// Плитка, открытая кнопкой (ссылки внутри строки списка рисуют лишнюю стрелку).
    @State private var tile: TodayDest?
    @AppStorage(SessionRole.storageKey) private var roleRaw = SessionRole.start.rawValue
    /// Роль «Я смотрю»: только просмотр.
    private var watching: Bool { roleRaw == SessionRole.watch.rawValue }

    private var variant: RaceVariant { RaceVariant(rawValue: variantRaw) ?? .ski }

    var body: some View {
        Form {
            Section {
                VStack(alignment: .leading, spacing: 4) {
                    Text(status).font(.title3.weight(.semibold)).foregroundStyle(Theme.text)
                    if results.trainingStart != .distantPast {
                        Text(resultsCount).font(.subheadline).foregroundStyle(Theme.secondary)
                    }
                }
                .padding(.vertical, 2)
                if results.isTrainingActive && watching {
                    // «Я смотрю» — только просмотр: закончить тренировку с этого телефона нельзя.
                    Label("Роль «Я смотрю»: закончить можно с телефона на старте.", systemImage: "eye")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                } else if results.isTrainingActive && ble.isBridgeObserver {
                    // Наблюдатель на мосту: заканчивает ведущий телефон (09.12.2026).
                    Label("Наблюдатель на мосту: закончит ведущий телефон.", systemImage: "antenna.radiowaves.left.and.right")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                } else if results.isTrainingActive {
                    HoldButton(title: "Закончить тренировку", systemImage: "stop.circle.fill") {
                        // Заканчивает вкладка «Тренировка»: там же откроется итог тренировки.
                        hub.goTraining()
                        hub.endTrainingRequested = true
                    }
                    .listRowInsets(EdgeInsets(top: 6, leading: 12, bottom: 6, trailing: 12))
                } else {
                    // Начинается тренировка в одном месте — на «Тренировке» (там роль, список и режим).
                    Button { hub.goTraining() } label: {
                        Label("Начать тренировку", systemImage: "play.circle.fill")
                            .font(.headline)
                            .frame(maxWidth: .infinity, minHeight: 44)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(Theme.accent)
                    .listRowInsets(EdgeInsets(top: 6, leading: 12, bottom: 6, trailing: 12))
                }
            }

            Section {
                NavigationLink(value: TodayDest.roster) {
                    row("Спортсмены", rosterValue, icon: "person.3.fill")
                }
                NavigationLink(value: TodayDest.mode) {
                    row("Режим", variant.title, icon: variant.icon)
                }
                Button { showConditions = true } label: {
                    row("Условия", conditionsValue, icon: "cloud.sun.fill", chevron: true)
                }
                .buttonStyle(.plain)
                .disabled(watching)
            } header: {
                Text("Подготовка")
            }

            Section {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                    Button { voice.toggle() } label: {
                        TodayTile(title: "Голос", value: voice ? "включён" : "выключен",
                                  icon: voice ? "speaker.wave.2.fill" : "speaker.slash.fill", on: voice)
                    }
                    if ble.pultInUse {
                        Button { tile = .pult } label: {
                            TodayTile(title: "Пульт", value: ble.pult.online ? "на связи" : "нет связи",
                                      icon: "keyboard", on: ble.pult.online)
                        }
                    }
                    Button { tile = .video } label: {
                        TodayTile(title: "Видео", value: "трассы", icon: "video.fill")
                    }
                    Button { tile = .parents } label: {
                        TodayTile(title: "Родителям", value: "результаты", icon: "qrcode")
                    }
                    Button { tile = .coaches } label: {
                        TodayTile(title: "Тренерам", value: "общая сессия", icon: "person.2.wave.2.fill")
                    }
                }
                .buttonStyle(.plain)
                .listRowInsets(EdgeInsets(top: 8, leading: 8, bottom: 8, trailing: 8))
                .listRowBackground(Color.clear)
            } header: {
                Text("Инструменты")
            }
        }
        .scrollContentBackground(.hidden)
        .navigationDestination(for: TodayDest.self) { destination($0) }
        .navigationDestination(isPresented: Binding(get: { tile != nil }, set: { if !$0 { tile = nil } })) {
            if let tile { destination(tile) }
        }
        .sheet(isPresented: $showConditions) { ConditionsEditor(date: results.currentDay) }
    }

    @ViewBuilder
    private func destination(_ dest: TodayDest) -> some View {
            switch dest {
            case .roster:
                Form { RosterSettingsSection() }
                    .scrollContentBackground(.hidden)
                    .background(Theme.background.ignoresSafeArea())
                    .navigationTitle("Спортсмены")
            case .mode: RaceModesView(embedded: true)
            case .pult: PultView()
            case .video: CourseVideosView()
            case .parents: LiveResultsView()
            case .coaches: CoachSessionView()
            }
    }

    /// Строка «значок · название ……… значение».
    private func row(_ title: String, _ value: String, icon: String, chevron: Bool = false) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon).foregroundStyle(Theme.accent).frame(width: 26)
            Text(title).foregroundStyle(Theme.text)
            Spacer(minLength: 8)
            Text(value).foregroundStyle(Theme.secondary).lineLimit(1).truncationMode(.tail)
            if chevron {
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
            }
        }
        .frame(minHeight: 36)
        .contentShape(Rectangle())
    }

    private var rosterValue: String {
        switch roster.source {
        case .temporary:
            return "\(roster.temporary.athletes.count) из \(roster.master.athletes.count)"
        case .saved:
            return roster.saved.first { $0.id == roster.selectedID }.map { "\($0.title) · \($0.athletes.count)" } ?? "не выбран"
        }
    }

    private var conditionsValue: String {
        let c = results.conditions(for: results.currentDay)
        guard !c.isEmpty else { return "добавить" }
        return [c.track, c.temperature, c.weather].map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }.prefix(2).joined(separator: ", ")
    }

    private var resultsCount: String {
        let n = results.currentItems.count
        let word = n % 10 == 1 && n % 100 != 11 ? "результат"
            : (2...4).contains(n % 10) && !(12...14).contains(n % 100) ? "результата" : "результатов"
        return "\(n) \(word)"
    }

    private var status: String {
        guard results.trainingStart != .distantPast else { return "Тренировка не начата" }
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "d MMMM, HH:mm"
        if let end = results.trainingEnd { return "Закончена · " + f.string(from: end) }
        return "Идёт с " + f.string(from: results.trainingStart)
    }
}

/// Плитка инструмента в окне «Тренировка и соревнование»: крупная, удобная в перчатках.
struct TodayTile: View {
    let title: String
    let value: String
    let icon: String
    var on: Bool? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Image(systemName: icon)
                .font(.title3)
                .foregroundStyle(on == false ? Theme.secondary : Theme.accent)
            Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1).minimumScaleFactor(0.8)
            Text(value).font(.caption).foregroundStyle(on == true ? Theme.best : Theme.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, minHeight: 72, alignment: .leading)
        .padding(10)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Theme.card))
        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

// MARK: - Сезон: сравнение с ориентиром (07.12.2026)

/// Прогресс по сезону без сравнения секунд разных дней: в каждый общий день (одна трасса, один режим) —
/// отставание лучшей попытки спортсмена от лучшей попытки ориентира, в процентах.
enum SeasonSeries {
    /// Лучшая попытка каждого спортсмена по дням и режимам: ключ «ГГГГ-ММ-ДД|режим». Демо не в счёт.
    /// `demo: true` — только демо-результаты (для знакомства с приложением, см. `days(for:real:demo:)`).
    /// С `bounds` — по тренировкам, а не по дням (09.12.2026): утренняя и вечерняя тренировки одного дня на разных
    /// склонах — разные «дни» сравнения; ключ «ГГГГ-ММ-ДД ЧЧ:ММ:СС|режим» (время начала тренировки).
    static func perDay(_ all: [RaceResult], demo: Bool = false, bounds: TrainingBounds? = nil,
                       calendar: Calendar = .current) -> [Int: [String: Double]] {
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"; f.locale = Locale(identifier: "en_US_POSIX")
        f.calendar = calendar; f.timeZone = calendar.timeZone
        var out: [Int: [String: Double]] = [:]
        for r in all where (r.demo == true) == demo {
            guard let b = r.athlete, let s = r.seconds else { continue }
            let k = (bounds.map { $0.seasonKey(r.date, calendar: calendar) } ?? f.string(from: calendar.startOfDay(for: r.date))) + "|" + r.mode
            let prev: Double = out[b]?[k] ?? Double.infinity
            out[b, default: [:]][k] = Swift.min(prev, s)
        }
        return out
    }

    /// Какие дни брать: настоящие; а пока в приложении нет ни одного настоящего результата — демо, чтобы в демо
    /// было видно, как работает сравнение (09.12.2026: в демо «Общих тренировок с ориентиром пока нет»). С первым
    /// настоящим результатом демо в прогресс не входит ни у кого — и у спортсмена, чей номер совпал с демо-номером.
    static func days(for bib: Int, real: [Int: [String: Double]], demo: [Int: [String: Double]]) -> (days: [Int: [String: Double]], isDemo: Bool) {
        if real.isEmpty, !(demo[bib] ?? [:]).isEmpty { return (demo, true) }
        return (real, false)
    }

    /// Ориентир (выбранный тренером или ровесник) и отставание по общим дням.
    static func compute(bib: Int, all: [RaceResult], years: [Int: Int], benchmark: Int?) -> (ref: Int?, gaps: [(day: String, gap: Double)]) {
        compute(bib: bib, days: perDay(all), years: years, benchmark: benchmark)
    }

    /// То же по уже собранным дням — для списка, чтобы не пересчитывать все результаты на каждой строке.
    static func compute(bib: Int, days: [Int: [String: Double]], years: [Int: Int], benchmark: Int?) -> (ref: Int?, gaps: [(day: String, gap: Double)]) {
        let mine = days[bib] ?? [:]
        var candidates: [(bib: Int, year: Int?, days: Set<String>)] = []
        for (b, d) in days { candidates.append((bib: b, year: years[b], days: Set(d.keys))) }
        let ref = benchmark ?? AthleteBenchmark.peer(for: bib, year: years[bib], candidates: candidates, myDays: Set(mine.keys))
        guard let ref else { return (nil, []) }
        return (ref, AthleteBenchmark.gaps(mine: mine, ref: days[ref] ?? [:]))
    }

    /// «12.11» из ключа «2026-11-12|ГС».
    static func dayLabel(_ key: String) -> String {
        let d = key.prefix(10).split(separator: "-")
        return d.count == 3 ? "\(d[2]).\(d[1])" : String(key.prefix(10))
    }
}

/// Маленький график отставания (ниже — ближе к ориентиру; пунктир — наравне).
struct GapSparkline: View {
    let values: [Double]
    var height: CGFloat = 60

    // Расчёт точек — отдельными функциями с явными типами: внутри body компилятор считал бы их слишком долго.
    private var low: Double { Swift.min(0, values.min() ?? 0) }
    private var high: Double { Swift.max(0, values.max() ?? 0) }

    private func yPos(_ v: Double, _ h: CGFloat) -> CGFloat {
        let mn = low, mx = high
        if mx == mn { return h / 2 }
        let part = CGFloat((v - mn) / (mx - mn))
        return 4 + part * (h - 8)
    }

    private func xPos(_ i: Int, _ w: CGFloat) -> CGFloat {
        if values.count < 2 { return w / 2 }
        return CGFloat(i) * w / CGFloat(values.count - 1)
    }

    private func zeroLine(_ size: CGSize) -> Path {
        var p = Path()
        let y0 = yPos(0, size.height)
        p.move(to: CGPoint(x: 0, y: y0))
        p.addLine(to: CGPoint(x: size.width, y: y0))
        return p
    }

    private func line(_ size: CGSize) -> Path {
        var p = Path()
        for (i, v) in values.enumerated() {
            let pt = CGPoint(x: xPos(i, size.width), y: yPos(v, size.height))
            if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) }
        }
        return p
    }

    var body: some View {
        GeometryReader { g in
            ZStack {
                zeroLine(g.size)
                    .stroke(Theme.secondary.opacity(0.6), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
                line(g.size)
                    .stroke(Theme.accent, style: StrokeStyle(lineWidth: 2.5, lineJoin: .round))
                ForEach(values.indices, id: \.self) { i in
                    Circle().fill(Theme.accent).frame(width: 6, height: 6)
                        .position(x: xPos(i, g.size.width), y: yPos(values[i], g.size.height))
                }
            }
        }
        .frame(height: height)
        .accessibilityLabel("Отставание от ориентира по тренировкам")
    }
}

/// Кружок с инициалами спортсмена (цвет — по номеру).
struct AthleteAvatar: View {
    let athlete: Athlete
    var size: CGFloat = 44
    private static let colors: [Color] = [.blue, .teal, .indigo, .purple, .pink, .brown, .cyan, .mint]
    var body: some View {
        Text(initials)
            .font(.system(size: size * 0.38, weight: .heavy))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(Circle().fill(Self.colors[abs(athlete.bib) % Self.colors.count]))
            .accessibilityHidden(true)
    }

    private var initials: String {
        var s = ""
        if let c = athlete.lastName.first { s.append(c) }
        if let c = athlete.firstName.first { s.append(c) }
        return s.isEmpty ? String(athlete.bib) : s.uppercased()
    }
}

/// Годы рождения: из списков и из карточек в результатах.
private func knownYears(_ roster: RosterStore, _ results: ResultsStore) -> [Int: Int] {
    var y: [Int: Int] = [:]
    for r in results.items { if let b = r.athlete, let v = r.info?.birthYear, v > 0 { y[b] = v } }
    for a in roster.master.athletes + roster.active.athletes where a.birthYear > 0 { y[a.bib] = a.birthYear }
    return y
}

/// Попытки «сегодня» для вкладки «Спортсмены» и карточки — у каждого спортсмена отдельно (09.12.2026):
/// его сегодняшние попытки текущей тренировки, а если в ней его финишей ещё нет — попытки той тренировки дня,
/// где он ехал последним (утром один склон, вечером другой — время разных тренировок не сравнивается).
/// Попытки вне тренировок (до начала, после «Закончить», демо) — отдельно, по промежуткам между тренировками.
/// Тренировку не начинали — только сегодняшние (раньше — вся история); идёт со вчера — только её сегодняшние.
/// В карточке — попытки одного вида гонки, без смешения демо с настоящими — как у последнего заезда спортсмена
/// со временем (если времени нет ни в одном — как у последнего). Место — среди всех, кто ехал в той же
/// тренировке (или промежутке) в том же виде, в том числе тех, у кого в карточке показана другая тренировка.
/// Тренировки до 09.12.2026 не записаны — их сегодняшние попытки вне текущей идут одним промежутком.
struct TodayAttempts {
    /// Тренировка или промежуток вне тренировок (общее правило `TrainingBounds`).
    typealias Source = TrainingBounds.Key
    struct Group: Hashable { let source: Source; let mode: String; let demo: Bool }
    /// Попытки спортсмена по времени.
    private(set) var attempts: [Int: [RaceResult]] = [:]
    private(set) var places: [Int: Int] = [:]

    init(items: [RaceResult], trainingStart: Date, trainingEnd: Date?,
         pastTrainings: [ResultsStore.TrainingSpan] = [], now: Date = Date(), calendar: Calendar = .current) {
        let dayStart = calendar.startOfDay(for: now)
        let dayEnd = calendar.date(byAdding: .day, value: 1, to: dayStart) ?? now.addingTimeInterval(86_400)
        let bounds = TrainingBounds(past: pastTrainings, currentStart: trainingStart, currentEnd: trainingEnd)
        let current: Source? = trainingStart == .distantPast ? nil : .training(trainingStart, day: dayStart)
        func source(_ d: Date) -> Source { bounds.key(d, calendar: calendar) }
        var bySource: [Source: [Int: [RaceResult]]] = [:]
        var groups: [Group: [Int: [RaceResult]]] = [:]
        for r in items where r.date >= dayStart && r.date < dayEnd {
            guard let bib = r.athlete else { continue }
            let src = source(r.date)
            bySource[src, default: [:]][bib, default: []].append(r)
            groups[Group(source: src, mode: r.mode, demo: r.demo == true), default: [:]][bib, default: []].append(r)
        }
        var shown: [Int: Group] = [:]
        // Какую часть дня показать: текущую тренировку, если в ней есть его время; иначе последнюю, где у него есть
        // время (одни DNF в текущей не прячут утреннее время); времени нет нигде — последнюю по дате.
        var lastBySource: [Int: (Int, Date, Source)] = [:]
        for (src, byBib) in bySource {
            for (bib, runs) in byBib {
                guard let d = runs.map(\.date).max() else { continue }
                let timed = runs.contains { $0.seconds != nil }
                let rank = timed ? (src == current ? 2 : 1) : 0
                if let p = lastBySource[bib], (p.0, p.1) >= (rank, d) { continue }
                lastBySource[bib] = (rank, d, src)
            }
        }
        for (bib, pick) in lastBySource {
            let mine = (bySource[pick.2]?[bib] ?? []).sorted { $0.date < $1.date }
            // Вид для карточки — по последнему заезду со временем: DNF в другом виде не прячет лыжное время.
            guard let last = mine.last(where: { $0.seconds != nil }) ?? mine.last else { continue }
            let g = Group(source: pick.2, mode: last.mode, demo: last.demo == true)
            shown[bib] = g
            attempts[bib] = (groups[g]?[bib] ?? []).sorted { $0.date < $1.date }
        }
        for (g, runs) in groups {
            let ranked = TrainingStats(runs.values.flatMap { $0 }).athletes.filter { TrainingStats.isRanked($0) }
            for (i, a) in ranked.enumerated() { if let b = a.athlete, shown[b] == g { places[b] = i + 1 } }
        }
    }

    init(_ results: ResultsStore, now: Date = Date(), calendar: Calendar = .current) {
        self.init(items: results.items, trainingStart: results.trainingStart, trainingEnd: results.trainingEnd,
                  pastTrainings: results.pastTrainings, now: now, calendar: calendar)
    }

    func best(_ bib: Int) -> Double? { attempts[bib]?.compactMap(\.seconds).min() }
}

/// Строка под именем: год · сегодня X · N место · цель.
private func athleteSubtitle(_ a: Athlete, best: Double?, place: Int?) -> String {
    var parts: [String] = []
    if a.birthYear > 0 { parts.append(String(a.birthYear)) }
    if let best {
        var t = "сегодня " + TimeParser.format(best)
        if let place { t += " · \(place) место" }
        parts.append(t)
    } else {
        parts.append("сегодня ещё не ехал")
    }
    if let g = AthleteGoals.goal(a.bib) { parts.append("цель " + TimeParser.format(g)) }
    return parts.joined(separator: " · ")
}

/// «2014 · М · СШОР» для карточки.
private func athleteDetails(_ a: Athlete) -> String {
    var parts: [String] = []
    if a.birthYear > 0 { parts.append(String(a.birthYear)) }
    parts.append(a.gender.rawValue)
    if !a.club.isEmpty { parts.append(a.club) }
    return parts.joined(separator: " · ")
}

/// «Отставание от … сейчас +5,3 %».
private func gapSummary(refName: String, count: Int, last: Double) -> String {
    let sign = last > 0 ? "+" : ""
    let num = String(format: "%.1f", last).replacingOccurrences(of: ".", with: ",")
    return "Отставание от \(refName) в тех же тренировках (\(count) трен.): сейчас \(sign)\(num) %. Ниже пунктира — быстрее ориентира."
}

/// Вкладка «Спортсмены»: состав на сегодня, лучшее сегодня и место, цель, прогресс к ориентиру; карточка по касанию.
struct AthletesTab: View {
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var results: ResultsStore
    /// Цель и ориентир меняются в окне «Цель и ориентир» — строки списка обновляются сразу.
    @ObservedObject private var prefs = AthletePrefsSignal.shared
    @State private var search = ""

    private var rows: [Athlete] {
        let all = roster.active.athletes.sorted { $0.bib < $1.bib }
        let q = search.trimmingCharacters(in: .whitespaces).lowercased()
        guard !q.isEmpty else { return all }
        return all.filter { $0.name.lowercased().contains(q) || String($0.bib).contains(q) }
    }

    var body: some View {
        NavigationStack {
            List {
                let today = TodayAttempts(results)
                let years = knownYears(roster, results)
                let benchmarks = AthleteBenchmark.all()
                let bounds = results.bounds
                let days = SeasonSeries.perDay(results.items, bounds: bounds)
                let demoDays = SeasonSeries.perDay(results.items, demo: true, bounds: bounds)
                // Добавить спортсмена и отметить, кто сегодня, — вверху, над списком (раньше было в самом низу, 08.12.2026).
                Section {
                    if roster.source == .temporary {
                        NavigationLink { TodayRosterView() } label: {
                            Label("Кто сегодня участвует · новый спортсмен", systemImage: "checklist")
                        }
                    }
                    NavigationLink { RosterListsScreen() } label: {
                        Label("Списки спортсменов и данные", systemImage: "person.3")
                    }
                }
                Section {
                    if rows.isEmpty {
                        Text(search.isEmpty ? "В списке на сегодня пока никого. «Кто сегодня участвует» — выше." : "Никого не нашлось.")
                            .foregroundStyle(Theme.secondary)
                    }
                    ForEach(rows) { a in
                        NavigationLink { AthleteCardView(athlete: a) } label: {
                            let best = today.best(a.bib)
                            let place = today.places[a.bib]
                            let series = SeasonSeries.compute(bib: a.bib, days: SeasonSeries.days(for: a.bib, real: days, demo: demoDays).days,
                                                              years: years, benchmark: benchmarks[a.bib])
                            HStack(spacing: 12) {
                                AthleteAvatar(athlete: a)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("\(String(format: "%03d", a.bib)) \(a.name)").font(.headline).foregroundStyle(Theme.text)
                                    Text(athleteSubtitle(a, best: best, place: place))
                                        .font(.caption).foregroundStyle(Theme.secondary)
                                }
                                Spacer(minLength: 4)
                                if series.gaps.count >= 2 {
                                    GapSparkline(values: series.gaps.suffix(8).map(\.gap), height: 26).frame(width: 64)
                                }
                            }
                            .padding(.vertical, 2)
                        }
                    }
                } header: {
                    Text("\(roster.activeTitle)")
                } footer: {
                    Text("График — отставание от ориентира в тех же тренировках, %: ниже — ближе. Ориентира выбирает тренер в карточке (ровесник или чуть старше); без выбора — ровесник с наибольшим числом общих тренировок. Время разных тренировок не сравнивается.")
                }
            }
            .searchable(text: $search, prompt: "Фамилия или номер")
            .navigationTitle("Спортсмены")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .navigationBarLeading) { GuidesButton() } }
        }
    }
}

/// Списки спортсменов (эталон, на сегодня, предварительные), карточки и импорт — тот же раздел, что в «Настройках».
struct RosterListsScreen: View {
    var body: some View {
        Form { RosterSettingsSection() }
            .navigationTitle("Список спортсменов")
            .navigationBarTitleDisplayMode(.inline)
    }
}

/// Карточка спортсмена: попытки сегодня, цель, ориентир и прогресс по сезону.
struct AthleteCardView: View {
    let athlete: Athlete
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var results: ResultsStore
    @ObservedObject private var prefs = AthletePrefsSignal.shared
    @State private var editGoal = false

    var body: some View {
        let today = TodayAttempts(results)
        let mine = today.attempts[athlete.bib] ?? []
        let place = today.places[athlete.bib]
        let best = mine.compactMap(\.seconds).min()
        let bounds = results.bounds
        let source = SeasonSeries.days(for: athlete.bib, real: SeasonSeries.perDay(results.items, bounds: bounds),
                                       demo: SeasonSeries.perDay(results.items, demo: true, bounds: bounds))
        let series = SeasonSeries.compute(bib: athlete.bib, days: source.days, years: knownYears(roster, results),
                                          benchmark: AthleteBenchmark.ref(athlete.bib))
        let refName: String? = series.ref.map(refTitle)
        List {
            Section {
                HStack(spacing: 14) {
                    AthleteAvatar(athlete: athlete, size: 56)
                    VStack(alignment: .leading, spacing: 3) {
                        Text("\(String(format: "%03d", athlete.bib)) \(athlete.name)").font(.title3.weight(.bold))
                        Text(athleteDetails(athlete))
                            .font(.subheadline).foregroundStyle(Theme.secondary)
                    }
                }
                .padding(.vertical, 4)
            }
            Section {
                if mine.isEmpty { Text("Сегодня ещё не ехал").foregroundStyle(Theme.secondary) }
                ForEach(Array(mine.enumerated()), id: \.element.id) { i, r in
                    HStack {
                        Text("Попытка \(i + 1)")
                        Spacer()
                        Text(r.seconds.map(TimeParser.format) ?? r.text)
                            .font(Theme.digits(18))
                            .foregroundStyle(r.seconds != nil && r.seconds == best ? Theme.best : Theme.text)
                    }
                }
                if let place { LabeledContent("Место сегодня", value: "\(place)") }
                Button { editGoal = true } label: {
                    LabeledContent("Цель на тренировку", value: AthleteGoals.goal(athlete.bib).map(TimeParser.format) ?? "не задана")
                }
            } header: {
                Text("Сегодня")
            }
            Section {
                Button { editGoal = true } label: {
                    LabeledContent("Сравнивать с", value: refName ?? "выбрать")
                }
                if series.gaps.count >= 2 {
                    GapSparkline(values: series.gaps.suffix(12).map(\.gap), height: 70)
                        .padding(.vertical, 6)
                }
                if let last = series.gaps.last, let refName {
                    Text(gapSummary(refName: refName, count: series.gaps.count, last: last.gap) + (source.isDemo ? " По демо-результатам." : ""))
                        .font(.footnote).foregroundStyle(Theme.secondary)
                } else {
                    Text(refName == nil ? "Выберите ориентир — ровесника или чуть старше." : "Общих тренировок с ориентиром пока нет.")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                }
            } header: {
                Text("Прогресс по сезону")
            }
        }
        .navigationTitle(athlete.name.isEmpty ? "№ \(athlete.bib)" : athlete.name)
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $editGoal) {
            GoalEditor(bib: athlete.bib, name: athlete.name, others: candidates)
        }
    }

    private var candidates: [Athlete] {
        roster.master.athletes.isEmpty ? roster.active.athletes : roster.master.athletes
    }

    private func refTitle(_ r: Int) -> String {
        if let n = roster.name(r) { return n }
        if let a = roster.master.athlete(r) { return a.name }
        return "№ \(r)"
    }
}

/// Вкладка «Ещё»: всё, что не нужно на склоне каждую минуту. Инструкции — в «?».
struct MoreTab: View {
    @EnvironmentObject var hub: HubController
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var roster: RosterStore
    @ObservedObject private var live = LiveServer.shared
    @State private var showStats = false

    private let columns = [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    NavigationLink { LiveResultsView() } label: {
                        wide(icon: "qrcode", title: "Страница для родителей",
                             subtitle: live.running ? "Включена · QR-код, ссылка, Telegram" : "QR-код, ссылка, Telegram-канал")
                    }
                    NavigationLink { RosterListsScreen() } label: {
                        wide(icon: "person.crop.circle.badge.plus", title: "Список спортсменов",
                             subtitle: "\(roster.master.athletes.count) в эталоне · добавить, изменить данные, импорт")
                    }
                    LazyVGrid(columns: columns, spacing: 10) {
                        Button { showStats = true } label: { tile("chart.xyaxis.line", "Статистика", "за дни и сезон") }
                        Button { hub.todayOpen = true } label: { tile("flag.checkered", "Тренировка и соревнование", "настройки, старт-лист") }
                        NavigationLink { TrialRunView() } label: { tile("figure.skiing.downhill", "Пробный заезд", "калитка → финиш") }
                        NavigationLink { ReadinessScreen() } label: { tile("checkmark.shield.fill", "Готовность", "мост, датчики, заряд") }
                        if ble.pultInUse {
                            NavigationLink { PultView() } label: { tile("keyboard", "Пульт", "очередь, интервалы") }
                        }
                        Button { hub.open(.settings) } label: { tile("gearshape.fill", "Настройки", "до, во время, после") }
                    }
                }
                .padding(16)
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Ещё")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .navigationBarLeading) { GuidesButton() } }
            .sheet(isPresented: $showStats) { StatsView(closable: true) }
        }
    }

    private func wide(icon: String, title: String, subtitle: String) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 30, weight: .semibold)).foregroundStyle(Theme.accent).frame(width: 48)
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline).foregroundStyle(Theme.text)
                Text(subtitle).font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.leading)
            }
            Spacer()
            Image(systemName: "chevron.right").foregroundStyle(Theme.secondary)
        }
        .padding(14)
        .frame(maxWidth: .infinity)
        .background(RoundedRectangle(cornerRadius: 20).fill(Theme.card))
    }

    private func tile(_ icon: String, _ title: String, _ subtitle: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Image(systemName: icon).font(.system(size: 26, weight: .semibold)).foregroundStyle(Theme.accent)
            Spacer(minLength: 0)
            Text(title).font(.headline).foregroundStyle(Theme.text).multilineTextAlignment(.leading).lineLimit(2)
            Text(subtitle).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
        }
        .padding(14)
        .frame(maxWidth: .infinity, minHeight: 112, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 20).fill(Theme.card))
    }
}
