import SwiftUI
import UIKit

/// Главный экран «Старт» — в выбранном режиме (по умолчанию лыжи / сноуборд).
/// Режим выбирается на вкладке «Режимы».
/// В центре — стартовый блок: судья вводит номер стартующего и даёт старт.
/// Результат с финиша записывается тому, кто стартовал раньше всех из тех, кто на трассе.
struct SkiRaceView: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var hub: HubController
    @EnvironmentObject var roster: RosterStore
    @State private var showConditions = false
    @State private var attemptsUsed: Int?
    /// Набрали № 999 — это номер пробного заезда: его финиш не попадает в протокол.
    @State private var trialBibTyped = false
    /// Classic ведёт одного спортсмена: спросить, прежде чем новым стартом сбросить время того, кто на трассе.
    @State private var overrideRunner: Int?
    @ObservedObject private var competitions = CompetitionStore.shared
    /// Цель, поставленная в окне «Цель и ориентир», сразу видна под именем в стартовом блоке.
    @ObservedObject private var prefs = AthletePrefsSignal.shared
    @State private var athleteForm: RosterEditView.FormItem?
    @AppStorage(SettingKey.raceVariant) private var variantRaw = RaceVariant.ski.rawValue
    @AppStorage(SettingKey.mode) private var modeRaw = 0
    @AppStorage(SettingKey.athlete) private var athlete = 1
    @State private var entry = ""
    /// Нажали «C»: на табло 000, пока не наберут номер (старт с номером 000 не даём).
    @State private var zeroed = false
    @State private var showBibScanner = false
    /// Номер, которому ставят цель на заезд.
    @State private var goalFor: Int?
    @State private var dnfCandidate: Starter?
    @State private var confirmNewTraining = false
    @State private var showTodayRoster = false
    @State private var showSetup = false
    @State private var summary: TrainingSummary?
    @State private var showWizard = false
    /// Мастер подключения сам открывается один раз — при первом запуске без связи.
    @AppStorage("wizard.offered") private var wizardOffered = false
    /// Только что сделанное действие, которое ещё можно отменить (5 секунд).
    @State private var undo: UndoAction?
    /// «В перчатках»: служебное спрятано под кнопкой «Ещё».
    @State private var moreInGloves = false
    @State private var showParentsQR = false
    /// Когда в последний раз сохраняли полную копию данных и до какого времени отложено напоминание.
    @AppStorage(BackupReminder.savedKey) private var lastFullBackup = 0.0
    @AppStorage(BackupReminder.snoozeKey) private var backupSnooze = 0.0
    @State private var showBackup = false
    /// Когда в последний раз сработал «СТАРТ» — защита от двойного нажатия (в перчатках).
    @State private var lastStartTap = Date.distantPast
    /// До какого момента уходит пачка команд прошлого «СТАРТ» (режим, подрежим, номер, «старт готов»).
    @State private var startSendingUntil = Date.distantPast
    /// Номер последнего старта — если датчик откажет, судья видит, чей старт не принят.
    @State private var lastStartBib: Int?
    /// Роль этого телефона на тренировке: от неё зависит, что показано на рабочем экране.
    @AppStorage("s.role") private var roleRaw = SessionRole.start.rawValue
    private var role: SessionRole { SessionRole(rawValue: roleRaw) ?? .start }
    /// Номер датчика после шорт-трека отправлен и ещё не подтверждён (см. ModeSetup.restorePending).
    @AppStorage(ModeSetup.restorePendingKey) private var sensorIdPending = false
    @State private var confirmDeleteInSetup = false
    @State private var setupKind = 0   // 0 — тренировка, 1 — соревнование
    @State private var confirmEndTraining = false
    @State private var confirmDeleteHistory = false
    @AppStorage(SettingKey.gloves) private var gloves = false
    @AppStorage(SettingKey.volumeKeys) private var volumeKeys = false
    /// Номеронабиратель открыт значком в стартовом блоке.
    @State private var showKeypad = false
    /// «Стартовать всё равно» снял запрет для этих красных проверок; новая красная проверка снова закрывает «СТАРТ».
    @State private var startOverride: Set<String> = []
    /// «Стартовать всё равно», пока пульт ведёт старты — на один старт; снимается после него или когда пульт освободится.
    @State private var pultOverride = false
    @State private var listeningVolume = false

    private var variant: RaceVariant { RaceVariant(rawValue: variantRaw) ?? .ski }
    @AppStorage(SettingKey.phonePlace) private var phonePlace = PhonePlace.start.rawValue
    @AppStorage(SettingKey.finishVideo) private var finishVideo = true
    private var videoOn: Bool { phonePlace == PhonePlace.finish.rawValue && finishVideo }

    /// Карточка параметров режима на экране старта — у режимов с отрезками, подрежимом, показом результата.
    private var showsModeCard: Bool { !gloves && variant != .ski && variant != .turn }

    /// Рабочий экран идущей тренировки или соревнования: номеронабиратель, СТАРТ, «На трассе», табло.
    /// Куски отдельно и через AnyView: один тип workScreen на AZ16 переполнял стек в decodeMangledType (15.12.2026).
    @ViewBuilder private var workScreen: some View {
        AnyView(workScreenLead)
        AnyView(workScreenRole)
        AnyView(workScreenFoot)
    }

    @ViewBuilder private var workScreenLead: some View {
        // На старте последний финиш — под «На трассе» (07.12.2026); у остальных ролей — сверху, как раньше.
        if !(keypadScreen && role == .start) { LastResultCard(mode: variant.title) }
    }

    @ViewBuilder private var workScreenRole: some View {
        if role == .watch {
            // «Я смотрю» — только просмотр, в любом режиме гонки: кто на трассе и табло.
            // Ни старта, ни финиша, ни «Закончить», ни списка, ни правки записей.
            watchBlock
        } else if keypadScreen && role == .start {
            AnyView(startColumn)
        } else if keypadScreen {
            AnyView(finishColumn)
        } else {
            AnyView(otherModeColumn)
        }
    }

    @ViewBuilder private var startColumn: some View {
        // Все режимы с одним стартом — один экран: пульт с кнопками и список «На трассе».
        AnyView(startBlock)
        if !session.onCourse.isEmpty { onCourseCard(actions: true) }
        LastResultCard(mode: variant.title)
        // «Дальше по списку» — внизу: касание ставит спортсмена на старт.
        queueCard
        // Список на тренировку и «Закончить тренировку».
        if !gloves { trainingQuickBar }
        // Параметры режима (отрезки, авто, показ результата) — у режимов, где они есть.
        if showsModeCard { ModeSetupCard(variant: variant) }
        // «В перчатках» на экране только номер, СТАРТ, «На трассе» и последнее время.
        if gloves { glovesMore }
    }

    @ViewBuilder private var finishColumn: some View {
        // «Я на финише»: без номеронабирателя — кто на трассе с кнопкой «ФИНИШ» и табло.
        if session.onCourse.isEmpty {
            Text(role == .finish ? "На трассе никого. Когда дадут старт, здесь появится спортсмен и кнопка «ФИНИШ» на случай, если луч не сработает."
                                 : "На трассе никого. Результаты появятся на табло сами.")
                .font(.subheadline).foregroundStyle(Theme.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
        } else {
            onCourseCard(actions: role == .finish)
        }
        trainingQuickBar
    }

    @ViewBuilder private var otherModeColumn: some View {
        ModeSetupCard(variant: variant)
        if variant == .parallel { ParallelLanesCard(); BracketCard() }
        if variant.needsAthleteCard { AthleteCard() }
        ModeControls(variant: variant)
        trainingQuickBar
    }

    @ViewBuilder private var workScreenFoot: some View {
        if videoOn { FinishCameraCard() }
        if !judgeFocus || moreInGloves {
            ResultsBoardCard(mode: variant.title, limit: role != .start ? 12 : (gloves ? 3 : (keypadScreen ? 5 : 8)),
                             readOnly: role == .watch)
        }
        // В перчатках служебное скрыто, но из роли без номеронабирателя должен быть выход.
        if gloves && role != .start { rolePicker }
        // «В перчатках» — только номер, СТАРТ, кто на трассе и табло; остальное — в «Ещё».
        if !gloves {
            rolePicker
            if keypadScreen && role != .watch { serviceCard }
            if ble.demoMode { DemoBanner() }
            if role != .watch { modeChip }
        }
        // Тренировка (начать, закончить, условия) — в «Ещё» → «Тренировка и соревнование»; здесь только идущее соревнование:
        // его карточка нужна у старта (следующий по старт-листу, DNS, следующая попытка).
        if competitions.active != nil { CompetitionCard() }
    }

    var body: some View {
        // Листы и диалоги — отдельными функциями: одна цепочка на body переполняла стек
        // в decodeMangledType сразу при запуске (AZ16, 15.12.2026).
        racePrompts(AnyView(raceSignals(AnyView(raceHooks(AnyView(raceFrame))))))
    }

    private var raceFrame: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    // Предупреждения о заряде — сразу видны, остальное служебное — внизу экрана.
                    BridgeBatteryBanner()
                    StatusStrip()
                    // Связь пропала посреди работы — подсказка, что проверить, прямо на рабочем экране.
                    if sessionOpen, !ble.demoMode, !ble.canSendToSensor { StartVerdictCard { showWizard = true } }
                    if sessionOpen {
                        // Идёт тренировка или соревнование — рабочий экран: номеронабиратель, СТАРТ, табло.
                        // AnyView режет тип: иначе workScreen вливается в body и телефон падает при запуске.
                        AnyView(workScreen)
                    } else {
                        AnyView(launchColumn)
                    }
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .safeAreaInset(edge: .bottom) {
                if let u = undo { UndoToast(action: u, large: gloves) { u.run(); undo = nil } }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) { GuidesButton() }
            }
            .onAppear {
                session.variant = variant
                if hub.endTrainingRequested {
                    hub.endTrainingRequested = false
                    if results.isTrainingActive { endTraining() }
                }
                // Самый первый запуск без связи — сразу подключение по шагам (после экранов первого запуска).
                if !wizardOffered, UserDefaults.standard.bool(forKey: OnboardingView.doneKey) {
                    wizardOffered = true
                    if !ble.demoMode, !ble.status.isReady, !sessionOpen { showWizard = true }
                }
            }
            // Тренировка пошла (и продолжилась сама) — карточки проверки на экране нет, а она глотала бы старты и финиши.
            .onChange(of: sessionOpen) { open in if open { BeamCheck.shared.close() } }
            .sheet(isPresented: $showParentsQR) { ParentsQRView() }
            .sheet(isPresented: $showBibScanner) {
                BibScannerView(known: Set(roster.active.athletes.map(\.bib)), name: { roster.name($0) }) { n in
                    entry = String(n); zeroed = false
                }
            }
            .sheet(isPresented: $showBackup) {
                NavigationStack {
                    BackupView()
                        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { showBackup = false } } }
                }
            }
        }
    }

    /// При запуске — короткая плашка: настройка, «Начать», и только потом рабочий экран.
    @ViewBuilder private var launchColumn: some View {
        // Ответ на «можно ли стартовать?»: зелёная строка или что сделать, чтобы связь появилась.
        StartVerdictCard { showWizard = true }
        // Тренировка закончилась сама: 2 часа без заездов (09.12.2026).
        if let auto = results.autoEndedAt, !results.isTrainingActive { autoEndedCard(auto) }
        if ble.demoMode { DemoBanner() }
        BeamCheckCard()
        startBanner
        homeHint
        if BackupReminder.due(saved: lastFullBackup, snooze: backupSnooze, hasResults: !results.items.isEmpty) {
            backupReminderCard
        }
        Button { showParentsQR = true } label: {
            Label("QR-код для родителей", systemImage: "qrcode")
                .font(.subheadline.weight(.semibold)).frame(maxWidth: .infinity, minHeight: 44)
                .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
                .foregroundStyle(Theme.accent)
        }
        .buttonStyle(.plain)
    }

    private func raceHooks<V: View>(_ view: V) -> some View {
        view
            .onChange(of: hub.endTrainingRequested) { asked in
                guard asked else { return }
                hub.endTrainingRequested = false
                if results.isTrainingActive { endTraining() }
            }
            .sheet(isPresented: $showSetup) { AnyView(setupSheet) }
            .sheet(item: $summary) { s in TrainingSummaryView(s: s) { summary = nil } }
            .sheet(isPresented: $showWizard) { SetupWizardView() }
            // Кнопки громкости: «+» — СТАРТ (с той же защитой от двойного нажатия), «−» — окно «сошёл» для первого на трассе.
            .onAppear { updateVolumeKeys(visible: true) }
            .onDisappear { updateVolumeKeys(visible: false) }
            .onChange(of: volumeKeys) { _ in updateVolumeKeys(visible: true) }
            .onReceive(VolumeButtons.shared.presses) { press in
                guard volumeKeys, listeningVolume, sessionOpen, role == .start else { return }
                Haptics.tap()
                switch press {
                case .up: start()
                case .down: if let first = session.onCourse.first { dnfCandidate = first } else { Haptics.error() }
                }
            }
            .sheet(item: Binding(get: { goalFor.map { GoalTarget(bib: $0) } }, set: { goalFor = $0?.bib })) { t in
                GoalEditor(bib: t.bib, name: roster.name(t.bib) ?? "", others: roster.active.athletes)
            }
    }

    private func raceSignals<V: View>(_ view: V) -> some View {
        view
            .onChange(of: hub.wizardRequested) { asked in
                guard asked else { return }
                hub.wizardRequested = false
                wizardOffered = true
                showWizard = true
            }
            .onChange(of: competitions.active != nil) { started in
                if started { showSetup = false }
                else { session.releaseStartGate() }
            }
            // Новое значение — из параметра: `variant` в этом замыкании ещё прежний, и режим откатывался.
            .onChange(of: variantRaw) { raw in session.variant = RaceVariant(rawValue: raw) ?? .ski }
            // Связь с датчиком вернулась — снять у него тех, кого сняли в приложении без связи, сразу, а не со следующим
            // финишем (его датчик посчитал бы от их старта).
            .onChange(of: ble.canSendToSensor) { ok in if ok { dropSensorGhosts() } }
            .sheet(isPresented: $showConditions) { ConditionsEditor(date: results.currentDay, followsCurrent: true) }
    }

    private func racePrompts<V: View>(_ view: V) -> some View {
        view
            .alert("№ 999 — номер пробного заезда", isPresented: $trialBibTyped) {
                Button("Понятно", role: .cancel) {}
            } message: {
                Text("Финиш с этим номером не попадает в протокол. Дайте спортсмену другой номер.")
            }
            .alert("№ \(attemptsUsed.map { String(format: "%03d", $0) } ?? "") уже использовал все попытки",
                   isPresented: Binding(get: { attemptsUsed != nil }, set: { if !$0 { attemptsUsed = nil } })) {
                Button("Понятно", role: .cancel) {}
            } message: {
                Text("В этом соревновании у каждого \(competitions.active?.attempts ?? 2) попытки.")
            }
            .confirmationDialog(overrideRunner.map { "На трассе № \(String(format: "%03d", $0))" } ?? "",
                                isPresented: Binding(get: { overrideRunner != nil }, set: { if !$0 { overrideRunner = nil } }),
                                titleVisibility: .visible) {
                Button("Стартовать — его время пропадёт", role: .destructive) {
                    overrideRunner = nil
                    start(force: true)
                }
                Button("Отмена", role: .cancel) { overrideRunner = nil }
            } message: {
                Text("В этом режиме датчик ведёт одного спортсмена: новый старт сбросит его секундомер. Для нескольких на трассе выберите режим «Последовательный старт».")
            }
            .sheet(item: $athleteForm) { item in
                let taken = Set(roster.active.athletes.map(\.bib)).subtracting([item.athlete.bib])
                AthleteForm(title: "В список «\(roster.active.title)»", athlete: item.athlete, takenBibs: taken) { a in
                    if a.bib != item.athlete.bib, item.originalBib != nil {
                        roster.update(roster.activeID) { $0.remove(item.athlete.bib) }
                    }
                    roster.upsertActive(a)
                    if a.bib != bib { entry = String(a.bib) }
                }
            }
            .confirmationDialog(dnfCandidate.map { BibLabel.full($0.bib, roster.name($0.bib)) + " — сошёл или не стартовал?" } ?? "",
                                isPresented: Binding(get: { dnfCandidate != nil }, set: { if !$0 { dnfCandidate = nil } }),
                                titleVisibility: .visible) {
                Button("Записать DNF", role: .destructive) {
                    if sensorQueue, let s = dnfCandidate, s.crossedAt != nil, session.sensorHead == s.bib, ble.canSendToSensor {
                        // Он первый в очереди датчика: датчик снимет его и ответит «DNF» — запись в протокол сделает его ответ.
                        ble.send(Cmd.dnf)
                    } else if let s = dnfCandidate {
                        // Последовательный старт, сходит не первый: «#u» сняло бы у датчика первого. Записываем сами,
                        // а у датчика он снимется, когда станет первым (аудит 08.12.2026). Первый, а слать датчику
                        // нельзя (наблюдатель, нет связи) — тоже записываем сами: снимет ведущий или «#u» потом
                        // (проверка 10.12.2026: кнопка ничего не делала).
                        let place = session.onCourse.firstIndex(where: { $0.bib == s.bib }) ?? 0
                        if ble.demoMode { ble.demoTakeRun(at: place) }
                        let alone = session.onCourse.count <= 1
                        _ = session.release(s.bib, started: true, live: !ble.demoMode, canSend: false,
                                            observer: ble.isBridgeObserver, mayReset: false)
                        // Лыжи: последний на трассе — сброс датчику после окна «Отменить», иначе отмена вернула бы
                        // спортсмена без времени датчика (проверка 10.12.2026).
                        if alone { resetAfterUndoWindow() }
                        results.addManual("DNF", athlete: s.bib, mode: variant.title, demo: ble.demoMode)
                        if !ble.demoMode { offerUndoResult("DNF № \(String(format: "%03d", s.bib))", starter: s, place: place) }
                        dropSensorGhosts()
                    }
                    dnfCandidate = nil
                }
                // Не ушёл со старта — убрать из списка без отметки в протоколе (его финиша не будет).
                Button("Не стартовал — убрать без результата") {
                    if let s = dnfCandidate { removeWithoutResult(s) }
                    dnfCandidate = nil
                }
            }
    }

    // MARK: Режим

    /// Название режима и состояние связи (мост / датчик / демо) — внизу экрана.
    private var statusRow: some View {
        HStack {
            Text(variant.title)
                .font(.title3.weight(.bold))
                .foregroundStyle(Theme.text)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
            Spacer()
            StatusBadge()
        }
        .padding(.top, 8)
    }

    /// Какой режим сейчас выбран; «Сменить» ведёт в «Настройки» → «Режим гонки».
    private var modeChip: some View {
        Button { hub.open(.modes) } label: {
            HStack(spacing: 10) {
                Image(systemName: variant.icon)
                    .font(.headline)
                    .foregroundStyle(Theme.accent)
                Text("Режим: ").foregroundColor(Theme.secondary) + Text(variant.title).foregroundColor(Theme.text).bold()
                Spacer()
                Text("Сменить").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.accent)
                Image(systemName: "chevron.right").font(.caption.weight(.bold)).foregroundStyle(Theme.accent)
            }
            .font(.subheadline)
            .padding(.horizontal, 14).padding(.vertical, 10)
            .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
        }
        .buttonStyle(.plain)
    }

    // MARK: Плашка «Новая гонка или тренировка» и настройка перед началом

    /// Рабочий экран показываем, только пока идёт тренировка или соревнование.
    private var sessionOpen: Bool { results.isTrainingActive || competitions.active != nil }

    /// Рабочий экран роли «Я смотрю»: кто на трассе и напоминание, что телефон только показывает.
    /// Табло и выбор роли ниже добавляет общий код экрана.
    @ViewBuilder private var watchBlock: some View {
        if session.onCourse.isEmpty {
            Text("На трассе никого. Результаты появятся на табло сами.")
                .font(.subheadline).foregroundStyle(Theme.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
        } else {
            onCourseCard(actions: false)
        }
        Label("Только просмотр: дать старт, закончить тренировку или изменить записи с этого телефона нельзя. Чтобы сделать это, смените роль ниже.",
              systemImage: "eye")
            .font(.footnote).foregroundStyle(Theme.secondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 14).padding(.vertical, 10)
            .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
    }

    /// Выбор роли. «На финише» заодно включает то, что зависит от места телефона (видео финиша).
    private var rolePicker: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text("Этот телефон").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
                Spacer()
                HelpHint(step: "Оператор и наблюдатели")
            }
            Picker("Роль", selection: $roleRaw) {
                ForEach(SessionRole.allCases) { r in Text(r.title).tag(r.rawValue) }
            }
            .pickerStyle(.segmented)
            .onChange(of: roleRaw) { new in
                phonePlace = (new == SessionRole.finish.rawValue ? PhonePlace.finish : PhonePlace.start).rawValue
            }
            Text(role.hint).font(.caption).foregroundStyle(Theme.secondary)
        }
        .padding(.horizontal, 14).padding(.vertical, 12)
        .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
    }

    private var startBanner: some View {
        Button { showSetup = true } label: {
            HStack(spacing: 14) {
                Image(systemName: variant.icon)
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 58, height: 58)
                    .background(RoundedRectangle(cornerRadius: 14).fill(.white.opacity(0.18)))
                VStack(alignment: .leading, spacing: 3) {
                    Text("Новая гонка или тренировка")
                        .font(.title3.weight(.bold)).foregroundStyle(.white)
                        .multilineTextAlignment(.leading)
                    Text("Список участников, режим, старт")
                        .font(.subheadline).foregroundStyle(.white.opacity(0.85))
                        .multilineTextAlignment(.leading)
                }
                Spacer(minLength: 6)
                Image(systemName: "plus")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(Color(red: 0.20, green: 0.42, blue: 0.82))
                    .frame(width: 34, height: 34)
                    .background(Circle().fill(.white))
            }
            .padding(16)
            .frame(maxWidth: .infinity)
            .background(
                RoundedRectangle(cornerRadius: 22).fill(
                    LinearGradient(colors: [Color(red: 0.18, green: 0.35, blue: 0.74), Color(red: 0.33, green: 0.58, blue: 0.92)],
                                   startPoint: .leading, endPoint: .trailing))
            )
        }
        .buttonStyle(.plain)
    }

    private var homeHint: some View {
        Text(results.items.isEmpty
             ? "Здесь будет номеронабиратель и табло. Нажмите плашку, отметьте участников и начните тренировку или соревнование."
             : "Тренировка закончена. Результаты — на вкладке «Протокол» и в «Ещё» → «Статистика». Чтобы стартовать снова, нажмите плашку.")
            .font(.subheadline).foregroundStyle(Theme.secondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
    }

    private var setupSheet: some View {
        NavigationStack {
            VStack(spacing: 12) {
                Picker("", selection: $setupKind) {
                    Text("Тренировка").tag(0)
                    Text("Соревнование").tag(1)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal).padding(.top, 8)
                if setupKind == 0 {
                    ScrollView {
                        VStack(spacing: 12) {
                            rolePicker
                            Toggle(isOn: $gloves) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Режим «В перчатках»").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                                    Text("Крупные кнопки; на экране только номер, СТАРТ, «На трассе» и последнее время. Остальное — под кнопкой «Ещё».")
                                        .font(.caption).foregroundStyle(Theme.secondary)
                                }
                            }
                            .padding(14)
                            .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
                            // Режим меняется на своей вкладке — закрываем настройку и переходим туда.
                            Button { showSetup = false; hub.openAfterDismiss(.modes) } label: {
                                setupRow(icon: variant.icon, title: "Режим", value: variant.title)
                            }
                            .buttonStyle(.plain)
                            NavigationLink { TodayRosterView() } label: {
                                setupRow(icon: "checklist", title: "Список на тренировку",
                                         value: "\(roster.temporary.athletes.count) из \(roster.master.athletes.count + roster.todayOnly.count)")
                            }
                            .buttonStyle(.plain)
                            Text(role == .watch
                                 ? "Вы только смотрите: табло начнётся заново, на датчик ничего не отправится. Закончить тренировку и менять записи в этой роли нельзя."
                                 : ble.pultHoldsSensor
                                 ? "Табло и номера стартующих начнутся заново; датчик не сбрасывается — стартами управляет пульт. Прошлые результаты останутся в «Статистике»."
                                 : "Табло и номера стартующих начнутся заново, на датчик уйдёт сброс. Прошлые результаты останутся в «Статистике».")
                                .font(.footnote).foregroundStyle(Theme.secondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            BeamCheckCard()
                            Button {
                                // Отмеченные галочками — рабочий список этой тренировки.
                                if !roster.temporary.athletes.isEmpty, roster.source != .temporary { roster.source = .temporary }
                                startNewTraining(deletePrevious: false)
                                showSetup = false
                            } label: {
                                Label("Начать тренировку", systemImage: "play.fill")
                                    .font(.title3.weight(.bold))
                                    .frame(maxWidth: .infinity, minHeight: 56)
                                    .background(RoundedRectangle(cornerRadius: 16).fill(Theme.accent))
                                    .foregroundStyle(.white)
                            }
                            .buttonStyle(.plain)
                            // «Я смотрю» — только просмотр: удалить прошлые результаты с этого телефона нельзя.
                            if !results.items.isEmpty && role != .watch {
                                Button(role: .destructive) { confirmDeleteInSetup = true } label: {
                                    Text("Начать и удалить все прошлые результаты…").font(.footnote)
                                }
                                .padding(.top, 6)
                            }
                        }
                        .padding()
                    }
                    .alert("Удалить все прошлые результаты?", isPresented: $confirmDeleteInSetup) {
                        Button("Удалить и начать", role: .destructive) {
                            if !roster.temporary.athletes.isEmpty, roster.source != .temporary { roster.source = .temporary }
                            startNewTraining(deletePrevious: true)
                            showSetup = false
                        }
                        Button("Отмена", role: .cancel) {}
                    } message: {
                        Text("Будет удалено результатов: \(results.items.count). Отменить нельзя. Чтобы сохранить их, сначала выгрузите их: «Весь протокол» → кнопка выгрузки → CSV.")
                    }
                } else {
                    CompetitionSetupView(embedded: true)
                }
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Новая гонка или тренировка")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { showSetup = false } }
            }
        }
    }

    // MARK: Итог тренировки

    /// Итог тренировки: лучший и результаты каждого (сравнения с прошлой тренировкой нет — решение 09.12.2026).
    private func makeSummary() -> TrainingSummary? {
        // Демо с настоящими не смешивается: есть настоящие результаты — итог только по ним (09.12.2026).
        // За последний день тренировки (как табло): забытое «Закончить» не сводит в итог два дня и два склона.
        let pool = RaceResult.withoutDemoIfReal(results.boardItems)
        var items = pool.filter { $0.mode == variant.title }
        // На экране выбран вид без результатов — итог по виду последнего результата, а не по всем сразу:
        // виды гонки в одной таблице не ранжируются (проверка 09.12.2026).
        if items.isEmpty, let lastMode = pool.max(by: { $0.date < $1.date })?.mode {
            items = pool.filter { $0.mode == lastMode }
        }
        let stats = TrainingStats(items)
        let ranked = stats.athletes.filter { $0.athlete != nil && $0.attempts > 0 }
        guard !ranked.isEmpty else { return nil }
        let start = results.trainingStart
        let mode = items.first?.mode
        // Сравнения с прошлой тренировкой в итоге нет (решение Алексея 09.12.2026): прошлая тренировка — другой
        // склон и другой снег, «быстрее на 1,20 с» там ничего не значит.
        let rows: [TrainingSummary.Row] = ranked.map { a in
            TrainingSummary.Row(bib: a.athlete ?? 0, label: a.label, best: a.best, attempts: a.attempts)
        }
        // Дата итога — начало тренировки, а если её не закончили вчера — первый результат сегодняшнего дня.
        let first = items.map(\.date).min() ?? Date()
        let date = (start != .distantPast && Calendar.current.isDate(start, inSameDayAs: first)) ? start : first
        // Условия — той тренировки, чей итог: по её последнему результату. Итог открыли назавтра (тренировка
        // закончилась сама ночью) — не сегодняшние и не пустые (проверка 09.12.2026).
        let last = items.map(\.date).max() ?? results.currentDay
        var s = TrainingSummary(date: date, mode: mode ?? variant.title, rows: rows,
                                items: items, conditions: results.conditions(for: last).summary)
        // Одна страница на тренировку и вид: повторный итог перезаписывает её, а не выкладывает новую ссылку.
        s.slug = TrainingSummary.slug(for: start != .distantPast ? start : first, day: last, mode: s.mode)
        return s
    }

    private func setupRow(icon: String, title: String, value: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon).font(.headline).foregroundStyle(Theme.accent).frame(width: 28)
            Text(title).foregroundStyle(Theme.text)
            Spacer()
            Text(value).foregroundStyle(Theme.secondary).lineLimit(1)
            Image(systemName: "chevron.right").font(.caption.weight(.bold)).foregroundStyle(Theme.secondary)
        }
        .font(.body)
        .padding(.horizontal, 14).padding(.vertical, 14)
        .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
        .contentShape(Rectangle())
    }

    // MARK: Тренировка

    private func when(_ d: Date) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = Calendar.current.isDateInToday(d) ? "'сегодня в' HH:mm" : "d MMMM 'в' HH:mm"
        return f.string(from: d)
    }

    private var trainingTitle: String {
        guard results.trainingStart != .distantPast else { return "Не начата" }
        if let end = results.trainingEnd {
            let mins = max(1, Int(end.timeIntervalSince(results.trainingStart) / 60))
            let dur = mins >= 60 ? "\(mins / 60) ч \(mins % 60) мин" : "\(mins) мин"
            return "Закончена " + when(end) + " · \(dur)"
        }
        return "Идёт · начата " + when(results.trainingStart)
    }

    /// Главный экран: список на сегодня (галочки) и «Закончить / Новая тренировка» — без похода в настройки.
    private var trainingQuickBar: some View {
        HStack(spacing: 10) {
            Button {
                // Галочки относятся к списку «На сегодня» — он же становится рабочим списком спортсменов.
                if roster.source != .temporary { roster.source = .temporary }
                showTodayRoster = true
            } label: {
                VStack(spacing: 2) {
                    Label("Список", systemImage: "checklist").font(.headline)
                    Text("\(roster.temporary.athletes.count) из \(roster.master.athletes.count + roster.todayOnly.count)")
                        .font(.caption).foregroundStyle(Theme.secondary)
                }
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
                .foregroundStyle(Theme.accent)
            }
            .buttonStyle(.plain)
            // Соревнование заканчивают в его карточке — «Закончить тренировку» оборвало бы только табло.
            if competitions.active == nil {
            Group {
                if results.isTrainingActive {
                    HoldButton(title: "Закончить", systemImage: "stop.circle.fill") { endTraining() }
                } else {
                    Button { confirmNewTraining = true } label: {
                        Label("Новая тренировка", systemImage: "plus.circle.fill")
                            .font(.headline).lineLimit(1).minimumScaleFactor(0.7)
                            .frame(maxWidth: .infinity, minHeight: 52)
                            .background(RoundedRectangle(cornerRadius: 14).fill(Theme.accent))
                            .foregroundStyle(.white)
                    }
                    .buttonStyle(.plain)
                }
            }
            .frame(maxWidth: .infinity)
            }
        }
        .sheet(isPresented: $showTodayRoster) {
            NavigationStack {
                TodayRosterView()
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) { Button("Готово") { showTodayRoster = false } }
                    }
            }
        }
        .confirmationDialog("Начать новую тренировку?", isPresented: $confirmNewTraining, titleVisibility: .visible) {
            Button("Новая тренировка") { startNewTraining(deletePrevious: false) }
            if roster.source == .temporary && !roster.temporary.athletes.isEmpty {
                Button("Новая и снять все галочки «На сегодня»") {
                    roster.clearTemporary()
                    startNewTraining(deletePrevious: false)
                }
            }
            if !results.items.isEmpty {
                Button("Новая и удалить все прошлые результаты", role: .destructive) { confirmDeleteHistory = true }
            }
        } message: {
            Text(newTrainingNote)
        }
        .confirmationDialog("Закончить тренировку?", isPresented: $confirmEndTraining, titleVisibility: .visible) {
            Button("Закончить тренировку", role: .destructive) { endTraining() }
        } message: {
            Text(endTrainingNote)
        }
        .alert("Удалить все прошлые результаты?", isPresented: $confirmDeleteHistory) {
            Button("Удалить", role: .destructive) { startNewTraining(deletePrevious: true) }
            Button("Отмена", role: .cancel) {}
        } message: {
            Text("Будет удалено результатов: \(results.items.count). Отменить нельзя. Чтобы сохранить их, сначала выгрузите их: «Весь протокол» → кнопка выгрузки → CSV.")
        }
    }

    /// Текст подтверждения новой тренировки: сброс датчику уходит, только если пульт не ведёт старты.
    private var newTrainingNote: String {
        let reset: String = ble.pultHoldsSensor ? "датчик не сбрасывается — стартами управляет пульт" : "на датчик уйдёт сброс (#c)"
        return "Табло, список «На трассе» и номера стартующих начнутся заново, " + reset + ". Прошлые результаты останутся в «Ещё» → «Статистика»."
    }

    /// Текст подтверждения конца тренировки: кто на трассе и уйдёт ли сброс датчику.
    private var endTrainingNote: String {
        let count: String = "Результатов: \(results.currentItems.count)."
        if session.onCourse.isEmpty {
            return count + " Тренировка останется в «Статистике», протокол можно выгрузить."
        }
        let reset: Bool = BLEManager.shouldResetAfterClearing(hadRiders: true, canSend: ble.canSendToSensor,
                                                              watching: role == .watch, pultBusy: ble.pultBusy)
        let tail: String = reset ? " — датчику уйдёт сброс, их время не запишется. " : " — их финиш в эту тренировку не попадёт. "
        return "На трассе ещё \(session.onCourse.count)" + tail + count
    }

    private func endTraining() {
        // «Я смотрю» — только просмотр. Кнопок «Закончить» в этой роли нет; это страховка от запроса
        // с другой вкладки, оставшегося с прежней роли.
        // Наблюдатель на мосту заканчивает свою тренировку на своём телефоне (на датчик ничего не уходит):
        // «Закончить» на ведущем её не завершает, а без кнопки утро и вечер у него сливались (проверка 09.12.2026).
        guard role != .watch else { return }
        var done = makeSummary()          // до окончания: считаем по идущей тренировке
        done?.autoPublish = !ble.isBridgeObserver
        results.endTraining()
        summary = done
        let hadRiders: Bool = !session.onCourse.isEmpty
        session.clearCourse()
        ble.resetAfterClearingCourse(hadRiders: hadRiders, watching: role == .watch)
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    private func startNewTraining(deletePrevious: Bool) {
        BeamCheck.shared.close()
        // Зритель прошлые результаты не удаляет — даже если запрос остался с прежней роли.
        results.startNewTraining(deletePrevious: deletePrevious && role != .watch)
        session.clearCourse()
        session.nextBib = 1
        entry = ""
        queueOrderRaw = ""   // новая тренировка — очередь снова по номерам
        // Зритель начинает только своё табло: на датчик с его телефона ничего не уходит.
        // Пока пульт ведёт старты, сброс не шлём — он снял бы взвод пульта.
        if ble.canSendToSensor, role != .watch, !ble.pultHoldsSensor { ble.send(Cmd.reset) }   // в демо — отменяет забеги на трассе
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    // MARK: Стартовый блок

    private var bib: Int { Int(entry) ?? (zeroed ? 0 : (queueNext ?? session.nextBib)) }

    // MARK: «Дальше по списку» — старт в одно касание из списка

    /// Порядок очереди, выставленный руками (номера через запятую). Пусто — по возрастанию номеров.
    @AppStorage("queue.order") private var queueOrderRaw = ""

    /// Очередь: рабочий список спортсменов в сохранённом порядке; новые — в конце, по номерам.
    /// В соревновании очереди нет — порядок задаёт старт-лист.
    private var queue: [Athlete] {
        guard competitions.active == nil else { return [] }
        let all = roster.active.athletes
        guard !all.isEmpty else { return [] }
        var byBib = Dictionary(all.map { ($0.bib, $0) }, uniquingKeysWith: { first, _ in first })
        var out: [Athlete] = []
        for b in queueOrderRaw.split(separator: ",").compactMap({ Int($0) }) {
            if let a = byBib.removeValue(forKey: b) { out.append(a) }
        }
        out += byBib.values.sorted { $0.bib < $1.bib }
        return out
    }

    /// Первый в очереди, кто сейчас не на трассе, — он встаёт в блок сам.
    private var queueNext: Int? {
        queue.first { a in !session.onCourse.contains { $0.bib == a.bib } }?.bib
    }

    private func saveQueue(_ bibs: [Int]) {
        queueOrderRaw = bibs.map { String($0) }.joined(separator: ",")
    }

    /// Переставить номер: в начало, в конец или на одно место влево/вправо.
    private func moveInQueue(_ b: Int, to place: QueueMove) {
        var order = queue.map(\.bib)
        guard let i = order.firstIndex(of: b) else { return }
        order.remove(at: i)
        switch place {
        case .first: order.insert(b, at: 0)
        case .last: order.append(b)
        case .left: order.insert(b, at: max(0, i - 1))
        case .right: order.insert(b, at: min(order.count, i + 1))
        }
        saveQueue(order)
    }
    private enum QueueMove { case first, last, left, right }

    /// «Дальше по списку» отдельной карточкой внизу экрана старта.
    @ViewBuilder private var queueCard: some View {
        if !queue.isEmpty {
            Card(padding: 14) { queueRow }
        }
    }

    @ViewBuilder private var queueRow: some View {
        let q = queue
        if !q.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("ДАЛЬШЕ ПО СПИСКУ").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
                    Spacer()
                    Text("листайте · удержите — переставить")
                        .font(.caption2).foregroundStyle(Theme.secondary).lineLimit(1).minimumScaleFactor(0.8)
                }
                if #available(iOS 17.0, *) {
                    // Барабан: лента листается, останавливается на номере, номер под стрелкой встаёт в блок.
                    QueueWheel(athletes: q, chipWidth: gloves ? 88 : 72, height: gloves ? 82 : 68,
                               current: bib, onSettle: wheelSettled) { a in queueChip(a) }
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(q) { a in queueChip(a) }
                        }
                        .padding(.vertical, 2)
                    }
                }
            }
        }
    }

    /// Барабан остановился на номере: ставим его в блок. Тот, кто на трассе, в блок не встаёт.
    private func wheelSettled(_ b: Int) {
        guard !session.onCourse.contains(where: { $0.bib == b }) else { return }
        Haptics.tap()
        entry = b == queueNext ? "" : String(b)   // следующий по очереди и так стоит в блоке сам
        zeroed = false
    }

    private func queueChip(_ a: Athlete) -> some View {
        let running = session.onCourse.contains { $0.bib == a.bib }
        let chosen = !entry.isEmpty && bib == a.bib          // выбран касанием или набран на клавиатуре
        let upNext = entry.isEmpty && !zeroed && bib == a.bib // стоит в блоке сам, как следующий по очереди
        return Button {
            Haptics.tap()
            entry = String(a.bib)
            zeroed = false
        } label: {
            VStack(spacing: 2) {
                Text(String(format: "%03d", a.bib))
                    .font(.system(size: gloves ? 28 : 22, weight: .heavy, design: .monospaced))
                Text(running ? "на трассе" : (a.lastName.isEmpty ? " " : a.lastName))
                    .font(.caption2).lineLimit(1).minimumScaleFactor(0.7)
            }
            .padding(.horizontal, 4)
            .frame(width: gloves ? 88 : 72, height: gloves ? 78 : 64)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(chosen ? Theme.accent : Theme.cardHighlight))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(Theme.accent, lineWidth: upNext ? 2.5 : 0))
            .foregroundStyle(chosen ? Color.white : Theme.text)
            .opacity(running ? 0.35 : 1)
        }
        .buttonStyle(.plain)
        .disabled(running)
        .contextMenu {
            Button { moveInQueue(a.bib, to: .first) } label: { Label("В начало очереди", systemImage: "arrow.left.to.line") }
            Button { moveInQueue(a.bib, to: .left) } label: { Label("На место левее", systemImage: "arrow.left") }
            Button { moveInQueue(a.bib, to: .right) } label: { Label("На место правее", systemImage: "arrow.right") }
            Button { moveInQueue(a.bib, to: .last) } label: { Label("В конец очереди", systemImage: "arrow.right.to.line") }
        }
        .accessibilityLabel("Номер \(a.bib), \(a.name)")
    }

    private func updateVolumeKeys(visible: Bool) {
        let want = visible && volumeKeys
        if want && !listeningVolume { VolumeButtons.shared.start(); listeningVolume = true }
        if !want && listeningVolume { VolumeButtons.shared.stop(); listeningVolume = false }
    }

    /// «цель 1:01.50 · лучшая в тренировке 1:00.98» или «Поставить цель». Только эта тренировка: на другой трассе время другое.
    private func goalLine(_ bib: Int) -> String {
        let now = Date()
        let mode = variant.title
        // Лучшая — в этой же тренировке (по её границам), а не за весь день: вечером может быть другой склон.
        let bounds = results.bounds
        var pb: Double? = nil
        for r in results.items where r.athlete == bib && r.mode == mode && r.demo != true {
            guard bounds.same(r.date, now), let s = r.seconds else { continue }
            pb = Swift.min(pb ?? s, s)
        }
        var parts: [String] = []
        if let g = AthleteGoals.goal(bib) { parts.append("цель " + TimeParser.format(g)) }
        if let pb { parts.append("лучшая в тренировке " + TimeParser.format(pb)) }
        return parts.isEmpty ? "Поставить цель на заезд" : parts.joined(separator: " · ")
    }

    /// Красные проверки, при которых время потеряется (07.12.2026 — обещано в README ещё 21.11, но не было в коде).
    private var startBlockers: [ReadinessCheck] {
        guard !ble.demoMode, role == .start, ble.canSendToSensor else { return [] }
        return Readiness.startBlockers(Readiness.checks(ble, courseEmpty: session.onCourse.isEmpty, variant: session.variant) { hub.open(.sensor) })
    }

    /// Пульт ведёт старты: «СТАРТ» телефона взвёл бы датчик поверх пульта (07.12.2026).
    private var pultBlocked: Bool { role == .start && ble.pultHoldsSensor && !pultOverride }

    private var pultBlockCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label("Стартом управляет пульт", systemImage: "dot.radiowaves.left.and.right")
                .font(.headline).foregroundStyle(Theme.wait)
            Text("Номер и «старт готов» с телефона сбили бы взвод пульта. Стартуйте с пульта или дождитесь, пока у него опустеют очередь и трасса.")
                .font(.caption).foregroundStyle(Theme.secondary)
            HoldButton(title: "Стартовать всё равно", systemImage: "exclamationmark.triangle.fill") {
                pultOverride = true
            }
        }
        .padding(12)
        .background(RoundedRectangle(cornerRadius: 14).fill(Theme.wait.opacity(0.12)))
    }

    /// Подпись под «СТАРТ»: чем занят датчик, иначе — что уйдёт.
    private var startSubtitle: String {
        if ble.radioBusy { return "идёт проверка радио — около 15 с" }
        if ble.clockBusy { return "ставлю и сверяю часы датчиков — около 20 с" }
        if ble.sensorSwitching { return "датчик меняет режим — около 4 с" }
        return Cmd.athlete(bib) + "  →  #T"
    }

    /// «СТАРТ» доступен: есть связь, номер, нет проверки радио и часов, нет красной проверки и пульт не ведёт старты.
    private var startEnabled: Bool {
        let link: Bool = ble.canSendToSensor && bib != 0
        let idle: Bool = !ble.radioBusy && !ble.clockBusy && !ble.sensorSwitching
        let allowed: Bool = !readinessBlocked && !pultBlocked
        return link && idle && allowed
    }

    private var readinessBlocked: Bool {
        let ids = Set(startBlockers.map(\.id))
        return !ids.isEmpty && !ids.isSubset(of: startOverride)
    }

    @ViewBuilder private var readinessBlockCard: some View {
        let list = startBlockers
        VStack(alignment: .leading, spacing: 8) {
            Label("Нельзя стартовать — время потеряется", systemImage: "xmark.octagon.fill")
                .font(.headline).foregroundStyle(Theme.worst)
            ForEach(list) { c in
                HStack(alignment: .top, spacing: 8) {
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
            HoldButton(title: "Стартовать всё равно", systemImage: "exclamationmark.triangle.fill") {
                startOverride = Set(list.map(\.id))
            }
        }
        .padding(12)
        .background(RoundedRectangle(cornerRadius: 14).fill(Theme.worst.opacity(0.12)))
    }

    private var startBlock: some View {
        Card(padding: 18) {
            VStack(spacing: 14) {
                HStack {
                    SectionLabel("Стартовый блок", color: Theme.accent)
                    Spacer()
                    Button { showBibScanner = true } label: {
                        Label("Номер по камере", systemImage: "camera.viewfinder").labelStyle(.iconOnly)
                            .font(.system(size: gloves ? 30 : 24, weight: .semibold))
                            .frame(minWidth: 44, minHeight: 44)
                    }
                    .accessibilityLabel("Номер по камере")
                    // Номеронабиратель скрыт: значок показывает его, второе касание убирает (07.12.2026).
                    // Если очереди нет (список пуст), он виден всегда — номер иначе не набрать.
                    if !queue.isEmpty {
                        Button { withAnimation(.easeInOut(duration: 0.2)) { showKeypad.toggle() } } label: {
                            Image(systemName: "circle.grid.3x3.fill")
                                .font(.system(size: gloves ? 28 : 22, weight: .semibold))
                                .foregroundStyle(showKeypad ? Color.white : Theme.text)
                                .frame(width: gloves ? 56 : 48, height: gloves ? 56 : 48)
                                .background(RoundedRectangle(cornerRadius: 14).fill(showKeypad ? Theme.accent : Theme.cardHighlight))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(showKeypad ? "Убрать номеронабиратель" : "Номеронабиратель")
                    }
                    if !entry.isEmpty {
                        Text("следующий по списку: \(String(format: "%03d", queueNext ?? session.nextBib))")
                            .font(.caption).foregroundStyle(Theme.secondary)
                    }
                }

                // Номер стартующего
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text("№").font(.system(size: 34, weight: .bold, design: .rounded)).foregroundStyle(Theme.secondary)
                    Text(String(format: "%03d", bib))
                        .font(Theme.digits(gloves ? 104 : 86))
                        .foregroundStyle(entry.isEmpty ? Theme.text.opacity(0.75) : Theme.text)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 4)
                .background(RoundedRectangle(cornerRadius: 16).fill(Theme.background))

                // Имя из списка спортсменов; если нет — вписать прямо здесь.
                if let a = roster.athlete(bib) {
                    Button { askName(bib) } label: {
                        VStack(spacing: 2) {
                            Text(a.name).font(.title3.weight(.bold)).foregroundStyle(Theme.text)
                            Text(a.details).font(.caption).foregroundStyle(Theme.secondary)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.plain)
                    // Цель на заезд и лучшая попытка сегодня — видно до старта.
                    Button { goalFor = bib } label: {
                        Text(goalLine(bib)).font(.subheadline.weight(.semibold).monospacedDigit())
                            .foregroundStyle(Theme.accent).frame(maxWidth: .infinity, minHeight: 36)
                    }
                    .buttonStyle(.plain)
                } else if roster.activeID != nil {
                    Button { askName(bib) } label: {
                        Label("Добавить в список спортсменов", systemImage: "person.crop.circle.badge.plus")
                            .font(.subheadline.weight(.semibold))
                    }
                    .buttonStyle(.bordered)
                }

                if showKeypad || queue.isEmpty { keypad }

                // Датчик отказался принять старт — показываем сразу здесь, а не в журнале.
                if let refusal = ble.startRefusal { startRefusalCard(refusal) }
                if session.gateArmedForNobody || session.strayStart != nil { strayGateCard }
                if let at = ble.pultStartRefusedAt, Date().timeIntervalSince(at) < 120 { pultRefusalCard }
                if let w = ble.bridgeWarning, Date().timeIntervalSince(w.at) < 600 { bridgeWarningCard(w.text) }
                if let e = results.saveError { saveErrorCard(e) }
                if variant != .shortTrack, sensorIdPending || ble.sensorConfig?.total == 1 { sensorIdCard }

                // Красная проверка, из-за которой время потеряется, — «СТАРТ» закрыт до «Стартовать всё равно».
                if readinessBlocked { readinessBlockCard }
                if pultBlocked { pultBlockCard }

                if session.startGateOpen, competitions.active != nil, variant == .ski {
                    VStack(alignment: .leading, spacing: 8) {
                        Label(ble.pult.online ? StartGate.pultText : StartGate.openText, systemImage: "lock.fill")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Theme.wait)
                        if !ble.pult.online {
                            Button {
                                session.releaseStartGate()
                                ble.send(Cmd.sync)
                            } label: {
                                Label("Старт готов", systemImage: "checkmark")
                                    .font(.headline)
                                    .frame(maxWidth: .infinity, minHeight: 48)
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(Theme.best)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                BigButton(title: "СТАРТ  № \(String(format: "%03d", bib))",
                          subtitle: startSubtitle,
                          systemImage: "flag.checkered", color: Theme.accent, large: gloves) {
                    start()
                }
                // Пока идёт проверка радио, датчик на «старт готов» отвечает отказом — ждём её конца.
                .disabled(!startEnabled)
                .opacity(startEnabled ? 1 : 0.45)
                .onChange(of: ble.pultBusy) { busy in
                    // Пульт освободился — следующий раз он снова закроет «СТАРТ».
                    if !busy { pultOverride = false }
                }
                .onChange(of: Set(startBlockers.map(\.id))) { ids in
                    // Всё снова в порядке — следующая красная проверка опять закроет «СТАРТ».
                    if ids.isEmpty { startOverride = [] }
                }
            }
        }
    }

    /// Старт отменён, а калитка взведена (сброс оборвал бы едущих), или её уже пересекли без спортсмена.
    private var strayGateCard: some View {
        let stray = session.strayStart
        return VStack(alignment: .leading, spacing: 8) {
            Label(stray == nil ? "Калитка взведена без спортсмена" : "Калитка сработала без спортсмена",
                  systemImage: "exclamationmark.triangle.fill")
                .font(.headline).foregroundStyle(Theme.wait)
            Text(stray == nil
                 ? "Старт отменён, но сброс датчику не ушёл: на трассе едут. Не пропускайте никого через старт до следующего «СТАРТ». Если калитку всё же пересекут, это пересечение никому не засчитается."
                 : stray?.riders.isEmpty == true
                 ? "На трассе тогда никого не было — нажмите «Сброс датчика», чтобы датчик забыл это пересечение."
                 : "Финиши тех, кто был на трассе, помечены «Проверить»: датчик мог считать время от этого пересечения. Когда трасса опустеет, нажмите «Сброс датчика».")
                .font(.footnote).foregroundStyle(Theme.secondary)
            HStack(spacing: 10) {
                if stray != nil, session.onCourse.isEmpty, ble.canSendToSensor, !ble.pultHoldsSensor {
                    Button("Сброс датчика") { ble.send(Cmd.reset); session.clearStrayStart() }
                        .buttonStyle(.borderedProminent)
                }
                Button("Скрыть") { session.clearStrayStart() }.buttonStyle(.bordered)
            }
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.wait.opacity(0.12)))
    }

    /// После шорт-трека датчик не подтвердил свой номер в системе (или ответил «№ 1 из 1»): старт с пульта
    /// пошёл бы одним датчиком, а пульт номер датчика не шлёт (аудит 08.12.2026).
    private var sensorIdCard: some View {
        let canSend = ble.canSendToSensor && !ble.pultHoldsSensor && !ble.sensorSwitching && session.onCourse.isEmpty && role != .watch
        let r = ModeSetup.restoreID
        return VStack(alignment: .leading, spacing: 8) {
            Label("Номер датчика не подтверждён", systemImage: "sensor").font(.headline).foregroundStyle(Theme.worst)
            Text(ble.sensorConfig?.total == 1
                 ? "Датчик остался «старт и финиш» (№ 1 из 1) после шорт-трека. Для «\(variant.title)» нужен № \(r.num) из \(r.total)."
                 : "После шорт-трека датчику отправлен № \(r.num) из \(r.total), но он ещё не ответил. Если команда не дошла, старт с пульта пойдёт одним датчиком.")
                .font(.subheadline)
            if canSend {
                Button("Вернуть номер датчика") {
                    // Сброс, режим и через 3 с после них — перечитать настройки датчика.
                    ble.applySensorMode(ModeSetup.apply(variant, sensorTotal: ble.sensorConfig?.total, includePending: true),
                                        mode: variant.timerMode.rawValue)
                }
                .buttonStyle(.borderedProminent)
            } else {
                Text(ble.pultHoldsSensor ? "Сейчас не отправить: пульт ведёт старты. Вернуть можно, когда очередь пульта пуста и на трассе никого."
                     : "Вернуть можно, когда датчик на связи и на трассе никого нет.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            if sensorIdPending { Button("Номер в порядке — скрыть") { sensorIdPending = false }.font(.footnote) }
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
    }

    /// Протокол не записывается в память телефона — пока это так, выключать телефон нельзя.
    private func saveErrorCard(_ text: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Label("Протокол не сохраняется", systemImage: "externaldrive.badge.exclamationmark")
                .font(.headline).foregroundStyle(Theme.worst)
            Text(text).font(.footnote).foregroundStyle(Theme.secondary)
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.worst.opacity(0.12)))
    }

    /// Предупреждение моста: журнал не записал результат, связь с датчиком оборвалась, мост перезагружался…
    private func bridgeWarningCard(_ text: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Label("Мост предупреждает", systemImage: "exclamationmark.triangle.fill")
                .font(.headline).foregroundStyle(Theme.wait)
            Text(text).font(.footnote).foregroundStyle(Theme.secondary)
            Button("Понятно") { ble.bridgeWarning = nil }.buttonStyle(.bordered)
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.wait.opacity(0.12)))
    }

    /// Датчик не принял номер или «старт готов» от пульта: пульт считает старт взведённым, а датчик — нет.
    private var pultRefusalCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label("Датчик не принял старт с пульта", systemImage: "exclamationmark.octagon.fill")
                .font(.headline).foregroundStyle(Theme.worst)
            Text("Задержите спортсмена: калитка не взведена, время не пойдёт. Пульт 2.2 сам даст новый отсчёт, когда датчик освободится; на старом пульте повторите «Старт готов» («D» → «3») или нажмите «Сброс» и стартуйте заново.")
                .font(.caption).foregroundStyle(Theme.secondary)
            Button("Понятно") { ble.clearPultStartRefusal() }
                .buttonStyle(.bordered).font(.caption.weight(.semibold))
        }
        .padding(12)
        .background(RoundedRectangle(cornerRadius: 14).fill(Theme.worst.opacity(0.12)))
    }

    /// Датчик ответил «Invalid action» на номер или «старт готов»: спортсмен числится на трассе, а датчик не взведён.
    private func startRefusalCard(_ refusal: BLEManager.StartRefusal) -> some View {
        let waiting = lastStartBib.flatMap { b in session.onCourse.first { $0.bib == b && $0.crossedAt == nil } }
        return VStack(alignment: .leading, spacing: 8) {
            Label("Датчик не принял старт" + (waiting.map { " № " + String(format: "%03d", $0.bib) } ?? ""),
                  systemImage: "exclamationmark.octagon.fill")
                .font(.headline).foregroundStyle(Theme.worst)
            Text(refusal.notDelivered
                 ? "Команда \(refusal.command) не дошла до датчика: связь моста с датчиком только что оборвалась. Дождитесь «Датчик на связи» и нажмите «СТАРТ» снова. Спортсмена не выпускайте — время не пойдёт."
                 : "Ответ «Invalid action» на команду \(refusal.command). Так бывает, когда датчик занят (идёт забег, тест радио, настройка лазера) или мост подключён не к стартовому датчику. Спортсмена не выпускайте — время не пойдёт.")
                .font(.footnote).foregroundStyle(Theme.secondary)
            HStack(spacing: 10) {
                if let w = waiting {
                    Button("Убрать с трассы") {
                        session.remove(w.bib)
                        results.recheckVerified(dropStarts: [w.startedAt])   // датчик старт не принял — он не стартовал
                        entry = String(w.bib)
                        zeroed = false
                        ble.clearStartRefusal()
                    }
                    .buttonStyle(.borderedProminent)
                    // Сброс отменяет забег на датчике — предлагаем его, только если больше никто не едет.
                    if session.onCourse.count <= 1, !ble.pultHoldsSensor {
                        Button("Сброс датчика") {
                            session.remove(w.bib)
                            entry = String(w.bib)
                            zeroed = false
                            ble.send(Cmd.reset)
                        }
                        .buttonStyle(.bordered)
                    }
                }
                Button("Понятно") { ble.clearStartRefusal() }.buttonStyle(.bordered)
            }
            .font(.subheadline.weight(.semibold))
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.worst.opacity(0.12)))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Theme.worst.opacity(0.7), lineWidth: 1))
    }

    /// Тренировка закончилась сама: 2 часа без стартов и финишей. Итог — по кнопке (лист итога сам не открывается:
    /// телефон могли не держать в руках). Пришли заезды после конца — плашка «начать с них новую тренировку?»
    /// (решение Алексея 09.12.2026).
    private func autoEndedCard(_ at: Date) -> some View {
        // Демо-спортсмены на трассе — не заезды после окончания (проверка 09.12.2026).
        let starts = ble.demoMode ? [] : session.onCourse.map(\.startedAt)
        let runs = results.runsAfterAutoEnd(starts: starts)
        return VStack(alignment: .leading, spacing: 8) {
            Label("Тренировка закончена автоматически \(IdleTraining.when(at))", systemImage: "moon.zzz")
                .font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
            Text("2 часа не было ни стартов, ни финишей. Конец тренировки — последний заезд перед перерывом.")
                .font(.footnote).foregroundStyle(Theme.secondary)
            Button("Итог тренировки") { openAutoEndedSummary() }
                .buttonStyle(.bordered).font(.subheadline.weight(.semibold))
                .disabled(makeSummary() == nil)
            if role != .watch, runs.start != nil {
                Divider()
                // Спортсмены уже на трассе, а финишей ещё нет — тоже спросить: обычное «Начать тренировку» сняло бы
                // их с трассы и сбросило датчик (проверка 09.12.2026).
                let riders = runs.riders > 0 ? (runs.results.isEmpty ? "На трассе \(runs.riders)" : ", на трассе \(runs.riders)") : ""
                Text((runs.results.isEmpty ? "" : IdleTraining.cameText(runs.results.count)) + riders
                     + " после окончания — начать с них новую тренировку?")
                    .font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                HStack {
                    Button("Начать новую тренировку") {
                        // Забытые в новую не переходят: стартовавшие до конца прошлой тренировки и те, кто стартовал до
                        // начала новой больше 2 ч назад (упал после «Не надо»). Кто стартовал недавно — едет
                        // (проверка 09.12.2026: давно забытый получал первый финиш новой тренировки).
                        // Серия — на момент нажатия, не на момент отрисовки плашки (проверка 10.12.2026).
                        let now = Date()
                        let live = ble.demoMode ? [] : session.onCourse.map(\.startedAt)
                        let series = results.runsAfterAutoEnd(starts: live, now: now).start
                        guard series != nil else { Haptics.error(); return }
                        if let end = results.trainingEnd {
                            for s in session.onCourse {
                                let beforeSeries = series.map { s.startedAt < $0 } ?? false
                                if s.startedAt <= end || (beforeSeries && now.timeIntervalSince(s.startedAt) > ResultsStore.idleLimit) {
                                    dropRider(s)
                                }
                            }
                        }
                        results.startTrainingFromResultsAfterAutoEnd(starts: live, now: now)
                        UINotificationFeedbackGenerator().notificationOccurred(.success)
                    }
                    .buttonStyle(.borderedProminent)
                    Button("Не надо") { results.dismissResultsAfterAutoEnd(riders: ble.demoMode ? [] : session.onCourse.map(\.bib)) }
                        .buttonStyle(.bordered)
                }
                .font(.subheadline.weight(.semibold))
                Text("«Не надо» — заезды останутся вне тренировки, их видно в «Протоколе».")
                    .font(.caption).foregroundStyle(Theme.secondary)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
    }

    /// Итог тренировки, закончившейся самой. Наблюдатель на мосту и «Я смотрю» его не публикуют (одна страница
    /// у тренировки — с ведущего телефона); повторное нажатие перезаписывает ту же страницу.
    private func openAutoEndedSummary() {
        var s = makeSummary()
        s?.autoPublish = !ble.isBridgeObserver && role != .watch
        summary = s
    }

    /// Раз в неделю: полная копия (результаты и списки одним файлом) давно не сохранялась.
    private var backupReminderCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(lastFullBackup == 0 ? "Полная копия данных ещё не сохранялась"
                                      : "Полная копия данных не сохранялась \(BackupReminder.days(since: lastFullBackup)) дн.",
                  systemImage: "externaldrive.badge.exclamationmark")
                .font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
            Text("Все результаты и списки хранятся только в этом телефоне. Сохраните файл копии в «Файлы» или отправьте себе.")
                .font(.footnote).foregroundStyle(Theme.secondary)
            HStack(spacing: 10) {
                Button("Сохранить копию") { showBackup = true }.buttonStyle(.borderedProminent)
                Button("Напомнить через неделю") { backupSnooze = Date().timeIntervalSince1970 + 7 * 86400 }
                    .buttonStyle(.bordered)
            }
            .font(.subheadline.weight(.semibold))
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
    }

    private var keypad: some View {
        let keys = ["1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "⌫"]
        return LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: gloves ? 12 : 10), count: 3), spacing: gloves ? 12 : 10) {
            ForEach(keys, id: \.self) { key in
                Button { press(key) } label: {
                    Group {
                        if key == "⌫" {
                            Image(systemName: "delete.left").font(.system(size: 24, weight: .semibold))
                        } else {
                            Text(key)
                        }
                    }
                    .foregroundStyle(key == "C" ? Theme.worst : Theme.text)
                    .font(.system(size: gloves ? 40 : 30, weight: .bold, design: .rounded))
                    .frame(maxWidth: .infinity, minHeight: gloves ? 80 : 60)
                    .background(RoundedRectangle(cornerRadius: UI.radiusSmall, style: .continuous).fill(Theme.cardHighlight))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(key == "⌫" ? "Стереть" : key == "C" ? "Очистить" : key)
            }
        }
    }

    private func press(_ key: String) {
        Haptics.tap()
        switch key {
        case "C": entry = ""; zeroed = true
        case "⌫": if !entry.isEmpty { entry.removeLast() }
        default:
            if entry.count >= 3 { entry = "" }
            entry += key
            zeroed = false
        }
    }

    private func askName(_ b: Int) {
        let existing = roster.athlete(b)
        athleteForm = RosterEditView.FormItem(
            athlete: existing ?? Athlete(bib: b, lastName: "", firstName: "", birthYear: 0, gender: .male),
            originalBib: existing?.bib)
    }

    private func start(force: Bool = false) {
        let number = bib
        guard number > 0 else { Haptics.error(); return }
        // № 999 — номер пробного заезда: мост пишет его финиш в журнал, и при загрузке журнала такой финиш
        // не принимается в протокол. Спортсмену этот номер давать нельзя (проверка 08.12.2026).
        guard number != TrialRun.bib else { trialBibTyped = true; Haptics.error(); return }
        // Второе нажатие подряд (дрожание пальца, перчатки) взвело бы датчик на следующий по очереди номер,
        // и результат первого спортсмена достался бы ему.
        if !force, Date().timeIntervalSince(lastStartTap) < 1.2 { Haptics.error(); return }
        // И пока не ушла пачка команд прошлого нажатия (с режимом и подрежимом она длиннее 1,2 с).
        if !force, Date() < startSendingUntil { Haptics.error(); return }
        // Датчик меняет режим после сброса — пришедший следом #f сбросил бы этот старт.
        if ble.sensorSwitching { Haptics.error(); return }
        // Кнопки громкости тоже не стартуют, пока красная проверка не снята «Стартовать всё равно».
        if !force, readinessBlocked { Haptics.error(); return }
        // И пока пульт ведёт старты (кнопки громкости тоже).
        if !force, pultBlocked { Haptics.error(); return }
        zeroed = false
        // В режиме Classic у датчика один секундомер: новый старт сбрасывает время того, кто на трассе.
        if !force, !ble.demoMode, variant.timerMode == .classic,
           let running = session.onCourse.first(where: { $0.crossedAt != nil && $0.bib != number }) {
            overrideRunner = running.bib
            Haptics.error()
            return
        }
        // Старт подтверждён: секундомер прежнего спортсмена датчик сбросит — убираем его с трассы.
        if force, variant.timerMode == .classic {
            for s in session.onCourse where s.crossedAt != nil && s.bib != number { session.remove(s.bib) }
        }
        // Соревнование: у спортсмена не больше заданного числа попыток.
        if let c = competitions.active {
            let used = CompetitionRules.usedAttempts(results.items.filter { $0.competition == c.id }, bib: number)
            if used >= c.attempts { attemptsUsed = number; Haptics.error(); return }
        }
        // Датчик не в Classic или после шорт-трека остался «№ 1 из 1» — сначала вернуть режим и номер датчика.
        var setup: [String] = []
        // Режим сверяем не только с настройкой приложения, но и с тем, что сообщил сам датчик:
        // команда режима могла до него не дойти (например, мост был подключён к другому датчику).
        let want = variant.timerMode.rawValue
        let sensorMode = ble.sensorConfig?.mode
        let sensorTotal = ble.sensorConfig?.total
        // Номер датчика после шорт-трека не подтверждён — повторить, только если трасса пуста (смена режима сбрасывает датчик).
        let pending = ModeSetup.needsRestore(for: variant, sensorTotal: sensorTotal, includePending: true) && session.onCourse.isEmpty
        if modeRaw != want || ModeSetup.needsRestore(for: variant, sensorTotal: sensorTotal) || pending || (sensorMode != nil && sensorMode != want) {
            setup = ModeSetup.apply(variant, sensorTotal: sensorTotal, includePending: session.onCourse.isEmpty)
            // Датчик с прошлым результатом режим не меняет — на пустой трассе сначала сброс.
            if session.onCourse.isEmpty { setup.insert(Cmd.reset, at: 0) }
            ble.assumeSensorMode(want, sending: Cmd.span(setup + [Cmd.athlete(number), Cmd.sync]))
        }
        BeamCheck.shared.close()
        athlete = number
        lastStartTap = Date()
        lastStartBib = number
        let orderBefore = queueOrderRaw
        let nextBefore = session.nextBib
        let commands: [String] = setup + [Cmd.athlete(number), Cmd.sync]
        startSendingUntil = Date().addingTimeInterval(Cmd.span(commands) + 0.4)
        ble.sendSequence(commands)
        session.started(number)
        // «Стартовать всё равно» поверх пульта — на один старт: следующий снова закрыт (аудит 07.12.2026).
        pultOverride = false
        // Ошиблись номером — 5 секунд на отмену, пока спортсмен не ушёл со старта.
        offerUndo("Старт № \(String(format: "%03d", number))",
                  valid: { session.onCourse.first { $0.bib == number }?.crossedAt == nil && session.onCourse.contains { $0.bib == number } }) {
            session.remove(number)
            queueOrderRaw = orderBefore
            session.nextBib = nextBefore
            entry = String(number)
            zeroed = false
            // Датчик взведён командой #T: если на трассе больше никого — сбрасываем его, чтобы не ждал старта.
            // Пока пульт ведёт старты, сброс не шлём — он снял бы взвод пульта.
            if ble.canSendToSensor, !ble.demoMode, !ble.pultHoldsSensor, session.onCourse.isEmpty, variant.timerMode != .turn {
                ble.send(Cmd.reset)
            } else if !ble.demoMode {
                // Сброс оборвал бы едущих (или старт ведёт пульт): калитка осталась взведённой ни для кого —
                // её следующее пересечение до нового «СТАРТ» никому не засчитывается (аудит 08.12.2026).
                session.gateArmedForNobody = true
            }
        }
        // Стартовавший уходит в конец очереди — по кругу порядок сохраняется.
        if queue.contains(where: { $0.bib == number }) { moveInQueue(number, to: .last) }
        // Соревнование: в блок — следующий по старт-листу.
        if let c = competitions.active {
            let mine = results.items.filter { $0.competition == c.id }
            if let next = CompetitionRules.waiting(c, results: mine, onCourse: session.onCourse.map(\.bib)).first {
                session.nextBib = next
            }
        }
        entry = ""
        Haptics.start()
    }

    // MARK: Отмена

    private func offerUndo(_ text: String, valid: @escaping () -> Bool = { true }, _ run: @escaping () -> Void) {
        let a = UndoAction(text: text, valid: valid, run: run)
        withAnimation { undo = a }
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            if undo?.id == a.id { withAnimation { undo = nil } }
        }
    }

    /// Отмена ручного финиша или DNF: запись убирается из протокола, спортсмен возвращается на трассу.
    /// Команду, уже ушедшую датчику, отменить нельзя — секундомер на телефоне продолжит идти.
    private func offerUndoResult(_ text: String, starter: Starter, place: Int) {
        let rid = results.items.first?.id
        offerUndo(text) {
            if let rid, let i = results.items.firstIndex(where: { $0.id == rid }) { results.delete(at: IndexSet(integer: i)) }
            session.restore(starter, at: place)
        }
    }

    /// «В перчатках» у старта: всё, кроме номера, СТАРТА, «На трассе» и последнего времени, — под «Ещё».
    private var judgeFocus: Bool { gloves && role == .start && keypadScreen }

    @ViewBuilder private var glovesMore: some View {
        Button { withAnimation { moreInGloves.toggle() } } label: {
            Label(moreInGloves ? "Скрыть" : "Ещё: список, закончить, табло", systemImage: moreInGloves ? "chevron.up" : "chevron.down")
                .font(.headline).frame(maxWidth: .infinity, minHeight: 64)
                .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
                .foregroundStyle(Theme.secondary)
        }
        .buttonStyle(.plain)
        if moreInGloves {
            trainingQuickBar
            if variant != .ski && variant != .turn { ModeSetupCard(variant: variant) }
            rolePicker
            Button { gloves = false; moreInGloves = false } label: {
                Label("Выключить «В перчатках»", systemImage: "hand.raised.slash")
                    .font(.headline).frame(maxWidth: .infinity, minHeight: 56)
                    .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
                    .foregroundStyle(Theme.accent)
            }
            .buttonStyle(.plain)
        }
    }

    /// Экран «пульт с кнопками»: номер, СТАРТ, список «На трассе».
    /// У параллельного старта свой экран: номера стоят на дорожках.
    private var keypadScreen: Bool { variant != .parallel }

    /// Кому уходит финиш — коротко, в шапке «На трассе» (07.12.2026: «первому стартовавшему» было верно только для
    /// последовательного старта; в лыжах финиш получает тот, чей старт подтвердил датчик, по времени заезда).
    private var finishRuleLabel: String {
        switch variant {
        case .turn: return "финиш — первому стартовавшему"
        case .parallel: return "финиш — по дорожке"
        case .ski, .timeTrial: return "финиш — тому, кто ушёл со старта"
        case .shuttle, .shortTrack: return "финиш — по времени старта"
        }
    }

    /// Последовательный старт: очередь на трассе ведёт сам датчик, снять он может только первого (#u).
    private var sensorQueue: Bool { variant == .turn && !ble.demoMode }

    // MARK: На трассе

    /// `actions` — кнопки «ФИНИШ» (демо) и «DNF» у спортсмена. В последовательном старте очередь ведёт
    /// сам датчик, поэтому сход там — только кнопкой «DNF» (#u) ниже: она снимает первого на трассе.
    private func onCourseCard(actions: Bool) -> some View {
        Card {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    SectionLabel("На трассе · \(session.onCourse.count)")
                    Spacer()
                    Text(finishRuleLabel).font(.caption2).foregroundStyle(Theme.secondary)
                }
                TimelineView(.periodic(from: .now, by: 0.1)) { context in
                    VStack(spacing: 8) {
                        ForEach(Array(session.onCourse.enumerated()), id: \.element.id) { i, s in
                            HStack {
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(String(format: "№ %03d", s.bib))
                                        .font(.system(size: 20, weight: .bold, design: .rounded).monospacedDigit())
                                        .foregroundStyle(s.bib == session.nextFinisher ? Theme.accent : Theme.text)
                                    if let n = roster.name(s.bib) {
                                        Text(n).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                                    }
                                }
                                Spacer()
                                // Секундомер идёт только после настоящего старта — когда датчик сообщил
                                // «Start» (пересечён луч или открыта калитка). До этого датчик лишь взведён.
                                if let crossed = s.crossedAt {
                                    Text(TimeParser.format(context.date.timeIntervalSince(crossed)))
                                        .font(Theme.digits(20))
                                        .foregroundStyle(Theme.secondary)
                                } else if session.notStarted.contains(s.bib) {
                                    // Следом уже стартовали другие, а его старт датчик так и не сообщил.
                                    Text("не ушёл со старта?")
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(Theme.worst)
                                } else {
                                    Text("ждёт старта")
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(Theme.accent)
                                }
                                if actions && ble.demoMode {
                                    Button("ФИНИШ") { demoFinish(s) }
                                        .font(.caption.weight(.heavy))
                                        .buttonStyle(.borderedProminent)
                                        .tint(Theme.best)
                                }
                                // Последовательный старт: датчик снимает только первого на трассе;
                                // того, чей старт датчик не сообщил, можно убрать из списка всегда.
                                // Ручной финиш: остановить время кнопкой, если луч на финише не сработал.
                                if actions && !ble.demoMode
                                    && (!sensorQueue || s.crossedAt == nil || s.bib == session.nextFinisher) {
                                    Button("ФИНИШ") { manualFinish(s) }
                                        .font(.caption.weight(.heavy))
                                        .buttonStyle(.borderedProminent)
                                        .tint(Theme.best)
                                }
                                if actions && (!sensorQueue || s.crossedAt == nil || s.bib == session.nextFinisher) {
                                    Button("DNF") { dnfCandidate = s }
                                        .font(.caption.weight(.bold))
                                        .buttonStyle(.bordered)
                                        .tint(Theme.worst)
                                }
                            }
                        }
                    }
                }
                Text(!actions
                     ? "Финиш запишется первому в списке."
                     : ble.demoMode
                     ? "Демо: финиш придёт сам через 25–45 с, или нажмите «ФИНИШ» у нужного спортсмена."
                     : sensorQueue
                     ? "Очередь ведёт датчик: финиш получает первый стартовавший. «ФИНИШ» (вручную) и «DNF» — только у первого на трассе."
                     : session.notStarted.isEmpty
                     ? "«Ждёт старта» — датчик взведён. Секундомер пойдёт, когда датчик сообщит старт (луч или калитка); это ориентир, точное время придёт с финиша."
                     : "«Не ушёл со старта?» — датчик не сообщил его старт, а следующие уже на трассе. Финиш ему не запишется; если он не стартовал — нажмите «DNF» → «Не стартовал».")
                    .font(.caption2).foregroundStyle(Theme.secondary)
            }
        }
    }

    /// Убрать спортсмена с трассы без результата; в последовательном старте — и из очереди датчика.
    private func dropRider(_ s: Starter) {
        if variant.timerMode == .turn, !ble.demoMode, ble.isBridgeObserver {
            // Наблюдатель датчику не шлёт: ответ «DNF» на «снять» ведущего за него — не сход едущего (проверка 09.12.2026).
            session.leaveToLeader(s.bib)
        } else if variant.timerMode == .turn, !ble.demoMode, session.dropFromSensorQueue(s.bib) {
            if ble.canSendToSensor { session.expectSensorDNF(); ble.send(Cmd.dnf) }
            else { session.keepSensorGhost(s.bib) }
        }
        session.remove(s.bib)
        dropSensorGhosts()
    }

    /// «Не стартовал»: убрать без результата — и у датчика (`RaceSession.release`, находки 09–10.12.2026).
    private func removeWithoutResult(_ s: Starter) {
        let step = session.release(s.bib, started: false, live: !ble.demoMode, canSend: ble.canSendToSensor,
                                   observer: ble.isBridgeObserver, mayReset: !ble.pultHoldsSensor && role != .watch)
        // Его старт тренировку не держит: ложный старт утро с вечером не склеит.
        results.recheckVerified(dropStarts: [s.startedAt] + (s.crossedAt.map { [$0] } ?? []))
        switch step {
        case .dropHead: ble.send(Cmd.dnf)
        case .reset: ble.send(Cmd.reset)
        case .none: break
        }
        dropSensorGhosts()
    }

    /// Сброс датчику, когда окно «Отменить» прошло, а трасса так и пуста (никто не стартовал, отмены не было).
    private func resetAfterUndoWindow() {
        let since = session.lastStartAt
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 5_500_000_000)
            guard session.onCourse.isEmpty, session.lastStartAt == since else { return }
            resetSensorIfCourseEmpty(true)
        }
    }

    /// Лыжи: сняли последнего на трассе без финиша — датчик больше никого не ждёт. Не в последовательном старте
    /// (там очередь), не когда стартами управляет пульт, не на наблюдателе и не в «Я смотрю». true — сброс ушёл.
    @discardableResult
    private func resetSensorIfCourseEmpty(_ wasAlone: Bool) -> Bool {
        guard wasAlone, variant.timerMode != .turn, !ble.demoMode, role != .watch, ble.canSendToSensor,
              !ble.pultHoldsSensor else { return false }
        ble.send(Cmd.reset)
        return true
    }

    /// Последовательный старт: снятые раньше в приложении стали первыми у датчика — снять их и у него («#u»),
    /// его ответы «DNF» на это — не сходы.
    private func dropSensorGhosts() {
        guard variant.timerMode == .turn, !ble.demoMode else { return }
        for _ in 0..<session.sensorGhostsToDrop(canSend: ble.canSendToSensor) { session.expectSensorDNF(); ble.send(Cmd.dnf) }
    }

    /// Ручной финиш: время от старта до нажатия — по часам телефона (в протоколе помечается как ручное).
    private func manualFinish(_ s: Starter) {
        let time = Date().timeIntervalSince(s.crossedAt ?? s.startedAt)
        let place = session.onCourse.firstIndex(where: { $0.bib == s.bib }) ?? 0
        results.addHandFinish(BLEManager.demoTimeString(time), athlete: s.bib, mode: variant.title)
        offerUndoResult("Финиш № \(String(format: "%03d", s.bib))", starter: s, place: place)
        if variant.timerMode == .turn, !ble.demoMode {
            // Датчик ведёт очередь сам: снимаем у него этого спортсмена, иначе следующий финиш достанется ему.
            // «#u» снимает у датчика первого — не первого снимем, когда он станет первым (аудит 08.12.2026).
            // Нет связи с датчиком — он остаётся в очереди «снять» и снимется, как только связь будет (проверяющий
            // 09.12.2026: раньше без связи его не запоминали, и у датчика он оставался навсегда).
            // Наблюдатель датчику не шлёт: помнит, что «DNF» за этого спортсмена — ответ на «снять» ведущего, и ждёт
            // его ограниченное время (проверка 09.12.2026).
            if ble.isBridgeObserver { session.leaveToLeader(s.bib) }
            else if session.dropFromSensorQueue(s.bib) {
                if ble.canSendToSensor { session.expectSensorDNF(); ble.send(Cmd.dnf) }
                else { session.keepSensorGhost(s.bib) }
            }
        } else if ble.canSendToSensor, variant.timerMode != .turn, session.onCourse.count <= 1, !ble.pultHoldsSensor {
            // Секундомер датчика больше не нужен — готов к следующему старту. Пока пульт ведёт старты — без сброса.
            ble.send(Cmd.reset)
        }
        session.remove(s.bib)
        dropSensorGhosts()
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    /// Демо: этот спортсмен финишировал прямо сейчас.
    private func demoFinish(_ s: Starter) {
        let index = session.onCourse.firstIndex(where: { $0.bib == s.bib }) ?? 0
        let time = ble.demoTakeRun(at: index) ?? Date().timeIntervalSince(s.startedAt)
        session.remove(s.bib)
        results.addManual(BLEManager.demoTimeString(time), athlete: s.bib, mode: variant.title, demo: true)
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    // MARK: Сервис

    private var serviceCard: some View {
        Card {
            VStack(alignment: .leading, spacing: 12) {
                SectionLabel("Датчик")
                HStack {
                    RoundAction(title: "Сброс", code: "#c", systemImage: "arrow.uturn.backward", color: Theme.worst) {
                        ble.send(Cmd.reset)
                        session.clearCourse()
                    }
                    // Пульт ведёт старты: сброс снял бы его взвод и очистил его трассу (аудит 08.12.2026).
                    .disabled(ble.pultHoldsSensor)
                    .opacity(ble.pultHoldsSensor ? 0.45 : 1)
                    RoundAction(title: "Старт готов", code: "#T", systemImage: "checkmark", color: Theme.best) {
                        session.releaseStartGate()
                        ble.send(Cmd.sync)
                    }
                    .disabled(ble.pultHoldsSensor)   // пульт ведёт старты — его взвод не сбиваем
                    .opacity(ble.pultHoldsSensor ? 0.45 : 1)
                    RoundAction(title: "Лазер", code: "#l", systemImage: "scope", color: .blue) {
                        ble.send(Cmd.laser)
                    }
                    .disabled(ble.pultHoldsSensor)   // настройка лазера сняла бы взвод пульта
                    .opacity(ble.pultHoldsSensor ? 0.45 : 1)
                }
                .disabled(!ble.canSendToSensor)
                .opacity(ble.canSendToSensor ? 1 : 0.45)
                Text(ble.pultHoldsSensor ? "Пульт ведёт старты: «Сброс», «Старт готов» и «Лазер» закрыты. Сбросить можно на пульте — «C», держать 2 с."
                     : "«Сброс» отменяет результаты на датчике и очищает список «На трассе».")
                    .font(.caption2).foregroundStyle(Theme.secondary)
            }
        }
    }
}

/// Роль телефона на тренировке.
enum SessionRole: String, CaseIterable, Identifiable {
    case start, finish, watch
    var id: String { rawValue }
    var title: String {
        switch self {
        case .start: return "Я на старте"
        case .finish: return "Я на финише"
        case .watch: return "Я смотрю"
        }
    }
    /// «Где этот телефон» поменяли в «Тренировка и соревнование» или «Настройках» — роль на «Тренировке» идёт следом.
    static func sync(place: String) {
        let d = UserDefaults.standard
        let now = SessionRole(rawValue: d.string(forKey: "s.role") ?? "") ?? .start
        if place == PhonePlace.finish.rawValue { d.set(SessionRole.finish.rawValue, forKey: "s.role") }
        else if now == .finish { d.set(SessionRole.start.rawValue, forKey: "s.role") }
    }
    var hint: String {
        switch self {
        case .start: return "Номеронабиратель, СТАРТ, очередь, кто на трассе."
        case .finish: return "Кто на трассе с кнопкой «ФИНИШ», большое табло, кнопка видео финиша."
        case .watch: return "Только просмотр: кто на трассе и табло. Закончить тренировку и менять записи нельзя."
        }
    }
    /// Где хранится роль этого телефона.
    static let storageKey = "s.role"
    /// «Я смотрю»: телефон только показывает трассу и табло. Проверяется везде, где можно закончить
    /// тренировку или соревнование, добавить, исправить или удалить запись.
    static var isWatching: Bool {
        UserDefaults.standard.string(forKey: storageKey) == SessionRole.watch.rawValue
    }
}

/// Итог законченной тренировки — карточка после «Закончить» и текст для родителей.
struct TrainingSummary: Identifiable {
    struct Row: Identifiable {
        let bib: Int
        let label: String
        let best: Double?
        let attempts: Int
        var id: Int { bib }

        var progressText: String {
            let tries = "попыток: \(attempts)"
            return best == nil ? tries + " · без результата" : tries
        }
        var progressColor: Color { Theme.secondary }
    }

    let id = UUID()
    let date: Date
    let mode: String
    let rows: [Row]
    /// Результаты тренировки — для PDF и CSV.
    let items: [RaceResult]
    let conditions: String
    /// Публиковать ли страницу результатов в облако. Наблюдатель на мосту — нет: выкладывает ведущий телефон.
    var autoPublish = true
    /// Имя страницы в хранилище: дата и случайный хвост, чтобы ссылку нельзя было подобрать.
    var slug: String = TrainingSummary.newSlug(Date())

    static func newSlug(_ d: Date) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.calendar = Calendar(identifier: .gregorian)
        f.dateFormat = "yyyyMMdd-HHmm"
        let abc = Array("abcdefghijkmnpqrstuvwxyz23456789")
        return f.string(from: d) + "-" + String((0..<8).map { _ in abc.randomElement()! })
    }

    /// Имя страницы тренировки (по её началу) и вида — одно и то же при каждом итоге (09.12.2026): раньше каждое
    /// открытие итога выкладывало новую страницу с новой ссылкой.
    /// День итога — в ключе: тренировку не закончили и она шла два дня — у каждого дня своя страница.
    static func slug(for start: Date, day: Date, mode: String, defaults: UserDefaults = .standard) -> String {
        let key = "summary.slug.\(Int(start.timeIntervalSince1970)).\(ResultsStore.dayKey(day)).\(mode)"
        if let s = defaults.string(forKey: key) { return s }
        let s = newSlug(start)
        defaults.set(s, forKey: key)
        return s
    }

    /// «9 декабря 2026, 18:00» — со временем начала: две тренировки одного дня различимы (09.12.2026).
    var dayText: String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.calendar = Calendar(identifier: .gregorian)
        f.dateFormat = "d MMMM yyyy, H:mm"
        return f.string(from: date)
    }
    var fileDay: String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.calendar = Calendar(identifier: .gregorian)
        f.dateFormat = "yyyy-MM-dd_HH-mm"
        return f.string(from: date)
    }

    /// Страница для ссылки: открывается в любом браузере, без приложения.
    func html() -> String {
        func esc(_ t: String) -> String {
            t.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;").replacingOccurrences(of: ">", with: "&gt;")
        }
        var body = ""
        if let top = rows.first(where: { $0.best != nil }) {
            body += "<div class=best><div class=cap>Лучшее время</div><div class=big>\(TrainingStats.ruSeconds(top.best))</div><div>\(esc(top.label))</div></div>"
        }
        body += "<table><tr><th>#</th><th>Спортсмен</th><th class=r>Лучшее</th></tr>"
        for (i, r) in rows.enumerated() {
            body += "<tr><td>\(i + 1)</td><td>\(esc(r.label))<div class=sub>\(esc(r.progressText))</div></td><td class='r t'>\(r.best.map { TrainingStats.ruSeconds($0) } ?? "—")</td></tr>"
        }
        body += "</table><p><a class=btn href='protocol.pdf'>Протокол (PDF)</a></p>"
        return """
        <!doctype html><html lang="ru"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="robots" content="noindex,nofollow">
        <title>Тренировка \(esc(dayText))</title>
        <style>
        body{margin:0;font-family:-apple-system,system-ui,sans-serif;background:#0d0d0f;color:#f2f2f5}
        header{background:#1c1c21;padding:14px 16px;border-bottom:1px solid #2a2a30}
        .logo{float:right;height:44px;max-width:120px;object-fit:contain;background:#fff;border-radius:8px;padding:3px;margin-left:10px}
        h1{font-size:20px;margin:0}.sub{color:#9a9aa5;font-size:13px;margin-top:2px}
        main{padding:12px;max-width:720px;margin:0 auto}
        .best{background:#1c1c21;border-radius:16px;padding:16px;text-align:center;margin-bottom:12px}
        .cap{color:#9a9aa5;font-size:12px;text-transform:uppercase;letter-spacing:1px}
        .big{font-size:44px;font-weight:800;color:#33d966;font-variant-numeric:tabular-nums}
        table{border-collapse:collapse;width:100%;font-size:15px}
        th{color:#9a9aa5;font-weight:600;text-align:left;padding:6px 8px;font-size:12px}
        td{padding:9px 8px;border-top:1px solid #26262c;vertical-align:top}
        .r{text-align:right}.t{font-weight:700;font-variant-numeric:tabular-nums;white-space:nowrap}
        .sub,.up,.down{font-size:12px;margin-top:2px}.up{color:#33d966}.down{color:#ff4d4d}
        .btn{display:block;text-align:center;background:#0a84ff;color:#fff;text-decoration:none;padding:14px;border-radius:14px;font-weight:600}
        footer{color:#5c5c66;font-size:11px;text-align:center;padding:20px}
        </style></head><body>
        <header>\(TeamLogo.dataURI.map { "<img class=\"logo\" src=\"\($0)\" alt=\"\">" } ?? "")<h1>Тренировка \(esc(dayText))</h1><div class="sub">\(esc(mode))</div></header>
        <main>\(body)</main><footer>СплитТайм SBL · Ski&amp;Board Liberty</footer>
        </body></html>
        """
    }

    /// Текст для мессенджера.
    var text: String {
        var lines = ["Тренировка \(dayText) · \(mode)", ""]
        for (i, r) in rows.enumerated() {
            let time = r.best.map { TrainingStats.ruSeconds($0) } ?? "—"
            lines.append("\(i + 1). \(r.label) — \(time) (\(r.progressText))")
        }
        return lines.joined(separator: "\n")
    }
}


/// Очередь барабаном: лента листается пальцем, сама останавливается ровно на номере,
/// и номер под стрелкой через треть секунды встаёт в стартовый блок.
@available(iOS 17.0, *)
private struct QueueWheel<Chip: View>: View {
    let athletes: [Athlete]
    let chipWidth: CGFloat
    let height: CGFloat
    /// Номер, который сейчас стоит в блоке, — барабан докручивается к нему сам.
    let current: Int
    let onSettle: (Int) -> Void
    @ViewBuilder let chip: (Athlete) -> Chip

    @State private var centered: Int?
    @State private var settle: Task<Void, Never>?

    private func inQueue(_ b: Int) -> Bool { athletes.contains { $0.bib == b } }

    var body: some View {
        GeometryReader { geo in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(athletes) { a in chip(a).id(a.bib) }
                }
                .scrollTargetLayout()
                .padding(.top, 8)
            }
            .safeAreaPadding(.horizontal, max(0, (geo.size.width - chipWidth) / 2))
            .scrollTargetBehavior(.viewAligned)
            .scrollPosition(id: $centered, anchor: .center)
        }
        .frame(height: height + 8)
        .overlay(alignment: .top) {
            Image(systemName: "arrowtriangle.down.fill")
                .font(.system(size: 9)).foregroundStyle(Theme.accent)
                .allowsHitTesting(false)
        }
        .sensoryFeedback(.selection, trigger: centered)
        .onAppear { if inQueue(current) { centered = current } }
        .onChange(of: current) { _, new in
            guard inQueue(new), centered != new else { return }
            withAnimation(.easeOut(duration: 0.25)) { centered = new }
        }
        .onChange(of: centered) { _, new in
            settle?.cancel()
            guard let new, new != current else { return }
            settle = Task { @MainActor in
                try? await Task.sleep(nanoseconds: 350_000_000)
                if !Task.isCancelled, centered == new { onSettle(new) }
            }
        }
    }
}

/// Карточка итога после «Закончить»: лучший, прогресс каждого, текст родителям,
/// ссылка на страницу результатов, PDF с логотипом и CSV.
struct TrainingSummaryView: View {
    let s: TrainingSummary
    let onClose: () -> Void
    @EnvironmentObject var hub: HubController
    @ObservedObject private var cloud = CloudLive.shared
    @AppStorage("summary.grouping") private var groupingRaw = ProtocolGrouping.group.rawValue
    @State private var share: ShareItem?
    @State private var link: String?
    @State private var linkError: String?
    @State private var publishing = false

    private var grouping: ProtocolGrouping { ProtocolGrouping(rawValue: groupingRaw) ?? .group }
    private var stats: TrainingStats { TrainingStats(s.items) }
    private var pdfData: Data { pdf(grouping) }
    private func pdf(_ grouping: ProtocolGrouping) -> Data {
        PDFReport.make(stats, period: s.dayText, discipline: s.mode, conditions: s.conditions,
                       bySum: false, title: "Итог тренировки", grouping: grouping)
    }

    private func file(_ name: String, _ data: Data) -> ShareItem? {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(name)
        return (try? data.write(to: url, options: .atomic)) != nil ? ShareItem(items: [url]) : nil
    }

    private func publish(_ chosen: ProtocolGrouping? = nil) async {
        guard s.autoPublish, cloud.canPublishArchive, !publishing else { return }
        publishing = true
        linkError = nil
        let r = await cloud.publishArchive(slug: s.slug, html: s.html(), pdf: pdf(chosen ?? grouping))
        if let l = r.link { link = l }
        linkError = r.error
        publishing = false
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    if let top = s.rows.first(where: { $0.best != nil }) {
                        VStack(spacing: 4) {
                            Text("Лучшее время").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
                            Text(TrainingStats.ruSeconds(top.best)).font(Theme.digits(48)).foregroundStyle(Theme.best)
                            Text(top.label).font(.headline).foregroundStyle(Theme.text)
                        }
                        .frame(maxWidth: .infinity).padding(16)
                        .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
                    }
                    VStack(spacing: 0) {
                        ForEach(Array(s.rows.enumerated()), id: \.element.id) { i, r in
                            HStack(alignment: .firstTextBaseline, spacing: 8) {
                                Text("\(i + 1)").font(.subheadline.monospacedDigit()).foregroundStyle(Theme.secondary).frame(width: 24, alignment: .trailing)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(r.label).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text).lineLimit(1)
                                    Text(r.progressText).font(.caption).foregroundStyle(r.progressColor)
                                }
                                Spacer()
                                Text(r.best.map { TrainingStats.ruSeconds($0) } ?? "—").font(.body.monospacedDigit().weight(.bold)).foregroundStyle(Theme.text)
                            }
                            .padding(.vertical, 9)
                            if i < s.rows.count - 1 { Divider() }
                        }
                    }
                    .padding(.horizontal, 14).padding(.vertical, 4)
                    .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))

                    Button { share = ShareItem(items: [link.map { s.text + "\n\nРезультаты и протокол: " + $0 } ?? s.text]) } label: {
                        Label("Отправить родителям", systemImage: "square.and.arrow.up")
                            .font(.headline).frame(maxWidth: .infinity, minHeight: 52)
                            .background(RoundedRectangle(cornerRadius: 16).fill(Theme.accent))
                            .foregroundStyle(.white)
                    }
                    .buttonStyle(.plain)

                    linkCard
                    exportCard
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Итог тренировки")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Готово") { onClose() } }
            }
            .sheet(item: $share) { ShareSheet(items: $0.items) }
            .task { if s.autoPublish { await publish() } }
        }
    }

    /// Ссылка на страницу результатов в интернете.
    private var linkCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("ССЫЛКА НА РЕЗУЛЬТАТЫ").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
            if !s.autoPublish {
                Text("Страницу результатов для родителей выкладывает ведущий телефон (этот — наблюдатель на мосту или «Я смотрю»).")
                    .font(.footnote).foregroundStyle(Theme.secondary)
            } else if !cloud.canPublishArchive {
                Text("Страница результатов в интернете — её откроет любой, у кого есть ссылка, без приложения. Нужно один раз подключить Яндекс Облако.")
                    .font(.footnote).foregroundStyle(Theme.secondary)
                Button("Настроить публикацию") { onClose(); hub.openAfterDismiss(.live) }.buttonStyle(.bordered)
            } else if let link {
                if let img = QRCode.image(link) {
                    Image(uiImage: img).interpolation(.none).resizable().scaledToFit().frame(width: 200, height: 200)
                        .padding(8).background(Color.white).clipShape(RoundedRectangle(cornerRadius: 10))
                        .frame(maxWidth: .infinity)
                }
                Text(link).font(.footnote.monospaced()).foregroundStyle(Theme.text).textSelection(.enabled)
                HStack {
                    Button { UIPasteboard.general.string = link } label: { Label("Копировать", systemImage: "doc.on.doc") }
                    if let u = URL(string: link) {
                        Button { share = ShareItem(items: [u]) } label: { Label("Отправить ссылку", systemImage: "link") }
                    }
                }
                .buttonStyle(.bordered).font(.subheadline)
                Text("Ссылка уже добавлена в текст «Отправить родителям». По ней же открывается PDF-протокол.")
                    .font(.footnote).foregroundStyle(Theme.secondary)
            } else if publishing {
                HStack(spacing: 8) { ProgressView(); Text("Публикую страницу…").font(.footnote).foregroundStyle(Theme.secondary) }
            }
            if let linkError, cloud.canPublishArchive {
                Label(linkError, systemImage: "exclamationmark.triangle.fill").font(.footnote).foregroundStyle(Theme.wait)
                Text("Нужен интернет. В сети моста интернета нет — телефон выйдет через сотовую сеть, если она разрешена приложению.")
                    .font(.footnote).foregroundStyle(Theme.secondary)
                Button("Повторить") { Task { await publish() } }.buttonStyle(.bordered).disabled(publishing)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
    }

    /// Протокол файлом: PDF с логотипом и выбранной разбивкой, CSV для таблиц.
    private var exportCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("ПРОТОКОЛ ФАЙЛОМ").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
            Picker("Разбивка", selection: $groupingRaw) {
                ForEach(ProtocolGrouping.allCases) { g in Text(g.title).tag(g.rawValue) }
            }
            .pickerStyle(.menu)
            HStack {
                Button { share = file("Итог_\(s.fileDay).pdf", pdfData) } label: { Label("PDF с логотипом", systemImage: "doc.richtext") }
                Button {
                    let csv = stats.protocolCSV(date: s.dayText, discipline: s.mode, conditions: s.conditions)
                    share = file("Итог_\(s.fileDay).csv", Data(csv.utf8))
                } label: { Label("CSV", systemImage: "tablecells") }
            }
            .buttonStyle(.bordered).font(.subheadline)
            Text("Разбивка PDF: по группам, по году рождения, по номерам или отдельной таблицей на каждую попытку. Excel и полная статистика — на вкладке «Протокол» и в «Ещё» → «Статистика».")
                .font(.footnote).foregroundStyle(Theme.secondary)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
        .onChange(of: groupingRaw) { raw in Task { await publish(ProtocolGrouping(rawValue: raw)) } }   // PDF по ссылке — с той же разбивкой
    }
}

/// Действие, которое можно отменить в течение 5 секунд.
struct UndoAction: Identifiable {
    let id = UUID()
    let text: String
    /// Ещё можно отменить? (старт — пока спортсмен не ушёл со старта)
    let valid: () -> Bool
    let run: () -> Void
}

/// Полоса внизу экрана: «Старт № 012 · Отменить» с убывающей шкалой.
struct UndoToast: View {
    let action: UndoAction
    let large: Bool
    let onUndo: () -> Void
    @State private var left: CGFloat = 1

    var body: some View {
        if action.valid() {
            HStack(spacing: 12) {
                Text(action.text).font(.headline).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.7)
                Spacer()
                Button { Haptics.tap(); onUndo() } label: {
                    Label("Отменить", systemImage: "arrow.uturn.backward")
                        .font(.headline).padding(.horizontal, 18)
                        .frame(minHeight: large ? 64 : 52)
                        .background(RoundedRectangle(cornerRadius: 14).fill(Color.white))
                        .foregroundStyle(Color.black)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 14).padding(.vertical, 8)
            .background(alignment: .bottomLeading) {
                ZStack(alignment: .bottomLeading) {
                    RoundedRectangle(cornerRadius: 18).fill(Color(white: 0.16))
                    GeometryReader { g in
                        Rectangle().fill(Theme.accent).frame(width: g.size.width * left, height: 4)
                            .frame(maxHeight: .infinity, alignment: .bottom)
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 18))
                }
            }
            .padding(.horizontal, 12).padding(.bottom, 6)
            .id(action.id)
            .onAppear { left = 1; withAnimation(.linear(duration: 5)) { left = 0 } }
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}

/// Ответ на «можно ли стартовать?»: зелёная строка, либо что проверить, чтобы связь появилась.
struct StartVerdictCard: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var hub: HubController
    let onWizard: () -> Void

    private var linked: Bool { ble.status.isReady }

    var body: some View {
        if ble.demoMode {
            EmptyView()
        } else if ble.canSendToSensor {
            Label("Можно стартовать — датчик на связи", systemImage: "checkmark.circle.fill")
                .font(.subheadline.weight(.semibold)).foregroundStyle(Theme.best)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(14)
                .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
        } else {
            VStack(alignment: .leading, spacing: 8) {
                Label(ble.observerBlocks ? "Пока нельзя: стартует другой телефон" : linked ? "Пока нельзя: мост не видит датчик" : "Пока нельзя: нет связи с мостом",
                      systemImage: "exclamationmark.triangle.fill")
                    .font(.headline).foregroundStyle(Theme.wait)
                if linked {
                    Text(ble.sensorUnavailableReason ?? "Проверьте, что стартовый датчик включён и стоит в 1–3 метрах от моста.")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                    if !ble.bridgeAuthFailed && !ble.observerBlocks {
                        // Мост (прошивка 2.3) через 3 минуты без датчика ищет его редко — чтобы поиск не глушил сеть Wi-Fi.
                        Text("Мост ищет датчик сам, но через 3 минуты — уже редко, раз в 2 минуты. Включили датчик позже — нажмите «Переподключить датчик»: найдёт сразу.")
                            .font(.footnote).foregroundStyle(Theme.secondary)
                    }
                } else if ble.linkKind == .ble {
                    // Подключение по Bluetooth: подсказки про сеть Wi-Fi моста здесь не к месту.
                    Text("Выбрано подключение по Bluetooth. Откройте «?» → «Датчик» и подключитесь — или переключите там же на Wi-Fi моста.")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                } else {
                    step("1", "Мост включён: на плате горит индикатор.")
                    step("2", "iPhone в сети Wi-Fi моста «SplitTimeSBL».")
                    step("3", "Под названием сети написано «Нет подключения к интернету» — так и должно быть: у моста нет интернета, это не поломка.")
                }
                HStack(spacing: 10) {
                    if ble.observerBlocks {
                        Button("Стать оператором") { ble.becomeBridgeOperator() }.buttonStyle(.borderedProminent)
                        // Только смотреть: окно «Идёт тренировка» с выбором роли (в том числе «Наблюдатель»).
                        Button("Смотреть") { ble.joinOffer = true }.buttonStyle(.bordered)
                    } else {
                    Button(linked ? "Переподключить датчик" : ble.linkKind == .ble ? "Открыть «Датчик»" : "Повторить") {
                        // «Повторить» по Wi-Fi не должно молча переключать тех, у кого выбран Bluetooth.
                        if linked { ble.bridgeReconnect() } else if ble.linkKind == .ble { hub.open(.sensor) } else { ble.connectWiFi() }
                    }
                    .buttonStyle(.borderedProminent)
                    }
                    Button("По шагам", action: onWizard).buttonStyle(.bordered)
                    if !linked {
                        Button("Демо") { ble.demoMode = true }.buttonStyle(.borderless).foregroundStyle(Theme.secondary)
                    }
                }
                .font(.subheadline.weight(.semibold))
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 16).fill(Theme.card))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(Theme.wait.opacity(0.6), lineWidth: 1))
        }
    }

    private func step(_ n: String, _ text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text(n).font(.footnote.weight(.bold)).foregroundStyle(Theme.accent)
            Text(text).font(.footnote).foregroundStyle(Theme.secondary)
        }
    }
}

/// QR-код страницы результатов для родителей.
struct ParentsQRView: View {
    @ObservedObject private var cloud = CloudLive.shared
    @EnvironmentObject var hub: HubController
    @Environment(\.dismiss) private var dismiss
    @State private var share: ShareItem?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    if let url = cloud.publicURL, cloud.hasYandexKeys {
                        if !cloud.yandexOn {
                            Text("Публикация страницы сейчас выключена — по ссылке будут старые данные.")
                                .font(.footnote).foregroundStyle(Theme.wait)
                            Button("Включить публикацию") { cloud.yandexOn = true }.buttonStyle(.borderedProminent)
                        }
                        if let img = QRCode.image(url) {
                            Image(uiImage: img).interpolation(.none).resizable().scaledToFit()
                                .frame(maxWidth: 300).padding(12)
                                .background(Color.white).clipShape(RoundedRectangle(cornerRadius: 14))
                        }
                        Text("Наведите камеру телефона — откроется страница результатов. Она обновляется сама.")
                            .font(.subheadline).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                        Text(url).font(.footnote.monospaced()).foregroundStyle(Theme.text).textSelection(.enabled)
                        if let u = URL(string: url) {
                            Button { share = ShareItem(items: [u]) } label: { Label("Отправить ссылку", systemImage: "square.and.arrow.up") }
                                .buttonStyle(.bordered)
                        }
                    } else {
                        Image(systemName: "qrcode").font(.system(size: 64)).foregroundStyle(Theme.secondary)
                        Text("Чтобы родители видели результаты по QR-коду через интернет, один раз подключите Яндекс Облако.")
                            .font(.subheadline).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                        Button("Настроить") { dismiss(); hub.openAfterDismiss(.live) }.buttonStyle(.borderedProminent)
                    }
                }
                .padding()
                .frame(maxWidth: .infinity)
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Для родителей")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } } }
            .sheet(item: $share) { ShareSheet(items: $0.items) }
        }
    }
}

/// Номер для окна «Цель на заезд».
struct GoalTarget: Identifiable { let bib: Int; var id: Int { bib } }

/// Тренировка без стартов и финишей 2 часа заканчивается сама (09.12.2026, предложение Алексея).
enum IdleTraining {
    /// После возврата приложения на экран — подождать связи с мостом и журнала, прежде чем решать «2 часа без
    /// заездов» (проверка 09.12.2026).
    static let resumeGrace: TimeInterval = 30
    static var graceUntil = Date.distantPast
    /// Когда была последняя проверка: давно — значит, телефон спал, и сначала нужна пауза.
    static var lastCheck = Date.distantPast

    /// «Пришёл 1 заезд», «Пришло 5 заездов».
    static func cameText(_ n: Int) -> String {
        (n % 10 == 1 && n % 100 != 11 ? "Пришёл" : "Пришло") + " \(n) " + runsWord(n)
    }

    /// «1 заезд», «2 заезда», «5 заездов».
    static func runsWord(_ n: Int) -> String {
        let d = n % 100, u = n % 10
        if (11...14).contains(d) { return "заездов" }
        if u == 1 { return "заезд" }
        if (2...4).contains(u) { return "заезда" }
        return "заездов"
    }

    /// «в 19:00» — сегодня, «8 декабря в 19:00» — в другой день: пометка видна и назавтра.
    static func when(_ d: Date, now: Date = Date(), calendar: Calendar = .current) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.calendar = Calendar(identifier: .gregorian)
        f.timeZone = calendar.timeZone
        let g = Calendar(identifier: .gregorian)
        f.dateFormat = calendar.isDate(d, inSameDayAs: now) ? "в H:mm"
            : g.component(.year, from: d) == g.component(.year, from: now) ? "d MMMM в H:mm" : "d MMMM yyyy в H:mm"
        return f.string(from: d)
    }
}
