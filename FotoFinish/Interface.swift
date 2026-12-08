import SwiftUI
import UIKit
import Combine
import AVFoundation
import MediaPlayer

// MARK: - Единая шкала

/// Отступы и скругления — три размера и два радиуса на всё приложение.
enum UI {
    static let small: CGFloat = 8
    static let medium: CGFloat = 14
    static let large: CGFloat = 20
    /// Карточки и крупные блоки.
    static let radius: CGFloat = 18
    /// Кнопки, строки, капсулы.
    static let radiusSmall: CGFloat = 12
}

// MARK: - Вибрация: разная на старт, финиш и ошибку

/// Судья понимает, что произошло, не глядя на экран.
enum Haptics {
    /// Старт: два коротких сильных толчка.
    static func start() {
        let g = UIImpactFeedbackGenerator(style: .heavy)
        g.impactOccurred()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { g.impactOccurred() }
    }
    /// Финиш: «успех» — три нарастающих.
    static func finish() { UINotificationFeedbackGenerator().notificationOccurred(.success) }
    /// Ошибка, сход, отказ: «ошибка».
    static func error() { UINotificationFeedbackGenerator().notificationOccurred(.error) }
    /// Нажатие клавиши.
    static func tap() { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
}

// MARK: - Крупный режим «в перчатках»

extension SettingKey {
    /// Крупные кнопки и только самое нужное на «Тренировке».
    static let gloves = "s.gloves"
    /// Кнопки громкости на «Тренировке»: «+» — СТАРТ, «−» — сошёл (только если включено).
    static let volumeKeys = "s.volumeKeys"
}

// MARK: - Кнопки громкости в перчатках

/// Физические кнопки громкости как кнопки судьи: в перчатках их легко найти на ощупь.
/// iOS не даёт прямого доступа к кнопкам, поэтому слушается громкость: после нажатия она сразу
/// возвращается назад, так что громкость голоса и сигналов не меняется.
final class VolumeButtons: NSObject {
    static let shared = VolumeButtons()
    enum Press { case up, down }
    let presses = PassthroughSubject<Press, Never>()

    private var observation: NSKeyValueObservation?
    private let volumeView = MPVolumeView(frame: CGRect(x: -3000, y: -3000, width: 10, height: 10))
    private var level: Float = 0.5
    private var restoring = false
    private var users = 0

    var isOn: Bool { UserDefaults.standard.bool(forKey: SettingKey.volumeKeys) }

    /// Начать слушать (экран «Старт» на виду). Вызовы считаются: слушаем, пока есть хоть один.
    func start() {
        users += 1
        guard users == 1, observation == nil else { return }
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio, options: [.duckOthers, .mixWithOthers])
        try? session.setActive(true)
        level = session.outputVolume
        if let w = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.windows.first }).first {
            volumeView.alpha = 0.01
            w.addSubview(volumeView)
        }
        // На краю шкалы нажатие в ту же сторону громкость не меняет — отодвигаемся от края.
        if level >= 0.99 { restoring = true; setVolume(0.9375) } else if level <= 0.01 { restoring = true; setVolume(0.0625) }
        observation = session.observe(\.outputVolume, options: [.new]) { [weak self] _, change in
            guard let self, let v = change.newValue else { return }
            DispatchQueue.main.async { self.changed(to: v) }
        }
    }

    func stop() {
        users = max(0, users - 1)
        guard users == 0 else { return }
        observation = nil
        volumeView.removeFromSuperview()
    }

    private func changed(to v: Float) {
        if restoring { restoring = false; level = v; return }
        guard abs(v - level) > 0.001 else { return }
        let press: Press = v > level ? .up : .down
        restoring = true
        setVolume(level)
        presses.send(press)
    }

    private func setVolume(_ v: Float) {
        let slider = volumeView.subviews.compactMap { $0 as? UISlider }.first
        DispatchQueue.main.async {
            slider?.value = v
            if slider == nil { self.restoring = false }
        }
        level = v
    }
}

// MARK: - Подтверждение удержанием

/// Разрушительное действие — удержать кнопку 1 секунду (быстрее диалога и надёжно от случайного касания).
struct HoldButton: View {
    let title: String
    let systemImage: String
    var color: Color = Theme.worst
    var duration: Double = 1.0
    let action: () -> Void

    @State private var progress: CGFloat = 0
    @State private var holding = false

    var body: some View {
        ZStack(alignment: .leading) {
            RoundedRectangle(cornerRadius: UI.radiusSmall, style: .continuous).fill(color.opacity(0.22))
            GeometryReader { geo in
                RoundedRectangle(cornerRadius: UI.radiusSmall, style: .continuous)
                    .fill(color)
                    .frame(width: geo.size.width * progress)
            }
            HStack(spacing: 10) {
                Image(systemName: systemImage).font(.title3.weight(.bold))
                VStack(alignment: .leading, spacing: 1) {
                    Text(holding ? "Держите…" : title).font(.headline).lineLimit(1).minimumScaleFactor(0.8)
                    Text("удерживайте 1 секунду").font(.caption.weight(.semibold)).opacity(0.8)
                }
                Spacer(minLength: 0)
            }
            .foregroundStyle(progress > 0.5 ? .white : color)
            .padding(.horizontal, UI.medium)
        }
        .frame(maxWidth: .infinity, minHeight: 52)
        .contentShape(Rectangle())
        .onLongPressGesture(minimumDuration: duration, maximumDistance: 40, perform: {
            Haptics.error()
            action()
            progress = 0
            holding = false
        }, onPressingChanged: { pressing in
            holding = pressing
            if pressing {
                Haptics.tap()
                withAnimation(.linear(duration: duration)) { progress = 1 }
            } else {
                withAnimation(.easeOut(duration: 0.2)) { progress = 0 }
            }
        })
        .accessibilityLabel(title)
        .accessibilityHint("Удерживайте одну секунду")
        .accessibilityAction { action() }
    }
}

// MARK: - Одна строка состояния

/// Вверху «Старта»: мост, датчик, пульт и заряд моста цветными точками, плюс готовность.
/// Касание — экран «Готовность» с подробностями и действиями.
struct StatusStrip: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var hub: HubController
    @State private var open = false
    /// Касание по строке раскрывает панель со звеньями прямо здесь (07.12.2026); «Все подробности» — экран «Готовность».
    @State private var expanded = false

    private enum Dot { case ok, warn, bad, off
        var color: Color {
            switch self {
            case .ok: return Theme.best
            case .warn: return Theme.wait
            case .bad: return Theme.worst
            case .off: return Theme.secondary.opacity(0.6)
            }
        }
    }

    private var bridge: Dot {
        if ble.demoMode { return .warn }
        switch ble.status {
        case .ready: return ble.bridgeAuthFailed ? .bad : .ok
        case .connecting: return .warn
        case .demo: return .warn
        case .disconnected: return .bad
        }
    }

    private var sensor: Dot {
        if ble.demoMode { return .warn }
        guard ble.status.isReady else { return .off }
        if !ble.isBridge { return .ok }
        return ble.bridgeState.isConnected ? .ok : .bad
    }

    private var pult: Dot { ble.pult.online ? .ok : .off }

    var body: some View {
        let checks = Readiness.checks(ble, courseEmpty: session.onCourse.isEmpty, variant: session.variant) { hub.open(.sensor) }
        let bad = checks.filter { $0.state == .bad }.count
        let warn = checks.filter { $0.state == .warn }.count
        VStack(spacing: UI.small) {
            Button { withAnimation(.easeInOut(duration: 0.2)) { expanded.toggle() } } label: {
                HStack(spacing: 8) {
                    // Строка здоровья: пять значков, красный виден сразу.
                    health("iphone.radiowaves.left.and.right", "Связь", bridge)
                    health(bridgeBatteryIcon, bridgeBatteryText, bridgeBatteryDot)
                    health("sensor.tag.radiowaves.forward.fill", sensorText, sensorHealth)
                    health("antenna.radiowaves.left.and.right", radioText, radioDot)
                    if ble.pultInUse { health("keyboard", "Пульт", pult) }
                    Spacer(minLength: 4)
                    Text(ble.demoMode ? "Демо" : bad > 0 ? "Не готово: \(bad)" : warn > 0 ? "Проверить: \(warn)" : "Готово")
                        .font(.footnote.weight(.bold))
                        .foregroundStyle(bad > 0 ? Theme.worst : warn > 0 ? Theme.wait : Theme.best)
                    Image(systemName: "chevron.down").font(.caption.weight(.bold)).foregroundStyle(Theme.secondary)
                        .rotationEffect(.degrees(expanded ? 180 : 0))
                }
                .padding(.horizontal, UI.medium).padding(.vertical, 11)
                .background(RoundedRectangle(cornerRadius: UI.radiusSmall).fill(Theme.card))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Состояние: связь с мостом, заряд моста, датчик, радио, пульт. \(expanded ? "Свернуть" : "Раскрыть") готовность")
            if expanded {
                // Звенья — тем же цветом, что и везде: зелёное — готово, жёлтое — ждём, красное — нельзя стартовать.
                let tone = bad > 0 ? Theme.worst : warn > 0 ? Theme.wait : Theme.best
                VStack(alignment: .leading, spacing: 8) {
                    Text(bad > 0 ? "НЕЛЬЗЯ СТАРТОВАТЬ" : warn > 0 ? "ПРОВЕРЬТЕ" : "МОЖНО СТАРТОВАТЬ")
                        .font(.headline.weight(.heavy)).foregroundStyle(tone)
                    ForEach(checks) { c in
                        HStack(alignment: .top, spacing: 10) {
                            Image(systemName: c.symbol).foregroundStyle(c.color).frame(width: 20)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(c.title).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                                Text(c.detail).font(.caption).foregroundStyle(Theme.secondary)
                            }
                            Spacer(minLength: 4)
                            if let t = c.actionTitle, let a = c.action {
                                Button(t, action: a).buttonStyle(.bordered).font(.caption.weight(.semibold))
                            }
                        }
                    }
                    HStack {
                        NavigationLink { TrialRunView() } label: {
                            Label("Пробный заезд", systemImage: "figure.skiing.downhill").font(.subheadline.weight(.semibold))
                        }
                        Spacer()
                        Button("Все подробности") { open = true }.font(.subheadline.weight(.semibold))
                    }
                    .padding(.top, 2)
                }
                .padding(UI.medium)
                .background(RoundedRectangle(cornerRadius: UI.radiusSmall).fill(tone.opacity(0.14)))
                .transition(.opacity.combined(with: .move(edge: .top)))
            }
            if ble.isBridge, ble.bridgeLogPending > 0 || ble.bridgeLog.syncing {
                HStack {
                    Image(systemName: "tray.and.arrow.down.fill").foregroundStyle(Theme.wait)
                    Text(ble.bridgeLog.syncing ? "Журнал моста загружается…" : "В журнале моста не загружено: \(ble.bridgeLogPending)")
                        .font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                    Spacer()
                    if !ble.bridgeLog.syncing {
                        Button("Догрузить") { ble.syncBridgeLog() }.buttonStyle(.borderedProminent).tint(Theme.wait)
                    }
                }
                .padding(12)
                .background(RoundedRectangle(cornerRadius: UI.radiusSmall).fill(Theme.wait.opacity(0.15)))
            }
        }
        .sheet(isPresented: $open) { ReadinessView() }
    }

    // Мост: заряд (по USB мост заряд не сообщает — тогда серый значок питания).
    private var bridgeBatteryIcon: String {
        guard let b = ble.bridgeBattery else { return "powerplug.fill" }
        return b.charging ? "battery.100.bolt" : b.percent > 60 ? "battery.100" : b.percent > 30 ? "battery.50" : "battery.25"
    }
    // Подпись «Заряд», а не «Мост»: серый значок читался как «мост не подключён», хотя связь — это первый значок.
    private var bridgeBatteryText: String { ble.bridgeBattery.map { "\($0.percent)%" } ?? "Заряд" }
    private var bridgeBatteryDot: Dot {
        guard ble.status.isReady, !ble.demoMode else { return .off }
        guard let b = ble.bridgeBattery else { return .off }
        return b.isLow ? .bad : b.percent < 35 ? .warn : .ok
    }

    // Стартовый датчик: связь с мостом и напряжение аккумулятора.
    private var sensorText: String {
        if let v = ble.sensorConfig?.battery, sensor == .ok { return String(format: "%.2f В", v) }
        return "Датчик"
    }
    private var sensorHealth: Dot {
        guard sensor == .ok, let v = ble.sensorConfig?.battery else { return sensor }
        return v < BLEManager.sensorLowVolts ? .bad : v < 3.6 ? .warn : .ok
    }

    // Радио между датчиками — по последней проверке.
    private var radioText: String {
        switch ble.radioCheck {
        case .idle: return "Радио"
        case .running: return "…"
        case .done(_, let level, _): return level == .good ? "Радио" : level == .weak ? "слабо" : "нет"
        case .stuck: return "сбой"
        }
    }
    private var radioDot: Dot {
        guard ble.status.isReady, !ble.demoMode else { return .off }
        switch ble.radioCheck {
        case .idle: return .off
        case .running: return .warn
        case .done(_, let level, _): return level == .good ? .ok : level == .weak ? .warn : .bad
        case .stuck: return .bad
        }
    }

    private func health(_ icon: String, _ caption: String, _ d: Dot) -> some View {
        VStack(spacing: 2) {
            Image(systemName: icon).font(.system(size: 17, weight: .semibold)).foregroundStyle(d.color)
            Text(caption).font(.system(size: 10, weight: .semibold)).foregroundStyle(d == .bad ? Theme.worst : Theme.secondary)
                .lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(minWidth: 38)
    }

    private func item(_ title: String, _ d: Dot) -> some View {
        HStack(spacing: 5) {
            Circle().fill(d.color).frame(width: 10, height: 10)
            Text(title).font(.footnote.weight(.semibold)).foregroundStyle(Theme.text)
        }
    }
}

// MARK: - «На трассе» на любой вкладке

/// Компактная строка над нижней панелью: кто на трассе и сколько едет. Касание — на «Тренировку».
struct OnCourseBar: View {
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var hub: HubController

    var body: some View {
        if !session.onCourse.isEmpty {
            Button { hub.tab = 0 } label: {
                TimelineView(.periodic(from: .now, by: 0.5)) { ctx in
                    HStack(spacing: 10) {
                        Image(systemName: "figure.skiing.downhill").foregroundStyle(Theme.accent)
                        Text("На трассе").font(.footnote.weight(.bold)).foregroundStyle(Theme.secondary)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 12) {
                                ForEach(session.onCourse) { s in
                                    Text(String(format: "%03d", s.bib)).font(.subheadline.weight(.heavy).monospacedDigit())
                                        .foregroundColor(Theme.text)
                                    + Text(" " + Self.status(crossedAt: s.crossedAt, now: ctx.date)).font(.subheadline.monospacedDigit())
                                        .foregroundColor(Theme.accent)
                                }
                            }
                        }
                    }
                    .padding(.horizontal, UI.medium).padding(.vertical, 9)
                    .background(Theme.cardHighlight)
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel("На трассе: " + session.onCourse.map { String($0.bib) }.joined(separator: ", "))
        }
    }

    static func elapsed(_ t: TimeInterval) -> String {
        let s = max(0, Int(t))
        return s >= 60 ? String(format: "%d:%02d", s / 60, s % 60) : "\(s) с"
    }

    /// Что показать рядом с номером: секунды с настоящего старта (датчик сообщил «Start»), а до него — «ждёт».
    /// Раньше до старта шли секунды с нажатия «СТАРТ»: это выглядело как время заезда, хотя датчики стояли на нулях.
    static func status(crossedAt: Date?, now: Date) -> String {
        crossedAt.map { elapsed(now.timeIntervalSince($0)) } ?? "ждёт"
    }
}

// MARK: - Пустое состояние с одним действием

struct EmptyAction: View {
    let text: String
    let button: String
    let systemImage: String
    let action: () -> Void

    var body: some View {
        VStack(spacing: UI.small) {
            Text(text).font(.subheadline).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            Button(action: action) { Label(button, systemImage: systemImage).font(.subheadline.weight(.semibold)) }
                .buttonStyle(.borderedProminent)
                .tint(Theme.accent)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, UI.small)
    }
}

// MARK: - Подсказка за значком «ⓘ»

/// Короткая подпись и значок: по касанию — полное пояснение.
struct InfoFooter: View {
    let short: String
    let full: String
    @State private var show = false

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Text(show ? full : short)
            Button { withAnimation { show.toggle() } } label: {
                Image(systemName: show ? "chevron.up.circle" : "info.circle")
            }
            .buttonStyle(.borderless)
            .accessibilityLabel(show ? "Скрыть пояснение" : "Подробнее")
        }
    }
}
