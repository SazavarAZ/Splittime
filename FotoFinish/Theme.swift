import SwiftUI

/// Оформление в духе приложений спортивного хронометража (Freelap):
/// тёмный фон, крупные моноширинные цифры, оранжевый акцент,
/// лучший результат — зелёным, худший — красным.
enum Theme {
    /// Тема «Солнце и снег»: чёрное на белом, без серых подписей (Настройки → «Этот телефон» → «Оформление»).
    /// Читается при каждой отрисовке цвета, поэтому меняется без перезапуска (см. `Appearance.apply`).
    static var isSnow: Bool {
        UserDefaults.standard.string(forKey: SettingKey.appearance) == Appearance.snow.rawValue
    }

    /// Цвет для тёмной, светлой и «снежной» темы. `snow` — для «Солнце и снег», по умолчанию как светлая.
    private static func adaptive(dark: (Double, Double, Double), light: (Double, Double, Double),
                                 snow: (Double, Double, Double)? = nil, alpha: Double = 1, snowAlpha: Double? = nil) -> Color {
        Color(UIColor { tc in
            if tc.userInterfaceStyle == .light, isSnow {
                let c = snow ?? light
                return UIColor(red: c.0, green: c.1, blue: c.2, alpha: snowAlpha ?? alpha)
            }
            let c = tc.userInterfaceStyle == .light ? light : dark
            return UIColor(red: c.0, green: c.1, blue: c.2, alpha: alpha)
        })
    }

    /// Оранжевый акцент; на «снегу» темнее — светло-оранжевое на белом не читается на солнце.
    static let accent = adaptive(dark: (1.0, 0.48, 0.0), light: (1.0, 0.48, 0.0), snow: (0.66, 0.26, 0.0))
    static let background = adaptive(dark: (0.05, 0.05, 0.06), light: (0.95, 0.95, 0.97), snow: (1.0, 1.0, 1.0))
    static let card = adaptive(dark: (0.11, 0.11, 0.13), light: (1.0, 1.0, 1.0), snow: (0.93, 0.93, 0.93))
    static let cardHighlight = adaptive(dark: (0.16, 0.16, 0.19), light: (0.90, 0.90, 0.93), snow: (0.84, 0.84, 0.84))

    // Цвета состояния — одни и те же везде: в приложении, на странице для родителей и в журнале.
    /// Зелёный — готово, можно стартовать, лучший результат.
    static let best = adaptive(dark: (0.20, 0.85, 0.40), light: (0.07, 0.58, 0.24), snow: (0.0, 0.42, 0.14))
    /// Жёлтый — ждём, проверьте.
    static let wait = adaptive(dark: (1.0, 0.80, 0.10), light: (0.70, 0.50, 0.0), snow: (0.50, 0.34, 0.0))
    /// Красный — нельзя стартовать, ошибка, худший результат.
    static let worst = adaptive(dark: (1.0, 0.30, 0.30), light: (0.86, 0.15, 0.15), snow: (0.72, 0.0, 0.0))
    /// Те же цвета для веб-страниц (страница для родителей, Яндекс Облако): готово, ждём, нельзя.
    static let webReady = "#1F9D4A", webWait = "#E0A800", webStop = "#D93636"

    /// Основной текст: белый на тёмном, почти чёрный на светлом, чёрный на «снегу».
    static let text = adaptive(dark: (1.0, 1.0, 1.0), light: (0.08, 0.08, 0.10), snow: (0.0, 0.0, 0.0))
    /// Подписи: светлее, чем системные серые, — читаются на ярком солнце; на «снегу» — чисто чёрные.
    static let secondary = adaptive(dark: (1.0, 1.0, 1.0), light: (0.0, 0.0, 0.0), alpha: 0.72, snowAlpha: 1.0)

    static func digits(_ size: CGFloat) -> Font {
        .system(size: size, weight: .heavy, design: .rounded).monospacedDigit()
    }

    static let caption = Font.system(size: 11, weight: .bold)
}

/// Карточка на тёмном фоне.
struct Card<Content: View>: View {
    var padding: CGFloat = 16
    @ViewBuilder var content: Content

    var body: some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: UI.radius, style: .continuous).fill(Theme.card))
    }
}

/// Подпись секции: мелкие заглавные буквы с разрядкой.
struct SectionLabel: View {
    let text: String
    var color: Color = Theme.secondary
    init(_ text: String, color: Color = Theme.secondary) {
        self.text = text
        self.color = color
    }
    var body: some View {
        Text(text.uppercased())
            .font(Theme.caption)
            .tracking(1.5)
            .foregroundStyle(color)
    }
}

// MARK: - Результаты: время или скорость

enum ResultMetric: String, CaseIterable, Identifiable {
    case time, speed
    var id: String { rawValue }
    var title: String { self == .time ? "Время" : "Скорость" }
}

/// Сводка по протоколу: лучший и худший результат.
struct ResultStats {
    let best: Double?
    let worst: Double?

    init(_ items: [RaceResult]) {
        let times = items.compactMap(\.seconds)
        best = times.min()
        worst = times.count > 1 ? times.max() : nil
    }

    func isBest(_ r: RaceResult) -> Bool {
        guard let s = r.seconds, let best else { return false }
        return abs(s - best) < 0.0005
    }

    func isWorst(_ r: RaceResult) -> Bool {
        guard let s = r.seconds, let worst, let best, worst - best > 0.0005 else { return false }
        return abs(s - worst) < 0.0005
    }

    func gap(_ r: RaceResult) -> Double? {
        guard let s = r.seconds, let best else { return nil }
        return s - best
    }
}

extension RaceResult {

    /// Как показывать результат: время датчика, либо скорость на заданной дистанции.
    func display(_ metric: ResultMetric, distance: Double) -> String {
        guard let s = seconds else { return text }
        switch metric {
        case .time: return TimeParser.format(s)
        case .speed:
            guard let v = TimeParser.speed(distance: distance, seconds: s) else { return TimeParser.format(s) }
            return String(format: "%.2f", v)
        }
    }
}

/// Строка табло: место, спортсмен, результат, отставание.
struct ResultRow: View {
    let result: RaceResult
    let rank: Int
    let stats: ResultStats
    let metric: ResultMetric
    let distance: Double
    var large = false

    private var tint: Color {
        stats.isBest(result) ? Theme.best : stats.isWorst(result) ? Theme.worst : Theme.text
    }

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            Text("\(rank)")
                .font(.system(size: large ? 22 : 15, weight: .bold, design: .rounded).monospacedDigit())
                .foregroundStyle(Theme.secondary)
                .frame(width: large ? 40 : 28, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                Text(result.athlete == nil ? "—" : result.athleteLabel)
                    .font(.system(size: large ? 20 : 15, weight: .semibold))
                    .foregroundStyle(Theme.text)
                    .lineLimit(1)
                HStack(spacing: 6) {
                    if stats.isBest(result) {
                        SectionLabel("Лучший", color: Theme.best)
                    } else if stats.isWorst(result) {
                        SectionLabel("Худший", color: Theme.worst)
                    }
                    if result.isDemo { SectionLabel("Демо", color: Theme.accent) }
                    if result.isFromBridgeLog { SectionLabel("С моста", color: Color(red: 0.42, green: 0.65, blue: 1.0)) }
                    if result.fromPult == true { SectionLabel("С пульта", color: Color(red: 0.42, green: 0.65, blue: 1.0)) }
                    if result.isManual {
                        // Кто правил последним: «Изменено на финише» / «на старте» / просто «вручную».
                        let by = result.history?.last?.by ?? ""
                        SectionLabel(by.contains("Финиш") ? "Изменено на финише" : by.contains("Старт") ? "Изменено на старте" : "Изменено вручную",
                                     color: .purple)
                    }
                    if result.backupMismatch { SectionLabel("Проверить", color: Theme.wait) }
                    if result.bibCheck != nil, !result.isManual { SectionLabel("Проверить номер", color: Theme.wait) }
                }
                if let splits = result.splitsText {
                    Text(splits)
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(Theme.secondary)
                        .lineLimit(1).minimumScaleFactor(0.7)
                }
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                HStack(alignment: .firstTextBaseline, spacing: 4) {
                    Text(result.display(metric, distance: distance))
                        .font(Theme.digits(large ? 40 : 26))
                        .foregroundStyle(tint)
                        .lineLimit(1)
                        .minimumScaleFactor(0.5)
                    if metric == .speed, result.seconds != nil {
                        Text("км/ч").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
                    }
                }
                if let gap = stats.gap(result), metric == .time {
                    Text(TimeParser.formatGap(gap))
                        .font(.system(size: large ? 16 : 13, weight: .semibold, design: .rounded).monospacedDigit())
                        .foregroundStyle(gap < 0.0005 ? Theme.best : Theme.secondary)
                }
            }
        }
        .padding(.vertical, large ? 10 : 6)
    }
}

/// Порядок строк на табло.
enum ResultOrder: String, CaseIterable, Identifiable {
    case recent, ranking
    var id: String { rawValue }
    var title: String { self == .recent ? "По порядку" : "Рейтинг" }

    func apply(_ items: [RaceResult]) -> [RaceResult] {
        switch self {
        case .recent: return items
        case .ranking:
            return items.sorted { ($0.seconds ?? .infinity) < ($1.seconds ?? .infinity) }
        }
    }
}

// MARK: - Полноэкранное табло

/// Табло на весь экран: телефон или iPad на финише, можно вывести на телевизор через AirPlay.
/// Крупно — последний результат, номер и имя, место в тренировке, отставание от лучшего и от личного лучшего.
/// Пока табло открыто, экран не гаснет. В альбомной ориентации список — справа.
struct FullScreenBoard: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var ble: BLEManager
    var mode: String? = nil
    /// Результаты чужой (текущей) тренировки — табло у наблюдателя; nil — свой протокол.
    var remote: [RaceResult]? = nil
    @Environment(\.dismiss) private var dismiss
    @AppStorage(SettingKey.metric) private var metric = ResultMetric.time
    @AppStorage(SettingKey.distance) private var distance = 30.0
    @AppStorage(SettingKey.order) private var order = ResultOrder.ranking
    /// Новый финиш — вспышка 2 секунды, чтобы было видно издалека.
    @State private var flash = false

    var body: some View {
        // Табло сессии тренеров: вид гонки последнего результата и без смешения демо (09.12.2026).
        let items = remote.map { RaceResult.sameKindAsLatest(RaceResult.latestModeOnly($0)).sorted { $0.date > $1.date } }
            ?? results.items(for: mode)
        let stats = ResultStats(items)
        let ordered = order.apply(items)
        GeometryReader { geo in
            let wide = geo.size.width > geo.size.height
            ZStack(alignment: .topTrailing) {
                Color.black.ignoresSafeArea()
                if wide {
                    HStack(alignment: .top, spacing: 24) {
                        hero(items: items, stats: stats, size: geo.size)
                            .frame(width: geo.size.width * 0.55)
                        list(ordered, stats: stats)
                            .padding(.top, 48)   // не заходить под кнопку «Закрыть»
                    }
                    .padding(24)
                } else {
                    VStack(alignment: .leading, spacing: 14) {
                        hero(items: items, stats: stats, size: geo.size)
                        Divider().overlay(Color.white.opacity(0.15))
                        list(ordered, stats: stats)
                    }
                    .padding(20)
                }
                Button { dismiss() } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 34))
                        .symbolRenderingMode(.hierarchical)
                        .foregroundStyle(.white)
                }
                .padding(16)
                .accessibilityLabel("Закрыть табло")
            }
        }
        // Табло всегда тёмное: так его лучше видно на финише и на телевизоре.
        .environment(\.colorScheme, .dark)
        .onChange(of: items.first?.id) { _ in
            withAnimation(.easeOut(duration: 0.15)) { flash = true }
            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { withAnimation(.easeIn(duration: 0.6)) { flash = false } }
        }
        .statusBarHidden()
        .persistentSystemOverlays(.hidden)
    }

    /// Последний результат крупно.
    @ViewBuilder
    private func hero(items: [RaceResult], stats: ResultStats, size: CGSize) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                // Табло сессии тренеров показывает один вид — его и подписать.
                SectionLabel(mode ?? (remote != nil ? items.first?.mode : nil) ?? "Все виды", color: Theme.accent)
                Spacer()
                if !session.onCourse.isEmpty {
                    Text("На трассе: \(session.onCourse.count)")
                        .font(.headline).foregroundStyle(Theme.secondary)
                        .padding(.trailing, 48)
                }
            }
            if let last = items.first {
                let isBest = stats.isBest(last)
                Text(last.display(metric, distance: distance) + (metric == .speed && last.seconds != nil ? " км/ч" : ""))
                    .font(Theme.digits(min(size.width, size.height) * 0.30))
                    .foregroundStyle(isBest ? Theme.best : .white)
                    .lineLimit(1)
                    .minimumScaleFactor(0.3)
                    .padding(.horizontal, 10)
                    .background(RoundedRectangle(cornerRadius: UI.radius)
                        .fill((isBest ? Theme.best : Theme.accent).opacity(flash ? 0.30 : 0)))
                    .scaleEffect(flash ? 1.03 : 1)
                Text(last.athlete == nil ? "Без номера" : last.athleteLabel)
                    .font(.system(size: 34, weight: .bold))
                    .foregroundStyle(.white)
                    .lineLimit(1)
                    .minimumScaleFactor(0.5)
                if let info = last.info {
                    Text(info.details).font(.title3).foregroundStyle(Theme.secondary)
                }
                HStack(spacing: 10) {
                    if let p = Self.placing(of: last, in: items) {
                        badge(p.place == 1 ? "1-е место" : "\(p.place)-е место из \(p.field)",
                              color: p.place == 1 ? Theme.best : Theme.accent)
                    }
                    if let gap = stats.gap(last), gap > 0.0005 {
                        badge(TimeParser.formatGap(gap) + " к лучшему", color: Theme.worst)
                    }
                    if let pb = personalNote(last, items: items) { badge(pb.0, color: pb.1) }
                }
                if let leader = stats.best, let who = items.first(where: { stats.isBest($0) }), !stats.isBest(last) {
                    Text("Лидер: " + TimeParser.format(leader) + " — " + who.athleteLabel)
                        .font(.system(size: 24, weight: .bold, design: .rounded).monospacedDigit())
                        .foregroundStyle(Theme.best)
                        .lineLimit(1).minimumScaleFactor(0.5)
                }
            } else {
                Text("--.---")
                    .font(Theme.digits(min(size.width, size.height) * 0.26))
                    .foregroundStyle(Theme.secondary)
                Text("Ждём первый результат").font(.title).foregroundStyle(Theme.secondary)
            }
        }
    }

    private func list(_ ordered: [RaceResult], stats: ResultStats) -> some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(Array(ordered.enumerated()), id: \.element.id) { i, r in
                    ResultRow(result: r, rank: i + 1, stats: stats, metric: metric, distance: distance, large: true)
                    Divider().overlay(Color.white.opacity(0.08))
                }
            }
        }
    }

    private func badge(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.system(size: 20, weight: .bold, design: .rounded).monospacedDigit())
            .padding(.horizontal, 12).padding(.vertical, 6)
            .background(Capsule().fill(color.opacity(0.22)))
            .foregroundStyle(color)
    }

    /// Место результата — как в протоколе и у родителей: среди лучших попыток спортсменов того же вида гонки (демо —
    /// среди демо), а не среди всех финишей (находка 10.12.2026: вторая попытка того же спортсмена занимала место).
    /// `field` — сколько спортсменов с временем (результаты без номера — каждый отдельно).
    static func placing(of r: RaceResult, in items: [RaceResult]) -> (place: Int, field: Int)? {
        guard r.seconds != nil, let p = LiveActivityController.place(of: r, in: items) else { return nil }
        let same = items.filter { $0.mode == r.mode && $0.isDemo == r.isDemo && TimeParser.seconds(from: $0.text) != nil }
        let field = Set(same.compactMap(\.athlete)).count + same.filter { $0.athlete == nil }.count
        return (p.place, Swift.max(field, p.place))
    }

    /// Сравнение с личным лучшим спортсмена в этой тренировке: «Личный рекорд!» или «+0.42 к личному».
    private func personalNote(_ r: RaceResult, items: [RaceResult]) -> (String, Color)? {
        guard let bib = r.athlete, let t = r.seconds else { return nil }
        let earlier = items.filter { $0.athlete == bib && $0.id != r.id && $0.date < r.date }.compactMap(\.seconds)
        guard let pb = earlier.min() else { return nil }
        if t < pb - 0.0005 { return ("Личный рекорд! −" + String(format: "%.2f", pb - t), Theme.best) }
        return (TimeParser.formatGap(t - pb) + " к личному", Theme.secondary)
    }
}
