import SwiftUI

/// Выносной стартовый пульт: связь, интервалы старта, очередь, события.
/// Пульт работает через мост (ESP-NOW); команды уходят мосту строками «@pult …».
struct PultView: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var session: RaceSession
    @State private var confirmReplace = false
    @State private var listSentNote: String?

    @State private var allSeconds = 10
    @State private var newBib = ""
    @State private var newSeconds = 10
    @State private var queueBib = ""

    private var sortedIntervals: [(bib: Int, seconds: Int)] {
        ble.pultIntervals.map { ($0.key, $0.value) }.sorted { $0.bib < $1.bib }
    }

    var body: some View {
        Form {
            statusSection
            intervalSection
            perBibSection
            queueSection
            startListSection
            gateSection
            if !ble.pult.results.isEmpty { resultsSection }
            eventsSection
        }
        .navigationTitle("Выносной пульт")
        .navigationBarTitleDisplayMode(.inline)
        .scrollDismissesKeyboard(.interactively)
        .onAppear {
            allSeconds = ble.pultDefaultInterval
            newSeconds = ble.pultDefaultInterval
            ble.pultRefresh()
        }
    }

    // MARK: Связь

    private var statusSection: some View {
        Section {
            HStack(spacing: 12) {
                Circle()
                    .fill(ble.pult.online ? Theme.best : Theme.worst)
                    .frame(width: 12, height: 12)
                VStack(alignment: .leading, spacing: 2) {
                    Text(ble.pult.online ? "Пульт на связи" : (ble.pult.known ? "Пульт не на связи" : "Пульт ещё не подключался"))
                        .font(.headline)
                    if let bat = ble.pult.batteryText {
                        Text("Аккумулятор \(bat)" + (ble.pult.charging ? " · заряжается" : ""))
                            .font(.subheadline).foregroundStyle(.secondary)
                    }
                    Text("Прошивка пульта: " + (ble.pult.firmware ?? "до 2.1 (обновите)"))
                        .font(.caption).foregroundStyle(ble.pult.firmware == nil ? Theme.wait : .secondary)
                    if let b = ble.pult.waitingGate {
                        Text("№\(b): сигнал СТАРТ, ждём калитку")
                            .font(.subheadline.bold()).foregroundStyle(Theme.wait)
                    }
                }
                Spacer()
                Button("Обновить") { ble.pultRefresh() }
                    .buttonStyle(.bordered)
            }
        } header: {
            Text("Связь")
        } footer: {
            Text("Пульт связывается с мостом по радио. Нужна новая прошивка моста (вкладка PultLink) и прошивка пульта FotoFinishPult.")
        }
    }

    // MARK: Интервал всем

    private var intervalSection: some View {
        Section {
            Stepper(value: $allSeconds, in: 1...600) {
                HStack {
                    Text("Интервал")
                    Spacer()
                    Text("\(allSeconds) с").monospacedDigit().bold()
                }
            }
            Button {
                ble.pultApplyToAll(allSeconds)
                UINotificationFeedbackGenerator().notificationOccurred(.success)
            } label: {
                Label("Установить всем одинаково", systemImage: "equal.circle")
            }
            .disabled(!ble.status.isReady)
            if ble.pultDefaultInterval != allSeconds || !ble.pultIntervals.isEmpty {
                Text("Сейчас: всем \(ble.pultDefaultInterval) с" + (ble.pultIntervals.isEmpty ? "" : ", у \(ble.pultIntervals.count) номеров свой"))
                    .font(.footnote).foregroundStyle(.secondary)
            }
        } header: {
            Text("Интервал старта — всем")
        } footer: {
            Text("Как работает старт: номер набран и стоит первым в очереди, от предыдущего старта прошло не меньше интервала → пульт даёт отсчёт зуммером 5-4-3-2-1 и длинный сигнал «СТАРТ» → спортсмен открывает калитку, датчик фиксирует старт. «Установить всем» сбрасывает свои интервалы номеров.")
        }
    }

    // MARK: Свой интервал у номера

    private var perBibSection: some View {
        Section {
            ForEach(sortedIntervals, id: \.bib) { item in
                HStack {
                    Text("№\(item.bib)").bold()
                    Spacer()
                    Text("\(item.seconds) с").monospacedDigit()
                }
            }
            .onDelete { idx in
                for i in idx { ble.pultRemoveInterval(bib: sortedIntervals[i].bib) }
            }
            HStack {
                TextField("Номер", text: $newBib)
                    .keyboardType(.numberPad)
                    .frame(width: 80)
                Stepper("\(newSeconds) с", value: $newSeconds, in: 1...600)
                Button("Задать") {
                    guard let b = Int(newBib), b > 0 else { return }
                    ble.pultSetInterval(bib: b, seconds: newSeconds)
                    newBib = ""
                }
                .disabled(Int(newBib) == nil || !ble.status.isReady)
            }
        } header: {
            Text("Свой интервал у номера")
        } footer: {
            Text("Необязательно. Смахните строку влево, чтобы номер снова шёл с общим интервалом.")
        }
    }

    // MARK: Очередь

    private var queueSection: some View {
        Section {
            if ble.pult.queue.isEmpty {
                Text("Очередь пуста").foregroundStyle(.secondary)
            }
            ForEach(Array(ble.pult.queue.enumerated()), id: \.element.id) { index, item in
                HStack {
                    Text(index == 0 ? "▶︎" : "\(index + 1).").frame(width: 28, alignment: .leading)
                    Text("№\(item.bib)").bold()
                    Spacer()
                    Text("+\(item.seconds) с").monospacedDigit().foregroundStyle(.secondary)
                }
            }
            .onDelete { idx in
                let bibs = idx.map { ble.pult.queue[$0].bib }
                for b in bibs { ble.pultRemoveFromQueue(b) }
            }
            HStack {
                TextField("Номер", text: $queueBib)
                    .keyboardType(.numberPad)
                Button("В очередь") {
                    guard let b = Int(queueBib), b > 0 else { return }
                    ble.pultEnqueue(b)
                    queueBib = ""
                }
                .disabled(Int(queueBib) == nil || !ble.pult.online)
            }
            if !ble.pult.onCourse.isEmpty {
                Text("На трассе: " + ble.pult.onCourse.map { "№\($0)" }.joined(separator: ", "))
                    .font(.subheadline)
            }
        } header: {
            Text("Очередь на пульте")
        } footer: {
            Text("Номера обычно набирают на пульте; отсюда можно добавить или убрать номер.")
        }
    }

    // MARK: Стартовый список

    private var startListBibs: [Int] { roster.active.athletes.map(\.bib) }
    private var onCourseBibs: Set<Int> { Set(session.onCourse.map(\.bib)) }

    private var startListSection: some View {
        let appendCount = BLEManager.pultStartList(startListBibs, replace: false, queue: ble.pult.queue.map(\.bib),
                                                   onCourse: onCourseBibs.union(ble.pult.onCourse)).count
        let replaceCount = BLEManager.pultStartList(startListBibs, replace: true, queue: [],
                                                    onCourse: onCourseBibs.union(ble.pult.onCourse)).count
        return Section {
            Text("Список: \(roster.activeTitle)").font(.subheadline)
            Button("Добавить в конец очереди (\(appendCount))") {
                let n = ble.pultSendStartList(startListBibs, replace: false, onCourse: onCourseBibs)
                listSentNote = "Отправлено номеров: \(n). Пульт пропустит тех, кто уже в очереди или на трассе."
            }
            .disabled(!ble.pult.online || appendCount == 0)
            Button("Заменить очередь списком (\(replaceCount))", role: .destructive) { confirmReplace = true }
                .disabled(!ble.pult.online || replaceCount == 0 || ble.pult.waitingGate != nil)
            if let note = listSentNote { Text(note).font(.footnote).foregroundStyle(.secondary) }
        } header: {
            HStack { Text("Стартовый список в пульт"); Spacer(); HelpHint(step: "Стартовый список в пульт") }
        } footer: {
            Text("Номера из текущего списка спортсменов («Ещё» → «Список спортсменов») — в очередь пульта в порядке списка, до \(BLEManager.pultQueueMax). Кто на трассе, не попадёт; № 999 — пробный заезд, тоже. Заменить очередь во время отсчёта пульт не даст. Пульт до 2.2 получает номера по одному, раз в полсекунды.")
        }
        .confirmationDialog("Заменить очередь пульта списком «\(roster.active.title)»?", isPresented: $confirmReplace, titleVisibility: .visible) {
            Button("Заменить (\(replaceCount))", role: .destructive) {
                let n = ble.pultSendStartList(startListBibs, replace: true, onCourse: onCourseBibs)
                listSentNote = "Очередь заменена: номеров \(n)."
            }
            Button("Отмена", role: .cancel) {}
        } message: {
            Text("Номера, которые сейчас в очереди пульта, будут убраны.")
        }
    }

    // MARK: Датчик старта

    private var gateSection: some View {
        Section {
            Button {
                ble.send(Cmd.sensor(3))
                ble.requestSensorConfig(after: 1.2)
            } label: {
                Label("Датчик: калитка без фиксации (#o3)", systemImage: "door.left.hand.open")
            }
            .disabled(!ble.canSendToSensor)
        } header: {
            Text("Старт через калитку")
        } footer: {
            Text("Команда уходит на подключённый стартовый датчик (№ 1). Калитка пружинит назад — «без фиксации» (#o3), как на пульте «D» → «7». Калитка остаётся открытой — «?» → «Настройки» → «Датчик» → «Внешний сенсор» → «Калитка с фиксацией».")
        }
    }

    // MARK: Результаты и события

    private var resultsSection: some View {
        Section("Результаты с пульта") {
            ForEach(ble.pult.results.prefix(20)) { r in
                HStack {
                    Text("№\(r.bib)").bold()
                    Spacer()
                    Text(r.result).monospacedDigit()
                }
            }
        }
    }

    private var eventsSection: some View {
        Section {
            if ble.pult.events.isEmpty {
                Text("Событий пока нет").foregroundStyle(.secondary)
            }
            ForEach(Array(ble.pult.events.prefix(30).enumerated()), id: \.offset) { _, e in
                Text(e).font(.footnote.monospaced())
            }
        } header: {
            HStack {
                Text("События пульта")
                Spacer()
                if !ble.pult.events.isEmpty {
                    Button("Очистить") { ble.pultClearEvents() }.font(.caption)
                }
            }
        }
    }
}
