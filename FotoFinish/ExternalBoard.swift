import SwiftUI
import UIKit

/// Делегат приложения: отдаёт внешнему экрану (телевизор по AirPlay, проектор или монитор по кабелю)
/// отдельную сцену с табло для зрителей — на телефоне в это время обычный экран судьи.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, configurationForConnecting session: UISceneSession,
                     options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        let config = UISceneConfiguration(name: nil, sessionRole: session.role)
        if session.role == .windowExternalDisplayNonInteractive {
            config.delegateClass = ExternalBoardSceneDelegate.self
        }
        return config
    }
}

final class ExternalBoardSceneDelegate: NSObject, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let ws = scene as? UIWindowScene, let root = ExternalBoard.shared.makeRoot() else { return }
        let w = UIWindow(windowScene: ws)
        w.rootViewController = root
        w.isHidden = false
        window = w
        ExternalBoard.shared.connected = true
    }

    func sceneDidDisconnect(_ scene: UIScene) {
        window = nil
        ExternalBoard.shared.connected = false
    }
}

/// Данные для табло на внешнем экране.
final class ExternalBoard: ObservableObject {
    static let shared = ExternalBoard()
    @Published var connected = false
    private weak var results: ResultsStore?
    private weak var session: RaceSession?
    private weak var roster: RosterStore?

    func configure(results: ResultsStore, session: RaceSession, roster: RosterStore) {
        self.results = results
        self.session = session
        self.roster = roster
    }

    func makeRoot() -> UIViewController? {
        guard let results, let session, let roster else { return nil }
        let view = ExternalBoardView()
            .environmentObject(results)
            .environmentObject(session)
            .environmentObject(roster)
            .environment(\.colorScheme, .dark)
        return UIHostingController(rootView: view)
    }
}

/// Табло для зрителей: крупно последний финиш и место, справа — первая десятка, сверху — кто на трассе.
struct ExternalBoardView: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var roster: RosterStore
    @ObservedObject var competitions = CompetitionStore.shared

    /// Лучший результат каждого спортсмена (без номера — каждый отдельно), по времени.
    nonisolated static func ranking(_ pool: [RaceResult]) -> [RaceResult] {
        var best: [Int: RaceResult] = [:]
        var anonymous: [RaceResult] = []
        for r in pool {
            guard let s = r.seconds else { continue }
            if let b = r.athlete {
                if (best[b]?.seconds ?? .infinity) > s { best[b] = r }
            } else {
                anonymous.append(r)
            }
        }
        return (Array(best.values) + anonymous).sorted { ($0.seconds ?? .infinity) < ($1.seconds ?? .infinity) }
    }

    var body: some View {
        let c = competitions.active
        // Тренировка — табло своего вида гонки (как в заголовке): места разных видов не смешиваются (09.12.2026).
        // Сначала вид гонки экрана, потом «демо или настоящие» — как табло телефона (иначе демо другого вида
        // опустошало табло настоящих).
        let items = c != nil ? LiveActivityController.pool(items: results.items, boardItems: results.boardItems, competition: c)
            : RaceResult.sameKindAsLatest(results.boardItems.filter { $0.mode == session.variant.title })
        let ranking = Self.ranking(items)
        let best = ranking.first?.seconds
        let last = items.max { $0.date < $1.date }
        GeometryReader { geo in
            let h = geo.size.height
            VStack(alignment: .leading, spacing: h * 0.02) {
                HStack {
                    Text(c?.name ?? "Тренировка · \(session.variant.title)")
                        .font(.system(size: h * 0.05, weight: .heavy))
                    Spacer()
                    if let c { Text("Попытка \(c.run) из \(c.attempts)").font(.system(size: h * 0.04, weight: .semibold)).foregroundStyle(Theme.accent) }
                }
                onCourse(h: h)
                HStack(alignment: .top, spacing: geo.size.width * 0.04) {
                    hero(last, ranking: ranking, best: best, h: h)
                        .frame(width: geo.size.width * 0.5, alignment: .leading)
                    VStack(alignment: .leading, spacing: h * 0.008) {
                        ForEach(Array(ranking.prefix(10).enumerated()), id: \.element.id) { i, r in
                            HStack {
                                Text("\(i + 1)").frame(width: h * 0.06, alignment: .leading).foregroundStyle(.gray)
                                Text(r.athlete.map { String(format: "%03d", $0) } ?? "—").foregroundStyle(Theme.accent)
                                Text(r.name ?? "").lineLimit(1)
                                Spacer()
                                Text(TimeParser.format(r.seconds ?? 0)).monospacedDigit()
                                    .foregroundStyle(i == 0 ? .green : .white)
                            }
                            .font(.system(size: h * 0.042, weight: .semibold, design: .rounded))
                        }
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(h * 0.05)
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background(Color.black)
        }
    }

    @ViewBuilder
    private func onCourse(h: CGFloat) -> some View {
        if !session.onCourse.isEmpty {
            TimelineView(.periodic(from: .now, by: 0.1)) { ctx in
                HStack(spacing: h * 0.04) {
                    Text("НА ТРАССЕ").font(.system(size: h * 0.03, weight: .bold)).foregroundStyle(.gray)
                    ForEach(session.onCourse.prefix(3)) { s in
                        HStack(spacing: 8) {
                            Text(String(format: "№ %03d", s.bib)).foregroundStyle(Theme.accent)
                            if let n = roster.name(s.bib) { Text(n).lineLimit(1) }
                            if let c = s.crossedAt { Text(TimeParser.format(ctx.date.timeIntervalSince(c))).monospacedDigit() }
                        }
                        .font(.system(size: h * 0.045, weight: .bold, design: .rounded))
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func hero(_ last: RaceResult?, ranking: [RaceResult], best: Double?, h: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: h * 0.015) {
            if let last {
                Text(last.athleteLabel).font(.system(size: h * 0.07, weight: .bold)).lineLimit(1).minimumScaleFactor(0.5)
                Text(last.seconds.map { TimeParser.format($0) } ?? last.text.uppercased())
                    .font(.system(size: h * 0.22, weight: .heavy, design: .rounded).monospacedDigit())
                    .foregroundStyle(last.seconds != nil && last.seconds == best ? .green : .white)
                    .lineLimit(1).minimumScaleFactor(0.4)
                if let t = last.seconds, let best {
                    let place = ranking.filter { ($0.seconds ?? .infinity) < t - 0.0005 }.count + 1
                    HStack(spacing: h * 0.03) {
                        Text("\(place)-е место").foregroundStyle(place == 1 ? .green : Theme.accent)
                        if t - best > 0.0005 { Text("+" + TimeParser.format(t - best)).foregroundStyle(.red) }
                    }
                    .font(.system(size: h * 0.06, weight: .bold, design: .rounded).monospacedDigit())
                }
            } else {
                Text("Ждём первый финиш").font(.system(size: h * 0.07, weight: .bold)).foregroundStyle(.gray)
            }
        }
    }
}
