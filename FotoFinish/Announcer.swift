import SwiftUI
import AVFoundation
import AudioToolbox
import UIKit

/// Голосовые объявления: результат на финише, вызов на старт, отсчёт интервала старта.
/// Работают и в беззвучном режиме iPhone (звук идёт как у плеера), музыку приглушают.
final class Announcer {
    static let shared = Announcer()
    private let synth = AVSpeechSynthesizer()

    static var voiceOn: Bool { UserDefaults.standard.object(forKey: SettingKey.voice) as? Bool ?? false }
    static var callOn: Bool { UserDefaults.standard.object(forKey: SettingKey.voiceCall) as? Bool ?? true }
    static var beepsOn: Bool { UserDefaults.standard.object(forKey: SettingKey.intervalBeeps) as? Bool ?? true }

    func say(_ text: String, interrupt: Bool = false) {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio, options: [.duckOthers, .mixWithOthers])
        try? session.setActive(true)
        if interrupt { synth.stopSpeaking(at: .immediate) }
        let u = AVSpeechUtterance(string: text)
        u.voice = AVSpeechSynthesisVoice(language: "ru-RU")
        u.rate = 0.52
        synth.speak(u)
    }

    /// «31 и 25», «1 мин 2 и 05» — сотые без округления, как в протоколе FIS.
    static func timeWords(_ s: Double) -> String {
        let cs = Int((s * 100 + TimeParser.slackCS).rounded(.down))
        let m = cs / 6000, sec = (cs % 6000) / 100, h = cs % 100
        let tail = String(format: "%02d", h)
        return m > 0 ? "\(m) мин \(sec) и \(tail)" : "\(sec) и \(tail)"
    }

    static func placeWords(_ p: Int) -> String {
        let ordinals = ["первое", "второе", "третье", "четвёртое", "пятое", "шестое", "седьмое", "восьмое", "девятое", "десятое"]
        return p <= ordinals.count ? ordinals[p - 1] + " место" : "место \(p)"
    }

    /// «Номер 12. 31 и 25. Второе место.»
    static func resultText(_ r: RaceResult, place: Int?) -> String {
        var parts: [String] = []
        if let b = r.athlete { parts.append("Номер \(b)") }
        if let s = r.seconds {
            parts.append(timeWords(s))
            if let place { parts.append(place == 1 ? "лучшее время" : placeWords(place)) }
        } else {
            switch r.text.uppercased() {
            case "DNF": parts.append("сошёл")
            case "DNS": parts.append("не стартовал")
            case "DSQ": parts.append("дисквалификация")
            default: parts.append(r.text)
            }
        }
        return parts.joined(separator: ". ")
    }

    func result(_ r: RaceResult, place: Int?) {
        guard Self.voiceOn else { return }
        say(Self.resultText(r, place: place), interrupt: true)
    }

    /// «На старт номер 7, Иванов Пётр».
    func call(_ bib: Int, name: String?) {
        guard Self.voiceOn, Self.callOn else { return }
        say("На старт номер \(bib)" + (name.map { ", \($0)" } ?? ""))
    }

    /// Отсчёт последних 5 секунд интервала и сигнал «можно стартовать».
    func beep(final: Bool) {
        guard Self.beepsOn else { return }
        AudioServicesPlaySystemSound(final ? 1052 : 1057)
        UIImpactFeedbackGenerator(style: final ? .heavy : .light).impactOccurred()
    }
}

/// Интервал старта соревнования: сколько осталось до следующего старта.
enum StartInterval {
    /// nil — интервал не задан или ещё никто не стартовал.
    static func secondsLeft(interval: Int?, lastStart: Date?, now: Date = Date()) -> Double? {
        guard let interval, interval > 0, let lastStart else { return nil }
        return lastStart.addingTimeInterval(Double(interval)).timeIntervalSince(now)
    }
}

/// Следит за интервалом старта: за 10 с — вызов следующего, 5…1 — короткие сигналы, 0 — длинный.
struct IntervalCaller: ViewModifier {
    let interval: Int?
    let lastStart: Date?
    let nextBib: Int?
    let name: (Int) -> String?
    @State private var lastSecond: Int?
    @State private var calledFor: Date?

    func body(content: Content) -> some View {
        content.onReceive(Timer.publish(every: 0.25, on: .main, in: .common).autoconnect()) { now in
            guard let interval, let left = StartInterval.secondsLeft(interval: interval, lastStart: lastStart, now: now),
                  left > -1 else {
                lastSecond = nil
                return
            }
            let sec = Int(left.rounded(.up))
            guard sec != lastSecond else { return }
            lastSecond = sec
            // Короткий интервал — вызов сразу после старта предыдущего, иначе за 10 с.
            let callAt = interval <= 6 ? interval : min(10, interval - 1)
            if sec <= callAt, sec > 0, calledFor != lastStart, let b = nextBib {
                calledFor = lastStart
                Announcer.shared.call(b, name: name(b))
            }
            if (1...5).contains(sec) { Announcer.shared.beep(final: false) }
            if sec == 0 { Announcer.shared.beep(final: true) }
        }
    }
}

extension View {
    func intervalCaller(interval: Int?, lastStart: Date?, next: Int?, name: @escaping (Int) -> String?) -> some View {
        modifier(IntervalCaller(interval: interval, lastStart: lastStart, nextBib: next, name: name))
    }
}
