import ActivityKit
import Combine
import Foundation

/// Live Activity на экране блокировки и в Dynamic Island: кто на трассе (с бегущим временем) и последний финиш с местом.
/// Появляется, когда кто-то стартовал или финишировал, и закрывается через 20 минут тишины.
@MainActor
final class LiveActivityController {
    static let shared = LiveActivityController()

    private weak var results: ResultsStore?
    private weak var session: RaceSession?
    private var bag: AnyCancellable?
    private var lastState: Data?

    private var enabled: Bool { UserDefaults.standard.object(forKey: SettingKey.liveActivity) as? Bool ?? true }

    func configure(results: ResultsStore, session: RaceSession) {
        self.results = results
        self.session = session
        bag = Publishers.Merge4(results.objectWillChange.map { _ in () },
                                session.objectWillChange.map { _ in () },
                                CompetitionStore.shared.objectWillChange.map { _ in () },
                                Timer.publish(every: 60, on: .main, in: .common).autoconnect().map { _ in () })
            .debounce(for: .milliseconds(400), scheduler: RunLoop.main)
            .sink { [weak self] in self?.refresh() }
        refresh()
    }

    func refresh() {
        guard #available(iOS 16.1, *) else { return }
        guard enabled, ActivityAuthorizationInfo().areActivitiesEnabled,
              let results, let session,
              let state = Self.makeState(items: results.items, boardItems: results.boardItems,
                                         competition: CompetitionStore.shared.active,
                                         onCourse: session.onCourse, variantTitle: session.variant.title) else {
            end()
            return
        }
        let data = try? JSONEncoder().encode(state)
        let activities = Activity<FotoFinishActivityAttributes>.activities
        if data == lastState, !activities.isEmpty { return }
        lastState = data
        if let a = activities.first {
            Task { await a.update(using: state) }
        } else {
            _ = try? Activity.request(attributes: FotoFinishActivityAttributes(), contentState: state, pushType: nil)
        }
    }

    func end() {
        guard #available(iOS 16.1, *) else { return }
        lastState = nil
        for a in Activity<FotoFinishActivityAttributes>.activities {
            Task { await a.end(dismissalPolicy: .immediate) }
        }
    }

    /// Состояние для экрана блокировки (nil — показывать нечего: никого на трассе и 20 минут без финишей).
    @available(iOS 16.1, *)
    nonisolated static func makeState(items: [RaceResult], boardItems: [RaceResult], competition: Competition?,
                          onCourse: [Starter], variantTitle: String,
                          now: Date = Date()) -> FotoFinishActivityAttributes.ContentState? {
        let pool = Self.pool(items: items, boardItems: boardItems, competition: competition)
        let last = pool.max { $0.date < $1.date }
        let first = onCourse.first
        let recent = last.map { now.timeIntervalSince($0.date) < 20 * 60 } ?? false
        guard first != nil || recent else { return nil }

        var state = FotoFinishActivityAttributes.ContentState(
            title: competition.map { "\($0.name) · попытка \($0.run)" } ?? "Тренировка · \(variantTitle)",
            onCourse: onCourse.count,
            courseBib: first?.bib, courseStart: first.map { $0.crossedAt ?? $0.startedAt })
        if let last {
            state.lastBib = last.athlete
            state.lastName = last.name
            let t = TimeParser.seconds(from: last.text)
            state.lastTime = t.map { TimeParser.format($0) } ?? last.text.uppercased()
            if let p = Self.place(of: last, in: pool) {
                state.lastPlace = p.place
                if let g = p.gap { state.lastGap = TimeParser.formatGap(g) }
            }
        }
        return state
    }

    /// Место результата среди спортсменов (лучшая попытка каждого) и отставание от лидера.
    nonisolated static func place(of r: RaceResult, in pool: [RaceResult]) -> (place: Int, gap: Double?)? {
        guard let t = TimeParser.seconds(from: r.text) else { return nil }
        var best: [Int: Double] = [:]
        var anonymous: [Double] = []
        // Место — среди того же вида гонки (09.12.2026): лыжи с челноком и сноубордом не ранжируются вместе.
        for item in pool where item.id != r.id && item.mode == r.mode && item.isDemo == r.isDemo {
            guard let s = TimeParser.seconds(from: item.text) else { continue }
            if let b = item.athlete { if b != r.athlete { best[b] = min(best[b] ?? .infinity, s) } }
            else { anonymous.append(s) }
        }
        let others = Array(best.values) + anonymous
        let place = others.filter { $0 < t - 0.0005 }.count + 1
        let gap = others.min().flatMap { t - $0 > 0.0005 ? t - $0 : nil }
        return (place, gap)
    }

    /// Результаты, среди которых считается место: текущая попытка соревнования или табло тренировки
    /// (демо или настоящие — как последний результат; вид гонки и демо отбирает `place(of:in:)`).
    nonisolated static func pool(items: [RaceResult], boardItems: [RaceResult], competition: Competition?) -> [RaceResult] {
        if let c = competition { return items.filter { $0.competition == c.id && $0.run == c.run && !$0.isDemo } }
        return RaceResult.sameKindAsLatest(boardItems)
    }
}
