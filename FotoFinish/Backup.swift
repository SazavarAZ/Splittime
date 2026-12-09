import SwiftUI
import UniformTypeIdentifiers

/// Копия всех данных одним файлом: результаты, списки спортсменов, условия тренировок.
/// Тем же файлом данные переносятся на другой телефон. Видео в копию не входит.
struct BackupBundle: Codable {
    var app = "FotoFinish"
    var version = 1
    var created = Date()
    var results: [RaceResult]
    var rosters: Data?
    var conditions: [String: TrainingConditions]?
    /// Границы тренировок (09.12.2026): без них после переноса утренняя и вечерняя тренировки дня слились бы.
    var trainings: [ResultsStore.TrainingSpan]?
    /// Дни с записями условий «на день» прежних версий (09.12.2026): на другом телефоне они остаются запасными для
    /// тренировок того дня.
    var legacyConditionDays: [String]?

    /// Какие записи «на день» из копии — прежние. Нет списка и нет границ тренировок (копия до 09.12.2026) — все
    /// её записи «на день». Границы есть, а списка нет (сборки 09.12.2026 до этой) — дни до 09.12.2026: тогда
    /// ключей по тренировкам ещё не было; записи с 09.12 — условия «до тренировки», к тренировкам не подставляются.
    var legacyDays: Set<String> {
        if let l = legacyConditionDays { return Set(l) }
        let days = (conditions ?? [:]).keys.filter { !$0.contains("|") }
        // Нет границ тренировок (сборки до 09.12.2026) — все записи «на день» прежние. С границами — прежние только
        // до 09.12: позже запись «на день» — «до первой тренировки дня» и к тренировкам не подставляется (решение «а»;
        // правило для копий сборки 1732bf4 убрано — она на телефоны не ставилась, проверка 09.12.2026).
        guard trainings != nil else { return Set(days) }
        return Set(days.filter { $0 < "2026-12-09" })
    }

    /// Файл копии или просто список результатов (страховочная копия за день).
    static func read(_ data: Data) -> BackupBundle? {
        if let b = try? JSONDecoder().decode(BackupBundle.self, from: data) { return b }
        if let list = try? JSONDecoder().decode([RaceResult].self, from: data) { return BackupBundle(results: list) }
        return nil
    }
}

/// Напоминание «давно не сохраняли полную копию»: раз в неделю, пока есть что терять.
enum BackupReminder {
    static let savedKey = "backup.fullSavedAt"
    static let snoozeKey = "backup.snoozeUntil"

    static func due(saved: Double, snooze: Double, hasResults: Bool, now: Date = Date()) -> Bool {
        guard hasResults else { return false }
        let t = now.timeIntervalSince1970
        return t > snooze && t - saved > 7 * 86400
    }

    static func days(since saved: Double, now: Date = Date()) -> Int {
        max(1, Int((now.timeIntervalSince1970 - saved) / 86400))
    }
}

/// «?» → «Настройки» → «Результаты и данные» → «Копия и перенос данных».
struct BackupView: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var roster: RosterStore
    @State private var share: ShareItem?
    @State private var importing = false
    @State private var pending: BackupBundle?
    @State private var pendingName = ""
    @State private var asking = false
    @State private var message: String?

    var body: some View {
        Form {
            Section {
                Button { export() } label: { Label("Сохранить копию всех данных…", systemImage: "square.and.arrow.up") }
            } header: {
                Text("Сохранить")
            } footer: {
                Text("Один файл: все результаты, списки спортсменов и условия тренировок. Сохраните его в «Файлы», iCloud или отправьте себе — этим же файлом данные переносятся на другой телефон. Видео в копию не входит.")
            }
            Section {
                Button { importing = true } label: { Label("Восстановить из файла…", systemImage: "square.and.arrow.down") }
                ForEach(results.autoBackups) { b in
                    Button { open(b.url, name: "копия за " + b.title, day: b.day) } label: {
                        Label("Копия за " + b.title, systemImage: "clock.arrow.circlepath")
                    }
                }
            } header: {
                Text("Восстановить")
            } footer: {
                Text("Восстановление ничего не стирает: добавляются только те результаты, которых сейчас нет (например, удалённые по ошибке). Копии за день (результаты и списки спортсменов) приложение делает само и хранит семь последних. Файлы приложения видны и в «Файлы» → «На iPhone» → «СплитТайм SBL».")
            }
            if let message {
                Section { Text(message).font(.subheadline).foregroundStyle(Theme.text) }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background.ignoresSafeArea())
        .navigationTitle("Копия и перенос данных")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $share) { ShareSheet(items: $0.items) }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.json]) { picked in
            guard case .success(let url) = picked else { return }
            open(url, name: url.lastPathComponent)
        }
        .confirmationDialog(dialogTitle, isPresented: $asking, titleVisibility: .visible) {
            Button("Добавить результаты") { apply(withRosters: false) }
            if pending?.rosters != nil {
                Button("Результаты и списки спортсменов (заменить списки)") { apply(withRosters: true) }
            }
            Button("Отмена", role: .cancel) { pending = nil }
        }
    }

    private var dialogTitle: String {
        guard let p = pending else { return "" }
        return "В файле «\(pendingName)» результатов: \(p.results.count), новых для этого телефона: \(results.newCount(in: p.results))."
    }

    private func export() {
        let bundle = BackupBundle(results: results.items, rosters: roster.backupData(),
                                  conditions: results.conditionsByDay, trainings: results.trainingsForBackup(),
                                  legacyConditionDays: Array(results.legacyConditionDays).sorted())
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd_HHmm"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("FotoFinish-копия-\(f.string(from: Date())).json")
        guard let data = try? JSONEncoder().encode(bundle), (try? data.write(to: url, options: .atomic)) != nil else {
            message = "Не удалось записать файл копии."
            return
        }
        share = ShareItem(items: [url])
        // Считаем копию сохранённой, когда файл собран и открыт «Поделиться»: напоминание уходит на неделю.
        UserDefaults.standard.set(Date().timeIntervalSince1970, forKey: BackupReminder.savedKey)
    }

    /// - Parameter day: для копии за день (ГГГГММДД) — к результатам добавляются списки спортсменов того же дня.
    private func open(_ url: URL, name: String, day: String? = nil) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url), var b = BackupBundle.read(data) else {
            message = "Файл «\(name)» не читается как копия «СплитТайм SBL»."
            return
        }
        if b.rosters == nil, let day { b.rosters = roster.dailyBackup(day: day) }
        pending = b
        pendingName = name
        asking = true
    }

    private func apply(withRosters: Bool) {
        guard let p = pending else { return }
        let added = results.importShared(p.results, markImported: false)   // своя копия — свои заезды
        // Сначала границы тренировок, потом условия: условия сопоставляются со своими тренировками.
        if let t = p.trainings { results.mergeTrainings(t) }
        if let c = p.conditions { results.mergeConditions(c, legacyDays: p.legacyDays) }
        var text = "Добавлено результатов: \(added)."
        if withRosters, let d = p.rosters {
            text += roster.restore(from: d) ? " Списки спортсменов заменены." : " Списки спортсменов в файле не читаются — оставлены прежние."
        }
        message = text
        pending = nil
    }
}
