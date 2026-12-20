import Foundation
import CoreBluetooth
import UIKit
import Network

struct DiscoveredDevice: Identifiable, Equatable {
    let id: UUID
    var name: String
    var rssi: Int
    var hasName: Bool
}

struct LogLine: Identifiable {
    enum Kind { case sent, received, info, error }
    let id = UUID()
    let date: Date
    let kind: Kind
    let text: String

    init(date: Date = Date(), kind: Kind, text: String) {
        self.date = date
        self.kind = kind
        self.text = text
    }
}

/// Журнал терминала по дням в «Документах». Файл есть только у дня, когда приложение писало строки.
struct SessionLog {
    var folder: URL

    static func documents() -> SessionLog {
        let base = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        return SessionLog(folder: base.appendingPathComponent("session-log", isDirectory: true))
    }

    func key(_ date: Date, calendar: Calendar = .current) -> String {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    func file(_ day: String) -> URL { folder.appendingPathComponent(day + ".txt") }

    func hasEntries(on date: Date) -> Bool { io.sync { fileSize(file(key(date))) > 0 } }

    /// Дни с непустым файлом, новые сверху. Дней без запуска нет.
    func days() -> [String] {
        io.sync {
            let urls = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.fileSizeKey])) ?? []
            return urls.compactMap { url -> String? in
                guard url.pathExtension == "txt" else { return nil }
                let day = url.deletingPathExtension().lastPathComponent
                guard day.count == 10, fileSize(url) > 0 else { return nil }
                return day
            }.sorted(by: >)
        }
    }

    func text(day: String) -> String { io.sync { read(day) } }

    func tail(day: String, maxLines: Int) -> [LogLine] {
        io.sync {
            let rows = read(day).split(separator: "\n", omittingEmptySubsequences: true)
            return rows.suffix(maxLines).compactMap { Self.parse(String($0), day: day) }
        }
    }

    func append(_ line: LogLine) {
        io.sync {
            try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let url = file(key(line.date))
            let row = (Self.format(line) + "\n").data(using: .utf8) ?? Data()
            if FileManager.default.fileExists(atPath: url.path), let handle = try? FileHandle(forWritingTo: url) {
                defer { try? handle.close() }
                try? handle.seekToEnd()
                try? handle.write(contentsOf: row)
            } else {
                try? row.write(to: url)
            }
        }
    }

    private func read(_ day: String) -> String {
        (try? String(contentsOf: file(day), encoding: .utf8)) ?? ""
    }

    /// Копия дня во временный файл для «Поделиться». Пустой день не отдаём.
    func export(day: String) -> URL? {
        let body = text(day: day)
        guard !body.isEmpty else { return nil }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Журнал_\(day).txt")
        guard (try? body.write(to: url, atomically: true, encoding: .utf8)) != nil else { return nil }
        return url
    }

    static func title(_ day: String) -> String {
        guard let date = dayStamp.date(from: day) else { return day }
        return dayTitle.string(from: date)
    }

    static func format(_ line: LogLine) -> String {
        let mark: String
        switch line.kind {
        case .sent: mark = "→"
        case .received: mark = "←"
        case .info: mark = "•"
        case .error: mark = "!"
        }
        return "\(clock.string(from: line.date)) \(mark) \(line.text.replacingOccurrences(of: "\n", with: " "))"
    }

    static func parse(_ row: String, day: String) -> LogLine? {
        guard row.count > 14 else { return nil }
        let time = String(row.prefix(12))
        let rest = row.dropFirst(13)
        guard let gap = rest.firstIndex(of: " ") else { return nil }
        let kind: LogLine.Kind
        switch String(rest[..<gap]) {
        case "→": kind = .sent
        case "←": kind = .received
        case "•": kind = .info
        case "!": kind = .error
        default: return nil
        }
        let text = String(rest[rest.index(after: gap)...])
        return LogLine(date: stamp.date(from: day + " " + time) ?? Date(), kind: kind, text: text)
    }

    private func fileSize(_ url: URL) -> Int {
        (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
    }

    private let io = DispatchQueue(label: "ru.fotofinish.session-log")

    private static let clock: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone.current
        f.dateFormat = "HH:mm:ss.SSS"
        return f
    }()
    private static let stamp: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone.current
        f.dateFormat = "yyyy-MM-dd HH:mm:ss.SSS"
        return f
    }()
    private static let dayStamp: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone.current
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()
    private static let dayTitle: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.timeZone = TimeZone.current
        f.dateFormat = "d MMMM yyyy"
        return f
    }()
}

enum LineEnding: String, CaseIterable, Identifiable {
    case crlf, lf, cr, none
    var id: String { rawValue }
    var title: String {
        switch self {
        case .crlf: return "CR+LF"
        case .lf: return "LF"
        case .cr: return "CR"
        case .none: return "Нет"
        }
    }
    var suffix: String {
        switch self {
        case .crlf: return "\r\n"
        case .lf: return "\n"
        case .cr: return "\r"
        case .none: return ""
        }
    }
}

enum LinkStatus: Equatable {
    case disconnected, connecting(String), ready(String), demo

    var isReady: Bool {
        switch self {
        case .ready, .demo: return true
        default: return false
        }
    }
    var title: String {
        switch self {
        case .disconnected: return "Не подключено"
        case .connecting(let n): return "Подключение к \(n)…"
        case .ready(let n): return "Подключено: \(n)"
        case .demo: return "Демо-режим"
        }
    }
}

/// Связь с датчиком через Bluetooth Low Energy (последовательный UART-канал).
final class BLEManager: NSObject, ObservableObject {
    @Published private(set) var bluetoothState: CBManagerState = .unknown
    @Published private(set) var isScanning = false
    @Published private(set) var devices: [DiscoveredDevice] = []
    @Published private(set) var status: LinkStatus = .disconnected
    @Published private(set) var log: [LogLine] = []
    private let sessionLog = SessionLog.documents()
    @Published private(set) var lastReceived: String = ""
    @Published private(set) var recentReceived: [String] = []

    // Мост ESP32
    @Published private(set) var bridgeState: BridgeSensorState = .unknown
    @Published private(set) var bridgeDevices: [BridgeDevice] = []
    @Published private(set) var bridgeScanning = false
    /// Роль этого телефона на мосту, когда телефонов несколько: команды датчику шлёт только оператор.
    enum BridgeRole { case unknown, operatorRole, observer }
    @Published private(set) var bridgeRole: BridgeRole = .unknown
    /// Сколько телефонов сейчас на мосту с паролем (0 — мост не сообщал: старая прошивка).
    @Published private(set) var bridgePhones = 0
    /// Наблюдатель: телефонов несколько, а оператор — другой. Команды датчику мост не примет.
    var isBridgeObserver: Bool { isBridge && bridgePhones > 1 && bridgeRole == .observer }
    /// Мост требует пароль, а он не задан или неверен.
    @Published private(set) var bridgeAuthFailed = false
    static let bridgeName = "FotoFinish-Bridge"
    static let defaultSensorName = "HC-06"

    /// Последняя команда, отправленная датчику (не мосту), и когда.
    private(set) var lastSensorCommand: (text: String, date: Date)?

    // MARK: Подключённый датчик

    /// Настройки датчика, к которому идут команды (ответ на «?z»). nil — ещё не известны.
    @Published private(set) var sensorConfig: SensorConfig?

    /// Ответ датчика на служебную команду (диагностика, время, настройки) — для показа прямо на экране.
    struct SensorAnswer: Identifiable, Equatable {
        let id = UUID()
        let date = Date()
        let command: String?
        let text: String
        let isError: Bool
    }
    @Published private(set) var sensorAnswers: [SensorAnswer] = []

    /// Спросить у датчика его настройки: номер в системе, группу, табло, режим.
    func requestSensorConfig(after delay: TimeInterval = 0) {
        DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
            guard let self, self.canSendToSensor, self.status.isReady else { return }
            self.send("?z")
        }
    }

    // MARK: Проверка радио между датчиками

    /// Проверка радио старт — финиш. Программа сама включает тест (#r) на несколько секунд,
    /// читает уровень сигнала и сама же останавливает тест сбросом (#c): оставленный тест
    /// не выключается, мешает связи моста с датчиком и сажает аккумулятор.
    enum RadioCheck: Equatable {
        case idle
        case running
        case done(text: String, level: RadioLevel, at: Date)
        /// Тест не остановился после трёх сбросов — датчик надо выключить и включить.
        case stuck
    }
    enum RadioLevel: Equatable { case good, weak, none }
    @Published private(set) var radioCheck: RadioCheck = .idle
    /// Идёт проверка радио (и пара секунд после неё, пока датчик выходит из теста): в это время
    /// датчик отвечает на «старт готов» отказом, поэтому «СТАРТ» на экране недоступен.
    @Published private(set) var radioBusy = false
    /// Идёт ли забег: сброс #c отменил бы его, поэтому во время забега проверку не делаем. Задаёт приложение.
    var raceInProgress: () -> Bool = { false }
    static let radioCheckSeconds: TimeInterval = 13
    private var radioSamples: [Int] = []
    private var radioLines = 0
    private var radioLastLineAt = Date.distantPast
    private var radioStopTries = 0
    private var radioStopping = false
    private var radioAutoDoneAt = Date.distantPast

    /// Оценка по собранным уровням (шкала из описания датчика: до −65 отлично, до −95 хорошо,
    /// до −105 средне, −106 и ниже — плохо). `lines` — сколько строк теста пришло вообще:
    /// «NO SIGNAL» без уровней — связи нет; ни одной строки — датчик на тест не ответил.
    static func radioVerdict(_ rssi: [Int], lines: Int) -> (text: String, level: RadioLevel) {
        guard let best = rssi.max() else {
            return lines > 0
                ? ("Нет связи между датчиками — проверьте, что второй включён и в той же системе", .none)
                : ("Проверка не прошла: датчик не ответил на тест. Нажмите «Проверить» ещё раз", .none)
        }
        if best >= -65 { return ("Связь отличная (\(best) дБм)", .good) }
        if best >= -95 { return ("Связь хорошая (\(best) дБм)", .good) }
        if best >= -105 { return ("Связь средняя (\(best) дБм)", .weak) }
        return ("Связь на пределе (\(best) дБм) — результаты могут теряться. Проверьте антенны и расположение датчиков", .weak)
    }

    /// Строка теста радиоканала: «Rssi:-88 Snr:9.00(2)», «(1)Rssi:NO», «(2)NO SIGNAL».
    static func isRadioTestLine(_ line: String) -> Bool {
        let l = line.lowercased()
        return l.contains("rssi") || l.contains("no signal")
    }

    /// Проверить радио один раз. Ничего не делает во время забега и если проверка уже идёт.
    func runRadioCheck() {
        // Тест радио заканчивается сбросом (#c): пока пульт ведёт старты, он снял бы взвод пульта (07.12.2026).
        guard canSendToSensor, status.isReady, radioCheck != .running, !raceInProgress(), clockSync != .running,
              !pultHoldsSensor, !sensorSwitching else { return }
        radioSamples = []
        radioLines = 0
        radioStopTries = 0
        radioCheck = .running
        radioBusy = true
        if demoMode {
            DispatchQueue.main.asyncAfter(deadline: .now() + 1) { [weak self] in
                self?.radioCheck = .done(text: "Связь хорошая (-88 дБм)", level: .good, at: Date())
                self?.radioBusy = false
            }
            return
        }
        send(Cmd.radioTest, quiet: true)
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.radioCheckSeconds) { [weak self] in self?.finishRadioCheck() }
    }

    /// Проверка сама, один раз после подключения (не чаще раза в полчаса: связь с датчиком может переподключаться).
    func autoRadioCheckIfNeeded() {
        guard radioCheck == .idle || Date().timeIntervalSince(radioAutoDoneAt) > 1800 else { return }
        guard radioCheck != .running, radioCheck != .stuck, sensorConfig?.number == 1, (sensorConfig?.total ?? 0) >= 2 else { return }
        // Часы ставятся или сверяются — тест радио сорвал бы это; проверка пройдёт при следующем ответе датчика.
        guard !clockBusy else { return }
        // Пульт ведёт старты — проверка пройдёт при следующем ответе датчика, когда пульт освободится.
        guard !pultHoldsSensor, !sensorSwitching else { return }
        radioAutoDoneAt = Date()
        runRadioCheck()
    }

    private func finishRadioCheck() {
        guard radioCheck == .running else { radioBusy = false; return }
        let v = Self.radioVerdict(radioSamples, lines: radioLines)
        radioCheck = .done(text: v.text, level: v.level, at: Date())
        stopRadioTest()
        // Сброс отправлен — даём датчику пару секунд выйти из теста и только потом разрешаем «СТАРТ».
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in self?.radioBusy = false }
    }

    /// Остановить тест сбросом и убедиться, что строки теста больше не идут; иначе повторить (до трёх раз).
    private func stopRadioTest() {
        guard canSendToSensor, !raceInProgress(), !pultBusy else { radioStopping = false; return }
        radioStopping = true
        radioStopTries += 1
        let sentAt = Date()
        send(Cmd.reset, quiet: true)
        DispatchQueue.main.asyncAfter(deadline: .now() + 12) { [weak self] in
            guard let self else { return }
            if self.radioLastLineAt.timeIntervalSince(sentAt) > 2 {
                if self.radioStopTries < 3 { self.stopRadioTest() }
                else { self.radioStopping = false; self.radioCheck = .stuck }
            } else {
                self.radioStopping = false
                if self.radioCheck == .stuck { self.radioCheck = .idle }
            }
        }
    }

    /// Строка теста радио от датчика: во время проверки — собираем уровни; вне проверки — тест
    /// кто-то оставил включённым (терминал, другой телефон), останавливаем его.
    private func noteRadioTestLine(_ reply: SensorReply) {
        let previous = radioLastLineAt
        radioLastLineAt = Date()
        if radioCheck == .running {
            radioLines += 1
            if case .radio(_, let rssi, _) = reply { radioSamples.append(rssi) }
            return
        }
        // Вторая строка подряд (не случайный хвост) и мы сейчас не останавливаем — глушим тест.
        if !radioStopping, Date().timeIntervalSince(previous) < 20 {
            radioStopTries = 0
            stopRadioTest()
        }
    }

    /// Датчик отказался принять старт: «Invalid action» в ответ на номер (#n…) или «старт готов» (#T).
    /// Экран старта показывает это судье — иначе спортсмен «ждёт старта», а датчик не взведён.
    struct StartRefusal: Equatable {
        let command: String
        let at: Date
        /// Команда не дошла до датчика (мост на двух платах: связь с датчиком только что оборвалась).
        var notDelivered = false
    }
    @Published private(set) var startRefusal: StartRefusal?
    func clearStartRefusal() { startRefusal = nil }

    /// Последняя команда, которую пульт отправил датчику («@pult cmd #T»), и когда.
    private(set) var lastPultCommand: (text: String, date: Date)?
    /// Датчик ответил отказом («Invalid action») на номер или «старт готов» от пульта: пульт считает старт
    /// взведённым, а датчик — нет, спортсмен уйдёт без времени. Раньше это видно не было (проверка 08.12.2026).
    @Published private(set) var pultStartRefusedAt: Date?
    func clearPultStartRefusal() { pultStartRefusedAt = nil }

    /// Отказ датчика относится к команде пульта: она — последняя из команд датчику и не старше 4 с.
    static func refusalIsPults(pult: (text: String, date: Date)?, phone: (text: String, date: Date)?, now: Date = Date()) -> Bool {
        guard let p = pult, now.timeIntervalSince(p.date) < 4 else { return false }
        let t = p.text.lowercased()
        guard t == "#t" || t.hasPrefix("#n") else { return false }
        return phone.map { $0.date < p.date } ?? true
    }

    /// Пульт слал датчику команду меньше 1,6 с назад — мост наш сброс (#c) не пропустит («датчик занят пультом»),
    /// и очищать трассу пульта тогда нельзя: пульт забыл бы, кто едет, а датчик продолжил бы отсчёт (08.12.2026).
    static func pultHoldsChannel(_ pult: (text: String, date: Date)?, now: Date = Date()) -> Bool {
        pult.map { now.timeIntervalSince($0.date) < 1.6 } ?? false
    }

    /// Часы датчика: поставлены ли они с этого телефона после подключения к датчику.
    enum ClockState: Equatable { case notSet, sending, set(Date), refused }
    @Published private(set) var clockState: ClockState = .notSet
    @Published private(set) var clockSettling = false
    private var clockRun = 0               // номер текущей попытки: отложенные шаги прежней не выполняются
    private var clockTry = 0
    private var clockDateRefused = false

    /// Сверка датчиков после установки времени. Время принимает только стартовый датчик, финишный берёт
    /// его у стартового по радио при сверке (#T). Раньше она случалась только при первом «СТАРТ», и до него
    /// на финише оставалось прежнее время (проверено на датчиках 04.12.2026: после «СТАРТ» время на финише
    /// сменилось). Теперь приложение само отправляет #T и через несколько секунд делает сброс (#c):
    /// взведённый старт без спортсмена оставлять нельзя.
    enum ClockSync: Equatable {
        /// Сверки не было — финиш возьмёт время при первом «СТАРТ».
        case idle
        case running
        /// Сверка отправлена и сброс сделан. Ответил ли финиш, датчик приложению не сообщает.
        case sent
        /// Датчик дважды отказал в сверке.
        case refused
    }
    @Published private(set) var clockSync: ClockSync = .idle
    private var clockSyncTry = 0

    /// Только что отправили датчику команду режима. Считаем, что он в этом режиме, и тут же
    /// перечитываем настройки: если датчик команду не принял, следующий старт отправит её снова.
    /// `sending` — сколько ещё уходят команды режима: настройки перечитываются после них.
    func assumeSensorMode(_ mode: Int, sending: TimeInterval = 0) {
        if var c = sensorConfig { c.mode = mode; sensorConfig = c }
        requestSensorConfig(after: 3 + sending)
    }

    /// Разобрать ответ датчика: запомнить настройки, показать ответ на служебную команду.
    private func noteSensorReply(_ line: String) {
        let reply = SensorReply.parse(line)
        // Ответ на дату (#d) и время (#tЧЧ.ММ.СС): «Ok» — принято, «Invalid action» — датчик отказал.
        if clockState == .sending, let last = lastSensorCommand, Date().timeIntervalSince(last.date) < 6 {
            let refused = reply == .invalidAction || reply == .err1 || reply == .err2
            if last.text.hasPrefix("#d") {
                if refused { clockDateRefused = true }
            } else if last.text.hasPrefix("#t"), last.text.count > 2 {
                if reply == .ok && !clockDateRefused { clockAccepted() }
                else if reply == .ok || refused { clockFailed() }
            }
        }
        if reply == .invalidAction, Self.refusalIsPults(pult: lastPultCommand, phone: lastSensorCommand) {
            pultStartRefusedAt = Date()
            addLog(.error, "датчик не принял команду пульта \(lastPultCommand?.text ?? "")")
        } else if reply == .invalidAction, let last = lastSensorCommand, Date().timeIntervalSince(last.date) < 4,
           last.text == Cmd.sync || last.text.lowercased().hasPrefix("#n") {
            // Сверка после установки часов — не старт спортсмена: карточку «Датчик не принял старт» не показываем.
            if clockSync == .running, last.text == Cmd.sync { clockSyncRefused() }
            else {
                startRefusal = StartRefusal(command: last.text, at: Date())
                // Сама команда в отчёт не идёт: в «#n…» стоит стартовый номер.
                CrashReporting.note(.startRefused)
            }
        }
        switch reply {
        case .config(let c):
            sensorConfig = c
            ModeSetup.sensorReported(c)
            // Адрес стартового / финишного датчика — для настройки табло на обоих.
            if isBridge, bridgeState.isConnected, let at = sensorLinkedAt,
               Date().timeIntervalSince(at) >= SensorAddresses.settleSeconds {
                SensorAddresses.remember(target: bridgeState.target, config: c)
            }
            checkSensorBattery()
            autoRadioCheckIfNeeded()
        case .id(let n, let t):
            var c = sensorConfig ?? SensorConfig()
            c.number = n; c.total = t
            sensorConfig = c
        case .battery(let v):
            var c = sensorConfig ?? SensorConfig()
            c.battery = v
            sensorConfig = c
            checkSensorBattery()
        case .version(let v):
            var c = sensorConfig ?? SensorConfig()
            c.version = v
            sensorConfig = c
        default: break
        }
        if Self.isRadioTestLine(line) { noteRadioTestLine(reply) }
        // Тест радиоканала идёт долго (датчики проверяются по очереди) — его строки показываем всегда.
        if case .radio = reply {
            sensorAnswers.insert(SensorAnswer(command: Cmd.radioTest, text: Self.explain(line, reply: reply, command: Cmd.radioTest),
                                              isError: false), at: 0)
            if sensorAnswers.count > 12 { sensorAnswers.removeLast() }
            return
        }
        // Ответ на служебную команду (за последние 8 с) показываем в настройках.
        guard let last = lastSensorCommand, Date().timeIntervalSince(last.date) < 8 else { return }
        let isAnswer: Bool
        switch reply {
        case .finish, .start, .split: isAnswer = false
        default: isAnswer = last.text != Cmd.sync || reply == .invalidAction
        }
        guard isAnswer else { return }
        let isError = reply == .invalidAction || reply == .err1 || reply == .err2
        sensorAnswers.insert(SensorAnswer(command: last.text, text: Self.explain(line, reply: reply, command: last.text),
                                          isError: isError), at: 0)
        if sensorAnswers.count > 12 { sensorAnswers.removeLast() }
    }

    /// Понятное пояснение к ответу датчика.
    static func explain(_ line: String, reply: SensorReply, command: String) -> String {
        switch reply {
        case .battery(let v):
            let state = v >= 3.6 ? "заряжен" : v > 3.3 ? "больше 50%" : "пора зарядить"
            return String(format: "Аккумулятор %.2f В — %@", v, state)
        case .version(let v): return "Версия прошивки датчика: \(v)"
        case .config(let c):
            return "Датчик: \(c.roleTitle)\(c.idText.map { " (\($0))" } ?? ""), система \(c.group ?? "?"), табло: \(c.boardTitle ?? "?")"
        case .id(let n, let t): return "Номер датчика в системе: \(n) из \(t)"
        case .radio(let device, let rssi, let snr):
            let quality = rssi >= -65 ? "отличный" : rssi >= -95 ? "хороший" : rssi >= -109 ? "слабый" : "нет связи"
            return String(format: "Радиосвязь%@: %d дБм, SNR %.1f — %@",
                          device.map { " с датчиком \($0)" } ?? "", rssi, snr, quality)
        case .ok: return "Датчик принял команду \(command)"
        case .invalidAction:
            if command.hasPrefix("#f") || command.hasPrefix("#d") || command.hasPrefix("#t") || command == Cmd.sync {
                return "Датчик отказался (Invalid action) выполнить \(command). Её принимает только стартовый датчик (СТАРТ, № 1) и только в покое: если идёт забег или тест радиоканала, нажмите «Сброс» (#c) и повторите."
            }
            return "Датчик отказался выполнить \(command) (Invalid action)"
        case .err1: return "Err1 — в команде \(command) недопустимый символ"
        case .err2: return "Err2 — в команде \(command) неверное количество символов"
        default: return line
        }
    }

    /// Вызывается для каждой строки от датчика (служебные строки моста сюда не попадают).
    var onSensorLine: ((String) -> Void)?

    // MARK: Заряд датчика
    /// Ниже этого напряжения аккумулятор датчика пора заряжать.
    static let sensorLowVolts = 3.45
    /// Аккумулятор подключённого датчика садится (по последнему ответу «Vbat»).
    var sensorBatteryLow: Bool {
        guard canSendToSensor, !demoMode, let v = sensorConfig?.battery else { return false }
        return v < Self.sensorLowVolts
    }
    private var sensorBatteryTimer: Timer?
    private var lastSensorLineAt = Date.distantPast
    /// Задержка строк датчика по пути мост → телефон (по отметкам «@ts» моста 2.8).
    private var lineDelay = BridgeLineDelay(defaults: .standard)
    /// Когда текущая строка датчика пришла на мост, по часам телефона: время прихода минус задержка доставки.
    /// Без отметок моста — время прихода на телефон. Читается в `onSensorLine`.
    private(set) var lineArrivedAt = Date()
    /// Строка датчика пришла без отметки моста (мост до 2.8) и пачкой — с другими строками сразу или следом за
    /// другой: момент её прихода — не момент на мосту, она могла опоздать на секунды (рывок Wi-Fi). Тогда точное
    /// совпадение финиша со стартом соседа ничего не доказывает (рой помех 08.12.2026: две строки после рывка —
    /// финиш досрочно стартовавшего уходил следующему номеру без пометки).
    private(set) var lineUnsure = false
    /// Момент прихода последней строки на мост известен (отметка «@ts» с подтверждённой опорой).
    var lineTrusted: Bool { lineDelay.lastTrusted }
    private var chunkSensorLines = 0
    private var prevSensorLineAt: Date?
    private var sensorLowWarned = false

    /// Раз в 5 минут спрашивать заряд датчика (#e) — только в паузе, когда датчик молчит
    /// больше 30 с: так опрос не мешает старту и финишу. В журнал не пишется.
    private func startSensorBatteryPolling() {
        sensorBatteryTimer?.invalidate()
        sensorBatteryTimer = Timer.scheduledTimer(withTimeInterval: 300, repeats: true) { [weak self] _ in
            self?.pollSensorBattery()
        }
    }

    private func pollSensorBattery() {
        guard status.isReady, !demoMode else {
            if status == .disconnected { sensorBatteryTimer?.invalidate(); sensorBatteryTimer = nil }
            return
        }
        guard canSendToSensor, !raceInProgress(), Date().timeIntervalSince(lastSensorLineAt) > 30,
              Date().timeIntervalSince(lastSensorCommand?.date ?? .distantPast) > 30 else { return }
        send(Cmd.battery, quiet: true)
    }

    /// Пришло напряжение датчика — предупредить один раз, если садится.
    private func checkSensorBattery() {
        guard let v = sensorConfig?.battery else { return }
        if v < Self.sensorLowVolts, !sensorLowWarned {
            sensorLowWarned = true
            addLog(.error, String(format: "Аккумулятор датчика %.2f В — пора заряжать", v))
            UINotificationFeedbackGenerator().notificationOccurred(.warning)
        } else if v >= 3.6 {
            sensorLowWarned = false
        }
    }
    /// Заряд блока «Мост» (если у моста есть делитель на GPIO34). nil — нет данных или мост от USB.
    @Published private(set) var bridgeBattery: BridgeBattery?
    private var batteryTimer: Timer?
    private var lowBatteryWarned = false

    /// События выносного пульта — для очереди «На трассе» и протокола.
    var onPultEvent: ((PultEvent) -> Void)?

    // MARK: Журнал результатов моста

    /// Состояние журнала результатов на мосту ESP32.
    struct BridgeLogStatus: Equatable {
        var lastSeq = 0           // номер последней записи на мосту
        var usedBytes = 0
        var totalBytes = 0
        var syncing = false
        var received = 0          // записей получено при последней загрузке
        var imported = 0          // из них добавлено новых результатов
        var known = false         // мост ответил на @loginfo (прошивка с журналом)
    }
    @Published private(set) var bridgeLog = BridgeLogStatus()

    // MARK: Выносной стартовый пульт
    @Published private(set) var pult = PultState()
    /// Минимальный интервал от предыдущего старта до начала 5-секундного отсчёта — всем одинаковый.
    @Published var pultDefaultInterval: Int = UserDefaults.standard.object(forKey: "pult.defaultInterval") as? Int ?? 10 {
        didSet { UserDefaults.standard.set(pultDefaultInterval, forKey: "pult.defaultInterval") }
    }
    /// Свой интервал у номера (если задан).
    @Published private(set) var pultIntervals: [Int: Int] = BLEManager.loadPultIntervals()

    private static func loadPultIntervals() -> [Int: Int] {
        guard let data = UserDefaults.standard.data(forKey: "pult.intervals"),
              let dict = try? JSONDecoder().decode([String: Int].self, from: data) else { return [:] }
        return Dictionary(uniqueKeysWithValues: dict.compactMap { k, v in Int(k).map { ($0, v) } })
    }
    private func savePultIntervals() {
        let dict = Dictionary(uniqueKeysWithValues: pultIntervals.map { (String($0.key), $0.value) })
        UserDefaults.standard.set(try? JSONEncoder().encode(dict), forKey: "pult.intervals")
    }
    static func timeStamp() -> String {
        let f = DateFormatter(); f.dateFormat = "HH:mm:ss"; return f.string(from: Date())
    }

    /// Состояние пульта; очередь — только если пульт на связи и этот телефон ведущий (наблюдателю мост
    /// управлять пультом не даёт, в журнале копились «только у оператора»).
    func pultRefresh() {
        guard isBridge else { return }
        send("@pult")
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
            guard let self, self.pult.online, !self.isBridgeObserver else { return }
            self.send("@pult R")
        }
    }

    /// Пульт ведёт старты: на связи и у него очередь, ждёт калитку или кто-то на трассе. Пока так, датчик
    /// не трогаем служебными командами (часы, сверка, табло): их #c снял бы взвод пульта, а на время записи
    /// табло мост переключается на финишный датчик, и команды пульта ушли бы не туда.
    var pultBusy: Bool {
        guard pult.online else { return false }
        if !pult.queue.isEmpty || pult.waitingGate != nil || !pult.onCourse.isEmpty { return true }
        // Пульт заново нашёл мост: копия очереди в телефоне стёрта и ещё не пришла — 5 с считаем его занятым,
        // иначе «СТАРТ» открылся бы на его отсчёте (аудит 07.12.2026).
        if let at = pult.resyncAt, Date().timeIntervalSince(at) < Self.pultResyncHold { return true }
        return false
    }
    static let pultResyncHold: TimeInterval = 5
    /// Пульт хоть раз подключался к мосту. Пока нет — раздел «Выносной пульт» в настройках скрыт.
    static let pultSeenKey = "pult.seen"
    /// Пульт есть у этого моста или когда-то подключался: только тогда показываем пульт в интерфейсе
    /// (настройки, «Ещё», плитка «Тренировки», строка готовности). Пульт пока не сделан (08.12.2026).
    var pultInUse: Bool { pult.known || UserDefaults.standard.bool(forKey: Self.pultSeenKey) }

    /// Последнее предупреждение моста («@warn …») — карточка на экране тренировки, пока её не скроют.
    @Published var bridgeWarning: (text: String, at: Date)?

    /// Номер, которому пульт только что дал сигнал «СТАРТ» (ждёт калитку, не дольше `pultGateWindow`).
    var pultGateOpen: Int? {
        guard pult.online, !demoMode else { return nil }
        return Self.gateOpen(pult, now: Date())
    }
    static let pultGateWindow: TimeInterval = 10
    static func gateOpen(_ p: PultState, now: Date) -> Int? {
        guard let b = p.waitingGate, let at = p.waitingGateAt, now.timeIntervalSince(at) < pultGateWindow else { return nil }
        return b
    }

    /// Датчик меняет режим после сброса — «СТАРТ» и «Старт готов» закрыты.
    @Published private(set) var sensorSwitching = false

    /// Смена режима после сброса (#c): датчик ещё 2–3 с занят (проверено 25.11, см. `clockPauseAfterReset`),
    /// поэтому команды режима уходят через `clockSettle`; всё это время и до конца пачки «СТАРТ» закрыт —
    /// иначе пришедший следом #f сбросил бы только что взведённый старт (аудит 07.12.2026).
    /// Режим датчика на пустой трассе. Пока датчик держит прошлый результат, он отвечает на #f «Invalid action»,
    /// и режим молча не менялся (живой датчик, 20.12.2026) — поэтому сначала сброс.
    func applySensorMode(_ setup: [String], mode: Int) {
        send(Cmd.reset)
        sendModeAfterReset(setup, mode: mode)
    }

    func sendModeAfterReset(_ setup: [String], mode: Int?) {
        sensorSwitching = true
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.clockSettle) { [weak self] in
            guard let self else { return }
            if !setup.isEmpty { self.sendSequence(setup) }
            if let mode { self.assumeSensorMode(mode, sending: Cmd.span(setup)) }
            let tail: TimeInterval = Cmd.span(setup) + 0.5
            DispatchQueue.main.asyncAfter(deadline: .now() + tail) { [weak self] in self?.sensorSwitching = false }
        }
    }

    /// Пульт ведёт старты — телефон не шлёт датчику номер, «старт готов» и сброс: они сбили бы взвод пульта
    /// (аудит 07.12.2026: «СТАРТ» телефона и пульт оба слали #n/#T). В демо пульта нет.
    static func pultHoldsSensor(pultBusy: Bool, demo: Bool) -> Bool { pultBusy && !demo }
    var pultHoldsSensor: Bool { Self.pultHoldsSensor(pultBusy: pultBusy, demo: demoMode) }

    /// Трасса в телефоне очищена (конец тренировки, смена режима) — датчик тоже должен забыть, кто едет,
    /// иначе его финиш придёт в пустую трассу: без номера или текущему номеру телефона (07.12.2026).
    /// Только если на трассе кто-то был и стартом управляет этот телефон: наблюдателю, роли «Я смотрю»
    /// и при пульте, ведущем старты, сброс не шлём — он сбил бы чужой заезд.
    static func shouldResetAfterClearing(hadRiders: Bool, canSend: Bool, watching: Bool, pultBusy: Bool) -> Bool {
        hadRiders && canSend && !watching && !pultBusy
    }

    @discardableResult
    func resetAfterClearingCourse(hadRiders: Bool, watching: Bool) -> Bool {
        guard Self.shouldResetAfterClearing(hadRiders: hadRiders, canSend: canSendToSensor,
                                            watching: watching, pultBusy: pultBusy) else { return false }
        send(Cmd.reset)
        return true
    }

    /// Всем одинаковый интервал: свои интервалы номеров сбрасываются.
    func pultApplyToAll(_ seconds: Int) {
        pultDefaultInterval = seconds
        pultIntervals = [:]
        savePultIntervals()
        send("@pult Z \(seconds)")
    }
    func pultSetInterval(bib: Int, seconds: Int) {
        pultIntervals[bib] = seconds
        savePultIntervals()
        send("@pult I \(bib) \(seconds)")
    }
    func pultRemoveInterval(bib: Int) {
        pultIntervals[bib] = nil
        savePultIntervals()
        send("@pult I \(bib) \(pultDefaultInterval)")
    }
    func pultEnqueue(_ bib: Int) { send("@pult Q \(bib)") }
    func pultRemoveFromQueue(_ bib: Int) {
        pult.queue.removeAll { $0.bib == bib }
        send("@pult X \(bib)")
    }
    func pultClearEvents() { pult.events.removeAll() }

    /// Сколько номеров помещается в очередь пульта.
    static let pultQueueMax = 60
    /// Номеров в одной команде «L» (сообщение по радио — до 240 байт).
    static let pultListChunk = 40

    /// Номера стартового списка для очереди пульта: в порядке списка, без повторов, без № 999 (пробный заезд),
    /// без тех, кто на трассе, при добавлении — без тех, кто уже в очереди; не больше, чем поместится.
    static func pultStartList(_ bibs: [Int], replace: Bool, queue: [Int], onCourse: Set<Int>) -> [Int] {
        var seen = Set(replace ? [] : queue).union(onCourse)
        var out: [Int] = []
        let room = pultQueueMax - (replace ? 0 : queue.count)
        for b in bibs where b > 0 && b != TrialRun.bib && !seen.contains(b) {
            guard out.count < room else { break }
            seen.insert(b)
            out.append(b)
        }
        return out
    }

    /// Команды пульту 2.2: «L r …» (заменить очередь) или «L a …» (в конец), по 40 номеров; продолжение — «L a».
    static func pultListCommands(_ bibs: [Int], replace: Bool) -> [String] {
        stride(from: 0, to: bibs.count, by: pultListChunk).enumerated().map { n, start in
            let part = bibs[start..<min(start + pultListChunk, bibs.count)].map(String.init).joined(separator: " ")
            return "@pult L \(replace && n == 0 ? "r" : "a") \(part)"
        }
    }

    /// Пульт понимает «L» (2.2 и новее). Версию пульт сообщает сам («V 2.2 08.12.2026»).
    var pultTakesList: Bool { Self.versionAtLeast(pult.firmware, 2, 2) }

    /// «2.10 08.12.2026» не младше 2.2: версии сравниваются по частям, а не как дробь (2.10 как дробь — 2.1).
    static func versionAtLeast(_ text: String?, _ major: Int, _ minor: Int) -> Bool {
        guard let v = text?.split(separator: " ").first else { return false }
        let parts = v.split(separator: ".").map { Int($0) }
        guard let a = parts.first ?? nil else { return false }
        let b = parts.count > 1 ? (parts[1] ?? 0) : 0
        return a != major ? a > major : b >= minor
    }

    /// Стартовый список — в очередь пульта. Старый пульт — по одному номеру, как с клавиатуры, раз в 0,5 с
    /// (очередь моста к пульту — 16 сообщений). Возвращает, сколько номеров отправлено.
    @discardableResult
    func pultSendStartList(_ bibs: [Int], replace: Bool, onCourse: Set<Int>) -> Int {
        guard pult.online, !isBridgeObserver else { return 0 }
        let list = Self.pultStartList(bibs, replace: replace, queue: pult.queue.map(\.bib), onCourse: onCourse.union(pult.onCourse))
        guard !list.isEmpty || replace else { return 0 }
        if pultTakesList {
            let cmds = Self.pultListCommands(list, replace: replace)
            if replace { pult.queue.removeAll() }
            sendSequence(cmds.isEmpty ? ["@pult L r"] : cmds, interval: 0.4)
            if replace {
                // Копию очереди у себя очистили — через пару секунд спросить у пульта, что в ней на самом деле
                // (во время отсчёта пульт замену не принимает).
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4 * Double(max(1, cmds.count)) + 2) { [weak self] in
                    self?.send("@pult R")
                }
            }
        } else {
            var cmds: [String] = []
            if replace {
                cmds += pult.queue.map { "@pult X \($0.bib)" }
                pult.queue.removeAll()
            }
            cmds += list.map { "@pult Q \($0)" }
            sendSequence(cmds, interval: 0.5)
        }
        addLog(.info, "пульт: стартовый список — \(replace ? "замена очереди" : "в конец очереди"), номеров \(list.count)")
        return list.count
    }

    /// Отправить пульту общий интервал и свои интервалы номеров.
    /// Кто сейчас на трассе (номер и сколько секунд назад стартовал) — из приложения, для пульта.
    var pultCourse: (() -> [(bib: Int, seconds: Int)])?

    /// «@pult O 7:12 12:5» — список «на трассе» для пульта: пока связи не было, он пропустил старты и финиши.
    /// Сообщение по радио — до 240 байт: список «на трассе» не длиннее 200 символов. Не помещается —
    /// отбрасываются самые ранние старты (их, скорее всего, забыли снять); раньше хвост обрезался посреди записи
    /// («12:3» вместо «12:345»), и пульт получал неверное время (перепроверка 08.12.2026).
    static func pultCourseCommand(_ list: [(bib: Int, seconds: Int)]) -> String {
        var items = list.suffix(30).map { "\($0.bib):\(max(0, $0.seconds))" }
        while items.joined(separator: " ").count > 200 { items.removeFirst() }
        return (["@pult O"] + items).joined(separator: " ")
    }

    /// Номер финиша в протоколе не тот, что записал пульт: «W был стал» — поправить его последний финиш,
    /// затем «O …» — кто на трассе по данным телефона (иначе ошибка тянулась бы по очереди пульта дальше).
    func pultCorrectFinish(was: Int, now: Int) {
        guard pult.online, !isBridgeObserver, now > 0 else { return }
        send("@pult W \(was) \(now)")
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { [weak self] in self?.pushPultCourse() }
    }

    /// Список «на трассе» пульту уходит только после того, как пульт прислал свой («K», пульт 2.2) и телефон
    /// добавил к себе тех, кого не знал: раньше телефон, пропустивший старты (финишный iPad без связи), слал
    /// свой пустой или неполный список первым и стирал трассу пульта (аудит «после обрыва», 08.12.2026).
    /// Старый пульт «K» не шлёт — тогда через 3 с уходит список телефона, если он не пустой.
    private func pultPushIntervals() {
        guard !isBridgeObserver else { return }   // интервалы и «на трассе» пульту задаёт только ведущий
        var cmds = ["@pult Z \(pultDefaultInterval)"]
        cmds += pultIntervals.sorted { $0.key < $1.key }.map { "@pult I \($0.key) \($0.value)" }
        cmds.append("@pult R")   // попросить очередь и список «на трассе»
        sendSequence(cmds, interval: 0.3)
        let asked = Date()
        pultCourseAskedAt = asked
        pultCoursePush?.cancel()
        pultCoursePush = nil
        let wait = 0.3 * Double(cmds.count) + 3
        DispatchQueue.main.asyncAfter(deadline: .now() + wait) { [weak self] in
            guard let self, self.pultCourseAskedAt == asked, self.pultCoursePush == nil || self.pultCoursePush?.isCancelled == true
            else { return }   // «K» пришёл — список отдаётся после него
            self.pultCourseAskedAt = nil
            self.pushPultCourse()
        }
    }

    private var pultCourseAskedAt: Date?
    private var pultCoursePush: DispatchWorkItem?

    /// Отдать пульту «на трассе» по данным телефона. Пустой список не шлём: трассу пульта очищает только «Сброс».
    func pushPultCourse() {
        guard pult.online, !isBridgeObserver, let course = pultCourse?(), !course.isEmpty else { return }
        send(Self.pultCourseCommand(course))
    }

    /// Запись из журнала моста. Возвращает true, если она добавлена в протокол как результат.
    var onBridgeRecord: ((BridgeRecord) -> Bool)?
    /// Строка, только что полученная в реальном времени, записана в журнал моста под этим номером.
    /// Третий параметр — когда строка пришла на мост (по отметке «@ts», если живая строка не дошла и отметка цела).
    var onBridgeLogged: ((Int, String?, Date) -> Void)?

    /// Последняя запись журнала, которая уже есть у приложения (свой счётчик для каждого моста).
    private var syncedSeq: Int {
        get { syncKey.map { defaults.integer(forKey: $0) } ?? 0 }
        set { if let k = syncKey { defaults.set(newValue, forKey: k) } }
    }

    private var syncKey: String? {
        if let id = bridgeID { return "bridgeSeq.id." + id }
        if wifi != nil { return "bridgeSeq.wifi" }
        return peripheral.map { "bridgeSeq." + $0.identifier.uuidString }
    }

    /// Адрес платы моста из «@loginfo» (новая прошивка). У каждого моста свой счётчик журнала:
    /// два моста по очереди в одной сети Wi-Fi больше не путают, что уже загружено.
    private(set) var bridgeID: String?
    /// Ждём «@loginfo», чтобы узнать мост и только потом запросить его журнал.
    private var pendingLogRequest: Bool?

    /// Мост опознан: счётчик — по его адресу. Первый раз берём общий счётчик Wi-Fi / Bluetooth
    /// (это и был этот мост), чтобы не загружать журнал заново.
    private func identifyBridge(_ id: String) {
        let key = "bridgeSeq.id." + id
        if defaults.object(forKey: key) == nil {
            let old = wifi != nil ? "bridgeSeq.wifi" : peripheral.map { "bridgeSeq." + $0.identifier.uuidString }
            if let old, defaults.object(forKey: old) != nil {
                defaults.set(defaults.integer(forKey: old), forKey: key)
                defaults.removeObject(forKey: old)
            }
        }
        bridgeID = id
        identifyLineDelay()
    }

    /// Номер включения моста из «@diag»: вместе с адресом платы называет, от какого моста и включения опора
    /// задержки строк (запасной мост или перезагрузка — другая опора).
    private var bridgeBoot: Int?
    /// «@diag» запрошен приложением само (при подключении) — ответ не выводить в журнал связи.
    private var diagAuto = false

    private func identifyLineDelay() {
        if let id = bridgeID, let b = bridgeBoot { lineDelay.identified("\(id)#\(b)") }
    }

    /// Мост на связи (по Bluetooth или Wi-Fi): пароль, состояние, пропущенные результаты.
    fileprivate func bridgeBecameReady() {
        lineDelay.connected()   // может быть другой мост или он перезагрузился — прежняя опора ждёт «@loginfo» и «@diag»
        let pw = bridgePassword
        if !pw.isEmpty, pw == rejectedBridgePassword {
            // Этот пароль мост уже отверг: не повторять его при каждом переподключении — иначе телефон со старым
            // паролем копит неверные попытки, и мост блокирует вход всем, в том числе оператору (стенд 08.12.2026).
            bridgeAuthFailed = true
            addLog(.error, "мост не принял сохранённый пароль — введите новый: Настройки → Мост и связь → Пароль моста")
        } else if !pw.isEmpty {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
                self?.authRetried = true
                self?.send("@auth \(pw)")
            }
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { [weak self] in self?.send("@status") }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in self?.pultRefresh() }
        startBatteryPolling()
        startSensorBatteryPolling()
        // Без пароля сразу забираем пропущенное; с паролем — после «пароль принят».
        if pw.isEmpty {
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.4) { [weak self] in self?.syncBridgeLog() }
        }
    }

    /// Заряд моста: сразу и раз в минуту, пока есть связь с мостом.
    private func startBatteryPolling() {
        batteryTimer?.invalidate()
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.6) { [weak self] in self?.pollBattery() }
        batteryTimer = Timer.scheduledTimer(withTimeInterval: 60, repeats: true) { [weak self] _ in
            self?.pollBattery()
        }
    }

    private func pollBattery() {
        guard isBridge, case .ready = status, !demoMode else {
            if !isBridge || status == .disconnected { batteryTimer?.invalidate(); batteryTimer = nil; bridgeBattery = nil }
            return
        }
        send("@bat", quiet: true)
    }

    /// Передать мосту время и забрать результаты, пропущенные без связи (или всю историю).
    func syncBridgeLog(full: Bool = false) {
        guard isBridge, case .ready = status else { return }
        let ms = Int64(Date().timeIntervalSince1970 * 1000)
        bridgeLog.syncing = true
        bridgeLog.received = 0
        bridgeLog.imported = 0
        reloadingRestartedLog = false
        restartSyncTimeout()
        // Журнал запрашиваем после «@loginfo»: в нём адрес моста, а счётчик у каждого моста свой.
        pendingLogRequest = full
        sendSequence(["@time \(ms)", "@loginfo"], interval: 0.25)
        // Номер включения моста — для опоры задержки строк (прошивка 2.1 и новее; старая просто не ответит).
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in
            self?.diagAuto = true
            self?.send("@diag", quiet: true)
        }
        // Старая прошивка без «@loginfo»: через 2 с запрашиваем журнал по общему счётчику.
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in self?.requestPendingLog() }
    }

    private func requestPendingLog() {
        guard let full = pendingLogRequest else { return }
        pendingLogRequest = nil
        send("@log \(full ? 0 : syncedSeq)", quiet: true)
    }

    private var syncTimeout: DispatchWorkItem?
    private var oldFirmwareWarned = false
    /// Идёт повторная загрузка журнала, который начался заново (новая плата).
    private var reloadingRestartedLog = false

    /// Если мост перестал присылать записи (старая прошивка или связь пропала) — снять «загрузку».
    private func restartSyncTimeout() {
        syncTimeout?.cancel()
        let work = DispatchWorkItem { [weak self] in self?.bridgeLog.syncing = false }
        syncTimeout = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 10, execute: work)
    }

    /// Номер последней записи на мосту меньше уже полученного — значит, журнал начался заново.
    static func bridgeLogRestarted(bridgeLast: Int, synced: Int) -> Bool {
        synced > 0 && bridgeLast < synced
    }

    func clearBridgeLog() {
        bridgeCommand("@logclear")
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in self?.bridgeCommand("@loginfo") }
    }

    /// Подключены ли мы к мосту ESP32 (а не напрямую к BLE-датчику).
    var isBridge: Bool {
        if case .ready(let n) = status { return n.hasPrefix(Self.bridgeName) }
        if case .connecting(let n) = status { return n.hasPrefix(Self.bridgeName) }
        return false
    }

    /// Можно ли сейчас отправлять команды самому датчику.
    var canSendToSensor: Bool {
        switch status {
        case .demo: return true
        case .ready:
            guard isBridge else { return true }
            if bridgeAuthFailed || isBridgeObserver { return false }
            switch bridgeState {
            case .connected, .unknown: return true
            default: return false
            }
        default: return false
        }
    }

    /// Датчик на связи, но команды ему шлёт другой телефон (оператор).
    var observerBlocks: Bool { status.isReady && !bridgeAuthFailed && isBridgeObserver }

    /// Почему команды датчику сейчас недоступны (для подсказки в интерфейсе).
    var sensorUnavailableReason: String? {
        guard status.isReady, !canSendToSensor else { return nil }
        if bridgeAuthFailed { return "Мост защищён паролем. Введите его: Настройки → Мост и связь → Пароль моста." }
        if observerBlocks { return "На мосту несколько телефонов, датчиком управляет другой (оператор). Чтобы стартовать отсюда, нажмите «Стать оператором» — управление перейдёт к этому телефону." }
        return "Мост подключён, но датчик к нему ещё не подключился. Проверьте, что датчик включён и Bluetooth на нём мигает."
    }

    @Published var lineEnding: LineEnding {
        didSet { defaults.set(lineEnding.rawValue, forKey: Keys.lineEnding) }
    }
    @Published var autoReconnect: Bool {
        didSet { defaults.set(autoReconnect, forKey: Keys.autoReconnect) }
    }
    /// Пароль моста — в Связке ключей (не в обычных настройках приложения).
    @Published var bridgePassword: String {
        didSet {
            if bridgePassword.isEmpty { Keychain.delete(Self.bridgePasswordAccount) }
            else { Keychain.save(bridgePassword, account: Self.bridgePasswordAccount) }
        }
    }
    static let bridgePasswordAccount = "bridge.password"
    /// Пароль, который мост отверг («@auth fail»): сам его больше не шлём, пока пользователь не введёт другой.
    private var rejectedBridgePassword: String?

    /// Заводской пароль моста и его сети (BRIDGE_PASS_DEFAULT и WIFI_AP_PASS в прошивке).
    static let defaultBridgePassword = "skiliberty"

    /// Пароль из Связки ключей; старый, сохранённый в настройках, переносится туда и стирается.
    static func loadBridgePassword(defaults: UserDefaults) -> String {
        let old = defaults.string(forKey: Keys.bridgePassword)
        defaults.removeObject(forKey: Keys.bridgePassword)
        if let saved = Keychain.read(bridgePasswordAccount) { return saved }
        // Ничего не сохранено — заводской пароль моста (тот же, что в прошивке платы Б).
        guard let old, !old.isEmpty else { return defaultBridgePassword }
        Keychain.save(old, account: bridgePasswordAccount)
        return old
    }
    // MARK: Связь с мостом по Wi-Fi

    enum LinkKind: String { case ble, wifi }

    /// Как подключаться к мосту: Bluetooth или Wi-Fi.
    @Published var linkKind: LinkKind {
        didSet { defaults.set(linkKind.rawValue, forKey: Keys.linkKind) }
    }
    /// Адрес моста в Wi-Fi («192.168.4.1» в его собственной сети или адрес в сети роутера).
    @Published var wifiHost: String {
        didSet { defaults.set(wifiHost, forKey: Keys.wifiHost) }
    }
    static let wifiName = "FotoFinish-Bridge · Wi-Fi"

    private var wifi: WiFiLink?
    private var wifiEndpoint: NWEndpoint?
    private var wifiRetry: DispatchWorkItem?
    private var pingTimer: Timer?
    private var lastRx = Date()
    private var wifiHintShown = false

    var isWiFiActive: Bool { wifi != nil }

    /// Сколько записей журнала моста ещё не загружено в приложение.
    var bridgeLogPending: Int { bridgeLog.known ? max(0, bridgeLog.lastSeq - syncedSeq) : 0 }

    /// После демо — снова к мосту или датчику, которым пользовались.
    private func reconnectAfterDemo() {
        guard !switchingLink else { return }
        if linkKind == .wifi {
            connectWiFi()
        } else if autoReconnect, central.state == .poweredOn, let id = lastDeviceID,
                  let p = central.retrievePeripherals(withIdentifiers: [id]).first {
            peripherals[p.identifier] = p
            addLog(.info, "Переподключение к \(p.name ?? "последнему датчику")…")
            connect(peripheral: p)
        }
    }

    /// Подключиться к мосту по Wi-Fi (по адресу или к найденному через Bonjour).
    func connectWiFi(endpoint: NWEndpoint? = nil, quiet: Bool = false) {
        leaveDemoForNewLink()
        if let p = peripheral {
            central.cancelPeripheralConnection(p)
            peripheral = nil
            writeChar = nil
        }
        stopScan()
        closeWiFi()
        userDisconnected = false
        resetBridgeState()
        linkKind = .wifi
        wifiEndpoint = endpoint
        let link = WiFiLink()
        wifi = link
        wifiConnectStarted = Date()
        status = .connecting(Self.wifiName)
        let target = endpoint.map { "\($0)" } ?? wifiHost
        if !quiet { addLog(.info, "Подключение по Wi-Fi к \(target)…") }
        link.onData = { [weak self, weak link] data in
            guard let self, let link, link === self.wifi else { return }
            self.lastRx = Date()
            self.handleIncoming(data)
        }
        link.onState = { [weak self, weak link] state in
            guard let self, let link, link === self.wifi else { return }
            self.wifiStateChanged(state)
        }
        if let endpoint {
            link.connect(to: endpoint)
        } else {
            let (host, port) = WiFiLink.parse(wifiHost)
            link.connect(host: host, port: port)
        }
    }

    private func wifiStateChanged(_ state: WiFiLink.State) {
        switch state {
        case .ready:
            status = .ready(Self.wifiName)
            lastRx = Date()
            wifiHintShown = false
            addLog(.info, "Готово к работе: мост по Wi-Fi")
            startPing()
            bridgeBecameReady()
            UINotificationFeedbackGenerator().notificationOccurred(.success)
        case .waiting(let reason):
            if !wifiHintShown {
                wifiHintShown = true
                addLog(.error, "Мост по Wi-Fi недоступен (\(reason)). Подключите iPhone к сети «SplitTimeSBL»: Настройки → Wi-Fi.")
            }
            scheduleWiFiRetry(after: 2)
        case .failed(let reason):
            if !wifiHintShown {
                wifiHintShown = true
                addLog(.error, "Wi-Fi: \(reason)")
            }
            scheduleWiFiRetry(after: 3)
        case .closed:
            if case .ready = status {
                addLog(.error, "Связь с мостом по Wi-Fi потеряна — переподключаюсь")
                CrashReporting.note(.bridgeLost)
            }
            scheduleWiFiRetry(after: 2)
        }
    }

    private func scheduleWiFiRetry(after seconds: Double) {
        stopPing()
        resetBridgeState()
        guard !userDisconnected, linkKind == .wifi, !demoMode else {
            closeWiFi()
            if status != .demo { status = .disconnected }
            return
        }
        status = .connecting(Self.wifiName)
        wifiRetry?.cancel()
        let endpoint = wifiEndpoint
        let work = DispatchWorkItem { [weak self] in self?.connectWiFi(endpoint: endpoint, quiet: true) }
        wifiRetry = work
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds, execute: work)
    }

    private func closeWiFi() {
        wifiRetry?.cancel()
        stopPing()
        wifi?.onState = nil
        wifi?.onData = nil
        wifi?.cancel()
        wifi = nil
    }

    /// Раз в 5 секунд «@ping»: мост отвечает «@pong». Тишина 30 секунд — связь пропала
    /// (пока мост ищет датчик, ответы могут задерживаться на несколько секунд).
    private func startPing() {
        stopPing()
        pingTimer = Timer.scheduledTimer(withTimeInterval: 5, repeats: true) { [weak self] _ in
            guard let self, let wifi = self.wifi, wifi.isReady else { return }
            if Date().timeIntervalSince(self.lastRx) > 30 {
                self.addLog(.error, "Мост не отвечает по Wi-Fi — переподключаюсь")
                self.closeWiFi()
                self.linkKind = .wifi
                self.scheduleWiFiRetry(after: 1)
                return
            }
            wifi.send(Data("@ping\r\n".utf8))
        }
    }

    private func stopPing() {
        pingTimer?.invalidate()
        pingTimer = nil
    }

    @Published var demoMode = false {
        didSet {
            guard demoMode != oldValue else { return }
            demoGeneration += 1
            cancelDemoRuns()
            if demoMode {
                disconnect()
                status = .demo
                sensorConfig = SensorConfig.parse("z: !=0001_i=1-2_ver=3.3_b=0_Vbat=3.92_p=6_o=1_h=2_f=0_a=h")
                addLog(.info, "Демо-режим включён: ответы датчика имитируются")
            } else if status == .demo {
                status = .disconnected
                sensorConfig = nil
                addLog(.info, "Демо-режим выключен")
                reconnectAfterDemo()
            }
        }
    }

    private enum Keys {
        static let lineEnding = "lineEnding"
        static let autoReconnect = "autoReconnect"
        static let lastDevice = "lastDeviceUUID"
        static let bridgePassword = "bridgePassword"
        static let linkKind = "linkKind"
        static let wifiHost = "wifiHost"
    }

    // Известные UART-профили BLE-модулей.
    private let preferredWrite: [CBUUID] = [
        CBUUID(string: "FFE1"),                                   // HM-10, JDY-xx, BT05, CC2541
        CBUUID(string: "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"),   // Nordic UART
        CBUUID(string: "49535343-8841-43F4-A8D4-ECBE34729BB3"),   // Microchip transparent UART
        CBUUID(string: "FFF2")
    ]
    private let ignoredServices: Set<CBUUID> = [CBUUID(string: "1800"), CBUUID(string: "1801"), CBUUID(string: "180A")]
    private static let restoreID = "ru.fotofinish.central"

    private let defaults = UserDefaults.standard
    private var central: CBCentralManager!
    private var peripherals: [UUID: CBPeripheral] = [:]
    private var peripheral: CBPeripheral?
    private var writeChar: CBCharacteristic?
    private var pendingServiceCount = 0
    private var userDisconnected = false
    private var splitter = LineSplitter()
    private var flushWork: DispatchWorkItem?
    private var scanStopWork: DispatchWorkItem?
    private var bridgeScanTimeout: DispatchWorkItem?
    private var authRetried = false
    private var restoredFromBackground = false

    override init() {
        lineEnding = LineEnding(rawValue: defaults.string(forKey: Keys.lineEnding) ?? "") ?? .crlf
        autoReconnect = defaults.object(forKey: Keys.autoReconnect) as? Bool ?? true
        bridgePassword = Self.loadBridgePassword(defaults: defaults)
        // По умолчанию — Wi-Fi: прошивка моста по умолчанию работает по Wi-Fi (LINK_WIFI 1).
        linkKind = LinkKind(rawValue: defaults.string(forKey: Keys.linkKind) ?? "") ?? .wifi
        wifiHost = defaults.string(forKey: Keys.wifiHost) ?? WiFiLink.defaultHost
        super.init()
        log = sessionLog.tail(day: sessionLog.key(Date()), maxLines: 1000)
        addLog(.info, "приложение запущено")
        central = CBCentralManager(delegate: self, queue: .main,
                                   options: [CBCentralManagerOptionRestoreIdentifierKey: Self.restoreID])
        // К мосту по Wi-Fi подключаемся всегда: переключатель «Автоподключение к последнему датчику»
        // относится к Bluetooth-датчику. Остановить можно кнопкой «Отключиться».
        if linkKind == .wifi {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in self?.connectWiFi() }
        }
        // Вернулись в приложение или iPhone снова вошёл в сеть Wi-Fi — связь с мостом проверяем сразу,
        // а не ждём, пока её потерю заметит таймер (до 30 с «Подключено» при мёртвой связи).
        NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification,
                                               object: nil, queue: .main) { [weak self] _ in
            self?.refreshWiFiLink(reason: "возврат в приложение")
        }
        wifiPathMonitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            let up = path.status == .satisfied
            let cameUp = up && !self.wifiPathUp
            self.wifiPathUp = up
            if cameUp { self.refreshWiFiLink(reason: "iPhone снова в сети Wi-Fi") }
        }
        wifiPathMonitor.start(queue: .main)
    }

    private let wifiPathMonitor = NWPathMonitor(requiredInterfaceType: .wifi)
    private var wifiPathUp = false
    private var linkProbe: DispatchWorkItem?
    private var wifiConnectStarted = Date.distantPast

    /// Сразу восстановить связь с мостом по Wi-Fi: если соединения нет — подключиться без ожидания,
    /// если оно числится живым — спросить мост и, не получив ответа за 2,5 с, подключиться заново.
    /// Пока датчик к мосту не подключён, ждём 6 с: мост ищет датчик, и на время поиска (до 4 с) его радио
    /// Wi-Fi не слышит — ответ на «@ping» приходит с задержкой, а связь на самом деле жива.
    private func refreshWiFiLink(reason: String) {
        guard linkKind == .wifi, !userDisconnected, !demoMode else { return }
        guard let wifi, wifi.isReady else {
            // Попытка только что начата — не сбиваем её
            if self.wifi == nil || Date().timeIntervalSince(wifiConnectStarted) > 3 {
                connectWiFi(endpoint: wifiEndpoint, quiet: true)
            }
            return
        }
        let asked = Date()
        wifi.send(Data("@ping\r\n".utf8))
        linkProbe?.cancel()
        let work = DispatchWorkItem { [weak self] in
            guard let self, self.linkKind == .wifi, let link = self.wifi, link === wifi, self.lastRx < asked else { return }
            self.addLog(.info, "Мост не ответил (\(reason)) — подключаюсь заново")
            self.connectWiFi(endpoint: self.wifiEndpoint, quiet: true)
        }
        linkProbe = work
        let wait: Double = bridgeState.isConnected ? 2.5 : 6
        DispatchQueue.main.asyncAfter(deadline: .now() + wait, execute: work)
    }

    var lastDeviceID: UUID? {
        defaults.string(forKey: Keys.lastDevice).flatMap(UUID.init(uuidString:))
    }

    // MARK: - Публичные действия

    func startScan() {
        guard central.state == .poweredOn else { return }
        devices.removeAll { $0.id != peripheral?.identifier }
        central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
        isScanning = true
        scanStopWork?.cancel()
        let work = DispatchWorkItem { [weak self] in
            self?.stopScan()
            self?.fallBackToWiFiIfNoBridge()
        }
        scanStopWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 15, execute: work)
    }

    /// Поиск по Bluetooth закончился, а моста нет: прошивка моста по умолчанию работает по Wi-Fi —
    /// пробуем подключиться по Wi-Fi сами (если iPhone в сети моста, подключение пройдёт).
    private func fallBackToWiFiIfNoBridge() {
        guard linkKind == .ble, peripheral == nil, !demoMode, !userDisconnected, wifi == nil else { return }
        if case .ready = status { return }
        guard !devices.contains(where: { $0.name.localizedCaseInsensitiveContains("FotoFinish") }) else { return }
        addLog(.info, "По Bluetooth мост не найден — пробую Wi-Fi (сеть «SplitTimeSBL»)")
        connectWiFi()
    }

    func stopScan() {
        scanStopWork?.cancel()
        scanStopWork = nil
        if central.isScanning { central.stopScan() }
        isScanning = false
    }

    func connect(_ device: DiscoveredDevice) {
        guard let p = peripherals[device.id] else { return }
        leaveDemoForNewLink()
        connect(peripheral: p)
    }

    /// Пользователь сам выбрал, куда подключаться: выйти из демо без автопереподключения к прежнему.
    private var switchingLink = false
    private func leaveDemoForNewLink() {
        guard demoMode else { return }
        switchingLink = true
        demoMode = false
        switchingLink = false
    }

    func disconnect() {
        userDisconnected = true
        if wifi != nil {
            closeWiFi()
            addLog(.info, "Отключено")
        }
        if let p = peripheral {
            central.cancelPeripheralConnection(p)
            addLog(.info, "Отключено")
        }
        peripheral = nil
        writeChar = nil
        resetBridgeState()
        if status != .demo { status = .disconnected }
    }

    func forgetDevice() {
        defaults.removeObject(forKey: Keys.lastDevice)
        disconnect()
    }

    /// Отправить команду (символы конца строки добавляются автоматически).
    /// Команды, начинающиеся с «@», обрабатывает мост ESP32 и на датчик не пересылает.
    func send(_ command: String, quiet: Bool = false) {
        let text = command.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        let toBridge = text.hasPrefix("@")
        let shown = Self.maskSecrets(text)

        if demoMode {
            addLog(.sent, shown)
            hapticTap()
            if !toBridge { lastSensorCommand = (text, Date()) }
            demoRespond(to: text)
            return
        }
        let wifiReady = wifi?.isReady == true
        guard case .ready = status, wifiReady || (peripheral != nil && writeChar != nil) else {
            addLog(.error, "Нет подключения — команда \(shown) не отправлена")
            hapticError()
            return
        }
        if !toBridge && !canSendToSensor {
            addLog(.error, "Мост не подключён к датчику — команда \(shown) не отправлена")
            hapticError()
            return
        }
        if text.lowercased() == "@scan" { markBridgeScanning() }
        // Пульт дал сигнал «СТАРТ» и ждёт калитку: настройка датчика сейчас сняла бы взвод, и спортсмен,
        // уже уходящий по сигналу, остался бы без строки «Start» (стенд прошивки пульта 08.12.2026).
        if !toBridge, Self.isSettingCommand(text), let bib = pultGateOpen {
            addLog(.error, String(format: "Пульт выпускает № %03d — настройка датчика %@ не отправлена, повторите через несколько секунд", bib, shown))
            hapticError()
            return
        }

        // Сброс датчика, пока пульт ведёт старты: снял бы его взвод и очистил его трассу («@pult C» ниже). Ни кнопки,
        // ни автоматика (часы, сверка, тест радио) его в это время не шлют — последняя защита для всех путей.
        // Сбросить можно на самом пульте: «C», держать 2 с (аудит 08.12.2026).
        if !toBridge, text.lowercased() == Cmd.reset, pultHoldsSensor {
            addLog(.error, "Пульт ведёт старты — сброс датчика не отправлен. Сбросить можно на пульте: «C», держать 2 с")
            hapticError()
            return
        }

        // Служебные команды мосту всегда с переводом строки: по Wi-Fi мост делит поток на строки.
        let ending = toBridge && lineEnding == .none ? "\r\n" : lineEnding.suffix
        guard let data = (text + ending).data(using: .utf8) else { return }
        if quiet {
            // Служебный опрос (заряд моста) — без записи в журнал и без вибрации.
            if wifiReady, let wifi { wifi.send(data) }
            else if let p = peripheral, let ch = writeChar {
                let type: CBCharacteristicWriteType = ch.properties.contains(.writeWithoutResponse) ? .withoutResponse : .withResponse
                p.writeValue(data, for: ch, type: type)
            }
            return
        }
        if wifiReady, let wifi {
            wifi.send(data)
        } else if let p = peripheral, let ch = writeChar {
            let type: CBCharacteristicWriteType = ch.properties.contains(.writeWithoutResponse) ? .withoutResponse : .withResponse
            let chunk = max(20, min(180, p.maximumWriteValueLength(for: type)))
            var offset = 0
            while offset < data.count {
                let end = min(offset + chunk, data.count)
                p.writeValue(data.subdata(in: offset..<end), for: ch, type: type)
                offset = end
            }
        }
        addLog(.sent, shown)
        if !toBridge { lastSensorCommand = (text, Date()) }
        if text.lowercased().hasPrefix("#n") || text.lowercased() == "#c" { startRefusal = nil }
        hapticTap()
        // Сброс датчика из приложения — пульт тоже очищает свой список «на трассе».
        if text.lowercased() == "#c", pult.online, !Self.pultHoldsChannel(lastPultCommand) {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { [weak self] in self?.send("@pult C") }
        }
        if !toBridge, Self.isSettingCommand(text) { holdPultForSettings() }
    }

    /// Команда настройки датчика (режим, авто/ручной, отсечки, номер датчика, дата и время…): после неё датчик
    /// ещё занят, и «Старт готов» (#T) пульта, пришедший следом, калитку не взводит (аудит 08.12.2026).
    /// С учётом регистра: «#t12.30.00» — время, а «#T» — «Старт готов».
    static func isSettingCommand(_ text: String) -> Bool {
        guard text.count >= 2, text.first == "#", let k = text.dropFirst().first else { return false }
        return "fahypoibw!jdt".contains(k)
    }

    /// Сколько секунд пульт не взводит старт после настройки датчика из приложения.
    static let pultSettingsHold = 3
    private var pultHoldSentAt: Date?
    private var pultHoldTail: DispatchWorkItem?

    /// Пульт ждёт: сразу с первой командой настройки и ещё раз после последней (пачку команд — одним «H»
    /// в начале и одним в конце). Пульт до 2.2 команду «H» пропускает. Наблюдателю пультом управлять нельзя.
    private func holdPultForSettings() {
        guard pult.online, !isBridgeObserver else { return }
        let cmd = "@pult H \(Self.pultSettingsHold)"
        if pultHoldSentAt.map({ Date().timeIntervalSince($0) > 1 }) ?? true {
            pultHoldSentAt = Date()
            send(cmd)
        }
        pultHoldTail?.cancel()
        let tail = DispatchWorkItem { [weak self] in
            guard let self, self.pult.online else { return }
            self.pultHoldSentAt = Date()
            self.send(cmd)
        }
        pultHoldTail = tail
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5, execute: tail)
    }

    /// Отправить несколько команд подряд с паузой между ними.
    func sendSequence(_ commands: [String], interval: TimeInterval = 0.4) {
        for (c, at) in zip(commands, Cmd.offsets(commands, interval: interval)) {
            DispatchQueue.main.asyncAfter(deadline: .now() + at) { [weak self] in
                self?.send(c)
            }
        }
    }

    /// Установить на датчике дату и время телефона.
    /// Время формируется в момент отправки и отправляется ровно на границе секунды.
    /// Дата и время телефона → стартовый датчик.
    /// Датчик принимает их только в покое: во время забега или теста радиоканала отвечает «Invalid action».
    /// После сброса (#c) и особенно после даты (#d) он занят ещё 2–3 с: проверено на датчике 25.11.2026 —
    /// время через 0,4–2 с после даты он отвергал, через 3 с и больше принимал. Поэтому паузы длинные.
    /// Если всё равно отказал (или не ответил) — ещё одна попытка.
    static let clockPauseAfterReset: TimeInterval = 2
    static let clockPauseAfterDate: TimeInterval = 4
    /// Сколько ждать, пока датчик выходит из теста радио, и сколько он занят после установки времени.
    static let clockSettle: TimeInterval = 3

    /// Через сколько секунд после даты отправить время: не раньше паузы и ровно на границе секунды.
    static func clockTimeDelay(now: TimeInterval) -> TimeInterval {
        (now + clockPauseAfterDate).rounded(.up) - now
    }

    /// Сколько ждать ответа финишного датчика на сверку (#T), прежде чем сделать сброс.
    static let clockSyncWait: TimeInterval = 5

    /// Нужна ли сверка после установки времени: в системе есть второй датчик (или её состав ещё не прочитан).
    static func clockSyncNeeded(sensors total: Int?) -> Bool { (total ?? 2) >= 2 }

    /// Часы ставятся или сверяются прямо сейчас: «СТАРТ» в это время датчик не примет.
    var clockBusy: Bool { clockState == .sending || clockSettling }

    func sendClock() {
        guard clockState != .sending else { return }
        // Сброс отменил бы забег.
        guard !raceInProgress() else {
            addLog(.error, "Время на датчик не ставлю: идёт забег")
            return
        }
        guard !pultBusy else {
            addLog(.error, "Время на датчик не ставлю: пульт ведёт старты — дождитесь пустой очереди и трассы")
            return
        }
        clockState = .sending
        clockSettling = false
        clockSync = .idle
        clockTry = 0
        runClock(waited: 0)
    }

    /// Связь с датчиком пропала или датчик сменили: часы снова «не поставлены», отложенные шаги отменяются.
    private func resetClock() {
        clockRun += 1
        clockState = .notSet
        clockSettling = false
        clockSync = .idle
    }

    private func runClock(waited: TimeInterval) {
        clockRun += 1
        let run = clockRun
        // Идёт тест радио (он сам включается после подключения) — дождаться, иначе датчик откажет.
        if radioBusy, waited < Self.radioCheckSeconds + 6 {
            clockStep(run, after: 1) { $0.runClock(waited: waited + 1) }
            return
        }
        clockDateRefused = false
        // Пока ждали тест радио, пульт мог начать старты или кто-то уехал: сброс снял бы взвод (аудит 08.12.2026).
        guard !raceInProgress(), !pultBusy else {
            clockState = .notSet
            clockSettling = false
            addLog(.error, "Время на датчик не ставлю: начались старты — поставьте, когда трасса и очередь пульта пусты")
            return
        }
        send(Cmd.reset)
        clockStep(run, after: Self.clockPauseAfterReset) { ble in
            ble.send(Cmd.date(Date()))
            ble.clockStep(run, after: Self.clockTimeDelay(now: Date().timeIntervalSince1970)) { ble in
                let moment = Date(timeIntervalSince1970: Date().timeIntervalSince1970.rounded())
                ble.send(Cmd.time(moment))
                // Ответа нет — связь пропала или датчик занят.
                ble.clockStep(run, after: 5) { $0.clockFailed() }
            }
        }
    }

    /// Следующий шаг — если установка часов ещё идёт (не оборвалась связь) и забег не начался.
    private func clockStep(_ run: Int, after delay: TimeInterval, _ body: @escaping (BLEManager) -> Void) {
        DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
            guard let self, self.clockRun == run, self.clockState == .sending else { return }
            if self.raceInProgress() { self.clockState = .refused; return }
            body(self)
        }
    }

    /// Датчик отказал или промолчал: первый раз повторяем сами, второй — показываем отказ.
    private func clockFailed() {
        clockRun += 1
        guard clockTry < 1 else { clockState = .refused; CrashReporting.note(.clockRefused); return }
        clockTry += 1
        let run = clockRun
        clockStep(run, after: Self.clockSettle) { $0.runClock(waited: 0) }
    }

    private func clockAccepted() {
        clockRun += 1
        clockState = .set(Date())
        clockSettling = true
        clockSync = .idle
        clockSyncTry = 0
        let run = clockRun
        // После времени датчик занят ещё несколько секунд — сверку отправляем после паузы.
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.clockSettle) { [weak self] in self?.startClockSync(run) }
    }

    /// Сверка (#T): финишный датчик берёт время у стартового. Не делаем её в демо, во время забега и теста
    /// радио и когда датчик в системе один — тогда всё как раньше: финиш возьмёт время при первом «СТАРТ».
    private func startClockSync(_ run: Int) {
        guard clockRun == run else { return }
        guard !demoMode, status.isReady, canSendToSensor, !raceInProgress(), !radioBusy, !pultBusy,
              Self.clockSyncNeeded(sensors: sensorConfig?.total) else {
            clockSettling = false
            return
        }
        clockSync = .running
        send(Cmd.sync)
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.clockSyncWait) { [weak self] in self?.finishClockSync(run) }
    }

    /// Финиш успел ответить — сброс: он снимает взвод старта. Без него первый, кто пересечёт стартовый луч,
    /// запустил бы секундомер без номера. Если связь оборвётся между #T и #c, датчик останется взведённым
    /// до следующего «СТАРТ» или «Сброс» — как после обычного «СТАРТ», на который никто не ушёл.
    private func finishClockSync(_ run: Int) {
        guard clockRun == run else { return }
        if clockSync == .running { clockSync = .sent }
        // Пульт за эти секунды мог дать старт — тогда сброса нет: он снял бы взвод и очистил трассу пульта.
        if status.isReady, canSendToSensor, !raceInProgress(), !pultBusy { send(Cmd.reset) }
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.clockPauseAfterReset) { [weak self] in
            guard let self, self.clockRun == run else { return }
            self.clockSettling = false
        }
    }

    /// Датчик отказал в сверке (ещё занят) или команда до него не дошла: одна повторная попытка.
    /// Сброс не нужен — датчик не взведён.
    private func clockSyncRefused() {
        clockRun += 1
        let run = clockRun
        guard clockSyncTry < 1 else {
            clockSync = .refused
            clockSettling = false
            CrashReporting.note(.clockSyncRefused)
            return
        }
        clockSyncTry += 1
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.clockSettle) { [weak self] in self?.startClockSync(run) }
    }

    /// Служебная команда мосту (не пересылается на датчик).
    /// Команды, которые задевают всех (смена датчика, поиск, сеть), мост при нескольких телефонах
    /// принимает только с « force» — и только от оператора: наблюдатель чужую гонку не оборвёт.
    func bridgeCommand(_ command: String) {
        let lower = command.lowercased()
        // «@admin <системный пароль> <команда>» — общая ли команда, решает сама команда.
        let core = lower.hasPrefix("@admin ")
            ? lower.split(separator: " ", maxSplits: 2).dropFirst(2).first.map(String.init) ?? "" : lower
        let shared = ["@connect", "@disconnect", "@forget", "@scan", "@logclear", "@setpass",
                      "@wifi sta", "@wifi ap", "@wifi appass"].contains { core.hasPrefix($0) }
        guard shared, bridgePhones > 1, !lower.hasSuffix(" force") else { send(command); return }
        if bridgeRole == .observer {
            addLog(.error, "На мосту несколько телефонов, оператор — другой. Сначала «Стать оператором».")
            Haptics.error()
            return
        }
        send(command + " force")
    }

    /// Попросить роль оператора (команды датчику). Если она у другого телефона, тот должен подтвердить.
    func becomeBridgeOperator() { send("@operator force") }

    /// Другой телефон просит роль оператора (его адрес в сети моста); nil — запроса нет.
    @Published var operatorRequest: String?

    /// Ход записи табло (#b) в оба датчика — см. Scoreboard.swift.
    @Published var scoreboardSync: ScoreboardSync = .idle
    /// Когда мост сообщил «датчик подключён». Сразу после переключения на другой датчик мост ещё ~1 с
    /// держит связь со старым, и его ответ приходит под новым адресом — первые секунды им не верим.
    var sensorLinkedAt: Date?

    /// На мосту уже идёт тренировка другого телефона — показать «Смотреть текущую / Новая тренировка».
    @Published var joinOffer = false
    private var joinOffered = false
    /// Адрес текущей тренировки на телефоне оператора (сессия тренера), который сообщил мост.
    @Published var sharedTraining: URL?
    /// Адрес своей тренировки для других телефонов — когда этот телефон стал оператором.
    var shareURLProvider: (@MainActor () -> String?)?
    /// Мост сообщил адрес тренировки ведущего телефона — наблюдатель берёт оттуда список спортсменов.
    var onSharedTraining: ((URL) -> Void)?
    private var leaderRosterTimer: Timer?

    /// Пока этот телефон наблюдатель, список ведущего перечитывается раз в минуту (там могли добавить спортсмена).
    private func restartLeaderRosterTimer() {
        leaderRosterTimer?.invalidate()
        leaderRosterTimer = nil
        guard sharedTraining != nil else { return }
        leaderRosterTimer = Timer.scheduledTimer(withTimeInterval: 60, repeats: true) { [weak self] _ in
            DispatchQueue.main.async {
                guard let self, self.bridgeRole == .observer, let url = self.sharedTraining else { return }
                self.onSharedTraining?(url)
            }
        }
    }

    /// Строка в журнал обмена (видна в «Терминале»).
    func note(_ text: String) { addLog(.info, text) }

    /// Ответ оператора на запрос роли: отдать или оставить себе.
    func answerOperatorRequest(allow: Bool) {
        operatorRequest = nil
        send(allow ? "@operator allow" : "@operator deny")
    }

    /// Последний датчик, к которому подключался мост (адрес или имя): после переподключения к мосту его
    /// состояние приходит не сразу, а «Переподключить» с именем HC-06 заменило бы на мосту выбранный адрес.
    static let lastTargetKey = "bridge.lastTarget"
    static func reconnectTarget(current: String?, remembered: String?) -> String {
        current ?? remembered ?? defaultSensorName
    }

    /// Снова подключить мост к тому же датчику (выбор не сбрасывается).
    func bridgeReconnect() {
        let t = Self.reconnectTarget(current: bridgeState.target,
                                     remembered: UserDefaults.standard.string(forKey: Self.lastTargetKey))
        bridgeCommand("@connect \(t)")
    }

    /// Мост принимает пароль не короче 6 символов (`BRIDGE_PASS_MIN` в прошивке).
    static let bridgePasswordMinLength = 6

    /// Можно ли задать такой пароль с телефона. Пустой — нет: снять пароль мост разрешает только по USB-кабелю,
    /// короткий — мост откажет. Раньше (до 07.12.2026) приложение в обоих случаях всё равно запоминало
    /// новый пароль у себя, хотя на мосту остался старый, — и при следующем подключении не проходило вход.
    static func canSetBridgePassword(_ newPassword: String) -> Bool {
        newPassword.trimmingCharacters(in: .whitespaces).count >= bridgePasswordMinLength
    }

    /// Задать пароль на мосту и запомнить его в приложении.
    /// Смена пароля на мосту. Новый пароль запоминается в приложении, только когда мост ответил «пароль
    /// установлен»: раньше он запоминался сразу, и при отказе моста приложение потом не могло войти.
    /// `ownerPassword` — системный пароль владельца (мост 2.9): с ним команда уходит как «@admin … @setpass …».
    func setBridgePassword(_ newPassword: String, ownerPassword: String = "") {
        let pw = newPassword.trimmingCharacters(in: .whitespaces)
        guard Self.canSetBridgePassword(pw), isBridge, case .ready = status else { return }
        if bridgePhones > 1, bridgeRole == .observer {
            passwordChange = .refused("оператор на мосту — другой телефон: сначала «Стать оператором»")
            return
        }
        pendingBridgePassword = pw
        passwordChange = .sending
        bridgeCommand(Self.setPasswordCommand(pw, owner: ownerPassword))
        let started = Date()
        passwordChangeStarted = started
        DispatchQueue.main.asyncAfter(deadline: .now() + 6) { [weak self] in
            guard let self, self.passwordChangeStarted == started, self.passwordChange == .sending else { return }
            self.pendingBridgePassword = nil
            self.passwordChange = .refused("мост не ответил — пароль не изменён")
        }
    }

    static func setPasswordCommand(_ pw: String, owner: String) -> String {
        let o = owner.trimmingCharacters(in: .whitespaces)
        return o.isEmpty ? "@setpass \(pw)" : "@admin \(o) @setpass \(pw)"
    }

    enum PasswordChange: Equatable { case sending, done, refused(String) }
    @Published private(set) var passwordChange: PasswordChange?
    private var pendingBridgePassword: String?
    private var passwordChangeStarted: Date?

    /// Ответ моста на смену пароля. Возвращает true, если строка относилась к ней.
    @discardableResult
    func passwordChangeReply(ok: Bool, text: String) -> Bool {
        guard let pw = pendingBridgePassword else { return false }
        if ok {
            guard text.hasPrefix("пароль установлен") else { return false }
            bridgePassword = pw
            passwordChange = .done
        } else {
            passwordChange = .refused(text)
        }
        pendingBridgePassword = nil
        return true
    }

    /// Системный пароль владельца — только если его решили запомнить на этом телефоне.
    static let ownerPasswordAccount = "bridge.owner"
    static func savedOwnerPassword() -> String { Keychain.read(ownerPasswordAccount) ?? "" }
    static func saveOwnerPassword(_ pw: String?) {
        if let pw, !pw.isEmpty { Keychain.save(pw, account: ownerPasswordAccount) } else { Keychain.delete(ownerPasswordAccount) }
    }

    /// Экран терминала. Сохранённый день на диске не трогаем.
    func clearLog() {
        log.removeAll()
    }

    func hasSavedLog(on date: Date = Date()) -> Bool { sessionLog.hasEntries(on: date) }

    /// Весь день, не только хвост на экране.
    func exportLog(on date: Date = Date()) -> URL? { sessionLog.export(day: sessionLog.key(date)) }

    static func maskSecrets(_ text: String) -> String {
        let lower = text.lowercased()
        for prefix in ["@auth ", "@setpass ", "@setadmin "] where lower.hasPrefix(prefix) {
            return String(text.prefix(prefix.count)) + "••••"
        }
        // «@admin <системный пароль> …» — где бы ни встретилось (мост до 2.9 повторяет неизвестную команду в ответе).
        if let r = lower.range(of: "@admin ") {
            let start = text.index(text.startIndex, offsetBy: lower.distance(from: lower.startIndex, to: r.lowerBound))
            return String(text[..<start]) + "@admin ••••"
        }
        return text
    }

    // MARK: - Внутреннее

    private func connect(peripheral p: CBPeripheral) {
        closeWiFi()
        linkKind = .ble
        if let old = peripheral, old.identifier != p.identifier {
            central.cancelPeripheralConnection(old)
        }
        userDisconnected = false
        peripheral = p
        writeChar = nil
        resetBridgeState()
        p.delegate = self
        status = .connecting(p.name ?? "датчик")
        stopScan()
        central.connect(p, options: nil)
    }

    private func resetBridgeState() {
        bridgeState = .unknown
        bridgeRole = .unknown
        bridgePhones = 0
        resetClock()
        // Список найденных датчиков не трогаем: при коротком пропадании сети он нужен, чтобы выбрать датчик.
        bridgeScanning = false
        bridgeAuthFailed = false
        authRetried = false
        bridgeScanTimeout?.cancel()
        bridgeLog = BridgeLogStatus()
        reloadingRestartedLog = false
        bridgeID = nil
        bridgeBoot = nil
        lineDelay.connected()
        pendingLogRequest = nil
        sensorConfig = nil
    }

    fileprivate func addLog(_ kind: LogLine.Kind, _ text: String) {
        let line = LogLine(kind: kind, text: text)
        log.append(line)
        if log.count > 1000 { log.removeFirst(log.count - 1000) }
        sessionLog.append(line)
    }

    private func markBridgeScanning() {
        bridgeDevices.removeAll()
        bridgeScanning = true
        bridgeScanTimeout?.cancel()
        let work = DispatchWorkItem { [weak self] in self?.bridgeScanning = false }
        bridgeScanTimeout = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 25, execute: work)
    }

    private func handleBridge(_ message: BridgeMessage, raw: String) {
        switch message {
        case .state(let s):
            if s != bridgeState {
                if s.target != bridgeState.target || !s.isConnected { sensorConfig = nil; resetClock() }
                bridgeState = s
                sensorLinkedAt = s.isConnected ? Date() : nil
                if let t = s.target { UserDefaults.standard.set(t, forKey: Self.lastTargetKey) }
                addLog(.info, "мост: " + s.title)
                if s.isConnected {
                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                    requestSensorConfig(after: 1.2)   // узнать, к какому датчику подключились: старт или финиш
                    // Ещё раз, когда ответу уже можно верить (мост отпустил прежний датчик): по нему
                    // запоминается адрес стартового / финишного датчика для настройки табло.
                    requestSensorConfig(after: SensorAddresses.settleSeconds + 0.8)
                }
            }
        case .scanStarted:
            bridgeScanning = true
        case .scanFinished(let n):
            bridgeScanning = false
            bridgeScanTimeout?.cancel()
            addLog(.info, "мост: поиск завершён, найдено устройств: \(n)")
        case .device(let d):
            bridgeDevices.removeAll { $0.mac == d.mac }
            bridgeDevices.append(d)
            bridgeDevices.sort { $0.rssi > $1.rssi }
        case .error(let text):
            if text.contains("неизвестная команда моста: @time") || text.contains("неизвестная команда моста: @log") {
                bridgeLog.syncing = false
                if !oldFirmwareWarned {
                    oldFirmwareWarned = true
                    addLog(.error, "мост: прошивка без журнала результатов. Прошейте новую версию FotoFinishBridge.ino")
                }
            } else {
                addLog(.error, "мост: " + Self.maskSecrets(text))
                // Отказ на смену пароля: системный пароль, оператор, «force»; мост до 2.9 не знает «@admin».
                if text.contains("парол") || text.contains("оператор") || text.contains("force") || text.contains("@admin") {
                    passwordChangeReply(ok: false, text: Self.maskSecrets(text))
                }
                // Плата датчика 2.4: связь с датчиком оборвалась, и номер или СТАРТ до него не дошёл — для судьи
                // это то же, что отказ датчика: спортсмена не выпускать.
                let lostPrefix = "датчик не на связи — команда не передана: "
                if text.hasPrefix(lostPrefix) {
                    let cmd = String(text.dropFirst(lostPrefix.count)).trimmingCharacters(in: .whitespaces)
                    // Ошибку мост шлёт всем телефонам — карточку показываем только тому, кто эту команду послал.
                    let mine = lastSensorCommand.map { $0.text == cmd && Date().timeIntervalSince($0.date) < 4 } ?? false
                    if mine, cmd == Cmd.sync || cmd.lowercased().hasPrefix("#n") {
                        if clockSync == .running, cmd == Cmd.sync { clockSyncRefused() }
                        else { startRefusal = StartRefusal(command: cmd, at: Date(), notDelivered: true) }
                    }
                }
            }
        case .ok(let text):
            // Роли и счётчик телефонов (прошивка с оператором): «operator», «observer», «phones N authed M».
            let words = text.split(separator: " ").map(String.init)
            if text == "operator" {
                bridgeRole = .operatorRole
                joinOffer = false
                // Этот телефон ведёт тренировку: роль «Я смотрю» (осталась от просмотра чужой) мешала бы
                // заканчивать тренировку и править записи — возвращаем «На старте».
                if UserDefaults.standard.string(forKey: SessionRole.storageKey) == SessionRole.watch.rawValue {
                    UserDefaults.standard.set(SessionRole.start.rawValue, forKey: SessionRole.storageKey)
                }
                // Оператор публикует адрес своей тренировки — новые телефоны смогут сразу её смотреть.
                if let p = shareURLProvider {
                    Task { @MainActor [weak self] in if let u = p() { self?.send("@share \(u)") } }
                }
                return
            }
            if text == "operator wait" { addLog(.info, "Запрос роли отправлен — ждём подтверждения оператора (до 30 с)"); return }
            if text == "operator given" || text == "operator kept" || text == "shared" { return }
            // «operator phone» мост шлёт всем при смене оператора; новому оператору следом придёт «operator».
            if text == "observer" || text == "operator phone" {
                let wasOperator = bridgeRole == .operatorRole
                bridgeRole = .observer
                // Подключились к мосту, где уже идёт тренировка другого телефона, или этот телефон
                // только что отдал роль: предложить «Смотреть текущую тренировку» или «Новая тренировка».
                if text == "observer", !joinOffered { joinOffered = true; joinOffer = true }
                if text == "operator phone", wasOperator {
                    joinOffered = true
                    // Не сразу: сначала закроется меню «Отдать роль» — iPad падает, если окно открыть,
                    // пока предыдущее ещё уезжает.
                    DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { [weak self] in
                        if self?.bridgeRole == .observer { self?.joinOffer = true }
                    }
                }
                return
            }
            if words.first == "share" {
                let u = words.count > 1 ? words[1] : "-"
                sharedTraining = u == "-" ? nil : URL(string: u)
                if bridgeRole != .operatorRole, let url = sharedTraining { onSharedTraining?(url) }
                restartLeaderRosterTimer()
                return
            }
            if words.count == 4, words[0] == "phones", words[2] == "authed", let n = Int(words[3]) {
                bridgePhones = n
                return
            }
            if let b = BridgeDiag.boot(text) {
                bridgeBoot = b
                identifyLineDelay()
                if diagAuto { diagAuto = false; return }
            }
            passwordChangeReply(ok: true, text: text)
            if text != "time" { addLog(.info, "мост: OK " + text) }
        case .record(var rec):
            rec.isNew = rec.seq > syncedSeq
            if reloadingRestartedLog {
                // Журнал новой платы: «пропущенными» считаем только свежие записи, остальное — история.
                rec.isNew = rec.date.map { Date().timeIntervalSince($0) < 3 * 3600 } ?? false
            }
            if rec.isNew { syncedSeq = rec.seq }
            bridgeLog.received += 1
            restartSyncTimeout()
            if onBridgeRecord?(rec) == true { bridgeLog.imported += 1 }
        case .logged(let seq, let text):
            bridgeLog.lastSeq = max(bridgeLog.lastSeq, seq)
            // Живая строка не дошла — её отметка «@ts» не использована: момент прихода на мост берём по ней.
            let now = Date()
            let late = text == nil ? 0 : lineDelay.lineArrived(at: now)
            onBridgeLogged?(seq, text, now.addingTimeInterval(-late))
            if bridgeLog.syncing {
                break
            } else if seq == syncedSeq + 1 || (text == nil && seq > syncedSeq) || syncedSeq == 0 {
                syncedSeq = seq
            } else if seq > syncedSeq + 1 {
                // Пропуск в нумерации: часть строк не дошла — догрузить их из журнала.
                syncBridgeLog()
            }
        case .logDone(let count, let last):
            syncTimeout?.cancel()
            bridgeLog.lastSeq = last
            if count > 0 {
                addLog(.info, "мост: из журнала получено записей \(count), новых результатов \(bridgeLog.imported)")
            }
            reloadingRestartedLog = false
            if Self.bridgeLogRestarted(bridgeLast: last, synced: syncedSeq) {
                // Другая плата или стёртая память: нумерация журнала началась заново.
                syncedSeq = 0
                reloadingRestartedLog = true
                addLog(.info, "мост: журнал начат заново (новая плата?) — загружаю его с начала")
                restartSyncTimeout()
                send("@log 0")
            } else {
                bridgeLog.syncing = false
            }
        case .pong:
            break
        case .battery(let b):
            bridgeBattery = b
            if let b { BatteryWatch.shared.bridge(b) }
            if let b, b.isLow {
                if !lowBatteryWarned {
                    lowBatteryWarned = true
                    addLog(.error, "Мост: заряд \(b.percent)% — пора заряжать")
                    hapticError()
                }
            } else if let b, b.percent >= 25 || b.charging {
                lowBatteryWarned = false
            }
        case .pult(let payload):
            let event = PultEvent.parse(payload)
            if case .command(let c) = event { lastPultCommand = (c.trimmingCharacters(in: .whitespaces), Date()) }
            if case .status(_, let mv?, let ch) = event, mv > 0 { BatteryWatch.shared.pult(millivolts: mv, charging: ch) }
            let wasOnline = pult.online
            if let text = pult.apply(event) {
                // Пульт хоть раз был на связи — раздел «Выносной пульт» в настройках показывается и дальше.
                if pult.known, !UserDefaults.standard.bool(forKey: Self.pultSeenKey) { UserDefaults.standard.set(true, forKey: Self.pultSeenKey) }
                pult.events.insert(Self.timeStamp() + "  " + text, at: 0)
                if pult.events.count > 60 { pult.events.removeLast() }
            }
            // Пульт (пере)подключился — отдать ему интервалы из приложения.
            if event == .resync || (!wasOnline && pult.online) { pultPushIntervals() }
            // Через 5 с после переподключения пульта «занят» пересчитывается — обновить экран.
            if event == .resync {
                DispatchQueue.main.asyncAfter(deadline: .now() + Self.pultResyncHold + 0.1) { [weak self] in
                    self?.objectWillChange.send()
                }
            }
            onPultEvent?(event)
            // Пульт прислал свой список, телефон добавил к себе недостающих — теперь общий список пульту.
            // Больше 20 на трассе — пульт шлёт несколько «K»: отдаём список через 0,6 с после последнего.
            if case .course = event, pultCourseAskedAt != nil {
                pultCoursePush?.cancel()
                let push = DispatchWorkItem { [weak self] in
                    guard let self else { return }
                    self.pultCourseAskedAt = nil
                    self.pushPultCourse()
                }
                pultCoursePush = push
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.6, execute: push)
            }
        case .wifiInfo(let info):
            addLog(.info, "мост: Wi-Fi " + info)
        case .logInfo(let last, let used, let total, let id):
            if let id { identifyBridge(id) }
            requestPendingLog()
            bridgeLog.known = true
            bridgeLog.lastSeq = last
            bridgeLog.usedBytes = used
            bridgeLog.totalBytes = total
        case .authOK:
            bridgeAuthFailed = false
            rejectedBridgePassword = nil
            joinOffered = false   // новое подключение — предложение «Идёт тренировка» можно показать снова
            addLog(.info, "мост: пароль принят")
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { [weak self] in self?.syncBridgeLog() }
        case .authFailed:
            bridgeAuthFailed = true
            rejectedBridgePassword = bridgePassword
            addLog(.error, "мост: неверный пароль. Проверьте: Настройки → Мост и связь → Пароль моста")
            hapticError()
        case .authRequired:
            if !bridgePassword.isEmpty && !authRetried && bridgePassword != rejectedBridgePassword {
                authRetried = true
                send("@auth \(bridgePassword)")
            } else if bridgePassword.isEmpty {
                bridgeAuthFailed = true
                addLog(.error, "мост защищён паролем. Введите его: Настройки → Мост и связь → Пароль моста")
                hapticError()
            }
        case .operatorRequest(let who):
            operatorRequest = who
            if let who { addLog(.info, "мост: телефон \(who) просит роль оператора") }
        case .stamp(let ms):
            lineDelay.stamp(ms: ms, at: Date())
        case .warning(let text):
            // Раньше «@warn» шло в журнал терминала обычной строкой, и на старте его никто не видел (прогон 08.12.2026).
            addLog(.error, "мост: " + Self.maskSecrets(text))
            bridgeWarning = (Self.maskSecrets(text), Date())
            hapticError()
        case .other:
            addLog(.info, "мост: " + Self.maskSecrets(raw))
        }
    }

    private func received(_ line: String) {
        if let message = BridgeMessage.parse(line) {
            handleBridge(message, raw: line)
            return
        }
        addLog(.received, line)
        switch line.uppercased() {
        case "ERR1": addLog(.error, "Err1 — в команде недопустимый символ")
        case "ERR2": addLog(.error, "Err2 — неверное количество символов в команде")
        default: break
        }
        lastReceived = line
        recentReceived.insert(line, at: 0)
        if recentReceived.count > 20 { recentReceived.removeLast() }
        lastSensorLineAt = Date()
        let delay = lineDelay.lineArrived(at: lastSensorLineAt)
        lineArrivedAt = lastSensorLineAt.addingTimeInterval(-delay)
        let gap = prevSensorLineAt.map { lastSensorLineAt.timeIntervalSince($0) } ?? .infinity
        prevSensorLineAt = lastSensorLineAt
        lineUnsure = !lineDelay.lastTrusted && (chunkSensorLines >= 2 || gap < Self.burstGap)
        if delay >= 1 { addLog(.info, String(format: "строка датчика шла от моста %.1f с — момент взят по отметке моста", delay)) }
        noteSensorReply(line)
        onSensorLine?(line)
    }

    private func handleIncoming(_ data: Data) {
        flushWork?.cancel()
        let lines = splitter.append(data)
        chunkSensorLines = lines.filter { !$0.hasPrefix("@") }.count
        lines.forEach(received)
        chunkSensorLines = 0
        if splitter.hasPending {
            // Датчик может не присылать перевод строки — выводим хвост через паузу.
            let work = DispatchWorkItem { [weak self] in
                guard let self else { return }
                self.splitter.flush().forEach(self.received)
            }
            flushWork = work
            // Мост по Wi-Fi всегда заканчивает строку переводом строки: хвост без него — это строка, разрезанная
            // в сети (потерянный пакет, повтор через 0,2–1 с). Раньше через 0,35 с половинка уходила как целая
            // строка: «@logged 17» + « Fin: …» давали второй финиш, «@pult» + « F 24 0:56.17» — запись-мусор
            // (стенд, поток байтов с паузами). Датчику без перевода строки (Bluetooth напрямую) — по-прежнему 0,35 с.
            DispatchQueue.main.asyncAfter(deadline: .now() + Self.tailFlushDelay(wifi: linkKind == .wifi), execute: work)
        }
    }

    /// Через сколько секунд хвост без перевода строки считается целой строкой.
    /// Строки датчика ближе этого друг к другу — пачка (датчик не шлёт две строки за 50 мс).
    static let burstGap: TimeInterval = 0.05

    static func tailFlushDelay(wifi: Bool) -> TimeInterval { wifi ? 3 : 0.35 }

    private func hapticError() {
        UINotificationFeedbackGenerator().notificationOccurred(.error)
    }

    private func hapticTap() {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }

    // MARK: - Демо

    /// Диапазон времени забега в демо-режиме, секунды (задаётся по виду гонки).
    var demoTimeRange: ClosedRange<Double> = 25...45
    /// Сколько финишей даёт один старт в демо: 1, а в параллельном старте — по числу дорожек.
    var demoFinishesPerStart = 1
    private var demoLastFinish = Date.distantPast
    private var demoGeneration = 0

    /// Демо-забег, который ещё не финишировал (в порядке старта).
    private struct DemoRun {
        var id = UUID()
        let start: Date
        let work: DispatchWorkItem
    }
    private var demoRuns: [DemoRun] = []
    /// Сколько демо-спортсменов сейчас на трассе.
    @Published private(set) var demoOnCourse = 0

    /// Финишировать первого на трассе прямо сейчас (результат идёт обычным путём, как от датчика).
    func demoFinishNext() {
        guard demoMode, let run = demoRuns.first else { return }
        run.work.cancel()
        removeDemoRun(run.id)
        received(Self.demoTimeString(Date().timeIntervalSince(run.start)))
    }

    /// Снять с трассы k-й по порядку демо-забег. Возвращает его время, если он был.
    @discardableResult
    func demoTakeRun(at index: Int) -> Double? {
        guard demoRuns.indices.contains(index) else { return nil }
        let run = demoRuns[index]
        run.work.cancel()
        removeDemoRun(run.id)
        return Date().timeIntervalSince(run.start)
    }

    private func removeDemoRun(_ id: UUID) {
        demoRuns.removeAll { $0.id == id }
        demoOnCourse = demoRuns.count
        if demoRuns.isEmpty { demoLastFinish = .distantPast }
    }

    private func cancelDemoRuns() {
        demoRuns.forEach { $0.work.cancel() }
        demoRuns.removeAll()
        demoOnCourse = 0
        demoLastFinish = .distantPast
    }

    private func demoRespond(to cmd: String) {
        let reply: (String) -> Void = { [weak self] text in
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { self?.received(text) }
        }
        switch cmd {
        case Cmd.sync:
            // Как настоящий старт: «старт готов» без ответа, через секунду спортсмен пересекает луч («Start n: …»).
            demoStartNumber += 1
            let number = demoStartNumber
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { [weak self] in
                guard let self, self.demoMode else { return }
                let f = DateFormatter()
                f.dateFormat = "yy/MM/dd  HH-mm-ss"
                self.received("Start \(number): \(f.string(from: Date()))")
            }
            // Финиш — в порядке старта, как на настоящей трассе. Его можно и ускорить кнопкой «Финиш».
            // В параллельном старте один старт даёт финиш на каждой дорожке.
            let now = Date().addingTimeInterval(1.0)
            for _ in 0..<max(1, demoFinishesPerStart) {
                var finish = now.addingTimeInterval(Double.random(in: demoTimeRange))
                if finish < demoLastFinish.addingTimeInterval(0.8) { finish = demoLastFinish.addingTimeInterval(0.8 + Double.random(in: 0...1.5)) }
                demoLastFinish = finish
                let id = UUID()
                let work = DispatchWorkItem { [weak self] in
                    guard let self, self.demoMode, let run = self.demoRuns.first(where: { $0.id == id }) else { return }
                    self.removeDemoRun(run.id)
                    self.received(Self.demoTimeString(Date().timeIntervalSince(run.start)))
                }
                demoRuns.append(DemoRun(id: id, start: now, work: work))
                DispatchQueue.main.asyncAfter(deadline: .now() + finish.timeIntervalSinceNow, execute: work)
            }
            demoOnCourse = demoRuns.count
        case Cmd.reset:
            demoGeneration += 1
            cancelDemoRuns()
            reply("Ok")
        case Cmd.laser: reply("Ok")
        case Cmd.dnf:
            // Как датчик: снимает первого на трассе — его финиш уже не придёт.
            if !demoRuns.isEmpty { demoTakeRun(at: 0) }
            reply("DNF")
        case Cmd.battery: reply("Vbat= 3.92")
        case Cmd.version: reply("ver=3.3")
        case Cmd.radioTest: reply("Ok")
        case "?z": reply("z: !=0001_i=1-2_ver=3.3_b=0_Vbat=3.92_n=0_p=6_o=1_h=2_f=0_a=h")
        case "?i": reply("i=1-2")
        default: reply(cmd.hasPrefix("@") ? "@err в демо-режиме моста нет" : "Ok")
        }
    }
    private var demoStartNumber = 0

    /// Результат в формате датчика: 31.482 → «Fin: 00-00-31-48», 75.2 → «Fin: 00-01-15-20».
    static func demoTimeString(_ s: Double) -> String {
        let cs = Int((s * 100).rounded())
        return String(format: "Fin: %02d-%02d-%02d-%02d", cs / 360000, (cs / 6000) % 60, (cs / 100) % 60, cs % 100)
    }
}

// MARK: - CBCentralManagerDelegate

extension BLEManager: CBCentralManagerDelegate {
    func centralManager(_ central: CBCentralManager, willRestoreState dict: [String: Any]) {
        // iOS перезапустила приложение в фоне и вернула нам подключённый датчик.
        guard let p = (dict[CBCentralManagerRestoredStatePeripheralsKey] as? [CBPeripheral])?.first else { return }
        peripherals[p.identifier] = p
        peripheral = p
        p.delegate = self
        restoredFromBackground = true
    }

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        bluetoothState = central.state
        guard central.state == .poweredOn else {
            isScanning = false
            writeChar = nil
            // Связь по Wi-Fi от Bluetooth телефона не зависит.
            if status != .demo && wifi == nil { status = .disconnected }
            return
        }
        guard !demoMode else { return }

        if restoredFromBackground, let p = peripheral {
            restoredFromBackground = false
            if p.state == .connected {
                status = .connecting(p.name ?? "датчик")
                addLog(.info, "Восстановление связи с \(p.name ?? "датчиком")…")
                p.discoverServices(nil)
            } else {
                connect(peripheral: p)
            }
            return
        }

        if autoReconnect, !userDisconnected, linkKind == .ble {
            let id = peripheral?.identifier ?? lastDeviceID
            if let id, let p = central.retrievePeripherals(withIdentifiers: [id]).first {
                peripherals[p.identifier] = p
                addLog(.info, "Переподключение к \(p.name ?? "последнему датчику")…")
                connect(peripheral: p)
            }
        }
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any], rssi RSSI: NSNumber) {
        let advName = advertisementData[CBAdvertisementDataLocalNameKey] as? String
        let name = advName ?? peripheral.name
        peripherals[peripheral.identifier] = peripheral
        let rssi = RSSI.intValue == 127 ? -100 : RSSI.intValue
        let device = DiscoveredDevice(id: peripheral.identifier, name: name ?? "Без имени",
                                      rssi: rssi, hasName: name != nil)
        if let i = devices.firstIndex(where: { $0.id == device.id }) {
            devices[i] = device
        } else {
            devices.append(device)
        }
        devices.sort { ($0.hasName ? 1 : 0, $0.rssi) > ($1.hasName ? 1 : 0, $1.rssi) }
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        guard peripheral.identifier == self.peripheral?.identifier else { return }
        addLog(.info, "Соединение установлено, поиск UART-канала…")
        peripheral.discoverServices(nil)
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        // Событие от устройства, с которого пользователь уже переключился, — игнорируем.
        guard peripheral.identifier == self.peripheral?.identifier else { return }
        addLog(.error, "Не удалось подключиться: \(error?.localizedDescription ?? "неизвестная ошибка")")
        if autoReconnect && !userDisconnected {
            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
                guard let self, !self.userDisconnected, !self.demoMode,
                      self.peripheral?.identifier == peripheral.identifier else { return }
                central.connect(peripheral, options: nil)
            }
        } else {
            status = .disconnected
        }
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        // После переключения на другой датчик сюда приходит отключение старого.
        // Его нельзя обрабатывать: иначе приложение переподключится к старому устройству.
        guard peripheral.identifier == self.peripheral?.identifier else { return }
        writeChar = nil
        resetBridgeState()
        guard !demoMode else { return }
        if userDisconnected || !autoReconnect {
            addLog(.info, "Отключено")
            status = .disconnected
            self.peripheral = nil
        } else {
            addLog(.error, "Связь потеряна — ожидаю датчик для переподключения")
            CrashReporting.note(.sensorLost)
            status = .connecting(peripheral.name ?? "датчик")
            central.connect(peripheral, options: nil) // iOS переподключится, когда датчик появится
        }
    }
}

// MARK: - CBPeripheralDelegate

extension BLEManager: CBPeripheralDelegate {
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard peripheral.identifier == self.peripheral?.identifier else { return }
        let services = peripheral.services ?? []
        if let error { addLog(.error, "Ошибка поиска сервисов: \(error.localizedDescription)") }
        pendingServiceCount = services.count
        if services.isEmpty { finishSetup(peripheral) }
        services.forEach { peripheral.discoverCharacteristics(nil, for: $0) }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard peripheral.identifier == self.peripheral?.identifier else { return }
        pendingServiceCount -= 1
        if pendingServiceCount == 0 { finishSetup(peripheral) }
    }

    private func finishSetup(_ p: CBPeripheral) {
        let services = (p.services ?? []).filter { !ignoredServices.contains($0.uuid) }
        let chars = services.flatMap { $0.characteristics ?? [] }
        let canWrite: (CBCharacteristic) -> Bool = {
            $0.properties.contains(.write) || $0.properties.contains(.writeWithoutResponse)
        }

        writeChar = preferredWrite.lazy.compactMap { uuid in chars.first { $0.uuid == uuid && canWrite($0) } }.first
            ?? chars.first(where: canWrite)

        for c in chars where c.properties.contains(.notify) || c.properties.contains(.indicate) {
            p.setNotifyValue(true, for: c)
        }

        if writeChar != nil {
            let name = p.name ?? "датчик"
            status = .ready(name)
            defaults.set(p.identifier.uuidString, forKey: Keys.lastDevice)
            addLog(.info, "Готово к работе: \(name)")
            if name.hasPrefix(Self.bridgeName) { bridgeBecameReady() } else {
                requestSensorConfig(after: 1.0)
                startSensorBatteryPolling()
            }
            UINotificationFeedbackGenerator().notificationOccurred(.success)
        } else {
            addLog(.error, "У устройства нет канала для записи команд. Возможно, это не BLE-UART модуль.")
            central.cancelPeripheralConnection(p)
            peripheral = nil
            status = .disconnected
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard peripheral.identifier == self.peripheral?.identifier,
              error == nil, let data = characteristic.value else { return }
        handleIncoming(data)
    }

    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        if let error { addLog(.error, "Ошибка отправки: \(error.localizedDescription)") }
    }
}
