import SwiftUI

/// «Настройки» → «Гонка и спортсмены» → «Режим гонки»: нажатие на режим открывает его описание, кнопка «Выбрать этот режим»
/// делает его текущим — и вкладка «Тренировка» работает уже в нём (ввод номера, статистика, табло).
struct RaceModesView: View {
    /// Внутри другого экрана с навигацией (настройки, «Тренировка и соревнование») — без своей NavigationStack.
    var embedded = false
    @AppStorage(SettingKey.raceVariant) private var variantRaw = RaceVariant.ski.rawValue
    @State private var info: RaceVariant?

    var body: some View {
        if embedded {
            list.navigationTitle("Режим гонки")
        } else {
            NavigationStack {
                list
                    .navigationTitle("Режимы гонки")
                    .toolbar {
                        ToolbarItem(placement: .navigationBarLeading) { GuidesButton() }
                        ToolbarItem(placement: .navigationBarTrailing) { StatusBadge() }
                    }
            }
        }
    }

    private var list: some View {
            ScrollView {
                VStack(spacing: 12) {
                    ForEach(RaceVariant.allCases) { v in
                        Button { info = v } label: { tile(v) }
                            .buttonStyle(.plain)
                    }
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .sheet(item: $info) { v in ModeInfoSheet(variant: v) }
    }

    private func tile(_ v: RaceVariant) -> some View {
        let selected = v.rawValue == variantRaw
        return Card {
            HStack(spacing: 14) {
                Image(systemName: v.icon)
                    .font(.system(size: 24, weight: .bold))
                    .foregroundStyle(Theme.accent)
                    .frame(width: 52, height: 52)
                    .background(RoundedRectangle(cornerRadius: 14).fill(Theme.cardHighlight))
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 8) {
                        Text(v.title).font(.headline).foregroundStyle(Theme.text)
                        if selected {
                            Text("ВЫБРАН")
                                .font(.caption2.weight(.heavy))
                                .padding(.horizontal, 6).padding(.vertical, 2)
                                .background(Capsule().fill(Theme.best))
                                .foregroundStyle(.black)
                        }
                    }
                    Text(v.subtitle).font(.footnote).foregroundStyle(Theme.secondary)
                }
                Spacer()
                Image(systemName: "info.circle").foregroundStyle(Theme.secondary)
            }
        }
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(selected ? Theme.best.opacity(0.7) : .clear, lineWidth: 2))
    }
}

/// Окно описания режима с кнопкой «Выбрать этот режим».
struct ModeInfoSheet: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var hub: HubController
    @EnvironmentObject var session: RaceSession
    @Environment(\.dismiss) private var dismiss
    @AppStorage(SettingKey.raceVariant) private var variantRaw = RaceVariant.ski.rawValue
    @AppStorage(SettingKey.mode) private var modeRaw = 0
    @AppStorage(SettingKey.sensorNum) private var sensorNum = 1
    @AppStorage(SettingKey.sensorTotal) private var sensorTotal = 2
    let variant: RaceVariant

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(spacing: 14) {
                        Image(systemName: variant.icon)
                            .font(.system(size: 30, weight: .bold))
                            .foregroundStyle(Theme.accent)
                            .frame(width: 64, height: 64)
                            .background(RoundedRectangle(cornerRadius: 16).fill(Theme.cardHighlight))
                        VStack(alignment: .leading, spacing: 4) {
                            Text(variant.title).font(.title2.weight(.bold)).foregroundStyle(Theme.text)
                            Text(variant.subtitle).font(.subheadline).foregroundStyle(Theme.secondary)
                        }
                    }
                    Card {
                        VStack(alignment: .leading, spacing: 10) {
                            SectionLabel("Как работает", color: Theme.accent)
                            ForEach(Array(variant.details.enumerated()), id: \.offset) { i, line in
                                HStack(alignment: .top, spacing: 10) {
                                    Text("\(i + 1)")
                                        .font(.caption.weight(.heavy))
                                        .frame(width: 22, height: 22)
                                        .background(Circle().fill(Theme.accent))
                                        .foregroundStyle(.black)
                                    Text(line).font(.subheadline).foregroundStyle(Theme.text)
                                        .fixedSize(horizontal: false, vertical: true)
                                }
                            }
                        }
                    }
                    Card {
                        VStack(alignment: .leading, spacing: 8) {
                            SectionLabel("Что нужно")
                            Text(variant.equipment).font(.subheadline).foregroundStyle(Theme.text)
                                .fixedSize(horizontal: false, vertical: true)
                            Text("Команда датчику: " + ModeSetup.preview(variant, sensorTotal: ble.sensorConfig?.total).joined(separator: "  "))
                                .font(.caption.monospaced()).foregroundStyle(Theme.secondary)
                        }
                    }
                    if !ble.canSendToSensor {
                        Text("Датчик не подключён: режим выберется в приложении, а команды датчику уйдут, когда нажмёте «Настроить датчик» на вкладке «Тренировка».")
                            .font(.footnote).foregroundStyle(Theme.accent)
                    }
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .safeAreaInset(edge: .bottom) {
                VStack(spacing: 8) {
                    if changeBlockedByPult {
                        Text(ble.sensorSwitching ? "Датчик ещё меняет режим — несколько секунд."
                                                 : "Пульт ведёт старты — режим можно сменить, когда у пульта опустеют очередь и трасса.")
                            .font(.caption).foregroundStyle(Theme.wait)
                            .multilineTextAlignment(.center)
                    }
                    Button {
                        choose()
                    } label: {
                        Label(variant.rawValue == variantRaw ? "Перейти к этому режиму" : "Выбрать этот режим",
                              systemImage: "checkmark.circle.fill")
                            .font(.title3.weight(.bold))
                            .frame(maxWidth: .infinity, minHeight: 56)
                    }
                    .buttonStyle(.borderedProminent)
                    // Смена режима сбрасывает датчик — пока пульт ведёт старты, режим не меняем (07.12.2026).
                    .disabled(changeBlockedByPult)
                }
                .padding()
                .background(Theme.background)
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } }
            }
        }
    }

    /// Смену режима не начинаем, пока пульт ведёт старты или датчик ещё меняет прошлый режим: иначе отложенные
    /// команды прошлой смены придут после новых и датчик останется не в том режиме (07.12.2026).
    private var changeBlockedByPult: Bool { (ble.pultHoldsSensor || ble.sensorSwitching) && variant.rawValue != variantRaw }

    private func choose() {
        guard !changeBlockedByPult else { Haptics.error(); return }
        // Команды датчику — только если режим меняется или датчик ещё не в нём
        // (повторно во время забега их слать не нужно: датчик ответит «Invalid action»).
        let needSetup = variant.rawValue != variantRaw || modeRaw != variant.timerMode.rawValue
            || (variant != .shortTrack && sensorTotal == 1)
            || (variant != .shortTrack && ble.sensorConfig?.total == 1)
            || (ble.sensorConfig?.mode != nil && ble.sensorConfig?.mode != variant.timerMode.rawValue)
        var didReset = false
        if variant.rawValue != variantRaw {
            variantRaw = variant.rawValue
            let hadRiders: Bool = !session.onCourse.isEmpty
            session.clearCourse()
            // Датчик тоже забывает, кто на трассе (#c уходит раньше команд режима).
            didReset = ble.resetAfterClearingCourse(hadRiders: hadRiders, watching: SessionRole.isWatching)
        }
        session.variant = variant
        let doSetup: Bool = needSetup && ble.canSendToSensor && !ble.pultHoldsSensor
        let setup: [String] = doSetup ? ModeSetup.apply(variant, sensorTotal: ble.sensorConfig?.total) : []
        if didReset {
            // После сброса датчик 2–3 с занят: команды режима — через 3 с, «СТАРТ» до тех пор закрыт.
            ble.sendModeAfterReset(setup, mode: doSetup ? variant.timerMode.rawValue : nil)
        } else if doSetup, session.onCourse.isEmpty {
            ble.applySensorMode(setup, mode: variant.timerMode.rawValue)
        } else if doSetup {
            ble.sendSequence(setup)
            ble.assumeSensorMode(variant.timerMode.rawValue, sending: Cmd.span(setup))
        }
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        dismiss()
        hub.isOpen = false
        hub.goTraining()
    }
}

/// Команды, которые переводят датчик в режим (с текущими параметрами из настроек).
enum ModeSetup {
    /// Номер датчика в системе до перехода на шорт-трек — чтобы вернуть его при уходе с шорт-трека.
    static let savedNumKey = "s.sensorNum.beforeShortTrack"
    static let savedTotalKey = "s.sensorTotal.beforeShortTrack"

    /// Какой номер датчика вернуть при уходе с шорт-трека (по умолчанию «№ 1 из 2»).
    static var restoreID: (num: Int, total: Int) {
        let d = UserDefaults.standard
        let num = d.object(forKey: savedNumKey) as? Int ?? 1
        let total = max(2, d.object(forKey: savedTotalKey) as? Int ?? 2)
        return (min(num, total), total)
    }

    /// Шорт-трек оставил в системе один датчик (#i1-1) — для других режимов номер надо вернуть.
    /// `sensorTotal` — что сообщил сам датчик (?z). Настройки приложения меняются сразу, а команды уходят через
    /// 3 с: если датчик их не принял (канал у пульта, обрыв), он остался «№ 1 из 1», а приложение считало номер
    /// возвращённым и больше его не слало — лыжи после шорт-трека ломались (аудит 08.12.2026).
    /// `includePending` — и тогда, когда номер отправлен, но датчик его ещё не подтвердил (`restorePending`).
    /// Смена режима сбрасывает датчик, поэтому такой повтор — только когда на трассе никого нет.
    static func needsRestore(for variant: RaceVariant, sensorTotal: Int? = nil, includePending: Bool = false) -> Bool {
        variant != .shortTrack
            && ((UserDefaults.standard.object(forKey: SettingKey.sensorTotal) as? Int ?? 2) == 1 || sensorTotal == 1
                || (includePending && restorePending))
    }

    /// Номер датчика после шорт-трека отправлен, но датчик ещё не подтвердил его ответом «?z». Настройки приложения
    /// уже «№ 1 из 2», и раньше повтор считался ненужным: команда терялась (канал у пульта, обрыв) — и утро лыж
    /// с пульта шло одним датчиком; пульт номер датчика не шлёт (аудит 08.12.2026). Пока флаг стоит, команда
    /// повторяется при старте с телефона на пустую трассу, а «Тренировка» показывает предупреждение.
    static let restorePendingKey = "s.sensorIdRestorePending"
    static var restorePending: Bool { UserDefaults.standard.bool(forKey: restorePendingKey) }

    /// Датчик ответил своими настройками: номер вернулся — ожидание снимается.
    static func sensorReported(_ c: SensorConfig) {
        guard restorePending, let t = c.total, t >= 2, c.number == restoreID.num else { return }
        UserDefaults.standard.removeObject(forKey: restorePendingKey)
    }

    /// Что уйдёт на датчик при настройке режима (без изменения настроек) — для подписи.
    static func preview(_ variant: RaceVariant, sensorTotal: Int? = nil, includePending: Bool = false) -> [String] {
        var list = commands(for: variant)
        if needsRestore(for: variant, sensorTotal: sensorTotal, includePending: includePending) {
            list.insert(Cmd.sensorId(restoreID.num, of: restoreID.total), at: 0)
        }
        return list
    }

    /// Настроить режим: запоминает режим и номер датчика в настройках и возвращает команды для датчика.
    /// На шорт-трек: запоминает прежний номер (например, № 1 из 2) и ставит № 1 из 1.
    /// С шорт-трека на другой режим: возвращает прежний номер (по умолчанию № 1 из 2).
    static func apply(_ variant: RaceVariant, sensorTotal: Int? = nil, includePending: Bool = false) -> [String] {
        let d = UserDefaults.standard
        let list = preview(variant, sensorTotal: sensorTotal, includePending: includePending)
        let num = d.object(forKey: SettingKey.sensorNum) as? Int ?? 1
        let total = d.object(forKey: SettingKey.sensorTotal) as? Int ?? 2
        if variant == .shortTrack {
            if total != 1 {
                d.set(num, forKey: savedNumKey)
                d.set(total, forKey: savedTotalKey)
            }
            d.set(1, forKey: SettingKey.sensorNum)
            d.set(1, forKey: SettingKey.sensorTotal)
            d.removeObject(forKey: restorePendingKey)
        } else {
            if total == 1 {
                let r = restoreID
                d.set(r.num, forKey: SettingKey.sensorNum)
                d.set(r.total, forKey: SettingKey.sensorTotal)
            }
            // Номер датчику ушёл — ждём его подтверждения.
            if list.first?.hasPrefix("#i") == true { d.set(true, forKey: restorePendingKey) }
        }
        d.set(variant.timerMode.rawValue, forKey: SettingKey.mode)
        return list
    }

    static func commands(for variant: RaceVariant) -> [String] {
        let d = UserDefaults.standard
        let isAuto = d.bool(forKey: SettingKey.auto)
        let segments = d.object(forKey: SettingKey.segments) as? Int ?? 2
        let splits = d.bool(forKey: SettingKey.splits)
        let displayTime = d.object(forKey: SettingKey.displayTime) as? Int ?? 6
        var list: [String] = []
        if variant == .shortTrack { list.append(Cmd.sensorId(1, of: 1)) }
        list.append(Cmd.mode(variant.timerMode))
        // Лыжи: всегда ручной подрежим. Режим «По времени» с «Авто» оставлял датчик взводить старт самому —
        // пересечение луча без «СТАРТ» на телефоне давало отсчёт без номера (07.12.2026).
        if variant == .ski { list.append(Cmd.auto(false)); return list }
        if variant == .shuttle { list.append(Cmd.segments(segments)) }
        list.append(Cmd.auto(isAuto))
        if isAuto || variant == .shortTrack { list.append(Cmd.displayTime(displayTime)) }
        if variant == .timeTrial { list.append(Cmd.splits(splits)) }
        return list
    }
}

extension RaceVariant {
    /// Подробное описание для окна режима — по описанию режимов производителя (ФОТО-ФИНИШ.РФ).
    var details: [String] {
        switch self {
        case .ski:
            return ["Режим Classic: замер времени между СТАРТом и ФИНИШем. Датчик ведёт одного спортсмена: новый «СТАРТ», пока предыдущий на трассе, сбрасывает его время — приложение переспросит. Для нескольких на трассе — «Последовательный старт».",
                    "Наберите номер стартующего и нажмите «СТАРТ» — датчик взводится (#T), старт фиксирует луч или калитка.",
                    "Финиш записывается тому, кто ушёл со старта: если датчик сообщает старты, учитываются только подтверждённые — кто не ушёл со старта, финиш не получит.",
                    "Сошёл — кнопка «DNF» у спортсмена в списке «На трассе»."]
        case .timeTrial:
            return ["Classic — замер времени между СТАРТом и ФИНИШем.",
                    "Ручной (hand): перед каждым стартом результат обнуляется кнопкой «Старт готов» (Sync).",
                    "Авто (auto): после финиша результат держится на экране заданное время (1–99 с), затем сбрасывается — система готова к следующему участнику.",
                    "Дополнительные датчики (до 15) работают как промежуточные отсечки: время от старта или время отрезков."]
        case .shuttle:
            return ["Используются два датчика.",
                    "Замеряется время от СТАРТа до ФИНИША и обратно.",
                    "Количество отрезков задаётся до 99 — после последнего датчик выдаёт итоговое время."]
        case .parallel:
            return ["Один СТАРТ и до 14 ФИНИШей.",
                    "Время запускается лучом или пистолетом / кнопкой на старте.",
                    "Каждый финишный датчик показывает время своей дорожки.",
                    "Подрежим «Все датчики на ФИНИШЕ»: старт подаётся через первый датчик, все датчики стоят на финише.",
                    "В приложении у каждой дорожки свой номер спортсмена: результат записывается номеру своей дорожки, видно место в заезде и отставание."]
        case .turn:
            return ["Следующий спортсмен стартует, не дожидаясь финиша предыдущего.",
                    "На старте показывается номер стартовавшего, на финише — результат последнего финишировавшего.",
                    "На трассе одновременно до 20 участников.",
                    "Сошёл — кнопка «DNF» (#u) снимает спортсмена."]
        case .shortTrack:
            return ["Один датчик работает одновременно как СТАРТ и ФИНИШ.",
                    "Время круга и суммарное время выводятся на дисплей датчика, в приложение и на табло.",
                    "«Показ результата» — сколько секунд держать время круга на экране."]
        }
    }

    /// Что нужно для режима.
    var equipment: String {
        switch self {
        case .ski: return "Стартовый датчик с калиткой или лучом, финишный датчик, мост рядом со стартом."
        case .timeTrial: return "Датчики СТАРТ и ФИНИШ; для отсечек — дополнительные датчики (до 15)."
        case .shuttle: return "Два датчика: на старте и на финише отрезка."
        case .parallel: return "Датчик СТАРТ (или пистолет / кнопка) и финишный датчик на каждую дорожку (до 14)."
        case .turn: return "Датчики СТАРТ и ФИНИШ."
        case .shortTrack: return "Один датчик на линии круга."
        }
    }

    /// Нужен ли ручной ввод номера спортсмена (в лыжах номер набирается в стартовом блоке).
    var needsAthleteCard: Bool { [.timeTrial, .turn].contains(self) }
}

/// Параметры режима и кнопка «Настроить датчик» — на вкладке «Тренировка» для режимов, кроме лыж.
struct ModeSetupCard: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var session: RaceSession
    let variant: RaceVariant

    @AppStorage(SettingKey.mode) private var modeRaw = 0
    @AppStorage(SettingKey.auto) private var isAuto = false
    @AppStorage(SettingKey.segments) private var segments = 2
    @AppStorage(SettingKey.splits) private var splits = false
    @AppStorage(SettingKey.displayTime) private var displayTime = 6
    @AppStorage(SettingKey.sensorNum) private var sensorNum = 1
    @AppStorage(SettingKey.sensorTotal) private var sensorTotal = 2

    var body: some View { setupCard }

    private var isActiveOnSensor: Bool { modeRaw == variant.timerMode.rawValue }

    private var setupCard: some View {
        Card {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 12) {
                    Image(systemName: variant.icon)
                        .font(.title2.weight(.bold))
                        .foregroundStyle(Theme.accent)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(variant.subtitle).font(.subheadline).foregroundStyle(Theme.text)
                        Text(isActiveOnSensor ? "Датчик в этом режиме (последняя отправка)" : "Датчик ещё не переведён в этот режим")
                            .font(.caption)
                            .foregroundStyle(isActiveOnSensor ? Theme.best : Theme.accent)
                    }
                }

                if variant == .shuttle {
                    Stepper(value: $segments, in: 1...99) { Text("Отрезков: **\(segments)**") }
                }
                if variant == .timeTrial {
                    Picker("Промежуточные", selection: $splits) {
                        Text("Время от старта").tag(false)
                        Text("Время отрезков").tag(true)
                    }
                    .pickerStyle(.segmented)
                }
                if variant != .shortTrack {
                    Picker("Подрежим", selection: $isAuto) {
                        Text("Ручной (hand)").tag(false)
                        Text("Авто (auto)").tag(true)
                    }
                    .pickerStyle(.segmented)
                }
                if isAuto || variant == .shortTrack {
                    Stepper(value: $displayTime, in: 1...99) { Text("Показ результата: **\(displayTime) с**") }
                }
                if variant == .shortTrack {
                    Text("Для шорт-трека датчик в системе один: будет отправлено #i1-1. При переходе на другой режим приложение само вернёт прежний номер датчика (по умолчанию № 1 из 2).")
                        .font(.caption).foregroundStyle(Theme.accent)
                } else if sensorTotal == 1 || ble.sensorConfig?.total == 1 {
                    Text("После шорт-трека в системе один датчик — при настройке вернётся «№ \(ModeSetup.restoreID.num) из \(ModeSetup.restoreID.total)».")
                        .font(.caption).foregroundStyle(Theme.accent)
                }

                Button {
                    ble.applySensorMode(ModeSetup.apply(variant, sensorTotal: ble.sensorConfig?.total), mode: variant.timerMode.rawValue)
                } label: {
                    Label("Настроить датчик на этот режим", systemImage: "slider.horizontal.3")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                // Команды режима сбрасывают отсчёт: не во время забега и не поверх пульта (07.12.2026).
                .disabled(!ble.canSendToSensor || !session.onCourse.isEmpty || ble.pultHoldsSensor || ble.sensorSwitching)
                if !session.onCourse.isEmpty || ble.pultHoldsSensor {
                    Text(ble.pultHoldsSensor ? "Пульт ведёт старты — настройте, когда у пульта опустеют очередь и трасса."
                                             : "На трассе спортсмены — настройте датчик, когда трасса пуста.")
                        .font(.caption).foregroundStyle(Theme.wait)
                }

                Text(ModeSetup.preview(variant, sensorTotal: ble.sensorConfig?.total).joined(separator: "  "))
                    .font(.caption2.monospaced())
                    .foregroundStyle(Theme.secondary)
            }
        }
    }
}

/// Кнопки датчика для режима: «Старт готов», демо-финиш, сброс, лазер, DNF.
struct ModeControls: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var heat: ParallelHeat
    @EnvironmentObject var session: RaceSession
    let variant: RaceVariant

    var body: some View {
        VStack(spacing: 12) {
            BigButton(title: "Старт готов",
                      subtitle: ble.pultHoldsSensor ? "стартом управляет пульт" : "Sync · #T",
                      systemImage: "flag.checkered", color: Theme.best) {
                session.releaseStartGate()
                if variant == .parallel { heat.newHeat(); heat.markStart(demo: ble.demoMode) }   // новый заезд: дорожки ждут финиш
                ble.send(Cmd.sync)
            }
            // Пульт ведёт старты — «старт готов» с телефона сбил бы его взвод; датчик меняет режим (07.12.2026).
            .disabled(ble.pultHoldsSensor || ble.sensorSwitching)
            .opacity(ble.pultHoldsSensor || ble.sensorSwitching ? 0.45 : 1)
            if ble.demoMode {
                BigButton(title: ble.demoOnCourse > 0 ? "ФИНИШ (демо) · на трассе \(ble.demoOnCourse)" : "ФИНИШ (демо)",
                          subtitle: ble.demoOnCourse > 0 ? "или дождитесь — финиш придёт сам" : "сначала нажмите «Старт готов»",
                          systemImage: "flag.2.crossed", color: Theme.accent) {
                    ble.demoFinishNext()
                }
                .disabled(ble.demoOnCourse == 0)
                .opacity(ble.demoOnCourse == 0 ? 0.5 : 1)
            }
            HStack {
                RoundAction(title: "Сброс", code: "#c", systemImage: "arrow.uturn.backward", color: Theme.worst) {
                    ble.send(Cmd.reset)
                    session.clearCourse()   // датчик забыл всех на трассе — и приложение тоже
                }
                // Пульт ведёт старты: сброс снял бы его взвод и очистил его трассу (аудит 08.12.2026).
                .disabled(ble.pultHoldsSensor)
                .opacity(ble.pultHoldsSensor ? 0.45 : 1)
                RoundAction(title: "Лазер", code: "#l", systemImage: "scope", color: .blue) {
                    ble.send(Cmd.laser)
                }
                // Настройка лазера сняла бы взвод пульта (перепроверка 08.12.2026).
                .disabled(ble.pultHoldsSensor)
                .opacity(ble.pultHoldsSensor ? 0.45 : 1)
                if variant == .turn {
                    RoundAction(title: "DNF", code: "#u", systemImage: "xmark.octagon", color: Theme.accent) {
                        ble.send(Cmd.dnf)
                    }
                }
            }
            .padding(.vertical, 8)
            .background(RoundedRectangle(cornerRadius: 20).fill(Theme.card))
        }
        .disabled(!ble.canSendToSensor)
        .opacity(ble.canSendToSensor ? 1 : 0.45)
    }
}
