import SwiftUI

/// Пол спортсмена.
enum Gender: String, Codable, CaseIterable, Identifiable {
    case male = "М", female = "Ж"
    var id: String { rawValue }
    var title: String { self == .male ? "Мужской" : "Женский" }

    /// «М», «м», «муж», «M», «m», «Ж», «жен», «F», «W» …
    static func parse(_ s: String) -> Gender? {
        let t = s.trimmingCharacters(in: .whitespaces).lowercased()
        guard let c = t.first else { return nil }
        if "мm".contains(c) { return .male }
        if "жfw".contains(c) { return .female }
        return nil
    }
}

/// Спортсмен в списке. Обязательно: фамилия, имя, год рождения, пол. Необязательно: разряд, клуб.
struct Athlete: Codable, Identifiable, Equatable {
    var id: Int { bib }
    var bib: Int
    var lastName: String
    var firstName: String
    var birthYear: Int
    var gender: Gender
    var rank: String = ""
    var club: String = ""

    /// «Иванов Пётр».
    var name: String { [lastName, firstName].filter { !$0.isEmpty }.joined(separator: " ") }

    /// Группа для протокола — по полу и году рождения: «М, 2014 г.р.».
    var group: String { "\(gender.rawValue), \(birthYear) г.р." }

    /// Заполнены ли обязательные поля.
    var isComplete: Bool {
        !lastName.trimmingCharacters(in: .whitespaces).isEmpty && !firstName.trimmingCharacters(in: .whitespaces).isEmpty
            && Athlete.validYears.contains(birthYear)
    }

    /// Год — по григорианскому календарю: с японским календарём на iPhone «текущий год» = 8, и диапазон
    /// 1930...8 ронял приложение при проверке и импорте списка (проверка 09.12.2026).
    static var validYears: ClosedRange<Int> {
        1930...max(1930, Calendar(identifier: .gregorian).component(.year, from: Date()))
    }

    /// «М · 2014 · КМС · СШОР» — подробности для списков.
    var details: String {
        [gender.rawValue, String(birthYear), rank, club].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    func trimmed() -> Athlete {
        func t(_ s: String) -> String { s.trimmingCharacters(in: .whitespacesAndNewlines) }
        return Athlete(bib: min(999, max(0, bib)), lastName: t(lastName), firstName: t(firstName),
                       birthYear: birthYear, gender: gender, rank: t(rank), club: t(club))
    }
}

/// Список спортсменов со своим названием.
struct Roster: Codable, Identifiable, Equatable {
    var id = UUID()
    var title: String
    var athletes: [Athlete] = []

    func athlete(_ bib: Int) -> Athlete? { athletes.first { $0.bib == bib } }

    /// Добавить или заменить спортсмена с этим номером; список держится по возрастанию номеров.
    mutating func upsert(_ a: Athlete) {
        let clean = a.trimmed()
        athletes.removeAll { $0.bib == clean.bib }
        athletes.append(clean)
        athletes.sort { $0.bib < $1.bib }
    }

    mutating func remove(_ bib: Int) { athletes.removeAll { $0.bib == bib } }

    /// Разобрать вставленный текст: по строке на спортсмена.
    /// «номер; Фамилия; Имя; год; пол; разряд; клуб» (через «;» или табуляцию — так копируется из Excel)
    /// или «номер Фамилия Имя год пол [разряд]» через пробелы.
    /// Возвращает полные записи и число строк, где не хватило обязательных полей.
    static func parse(_ text: String) -> (athletes: [Athlete], skipped: Int) {
        var out: [Athlete] = []
        var skipped = 0
        for raw in text.split(whereSeparator: \.isNewline) {
            let line = raw.trimmingCharacters(in: .whitespaces)
            guard !line.isEmpty else { continue }
            let parts: [String]
            if line.contains("\t") || line.contains(";") {
                parts = line.split(separator: line.contains("\t") ? "\t" : ";", omittingEmptySubsequences: false)
                    .map { $0.trimmingCharacters(in: .whitespaces) }
            } else {
                parts = line.split(separator: " ").map(String.init)
            }
            guard parts.count >= 5, let bib = Int(parts[0].filter(\.isNumber)), (0...999).contains(bib),
                  let year = Int(parts[3].filter(\.isNumber)), Athlete.validYears.contains(year),
                  let g = Gender.parse(parts[4]) else {
                // Строка заголовка («Номер; Фамилия; …») — не ошибка.
                if Int(parts.first?.filter(\.isNumber) ?? "") != nil { skipped += 1 }
                continue
            }
            let rest = parts.dropFirst(5)
            let a = Athlete(bib: bib, lastName: parts[1], firstName: parts[2], birthYear: year, gender: g,
                            rank: rest.first ?? "", club: rest.dropFirst().joined(separator: " ")).trimmed()
            guard a.isComplete else { skipped += 1; continue }
            out.removeAll { $0.bib == bib }
            out.append(a)
        }
        return (out.sorted { $0.bib < $1.bib }, skipped)
    }
}

/// Списки спортсменов: временный (на эту тренировку) и предварительные (заготовленные, со своими названиями).
/// В «?» → «Настройки» → «Гонка и спортсмены» выбирается, какой список используется сейчас.
final class RosterStore: ObservableObject {
    static let shared = RosterStore()

    enum Source: String, CaseIterable, Identifiable {
        case temporary, saved
        var id: String { rawValue }
        var title: String { self == .temporary ? "На сегодня" : "Группа целиком" }
    }

    @Published var source: Source { didSet { defaults.set(source.rawValue, forKey: Keys.source) } }
    @Published var selectedID: UUID? { didSet { defaults.set(selectedID?.uuidString, forKey: Keys.selected) } }
    @Published var temporary: Roster { didSet { save() } }
    @Published var saved: [Roster] { didSet { save() } }
    /// Список-эталон: все спортсмены. Из него галочками набирается список на сегодня (`temporary`).
    @Published var master: Roster { didSet { save() } }

    private let defaults: UserDefaults
    private let fileURL: URL
    private enum Keys { static let source = "roster.source", selected = "roster.selected", builtin = "roster.builtin" }

    private struct Stored: Codable { var temporary: Roster; var saved: [Roster]; var master: Roster? }

    init(defaults: UserDefaults = .standard, fileURL: URL? = nil) {
        self.defaults = defaults
        self.fileURL = fileURL ?? FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("rosters.json")
        source = Source(rawValue: defaults.string(forKey: Keys.source) ?? "") ?? .temporary
        selectedID = defaults.string(forKey: Keys.selected).flatMap(UUID.init(uuidString:))
        if let data = try? Data(contentsOf: self.fileURL), let s = try? JSONDecoder().decode(Stored.self, from: data) {
            var today = s.temporary
            today.title = "На сегодня"
            temporary = today
            saved = s.saved
            if let m = s.master {
                master = m
            } else {
                // Первый запуск с эталоном: собираем его из уже заведённых списков
                // (при одинаковом номере остаётся первый встреченный — остальных видно в их списках).
                var m = Roster(title: "Все спортсмены")
                for a in s.temporary.athletes + s.saved.flatMap(\.athletes) where m.athlete(a.bib) == nil { m.upsert(a) }
                master = m
            }
        } else {
            temporary = Roster(title: "На сегодня")
            saved = []
            master = Roster(title: "Все спортсмены")
            // Файл списков есть, но не читается: сохраняем его копию, иначе первое же изменение
            // записало бы поверх пустые списки и эталон пропал бы насовсем.
            if let data = try? Data(contentsOf: self.fileURL), !data.isEmpty {
                let f = DateFormatter()
                f.locale = Locale(identifier: "en_US_POSIX")
                f.dateFormat = "yyyyMMdd-HHmmss"
                let copy = self.fileURL.deletingLastPathComponent()
                    .appendingPathComponent("rosters-damaged-\(f.string(from: Date())).json")
                try? data.write(to: copy, options: .atomic)
            }
        }
    }

    private func save() {
        if let data = try? JSONEncoder().encode(Stored(temporary: temporary, saved: saved, master: master)) {
            try? data.write(to: fileURL, options: .atomic)
        }
    }

    private func dailyURL(_ day: String) -> URL {
        fileURL.deletingLastPathComponent().appendingPathComponent("rosters-backup-\(day).json")
    }

    /// Копия списков спортсменов за день (ГГГГММДД), если она есть.
    func dailyBackup(day: String) -> Data? { try? Data(contentsOf: dailyURL(day)) }

    /// Страховочная копия списков: раз в день, хранятся семь последних — как у результатов.
    func backupIfNeeded() {
        guard !master.athletes.isEmpty || !saved.isEmpty || !temporary.athletes.isEmpty,
              let data = backupData() else { return }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyyMMdd"
        let today = dailyURL(f.string(from: Date()))
        let fm = FileManager.default
        guard !fm.fileExists(atPath: today.path) else { return }
        try? data.write(to: today, options: .atomic)
        let dir = fileURL.deletingLastPathComponent()
        let old = ((try? fm.contentsOfDirectory(atPath: dir.path)) ?? [])
            .filter { $0.hasPrefix("rosters-backup-") && $0.hasSuffix(".json") }
            .sorted()
        for name in old.dropLast(7) { try? fm.removeItem(at: dir.appendingPathComponent(name)) }
    }

    /// Все списки спортсменов одним куском — для копии и переноса на другой телефон.
    func backupData() -> Data? {
        try? JSONEncoder().encode(Stored(temporary: temporary, saved: saved, master: master))
    }

    /// Заменить списки спортсменов списками из копии. false — копия не читается, ничего не изменено.
    @discardableResult
    func restore(from data: Data) -> Bool {
        guard let s = try? JSONDecoder().decode(Stored.self, from: data) else { return false }
        var today = s.temporary
        today.title = "На сегодня"
        temporary = today
        saved = s.saved
        if let m = s.master { master = m }
        return true
    }

    // MARK: Встроенный основной список

    /// Версия встроенного списка (BuiltinRoster.csv). Новый список — новая версия: он встанет один раз на каждом устройстве.
    static let builtinVersion = "SBL 2025-2026"

    /// Спортсмены из BuiltinRoster.csv внутри программы.
    static func builtinAthletes(bundle: Bundle = .main) -> [Athlete] {
        guard let url = bundle.url(forResource: "BuiltinRoster", withExtension: "csv"),
              let data = try? Data(contentsOf: url), let rows = try? StartListImport.rows(from: data) else { return [] }
        return StartListImport.athletes(from: rows).athletes
    }

    /// Один раз после обновления сделать встроенный список основным («Все спортсмены»).
    /// Ничего не теряется: прежние «Все спортсмены» и «На сегодня» остаются предварительными списками,
    /// а весь файл списков целиком — копией рядом.
    @discardableResult
    func installBuiltinIfNeeded(_ list: [Athlete], version: String = builtinVersion) -> Bool {
        guard !list.isEmpty, defaults.string(forKey: Keys.builtin) != version else { return false }
        let sorted = list.sorted { $0.bib < $1.bib }
        if master.athletes != sorted {
            if let data = backupData(), !master.athletes.isEmpty || !temporary.athletes.isEmpty || !saved.isEmpty {
                let copy = fileURL.deletingLastPathComponent().appendingPathComponent("rosters-before-builtin.json")
                // Не записалась копия — списки не трогаем, попробуем при следующем запуске.
                guard (try? data.write(to: copy, options: .atomic)) != nil else { return false }
            }
            if !master.athletes.isEmpty { addSaved(title: "Прежний общий список", athletes: master.athletes) }
            // Номера в новом списке другие — прежние галочки указывали бы не на тех.
            if !temporary.athletes.isEmpty {
                addSaved(title: "Прежний список на сегодня", athletes: temporary.athletes)
                temporary.athletes = []
            }
            master.athletes = sorted
            source = .temporary
        }
        defaults.set(version, forKey: Keys.builtin)
        return true
    }

    /// Список для наблюдателей: «Все спортсмены» и те, кто в текущем списке, но в общий не внесён.
    var leaderList: [Athlete] {
        var all = master
        for a in active.athletes where all.athlete(a.bib) == nil { all.upsert(a) }
        return all.athletes
    }

    /// Название, под которым сохраняется свой список, когда его заменил список ведущего телефона.
    static let ownListTitle = "Свой список до ведущего телефона"

    /// Наблюдатель на мосту: список спортсменов — как у ведущего телефона. «Все спортсмены» заменяется его
    /// списком, «На сегодня» — его отмеченными. Свой общий список не теряется: он сохраняется предварительным
    /// списком «Свой список до ведущего телефона» (один, обновляется, а не копится). true — что-то изменилось.
    @discardableResult
    func adoptLeader(_ list: [Athlete], today: [Int]) -> Bool {
        let sorted = list.map { $0.trimmed() }.sorted { $0.bib < $1.bib }
        guard !sorted.isEmpty else { return false }
        let marked = Set(today)
        let todayList = sorted.filter { marked.contains($0.bib) }
        guard master.athletes != sorted || temporary.athletes != todayList || source != .temporary else { return false }
        if master.athletes != sorted, !master.athletes.isEmpty {
            // Свой список ещё не сохранён (или это не копия списка ведущего) — сохраняем.
            if let i = saved.firstIndex(where: { $0.title == Self.ownListTitle }) {
                if saved[i].athletes.isEmpty { saved[i].athletes = master.athletes }
            } else {
                addSaved(title: Self.ownListTitle, athletes: master.athletes)
            }
        }
        master.athletes = sorted
        temporary.athletes = todayList
        source = .temporary
        return true
    }

    /// Выбранный предварительный список (если выбран и ещё существует).
    var selectedSaved: Roster? { saved.first { $0.id == selectedID } }

    /// Список, который используется сейчас.
    var active: Roster {
        switch source {
        case .temporary: return temporary
        case .saved: return selectedSaved ?? Roster(title: "Список не выбран")
        }
    }

    /// Подпись для экрана «Старт»: «Временный список · 5» или «Группа 2014 · 12».
    var activeTitle: String {
        if source == .saved, selectedSaved == nil { return "Предварительный список не выбран" }
        return "\(active.title) · \(active.athletes.count)"
    }

    func athlete(_ bib: Int?) -> Athlete? { bib.flatMap { active.athlete($0) } }
    func name(_ bib: Int?) -> String? { athlete(bib).map(\.name).flatMap { $0.isEmpty ? nil : $0 } }

    /// Добавить или исправить спортсмена в активном списке (из стартового блока).
    /// Новый спортсмен, вписанный на сегодня, попадает и в эталон.
    func upsertActive(_ a: Athlete) {
        update(activeID) { $0.upsert(a) }
        if source == .temporary { master.upsert(a) }
    }

    // MARK: Эталон и список на сегодня

    /// Спортсмен из эталона отмечен на сегодня?
    func isToday(_ bib: Int) -> Bool { temporary.athlete(bib) != nil }

    /// Поставить или снять галочку «сегодня на тренировке».
    func setToday(_ a: Athlete, _ on: Bool) {
        if on { temporary.upsert(a) } else { temporary.remove(a.bib) }
    }

    /// Новый спортсмен прямо из списка с галочками: в эталон и сразу на сегодня.
    func addNewForToday(_ a: Athlete, replacing oldBib: Int? = nil) {
        if let oldBib, oldBib != a.bib { master.remove(oldBib); temporary.remove(oldBib) }
        master.upsert(a)
        temporary.upsert(a)
    }

    /// Отметить на сегодня всех из эталона / снять все галочки.
    func markAllToday(_ on: Bool) { temporary.athletes = on ? master.athletes : [] }

    /// Те, кто отмечен на сегодня, но в эталоне их нет (вписаны раньше) — их тоже показываем.
    var todayOnly: [Athlete] { temporary.athletes.filter { master.athlete($0.bib) == nil } }

    /// id активного списка (у временного — его собственный).
    var activeID: UUID? { source == .temporary ? temporary.id : selectedSaved?.id }

    /// Изменить список по id (временный или предварительный).
    func update(_ id: UUID?, _ change: (inout Roster) -> Void) {
        guard let id else { return }
        if temporary.id == id { change(&temporary); return }
        if master.id == id {
            change(&master)
            // Исправили карточку в эталоне — то же имя и год должны быть и в списке на сегодня.
            for a in temporary.athletes { if let m = master.athlete(a.bib), m != a { temporary.upsert(m) } }
            return
        }
        if let i = saved.firstIndex(where: { $0.id == id }) { change(&saved[i]) }
    }

    func roster(_ id: UUID) -> Roster? {
        temporary.id == id ? temporary : master.id == id ? master : saved.first { $0.id == id }
    }

    @discardableResult
    func addSaved(title: String, athletes: [Athlete] = []) -> Roster {
        let t = title.trimmingCharacters(in: .whitespaces)
        let r = Roster(title: t.isEmpty ? "Список \(saved.count + 1)" : t, athletes: athletes)
        saved.append(r)
        return r
    }

    func deleteSaved(_ id: UUID) {
        saved.removeAll { $0.id == id }
        if selectedID == id { selectedID = saved.first?.id }
    }

    /// Сохранить временный список как предварительный (например, «Группа вторник»).
    @discardableResult
    func saveTemporaryAs(_ title: String) -> Roster { addSaved(title: title, athletes: temporary.athletes) }

    func clearTemporary() { temporary.athletes.removeAll() }

    /// Пример предварительного списка для демо-режима — с теми же номерами, что «Пример тренировки».
    func addSample() {
        let list = [
            Athlete(bib: 3, lastName: "Иванов", firstName: "Пётр", birthYear: 2014, gender: .male, rank: "II", club: "СШОР"),
            Athlete(bib: 7, lastName: "Смирнов", firstName: "Артём", birthYear: 2014, gender: .male, rank: "III"),
            Athlete(bib: 12, lastName: "Кузнецов", firstName: "Лев", birthYear: 2014, gender: .male),
            Athlete(bib: 15, lastName: "Петрова", firstName: "Анна", birthYear: 2013, gender: .female, rank: "I", club: "Ski&Board Liberty"),
            Athlete(bib: 21, lastName: "Соколова", firstName: "Мария", birthYear: 2013, gender: .female),
            Athlete(bib: 24, lastName: "Волков", firstName: "Даниил", birthYear: 2013, gender: .male, rank: "II"),
        ]
        let r = addSaved(title: "Пример (демо)", athletes: list)
        source = .saved
        selectedID = r.id
    }
}

/// Номер и имя для подписей: «№ 007 · Иванов Пётр» или «№ 007».
enum BibLabel {
    static func short(_ bib: Int?) -> String { bib.map { String(format: "№ %03d", $0) } ?? "без номера" }

    static func full(_ bib: Int?, _ name: String?) -> String {
        guard let name, !name.isEmpty else { return short(bib) }
        return short(bib) + " · " + name
    }
}

// MARK: - Настройки

/// Раздел «Спортсмены» в «?» → «Настройки» → «Гонка и спортсмены» (и «Спортсмены» → «Списки спортсменов и данные»).
struct RosterSettingsSection: View {
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var ble: BLEManager
    @State private var newTitle = ""
    @State private var askNew = false

    var body: some View {
        Section {
            Picker("Список", selection: $roster.source) {
                ForEach(RosterStore.Source.allCases) { Text($0.title).tag($0) }
            }
            .pickerStyle(.segmented)

            if roster.source == .temporary {
                NavigationLink {
                    TodayRosterView()
                } label: {
                    Label("На сегодня · \(roster.temporary.athletes.count) из \(roster.master.athletes.count)", systemImage: "checklist")
                }
                NavigationLink {
                    RosterEditView(rosterID: roster.master.id)
                } label: {
                    Label("Все спортсмены (эталон) · \(roster.master.athletes.count)", systemImage: "person.3")
                }
            } else {
                if roster.saved.isEmpty {
                    Text("Предварительных списков ещё нет — создайте первый.")
                        .font(.footnote).foregroundStyle(.secondary)
                } else {
                    Picker("Используется", selection: $roster.selectedID) {
                        Text("Не выбран").tag(UUID?.none)
                        ForEach(roster.saved) { r in
                            Text("\(r.title) · \(r.athletes.count)").tag(UUID?.some(r.id))
                        }
                    }
                }
                ForEach(roster.saved) { r in
                    NavigationLink {
                        RosterEditView(rosterID: r.id)
                    } label: {
                        HStack {
                            Image(systemName: r.id == roster.selectedID ? "checkmark.circle.fill" : "list.bullet")
                                .foregroundStyle(r.id == roster.selectedID ? Color.green : Theme.accent)
                            Text(r.title)
                            Spacer()
                            Text("\(r.athletes.count)").foregroundStyle(.secondary)
                        }
                    }
                }
                .onDelete { idx in idx.map { roster.saved[$0].id }.forEach(roster.deleteSaved) }
                Button {
                    newTitle = ""
                    askNew = true
                } label: {
                    Label("Новый предварительный список", systemImage: "plus.circle")
                }
                if ble.demoMode && !roster.saved.contains(where: { $0.title == "Пример (демо)" }) {
                    Button { roster.addSample() } label: {
                        Label("Пример списка (демо)", systemImage: "wand.and.stars")
                    }
                }
            }
        } header: {
            Text("Спортсмены")
        } footer: {
            InfoFooter(short: roster.source == .temporary ? "Отметьте галочками, кто сегодня на тренировке." : "Заготовленные списки групп и команд.",
                       full: roster.source == .temporary
                 ? "«Все спортсмены» — эталон: в него один раз заносятся все. Список на сегодня набирается галочками из эталона. Новичка можно вписать прямо в списке с галочками или в стартовом блоке — он попадёт и в эталон."
                 : "Предварительные — заготовленные списки (группы, команды) со своими названиями. Фамилия, имя, год рождения и пол попадают в протокол, статистику, Excel и PDF.")
        }
        .alert("Новый список", isPresented: $askNew) {
            TextField("Название, например «Группа 2014»", text: $newTitle)
            Button("Создать") {
                let r = roster.addSaved(title: newTitle)
                if roster.selectedID == nil { roster.selectedID = r.id }
            }
            Button("Отмена", role: .cancel) {}
        }
    }
}

/// Карточка спортсмена: обязательные поля — фамилия, имя, год рождения, пол; разряд и клуб — по желанию.
struct AthleteForm: View {
    @Environment(\.dismiss) private var dismiss
    let title: String
    /// Номера, уже занятые в списке (кроме редактируемого) — чтобы не задвоить.
    let takenBibs: Set<Int>
    let onSave: (Athlete) -> Void
    @State var athlete: Athlete
    @State private var bibText: String
    @State private var yearText: String

    init(title: String, athlete: Athlete, takenBibs: Set<Int> = [], onSave: @escaping (Athlete) -> Void) {
        self.title = title
        self.takenBibs = takenBibs
        self.onSave = onSave
        _athlete = State(initialValue: athlete)
        _bibText = State(initialValue: String(athlete.bib))
        _yearText = State(initialValue: athlete.birthYear > 0 ? String(athlete.birthYear) : "")
    }

    private static let ranks = ["", "МСМК", "МС", "КМС", "I", "II", "III", "I юн.", "II юн.", "III юн."]

    private var bib: Int? { Int(bibText).flatMap { (0...999).contains($0) ? $0 : nil } }
    private var candidate: Athlete {
        var a = athlete
        a.bib = bib ?? -1
        a.birthYear = Int(yearText) ?? 0
        return a
    }
    private var problem: String? {
        guard let b = bib else { return "Номер — от 0 до 999" }
        if takenBibs.contains(b) { return String(format: "Номер %03d уже есть в списке", b) }
        if athlete.lastName.trimmingCharacters(in: .whitespaces).isEmpty { return "Заполните фамилию" }
        if athlete.firstName.trimmingCharacters(in: .whitespaces).isEmpty { return "Заполните имя" }
        if !Athlete.validYears.contains(Int(yearText) ?? 0) { return "Год рождения — четыре цифры, например 2014" }
        return nil
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Номер", text: $bibText).keyboardType(.numberPad)
                    TextField("Фамилия", text: $athlete.lastName).textContentType(.familyName)
                    TextField("Имя", text: $athlete.firstName).textContentType(.givenName)
                    TextField("Год рождения", text: $yearText).keyboardType(.numberPad)
                    Picker("Пол", selection: $athlete.gender) {
                        ForEach(Gender.allCases) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.segmented)
                } header: {
                    Text("Обязательно")
                } footer: {
                    if let problem { Text(problem).foregroundStyle(Theme.wait) }
                }
                Section("Необязательно") {
                    Picker("Разряд", selection: $athlete.rank) {
                        ForEach(Self.ranks, id: \.self) { Text($0.isEmpty ? "нет" : $0).tag($0) }
                        if !Self.ranks.contains(athlete.rank) { Text(athlete.rank).tag(athlete.rank) }
                    }
                    TextField("Клуб, спортшкола", text: $athlete.club)
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Сохранить") {
                        onSave(candidate.trimmed())
                        dismiss()
                    }
                    .disabled(problem != nil)
                }
            }
        }
    }
}

/// Редактирование списка: название, спортсмены, вставка списком.
struct RosterEditView: View {
    @EnvironmentObject var roster: RosterStore
    let rosterID: UUID
    /// Открытая карточка: спортсмен и был ли он в списке (nil — новый).
    @State private var form: FormItem?
    @State private var pasteText = ""
    @State private var showPaste = false
    @State private var askSaveAs = false
    @State private var saveTitle = ""
    @State private var confirmClear = false

    struct FormItem: Identifiable {
        let id = UUID()
        let athlete: Athlete
        let originalBib: Int?
    }

    private var current: Roster? { roster.roster(rosterID) }
    private var isTemporary: Bool { rosterID == roster.temporary.id }
    private var isMaster: Bool { rosterID == roster.master.id }

    var body: some View {
        List {
            if !isTemporary && !isMaster {
                Section("Название") {
                    TextField("Название списка", text: Binding(
                        get: { current?.title ?? "" },
                        set: { t in roster.update(rosterID) { $0.title = t } }))
                    if roster.selectedID != rosterID || roster.source != .saved {
                        Button {
                            roster.source = .saved
                            roster.selectedID = rosterID
                        } label: {
                            Label("Использовать этот список", systemImage: "checkmark.circle")
                        }
                    } else {
                        Label("Этот список используется сейчас", systemImage: "checkmark.circle.fill")
                            .foregroundStyle(.green)
                    }
                }
            }
            // Добавить — вверху экрана, над списком: в длинном списке кнопки внизу приходилось долго искать (08.12.2026).
            Section {
                Button {
                    let next = (current?.athletes.map(\.bib).max() ?? 0) + 1
                    form = FormItem(athlete: Athlete(bib: next, lastName: "", firstName: "", birthYear: 0, gender: .male),
                                    originalBib: nil)
                } label: {
                    Label("Добавить спортсмена", systemImage: "person.badge.plus")
                }
                Button { pasteText = ""; showPaste = true } label: {
                    Label("Вставить списком (из Excel или заметок)", systemImage: "doc.on.clipboard")
                }
                StartListImportButton(taken: Set((current?.athletes ?? []).map(\.bib)),
                                      addTitle: "Добавить к списку", replaceTitle: "Заменить список") { list in
                    roster.update(rosterID) { r in list.forEach { r.upsert($0) } }
                } onReplace: { list in
                    roster.update(rosterID) { r in
                        r.athletes.removeAll()
                        list.forEach { r.upsert($0) }
                    }
                }
            }
            Section {
                ForEach(current?.athletes ?? []) { a in
                    Button { form = FormItem(athlete: a, originalBib: a.bib) } label: {
                        HStack(spacing: 12) {
                            Text(String(format: "%03d", a.bib))
                                .font(.body.monospacedDigit().weight(.bold))
                                .foregroundStyle(Theme.accent)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(a.name).foregroundStyle(Theme.text)
                                Text(a.details).font(.caption).foregroundStyle(Color.secondary)
                            }
                        }
                    }
                }
                .onDelete { idx in
                    let bibs = idx.compactMap { current?.athletes[$0].bib }
                    roster.update(rosterID) { r in bibs.forEach { r.remove($0) } }
                }
            } header: {
                Text("Спортсмены · \(current?.athletes.count ?? 0)")
            } footer: {
                Text("Изменить — касанием по строке, удалить — смахнуть влево. Группы в протоколе — по полу и году рождения.")
            }
            Section {
                if isTemporary {
                    Button {
                        saveTitle = ""
                        askSaveAs = true
                    } label: {
                        Label("Сохранить как предварительный", systemImage: "square.and.arrow.down")
                    }
                    .disabled(current?.athletes.isEmpty ?? true)
                }
                Button(role: .destructive) { confirmClear = true } label: {
                    Label(isTemporary ? "Очистить список на сегодня" : "Удалить всех из списка", systemImage: "trash")
                }
                .disabled(current?.athletes.isEmpty ?? true)
            }
        }
        .navigationTitle(isTemporary ? "На сегодня" : isMaster ? "Все спортсмены" : (current?.title ?? "Список"))
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $form) { item in
            let taken = Set((current?.athletes ?? []).map(\.bib)).subtracting(item.originalBib.map { [$0] } ?? [])
            AthleteForm(title: item.originalBib == nil ? "Новый спортсмен" : "Спортсмен",
                        athlete: item.athlete, takenBibs: taken) { a in
                roster.update(rosterID) { r in
                    if let old = item.originalBib, old != a.bib { r.remove(old) }
                    r.upsert(a)
                }
            }
        }
        .sheet(isPresented: $showPaste) { pasteSheet }
        .alert("Сохранить как предварительный", isPresented: $askSaveAs) {
            TextField("Название списка", text: $saveTitle)
            Button("Сохранить") { roster.saveTemporaryAs(saveTitle) }
            Button("Отмена", role: .cancel) {}
        }
        .confirmationDialog("Убрать всех спортсменов из списка?", isPresented: $confirmClear, titleVisibility: .visible) {
            Button("Очистить", role: .destructive) { roster.update(rosterID) { $0.athletes.removeAll() } }
        }
    }

    private var pasteSheet: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 10) {
                Text("По строке на спортсмена: номер; фамилия; имя; год рождения; пол; разряд; клуб. Разряд и клуб можно не писать. Из Excel скопируйте столбцы в этом порядке. Пример:\n7; Иванов; Пётр; 2014; М; II; СШОР")
                    .font(.footnote).foregroundStyle(.secondary)
                TextEditor(text: $pasteText)
                    .font(.body.monospaced())
                    .scrollContentBackground(.hidden)
                    .padding(8)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Color(.secondarySystemBackground)))
                let found = Roster.parse(pasteText)
                Text(found.athletes.isEmpty ? "Спортсмены не найдены" : "Найдено: \(found.athletes.count)"
                     + (found.skipped > 0 ? " · пропущено строк без обязательных полей: \(found.skipped)" : ""))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(found.athletes.isEmpty ? .secondary : Theme.accent)
            }
            .padding()
            .navigationTitle("Вставить списком")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { showPaste = false } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Добавить") {
                        let list = Roster.parse(pasteText).athletes
                        roster.update(rosterID) { r in list.forEach { r.upsert($0) } }
                        showPaste = false
                    }
                    .disabled(Roster.parse(pasteText).athletes.isEmpty)
                }
            }
        }
    }
}

/// Список на сегодня: галочки у спортсменов из эталона; новичка можно вписать прямо здесь.
struct TodayRosterView: View {
    @EnvironmentObject var roster: RosterStore
    @State private var form: RosterEditView.FormItem?
    @State private var search = ""

    private var rows: [Athlete] {
        let all = (roster.master.athletes + roster.todayOnly).sorted { $0.bib < $1.bib }
        let q = search.trimmingCharacters(in: .whitespaces).lowercased()
        guard !q.isEmpty else { return all }
        return all.filter { $0.name.lowercased().contains(q) || String($0.bib).contains(q) }
    }

    var body: some View {
        List {
            Section {
                Button {
                    let used = Set(roster.master.athletes.map(\.bib)).union(roster.temporary.athletes.map(\.bib))
                    let next = (1...999).first { !used.contains($0) } ?? 1
                    form = .init(athlete: Athlete(bib: next, lastName: "", firstName: "", birthYear: 0, gender: .male), originalBib: nil)
                } label: {
                    Label("Новый спортсмен", systemImage: "person.badge.plus")
                }
                // Список из файла прямо здесь: спортсмены попадают в общий список и сразу отмечаются на сегодня.
                StartListImportButton(taken: Set(roster.master.athletes.map(\.bib)).union(roster.temporary.athletes.map(\.bib)),
                                      addTitle: "Добавить и отметить на сегодня",
                                      replaceTitle: "На сегодня — только они") { list in
                    list.forEach { roster.addNewForToday($0, replacing: nil) }
                } onReplace: { list in
                    roster.markAllToday(false)
                    list.forEach { roster.addNewForToday($0, replacing: nil) }
                }
                HStack {
                    Button("Отметить всех") { roster.markAllToday(true) }
                        .disabled(roster.master.athletes.isEmpty)
                    Spacer()
                    Button("Снять все", role: .destructive) { roster.markAllToday(false) }
                        .disabled(roster.temporary.athletes.isEmpty)
                }
                .buttonStyle(.borderless)
            } footer: {
                Text("Отмечено на сегодня: \(roster.temporary.athletes.count) из \(roster.master.athletes.count + roster.todayOnly.count). Новый спортсмен и список из файла попадают и в общий список, и на сегодня.")
            }
            Section {
                if rows.isEmpty {
                    Text(roster.master.athletes.isEmpty && roster.todayOnly.isEmpty
                         ? "Общий список пуст. Добавьте спортсменов здесь или загрузите список из файла Excel или CSV кнопкой выше."
                         : "Никого не найдено")
                        .font(.footnote).foregroundStyle(.secondary)
                }
                ForEach(rows) { a in
                    let on = roster.isToday(a.bib)
                    Button { roster.setToday(a, !on) } label: {
                        HStack(spacing: 12) {
                            Image(systemName: on ? "checkmark.circle.fill" : "circle")
                                .font(.title3)
                                .foregroundStyle(on ? Color.green : Color.secondary)
                            Text(String(format: "%03d", a.bib))
                                .font(.body.monospacedDigit().weight(.bold))
                                .foregroundStyle(Theme.accent)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(a.name.isEmpty ? "Без имени" : a.name).foregroundStyle(Theme.text)
                                Text(a.details).font(.caption).foregroundStyle(Color.secondary)
                            }
                            Spacer()
                        }
                    }
                    .swipeActions(edge: .trailing) {
                        Button("Карточка") { form = .init(athlete: a, originalBib: a.bib) }.tint(.blue)
                    }
                }
            }
        }
        .searchable(text: $search, prompt: "Фамилия или номер")
        .navigationTitle("На сегодня")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $form) { item in
            let taken = Set(roster.master.athletes.map(\.bib)).union(roster.temporary.athletes.map(\.bib))
                .subtracting(item.originalBib.map { [$0] } ?? [])
            AthleteForm(title: item.originalBib == nil ? "Новый спортсмен" : "Спортсмен",
                        athlete: item.athlete, takenBibs: taken) { a in
                if item.originalBib == nil || roster.isToday(item.originalBib ?? a.bib) {
                    roster.addNewForToday(a, replacing: item.originalBib)
                } else {
                    // Правка карточки неотмеченного — только в эталоне, галочку не ставим.
                    roster.update(roster.master.id) { r in
                        if let old = item.originalBib, old != a.bib { r.remove(old) }
                        r.upsert(a)
                    }
                }
            }
        }
    }
}

/// Плашка на экране «Старт»: какой список спортсменов сейчас используется.
struct RosterChip: View {
    @EnvironmentObject var roster: RosterStore
    @EnvironmentObject var hub: HubController

    var body: some View {
        Button { hub.openSettings(.race) } label: {
            HStack(spacing: 10) {
                Image(systemName: "person.2.fill").font(.subheadline).foregroundStyle(Theme.accent)
                Text("Спортсмены: ").foregroundColor(Theme.secondary)
                    + Text(roster.activeTitle).foregroundColor(Theme.text).bold()
                Spacer()
                Image(systemName: "chevron.right").font(.caption.weight(.bold)).foregroundStyle(Theme.accent)
            }
            .font(.subheadline)
            .lineLimit(1)
            .padding(.horizontal, 14).padding(.vertical, 10)
            .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
        }
        .buttonStyle(.plain)
    }
}
