import SwiftUI

/// Штатное беспроводное табло системы (команда датчика #b). Настройка одна на всю систему: каждый датчик
/// должен знать, есть ли табло и где оно стоит. Если табло нет, а датчик считает, что оно есть, он ждёт
/// ответа табло и теряет финиш; если табло есть, а датчики настроены «без табло», оно пустое (06.12.2026).
enum ScoreboardPlace: Int, CaseIterable, Identifiable {
    case none = 0, finish = 1, start = 2, both = 3

    var id: Int { rawValue }

    var title: String {
        switch self {
        case .none: return "Нет табло"
        case .finish: return "У финиша"
        case .start: return "У старта"
        case .both: return "У старта и у финиша"
        }
    }

    /// Команда датчику: #b0 — без табло, #b1 — в конце цепочки (у финиша), #b2 — в начале, #b3 — оба.
    var command: String { "#b\(rawValue)" }

    static let storageKey = "s.boardPlace"

    /// Настройка. Прежняя галочка «Табло в системе» (s.board) переносится как «у финиша».
    static func stored(_ d: UserDefaults = .standard) -> ScoreboardPlace {
        if let v = d.object(forKey: storageKey) as? Int, let p = ScoreboardPlace(rawValue: v) { return p }
        return d.bool(forKey: SettingKey.board) ? .finish : .none
    }

    /// Совпадает ли табло, записанное в датчике (b= из ?z), с настройкой; nil — датчик ещё не прочитан.
    static func matches(_ place: ScoreboardPlace, sensorBoard: Int?) -> Bool? {
        sensorBoard.map { $0 == place.rawValue }
    }
}

/// Адреса стартового и финишного датчиков. Мост подключён только к одному датчику, поэтому, чтобы настроить
/// оба, приложение ненадолго переключает его на второй. Адреса запоминаются сами: мост подключён к датчику,
/// датчик сообщил номер (№ 1 — старт, последний — финиш).
enum SensorAddresses {
    static let startKey = "bridge.startMac"
    static let finishKey = "bridge.finishMac"
    /// Сколько ждать после «подключён», прежде чем верить ответу датчика (мост ещё держит прежний датчик).
    static let settleSeconds: TimeInterval = 3

    static func isMac(_ s: String) -> Bool {
        let parts = s.split(separator: ":", omittingEmptySubsequences: false)
        return parts.count == 6 && parts.allSatisfy { $0.count == 2 && $0.allSatisfy(\.isHexDigit) }
    }

    /// Что запомнить по ответу ?z датчика, к которому подключён мост: (старт, финиш).
    static func learn(target: String?, config: SensorConfig) -> (start: String?, finish: String?) {
        guard let t = target?.uppercased(), isMac(t), let n = config.number, let total = config.total, total >= 2
        else { return (nil, nil) }
        if n == 1 { return (t, nil) }
        if n == total { return (nil, t) }
        return (nil, nil)
    }

    /// Запомнить; если датчики поменяли местами, прежняя запись о другой роли с тем же адресом стирается.
    static func remember(target: String?, config: SensorConfig, in d: UserDefaults = .standard) {
        let r = learn(target: target, config: config)
        if let s = r.start {
            d.set(s, forKey: startKey)
            if d.string(forKey: finishKey)?.uppercased() == s { d.removeObject(forKey: finishKey) }
        }
        if let f = r.finish {
            d.set(f, forKey: finishKey)
            if d.string(forKey: startKey)?.uppercased() == f { d.removeObject(forKey: startKey) }
        }
    }
}

// MARK: - Имена датчиков и роли

extension SensorAddresses {
    /// Короткий адрес для экрана: последние две пары («84:65»).
    static func short(_ mac: String) -> String {
        let p = mac.uppercased().split(separator: ":")
        return p.count >= 2 ? p.suffix(2).joined(separator: ":") : mac.uppercased()
    }

    /// Имя датчика по адресу: «Старт · 84:65», «Финиш · 6D:A4» или просто адрес, если роль не известна.
    static func name(_ mac: String?, in d: UserDefaults = .standard) -> String {
        guard let m = mac?.uppercased(), isMac(m) else { return mac ?? "датчик" }
        if d.string(forKey: startKey)?.uppercased() == m { return "Старт · \(short(m))" }
        if d.string(forKey: finishKey)?.uppercased() == m { return "Финиш · \(short(m))" }
        return short(m)
    }

    /// Мост подключается к стартовому датчику. Если подключённый датчик сообщил другой номер, роли перепутаны:
    /// старт с таким датчиком не засечётся (06.12.2026: оба датчика были «2-2», стартовая калитка молчала).
    static func roleProblem(config: SensorConfig?) -> String? {
        guard let c = config, let n = c.number else { return nil }
        let total = c.total ?? 2
        if n == 1 { return nil }
        return "Мост подключён к датчику «\(n)-\(total)» — это \(n == total ? "финишный" : "промежуточный"). "
            + "Стартовым должен быть «1-\(total)», иначе старт не засечётся"
    }
}

/// Ход настройки табло на обоих датчиках.
enum ScoreboardSync: Equatable {
    case idle
    case running(String)
    case done(String)
    case failed(String)
}

extension BLEManager {
    /// Подключённый датчик сделать стартовым (#i1-N). Когда финишный известен, лучше «Поменять местами».
    func makeConnectedSensorStart() {
        guard !demoMode, status.isReady, !isBridgeObserver, !raceInProgress() else {
            note("роли датчиков: только с телефона оператора и когда трасса пуста"); return
        }
        let total = max(2, sensorConfig?.total ?? 2)
        note("роли датчиков: подключённый датчик → стартовый (\(Cmd.sensorId(1, of: total)))")
        sendSequence([Cmd.sensorId(1, of: total), "?z"], interval: 1.0)
    }

    /// Поменять роли местами: подключённый (стартовый по месту) становится финишным, а финишный — стартовым;
    /// мост остаётся на новом стартовом. Как и табло — только оператор, в покое, финишный адрес известен.
    func swapSensorRoles() {
        if case .running = scoreboardSync { return }
        func fail(_ t: String) { scoreboardSync = .failed(t); note("роли датчиков: " + t) }
        guard !demoMode, isBridge, status.isReady else { return fail("Нет связи с мостом") }
        guard !isBridgeObserver else { return fail("Роли датчиков меняет телефон оператора") }
        guard !raceInProgress(), !pultBusy else { return fail("Идёт забег — поменяйте, когда трасса пуста") }
        guard bridgeState.isConnected, let here = bridgeState.target else { return fail("Мост не подключён к датчику") }
        guard let other = UserDefaults.standard.string(forKey: SensorAddresses.finishKey) ?? UserDefaults.standard.string(forKey: SensorAddresses.startKey),
              other.uppercased() != here.uppercased() else {
            return fail("Адрес второго датчика не известен: «Найти датчики» и выберите финишный в списке «Табло системы»")
        }
        let total = max(2, sensorConfig?.total ?? 2)
        scoreboardSync = .running("Этот датчик → финишный (\(Cmd.sensorId(total, of: total)))")
        note("роли датчиков: \(SensorAddresses.short(here)) → финиш, \(SensorAddresses.short(other)) → старт")
        Task { @MainActor [weak self] in
            guard let self else { return }
            guard await self.writeID(total, of: total) else {
                self.scoreboardSync = .failed("Датчик \(SensorAddresses.short(here)) не подтвердил новый номер. Ничего не изменено")
                return
            }
            self.scoreboardSync = .running("Переключаю мост на второй датчик…")
            self.bridgeCommand("@connect \(other)")
            guard await self.waitBridgeConnected(to: other) else {
                self.scoreboardSync = .failed("Второй датчик не ответил. Датчик \(SensorAddresses.short(here)) уже финишный — включите второй и повторите")
                return
            }
            self.send("?z")
            _ = await self.waitConfig({ $0.number != nil })
            guard await self.writeID(1, of: total) else {
                self.scoreboardSync = .failed("Второй датчик не подтвердил «1-\(total)». Повторите")
                return
            }
            let d = UserDefaults.standard
            d.set(other.uppercased(), forKey: SensorAddresses.startKey)
            d.set(here.uppercased(), forKey: SensorAddresses.finishKey)
            self.scoreboardSync = .done("Готово: старт — \(SensorAddresses.short(other)), финиш — \(SensorAddresses.short(here)). Мост подключён к стартовому")
            self.note("роли датчиков: готово")
        }
    }

    @MainActor
    private func writeID(_ n: Int, of total: Int) async -> Bool {
        for _ in 0..<2 {
            send(Cmd.sensorId(n, of: total))
            try? await Task.sleep(nanoseconds: 1_000_000_000)
            send("?z")
            if await waitConfig({ $0.number == n }) { return true }
        }
        return false
    }

    /// Записать табло в оба датчика: стартовый (к нему подключён мост), затем мост ненадолго переключается
    /// на финишный и возвращается к стартовому. Только оператор, в покое, мост подключён к стартовому датчику.
    func applyScoreboard(_ place: ScoreboardPlace) {
        if case .running = scoreboardSync { return }
        func fail(_ text: String) { scoreboardSync = .failed(text); note("табло: " + text) }
        note("табло: «\(place.title)» — настраиваю оба датчика")
        guard !demoMode else { return fail("В демо-режиме датчиков нет — настройка сохранена") }
        guard isBridge, status.isReady else { return fail("Нет связи с мостом — настройка сохранена, отправлю, когда подключитесь") }
        guard !isBridgeObserver else { return fail("Датчики настраивает телефон оператора") }
        guard !raceInProgress() else { return fail("Идёт забег — настройте табло, когда трасса пуста") }
        guard !pultBusy else { return fail("Пульт ведёт старты — настройте табло, когда очередь пульта пуста и на трассе никого") }
        guard bridgeState.isConnected, let start = bridgeState.target, sensorConfig?.number == 1 else {
            return fail("Подключите мост к стартовому датчику (№ 1) и повторите")
        }
        // Финишный неизвестен — не трогаем и стартовый: табло на одном датчике хуже, чем никакого
        // (05–06.12.2026: старт b0, финиш b1 — финиш ждал табло и терялся).
        guard let finish = UserDefaults.standard.string(forKey: SensorAddresses.finishKey),
              finish.uppercased() != start.uppercased() else {
            return fail("Финишный датчик ещё не известен: нажмите «Найти датчики», выберите финишный в списке ниже и снова «Настроить оба датчика». Датчики не изменены")
        }
        scoreboardSync = .running("Стартовый датчик: \(place.command)")
        Task { @MainActor [weak self] in
            await self?.runScoreboard(place, start: start, finish: finish)
        }
    }

    @MainActor
    private func runScoreboard(_ place: ScoreboardPlace, start: String, finish: String) async {
        guard await writeBoard(place) else {
            scoreboardSync = .failed("Стартовый датчик не подтвердил \(place.command). Повторите или проверьте связь с датчиком")
            return
        }
        scoreboardSync = .running("Переключаю мост на финишный датчик…")
        bridgeCommand("@connect \(finish)")
        var finishDone = false
        var finishNote = "финишный датчик не ответил"
        if await waitBridgeConnected(to: finish) {
            send("?z")
            if await waitConfig({ $0.number != nil }), sensorConfig?.number == 1 {
                finishNote = "по адресу \(finish) отвечает стартовый датчик — выберите финишный заново"
            } else {
                scoreboardSync = .running("Финишный датчик: \(place.command)")
                finishDone = await writeBoard(place)
                if !finishDone { finishNote = "финишный датчик не подтвердил \(place.command)" }
            }
        }
        scoreboardSync = .running("Возвращаю мост на стартовый датчик…")
        bridgeCommand("@connect \(start)")
        let back = await waitBridgeConnected(to: start)
        if back { send("?z") }
        defer {
            switch scoreboardSync {
            case .done(let t), .failed(let t): note("табло: " + t)
            default: break
            }
        }
        switch (finishDone, back) {
        case (true, true):
            scoreboardSync = .done("Оба датчика: «\(place.title)». Выключите и включите датчики (табло — первым): на экране «b\(place.rawValue)»")
        case (true, false):
            scoreboardSync = .failed("Оба датчика настроены, но мост не вернулся к стартовому — «Переподключить датчик»")
        case (false, _):
            scoreboardSync = .failed("Стартовый датчик настроен, \(finishNote)" + (back ? "" : "; мост не вернулся к стартовому — «Переподключить датчик»"))
        }
    }

    /// Отправить #b и дождаться, что датчик сообщает то же значение в ?z (одна повторная попытка).
    @MainActor
    private func writeBoard(_ place: ScoreboardPlace) async -> Bool {
        for _ in 0..<2 {
            send(place.command)
            try? await Task.sleep(nanoseconds: 900_000_000)
            send("?z")
            if await waitConfig({ $0.board == place.rawValue }) { return true }
        }
        return false
    }

    @MainActor
    private func waitConfig(_ ok: (SensorConfig) -> Bool, seconds: Double = 5) async -> Bool {
        let until = Date().addingTimeInterval(seconds)
        while Date() < until {
            if let c = sensorConfig, ok(c) { return true }
            try? await Task.sleep(nanoseconds: 300_000_000)
        }
        return false
    }

    /// Мост переключился на датчик `mac` по-настоящему. На «@connect» мост сразу отвечает «connected <новый>»,
    /// хотя ещё около секунды держит связь со старым: сначала ждём, что связь порвалась (до 6 с), затем
    /// подключение к новому и ещё паузу, чтобы ответ ?z пришёл уже от нового датчика.
    @MainActor
    private func waitBridgeConnected(to mac: String, seconds: Double = 45) async -> Bool {
        let dropUntil = Date().addingTimeInterval(6)
        while Date() < dropUntil, bridgeState.isConnected {
            try? await Task.sleep(nanoseconds: 200_000_000)
        }
        let until = Date().addingTimeInterval(seconds)
        while Date() < until {
            if bridgeState.isConnected, bridgeState.target?.uppercased() == mac.uppercased(),
               let at = sensorLinkedAt, Date().timeIntervalSince(at) >= SensorAddresses.settleSeconds { return true }
            try? await Task.sleep(nanoseconds: 300_000_000)
        }
        return false
    }
}

/// «Настройки» → «Датчик» → «Табло системы».
struct ScoreboardSection: View {
    @EnvironmentObject var ble: BLEManager
    @AppStorage(ScoreboardPlace.storageKey) private var placeRaw = ScoreboardPlace.stored().rawValue
    @AppStorage(SensorAddresses.startKey) private var startMac = ""
    @AppStorage(SensorAddresses.finishKey) private var finishMac = ""

    private var place: ScoreboardPlace { ScoreboardPlace(rawValue: placeRaw) ?? .none }
    private var running: Bool { if case .running = ble.scoreboardSync { return true }; return false }

    /// Найденные мостом датчики и запомненный финишный (даже если сейчас не найден).
    private var finishChoices: [String] {
        var list = ble.bridgeDevices.map { $0.mac.uppercased() }.filter { $0 != startMac.uppercased() }
        if !finishMac.isEmpty, !list.contains(finishMac.uppercased()) { list.insert(finishMac.uppercased(), at: 0) }
        return list
    }

    var body: some View {
        Section {
            Picker("Табло", selection: $placeRaw) {
                ForEach(ScoreboardPlace.allCases) { Text($0.title).tag($0.rawValue) }
            }
            .onChange(of: placeRaw) { _ in ble.applyScoreboard(place) }

            if let c = ble.sensorConfig, let b = c.board, ScoreboardPlace.matches(place, sensorBoard: b) == false {
                Label("На подключённом датчике: «\(c.boardTitle ?? "b\(b)")», в настройке — «\(place.title)»",
                      systemImage: "exclamationmark.triangle.fill")
                    .font(.footnote).foregroundStyle(Theme.wait)
            }
            switch ble.scoreboardSync {
            case .idle: EmptyView()
            case .running(let t):
                HStack(spacing: 8) { ProgressView(); Text(t).font(.footnote) }
            case .done(let t):
                Label(t, systemImage: "checkmark.circle.fill").font(.footnote).foregroundStyle(Theme.best)
            case .failed(let t):
                Label(t, systemImage: "exclamationmark.triangle.fill").font(.footnote).foregroundStyle(Theme.wait)
            }
            Button("Настроить оба датчика") { ble.applyScoreboard(place) }
                .disabled(running)
            Button(ble.bridgeScanning ? "Ищу датчики… около 10 с" : "Найти датчики") { ble.bridgeCommand("@scan") }
                .disabled(running || ble.bridgeScanning || !ble.isBridge)
            if let problem = SensorAddresses.roleProblem(config: ble.sensorConfig) {
                Label(problem, systemImage: "xmark.octagon.fill").font(.footnote).foregroundStyle(Theme.worst)
            }
            // Перепутали датчики (старт стоит на финише) — одной кнопкой, без перестановки датчиков на склоне.
            Button("Поменять датчики местами") { ble.swapSensorRoles() }
                .disabled(running || startMac.isEmpty && finishMac.isEmpty)

            HStack {
                Text("Стартовый датчик")
                Spacer()
                Text(startMac.isEmpty ? "ещё не известен" : "Старт · " + SensorAddresses.short(startMac)).foregroundStyle(Theme.secondary).font(.footnote.monospaced())
            }
            if finishChoices.isEmpty {
                HStack {
                    Text("Финишный датчик")
                    Spacer()
                    Text("ещё не известен").foregroundStyle(Theme.secondary).font(.footnote)
                }
            } else {
                Picker("Финишный датчик", selection: $finishMac) {
                    Text("не выбран").tag("")
                    ForEach(finishChoices, id: \.self) { Text($0).font(.footnote.monospaced()).tag($0) }
                }
            }
        } header: {
            HStack { Text("Табло системы"); Spacer(); HelpHint(step: "Штатное табло системы") }
        } footer: {
            Text("Штатное беспроводное табло. Все датчики должны знать, есть ли табло и где оно: если табло нет, а датчики его ждут, финиш теряется; если датчики «без табло», оно пустое. При выборе приложение само запишет табло в стартовый датчик, ненадолго переключит мост на финишный, запишет и вернёт мост на старт — около минуты, только в покое и с телефона оператора. Адреса датчиков приложение запоминает само, когда мост к ним подключён; финишный можно выбрать в списке после «Найти датчики» (мост при этом не переключается). Пока финишный не известен, датчики не меняются. У табло и датчиков должна быть одна группа (номер при включении, например 0115). Включайте табло раньше датчиков.")
        }
    }
}
