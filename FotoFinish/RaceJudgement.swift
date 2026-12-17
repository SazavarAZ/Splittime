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
/// Датчик сообщает о пересечении только взведённым: до «старт готов» (#T) луч выключен. Раньше кнопка меняла лишь
/// флаг в приложении, датчик молчал, и проверка не показывала ничего (17.12.2026).
final class BeamCheck: ObservableObject {
    static let shared = BeamCheck()

    /// Какого пересечения ждём.
    enum Waiting: Equatable { case start, finish }

    @Published var on = false
    @Published private(set) var lastHit: Date?
    @Published private(set) var hits = 0
    @Published private(set) var waiting: Waiting = .start
    /// Датчик ответил «Invalid action» — не взведён.
    @Published private(set) var refused = false
    /// Отложенный взвод чужой (проверку закрыли или начали заново) — не выполняем.
    private var round = 0

    /// Почему проверку сейчас начать нельзя: взвод сбил бы чужой старт или до датчика не дойдёт.
    static func blocked(connected: Bool, observer: Bool, watching: Bool, riders: Bool, pultBusy: Bool, sensorBusy: Bool) -> String? {
        if observer { return "Луч проверяет телефон оператора" }
        if watching { return "Роль «Я смотрю»: на датчик ничего не отправляется" }
        if !connected { return "Нет связи с датчиком — проверить луч нельзя" }
        if riders { return "На трассе спортсмены — дождитесь финиша" }
        if pultBusy { return "Пульт ведёт старты" }
        if sensorBusy { return "Датчик занят: проверка радио, часы или смена режима" }
        return nil
    }

    func begin(_ ble: BLEManager) {
        hits = 0
        lastHit = nil
        on = true
        arm(ble)
        ble.note("проверка луча: датчик взведён — пересеките стартовый луч")
    }

    /// № 999 — как у пробного заезда: по нему пересечения из журнала моста не станут результатами.
    private func arm(_ ble: BLEManager) {
        round += 1
        waiting = .start
        refused = false
        ble.sendSequence([Cmd.athlete(TrialRun.bib), Cmd.sync])
    }

    /// Снова ждать стартовый луч: сброс, пауза (датчик после #c занят 2–3 с) и взвод.
    func again(_ ble: BLEManager) {
        guard on else { return }
        ble.send(Cmd.reset)
        armLater(ble)
    }

    /// После финиша датчик снова надо взвести, иначе следующее пересечение он не сообщит.
    func armLater(_ ble: BLEManager) {
        round += 1
        waiting = .start
        let mine = round
        DispatchQueue.main.asyncAfter(deadline: .now() + BLEManager.clockSettle) { [weak self, weak ble] in
            guard let self, let ble, self.on, self.round == mine, ble.canSendToSensor, !ble.pultHoldsSensor else { return }
            self.arm(ble)
        }
    }

    /// «Закончить»: датчик остался взведённым — сбрасываем, если им управляет этот телефон.
    func finish(_ ble: BLEManager) {
        guard on else { return }
        close()
        if ble.canSendToSensor, !ble.pultHoldsSensor { ble.send(Cmd.reset) }
    }

    /// Без команды датчику: начало тренировки и «СТАРТ» шлют свои.
    func close() {
        on = false
        refused = false
        waiting = .start
        round += 1
    }

    /// true — строка поглощена проверкой.
    @discardableResult
    func absorb(_ line: String, now: Date = Date()) -> Bool {
        guard on else { return false }
        switch SensorReply.parse(line) {
        case .start:
            waiting = .finish
        case .finish:
            waiting = .start
        case .invalidAction:
            refused = true
            return false
        default:
            return false
        }
        refused = false
        lastHit = now
        hits += 1
        AudioServicesPlaySystemSound(1052)
        return true
    }

    func status(now: Date = Date()) -> String {
        guard let last = lastHit else { return "Ждём пересечение луча" }
        let seconds = max(0, Int(now.timeIntervalSince(last)))
        return "Луч жив, \(seconds) с назад"
    }
}

/// Кнопка «Проверка луча» до старта дня. Пробный заезд её не заменяет.
struct BeamCheckCard: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var session: RaceSession
    @ObservedObject private var check = BeamCheck.shared
    @AppStorage(SessionRole.storageKey) private var roleRaw = ""

    private var blocked: String? {
        BeamCheck.blocked(connected: ble.demoMode || ble.canSendToSensor, observer: ble.isBridgeObserver,
                          watching: roleRaw == SessionRole.watch.rawValue, riders: !session.onCourse.isEmpty,
                          pultBusy: ble.pultHoldsSensor, sensorBusy: ble.radioBusy || ble.clockBusy || ble.sensorSwitching)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                if check.on { check.finish(ble) } else if blocked == nil { check.begin(ble) }
            } label: {
                Label(check.on ? "Закончить проверку луча" : "Проверка луча", systemImage: "wave.3.right")
                    .font(.headline)
                    .frame(maxWidth: .infinity, minHeight: 48)
            }
            .buttonStyle(.borderedProminent)
            .tint(check.on ? Theme.wait : Theme.accent)
            .disabled(!check.on && blocked != nil)
            if check.on {
                TimelineView(.periodic(from: .now, by: 1)) { context in
                    Text(check.status(now: context.date))
                        .font(.subheadline.weight(.semibold).monospacedDigit())
                        .foregroundStyle(check.hits > 0 ? Theme.best : Theme.wait)
                }
                if !ble.demoMode && !ble.canSendToSensor {
                    warning("Связь с датчиком пропала")
                } else if check.refused {
                    warning("Датчик не принял взвод. Подождите полминуты и нажмите «Снова со старта»")
                }
                Text((check.waiting == .start ? "Пересеките стартовый луч или откройте калитку: будет звук."
                                              : "Старт сработал. Теперь пересеките финишный луч.")
                     + (check.hits > 0 ? " Пересечений: \(check.hits)." : "") + " В протокол не пишется.")
                    .font(.caption).foregroundStyle(Theme.secondary)
                if check.waiting == .finish || check.refused {
                    Button("Снова со старта") { check.again(ble) }
                        .font(.subheadline.weight(.semibold))
                        .buttonStyle(.borderless)
                        .disabled(blocked != nil)
                }
            } else if let why = blocked {
                warning(why)
            } else {
                Text("До старта: каждое пересечение пищит и показывает, что луч жив. В протокол не пишется.")
                    .font(.caption).foregroundStyle(Theme.secondary)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
    }

    private func warning(_ text: String) -> some View {
        Label(text, systemImage: "exclamationmark.triangle.fill")
            .font(.footnote).foregroundStyle(Theme.wait)
    }
}
