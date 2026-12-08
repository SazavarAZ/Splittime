import Foundation
import SwiftUI

// Резервное время и поправка хода часов датчика.
//
// Резервное время — второй, независимый канал, как у профессионального хронометража:
// телефон сам отмечает по своим часам, когда датчик сообщил старт и когда — финиш.
// Обе строки идут по одному пути (датчик → мост → телефон), задержки почти вычитаются,
// поэтому разница с временем датчика обычно в пределах полсекунды. Если больше — результат
// помечается «Проверить»: возможно, финиш достался не тому или луч сработал не от спортсмена.

enum BackupTime {
    /// Допуск сверки с датчиком, секунды: доставка строк по радио и мосту идёт ступеньками по ~0,5 с.
    static let tolerance: Double = 1.5

    /// Резервное время забега по часам телефона: от сообщения датчика о старте до сообщения о финише.
    static func runTime(crossedAt: Date?, finishedAt: Date) -> Double? {
        guard let crossedAt else { return nil }
        let t = finishedAt.timeIntervalSince(crossedAt)
        return t > 0 && t < 24 * 3600 ? t : nil
    }

    /// Расхождение заметное: допуск плюс 2% от времени (на длинных заездах доставка неровнее).
    static func isSuspicious(sensor: Double, backup: Double) -> Bool {
        abs(sensor - backup) > tolerance + 0.02 * backup
    }
}

/// Момент старта по часам датчика. Строка «Start n: гг/мм/дд чч-мм-сс» несёт время старта с точностью
/// до секунды. Часы датчика расходятся с телефоном (на 26.11 — на 13–15 с, и уходят на ~10 с в час),
/// поэтому их сдвиг относительно телефона оценивается по последним стартам: медиана «пришло − отметка»
/// за 4 минуты (до 6 стартов). Медиана включает и обычную задержку доставки, и среднюю долю секунды,
/// а опоздавшие строки в оценку не попадают. Строка, пришедшая больше чем на 1,5 с позже, чем должна,
/// получает момент старта по часам датчика — иначе финиш искал бы старт не там и доставался бы чужому
/// номеру. Точность — около ±1 с (в строке нет долей секунды); допуск сверки финиша — 2,5 с.
/// (Прежняя оценка по самой быстрой доставке при уходе часов давала ошибку до 1,5 с — нашёл тест 27.11.)
final class SensorStartClock {
    static let shared = SensorStartClock()

    private var samples: [(at: Date, offset: TimeInterval)] = []
    /// Последний известный сдвиг — на случай, когда за 4 минуты стартов не было.
    private var lastMedian: (at: Date, offset: TimeInterval)?
    static let window: TimeInterval = 240
    /// Сколько помнить сдвиг после последнего старта: часы датчика уходят до ~10 с в час, за 10 минут — до 1,7 с.
    static let fallbackWindow: TimeInterval = 600
    static let lateAfter: TimeInterval = 1.5

    private static let stampRe = try! NSRegularExpression(
        pattern: #"(\d{2})/(\d{2})/(\d{2})\s+(\d{1,2})-(\d{2})-(\d{2})"#)

    /// Время из строки старта (часы датчика; часовой пояс — телефона).
    static func stamp(of line: String) -> Date? {
        guard let m = stampRe.firstMatch(in: line, range: NSRange(line.startIndex..., in: line)) else { return nil }
        let v = (1...6).compactMap { Range(m.range(at: $0), in: line).flatMap { Int(line[$0]) } }
        guard v.count == 6 else { return nil }
        var c = DateComponents()
        c.year = 2000 + v[0]; c.month = v[1]; c.day = v[2]; c.hour = v[3]; c.minute = v[4]; c.second = v[5]
        return Calendar.current.date(from: c)
    }

    /// Опоздавшие подряд строки: если они опаздывают одинаково и пришли не одной пачкой, опоздания нет —
    /// сдвинулись часы датчика (сброс после замены батареи, установка времени) или прежняя оценка была неверной.
    private var lateRun: [(at: Date, offset: TimeInterval)] = []
    /// Строки, пришедшие с разницей больше чем столько, — не одна пачка после обрыва.
    static let runSpread: TimeInterval = 3
    /// Разброс сдвига у строк одной серии (в строке нет долей секунды).
    static let runAgree: TimeInterval = 1.2
    /// Расхождение больше этого — не опоздание строки, а другие часы датчика.
    static let clockReset: TimeInterval = 120

    /// Когда спортсмен на самом деле стартовал, по часам телефона.
    /// `learn: false` — время прихода оценено не телефоном (запись журнала моста по его часам): такая строка
    /// не входит в оценку сдвига. Раньше одна запись журнала, когда часы моста отставали (команда «@time» дошла
    /// с задержкой), давала неверный сдвиг на 4 с, и все следующие старты считались «опоздавшими» и получали
    /// момент на 4 с раньше — финиш доставался следующему номеру без пометки (сквозной стенд 08.12.2026).
    /// `trusted` — момент прихода строки на мост известен (отметка «@ts» с проверенной опорой): опоздать по Wi-Fi
    /// она не могла, и одинаковое «опоздание» двух таких строк — сдвиг часов датчика. Без этого нужно три строки
    /// подряд: две строки, по отдельности задержанные рывками Wi-Fi на похожее время, принимались за сдвиг часов,
    /// и следующие опоздавшие старты получали момент на секунды раньше (стенд, свойства часов датчика 08.12.2026).
    func crossing(line: String, receivedAt: Date, learn: Bool = true, trusted: Bool = false) -> Date {
        guard let stamp = Self.stamp(of: line) else { return receivedAt }
        let offset = receivedAt.timeIntervalSince(stamp)
        samples.removeAll { receivedAt.timeIntervalSince($0.at) > Self.window }
        lateRun.removeAll { receivedAt.timeIntervalSince($0.at) > Self.window }
        var median: TimeInterval?
        if !samples.isEmpty {
            let sorted = samples.map(\.offset).sorted()
            median = sorted.count % 2 == 1 ? sorted[sorted.count / 2]
                                           : (sorted[sorted.count / 2 - 1] + sorted[sorted.count / 2]) / 2
        } else if let last = lastMedian, receivedAt.timeIntervalSince(last.at) <= Self.fallbackWindow {
            median = last.offset
        }
        if let median {
            // Когда такая строка пришла бы при обычной доставке.
            let expected = stamp.addingTimeInterval(median)
            let late = receivedAt.timeIntervalSince(expected)
            if !learn { return late > Self.lateAfter ? expected : receivedAt }
            if abs(late) > Self.clockReset || late < -Self.lateAfter {
                // Часы датчика другие (сброшены), или строка пришла раньше, чем могла бы по оценке: задержка делает
                // строки только позже, значит, оценка завышена (часы датчика ушли вперёд или её сбили опоздавшие
                // строки) — прежняя оценка больше не годится, опора — эта строка (свойства часов датчика, 08.12.2026).
                samples.removeAll(); lateRun.removeAll()
            } else if late > Self.lateAfter {
                lateRun.append((receivedAt, offset))
                let offs = lateRun.map(\.offset)
                let spread = lateRun.last!.at.timeIntervalSince(lateRun.first!.at)
                guard lateRun.count >= (trusted ? 2 : 3), spread >= Self.runSpread, offs.max()! - offs.min()! <= Self.runAgree else {
                    if lateRun.count >= 2, offs.max()! - offs.min()! > Self.runAgree { lateRun = [lateRun.last!] }
                    return expected   // опоздала — не в оценку
                }
                // Несколько стартов подряд «опаздывают» одинаково — это новый сдвиг часов, а не опоздание.
                samples = lateRun; lateRun.removeAll()
                let sorted = samples.map(\.offset).sorted()
                lastMedian = (receivedAt, sorted[sorted.count / 2])
                return receivedAt
            } else {
                lateRun.removeAll()
            }
        } else if !learn {
            return receivedAt
        }
        samples.append((receivedAt, offset))
        if samples.count > 6 { samples.removeFirst(samples.count - 6) }
        let sorted = samples.map(\.offset).sorted()
        lastMedian = (receivedAt, sorted[sorted.count / 2])
        return receivedAt
    }

    func reset() { samples.removeAll(); lastMedian = nil; lateRun.removeAll() }
}

/// Поправка хода часов датчика. Замер 26.11.2026: датчик «Фото-финиш.рф» 3.3 считает
/// на 0,27 % длиннее реального времени (2680 миллионных). У всех спортсменов одинаково — места
/// не меняются, поэтому по умолчанию выключено.
enum ClockCorrection {
    static let key = "sensor.clockPPM"
    /// Измеренная поправка, миллионные доли (ppm).
    static let measuredPPM: Double = 2680

    static var ppm: Double {
        get { clamped(UserDefaults.standard.double(forKey: key)) }
        set { UserDefaults.standard.set(clamped(newValue), forKey: key) }
    }
    /// Поправка не больше ±2 % (20 000 ppm): поле ввода раньше принимало любое число — «2680000» давало
    /// отрицательное время у всех результатов (аудит 08.12).
    static func clamped(_ v: Double) -> Double { v.isFinite ? min(max(v, -20000), 20000) : 0 }

    static var isOn: Bool { ppm != 0 }

    /// Время датчика с поправкой — без округления до тысячных (только от шума вычислений, до миллиардных):
    /// показ и протоколы потом отбрасывают лишнее до сотых по FIS. Прежнее округление до тысячных перед
    /// отбрасыванием поднимало время на сотую: 30,00 → 29,9196 → 29,920 → «29,92» вместо «29,91» (проверка 08.12.2026).
    static func apply(_ seconds: Double, ppm: Double = ClockCorrection.ppm) -> Double {
        guard ppm != 0 else { return seconds }
        return (seconds * (1 - ppm / 1_000_000) * 1_000_000_000).rounded() / 1_000_000_000
    }
}

extension RaceResult {
    /// Время из строки как есть (без поправки) — для сверки записей между собой.
    var rawSeconds: Double? { TimeParser.seconds(from: text) }

    /// Поправка часов касается только времени, измеренного датчиком.
    var isSensorTime: Bool { !isManual && !isDemo && fromPult != true }

    /// Время для табло и протоколов: время датчика с поправкой хода часов, если она включена.
    var seconds: Double? {
        guard let s = rawSeconds else { return nil }
        return isSensorTime ? ClockCorrection.apply(s) : s
    }

    /// Резервное время расходится с датчиком больше допуска. Сверяется время с поправкой хода часов —
    /// то, что видят родители и протокол (раньше — строка датчика без поправки, аудит 08.12.2026).
    var backupMismatch: Bool {
        guard let b = backup, let s = seconds, isSensorTime else { return false }
        return BackupTime.isSuspicious(sensor: s, backup: b)
    }
}

/// Настройки: поправка хода часов и резервное время (тема «Часы и диагностика»).
struct TimingSettingsSection: View {
    @AppStorage(ClockCorrection.key) private var ppm: Double = 0
    @State private var text = ""

    var body: some View {
        Section {
            Toggle("Поправка хода часов датчика", isOn: Binding(
                get: { ppm != 0 },
                set: { ppm = $0 ? ClockCorrection.measuredPPM : 0; text = Self.format(ppm) }))
            if ppm != 0 {
                HStack {
                    Text("Датчик спешит на")
                    Spacer()
                    TextField("2680", text: $text)
                        .keyboardType(.numbersAndPunctuation)
                        .multilineTextAlignment(.trailing)
                        .frame(width: 90)
                        .onSubmit { if let v = Double(text.replacingOccurrences(of: ",", with: ".")), v.isFinite { ppm = ClockCorrection.clamped(v) } ; text = Self.format(ppm) }
                    Text("млн⁻¹").foregroundStyle(.secondary)
                }
                Text("30,00 с датчика → \(TimeParser.format(ClockCorrection.apply(30, ppm: ppm))) с")
                    .font(.caption.monospacedDigit()).foregroundStyle(.secondary)
            }
        } header: {
            Text("Точность времени")
        } footer: {
            Text("Замер 26.11: датчик считает на 0,27 % длиннее (2680 млн⁻¹) — на 30–40 с это 0,08–0,11 с, у всех одинаково. Места почти не меняются: лишь примерно одна пара из 370, различавшаяся на 0,01 с, после поправки совпадает по сотым и делит место. Поправка меняет только показ и протоколы; строка датчика хранится как есть, выключить можно в любой момент. Резервное время телефона пишется всегда: если оно расходится с датчиком больше чем на 1,5 с, у результата появляется отметка «Проверить».")
        }
        .onAppear { text = Self.format(ppm) }
    }

    private static func format(_ v: Double) -> String { v == v.rounded() ? String(Int(v)) : String(v) }
}
