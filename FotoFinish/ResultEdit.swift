import SwiftUI

/// Время, введённое судьёй вручную: «29.85», «29,85», «1:02.31», «30».
enum ManualTime {
    static func parse(_ text: String) -> Double? {
        let t = text.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")
        guard !t.isEmpty else { return nil }
        var total = 0.0
        let parts = t.split(separator: ":", omittingEmptySubsequences: false)
        guard (1...3).contains(parts.count) else { return nil }
        for (i, p) in parts.enumerated() {
            guard let v = Double(p), v >= 0, i == parts.count - 1 || v == v.rounded() else { return nil }
            if i > 0, v >= 60 { return nil }
            total = total * 60 + v
        }
        return total > 0 && total < 36000 ? total : nil
    }
}

/// Исправить результат вручную: номер, время или статус. В протоколе — пометка «изменено вручную».
/// Без `result` — вписать результат попытки соревнования, которого нет (луч не сработал).
struct ResultEditSheet: View {
    var result: RaceResult?
    /// Для нового результата соревнования: кто, какое соревнование и попытка.
    var newBib: Int? = nil
    var competition: UUID? = nil
    var run: Int? = nil

    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var session: RaceSession
    @Environment(\.dismiss) private var dismiss

    enum Status: String, CaseIterable, Identifiable {
        case time = "Время", dnf = "DNF", dns = "DNS", dsq = "DSQ"
        var id: String { rawValue }
    }

    @State private var bibText = ""
    @State private var timeText = ""
    @State private var status = Status.time
    @State private var loaded = false
    @State private var swapBib = ""
    @State private var swapMiss = false

    private var bib: Int? { Int(bibText.trimmingCharacters(in: .whitespaces)).flatMap { (1...999).contains($0) ? $0 : nil } }
    private var seconds: Double? { ManualTime.parse(timeText) }

    private var newText: String? {
        switch status {
        case .time: return seconds.map { TimeParser.precise($0) }   // храним точно, как ввели
        case .dnf: return "DNF"
        case .dns: return "DNS"
        case .dsq: return "DSQ"
        }
    }

    private var valid: Bool {
        guard newText != nil else { return false }
        if result == nil { return true }
        return bibText.trimmingCharacters(in: .whitespaces).isEmpty || bib != nil
    }

    /// Этот номер уже есть в этой попытке соревнования (у другого результата).
    private var clash: Bool {
        guard let bib, let cid = result?.competition ?? competition, let run = result?.run ?? run else { return false }
        return results.items.contains { $0.id != result?.id && $0.competition == cid && $0.run == run && $0.athlete == bib }
    }

    var body: some View {
        NavigationStack {
            Form {
                if let r = result {
                    Section("Было") {
                        Text(r.athleteLabel + " · " + (r.seconds.map { TimeParser.format($0) } ?? r.text))
                            .foregroundStyle(Theme.secondary)
                        if let from = r.manualFrom {
                            Text(from.hasPrefix("перезаезд") ? from : "До первой правки: \(from)")
                                .font(.footnote).foregroundStyle(Theme.secondary)
                        }
                        if let history = r.history, !history.isEmpty {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("История правок").font(.footnote.weight(.semibold)).foregroundStyle(Theme.secondary)
                                ForEach(Array(history.enumerated()), id: \.offset) { _, c in
                                    Text(c.line).font(.footnote).foregroundStyle(Theme.secondary)
                                }
                            }
                        }
                        if let check = r.bibCheck {
                            Label("Номер под сомнением: \(check)", systemImage: "exclamationmark.triangle.fill")
                                .font(.footnote).foregroundStyle(Theme.wait)
                        }
                        if let raw = r.rawSeconds, r.isSensorTime, ClockCorrection.isOn {
                            Text("Строка датчика: \(TimeParser.format(raw)) (показано с поправкой хода часов)")
                                .font(.footnote).foregroundStyle(Theme.secondary)
                        }
                        if let b = r.backup {
                            Label("Резервное время (часы телефона): \(TimeParser.format(b))"
                                  + (r.backupMismatch ? " — расходится с датчиком, проверьте номер и время" : ""),
                                  systemImage: r.backupMismatch ? "exclamationmark.triangle.fill" : "clock")
                                .font(.footnote)
                                .foregroundStyle(r.backupMismatch ? Theme.wait : Theme.secondary)
                        }
                    }
                    Section {
                        TextField("Номер", text: $bibText)
                            .keyboardType(.numberPad)
                            .font(.title3.monospacedDigit())
                        if let bib {
                            Text(roster.name(bib) ?? "без карточки").font(.footnote).foregroundStyle(Theme.secondary)
                        }
                        if clash {
                            Label("У этого номера уже есть результат в этой попытке — проверьте.", systemImage: "exclamationmark.triangle.fill")
                                .font(.footnote).foregroundStyle(Theme.worst)
                        }
                    } header: {
                        Text("Номер спортсмена")
                    }
                } else if let newBib {
                    Section {
                        Text(BibLabel.full(newBib, roster.name(newBib)) + (run.map { " · попытка \($0)" } ?? ""))
                            .font(.headline)
                    }
                }
                Section {
                    Picker("Результат", selection: $status) {
                        ForEach(Status.allCases) { Text($0.rawValue).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    if status == .time {
                        TextField("Время: 31.47 или 1:02.31", text: $timeText)
                            .keyboardType(.decimalPad)
                            .font(.title3.monospacedDigit())
                        if !timeText.isEmpty && seconds == nil {
                            Text("Не похоже на время").font(.footnote).foregroundStyle(Theme.worst)
                        }
                    }
                } header: {
                    Text("Время или статус")
                } footer: {
                    Text("Новое время — отдельная кнопка «Сохранить». Оно попадёт в протокол с пометкой «изменено вручную»; исходные номер и время сохраняются у результата.")
                }
                if result != nil {
                    Section {
                        TextField("Номер", text: $swapBib)
                            .keyboardType(.numberPad)
                            .font(.title3.monospacedDigit())
                        Button {
                            swapNumbers()
                        } label: {
                            Label("Поменять с номером…", systemImage: "arrow.left.arrow.right")
                        }
                        .disabled(Int(swapBib).map { (1...998).contains($0) } != true)
                        if swapMiss {
                            Text("Такого номера в протоколе нет").font(.footnote).foregroundStyle(Theme.worst)
                        }
                    } header: {
                        Text("Поменять с номером")
                    } footer: {
                        Text("Оба времени остаются. Меняются только номера, у обеих строк пометка правки.")
                    }
                }
                if let r = result, r.competition != nil {
                    Section {
                        Button(role: .destructive) {
                            if !SessionRole.isWatching { results.markRerun(r.id) }
                            dismiss()
                        } label: {
                            Label("Перезаезд — не засчитывать эту попытку", systemImage: "arrow.counterclockwise")
                        }
                    } footer: {
                        Text("Результат выйдет из протокола соревнования (в журнале останется с пометкой), спортсмен снова встанет в очередь этой попытки, и его новый результат займёт её место.")
                    }
                }
            }
            .navigationTitle(result == nil ? "Результат вручную" : "Изменить результат")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Сохранить") { save() }.disabled(!valid)
                }
            }
            .onAppear(perform: load)
        }
    }

    private func load() {
        guard !loaded else { return }
        loaded = true
        guard let r = result else { return }
        bibText = r.athlete.map(String.init) ?? ""
        switch r.text.uppercased() {
        case "DNF": status = .dnf
        case "DNS": status = .dns
        case "DSQ": status = .dsq
        default:
            status = .time
            timeText = r.seconds.map { TimeParser.precise($0) } ?? ""
        }
    }

    private func save() {
        // «Я смотрю» — только просмотр: правка сюда не ведёт, но на всякий случай запись не меняем.
        guard !SessionRole.isWatching else { dismiss(); return }
        guard let text = newText else { return }
        if let r = result {
            let newBib: Int? = bibText.trimmingCharacters(in: .whitespaces).isEmpty ? nil : bib
            results.editResult(r.id, bib: newBib, text: text)
            // Как правка с финиша: настоящий финишировавший — с трассы, ошибочно снятый — обратно (аудит 08.12.2026).
            // Время заезда — чтобы в последовательном старте перенести слот очереди датчика (находка 10.12.2026).
            session.bibEdited(from: r.athlete, to: newBib, finishAt: r.date, runTime: r.seconds) { b, since in
                results.items.contains { $0.id != r.id && $0.athlete == b && $0.date >= since }
            }
        } else if let newBib, let competition, let run {
            results.addCompetitionManual(text, athlete: newBib, competition: competition, run: run,
                                         mode: session.variant.title)
        }
        dismiss()
    }

    private func swapNumbers() {
        guard !SessionRole.isWatching, let r = result, let n = Int(swapBib) else { return }
        if results.swap(r.id, withBib: n) { dismiss() } else { swapMiss = true }
    }
}
