import SwiftUI

/// Одно звено цепочки «телефон → мост → датчик → радио → пульт».
struct ReadinessCheck: Identifiable {
    enum State { case ok, warn, bad, unknown }
    let id: String
    let icon: String
    let title: String
    let detail: String
    let state: State
    var actionTitle: String? = nil
    var action: (() -> Void)? = nil

    var color: Color {
        switch state {
        case .ok: return Theme.best
        case .warn: return Theme.wait
        case .bad: return Theme.worst
        case .unknown: return Theme.secondary
        }
    }

    var symbol: String {
        switch state {
        case .ok: return "checkmark.circle.fill"
        case .warn: return "exclamationmark.triangle.fill"
        case .bad: return "xmark.octagon.fill"
        case .unknown: return "questionmark.circle"
        }
    }
}

enum Readiness {
    /// Проверки, при которых старт или финиш потеряются: красные из них закрывают «СТАРТ»
    /// (удержанием — «Стартовать всё равно»). Пароль, связь моста с датчиком, роли датчиков, табло,
    /// радио между датчиками, заряд датчика. Заряд телефона и моста, пульт — только предупреждают.
    static let startBlockingIDs: Set<String> = ["auth", "sensor-link", "sensor-roles", "scoreboard", "radio", "sensor-bat"]

    static func startBlockers(_ checks: [ReadinessCheck]) -> [ReadinessCheck] {
        checks.filter { $0.state == .bad && startBlockingIDs.contains($0.id) }
    }

    /// Режим датчика должен совпадать с режимом тренировки. Раньше кнопка всегда включала Classic (#f00) —
    /// и в последовательном старте переводила датчик в лыжи, где он ведёт одного спортсмена (07.12.2026).
    /// Режим меняется только при пустой трассе: смена режима сбрасывает отсчёт тех, кто едет.
    /// `blockedBy` — почему этот телефон не может переключить датчик (пульт ведёт старты, «Я смотрю», наблюдатель).
    static func sensorModeCheck(_ c: SensorConfig, variant: RaceVariant, courseEmpty: Bool, blockedBy: String? = nil,
                                apply: @escaping () -> Void) -> ReadinessCheck {
        let want: TimerMode = variant.timerMode
        let modeOK: Bool = c.mode == nil || c.mode == want.rawValue
        // Лыжи — только ручной подрежим: в «Авто» датчик сам взводит старт, без «СТАРТ» на телефоне.
        let autoInSki: Bool = variant == .ski && c.isAuto == true
        // После шорт-трека датчик мог остаться «№ 1 из 1» (старт и финиш сразу) — другим режимам так нельзя.
        let leftAlone: Bool = variant != .shortTrack && c.total == 1
        let matches: Bool = modeOK && !autoInSki && !leftAlone
        let name: String = "«" + variant.title + "»"
        let detail: String
        if matches {
            detail = "Режим датчика подходит для " + name
        } else if leftAlone, blockedBy == nil {
            detail = "Датчик остался «старт и финиш» (№ 1 из 1) после шорт-трека — для " + name + " нужен свой номер в системе"
                + (courseEmpty ? "" : ". Вернуть можно, когда на трассе никого нет")
        } else if let blockedBy {
            detail = "Датчик настроен не для " + name + ". Отсюда не переключить: " + blockedBy
        } else if modeOK && courseEmpty {
            detail = "Подрежим «Авто»: датчик сам взводит старт. Для лыж нужен ручной"
        } else if courseEmpty {
            detail = "Датчик в другом режиме — финиши " + name + " могут не прийти или уйти не тому"
        } else {
            detail = "Датчик настроен не для " + name + ". Переключить можно, когда на трассе никого нет"
        }
        let canApply: Bool = !matches && courseEmpty && blockedBy == nil
        return ReadinessCheck(id: "sensor", icon: "sensor", title: "Датчик: " + c.roleTitle, detail: detail,
                              state: matches ? .ok : .warn,
                              actionTitle: canApply ? "Включить " + name : nil,
                              action: canApply ? apply : nil)
    }

    /// Проверки по звеньям. `courseEmpty` — на трассе никого: только тогда можно ставить часы (это сброс #c).
    /// `variant` — режим текущей тренировки: с ним сверяется режим датчика.
    static func checks(_ ble: BLEManager, courseEmpty: Bool, variant: RaceVariant = .ski,
                       openSensor: @escaping () -> Void) -> [ReadinessCheck] {
        var list: [ReadinessCheck] = []
        // Телефон — мост
        switch ble.status {
        case .demo:
            list.append(.init(id: "link", icon: "iphone", title: "Телефон — мост", detail: "Демо-режим: датчик не нужен, результаты имитируются",
                              state: .warn, actionTitle: "Подключить", action: openSensor))
        case .ready(let name):
            list.append(.init(id: "link", icon: "iphone", title: "Телефон — мост",
                              detail: (ble.isWiFiActive ? "Wi-Fi · " : "Bluetooth · ") + name, state: .ok))
        case .connecting(let name):
            list.append(.init(id: "link", icon: "iphone", title: "Телефон — мост", detail: "Подключение к \(name)…", state: .warn))
        case .disconnected:
            list.append(.init(id: "link", icon: "iphone", title: "Телефон — мост", detail: "Нет связи", state: .bad,
                              actionTitle: "Подключить", action: openSensor))
        }
        guard !ble.demoMode, ble.status.isReady else { return list }

        if ble.isBridge {
            list.append(.init(id: "auth", icon: "lock", title: "Пароль моста",
                              detail: ble.bridgeAuthFailed ? "Мост не принял пароль — команды не проходят" : "Принят или не нужен",
                              state: ble.bridgeAuthFailed ? .bad : .ok))
            let connected = ble.bridgeState.isConnected
            let linkDetail: String = connected ? "Подключён: " + SensorAddresses.name(ble.bridgeState.target) : ble.bridgeState.title
            var linkState: ReadinessCheck.State = .ok
            if !connected { linkState = ble.bridgeState == .unknown ? .unknown : .bad }
            var reconnect: (() -> Void)? = nil
            if !connected { reconnect = { ble.bridgeReconnect() } }
            list.append(ReadinessCheck(id: "sensor-link", icon: "point.3.connected.trianglepath.dotted", title: "Мост — датчик",
                                       detail: linkDetail, state: linkState,
                                       actionTitle: connected ? nil : "Переподключить", action: reconnect))
            // Роли перепутаны: мост на датчике, который считает себя финишным, — старт не засечётся.
            if connected, let problem = SensorAddresses.roleProblem(config: ble.sensorConfig) {
                let d = UserDefaults.standard
                // Простыми шагами с явными типами — так компилятор Swift проверяет выражение быстро.
                let current: String? = ble.bridgeState.target?.uppercased()
                var otherKnown = false
                for key in [SensorAddresses.finishKey, SensorAddresses.startKey] {
                    if let a = d.string(forKey: key)?.uppercased(), a != current { otherKnown = true }
                }
                var actionTitle: String? = nil
                var action: (() -> Void)? = nil
                if courseEmpty {
                    actionTitle = otherKnown ? "Поменять местами" : "Сделать стартовым"
                    if otherKnown { action = { ble.swapSensorRoles() } } else { action = { ble.makeConnectedSensorStart() } }
                }
                let check = ReadinessCheck(id: "sensor-roles", icon: "arrow.left.arrow.right", title: "Роли датчиков", detail: problem,
                                           state: .bad, actionTitle: actionTitle, action: action)
                list.append(check)
            }
            if let b = ble.bridgeBattery {
                let left: Double = BatteryWatch.shared.forecast.hoursLeft("bridge") ?? 9
                var more = ""
                if let t = BatteryWatch.shared.forecast.text("bridge") { more = " · " + t }
                var state: ReadinessCheck.State = .ok
                if b.isLow || left < 0.5 {
                    state = .bad
                } else if (b.percent < 30 || left < 1.5) && !b.charging {
                    state = .warn
                }
                list.append(ReadinessCheck(id: "bridge-bat", icon: "battery.75", title: "Заряд моста", detail: b.text + more, state: state))
            } else {
                list.append(.init(id: "bridge-bat", icon: "battery.75", title: "Заряд моста", detail: "Нет данных (питание от USB?)", state: .unknown))
            }
        }

        // Датчик: роль, режим, заряд
        if let c = ble.sensorConfig {
            // Смена режима сбрасывает датчик: при пульте, ведущем старты, она сняла бы его взвод.
            let blockedBy: String? = ble.sensorSwitching ? "датчик уже меняет режим"
                : ble.pultHoldsSensor ? "пульт ведёт старты"
                : SessionRole.isWatching ? "роль «Я смотрю»"
                : !ble.canSendToSensor ? "команды датчику даёт телефон оператора" : nil
            list.append(sensorModeCheck(c, variant: variant, courseEmpty: courseEmpty, blockedBy: blockedBy) {
                // Сброс, режим и через 3 с после них — перечитать настройки датчика.
                ble.applySensorMode(ModeSetup.apply(variant, sensorTotal: ble.sensorConfig?.total), mode: variant.timerMode.rawValue)
            })
            // Табло: в датчике должно быть то же, что в настройке, иначе финиш теряется или табло пустое.
            let want = ScoreboardPlace.stored()
            if let b = c.board, ScoreboardPlace.matches(want, sensorBoard: b) == false {
                let lost = b != 0 && want == .none
                list.append(.init(id: "scoreboard", icon: "rectangle.on.rectangle", title: "Табло",
                                  detail: "На датчике «\(c.boardTitle ?? "b\(b)")», в настройке — «\(want.title)». "
                                    + (lost ? "Датчики ждут табло и теряют финиш" : "Табло не покажет результаты"),
                                  state: lost ? .bad : .warn,
                                  actionTitle: courseEmpty ? "Настроить" : nil,
                                  action: courseEmpty ? { ble.applyScoreboard(want) } : nil))
            } else if want != .none, c.board != nil {
                list.append(.init(id: "scoreboard", icon: "rectangle.on.rectangle", title: "Табло",
                                  detail: "\(want.title). Включайте табло раньше датчиков", state: .ok))
            }
            if let v = c.battery {
                list.append(.init(id: "sensor-bat", icon: "battery.50", title: "Заряд датчика", detail: String(format: "%.2f В", v),
                                  state: v >= 3.6 ? .ok : v > BLEManager.sensorLowVolts ? .warn : .bad))
            }
        } else {
            list.append(.init(id: "sensor", icon: "sensor", title: "Датчик", detail: "Настройки ещё не прочитаны", state: .unknown,
                              actionTitle: "Опросить", action: { ble.requestSensorConfig(); ble.send(Cmd.battery) }))
        }

        // Этот телефон: на морозе iPhone садится быстрее — предупредить заранее, а не на 5 %.
        if let ph = BatteryWatch.shared.phone() {
            let left: Double = BatteryWatch.shared.forecast.hoursLeft("phone") ?? 9
            var more = ph.charging ? " · заряжается" : ""
            if let t = BatteryWatch.shared.forecast.text("phone") { more = " · " + t }
            var state: ReadinessCheck.State = .ok
            if !ph.charging {
                if ph.percent < 10 || left < 0.5 { state = .bad } else if ph.percent < 25 || left < 1.5 { state = .warn }
            }
            let detail: String = "\(ph.percent)%" + more
            list.append(ReadinessCheck(id: "phone-bat", icon: "iphone", title: "Заряд телефона", detail: detail, state: state))
        }

        // Радио между датчиками: программа проверяет сама после подключения и сама останавливает тест
        let radioDetail: String, radioState: ReadinessCheck.State
        switch ble.radioCheck {
        case .idle: radioDetail = "Проверится само после подключения к стартовому датчику"; radioState = .unknown
        case .running: radioDetail = "Проверяю… около 15 секунд"; radioState = .unknown
        case .done(let text, let level, _): radioDetail = text; radioState = level == .good ? .ok : level == .weak ? .warn : .bad
        case .stuck: radioDetail = "Тест радио не остановился — выключите и включите стартовый датчик"; radioState = .bad
        }
        // Тест радио заканчивается сбросом датчика — при пульте, ведущем старты, он снял бы взвод пульта.
        let canCheck = courseEmpty && ble.radioCheck != .running && !ble.pultHoldsSensor && !ble.sensorSwitching
        list.append(.init(id: "radio", icon: "antenna.radiowaves.left.and.right", title: "Радио старт — финиш",
                          detail: radioDetail, state: radioState,
                          actionTitle: canCheck ? "Проверить" : nil, action: canCheck ? { ble.runRadioCheck() } : nil))

        // Пульт
        let p = ble.pult
        if p.known {
            var pultDetail = "Пропал со связи"
            if p.online {
                pultDetail = "На связи"
                if let b = p.batteryText { pultDetail += " · \(b)" }
                if let t = BatteryWatch.shared.forecast.text("pult") { pultDetail += " · " + t }
            }
            let pultState: ReadinessCheck.State = p.online ? .ok : .bad
            list.append(ReadinessCheck(id: "pult", icon: "keyboard", title: "Выносной пульт", detail: pultDetail,
                                       state: pultState, actionTitle: "Обновить", action: { ble.pultRefresh() }))
        } else if ble.isBridge, ble.pultInUse {
            list.append(.init(id: "pult", icon: "keyboard", title: "Выносной пульт", detail: "Не найден. Если пульт не нужен — не важно",
                              state: .unknown, actionTitle: "Обновить", action: { ble.pultRefresh() }))
        }

        // Журнал моста
        if ble.isBridge {
            let log = ble.bridgeLog
            let pending = ble.bridgeLogPending
            let detail: String
            let state: ReadinessCheck.State
            if log.syncing { detail = "Загружается…"; state = .warn }
            else if !log.known { detail = "Нет данных (старая прошивка моста?)"; state = .unknown }
            else if pending > 0 { detail = "Не загружено записей: \(pending)"; state = .warn }
            else { detail = "Все записи моста (\(log.lastSeq)) — в протоколе"; state = .ok }
            list.append(.init(id: "journal", icon: "tray.full", title: "Журнал моста", detail: detail, state: state,
                              actionTitle: pending > 0 || !log.known ? "Догрузить" : nil,
                              action: { ble.syncBridgeLog() }))
        }

        // Часы датчика: установка — через сброс (#c), поэтому только пока трасса пуста.
        let clockDetail: String
        let clockLevel: ReadinessCheck.State
        switch ble.clockState {
        case .set(let at):
            let f = DateFormatter(); f.dateFormat = "HH:mm:ss"
            let finish: String
            switch ble.clockSync {
            case .running: finish = "Сверяю с финишем (#T) — несколько секунд, «СТАРТ» пока недоступен"
            case .sent: finish = "Сверка с финишем сделана: если он включён и на связи, время на нём то же"
            case .idle, .refused: finish = "Финиш возьмёт время при первом «СТАРТ»"
            }
            clockDetail = "Поставлены на старте в \(f.string(from: at)). \(finish)"; clockLevel = .ok
        case .sending:
            clockDetail = "Ставлю время телефона… около 10 с, затем сверка с финишем"; clockLevel = .unknown
        case .refused:
            clockDetail = "Датчик не принял время с двух попыток. Нажмите «Сброс» на датчике и повторите; время принимает только стартовый датчик"
            clockLevel = .warn
        case .notSet:
            clockDetail = courseEmpty ? "Поставьте время телефона перед стартом (делает сброс #c)" : "Можно, когда на трассе никого нет"
            clockLevel = .unknown
        }
        let canSet = courseEmpty && ble.clockState != .sending
        list.append(.init(id: "clock", icon: "clock", title: "Часы датчика", detail: clockDetail, state: clockLevel,
                          actionTitle: canSet ? (ble.clockState == .notSet ? "Поставить" : "Ещё раз") : nil,
                          action: canSet ? { ble.sendClock() } : nil))
        return list
    }

    /// Опросить всё сразу: настройки и заряд датчика, состояние и заряд моста, пульт, журнал.
    static func refresh(_ ble: BLEManager) {
        guard ble.status.isReady, !ble.demoMode else { return }
        var cmds = ["?z", Cmd.battery]
        if ble.isBridge { cmds = ["@status", "@bat", "@loginfo", "@pult", "@pult R"] + cmds }
        ble.sendSequence(cmds, interval: 0.35)
    }
}

/// Список звеньев «Готовности»: каждое звено — зелёное, жёлтое или красное, рядом — что сделать.
struct ReadinessList: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var session: RaceSession
    var openSensor: () -> Void

    var body: some View {
        List {
            let checks = Readiness.checks(ble, courseEmpty: session.onCourse.isEmpty, variant: session.variant, openSensor: openSensor)
            Section {
                NavigationLink { TrialRunView() } label: {
                    Label("Пробный заезд: калитка → финиш", systemImage: "figure.skiing.downhill").font(.headline)
                }
            }
            Section {
                ForEach(checks) { c in
                    HStack(spacing: 12) {
                        Image(systemName: c.symbol).font(.title2).foregroundStyle(c.color).frame(width: 30)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.title).font(.headline).foregroundStyle(Theme.text)
                            Text(c.detail).font(.caption).foregroundStyle(Theme.secondary)
                        }
                        Spacer(minLength: 6)
                        if let t = c.actionTitle, let a = c.action {
                            Button(t, action: a).buttonStyle(.bordered).font(.caption.weight(.semibold))
                        }
                    }
                    .padding(.vertical, 4)
                }
            } footer: {
                Text("Зелёное — работает, жёлтое — проверьте, красное — не будет результатов. Серое — данных нет: нажмите «Проверить всё».")
            }
        }
        .onAppear { Readiness.refresh(ble) }
    }
}

/// Экран «Готовность» отдельным листом (по строке состояния на «Тренировке»).
struct ReadinessView: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var hub: HubController
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ReadinessList { dismiss(); hub.open(.sensor) }
                .navigationTitle("Готовность")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button { Readiness.refresh(ble) } label: { Label("Проверить всё", systemImage: "arrow.clockwise") }
                            .disabled(!ble.status.isReady || ble.demoMode)
                    }
                }
        }
    }
}

/// «Готовность» внутри «Настроек» («Во время тренировки»): тот же список, без своего листа.
struct ReadinessScreen: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var hub: HubController

    var body: some View {
        ReadinessList { hub.open(.sensor) }
            .navigationTitle("Готовность")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button { Readiness.refresh(ble) } label: { Label("Проверить всё", systemImage: "arrow.clockwise") }
                        .disabled(!ble.status.isReady || ble.demoMode)
                }
            }
    }
}

// MARK: - Мастер первого подключения

/// Пошаговое подключение: шаг → проверка → зелёная галочка → следующий шаг.
/// Проверки те же, что в «Готовности», но по одной и с подсказкой, что сделать.
struct SetupWizardView: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var hub: HubController
    @Environment(\.dismiss) private var dismiss
    /// Шаги, которые пользователь пропустил или подтвердил сам (у первого шага проверки нет).
    @State private var passed: Set<Int> = []

    private struct Step {
        let title: String
        let text: String
        let done: Bool
        var warning: String? = nil
    }

    private var clockSet: Bool { if case .set = ble.clockState { return true }; return false }
    private var radioGood: Bool { if case .done(_, let level, _) = ble.radioCheck { return level == .good }; return false }
    private var radioNote: String? {
        switch ble.radioCheck {
        case .done(let text, let level, _): return level == .good ? nil : text
        case .stuck: return "Тест радио не остановился — выключите и включите стартовый датчик"
        case .running: return "Проверяю… около 15 секунд"
        case .idle: return nil
        }
    }

    private var steps: [Step] {
        let linked = ble.status.isReady && !ble.demoMode
        let sensor = linked && (!ble.isBridge || ble.bridgeState.isConnected)
        return [
            Step(title: "Включите мост и датчики",
                 text: "Мост — от повербанка, в 1–3 метрах от стартового датчика. Датчики — клавишей 1/0, антенны прикручены.",
                 done: passed.contains(0)),
            Step(title: "Подключите iPhone к сети моста",
                 text: "Настройки iPhone → Wi-Fi → «SplitTimeSBL», пароль skiliberty. Надпись «нет интернета» — это нормально. Затем вернитесь сюда и нажмите «Подключиться».",
                 done: linked,
                 warning: ble.bridgeAuthFailed ? "Мост не принял пароль моста — задайте его: «Настройки» → «Мост и связь»" : nil),
            Step(title: "Мост нашёл стартовый датчик",
                 text: "Обычно это занимает до полминуты. Если датчиков рядом несколько — выберите стартовый по адресу.",
                 done: sensor,
                 warning: linked && !sensor ? ble.bridgeState.title : nil),
            Step(title: "Поставьте время телефона на датчик",
                 text: "Нужно, чтобы время стартов в протоколе было верным. Датчик принимает время только в покое. Сразу после этого приложение само сверяет датчики (#T), чтобы время получил и финиш, и делает сброс.",
                 done: sensor && clockSet,
                 warning: ble.clockState == .refused ? "Датчик отказался — подождите полминуты и нажмите ещё раз" : nil),
            Step(title: "Проверьте радио между датчиками",
                 text: "Приложение само включит тест на 13 секунд и остановит его.",
                 done: sensor && radioGood,
                 warning: radioNote)
        ]
    }

    /// Первый шаг, который ещё не выполнен и не пропущен.
    private var current: Int? {
        let list = steps
        return list.indices.first { !list[$0].done && !passed.contains($0) }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    let list = steps
                    ForEach(list.indices, id: \.self) { i in
                        card(i, list[i], active: current == i)
                    }
                    if current == nil {
                        VStack(spacing: 10) {
                            Label("Всё готово к старту", systemImage: "checkmark.seal.fill")
                                .font(.title3.weight(.bold)).foregroundStyle(Theme.best)
                            NavigationLink { TrialRunView() } label: {
                                Text("Пробный заезд").font(.headline).frame(maxWidth: .infinity, minHeight: 48)
                            }
                            .buttonStyle(.bordered)
                            Button { dismiss() } label: {
                                Text("Закрыть").font(.headline).frame(maxWidth: .infinity, minHeight: 48)
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .padding(16)
                        .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
                    }
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Подключение по шагам")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } }
            }
        }
    }

    private func card(_ i: Int, _ step: Step, active: Bool) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Image(systemName: step.done ? "checkmark.circle.fill" : passed.contains(i) ? "arrow.right.circle" : active ? "\(i + 1).circle.fill" : "\(i + 1).circle")
                    .font(.title2)
                    .foregroundStyle(step.done ? Theme.best : active ? Theme.accent : Theme.secondary)
                Text(step.title).font(.headline).foregroundStyle(active || step.done ? Theme.text : Theme.secondary)
                Spacer()
            }
            if active {
                Text(step.text).font(.subheadline).foregroundStyle(Theme.secondary)
                if let w = step.warning {
                    Label(w, systemImage: "exclamationmark.triangle.fill").font(.footnote).foregroundStyle(Theme.wait)
                }
                actions(i)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(Theme.accent, lineWidth: active ? 2 : 0))
    }

    @ViewBuilder private func actions(_ i: Int) -> some View {
        HStack(spacing: 10) {
            switch i {
            case 0:
                Button("Включил, дальше") { passed.insert(0) }.buttonStyle(.borderedProminent)
            case 1:
                Button("Подключиться") { ble.connectWiFi() }.buttonStyle(.borderedProminent)
                Button("Настройки iPhone") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
                .buttonStyle(.bordered)
            case 2:
                Button("Переподключить") { ble.bridgeReconnect() }.buttonStyle(.borderedProminent)
                Button("Выбрать датчик") { dismiss(); hub.openAfterDismiss(.sensor) }.buttonStyle(.bordered)
            case 3:
                Button("Поставить время") { ble.sendClock() }
                    .buttonStyle(.borderedProminent)
                    .disabled(!session.onCourse.isEmpty || ble.clockState == .sending)
            default:
                Button("Проверить радио") { ble.runRadioCheck() }
                    .buttonStyle(.borderedProminent)
                    .disabled(ble.radioCheck == .running || !session.onCourse.isEmpty)
            }
            if i > 0 {
                Button("Пропустить") { passed.insert(i) }.buttonStyle(.borderless).foregroundStyle(Theme.secondary)
            }
        }
        .font(.subheadline.weight(.semibold))
    }
}

/// Прогнозы заряда для всего приложения: мост, пульт, телефон. Обращения — только с главного потока
/// (ответы моста приходят на главный поток, `Readiness.checks` вызывается из экранов).
final class BatteryWatch {
    static let shared = BatteryWatch()
    var forecast = BatteryForecast()

    func bridge(_ b: BridgeBattery) { forecast.record("bridge", percent: Double(b.percent), charging: b.charging) }
    func pult(millivolts: Int, charging: Bool) {
        forecast.record("pult", percent: Double(BridgeBattery(millivolts: millivolts, charging: charging).percent), charging: charging)
    }
    /// Заряд этого телефона (iOS отдаёт его с шагом 5 %, поэтому прогноз появляется не сразу).
    func phone() -> (percent: Int, charging: Bool)? {
        UIDevice.current.isBatteryMonitoringEnabled = true
        let level = UIDevice.current.batteryLevel
        guard level >= 0 else { return nil }
        let state = UIDevice.current.batteryState
        let charging = state == .charging || state == .full
        forecast.record("phone", percent: Double(level * 100), charging: charging)
        return (Int((level * 100).rounded()), charging)
    }
}

// MARK: - Пробный заезд

/// Пробный заезд перед тренировкой: взвести старт, открыть калитку (пересечь стартовый луч), пересечь финишный луч.
/// Его строки «Start» и «Fin» в протокол не попадают — ни вживую, ни потом из журнала моста.
final class TrialRun: ObservableObject {
    static let shared = TrialRun()
    /// Номер на табло во время пробного заезда.
    static let bib = 999
    /// Короче — финишный луч сработал сам (сбит, светит солнце, мешает флажок): 06.12.2026 было 0,25 с.
    static let suspiciousSeconds = 1.0

    enum Phase: Equatable {
        case idle
        case armed            // старт взведён, ждём калитку
        case running(Date)    // калитка открыта, ждём финиш
        case done(Double)     // время пробного заезда, с
        case failed(String)
    }
    @Published private(set) var phase: Phase = .idle
    /// Строки и время пробного заезда — чтобы их же из журнала моста не принять за результат.
    private(set) var window: ClosedRange<Date>?
    private var texts: [String] = []

    var isActive: Bool { phase == .armed || { if case .running = phase { return true }; return false }() }

    func arm(_ ble: BLEManager) {
        texts = []
        window = Date()...Date().addingTimeInterval(600)
        phase = .armed
        ble.sendSequence([Cmd.athlete(Self.bib), Cmd.sync])
        ble.note("пробный заезд: старт взведён (№ \(Self.bib)) — откройте калитку")
    }

    /// Для тестов: взвести без датчика.
    func armForTest() { texts = []; window = Date()...Date().addingTimeInterval(600); phase = .armed }

    func cancel(_ ble: BLEManager? = nil) {
        if isActive { ble?.send(Cmd.reset) }
        phase = .idle
        closeWindow()
    }

    func fail(_ text: String) { phase = .failed(text); closeWindow() }

    /// Строка датчика; true — это строка пробного заезда, в протокол её не пускать.
    func consume(_ line: String) -> Bool {
        guard isActive else { return false }
        switch SensorReply.parse(line) {
        case .start:
            texts.append(line)
            phase = .running(Date())
            return true
        case .finish(let s):
            texts.append(line)
            phase = .done(s)
            closeWindow()
            return true
        case .split:
            texts.append(line)
            return true
        default:
            return false
        }
    }

    /// Запись журнала моста (или его уведомление) относится к пробному заезду.
    func covers(text: String, at date: Date?) -> Bool {
        if texts.contains(where: { $0.trimmingCharacters(in: .whitespaces) == text.trimmingCharacters(in: .whitespaces) }),
           let w = window, let d = date, w.contains(d) || d.timeIntervalSince(w.upperBound) < 30 { return true }
        return false
    }

    /// Финиш от пульта («F 0 0:12.34») — это пробный заезд, а не результат (аудит 07.12.2026). Пульт видит строку
    /// «Fin» датчика и сообщает её финишем; у него никого на трассе, поэтому номер 0. Пробный заезд идёт только
    /// при пустой трассе и свободном пульте, так что номер 0 во время заезда — точно он. После заезда — по времени
    /// до сотой: пульт хранит события, пока мост не на связи, и может прислать финиш через минуты.
    func coversPult(bib: Int, result: String, at date: Date = Date()) -> Bool {
        guard bib == 0, let w = window else { return false }
        if isActive { return true }
        guard date.timeIntervalSince(w.upperBound) < 900, let s = TimeParser.seconds(from: result) else { return false }
        if case .done(let t) = phase, abs(t - s) < 0.02 { return true }
        return texts.contains { line in
            if case .finish(let t) = SensorReply.parse(line) { return abs(t - s) < 0.02 }
            return false
        }
    }

    private func closeWindow() {
        if let w = window { window = w.lowerBound...max(w.lowerBound, Date().addingTimeInterval(5)) }
    }

    /// Что сказать по времени пробного заезда.
    static func verdict(_ seconds: Double) -> (ok: Bool, text: String) {
        if seconds < suspiciousSeconds {
            return (false, "Слишком быстро: финишный луч сработал сам. Выровняйте финишный датчик и отражатель (Sync 3 с), уберите флажки и ветки из луча")
        }
        return (true, "Цепочка работает: старт, радио и финиш. Можно начинать тренировку")
    }
}

/// Мастер «Пробный заезд»: каждое звено — галочка, в конце — время пробного заезда.
struct TrialRunView: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var session: RaceSession
    @ObservedObject private var trial = TrialRun.shared

    private struct Row: Identifiable { let id: String; let title: String; let detail: String; let state: ReadinessCheck.State }

    private var rows: [Row] {
        var r: [Row] = []
        let linked = ble.status.isReady || ble.demoMode
        r.append(Row(id: "link", title: "Телефон — мост", detail: ble.demoMode ? "Демо-режим" : (linked ? "Есть связь" : "Нет связи"),
                     state: linked ? .ok : .bad))
        let connected = ble.demoMode || !ble.isBridge || ble.bridgeState.isConnected
        let problem = SensorAddresses.roleProblem(config: ble.sensorConfig)
        var startDetail: String = ble.isBridge ? SensorAddresses.name(ble.bridgeState.target) : "Подключён"
        if let problem { startDetail = problem }
        if !connected { startDetail = "Мост не подключён к датчику" }
        let startState: ReadinessCheck.State = (!connected || problem != nil) ? .bad : .ok
        r.append(Row(id: "start", title: "Стартовый датчик", detail: startDetail, state: startState))
        let finish: String? = UserDefaults.standard.string(forKey: SensorAddresses.finishKey)
        var finishDetail = "Адрес ещё не известен — пробный заезд всё равно покажет, отвечает ли финиш"
        if let finish { finishDetail = "Финиш · " + SensorAddresses.short(finish) }
        let finishState: ReadinessCheck.State = finish != nil ? .ok : .unknown
        r.append(Row(id: "finish", title: "Финишный датчик", detail: finishDetail, state: finishState))
        let radio: (String, ReadinessCheck.State) = {
            switch ble.radioCheck {
            case .done(let t, let level, _):
                var st: ReadinessCheck.State = .bad
                if level == .good { st = .ok } else if level == .weak { st = .warn }
                return (t, st)
            case .running: return ("Проверяю… около 15 секунд", ReadinessCheck.State.unknown)
            case .stuck: return ("Тест радио не остановился — выключите и включите стартовый датчик", ReadinessCheck.State.bad)
            case .idle: return ("Не проверялось — нажмите «Проверить радио»", ReadinessCheck.State.unknown)
            }
        }()
        r.append(Row(id: "radio", title: "Радио старт — финиш", detail: radio.0, state: radio.1))
        let want = ScoreboardPlace.stored()
        if let b = ble.sensorConfig?.board, ScoreboardPlace.matches(want, sensorBoard: b) == false {
            let boardState: ReadinessCheck.State = (b != 0 && want == .none) ? .bad : .warn
            r.append(Row(id: "board", title: "Табло", detail: "На датчике b\(b), в настройке — «\(want.title)»", state: boardState))
        } else {
            r.append(Row(id: "board", title: "Табло", detail: want.title, state: .ok))
        }
        return r
    }

    private var blocked: String? {
        if !ble.demoMode && !ble.canSendToSensor { return "Нет связи с датчиком" }
        if ble.isBridgeObserver { return "Пробный заезд даёт телефон оператора" }
        if !session.onCourse.isEmpty { return "На трассе спортсмены — дождитесь финиша" }
        if ble.pultBusy { return "Пульт ведёт старты" }
        if ble.radioBusy || ble.clockBusy { return "Идёт проверка радио или установка часов" }
        return nil
    }

    var body: some View {
        List {
            Section {
                ForEach(rows) { row in
                    let c = ReadinessCheck(id: row.id, icon: "", title: row.title, detail: row.detail, state: row.state)
                    HStack(spacing: 12) {
                        Image(systemName: c.symbol).font(.title2).foregroundStyle(c.color).frame(width: 30)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.title).font(.headline).foregroundStyle(Theme.text)
                            Text(c.detail).font(.caption).foregroundStyle(Theme.secondary)
                        }
                    }
                    .padding(.vertical, 2)
                }
                Button("Проверить радио") { ble.runRadioCheck() }
                    .disabled(ble.radioCheck == .running || !session.onCourse.isEmpty)
            } header: {
                Text("Звенья")
            }
            Section {
                stepView
            } header: {
                Text("Пробный заезд")
            } footer: {
                Text("На табло — № \(TrialRun.bib). Время пробного заезда в протокол не попадает. Меньше секунды — финишный луч срабатывает сам: выровняйте датчик.")
            }
        }
        .navigationTitle("Пробный заезд")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { Readiness.refresh(ble) }
        .onDisappear { if trial.isActive { trial.cancel(ble) } }
    }

    @ViewBuilder private var stepView: some View {
        switch trial.phase {
        case .idle, .failed:
            if case .failed(let t) = trial.phase {
                Label(t, systemImage: "xmark.octagon.fill").foregroundStyle(Theme.worst)
            }
            if let why = blocked {
                Label(why, systemImage: "exclamationmark.triangle.fill").foregroundStyle(Theme.wait)
            }
            Button { trial.arm(ble) } label: {
                Label("Взвести старт", systemImage: "flag.checkered").font(.headline).frame(maxWidth: .infinity, minHeight: 48)
            }
            .buttonStyle(.borderedProminent)
            .disabled(blocked != nil)
        case .armed:
            Label("Откройте калитку или пересеките стартовый луч", systemImage: "1.circle.fill").font(.headline)
            Button("Отменить", role: .cancel) { trial.cancel(ble) }
        case .running(let at):
            TimelineView(.periodic(from: at, by: 0.1)) { ctx in
                Text(String(format: "%.1f с", ctx.date.timeIntervalSince(at)))
                    .font(Theme.digits(44)).foregroundStyle(Theme.text)
            }
            Label("Старт засчитан. Пересеките финишный луч", systemImage: "2.circle.fill").font(.headline)
            Button("Отменить", role: .cancel) { trial.cancel(ble) }
        case .done(let s):
            let v = TrialRun.verdict(s)
            Text(String(format: "%.2f с", s)).font(Theme.digits(56)).foregroundStyle(v.ok ? Theme.best : Theme.worst)
            Label(v.text, systemImage: v.ok ? "checkmark.seal.fill" : "xmark.octagon.fill")
                .foregroundStyle(v.ok ? Theme.best : Theme.worst)
            Button("Ещё раз") { trial.arm(ble) }.disabled(blocked != nil)
        }
    }
}
