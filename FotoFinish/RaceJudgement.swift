import Foundation
import AudioToolbox
import SwiftUI

// MARK: - Глухая калитка

/// Соревнование, лыжи: после принятого старта канал глухой.
/// Без пульта его открывает «Старт готов» на телефоне. Пульт на связи — его подтверждение
/// («Старт готов» #T или сигнал «СТАРТ»), и тогда старт принимает кнопка пульта.
/// В тренировке флаг не ставится — следующий взмах по-прежнему открывает номер.
enum StartGate {
    static let openText = "Калитка открыта, следующий старт не примется"
    static let pultText = "Калитка открыта. Следующий старт — кнопкой пульта, после его подтверждения"

    /// true — этот взмах номер не открывает. Подтверждение пульта пропускает одну волну.
    static func dropsWave(open: Bool, competition: Bool, ski: Bool, pultConfirmed: Bool) -> Bool {
        open && competition && ski && !pultConfirmed
    }

    /// Принятый старт взводит глухую калитку только в соревновании на лыжах. Пульт её не отменяет.
    static func shouldHold(competition: Bool, ski: Bool) -> Bool {
        competition && ski
    }

    /// Команда пульта датчику — его «Старт готов». «#t12.30.00» — установка времени, не подтверждение.
    static func isPultReady(_ command: String) -> Bool {
        command.trimmingCharacters(in: .whitespaces) == Cmd.sync
    }
}

// MARK: - Не в зачёт

/// Импульс, который не сел на номер: время суток и строка датчика. Судья может перенести её на номер.
struct UncountedFinish: Identifiable, Codable, Equatable {
    var id = UUID()
    var date: Date
    /// Строка датчика («Fin: …») — время заезда, которое встанет на номер, если судья перенесёт строку.
    var text: String
    /// «блок 5 с», «повторный финиш», «нет дорожки».
    var reason: String

    var clock: String { Self.clock.string(from: date) }

    private static let clock: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "HH:mm:ss"
        return f
    }()
}

enum UncountedKind: Equatable {
    case accept
    case blocked
    case repeatFinish
    case noLane

    var reason: String {
        switch self {
        case .accept: return ""
        case .blocked: return "блок 5 с"
        case .repeatFinish: return "повторный финиш"
        case .noLane: return "нет дорожки"
        }
    }

    var parks: Bool { self != .accept }
}

/// Блок 5 с после годного импульса того же финишного канала. Не интервал старта и не чужие 20 с.
enum UncountedBlock {
    static let window: TimeInterval = 5

    /// Лыжи, по времени, последовательный. Параллель решается отдельно: без дорожки — та же лента.
    static func usesBlock(_ variant: RaceVariant) -> Bool {
        switch variant {
        case .ski, .timeTrial, .turn: return true
        default: return false
        }
    }

    /// `sameFinish` — та же сотая, что уже в протоколе (пара пульта и датчика или повтор той же строки): это не новый импульс.
    static func decide(variant: RaceVariant, hasLane: Bool, at: Date, lastValid: Date?,
                       alreadyTimed: Bool, sameFinish: Bool) -> UncountedKind {
        if sameFinish { return .accept }
        if variant == .parallel { return hasLane ? .accept : .noLane }
        guard usesBlock(variant) else { return .accept }
        if let last = lastValid {
            let gap = at.timeIntervalSince(last)
            if gap >= 0, gap < window { return .blocked }
        }
        if alreadyTimed { return .repeatFinish }
        return .accept
    }
}

// MARK: - Разница дорожек

struct LaneClock: Equatable {
    var lane: Int
    var name: String
    var seconds: Double
}

/// «дорожка 1 быстрее на 0,32» и строка протокола с обоими временами.
enum HeatGap {
    /// Строка карточки заезда. Меньше двух времён — nil.
    static func cardLine(_ lanes: [LaneClock]) -> String? {
        let timed = lanes.sorted { $0.seconds < $1.seconds }
        guard let best = timed.first, timed.count >= 2 else { return nil }
        let next = timed[1]
        let gap = next.seconds - best.seconds
        let who = lower(best.name)
        if gap < 0.005 { return "\(who) и \(lower(next.name)) — одинаковое время" }
        return "\(who) быстрее на \(gapText(gap))"
    }

    /// В протокол заезда: оба (или все) времени и разница.
    static func protocolLine(_ lanes: [LaneClock]) -> String? {
        guard let card = cardLine(lanes) else { return nil }
        let times = lanes.sorted { $0.lane < $1.lane }.map { "\($0.name) \(TimeParser.format($0.seconds))" }
        return times.joined(separator: ", ") + " — " + card
    }

    static func gapText(_ seconds: Double) -> String {
        String(format: "%.2f", seconds).replacingOccurrences(of: ".", with: ",")
    }

    private static func lower(_ name: String) -> String {
        guard let first = name.first else { return name }
        return String(first).lowercased() + name.dropFirst()
    }
}

// MARK: - Проверка луча

/// До старта: пересечение пищит и показывает, что луч жив. В протокол не пишется, номер не расходуется.
final class BeamCheck: ObservableObject {
    static let shared = BeamCheck()

    @Published var on = false
    @Published private(set) var lastHit: Date?
    @Published private(set) var hits = 0

    func close() { on = false }

    /// true — строка поглощена проверкой.
    @discardableResult
    func absorb(_ line: String, now: Date = Date()) -> Bool {
        guard on, Self.isCrossing(line) else { return false }
        lastHit = now
        hits += 1
        AudioServicesPlaySystemSound(1052)
        return true
    }

    static func isCrossing(_ line: String) -> Bool {
        switch SensorReply.parse(line) {
        case .start, .finish: return true
        default: return false
        }
    }

    func status(now: Date = Date()) -> String {
        guard let last = lastHit else { return "Ждём пересечение луча" }
        let seconds = max(0, Int(now.timeIntervalSince(last)))
        return "Луч жив, \(seconds) с назад"
    }
}

/// Кнопка «Проверка луча» до старта дня. Пробный № 999 её не заменяет.
struct BeamCheckCard: View {
    @ObservedObject private var check = BeamCheck.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                check.on.toggle()
                if check.on { Haptics.tap() }
            } label: {
                Label(check.on ? "Закончить проверку луча" : "Проверка луча", systemImage: "wave.3.right")
                    .font(.headline)
                    .frame(maxWidth: .infinity, minHeight: 48)
            }
            .buttonStyle(.borderedProminent)
            .tint(check.on ? Theme.wait : Theme.accent)
            if check.on {
                TimelineView(.periodic(from: .now, by: 1)) { context in
                    Text(check.status(now: context.date))
                        .font(.subheadline.weight(.semibold).monospacedDigit())
                        .foregroundStyle(Theme.best)
                }
                Text(check.hits == 0 ? "Пересеките луч: будет звук, строка протокола не появится."
                     : "Пересечений: \(check.hits). Номер не расходуется.")
                    .font(.caption).foregroundStyle(Theme.secondary)
            } else {
                Text("До старта: каждое пересечение пищит и показывает, что луч жив. В протокол не пишется.")
                    .font(.caption).foregroundStyle(Theme.secondary)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
    }
}
