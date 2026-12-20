import Foundation

// Всё, что касается разбора входящего потока, собрано здесь и не зависит
// от CoreBluetooth и SwiftUI, поэтому покрыто модульными тестами.

struct BridgeDevice: Identifiable, Equatable {
    var id: String { mac }
    let mac: String
    let rssi: Int
    let name: String
}

/// Состояние связи «мост ESP32 ⇄ датчик».
enum BridgeSensorState: Equatable {
    case unknown, connecting(String), connected(String), disconnected(String), paused(String)

    var title: String {
        switch self {
        case .unknown: return "Состояние моста уточняется…"
        case .connecting(let t): return "Мост ищет датчик \(t)…"
        case .connected(let t): return "Датчик подключён к мосту (\(t))"
        case .disconnected(let t): return "Мост ищет датчик \(t)…"
        case .paused(let t): return "Мост отключён от датчика \(t)"
        }
    }

    /// Датчик, к которому мост подключается (MAC-адрес или имя).
    var target: String? {
        switch self {
        case .unknown: return nil
        case .connecting(let t), .connected(let t), .disconnected(let t), .paused(let t):
            return t.isEmpty ? nil : t
        }
    }

    var isConnected: Bool {
        if case .connected = self { return true }
        return false
    }

    /// Мост ищет датчик или подключается к нему.
    var isSearching: Bool {
        switch self {
        case .connecting, .disconnected: return true
        default: return false
        }
    }
}

/// Запись из журнала результатов моста.
struct BridgeRecord: Equatable {
    let seq: Int
    /// Когда записано (nil — мост не знал время: телефон не передавал его с момента включения).
    let date: Date?
    let athlete: Int?
    let text: String
    /// Запись новее последней известной приложению (результат был пропущен, пока телефон был не на связи).
    var isNew = false
}

/// Служебная строка моста ESP32 (начинается с «@»).
enum BridgeMessage: Equatable {
    case state(BridgeSensorState)
    case scanStarted
    case scanFinished(Int)
    case device(BridgeDevice)
    case error(String)
    case ok(String)
    case authOK
    case authFailed
    case authRequired
    case record(BridgeRecord)
    case logged(Int, text: String? = nil)
    case logDone(count: Int, last: Int)
    /// `id` — адрес платы моста (новая прошивка), чтобы у каждого моста был свой счётчик журнала.
    case logInfo(last: Int, used: Int, total: Int, id: String?)
    case pong
    case wifiInfo(String)
    case pult(String)        // «@pult …» — события выносного стартового пульта
    case battery(BridgeBattery?)   // «@bat 3950mV [charging]» или «@bat none» (питание от USB)
    case operatorRequest(String?)  // роль оператора просит другой телефон (адрес); nil — запрос снят
    /// «@ts <мс>» — мост 2.8 перед каждой строкой датчика: когда она пришла на мост, по часам моста (мс с включения).
    case stamp(UInt64)
    /// «@warn …» — мост предупреждает (журнал не записал, связь с датчиком оборвалась, перезагрузка…).
    case warning(String)
    case other(String)

    static func parse(_ line: String) -> BridgeMessage? {
        guard line.hasPrefix("@") else { return nil }
        let parts = line.split(separator: " ", maxSplits: 3, omittingEmptySubsequences: true).map(String.init)
        guard let head = parts.first else { return nil }
        let arg1 = parts.count > 1 ? parts[1] : ""
        let tail = parts.count > 2 ? parts[2...].joined(separator: " ") : ""

        switch head {
        case "@state":
            switch arg1 {
            case "connected": return .state(.connected(tail))
            case "connecting": return .state(.connecting(tail))
            case "paused": return .state(.paused(tail))
            default: return .state(.disconnected(tail))
            }
        case "@scan":
            if arg1 == "start" { return .scanStarted }
            return .scanFinished(Int(parts.count > 2 ? parts[2] : "") ?? 0)
        case "@dev":
            guard parts.count >= 3 else { return .other(line) }
            return .device(BridgeDevice(mac: parts[1], rssi: Int(parts[2]) ?? -100,
                                        name: parts.count > 3 ? parts[3] : "?"))
        case "@pult":
            return .pult(String(line.dropFirst(5)).trimmingCharacters(in: .whitespaces))
        case "@operator":
            // «@operator request 192.168.4.5» — другой телефон просит роль оператора; «… request cancel» — запрос снят.
            guard arg1 == "request" else { return .other(line) }
            return .operatorRequest(tail == "cancel" || tail.isEmpty ? nil : tail)
        case "@err":
            return .error(String(line.dropFirst(4)).trimmingCharacters(in: .whitespaces))
        case "@ok":
            return .ok(String(line.dropFirst(3)).trimmingCharacters(in: .whitespaces))
        case "@auth":
            switch arg1 {
            case "ok": return .authOK
            case "fail": return .authFailed
            case "required": return .authRequired
            default: return .other(line)
            }
        case "@rec":
            let p = line.split(separator: " ", maxSplits: 4, omittingEmptySubsequences: true).map(String.init)
            guard p.count == 5, let seq = Int(p[1]), let ms = Int64(p[2]) else { return .other(line) }
            return .record(BridgeRecord(seq: seq,
                                        date: ms > 0 ? Date(timeIntervalSince1970: Double(ms) / 1000) : nil,
                                        athlete: Int(p[3]), text: p[4]))
        case "@logged":
            // «@logged N» (старая прошивка) или «@logged N <строка датчика>».
            let p = line.split(separator: " ", maxSplits: 2, omittingEmptySubsequences: true).map(String.init)
            guard let seq = Int(arg1) else { return .other(line) }
            return .logged(seq, text: p.count > 2 ? p[2] : nil)
        case "@log":
            guard arg1 == "done" else { return .other(line) }
            let p = line.split(separator: " ").map(String.init)
            return .logDone(count: p.count > 2 ? Int(p[2]) ?? 0 : 0, last: p.count > 3 ? Int(p[3]) ?? 0 : 0)
        case "@pong":
            return .pong
        case "@warn":
            return .warning(String(line.dropFirst(5)).trimmingCharacters(in: .whitespaces))
        case "@ts":
            guard let ms = UInt64(arg1) else { return .other(line) }
            return .stamp(ms)
        case "@bat":
            guard arg1 != "none", let mv = Int(arg1.replacingOccurrences(of: "mV", with: "")) else { return .battery(nil) }
            return .battery(BridgeBattery(millivolts: mv, charging: tail.contains("charging")))
        case "@wifi":
            return .wifiInfo(String(line.dropFirst(5)).trimmingCharacters(in: .whitespaces))
        case "@loginfo":
            let p = line.split(separator: " ").map(String.init)
            guard p.count >= 4 else { return .other(line) }
            return .logInfo(last: Int(p[1]) ?? 0, used: Int(p[2]) ?? 0, total: Int(p[3]) ?? 0,
                            id: p.count >= 5 ? p[4].uppercased() : nil)
        default:
            return .other(line)
        }
    }
}

/// Заряд аккумуляторов блока «Мост».
struct BridgeBattery: Equatable {
    var millivolts: Int
    var charging: Bool

    /// Примерный процент для Li-ion 3,0–4,2 В (без нагрузки — грубо, но для «пора заряжать» хватает).
    var percent: Int {
        let table: [(Int, Int)] = [(4150, 100), (4050, 90), (3970, 80), (3880, 65), (3800, 50),
                                   (3740, 40), (3680, 30), (3620, 20), (3550, 10), (3450, 5), (3300, 0)]
        if millivolts >= table[0].0 { return 100 }
        for i in 1..<table.count where millivolts >= table[i].0 {
            let (v1, p1) = table[i - 1], (v0, p0) = table[i]
            return p0 + (p1 - p0) * (millivolts - v0) / max(1, v1 - v0)
        }
        return 0
    }

    /// Пора заряжать: меньше ~15 % и не заряжается.
    var isLow: Bool { !charging && percent < 15 }

    var text: String {
        String(format: "%d%% · %.2f В", percent, Double(millivolts) / 1000) + (charging ? " · заряжается" : "")
    }
}

/// Прогноз заряда: сколько ещё проработают мост, пульт и телефон при нынешнем расходе.
/// По точкам «время — процент» за последние 2 часа считается наклон (наименьшие квадраты);
/// пока данных меньше 10 минут или заряд не упал хотя бы на 2 %, прогноза нет. На зарядке — тоже нет.
struct BatteryForecast {
    struct Sample: Equatable { let at: Date; let percent: Double }
    private(set) var samples: [String: [Sample]] = [:]
    private(set) var charging: Set<String> = []
    /// Не чаще одной точки в минуту на источник.
    static let minStep: TimeInterval = 60
    static let window: TimeInterval = 2 * 3600
    static let minSpan: TimeInterval = 10 * 60
    /// До какого процента считаем «хватит»: ниже техника начинает отключаться.
    static let floor: Double = 5

    mutating func record(_ key: String, percent: Double, charging isCharging: Bool, at: Date = Date()) {
        if isCharging { charging.insert(key); samples[key] = []; return }
        charging.remove(key)
        var list = samples[key] ?? []
        // Заряд вырос (поставили на зарядку и сняли, сменили аккумулятор) — считаем заново.
        if let last = list.last, percent > last.percent + 3 { list = [] }
        if let last = list.last, at.timeIntervalSince(last.at) < Self.minStep { return }
        list.append(Sample(at: at, percent: percent))
        list.removeAll { at.timeIntervalSince($0.at) > Self.window }
        samples[key] = list
    }

    /// Сколько часов осталось до `floor` %; nil — прогноза пока нет (мало данных, зарядка, заряд не падает).
    func hoursLeft(_ key: String) -> Double? {
        guard !charging.contains(key), let list = samples[key], list.count >= 3,
              let first = list.first, let last = list.last,
              last.at.timeIntervalSince(first.at) >= Self.minSpan,
              first.percent - last.percent >= 2 else { return nil }
        let xs = list.map { $0.at.timeIntervalSince(first.at) / 3600 }
        let ys = list.map(\.percent)
        let n = Double(list.count)
        let mx = xs.reduce(0, +) / n, my = ys.reduce(0, +) / n
        var num = 0.0, den = 0.0
        for i in xs.indices { num += (xs[i] - mx) * (ys[i] - my); den += (xs[i] - mx) * (xs[i] - mx) }
        guard den > 0 else { return nil }
        let perHour = -num / den
        guard perHour > 0.1 else { return nil }
        return max(0, min(24, (last.percent - Self.floor) / perHour))
    }

    /// «хватит примерно до 14:30 (≈ 3 ч)» или nil.
    func text(_ key: String, now: Date = Date()) -> String? {
        guard let h = hoursLeft(key) else { return nil }
        let f = DateFormatter(); f.dateFormat = "HH:mm"
        let until = f.string(from: now.addingTimeInterval(h * 3600))
        let span = h < 1 ? "≈ \(max(1, Int((h * 60).rounded()))) мин" : String(format: "≈ %.1f ч", h).replacingOccurrences(of: ".", with: ",")
        return "хватит примерно до \(until) (\(span))"
    }
}

/// Делит входящие байты на строки. Понимает CR, LF и CR+LF, UTF-8 и Windows-1251,
/// а также разлепляет служебную строку моста, приклеившуюся к ответу датчика.
struct LineSplitter {
    private(set) var buffer = Data()

    var hasPending: Bool { !buffer.isEmpty }

    /// Добавить байты, вернуть полностью принятые строки.
    mutating func append(_ data: Data) -> [String] {
        buffer.append(data)
        var out: [String] = []
        while let idx = buffer.firstIndex(where: { $0 == 0x0A || $0 == 0x0D }) {
            let line = Data(buffer[buffer.startIndex..<idx])
            buffer.removeSubrange(buffer.startIndex...idx)
            out += Self.lines(from: line)
        }
        return out
    }

    /// Выдать хвост без перевода строки (датчик может его не присылать).
    mutating func flush() -> [String] {
        let rest = buffer
        buffer.removeAll()
        return Self.lines(from: rest)
    }

    static func decode(_ data: Data) -> String {
        String(data: data, encoding: .utf8)
            ?? String(data: data, encoding: .windowsCP1251)
            ?? data.map { String(format: "%02X", $0) }.joined(separator: " ")
    }

    static func lines(from data: Data) -> [String] {
        guard !data.isEmpty else { return [] }
        let text = decode(data).trimmingCharacters(in: .whitespacesAndNewlines.union(.controlCharacters))
        guard !text.isEmpty else { return [] }
        return splitGluedBridgeLine(text)
    }

    private static let bridgeTokens = ["@state ", "@dev ", "@scan ", "@err ", "@ok ", "@auth ", "@help",
                                       "@rec ", "@logged ", "@log ", "@loginfo ", "@pong", "@wifi ",
                                       "@pult ", "@bat ", "@warn ", "@ts ", "@operator "]

    /// «12.345@state connected HC-06» → ["12.345", "@state connected HC-06"].
    static func splitGluedBridgeLine(_ text: String) -> [String] {
        var cut: String.Index?
        for token in bridgeTokens {
            var from = text.startIndex
            while let r = text.range(of: token, range: from..<text.endIndex) {
                if r.lowerBound > text.startIndex {
                    if cut == nil || r.lowerBound < cut! { cut = r.lowerBound }
                    break
                }
                from = text.index(after: r.lowerBound)
            }
        }
        guard let cut else { return [text] }
        let left = text[..<cut].trimmingCharacters(in: .whitespaces)
        let right = String(text[cut...])
        return (left.isEmpty ? [] : [left]) + splitGluedBridgeLine(right)
    }
}

// MARK: - Ответы датчика (по «Руководству по эксплуатации» и «Таблице команд» ФОТО-ФИНИШ.РФ v2.6)

/// Настройки датчика из ответа на запрос «?z»:
/// «z: !=0001_i=2-2_ver=3.3_b=1_Vbat=3.77_n=0_p=7_o=10_h=2_f=0_a=a_w=10,200,10_y=0_j=1_g=10,5,0_…».
struct SensorConfig: Equatable {
    var group: String?
    var number: Int?
    var total: Int?
    var version: String?
    var board: Int?
    var battery: Double?
    var mode: Int?
    var isAuto: Bool?
    var displayTime: Int?
    var external: Int?
    var segments: Int?
    var splits: Int?
    /// Тип контактов внешнего сенсора: 1 — нормально разомкнутые, 0 — нормально замкнутые.
    var contacts: Int?

    /// Датчик № 1 — «старт»: только на нём меняют режим, ставят время и дают «старт готов» (#T).
    var isStart: Bool { number == 1 }

    var roleTitle: String {
        guard let n = number, let t = total else { return "датчик" }
        if t == 1 { return "старт и финиш" }
        if n == 1 { return "СТАРТ" }
        if n == t { return "ФИНИШ" }
        return "промежуточный"
    }

    var idText: String? {
        guard let n = number, let t = total else { return nil }
        return "\(n) из \(t)"
    }

    var boardTitle: String? {
        switch board {
        case 0: return "нет"
        case 1: return "в конце цепочки"
        case 2: return "в начале цепочки"
        case 3: return "в начале и в конце"
        default: return nil
        }
    }

    static func parse(_ line: String) -> SensorConfig? {
        let t = line.trimmingCharacters(in: .whitespaces)
        guard t.lowercased().hasPrefix("z:") else { return nil }
        var c = SensorConfig()
        for field in t.dropFirst(2).split(separator: "_") {
            let kv = field.split(separator: "=", maxSplits: 1).map { $0.trimmingCharacters(in: .whitespaces) }
            guard kv.count == 2 else { continue }
            let v = kv[1]
            switch kv[0] {
            case "!": c.group = v
            case "i": if let id = parseID(v) { c.number = id.number; c.total = id.total }
            case "ver": c.version = v
            case "b": c.board = Int(v)
            case "Vbat": c.battery = Double(v.replacingOccurrences(of: ",", with: "."))
            case "p": c.displayTime = Int(v)
            case "o": c.external = Int(v)
            case "h": c.segments = Int(v)
            case "f": c.mode = Int(v)
            case "a": c.isAuto = v == "a"
            case "y": c.splits = Int(v)
            case "j": c.contacts = Int(v)
            default: break
            }
        }
        return c
    }

    /// «2-2» → (2, 2); номера 10–15 записываются буквами A–F.
    static func parseID(_ s: String) -> (number: Int, total: Int)? {
        let p = s.split(separator: "-").map(String.init)
        guard p.count == 2, let n = Int(p[0], radix: 16), let t = Int(p[1], radix: 16) else { return nil }
        return (n, t)
    }
}

/// Строка, присланная датчиком.
enum SensorReply: Equatable {
    /// «Fin: чч-мм-сс-hh» — время забега (hh — сотые доли секунды).
    case finish(seconds: Double)
    /// «Start n: гг/мм/дд чч-мм-сс» — спортсмен пересёк стартовый луч (или открыл калитку).
    case start(number: Int?)
    /// «t1:00:01:05:51» — время отрезка (если в системе больше двух датчиков).
    case split(index: Int, seconds: Double)
    case config(SensorConfig)
    case id(number: Int, total: Int)
    case battery(Double)
    case version(String)
    /// Тест радиоканала (#r): «Rssi:-88 Snr:9.00(2)» или «(1)Rssi:-89 Snr:9.00» — номер датчика, уровень, сигнал/шум.
    case radio(device: Int?, rssi: Int, snr: Double)
    case ok
    /// Датчик не может выполнить команду в своём положении (например, сменить режим не на «старте»).
    case invalidAction
    case err1, err2
    case other

    // Датчик с прошивкой 3.3 пишет итог как «Res: 00:00:10:43», отсечку — «Int 1: 00:00:10:43»
    // (проверено по журналу моста 18.11); в описании производителя — «Fin: 00-00-31-48» и «t1:…».
    private static let finRe = try! NSRegularExpression(
        pattern: #"^(?:fin|res)(?:\s*\d{1,3}(?=\s*:))?\s*:?\s*(\d{1,2})[-:.](\d{1,2})[-:.](\d{1,2})[-:.,](\d{1,3})"#, options: .caseInsensitive)
    private static let startRe = try! NSRegularExpression(pattern: #"^start\s*(\d+)?"#, options: .caseInsensitive)
    private static let splitRe = try! NSRegularExpression(
        pattern: #"^(?:t|int\s*)(\d+)\s*:\s*(\d{1,2})[-:.](\d{1,2})[-:.](\d{1,2})[-:.,](\d{1,3})"#, options: .caseInsensitive)

    private static let radioRe = try! NSRegularExpression(
        pattern: #"^(?:\((\d+)\))?\s*rssi\s*:\s*(-?\d+)\s*snr\s*:\s*(-?\d+(?:[.,]\d+)?)\s*(?:\((\d+)\))?"#,
        options: .caseInsensitive)

    static func parse(_ line: String) -> SensorReply {
        let t = line.trimmingCharacters(in: .whitespaces)
        let lower = t.lowercased()
        if let m = radioRe.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) {
            func g(_ i: Int) -> String? { Range(m.range(at: i), in: t).map { String(t[$0]) } }
            let device = (g(1) ?? g(4)).flatMap { Int($0) }
            return .radio(device: device, rssi: Int(g(2) ?? "") ?? -120,
                          snr: Double((g(3) ?? "").replacingOccurrences(of: ",", with: ".")) ?? 0)
        }
        if let g = groups(finRe, t), g.count == 4 {
            return .finish(seconds: clock(g))
        }
        // «Num 5 St: … Fin: …» (так строки разбирает программа производителя 3.0, мост их пересылает):
        // время заезда — после «Fin:», а не первое время в строке (это время старта по часам). 07.12.2026.
        if lower.hasPrefix("num"), let r = t.range(of: #"(?:fin|res)\s*\d{0,3}\s*:"#, options: [.regularExpression, .caseInsensitive]) {
            let tail = String(t[r.lowerBound...])
            if let g = groups(finRe, tail), g.count == 4 { return .finish(seconds: clock(g)) }
        }
        if let g = groups(splitRe, t), g.count == 5 {
            return .split(index: Int(g[0]) ?? 0, seconds: clock(Array(g[1...])))
        }
        if lower.hasPrefix("start"), let g = groups(startRe, t) {
            return .start(number: g.first.flatMap { Int($0) })
        }
        if let c = SensorConfig.parse(t) { return .config(c) }
        if lower.hasPrefix("i="), let id = SensorConfig.parseID(String(t.dropFirst(2))) {
            return .id(number: id.number, total: id.total)
        }
        if lower.hasPrefix("vbat") {
            let v = t.drop { $0 != "=" }.dropFirst().trimmingCharacters(in: .whitespaces)
            if let d = Double(v.replacingOccurrences(of: ",", with: ".")) { return .battery(d) }
        }
        if lower.hasPrefix("ver=") { return .version(String(t.dropFirst(4))) }
        switch lower {
        case "ok": return .ok
        case "invalid action": return .invalidAction
        case "err1": return .err1
        case "err2": return .err2
        default: return .other
        }
    }

    /// Номер из строки «Num 5 St: … Fin: …» — только для сверки с номером, который выбрало приложение.
    static func numLineBib(_ line: String) -> Int? {
        let t = line.trimmingCharacters(in: .whitespaces)
        guard let g = groups(numRe, t), let first = g.first else { return nil }
        return Int(first)
    }
    private static let numRe = try! NSRegularExpression(pattern: #"^num\s*(\d{1,3})\b"#, options: .caseInsensitive)

    /// чч, мм, сс, сотые → секунды.
    private static func clock(_ g: [String]) -> Double {
        let h = Double(g[0]) ?? 0, m = Double(g[1]) ?? 0, s = Double(g[2]) ?? 0
        let fracDigits = g[3].count
        let frac = (Double(g[3]) ?? 0) / pow(10, Double(fracDigits))
        return h * 3600 + m * 60 + s + frac
    }

    private static func groups(_ re: NSRegularExpression, _ s: String) -> [String]? {
        let range = NSRange(s.startIndex..., in: s)
        guard let m = re.firstMatch(in: s, range: range) else { return nil }
        return (1..<m.numberOfRanges).compactMap { i in
            Range(m.range(at: i), in: s).map { String(s[$0]) }
        }
    }
}

/// Задержка доставки строки датчика от моста до телефона (рывок Wi-Fi, повтор пакетов). Мост 2.8 шлёт «@ts <мс>»
/// перед каждой строкой датчика: когда она пришла на мост, по его часам. Часы моста и телефона не связаны, поэтому
/// у каждой строки «пришло на телефон − отметка моста» = постоянный сдвиг + задержка этой строки. Наименьший сдвиг
/// за 30 минут — доставка без задержки; задержка строки — её сдвиг минус наименьший. Ход часов моста и телефона
/// за 30 минут расходится на сотые доли секунды (кварц ±20 млн⁻¹).
/// Зачем: в последовательном старте финиш ищет «своего» по моменту старта = пришло − время заезда. Строка, опоздавшая
/// на 3–6 с, находила того, кто стартовал на эти секунды позже (стресс-проверка 08.12.2026: при стартах через 3–6 с —
/// до 10 % финишей чужому номеру, половина без пометки). Без отметок моста (прошивка до 2.8) задержка — 0, как раньше.
struct BridgeLineDelay {
    private var samples: [(at: Date, offset: TimeInterval)] = []
    private var lastMs: UInt64?
    private var pending: (ms: UInt64, at: Date)?
    static let window: TimeInterval = 1800

    /// Где хранить опорный сдвиг между запусками (nil — не хранить). Раньше после перезапуска приложения оценка
    /// начиналась заново, и если первой пришла пачка строк, задержанных рывком Wi-Fi, опора бралась с неё: задержка
    /// считалась нулевой, финиш искал старт на 9 с позже и доставался следующему номеру без пометки (стенд,
    /// «всё сразу» 3 часа, 08.12.2026).
    private let defaults: UserDefaults?
    private enum Keys {
        static let base = "bridgeDelay.base", ms = "bridgeDelay.lastMs", at = "bridgeDelay.at", ok = "bridgeDelay.confirmed"
        static let boot = "bridgeDelay.boot"
    }

    /// Какой мост и какое его включение дали опору: «адрес платы#номер включения» (из «@loginfo» и «@diag»).
    /// Опора — момент включения моста по часам телефона, у другого моста или после перезагрузки она другая.
    /// Раньше опора хранилась без адреса: запасной мост, включённый на 2 минуты позже основного, давал «задержку»
    /// 120 с у строк, пришедших без задержки, и оценка считалась надёжной — финиш сдвигался без пометки
    /// (аудит 08.12.2026). Теперь после каждого подключения прежняя опора отложена и возвращается, только когда
    /// мост назвал себя и это тот же мост в том же включении; до этого — только свежие строки.
    private var boot: String?
    /// Отложенные опоры по мостам: при возврате с запасного моста на основной его опора не теряется.
    private var held: [String: [(at: Date, offset: TimeInterval)]] = [:]

    init(defaults: UserDefaults? = nil) {
        self.defaults = defaults
        guard let d = defaults, let at = d.object(forKey: Keys.at) as? Date, Date().timeIntervalSince(at) < Self.window,
              let base = d.object(forKey: Keys.base) as? Double, let id = d.string(forKey: Keys.boot) else { return }
        // Подтверждённая опора восстанавливается подтверждённой (двумя отметками не из одной пачки), иначе — одной;
        // в оценку она вернётся, когда мост назовёт себя (`identified`).
        held[id] = d.bool(forKey: Keys.ok) ? [(at.addingTimeInterval(-Self.confirmSpread), base), (at, base)] : [(at, base)]
    }

    /// Связь с мостом (пере)установлена — возможно, это другой мост или он перезагрузился. Прежняя опора
    /// откладывается до `identified`.
    mutating func connected() {
        if !samples.isEmpty, let b = boot {
            held[b] = samples
            if held.count > 4, let oldest = held.min(by: { ($0.value.last?.at ?? .distantPast) < ($1.value.last?.at ?? .distantPast) })?.key {
                held[oldest] = nil
            }
        }   // опора без имени моста не откладывается: её не с чем будет сверить
        samples.removeAll(); boot = nil; lastMs = nil; pending = nil; lastTrusted = false
    }

    /// Мост назвал себя: адрес платы и номер включения. Тот же мост в том же включении — прежняя опора возвращается.
    mutating func identified(_ id: String, at now: Date = Date()) {
        if let b = boot, b != id { samples.removeAll() }   // сменился без нового подключения — свежие строки чужие
        if boot != id, let h = held[id] {
            samples = (h + samples).filter { now.timeIntervalSince($0.at) <= Self.window }
        }
        held[id] = nil
        boot = id
        // Имя моста сохраняется только вместе с его собственной опорой — в `lineArrived`. Раньше оно писалось
        // здесь сразу, а сохранённая опора оставалась от прежнего моста: закрыли приложение до первой строки
        // нового моста — после запуска чужая опора считалась его опорой и сдвигала финиш при разнице работы
        // мостов до 120 с (аудит 09.12.2026).
    }

    /// У последней строки была отметка, и опора подтверждена: хотя бы две строки пришли с одинаковым (в пределах
    /// `agree`) наименьшим сдвигом — значит, это сдвиг строки без задержки. Пока опора одна, она могла взяться
    /// с задержанной строки (первая после запуска приложения или перезагрузки моста — из пачки после рывка Wi-Fi).
    private(set) var lastTrusted = false
    static let agree: TimeInterval = 0.5
    /// Две подтверждающие строки должны прийти на телефон не одной пачкой: строки, застрявшие вместе в рывке Wi-Fi,
    /// приходят разом с почти одинаковой задержкой, и раньше две такие строки (0,5 с между ними на мосту) давали
    /// «надёжную» опору с задержкой 0 при настоящих 21 с (свойства задержки, 08.12.2026).
    static let confirmSpread: TimeInterval = 3
    /// Больше — не верим (сбой часов или отметка не от этой строки).
    static let maxDelay: TimeInterval = 120

    /// Пришла отметка моста — относится к следующей строке датчика.
    mutating func stamp(ms: UInt64, at now: Date) {
        // Мост перезапустился — его часы начались заново. Строки идут одним потоком по порядку, так что откат больше
        // полсекунды — перезапуск (раньше допуск был 5 с, и две перезагрузки моста подряд оставляли старую опору:
        // задержка считалась 24 с при настоящих 0,1 с — свойства задержки, 08.12.2026).
        if let last = lastMs, ms + 500 < last {
            if let b = boot { held[b] = nil }
            samples.removeAll(); boot = nil
            defaults?.removeObject(forKey: Keys.at); defaults?.removeObject(forKey: Keys.boot)
        }
        lastMs = ms
        pending = (ms, now)
    }

    /// Отметка относится к следующей строке датчика, сколько бы телефон ни был занят между ними: мост шлёт их
    /// одной записью, а каждую строку — со своей отметкой. Раньше срок был 1 с, и пачка журнала, занявшая телефон
    /// дольше, выбрасывала отметку живого финиша (аудит «после обрыва», 08.12.2026).
    static let pendingLife: TimeInterval = 60

    /// Пришла строка датчика: на сколько секунд она опоздала по пути мост → телефон (0 — нет отметки).
    /// Тем же путём — «@logged» строки, которая вживую не дошла: её отметка так и лежит неиспользованной.
    /// У последней строки была отметка моста: её момент прихода на мост известен.
    private(set) var lastStamped = false

    mutating func lineArrived(at now: Date) -> TimeInterval {
        lastStamped = false
        lastTrusted = false
        guard let p = pending else { return 0 }
        pending = nil
        guard now.timeIntervalSince(p.at) < Self.pendingLife else { return 0 }   // отметка не от этой строки
        lastStamped = true
        let offset = now.timeIntervalSince1970 - Double(p.ms) / 1000
        samples.removeAll { now.timeIntervalSince($0.at) > Self.window }
        if let m = samples.map({ $0.offset }).min(), abs(offset - m) > 3600 { samples.removeAll() }
        samples.append((now, offset))
        if samples.count > 300 { samples.removeFirst(samples.count - 300) }
        let base = samples.map { $0.offset }.min() ?? offset
        let near = samples.filter { $0.offset - base < Self.agree }.map(\.at)
        lastTrusted = near.count >= 2 && near.max()!.timeIntervalSince(near.min()!) >= Self.confirmSpread
        if let d = defaults {
            d.set(base, forKey: Keys.base); d.set(Double(p.ms), forKey: Keys.ms); d.set(now, forKey: Keys.at); d.set(lastTrusted, forKey: Keys.ok)
            // Опора без имени моста не хранится: после перезапуска её не с чем было бы сверить.
            if let b = boot { d.set(b, forKey: Keys.boot) } else { d.removeObject(forKey: Keys.boot) }
        }
        let delay = offset - base
        return delay > Self.maxDelay ? 0 : max(0, delay)
    }
}

/// Номер включения моста из «@ok diag … boot N …» (прошивка 2.1 и новее).
enum BridgeDiag {
    static func boot(_ text: String) -> Int? {
        let w = text.split(separator: " ")
        guard w.first == "diag", let i = w.firstIndex(of: "boot"), i + 1 < w.count else { return nil }
        return Int(w[i + 1])
    }
}

/// Время из ответа датчика: «Fin: 00-00-31-48» → 31.48 с, «00:12.345» → 12.345 с, «1:02,50» → 62.5 с.
enum TimeParser {
    /// «Sum: 00:00:52:08» челночного бега: последняя группа — сотые, раньше они терялись (живой датчик, 20.12.2026).
    private static let clock4 = try! NSRegularExpression(
        pattern: #"(?<!\d)(\d{1,2})[-:.](\d{1,2})[-:.](\d{1,2})[-:.,](\d{1,3})(?!\d)"#)
    private static let pattern = try! NSRegularExpression(
        pattern: #"\d+(?::\d+){0,2}[.,]\d+|\d+(?::\d+){1,2}"#)

    static func seconds(from line: String) -> Double? {
        if case .finish(let s) = SensorReply.parse(line) { return s.isFinite && s < Self.maxSeconds ? s : nil }
        let range = NSRange(line.startIndex..., in: line)
        if let m = clock4.firstMatch(in: line, range: range) {
            let g = (1...4).compactMap { Range(m.range(at: $0), in: line).map { String(line[$0]) } }
            if g.count == 4, let h = Double(g[0]), let min = Double(g[1]), let s = Double(g[2]), let f = Double("0." + g[3]) {
                let total = h * 3600 + min * 60 + s + f
                return total < Self.maxSeconds ? total : nil
            }
        }
        guard let m = pattern.firstMatch(in: line, range: range),
              let r = Range(m.range, in: line) else { return nil }
        let parts = line[r].replacingOccurrences(of: ",", with: ".").split(separator: ":")
        var total = 0.0
        for p in parts {
            guard let v = Double(p) else { return nil }
            total = total * 60 + v
        }
        // Мусор в эфире («99999999999999999999:00.50») проходил как время и ронял приложение при показе
        // (переполнение целого) — перекрёстный анализ 08.12.2026. Заезд дольше суток — не время.
        return total.isFinite && total < Self.maxSeconds ? total : nil
    }

    /// Больше суток время заезда не бывает.
    static let maxSeconds: Double = 86_400

    /// Показ не падает ни на каком числе: всё вне 0…сутки прижимается к границе.
    private static func safe(_ s: Double) -> Double { s.isFinite ? min(max(0, s), maxSeconds) : 0 }

    /// Запас при отбрасывании до сотых — только от ошибок вычислений с двоичными дробями (31,48 хранится как
    /// 31,4799999…), в сотых долях секунды. Было 0,001 сотой (0,00001 с): время с поправкой хода часов у самой границы
    /// сотой поднималось вверх — 18,6099 → «18.61» вместо «18.60» по FIS, около 0,1 % значений (проверка 08.12.2026).
    /// Ошибки вычислений с сотыми — меньше 1e-9 сотой, запас 1e-5 их перекрывает с большим запасом.
    static let slackCS: Double = 0.00001

    /// Точное значение — для хранения и правки вручную: 12.345 → «12.345», 62.5 → «1:02.500».
    static func precise(_ s: Double) -> String {
        let ms = Int((safe(s) * 1000).rounded())
        let minutes = ms / 60000
        let rest = Double(ms % 60000) / 1000
        return minutes > 0 ? String(format: "%d:%06.3f", minutes, rest) : String(format: "%.3f", rest)
    }

    /// Для экрана и протоколов — сотые, как их отдаёт датчик: 31.48 → «31.48», 62.5 → «1:02.50».
    /// Тысячные (бывают только у времени, введённого вручную) отбрасываются без округления, как в FIS.
    static func format(_ s: Double) -> String {
        let cs = Int((safe(s) * 100 + Self.slackCS).rounded(.down))
        let minutes = cs / 6000
        let rest = cs % 6000
        return minutes > 0 ? String(format: "%d:%02d.%02d", minutes, rest / 100, rest % 100)
                           : String(format: "%d.%02d", rest / 100, rest % 100)
    }

    /// Среднее и медиана — расчётные величины, их округляем до сотых по правилам арифметики.
    static func rounded(_ s: Double) -> String {
        format((max(0, s) * 100).rounded() / 100)
    }

    /// Отставание: «+0.23».
    static func formatGap(_ s: Double) -> String {
        s < 0.005 ? "—" : "+" + format(s)
    }

    /// Скорость, км/ч.
    static func speed(distance meters: Double, seconds: Double) -> Double? {
        guard meters > 0, seconds > 0 else { return nil }
        return meters / seconds * 3.6
    }
}

/// Похожа ли строка датчика на результат забега (время).
enum ResultDetector {
    private static let timePattern = try! NSRegularExpression(pattern: #"\d+[:.,]\d{2}"#)

    static func looksLikeTime(_ line: String) -> Bool {
        // «Num … Fin: …» — не новый финиш: датчик может повторять ею последний результат (например, в ответ
        // на ?z), и второй финиш с тем же временем снял бы с трассы следующего. Номер из неё только сверяется
        // с уже записанным результатом (`ResultsStore.checkNumLine`). Аудит 07.12.2026.
        if line.trimmingCharacters(in: .whitespaces).uppercased().hasPrefix("NUM") { return false }
        switch SensorReply.parse(line) {
        case .finish(let s): return s.isFinite && s < TimeParser.maxSeconds
        case .other: break
        default: return false   // старт, отрезок, настройки, «Ok», «Vbat=…» — не результат
        }
        let upper = line.uppercased()
        if line.hasPrefix("@") || upper.hasPrefix("ERR") || upper.hasPrefix("TEST") { return false }
        let range = NSRange(line.startIndex..., in: line)
        // Похоже на время, но число абсурдное (мусор в эфире, больше суток) — не результат.
        return timePattern.firstMatch(in: line, range: range) != nil && TimeParser.seconds(from: line) != nil
    }

    /// Команды, на которые датчик отвечает числами, но это не результат.
    static func isServiceCommand(_ cmd: String) -> Bool {
        let c = cmd.lowercased()
        return c.hasPrefix("?") || ["#e", "#v", "#r"].contains(c) || c.hasPrefix("#d") || c.hasPrefix("#t") && c != "#t"
            || c.hasPrefix("#w") || c.hasPrefix("#p") || c.hasPrefix("#h") || c.hasPrefix("#!") || c.hasPrefix("#i")
    }
}


// MARK: - Выносной стартовый пульт

/// Событие пульта, пришедшее через мост строкой «@pult …».
enum PultEvent: Equatable {
    case online
    case offline
    case none                                   // мост ещё не видел пульт
    case status(online: Bool, millivolts: Int?, charging: Bool)
    case queued(bib: Int, seconds: Int)          // Q <номер> <сек>
    case removed(bib: Int)                       // X <номер>
    case countdownDone(bib: Int)                 // G <номер> — прозвучал «СТАРТ», ждём калитку
    /// `age` — сколько секунд назад был старт (пульт 2.2: «a<десятые>»; пульт хранит события, пока моста нет).
    case started(bib: Int, early: Bool, age: Double? = nil)          // S <номер> [early] [a<десятые>]
    case finished(bib: Int, result: String)      // F <номер> <результат>
    case dnf(bib: Int)                           // N <номер>
    case resync                                  // R — пульт нашёл мост и просит данные
    case courseReset                             // C — на пульте нажат «Сброс»: трасса очищена
    case command(String)                         // cmd #T — пульт отправил команду датчику
    case version(String)                         // V 2.1 06.12.2026 — версия прошивки пульта
    case course([PultQueueItem])                 // K 7:12 12:5 — кто на трассе у пульта, сек с пересечения (2.2)
    case other(String)

    static func parse(_ payload: String) -> PultEvent {
        let p = payload.split(separator: " ", omittingEmptySubsequences: true).map(String.init)
        guard let head = p.first else { return .status(online: false, millivolts: nil, charging: false) }
        func int(_ i: Int) -> Int? { p.count > i ? Int(p[i]) : nil }
        switch head {
        case "online", "offline":
            if p.count == 1 { return head == "online" ? .online : .offline }
            let mv = p.count > 1 ? Int(p[1].replacingOccurrences(of: "mV", with: "")) : nil
            return .status(online: head == "online", millivolts: mv, charging: p.contains("charging"))
        case "none": return .none
        case "Q": if let b = int(1) { return .queued(bib: b, seconds: int(2) ?? 0) }
        case "X": if let b = int(1) { return .removed(bib: b) }
        case "G": if let b = int(1) { return .countdownDone(bib: b) }
        case "S": if let b = int(1) {
            let age = p.dropFirst(2).first { $0.hasPrefix("a") }.flatMap { Double($0.dropFirst()) }.map { $0 / 10 }
            return .started(bib: b, early: p.contains("early"), age: age.flatMap { $0.isFinite && $0 >= 0 ? $0 : nil })
        }
        case "F": if let b = int(1) { return .finished(bib: b, result: p.count > 2 ? p[2...].joined(separator: " ") : "") }
        case "N": if let b = int(1) { return .dnf(bib: b) }
        case "R": return .resync
        case "C": return .courseReset
        case "cmd": return .command(p.dropFirst().joined(separator: " "))
        case "V": if p.count > 1 { return .version(p.dropFirst().joined(separator: " ")) }
        case "O": if let b = int(1) { return .other(String(format: "трасса пульта полна — № %03d убран из его списка", b)) }
        case "K":
            return .course(p.dropFirst().compactMap { item in
                let kv = item.split(separator: ":")
                guard kv.count == 2, let b = Int(kv[0]), b > 0, let sec = Int(kv[1]), sec >= 0 else { return nil }
                return PultQueueItem(bib: b, seconds: sec)
            })
        default: break
        }
        return .other(payload)
    }
}

struct PultQueueItem: Identifiable, Equatable {
    let bib: Int
    var seconds: Int
    var id: Int { bib }
}

struct PultResult: Identifiable, Equatable {
    let id = UUID()
    let bib: Int
    let result: String
    let date: Date
}

/// Что приложение знает о пульте.
struct PultState: Equatable {
    var known = false
    var online = false
    var millivolts: Int?
    var charging = false
    var queue: [PultQueueItem] = []
    var onCourse: [Int] = []
    var waitingGate: Int?
    /// Когда пульт дал сигнал «СТАРТ» (`waitingGate`): настройки датчика в эти секунды не шлём.
    var waitingGateAt: Date?
    /// Когда пульт заново нашёл мост (событие R): очередь в телефоне стёрта до её повторной присылки.
    var resyncAt: Date?
    var firmware: String?                       // версия прошивки пульта (пульт 2.1 и новее)
    var results: [PultResult] = []
    var events: [String] = []

    var batteryText: String? {
        guard let mv = millivolts, mv > 0 else { return nil }
        return String(format: "%.2f В", Double(mv) / 1000)
    }

    /// Применить событие пульта; возвращает строку для журнала событий.
    mutating func apply(_ e: PultEvent) -> String? {
        switch e {
        case .online: known = true; online = true; return "пульт на связи"
        case .offline: online = false; return "пульт пропал со связи"
        case .none: known = false; online = false; return nil
        case .status(let on, let mv, let ch):
            known = true; online = on; millivolts = mv; charging = ch; return nil
        case .queued(let b, let s):
            known = true
            if let i = queue.firstIndex(where: { $0.bib == b }) { queue[i].seconds = s } else { queue.append(PultQueueItem(bib: b, seconds: s)) }
            return "№\(b) в очереди, интервал \(s) с"
        case .removed(let b):
            queue.removeAll { $0.bib == b }
            if waitingGate == b { waitingGate = nil; waitingGateAt = nil }   // убран тот, кому дали «СТАРТ» — калитку больше не ждём
            return "№\(b) убран из очереди"
        case .countdownDone(let b):
            waitingGate = b; waitingGateAt = Date(); return "№\(b): сигнал СТАРТ, ждём калитку"
        case .started(let b, let early, _):
            queue.removeAll { $0.bib == b }
            if waitingGate == b { waitingGate = nil; waitingGateAt = nil }
            onCourse.removeAll { $0 == b }   // повторный старт того же номера (Classic) — без дубля, как у пульта
            onCourse.append(b)
            return early ? "№\(b) ушёл РАНО (до конца отсчёта)" : "№\(b) стартовал"
        case .finished(let b, let r):
            onCourse.removeAll { $0 == b }
            results.insert(PultResult(bib: b, result: r, date: Date()), at: 0)
            if results.count > 100 { results.removeLast() }
            return "№\(b) финиш \(r)"
        case .dnf(let b):
            onCourse.removeAll { $0 == b }
            results.insert(PultResult(bib: b, result: "DNF", date: Date()), at: 0)
            return "№\(b) сошёл"
        case .resync: known = true; online = true; queue.removeAll(); waitingGate = nil; waitingGateAt = nil; resyncAt = Date(); return "пульт подключился"
        case .courseReset: onCourse.removeAll(); waitingGate = nil; waitingGateAt = nil; return "сброс на пульте: трасса очищена"
        case .command(let c): return "пульт → датчик: \(c)"
        case .version(let v): known = true; firmware = v; return "прошивка пульта \(v)"
        case .course(let list):
            // Полный список «на трассе» пульта: он и делает пульт «занятым» (`pultBusy`). Раньше список только
            // показывался, и после переподключения пульта (особенно в шорт-треке и параллели, где телефон не заводит
            // этих спортсменов к себе) через 5 с пульт считался свободным — автоматический «#c» снимал его взвод
            // и очищал его трассу (аудит 08.12.2026).
            onCourse = list.map(\.bib)
            return list.isEmpty ? "пульт: на трассе никого" : "пульт: на трассе " + list.map { String(format: "%03d", $0.bib) }.joined(separator: ", ")
        case .other(let t): return t
        }
    }
}
