import SwiftUI

/// Темы настроек. Первый экран «?» → «Настройки» — короткий список тем, сами настройки лежат внутри темы.
enum SettingsTopic: String, CaseIterable, Identifiable, Hashable {
    case race, phone, sound, data, sensor, service, link

    var id: String { rawValue }

    var title: String {
        switch self {
        case .race: return "Гонка и спортсмены"
        case .phone: return "Этот телефон"
        case .sound: return "Звук и голос"
        case .data: return "Результаты и данные"
        case .sensor: return "Датчик"
        case .service: return "Часы и диагностика"
        case .link: return "Мост и связь"
        }
    }

    /// Что лежит внутри темы — одной строкой под названием.
    var subtitle: String {
        switch self {
        case .race: return "Режим гонки, списки спортсменов"
        case .phone: return "На старте или на финише, тема «Снег», перчатки, кнопки громкости"
        case .sound: return "Объявление результата, вызов на старт, сигнал на финише"
        case .data: return "Для родителей, Яндекс Диск, копия данных, логотип"
        case .sensor: return "Режим работы, калитка, лидар, система, табло"
        case .service: return "Дата и время датчика, аккумулятор, версия прошивки"
        case .link: return "Пароль моста, конец строки, автоподключение"
        }
    }

    var icon: String {
        switch self {
        case .race: return "flag.checkered"
        case .phone: return "iphone"
        case .sound: return "speaker.wave.2.fill"
        case .data: return "tray.full.fill"
        case .sensor: return "dot.radiowaves.left.and.right"
        case .service: return "clock.arrow.circlepath"
        case .link: return "wifi"
        }
    }

    /// Тренировка и приложение.
    static let app: [SettingsTopic] = [.race, .phone, .sound, .data]
    /// Оборудование: команды из этих тем уходят на датчик или мост.
    static let hardware: [SettingsTopic] = [.sensor, .service, .link]

    // Настройки по моменту тренировки (первый экран «Настроек»).
    /// До тренировки: подключить, настроить датчики и табло, поставить часы, выбрать режим и списки.
    static let before: [SettingsTopic] = [.link, .sensor, .service, .race, .phone]
    /// Во время: звук и голос (готовность и пульт — отдельными строками).
    static let during: [SettingsTopic] = [.sound]
    /// После: результаты, выгрузка, страница для родителей.
    static let after: [SettingsTopic] = [.data]
}

/// Строка «Настроек» для экрана, а не темы (готовность, пульт) — в том же виде, что строка темы.
struct MomentRow: View {
    let icon: String
    let title: String
    let subtitle: String
    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: icon)
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(Theme.accent)
                .frame(width: 42, height: 42)
                .background(RoundedRectangle(cornerRadius: 11).fill(Theme.accent.opacity(0.15)))
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.headline).foregroundStyle(Theme.text)
                Text(subtitle).font(.footnote).foregroundStyle(Theme.secondary)
            }
        }
        .padding(.vertical, 6)
    }
}

/// Строка темы на первом экране настроек: значок, название и что внутри.
struct SettingsTopicRow: View {
    let topic: SettingsTopic

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: topic.icon)
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(Theme.accent)
                .frame(width: 42, height: 42)
                .background(RoundedRectangle(cornerRadius: 11).fill(Theme.accent.opacity(0.15)))
            VStack(alignment: .leading, spacing: 3) {
                Text(topic.title).font(.headline).foregroundStyle(Theme.text)
                Text(topic.subtitle).font(.footnote).foregroundStyle(Theme.secondary)
            }
        }
        .padding(.vertical, 6)
    }
}

/// «?» → «Настройки». Без темы — список тем; с темой — настройки этой темы.
struct SettingsView: View {
    @EnvironmentObject var ble: BLEManager
    /// Тема, которую показывает экран; nil — список тем.
    var topic: SettingsTopic? = nil

    @AppStorage(SettingKey.group) private var group = 1
    @AppStorage(SettingKey.sensorNum) private var sensorNum = 1
    @AppStorage(SettingKey.sensorTotal) private var sensorTotal = 2
    @AppStorage(BLEManager.pultSeenKey) private var pultSeen = false
    @AppStorage(SettingKey.mode) private var modeRaw = 0
    @AppStorage(SettingKey.segments) private var segments = 2
    @AppStorage(SettingKey.auto) private var isAuto = false
    @AppStorage(SettingKey.splits) private var splits = false
    @AppStorage(SettingKey.displayTime) private var displayTime = 6
    @AppStorage(SettingKey.width) private var width = 300
    @AppStorage(SettingKey.sensor) private var sensor = 1
    @AppStorage("s.contactsOpen") private var contactsOpen = true

    @AppStorage(SettingKey.lidar) private var hasLidar = false
    @AppStorage(SettingKey.appearance) private var appearanceRaw = Appearance.dark.rawValue
    @AppStorage(SettingKey.phonePlace) private var phonePlace = PhonePlace.start.rawValue
    @AppStorage(SettingKey.finishVideo) private var finishVideo = true
    @AppStorage(SettingKey.liveActivity) private var liveActivity = true
    @AppStorage(SettingKey.voice) private var voice = false
    @AppStorage(SettingKey.voiceCall) private var voiceCall = true
    @AppStorage(SettingKey.intervalBeeps) private var intervalBeeps = true
    @AppStorage(SettingKey.finishSound) private var finishSound = true
    @AppStorage(SettingKey.finishVibration) private var finishVibration = true
    @State private var passwordDraft = ""
    @State private var ownerDraft = ""
    @State private var rememberOwner = false
    @AppStorage(SettingKey.raceVariant) private var variantRaw = RaceVariant.ski.rawValue
    @AppStorage(SettingKey.gloves) private var gloves = false
    @AppStorage(SettingKey.volumeKeys) private var volumeKeys = false

    private var mode: TimerMode { TimerMode(rawValue: modeRaw) ?? .classic }

    var body: some View {
        Group {
            if let topic {
                Form { sections(for: topic) }
                    .navigationTitle(topic.title)
                    .navigationBarTitleDisplayMode(.inline)
            } else {
                topicList
                    .navigationTitle("Настройки")
                    // Крупный заголовок наезжал на «До тренировки» (проверка экранов в симуляторе, 09.12.2026).
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .navigationBarTrailing) { StatusBadge() }
                    }
            }
        }
        .scrollDismissesKeyboard(.interactively)
        // Значения с датчика подставляются, только когда пришёл новый ответ датчика.
        // На onAppear не подставляем: экран выбора (алгоритм, режим) при возврате вызывает onAppear
        // и сбрасывал бы только что выбранное значение.
        .onChange(of: ble.sensorConfig) { applySensorConfig($0) }
    }

    // MARK: Список тем

    private var topicList: some View {
        List {
            // Настройки разложены по моменту: что нужно тренеру сейчас, а не по устройствам.
            Section {
                NavigationLink { TrialRunView() } label: {
                    MomentRow(icon: "figure.skiing.downhill", title: "Пробный заезд",
                              subtitle: "Мост, датчики, радио, табло, калитка и финишный луч — по шагам")
                }
                ForEach(SettingsTopic.before) { t in topicLink(t) }
            } header: {
                Text("До тренировки")
            } footer: {
                Text("Связь с мостом, датчики, табло, часы, режим гонки и списки. Команды из «Мост», «Датчик» и «Часы» уходят на подключённое оборудование.")
            }
            Section {
                NavigationLink { ReadinessScreen() } label: {
                    MomentRow(icon: "checkmark.shield.fill", title: "Готовность системы",
                              subtitle: "Мост, датчики, табло, радио, заряд — зелёное, жёлтое, красное")
                }
                if ble.pultInUse {
                    NavigationLink { PultView() } label: {
                        MomentRow(icon: "keyboard", title: "Выносной пульт", subtitle: "Очередь, интервалы, связь")
                    }
                }
                ForEach(SettingsTopic.during) { t in topicLink(t) }
            } header: {
                Text("Во время тренировки")
            }
            Section {
                ForEach(SettingsTopic.after) { t in topicLink(t) }
            } header: {
                Text("После тренировки")
            } footer: {
                Text("Протокол, Яндекс Диск, страница для родителей, копия данных.")
            }
        }
    }

    private func topicLink(_ t: SettingsTopic) -> some View {
        NavigationLink { SettingsView(topic: t) } label: { SettingsTopicRow(topic: t) }
    }

    @ViewBuilder
    private func sections(for topic: SettingsTopic) -> some View {
        switch topic {
        case .race: raceTopic
        case .phone: phoneTopic
        case .sound: soundTopic
        case .data: dataTopic
        case .sensor: sensorTopic
        case .service: serviceTopic
        case .link: linkTopic
        }
    }

    // MARK: Гонка и спортсмены

    @ViewBuilder
    private var raceTopic: some View {
        Section {
            NavigationLink {
                RaceModesView(embedded: true)
            } label: {
                let v = RaceVariant(rawValue: variantRaw) ?? .ski
                HStack {
                    Label("Режим гонки", systemImage: "square.grid.2x2")
                    Spacer()
                    Text(v.title).font(.footnote).foregroundStyle(Theme.secondary)
                }
            }
        } footer: {
            Text("Лыжи / сноуборд, по времени, челночный бег, параллельный и последовательный старт, шорт-трек. Выбранный режим работает на вкладке «Тренировка».")
        }
        RosterSettingsSection()
        // Выносного пульта может и не быть: раздел появляется, когда пульт хоть раз подключился к мосту.
        if pultSeen || ble.pult.known {
        Section {
            NavigationLink {
                PultView()
            } label: {
                HStack {
                    Label("Выносной пульт", systemImage: "keyboard")
                    Spacer()
                    Text(ble.pult.online ? "на связи" : "нет связи")
                        .font(.footnote)
                        .foregroundStyle(ble.pult.online ? Theme.best : Theme.secondary)
                }
            }
        } footer: {
            Text("Интервалы старта (всем одинаково или по номерам), очередь и события пульта.")
        }
        }
    }

    // MARK: Этот телефон

    @ViewBuilder
    private var phoneTopic: some View {
        Section {
            Picker("Где этот телефон", selection: $phonePlace) {
                ForEach(PhonePlace.allCases) { Text($0.title).tag($0.rawValue) }
            }
            .pickerStyle(.segmented)
            .onChange(of: phonePlace) { new in SessionRole.sync(place: new) }
            if phonePlace == PhonePlace.finish.rawValue {
                Toggle("Кнопка «Видео финиша»", isOn: $finishVideo)
            }
        } header: {
            Text("Телефон")
        } footer: {
            Text(phonePlace == PhonePlace.finish.rawValue
                 ? "Камера включается кнопкой «Включить видео финиша» на «Тренировке», сама не включается. Смотрит на линию финиша и пишет ролик вокруг каждого финиша (\(Int(FinishVideoRecorder.preRoll)) с до и \(Int(FinishVideoRecorder.postRoll)) с после, внизу — время заезда) — для спорных случаев. Ролики — в протоколе у результата. Пока экран приложения открыт; телефон лучше на штатив и на зарядку."
                 : "На старте — набор номеров и «СТАРТ». Если телефон стоит на финише, выберите «На финише»: появится кнопка видео финиша.")
        }
        Section {
            Picker("Тема", selection: $appearanceRaw) {
                ForEach(Appearance.allCases) { Text($0.title).tag($0.rawValue) }
            }
            .pickerStyle(.segmented)
            Toggle("Режим «В перчатках»", isOn: $gloves)
            Toggle("Кнопки громкости: «+» СТАРТ, «−» сошёл", isOn: $volumeKeys)
        } header: {
            Text("Оформление")
        } footer: {
            Text("«Снег» — для яркого солнца: чёрное на белом, крупные цифры, без серых подписей. Светлая — мягче. Кнопки громкости работают на «Тренировке» во время тренировки: «+» — СТАРТ, «−» — окно «сошёл» для первого на трассе; громкость при этом не меняется. «В перчатках» — на «Тренировке» крупные клавиши и только номер, СТАРТ, кто на трассе и табло. Табло на весь экран всегда тёмное.")
        }
        Section {
            Toggle("На экране блокировки", isOn: $liveActivity)
                .onChange(of: liveActivity) { _ in LiveActivityController.shared.refresh() }
        } header: {
            Text("Live Activity")
        } footer: {
            Text("Кто на трассе с бегущим временем и последний финиш с местом — на экране блокировки и в Dynamic Island (iOS 16.1+). Исчезает через 20 минут без стартов и финишей.")
        }
    }

    // MARK: Звук и голос

    @ViewBuilder
    private var soundTopic: some View {
        Section {
            Toggle("Объявлять результат", isOn: $voice)
            if voice {
                Toggle("Вызывать на старт (интервал)", isOn: $voiceCall)
                Button("Проверить голос") { Announcer.shared.say("Номер 12. 31 и 25. Второе место.", interrupt: true) }
            }
            Toggle("Сигналы последних 5 секунд интервала", isOn: $intervalBeeps)
        } header: {
            Text("Голос")
        } footer: {
            Text("На финише телефон говорит номер, время до сотых и место: «Номер 12. 31 и 25. Второе место». В соревновании с интервалом старта — «На старт номер 7» за 10 секунд и короткие сигналы. Звук идёт и в беззвучном режиме.")
        }
        Section {
            Toggle("Звук на финише", isOn: $finishSound)
            Toggle("Вибрация на финише", isOn: $finishVibration)
        } header: {
            Text("Сигнал на финише")
        } footer: {
            Text("Короткий сигнал и вибрация, когда приходит результат. В беззвучном режиме iPhone звука не будет, вибрация останется.")
        }
    }

    // MARK: Результаты и данные

    @ViewBuilder
    private var dataTopic: some View {
        Section {
            NavigationLink {
                LiveResultsView()
            } label: {
                Label("Страница, Яндекс Облако, Telegram", systemImage: "person.3.fill")
            }
            NavigationLink {
                GuideDetailView(guide: Guides.parents)
            } label: {
                Label("Как это работает", systemImage: "questionmark.circle")
            }
        } header: {
            HStack { Text("Живые результаты для родителей"); Spacer(); HelpHint(step: "Главное") }
        } footer: {
            Text("Родители к мосту не подключаются: его сеть — для судей. Результаты — по ссылке в интернете (Яндекс Облако, до 100 человек и больше), в Telegram-канале или на странице в локальной сети с QR-кодом.")
        }
        YandexDiskSection()
        Section {
            NavigationLink { BackupView() } label: {
                Label("Копия и перенос данных", systemImage: "externaldrive.badge.checkmark")
            }
        } footer: {
            Text("Сохранить все результаты и списки одним файлом, восстановить удалённое или перенести данные на другой телефон.")
        }
        Section {
            TeamLogoSettings()
        } header: {
            Text("Логотип команды")
        }
    }

    // MARK: Датчик

    /// Шапка тем про датчик: почему команды сейчас не уйдут и на какой датчик они идут.
    @ViewBuilder
    private func sensorHeader(footer: String) -> some View {
        if ble.sensorUnavailableReason != nil {
            Section { SensorUnavailableBanner() }
        }
        Section {
            ConnectedSensorCard()
        } header: {
            Text("Подключённый датчик")
        } footer: {
            Text(footer)
        }
    }

    @ViewBuilder
    private var sensorTopic: some View {
        sensorHeader(footer: "Все команды на этом экране уходят только на этот датчик. Значения ниже прочитаны с него.")
        systemSection
        ScoreboardSection()
        modeSection
        sensorSection
        lidarSection
        allSection
    }

    // MARK: Часы и диагностика

    @ViewBuilder
    private var serviceTopic: some View {
        sensorHeader(footer: "Команды на этом экране уходят только на этот датчик.")
        clockSection
        TimingSettingsSection()
        serviceSection
        CrashReportsSection()
    }

    // MARK: Мост и связь

    @ViewBuilder
    private var linkTopic: some View {
        Section {
            HStack {
                Text("Связь сейчас")
                Spacer()
                StatusBadge()
            }
        }
        bridgePasswordSection
        linkSection
    }

    /// Подставить в поля то, что сейчас записано в датчике.
    private func applySensorConfig(_ c: SensorConfig?) {
        guard let c else { return }
        if let g = c.group, let n = Int(g) { group = n }
        if let n = c.number, let t = c.total { sensorTotal = t; sensorNum = n }
        if let m = c.mode, TimerMode(rawValue: m) != nil { modeRaw = m }
        if let a = c.isAuto { isAuto = a }
        if let p = c.displayTime, (1...99).contains(p) { displayTime = p }
        if let o = c.external, (1...12).contains(o) { sensor = o }
        if let j = c.contacts { contactsOpen = j == 1 }
        if let h = c.segments, (1...99).contains(h) { segments = h }
        if let y = c.splits { splits = y == 1 }
    }

    private var isStartSensor: Bool { ble.sensorConfig?.isStart ?? true }
    private var sensorRole: String {
        guard let c = ble.sensorConfig, c.number != nil else { return "подключённый датчик" }
        return "датчик «\(c.roleTitle)»"
    }

    private var systemSection: some View {
        Section {
            SendRow(command: Cmd.group(group),
                    confirm: "Номер системы будет записан в \(sensorRole). У всех датчиков одной системы номер должен совпадать, иначе они перестанут слышать друг друга.") {
                Stepper(value: $group, in: 0...9999) {
                    Text("Группа датчиков: **\(group)**")
                }
            }
            SendRow(command: Cmd.sensorId(sensorNum, of: sensorTotal),
                    confirm: "Команда уйдёт в \(sensorRole) и сделает его датчиком № \(sensorNum) из \(sensorTotal)\(sensorNum == 1 ? " (старт)" : sensorNum == sensorTotal ? " (финиш)" : ""). Два датчика с одним номером не работают.") {
                // Шаг 14: два счётчика с шагом 6 наезжали друг на друга (проверка экранов, 09.12.2026).
                VStack(alignment: .leading, spacing: 14) {
                    Stepper(value: $sensorNum, in: 1...max(1, sensorTotal)) {
                        Text("Номер датчика: **\(sensorNum)**")
                    }
                    Stepper(value: $sensorTotal, in: 1...99) {
                        Text("Всего датчиков: **\(sensorTotal)**")
                    }
                }
            }
        } header: {
            HStack { Text("Система"); Spacer(); HelpHint(step: "Штатное табло системы") }
        } footer: {
            Text("Номер системы одинаковый у всех датчиков и у табло, номера датчиков разные: 1 — старт, последний — финиш. Без нужды не меняйте: так настроил производитель. Табло — в разделе ниже, оно настраивается сразу на обоих датчиках.")
        }
        .onChange(of: sensorTotal) { total in
            if sensorNum > total { sensorNum = total }
        }
    }

    private var modeSection: some View {
        Section {
            SendRow(command: Cmd.mode(mode)) {
                Picker("Режим", selection: $modeRaw) {
                    ForEach(TimerMode.allCases) { m in
                        Text("\(m.title) — \(m.subtitle)").tag(m.rawValue)
                    }
                }
            }
            if mode == .shortTrack {
                Text("Для шорт-трека датчик должен быть один: отправьте #i1-1 и задайте время показа результата (#p).")
                    .font(.footnote)
                    .foregroundStyle(Theme.wait)
                Button("Сделать датчик единственным (#i1-1)") {
                    sensorNum = 1; sensorTotal = 1
                    ble.send(Cmd.sensorId(1, of: 1))
                }
                .disabled(!ble.canSendToSensor)
            }
            if mode == .shuttle {
                SendRow(command: Cmd.segments(segments)) {
                    Stepper(value: $segments, in: 1...99) {
                        Text("Отрезков: **\(segments)**")
                    }
                }
            }
            SendRow(command: Cmd.auto(isAuto)) {
                Picker("Подрежим", selection: $isAuto) {
                    Text("Ручной (hand)").tag(false)
                    Text("Авто (auto)").tag(true)
                }
                .pickerStyle(.segmented)
            }
            if isAuto || mode == .shortTrack {
                SendRow(command: Cmd.displayTime(displayTime)) {
                    Stepper(value: $displayTime, in: 1...99) {
                        Text("Показ результата: **\(displayTime) с**")
                    }
                }
            }
            if mode == .classic {
                SendRow(command: Cmd.splits(splits)) {
                    Picker("Промежуточные датчики", selection: $splits) {
                        Text("Время от старта").tag(false)
                        Text("Время отрезков").tag(true)
                    }
                }
            }
        } header: {
            Text("Режим работы")
        } footer: {
            Text(isStartSensor
                 ? "Режим задаётся на стартовом датчике, остальные переключатся сами. Ручной подрежим: каждый старт взводится командой #T. Авто: взводится сам через время показа результата."
                 : "Режим меняет только СТАРТ (датчик № 1). Сейчас мост подключён к \(sensorRole) — датчик ответит «Invalid action».")
                .foregroundColor(isStartSensor ? nil : Theme.wait)
        }
    }

    private var sensorSection: some View {
        Section {
            SendRow(command: Cmd.sensor(sensor)) {
                Picker("Алгоритм", selection: $sensor) {
                    ForEach(ExternalSensor.options, id: \.code) { o in
                        Text("\(o.code). \(o.title)").tag(o.code)
                    }
                }
                .pickerStyle(.navigationLink)
            }
            SendRow(command: Cmd.contacts(normallyOpen: contactsOpen)) {
                Picker("Контакты калитки", selection: $contactsOpen) {
                    Text("Разомкнуты (#j1)").tag(true)
                    Text("Замкнуты (#j0)").tag(false)
                }
                .pickerStyle(.segmented)
            }
        } header: {
            HStack { Text("Внешний сенсор (калитка, пистолет)"); Spacer(); HelpHint(step: "Стартовая калитка") }
        } footer: {
            Text("Выберите алгоритм и нажмите самолётик — новое значение прочитается с датчика. Калитку подключают к стартовому датчику. «Контакты» — какими они бывают, пока калитка закрыта: у большинства калиток разомкнуты (#j1).")
        }
    }

    private var lidarSection: some View {
        Section {
            Toggle("У меня версия с лидаром", isOn: $hasLidar)
            if hasLidar {
                SendRow(command: Cmd.width(width)) {
                    Stepper(value: $width, in: 10...999, step: 10) {
                        Text("Ширина ворот: **\(width) см**")
                    }
                }
            }
        } header: {
            Text("Лидар")
        } footer: {
            Text("Только для версии с лидаром. Ширину ворот задавайте с запасом 40 см, максимум 999 см.")
        }
    }

    private var clockSection: some View {
        Section {
            TimelineView(.periodic(from: .now, by: 1)) { context in
                VStack(alignment: .leading, spacing: 4) {
                    Text(context.date, format: .dateTime.day().month().year().hour().minute().second())
                        .font(.body.monospacedDigit())
                    Text("\(Cmd.date(context.date))   \(Cmd.time(context.date))")
                        .font(.caption.monospaced())
                        .foregroundStyle(.secondary)
                }
            }
            Button {
                ble.sendClock()
            } label: {
                Label("Установить дату и время телефона", systemImage: "clock.arrow.circlepath")
            }
            .disabled(!ble.canSendToSensor || !isStartSensor || ble.clockState == .sending)
            SensorAnswersList(limit: 2, only: { $0.hasPrefix("#d") || $0.hasPrefix("#t") && $0 != Cmd.sync })
        } header: {
            Text("Дата и время")
        } footer: {
            Text(isStartSensor
                 ? "Время ставится на стартовом датчике. Сразу после этого приложение само запускает сверку (#T), чтобы время получил и финиш, и через несколько секунд делает сброс (#c). На экране датчика при включении видно дату и время."
                 : "Дату и время принимает только СТАРТ (датчик № 1). Сейчас мост подключён к \(sensorRole) — подключите его к старту.")
                .foregroundColor(isStartSensor ? nil : Theme.wait)
        }
    }

    private var serviceSection: some View {
        Section {
            Button { ble.send(Cmd.battery) } label: { Label("Напряжение аккумулятора (#e)", systemImage: "battery.75") }
            Button { ble.send(Cmd.version) } label: { Label("Версия прошивки (#v)", systemImage: "info.circle") }
            Button { ble.requestSensorConfig() } label: { Label("Все настройки датчика (?z)", systemImage: "list.bullet.rectangle") }
            SensorAnswersList(only: { !$0.hasPrefix("#d") && !($0.hasPrefix("#t") && $0 != Cmd.sync) })
        } header: {
            Text("Диагностика")
        } footer: {
            Text("Ответ датчика появляется здесь же. Аккумулятор: ≥3,6 В — заряжен, ≤3,3 В — зарядить. Радио между датчиками программа проверяет сама — результат в «Проверке готовности».")
        }
        .disabled(!ble.canSendToSensor)
    }

    private var allSection: some View {
        Section {
            Button {
                ble.sendSequence(allCommands)
            } label: {
                Label("Отправить все настройки", systemImage: "square.and.arrow.up.on.square")
            }
            .disabled(!ble.canSendToSensor)
            // Ответы датчика на команды с этого экрана («Ok», «Invalid action») — тут же, без перехода в «Часы и диагностику».
            SensorAnswersList(only: { !$0.hasPrefix("#d") && !($0.hasPrefix("#t") && $0 != Cmd.sync) })
        } footer: {
            Text(allCommands.joined(separator: "  "))
                .font(.caption.monospaced())
        }
    }

    private var linkSection: some View {
        Section {
            Picker("Конец строки", selection: $ble.lineEnding) {
                ForEach(LineEnding.allCases) { Text($0.title).tag($0) }
            }
            Toggle("Автоподключение к последнему датчику", isOn: $ble.autoReconnect)
        } header: {
            Text("Связь")
        } footer: {
            Text("Serial Bluetooth Terminal по умолчанию отправляет CR+LF. Если датчик не реагирует на команды, попробуйте другой вариант.")
        }
    }

    private var bridgePasswordSection: some View {
        Section {
            SecureField("Пароль моста", text: $passwordDraft)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .onAppear { passwordDraft = ble.bridgePassword }
            Button("Запомнить пароль в приложении") {
                ble.bridgePassword = passwordDraft.trimmingCharacters(in: .whitespaces)
                if ble.isBridge, ble.status.isReady, !ble.bridgePassword.isEmpty {
                    ble.send("@auth \(ble.bridgePassword)")
                }
            }
            .disabled(passwordDraft == ble.bridgePassword)
            if ble.isBridge, case .ready = ble.status, !passwordDraft.isEmpty {
                SecureField("Системный пароль владельца", text: $ownerDraft)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onAppear {
                        let saved = BLEManager.savedOwnerPassword()
                        if ownerDraft.isEmpty { ownerDraft = saved }
                        rememberOwner = !saved.isEmpty
                    }
                Toggle("Запомнить системный пароль на этом телефоне", isOn: $rememberOwner)
                Button("Установить этот пароль на мосту") {
                    BLEManager.saveOwnerPassword(rememberOwner ? ownerDraft.trimmingCharacters(in: .whitespaces) : nil)
                    ble.setBridgePassword(passwordDraft, ownerPassword: ownerDraft)
                }
                .disabled(ble.bridgeAuthFailed || !BLEManager.canSetBridgePassword(passwordDraft) || ble.passwordChange == .sending)
                switch ble.passwordChange {
                case .sending?: Text("Мост меняет пароль…").font(.footnote).foregroundStyle(.secondary)
                case .done?: Text("Пароль на мосту изменён и запомнен в приложении.").font(.footnote).foregroundStyle(Theme.best)
                case .refused(let why)?: Text("Мост отказал: \(why)").font(.footnote).foregroundStyle(Theme.wait)
                case nil: EmptyView()
                }
            }
        } header: {
            HStack { Text("Пароль моста ESP32"); Spacer(); HelpHint(step: "Установите пароль") }
        } footer: {
            Text("Без пароля к мосту может подключиться любой телефон рядом и, например, сбросить результаты. Установите пароль на мосту (не короче \(BLEManager.bridgePasswordMinLength) символов), он сохранится и в приложении. Если пароль на мосту уже есть, введите его и нажмите «Запомнить». Снять пароль с моста можно только с компьютера по USB-кабелю. Мост 2.9: если владелец задал на мосту системный пароль (по USB-кабелю, @setadmin), сменить пароль моста можно только вместе с ним — без него мост откажет. Системный пароль приложение запоминает, только если включить переключатель, и хранит его в связке ключей телефона.")
        }
    }

    private var allCommands: [String] {
        // Номер системы и номер датчика сюда не входят: их меняют только осознанно, кнопками выше.
        var list = [ScoreboardPlace.stored().command, Cmd.mode(mode)]
        if mode == .shuttle { list.append(Cmd.segments(segments)) }
        list.append(Cmd.auto(isAuto))
        if isAuto || mode == .shortTrack { list.append(Cmd.displayTime(displayTime)) }
        if mode == .classic { list.append(Cmd.splits(splits)) }
        list.append(Cmd.sensor(sensor))
        if hasLidar { list.append(Cmd.width(width)) }
        return list
    }
}
