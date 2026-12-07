import SwiftUI
import CoreBluetooth

struct ConnectView: View {
    @EnvironmentObject var ble: BLEManager
    @State private var showUnnamed = false
    @StateObject private var browser = BridgeBrowser()

    private var visibleDevices: [DiscoveredDevice] {
        showUnnamed ? ble.devices : ble.devices.filter { $0.hasName }
    }

    var body: some View {
        Group {
            List {
                statusSection
                linkPicker
                if ble.linkKind == .wifi && !ble.status.isReady {
                    WiFiSection(browser: browser)
                }
                if ble.linkKind == .ble, let warning = bluetoothWarning {
                    Section {
                        Label(warning, systemImage: "exclamationmark.triangle.fill")
                            .foregroundStyle(Theme.wait)
                    }
                }
                if ble.isBridge, case .ready = ble.status {
                    BridgeSection()
                    BridgeLogSection()
                }
                if ble.linkKind == .ble { devicesSection }
                Section {
                    Toggle("Демо-режим (без датчика)", isOn: $ble.demoMode)
                } footer: {
                    Text("Позволяет посмотреть приложение без датчика: ответы имитируются.")
                }
                Section("Важно") {
                    Text("Штатный модуль датчика HC-06 (PIN 1234) — классический Bluetooth, iPhone не позволяет сторонним приложениям к нему подключаться. Поэтому телефон подключается к мосту ESP32, а мост — к датчику. С мостом телефон связывается по Bluetooth (до 40–70 м) или по Wi-Fi (дальше, особенно с внешней антенной или уличной точкой доступа).")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle("Датчик")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    HStack(spacing: 12) {
                        NavigationLink { TerminalView() } label: { Image(systemName: "terminal") }
                            .accessibilityLabel("Терминал")
                        StatusBadge()
                    }
                }
            }
            .refreshable { if ble.linkKind == .ble { ble.startScan() } }
            .onAppear {
                if ble.linkKind == .ble && !ble.status.isReady && ble.bluetoothState == .poweredOn { ble.startScan() }
                if ble.linkKind == .wifi { browser.start() }
            }
            .onDisappear {
                ble.stopScan()
                browser.stop()
            }
            .onChange(of: ble.linkKind) { kind in
                if kind == .wifi { browser.start() } else { browser.stop() }
            }
            .onChange(of: ble.bluetoothState) { state in
                if state == .poweredOn && !ble.status.isReady { ble.startScan() }
            }
        }
    }

    private var linkPicker: some View {
        Section {
            Picker("Связь с мостом", selection: Binding(
                get: { ble.linkKind },
                set: { kind in
                    guard kind != ble.linkKind else { return }
                    ble.disconnect()
                    ble.linkKind = kind
                    if kind == .ble, ble.bluetoothState == .poweredOn { ble.startScan() }
                })) {
                Label("Bluetooth", systemImage: "dot.radiowaves.left.and.right").tag(BLEManager.LinkKind.ble)
                Label("Wi-Fi", systemImage: "wifi").tag(BLEManager.LinkKind.wifi)
            }
            .pickerStyle(.segmented)
        } footer: {
            Text(ble.linkKind == .wifi
                 ? "Wi-Fi — для большой дальности. В прошивке моста должно быть LINK_WIFI 1."
                 : "Bluetooth — проще всего, дальность 40–70 м. В прошивке моста должно быть LINK_WIFI 0.")
        }
    }

    private var statusSection: some View {
        Section {
            HStack(spacing: 14) {
                Image(systemName: statusIcon)
                    .font(.title)
                    .foregroundStyle(statusColor)
                    .frame(width: 40)
                VStack(alignment: .leading, spacing: 2) {
                    Text(ble.status.title).font(.headline)
                    if case .connecting = ble.status {
                        Text("Включите датчик и держите его рядом").font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer()
                if case .connecting = ble.status { ProgressView() }
            }
            if case .ready = ble.status {
                Button("Отключиться", role: .destructive) { ble.disconnect() }
                Button("Забыть датчик") { ble.forgetDevice() }
            } else if case .connecting = ble.status {
                Button("Отменить", role: .destructive) { ble.disconnect() }
            }
        }
    }

    private var devicesSection: some View {
        Section {
            ForEach(visibleDevices) { d in
                Button {
                    ble.connect(d)
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(d.name).font(.body.weight(.medium)).foregroundStyle(.primary)
                            Text(d.id.uuidString.prefix(8) + "…").font(.caption2.monospaced()).foregroundStyle(.secondary)
                        }
                        Spacer()
                        SignalBars(rssi: d.rssi)
                        if d.id == ble.lastDeviceID {
                            Image(systemName: "star.fill").foregroundStyle(.yellow).font(.caption)
                        }
                    }
                }
            }
            if visibleDevices.isEmpty {
                Text(ble.isScanning ? "Поиск устройств…" : "Устройства не найдены")
                    .foregroundStyle(.secondary)
            }
            Toggle("Показывать устройства без имени", isOn: $showUnnamed)
        } header: {
            HStack {
                Text("Найденные устройства")
                Spacer()
                if ble.isScanning {
                    ProgressView().controlSize(.small)
                } else {
                    Button("Искать") { ble.startScan() }
                        .font(.caption.weight(.semibold))
                        .disabled(ble.bluetoothState != .poweredOn)
                }
            }
        } footer: {
            Text("Перед подключением включите датчик (клавиша 1/0). Индикатор Bluetooth часто мигает — ждёт подключения, светится постоянно — подключён.")
        }
    }

    private var bluetoothWarning: String? {
        switch ble.bluetoothState {
        case .poweredOff: return "Bluetooth выключен. Включите его в Пункте управления или Настройках."
        case .unauthorized: return "Нет доступа к Bluetooth. Разрешите его: Настройки → СплитТайм SBL → Bluetooth."
        case .unsupported: return "Это устройство не поддерживает Bluetooth LE (например, симулятор). Включите демо-режим."
        default: return nil
        }
    }

    private var statusIcon: String {
        switch ble.status {
        case .ready: return "checkmark.circle.fill"
        case .demo: return "play.circle.fill"
        case .connecting: return "antenna.radiowaves.left.and.right"
        case .disconnected: return "xmark.circle"
        }
    }

    private var statusColor: Color {
        switch ble.status {
        case .ready: return Theme.best
        case .demo: return Theme.wait
        case .connecting: return Theme.wait
        case .disconnected: return .secondary
        }
    }
}

/// Управление мостом ESP32: состояние и выбор датчика.
struct BridgeSection: View {
    @EnvironmentObject var ble: BLEManager

    var body: some View {
        Section {
            HStack(spacing: 12) {
                Image(systemName: icon).foregroundStyle(color).font(.title3)
                Text(ble.bridgeState.title)
                Spacer()
                if case .connecting = ble.bridgeState { ProgressView() }
                if case .disconnected = ble.bridgeState { ProgressView() }
            }
            if ble.bridgeState.isConnected { ConnectedSensorCard() }
            HStack {
                Label("Заряд моста", systemImage: "battery.75")
                Spacer()
                Text(ble.bridgeBattery?.text ?? "нет данных (питание от USB)")
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(ble.bridgeBattery?.isLow == true ? Theme.worst : Theme.secondary)
            }
            if ble.bridgePhones > 1 {
                HStack {
                    Label(ble.bridgeRole == .observer ? "Вы наблюдатель" : "Вы оператор",
                          systemImage: ble.bridgeRole == .observer ? "eye" : "hand.point.up.left.fill")
                    Spacer()
                    Text("телефонов на мосту: \(ble.bridgePhones)").font(.footnote).foregroundStyle(.secondary)
                }
                if ble.bridgeRole == .observer {
                    Button("Стать оператором") { ble.becomeBridgeOperator() }
                    Text("Команды датчику (старт, сброс, режим) отправляет только оператор. Результаты видят все.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            Button {
                ble.bridgeCommand("@scan")
            } label: {
                HStack {
                    Label("Найти датчики рядом", systemImage: "magnifyingglass")
                    Spacer()
                    if ble.bridgeScanning { ProgressView() }
                }
            }
            // Поиск занимает Bluetooth моста и оборвал бы связь с датчиком — мост его не начнёт,
            // пока датчик подключён: сначала «Отключить мост от датчика».
            .disabled(ble.bridgeScanning || ble.bridgeState.isConnected)
            if ble.bridgeState.isConnected {
                Text("Поиск доступен, когда мост отключён от датчика: он прервал бы идущую гонку.")
                    .font(.footnote).foregroundStyle(.secondary)
            }

            ForEach(ble.bridgeDevices) { d in
                Button {
                    ble.bridgeCommand("@connect \(d.mac)")
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            // «Старт · 84:65» / «Финиш · 6D:A4», если роль датчика уже известна.
                            let role = SensorAddresses.name(d.mac)
                            Text(role.contains("·") ? role : d.name).foregroundStyle(.primary)
                            Text(d.mac).font(.caption.monospaced()).foregroundStyle(.secondary)
                        }
                        Spacer()
                        SignalBars(rssi: d.rssi)
                    }
                }
            }

            if case .connected = ble.bridgeState {
                Button("Отключить мост от датчика", role: .destructive) { ble.bridgeCommand("@disconnect") }
            } else if ble.bridgeState.isSearching {
                // Поиск датчика занимает радиомодуль моста: на это время к сети моста трудно подключиться
                // второму телефону или iPad. Остановить, подключить, потом «Подключить снова».
                Button("Остановить поиск датчика") { ble.bridgeCommand("@disconnect") }
            } else if case .paused = ble.bridgeState {
                // Переподключаемся к тому же датчику: @forget сбросил бы выбор.
                Button("Подключить снова") { ble.bridgeReconnect() }
            }
            if ble.bridgeState.target.map({ $0 != BLEManager.defaultSensorName }) ?? false {
                Button("Забыть выбранный датчик") { ble.bridgeCommand("@forget") }
                    .foregroundStyle(.secondary)
            }
            if ble.bridgeAuthFailed {
                // Сразу на экран с паролем: «?» → «Настройки» → «Мост и связь».
                NavigationLink {
                    SettingsView(topic: .link)
                } label: {
                    Label("Мост защищён паролем. Введите его: «Настройки» → «Мост и связь».", systemImage: "lock.fill")
                        .foregroundStyle(Theme.worst)
                }
            }
        } header: {
            Text("Мост ESP32")
        } footer: {
            Text("Подключайте мост к СТАРТУ (датчик № 1): только он принимает «старт готов» (#T), режим и время, и по радио он получает время финиша. Если датчиков несколько, у всех модуль называется HC-06: найдите их и выберите по адресу — мост запомнит выбор. Какой датчик подключён, видно в карточке выше. Мост кладите в 1–3 м от датчика.")
        }
    }

    private var icon: String {
        switch ble.bridgeState {
        case .connected: return "link.circle.fill"
        case .connecting, .disconnected: return "arrow.triangle.2.circlepath.circle"
        default: return "link.badge.plus"
        }
    }

    private var color: Color {
        switch ble.bridgeState {
        case .connected: return Theme.best
        case .connecting, .disconnected: return Theme.wait
        default: return Theme.wait
        }
    }
}

struct SignalBars: View {
    let rssi: Int
    private var level: Int {
        switch rssi {
        case (-60)...: return 4
        case (-70)...: return 3
        case (-80)...: return 2
        default: return 1
        }
    }

    var body: some View {
        HStack(alignment: .bottom, spacing: 2) {
            ForEach(1...4, id: \.self) { i in
                RoundedRectangle(cornerRadius: 1)
                    .fill(i <= level ? Color.accentColor : Color.secondary.opacity(0.3))
                    .frame(width: 4, height: CGFloat(4 + i * 3))
            }
        }
        .accessibilityLabel("Сигнал \(level) из 4")
    }
}

/// Журнал результатов, который мост хранит во флеш-памяти.
struct BridgeLogSection: View {
    @EnvironmentObject var ble: BLEManager
    @State private var confirmClear = false

    var body: some View {
        Section {
            HStack(spacing: 12) {
                Image(systemName: "externaldrive.fill").foregroundStyle(Theme.accent).font(.title3)
                VStack(alignment: .leading, spacing: 2) {
                    if ble.bridgeLog.known {
                        Text("Записей в журнале: \(ble.bridgeLog.lastSeq)")
                        Text(usage).font(.caption).foregroundStyle(.secondary)
                    } else {
                        Text("Журнал моста")
                        Text("Нужна прошивка моста с журналом результатов").font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer()
                if ble.bridgeLog.syncing { ProgressView() }
            }
            if ble.bridgeLog.received > 0 && !ble.bridgeLog.syncing {
                Label("Последняя загрузка: записей \(ble.bridgeLog.received), новых результатов \(ble.bridgeLog.imported)",
                      systemImage: "checkmark.circle")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            Button {
                ble.syncBridgeLog()
            } label: {
                Label("Загрузить пропущенные результаты", systemImage: "arrow.down.circle")
            }
            .disabled(ble.bridgeLog.syncing)
            Button {
                ble.syncBridgeLog(full: true)
            } label: {
                Label("Загрузить всю историю с моста", systemImage: "clock.arrow.circlepath")
            }
            .disabled(ble.bridgeLog.syncing)
            Button("Очистить журнал на мосту", role: .destructive) { confirmClear = true }
                .disabled(ble.bridgeLog.syncing)
        } header: {
            Text("Журнал результатов на мосту")
        } footer: {
            Text("Мост записывает каждый ответ датчика во флеш-память, даже когда телефона нет рядом, и хранит его после выключения питания. При подключении приложение само забирает пропущенные результаты; уже полученные не повторяются. Результаты из журнала помечены «С моста».")
        }
        .confirmationDialog("Очистить журнал на мосту?", isPresented: $confirmClear, titleVisibility: .visible) {
            Button("Очистить", role: .destructive) { ble.clearBridgeLog() }
        } message: {
            Text("Записи на мосту будут удалены. Результаты, уже загруженные в приложение, останутся.")
        }
    }

    private var usage: String {
        let f = ByteCountFormatter()
        f.countStyle = .file
        let used = f.string(fromByteCount: Int64(ble.bridgeLog.usedBytes))
        let total = f.string(fromByteCount: Int64(ble.bridgeLog.totalBytes))
        return "Занято \(used) из \(total)"
    }
}

/// Подключение к мосту по Wi-Fi: его собственная сеть или сеть роутера.
struct WiFiSection: View {
    @EnvironmentObject var ble: BLEManager
    @ObservedObject var browser: BridgeBrowser
    @State private var host = ""

    var body: some View {
        Section {
            VStack(alignment: .leading, spacing: 6) {
                Label("1. Подключите iPhone к сети моста", systemImage: "wifi")
                    .font(.subheadline.weight(.semibold))
                Text("Настройки → Wi-Fi → «SplitTimeSBL», пароль «skiliberty» (если не меняли). iPhone предупредит, что в сети нет интернета, — это нормально.")
                    .font(.footnote).foregroundStyle(.secondary)
                Label("2. Вернитесь сюда и нажмите «Подключиться»", systemImage: "arrow.right.circle")
                    .font(.subheadline.weight(.semibold))
                    .padding(.top, 4)
            }
            .padding(.vertical, 4)

            HStack {
                Text("Адрес")
                TextField(WiFiLink.defaultHost, text: $host)
                    .multilineTextAlignment(.trailing)
                    .keyboardType(.numbersAndPunctuation)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .font(.body.monospaced())
            }
            .onAppear { host = ble.wifiHost }

            Button {
                ble.wifiHost = host.isEmpty ? WiFiLink.defaultHost : host
                ble.connectWiFi()
            } label: {
                HStack {
                    Label("Подключиться по Wi-Fi", systemImage: "link")
                    Spacer()
                    if case .connecting = ble.status { ProgressView() }
                }
            }
            if !browser.found.isEmpty {
                ForEach(browser.found, id: \.self) { r in
                    Button {
                        ble.connectWiFi(endpoint: r.endpoint)
                    } label: {
                        Label("Найден в сети: \(BridgeBrowser.name(of: r))", systemImage: "antenna.radiowaves.left.and.right")
                    }
                }
            }
        } header: {
            Text("Мост по Wi-Fi")
        } footer: {
            Text("Если мост подключён к роутеру или уличной точке доступа, подключите iPhone к той же сети: мост появится в списке «Найден в сети», или введите его адрес (команда @wifi в терминале покажет его). Разрешите приложению доступ к локальной сети, когда iOS спросит.")
        }
    }
}
