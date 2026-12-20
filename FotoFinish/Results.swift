import Foundation
import SwiftUI
import UIKit

/// Одна ручная правка результата.
struct ResultChange: Codable, Equatable {
    var date: Date
    /// Кто правил: имя тренера из «Сессии тренера» или роль и устройство («Я на старте · iPad»).
    var by: String
    /// Что изменилось: «№ 012 · 31.48 → № 013 · 31.48», «DSQ: Пропуск ворот 12».
    var what: String

    private static let format: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "dd.MM HH:mm:ss"
        return f
    }()
    var line: String { "\(Self.format.string(from: date)) · \(by): \(what)" }
}

/// Один результат забега.
struct RaceResult: Identifiable, Codable, Equatable {
    var id = UUID()
    var date: Date
    var athlete: Int?
    var mode: String
    var text: String
    /// Результат получен в демо-режиме (без настоящего датчика).
    var demo: Bool? = nil
    /// Номер записи в журнале моста ESP32 (по нему не допускаются дубли).
    var bridgeSeq: Int? = nil
    /// Результат загружен из журнала моста (телефона не было на связи).
    var fromBridgeLog: Bool? = nil
    /// Дорожка в параллельном старте: номер и название («Дорожка 2» или «Красная»).
    var lane: Int? = nil
    var laneName: String? = nil
    /// Карточка спортсмена из списка на момент результата (фамилия, имя, год, пол, разряд, клуб).
    var info: Athlete? = nil
    /// Промежуточные отсечки датчиков (t1, t2, …), секунды — в порядке номеров.
    var splits: [Double]? = nil
    /// Результат записан по сообщению пульта (строка датчика не дошла).
    var fromPult: Bool? = nil
    /// Ролик финиша (имя файла в Documents/FinishVideos), если телефон стоял на финише.
    var video: String? = nil
    /// Соревнование и номер попытки в нём (у тренировочных результатов — nil).
    var competition: UUID? = nil
    var run: Int? = nil
    /// Дисквалификация: результат заменён на «DSQ», здесь — исходное время (чтобы можно было отменить).
    var dsqFrom: String? = nil
    /// Причина дисквалификации: «Пропуск ворот 12», «Фальстарт» …
    var dsqReason: String? = nil
    /// Изменено судьёй вручную (номер, время или статус); `manualFrom` — как было до первой правки: «№ 012 · 31.479».
    var manual: Bool? = nil
    var manualFrom: String? = nil
    /// Резервное время забега по часам телефона (от сообщения датчика о старте до финиша), секунды.
    var backup: Double? = nil
    /// Номер под сомнением: «пульт дал № 012» или «старт по времени не найден — взят первый на трассе».
    var bibCheck: String? = nil
    /// Финиш уже совмещён со своей парой (строка датчика ↔ сообщение пульта): второй раз не совмещается.
    var paired: Bool? = nil
    /// История ручных правок: когда, кто, что было и что стало (номер, время, DSQ, перезаезд).
    var history: [ResultChange]? = nil
    /// Принят с другого телефона («Сохранить к себе» вне своей тренировки): не свой заезд — не продлевает и не
    /// открывает свою тренировку и не попадает в вопрос «начать с них новую тренировку?» (проверка 09.12.2026).
    /// Своя копия его не ставит.
    var imported: Bool? = nil
    /// Параллель: оба времени заезда и разница, одна и та же строка у дорожек этого заезда.
    var heatNote: String? = nil

    var isManual: Bool { manual == true }

    /// «t1 12.340 · t2 25.110»
    var splitsText: String? {
        guard let splits, !splits.isEmpty else { return nil }
        return splits.enumerated().map { "t\($0.offset + 1) " + TimeParser.format($0.element) }.joined(separator: " · ")
    }

    var name: String? { info?.name }
    var group: String? { info?.group }

    /// «№ 007 · Иванов Пётр» или «№ 007».
    var athleteLabel: String { BibLabel.full(athlete, name) }

    var isFromBridgeLog: Bool { fromBridgeLog == true }

    var isDemo: Bool { demo == true }

    /// Демо с настоящими не смешивается (09.12.2026): есть настоящие результаты — только они; одни демо — демо.
    /// Для табло, итога, мест и страницы родителей.
    static func withoutDemoIfReal(_ items: [RaceResult]) -> [RaceResult] {
        items.contains { !$0.isDemo } ? items.filter { !$0.isDemo } : items
    }

    /// Для табло на экране (09.12.2026): демо и настоящие не смешиваются, показан тот вид, каким был последний
    /// результат — включили «Демо» без моста посреди тренировки, на табло демо; вернулись к настоящим — они.
    static func sameKindAsLatest(_ items: [RaceResult]) -> [RaceResult] {
        guard let last = items.max(by: { $0.date < $1.date }) else { return items }
        return items.filter { $0.isDemo == last.isDemo }
    }

    /// Только вид гонки последнего результата — где вид не выбран, а места считаются (табло сессии тренеров).
    static func latestModeOnly(_ items: [RaceResult]) -> [RaceResult] {
        guard let last = items.max(by: { $0.date < $1.date }) else { return items }
        return items.filter { $0.mode == last.mode }
    }
}

/// Условия тренировки: трасса, погода, снег, мазь — для протокола и сравнения дней.
struct TrainingConditions: Codable, Equatable {
    var track = ""
    var weather = ""
    var temperature = ""
    var wax = ""
    var note = ""

    var isEmpty: Bool { [track, weather, temperature, wax, note].allSatisfy { $0.trimmingCharacters(in: .whitespaces).isEmpty } }

    /// «Трасса: …; Погода: …; Температура: …; Мазь: …; …» — для протоколов.
    var summary: String {
        [("Трасса", track), ("Погода и снег", weather), ("Температура", temperature), ("Мазь / подготовка", wax), ("Заметка", note)]
            .map { ($0.0, $0.1.trimmingCharacters(in: .whitespacesAndNewlines)) }
            .filter { !$0.1.isEmpty }
            .map { "\($0.0): \($0.1)" }
            .joined(separator: "; ")
    }
}

/// Протокол результатов: сохраняется на телефоне и выгружается в CSV.
/// Границы тренировок (09.12.2026): какой тренировке принадлежит момент. За день бывает несколько тренировок
/// на разных склонах — утром один, вечером другой, — и время разных тренировок не сравнивается нигде: ни на
/// финише, ни в «Протоколе», ни в прогрессе по сезону. Другой день — тоже другая трасса: тренировка, которую
/// забыли закончить вечером, назавтра сравнивается только в пределах дня. Вне тренировок (до начала, после
/// «Закончить», старые результаты) — промежутки между тренировками внутри дня. Тренировки до 09.12.2026 не
/// записаны: их результаты делятся только по дням, как раньше.
struct TrainingBounds {
    enum Key: Hashable {
        /// Тренировка (по её началу) в этот день.
        case training(Date, day: Date)
        /// Вне тренировок: день и конец тренировки, после которой (nil — до первой тренировки дня).
        case outside(day: Date, after: Date?)

        var day: Date {
            switch self { case .training(_, let d), .outside(let d, _): return d }
        }
        /// Начало тренировки (nil — вне тренировок).
        var trainingStart: Date? {
            if case .training(let s, _) = self { return s }
            return nil
        }
    }
    /// Записанные тренировки и законченная текущая, по началу. Идущая — отдельно (`currentStart`).
    private let spans: [ResultsStore.TrainingSpan]
    private let currentStart: Date?
    private let currentEnd: Date
    /// Самая длинная записанная тренировка: насколько назад искать содержащую момент (тренировку могли не
    /// закончить и на несколько дней — раньше поиск шёл только на 2 дня и терял её последние результаты).
    private let maxLength: TimeInterval

    init(past: [ResultsStore.TrainingSpan], currentStart: Date, currentEnd: Date?) {
        var all = past.filter { $0.start != currentStart && $0.end >= $0.start }
        if currentStart != .distantPast {
            self.currentStart = currentStart
            if let e = currentEnd, e >= currentStart { all.append(.init(start: currentStart, end: e)) }
        } else {
            self.currentStart = nil
        }
        self.currentEnd = currentEnd ?? .distantFuture
        spans = all.sorted { $0.start < $1.start }
        maxLength = spans.map { $0.end.timeIntervalSince($0.start) }.max() ?? 0
    }

    /// Без записанных тренировок — только по дням (как было до 09.12.2026).
    static let none = TrainingBounds(past: [], currentStart: .distantPast, currentEnd: nil)

    /// Последняя тренировка, начавшаяся не позже `d` (двоичный поиск: результатов и тренировок может быть тысячи).
    private func lastStarted(atOrBefore d: Date) -> Int? {
        var lo = 0, hi = spans.count - 1, found: Int? = nil
        while lo <= hi {
            let mid = (lo + hi) / 2
            if spans[mid].start <= d { found = mid; lo = mid + 1 } else { hi = mid - 1 }
        }
        return found
    }

    func key(_ d: Date, calendar: Calendar = .current) -> Key {
        let day = calendar.startOfDay(for: d)
        if let c = currentStart, d >= c, d <= currentEnd { return .training(c, day: day) }   // текущая — в приоритете
        guard let last = lastStarted(atOrBefore: d) else { return .outside(day: day, after: nil) }
        // Назад по тренировкам, которые могут содержать `d` или кончиться в этот день до `d`: позднее начавшаяся
        // в приоритете; если ни одна не содержит — после какой тренировки этого дня (самый поздний конец до `d`).
        let horizon = day.addingTimeInterval(-maxLength)
        var after: Date? = nil
        var j = last
        while j >= 0, spans[j].start >= horizon {
            let t = spans[j]
            if t.end >= d { return .training(t.start, day: day) }
            if t.end >= day { after = Swift.max(after ?? t.end, t.end) }
            j -= 1
        }
        return .outside(day: day, after: after)
    }

    /// Одна и та же тренировка в один и тот же день (или один промежуток вне тренировок).
    func same(_ a: Date, _ b: Date, calendar: Calendar = .current) -> Bool {
        key(a, calendar: calendar) == key(b, calendar: calendar)
    }

    /// Начало и конец тренировки по ключу (конец идущей — nil).
    func span(_ key: Key) -> (start: Date, end: Date?)? {
        guard let s = key.trainingStart else { return nil }
        if s == currentStart, currentEnd == .distantFuture { return (s, nil) }
        guard let t = spans.first(where: { $0.start == s }) else { return nil }
        return (t.start, t.end)
    }

    /// Ключ для прогресса по сезону: «ГГГГ-ММ-ДД ЧЧ:ММ:СС» — день результата (страница родителей берёт из него
    /// день) и время начала тренировки, или «… ЧЧ:ММ:СС~» — вне тренировок после конца тренировки. Сортируется
    /// по времени. Без форматтеров: ключ считается для каждого результата (тысячи раз на экран).
    func seasonKey(_ d: Date, calendar: Calendar = .current) -> String {
        var g = Calendar(identifier: .gregorian)
        g.timeZone = calendar.timeZone
        func ymd(_ x: Date) -> String {
            let c = g.dateComponents([.year, .month, .day], from: x)
            return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
        }
        func hms(_ x: Date) -> String {
            let c = g.dateComponents([.hour, .minute, .second], from: x)
            return String(format: "%02d:%02d:%02d", c.hour ?? 0, c.minute ?? 0, c.second ?? 0)
        }
        switch key(d, calendar: calendar) {
        case .training(let s, let day):
            // Тренировка начата в другой день (через полночь, не закончили) — время её начала, но день — этот.
            return ymd(day) + " " + (calendar.isDate(s, inSameDayAs: day) ? hms(s) : "00:00:00")
        case .outside(let day, let after):
            return ymd(day) + " " + (after.map { hms($0) } ?? "00:00:00") + "~"
        }
    }

    /// Части дня по порядку: тренировки и промежутки вне тренировок, в которых есть результаты.
    func parts(of day: Date, in items: [RaceResult], calendar: Calendar = .current) -> [Key] {
        var seen: [Key: Date] = [:]
        for r in items where calendar.isDate(r.date, inSameDayAs: day) {
            let k = key(r.date, calendar: calendar)
            seen[k] = Swift.min(seen[k] ?? r.date, r.date)
        }
        return seen.sorted { $0.value < $1.value }.map(\.key)
    }

    /// «Тренировка 9:00–11:00», «Тренировка с 18:00», «Тренировка с 08.12 18:00» (идёт со вчера),
    /// «Вне тренировок, после 11:00».
    func title(_ key: Key, calendar: Calendar = .current) -> String {
        // Григорианский календарь: даты «dd.MM» в подписи — как во всём приложении, при любом календаре телефона.
        var g = Calendar(identifier: .gregorian); g.timeZone = calendar.timeZone
        let f = DateFormatter(); f.locale = Locale(identifier: "ru_RU"); f.calendar = g
        f.timeZone = calendar.timeZone; f.dateFormat = "H:mm"
        let df = DateFormatter(); df.locale = Locale(identifier: "ru_RU"); df.calendar = g
        df.timeZone = calendar.timeZone; df.dateFormat = "dd.MM H:mm"
        func at(_ x: Date) -> String { calendar.isDate(x, inSameDayAs: key.day) ? f.string(from: x) : df.string(from: x) }
        switch key {
        case .training(let s, _):
            if let t = span(key), let e = t.end { return "Тренировка \(at(s))–\(at(e))" }
            return "Тренировка с \(at(s))"
        case .outside(_, let after):
            return after.map { "Вне тренировок, после \(at($0))" } ?? "Вне тренировок"
        }
    }
}

final class ResultsStore: ObservableObject {
    @Published private(set) var items: [RaceResult] = [] { didSet { revision &+= 1 } }
    /// Лента «Не в зачёт»: импульс не сел на номер. Не входит в места и табло.
    @Published private(set) var uncounted: [UncountedFinish] = []
    /// Момент предыдущего годного финиша этого канала — для блока 5 с. Между запусками не хранится.
    private(set) var lastValidFinish: Date?
    /// Растёт при каждом изменении результатов — ключ кэша экранов («Протокол» считает части дня один раз).
    private(set) var revision = 0

    private let fileURL: URL

    /// Начало текущей тренировки: табло и протокол на экранах гонки показывают результаты с этого момента.
    /// Прошлые тренировки остаются в истории («Ещё» → «Статистика»).
    @Published private(set) var trainingStart: Date
    /// Когда тренировка закончилась: кнопкой «Закончить тренировку» или сама (nil — идёт или не начиналась).
    @Published private(set) var trainingEnd: Date?
    private let defaults: UserDefaults
    static let trainingKey = "training.start"
    static let trainingEndKey = "training.end"
    static let pastTrainingsKey = "training.past"

    /// Начало и конец тренировки.
    struct TrainingSpan: Codable, Equatable { let start: Date; let end: Date }
    /// Прошлые тренировки (09.12.2026): за день их может быть несколько на разных склонах — утром один, вечером
    /// другой, и время разных тренировок не сравнивается. Тренировки до этой версии здесь не записаны.
    @Published private(set) var pastTrainings: [TrainingSpan] = []

    /// Тренировка начата и ещё не закончена.
    var isTrainingActive: Bool { trainingStart != .distantPast && trainingEnd == nil }

    /// Попадает ли момент в текущую (или последнюю законченную) тренировку.
    func inCurrentTraining(_ date: Date) -> Bool {
        date >= trainingStart && (trainingEnd.map { date <= $0 } ?? true)
    }

    /// Результаты, пришедшие после окончания тренировки (датчик продолжал работать).
    var afterEndCount: Int {
        guard let end = trainingEnd else { return 0 }
        return items.filter { $0.date > end }.count
    }

    /// Откуда брать имя и группу по номеру (список спортсменов). Задаётся при запуске приложения.
    var lookup: ((Int) -> Athlete?)?

    // MARK: Условия тренировки (по тренировкам; раньше — по дням)
    @Published private(set) var conditionsByDay: [String: TrainingConditions] = [:]
    static let conditionsKey = "training.conditions"

    static func dayKey(_ date: Date) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: date)
    }

    /// Условия — на тренировку, а не на день (09.12.2026): утром склон A, вечером склон B, и вечерняя запись не
    /// затирает утреннюю. Ключи: тренировка — «ГГГГ-ММ-ДД|начало» (день — день её части: забытую тренировку
    /// условия тоже делят по дням); вне тренировок после тренировки — «ГГГГ-ММ-ДД|после|конец»; до первой
    /// тренировки дня — «ГГГГ-ММ-ДД».
    func conditionsKey(for date: Date) -> String {
        switch bounds.key(date) {
        case .training(let s, let day): return Self.dayKey(day) + "|" + String(Int(s.timeIntervalSince1970))
        case .outside(let day, let after?): return Self.dayKey(day) + "|после|" + String(Int(after.timeIntervalSince1970))
        case .outside(let day, nil): return Self.dayKey(day)
        }
    }

    /// Дни, у которых условия записаны «на день» прежними версиями (до 09.12.2026): только для них запись дня —
    /// запасная для тренировок того дня. Новые записи «на день» к тренировкам не подставляются.
    private(set) var legacyConditionDays: Set<String> = []
    static let legacyConditionDaysKey = "training.conditions.legacyDays"

    func conditions(for date: Date) -> TrainingConditions {
        if let c = conditionsByDay[conditionsKey(for: date)] { return c }
        let k = bounds.key(date)
        if k.trainingStart != nil, legacyConditionDays.contains(Self.dayKey(k.day)), let c = conditionsByDay[Self.dayKey(k.day)] {
            return c
        }
        return TrainingConditions()
    }

    func setConditions(_ c: TrainingConditions, for date: Date) {
        conditionsByDay[conditionsKey(for: date)] = c.isEmpty ? nil : c
        defaults.set(try? JSONEncoder().encode(conditionsByDay), forKey: Self.conditionsKey)
    }

    /// Результаты из общей сессии другого тренера: добавить те, которых ещё нет (по id), в порядке времени.
    /// Возвращает число добавленных.
    /// `markImported` — принятые с другого телефона («Сохранить к себе» без вашей тренировки); своя копия и
    /// результаты, которые тренер сам принял в свою тренировку, остаются своими (проверка 09.12.2026).
    /// `keepOwn` — какие из принятых всё же свои: при «Сохранить к себе» только те, что внутри своей тренировки
    /// (окно подтверждения называет только её — проверка 09.12.2026: свои становились и чужие после её конца).
    /// Своя копия (`markImported: false`) снимает пометку «принятый», которую её же результаты получили по ошибке
    /// (сборка 9aa95a6 помечала восстановленные из своей копии), — если в копии они не помечены.
    @discardableResult
    func importShared(_ list: [RaceResult], markImported: Bool = true, keepOwn: ((RaceResult) -> Bool)? = nil) -> Int {
        let have = Set(items.map(\.id))
        if !markImported {
            let ownInCopy = Set(list.filter { $0.imported != true }.map(\.id))
            var fixed = false
            for i in items.indices where items[i].imported == true && ownInCopy.contains(items[i].id) {
                items[i].imported = nil
                fixed = true
            }
            if fixed { save() }
        }
        let new = list.filter { !have.contains($0.id) }.map { r -> RaceResult in
            var r = r
            if markImported, !(keepOwn?(r) ?? false) { r.imported = true }
            return r
        }
        guard !new.isEmpty else { return 0 }
        items = (items + new).sorted { $0.date > $1.date }
        save()
        return new.count
    }

    /// Номер попытки для нового результата спортсмена в соревновании: первая незанятая.
    /// Обычно это «сколько уже есть + 1», но после перезаезда или удаления освобождается именно та попытка.
    private func nextRun(_ cid: UUID, bib: Int, except id: RaceResult.ID) -> Int {
        let taken = Set(items.filter { $0.competition == cid && $0.athlete == bib && $0.id != id }.compactMap(\.run))
        var n = 1
        while taken.contains(n) { n += 1 }
        return n
    }

    /// Перезаезд: попытка не засчитывается. Результат выходит из протокола соревнования (в журнале остаётся
    /// с пометкой), спортсмен снова ждёт старта в этой попытке, а его новый результат получит её номер.
    func markRerun(_ id: RaceResult.ID) {
        guard let i = items.firstIndex(where: { $0.id == id }), items[i].competition != nil else { return }
        let run = items[i].run
        items[i].competition = nil
        items[i].run = nil
        if items[i].manualFrom == nil {
            items[i].manualFrom = "перезаезд: попытка" + (run.map { " \($0)" } ?? "") + " соревнования не засчитана"
        }
        logChange(i, "перезаезд: попытка" + (run.map { " \($0)" } ?? "") + " не засчитана")
        save()
    }

    // MARK: Копии и перенос данных

    /// Страховочная копия результатов за день (делается сама при первом запуске в этот день).
    struct AutoBackup: Identifiable {
        let url: URL
        let title: String
        /// День копии, ГГГГММДД — по нему же ищется копия списков спортсменов.
        let day: String
        var id: URL { url }
    }

    var autoBackups: [AutoBackup] {
        let prefix = fileURL.deletingPathExtension().lastPathComponent + "-backup-"
        let dir = fileURL.deletingLastPathComponent()
        let names = ((try? FileManager.default.contentsOfDirectory(atPath: dir.path)) ?? [])
            .filter { $0.hasPrefix(prefix) && $0.hasSuffix(".json") }
            .sorted(by: >)
        return names.map { name in
            let d = String(name.dropFirst(prefix.count).dropLast(5))     // ГГГГММДД
            let title = d.count == 8 ? "\(d.suffix(2)).\(d.dropFirst(4).prefix(2)).\(d.prefix(4))" : d
            return AutoBackup(url: dir.appendingPathComponent(name), title: title, day: d)
        }
    }

    /// Сколько результатов из копии ещё нет в приложении.
    func newCount(in list: [RaceResult]) -> Int {
        let have = Set(items.map(\.id))
        return list.filter { !have.contains($0.id) }.count
    }

    /// Условия тренировок из копии — только для ключей, где своих записей нет; свои не перезаписываются.
    func mergeConditions(_ other: [String: TrainingConditions], legacyDays: Set<String>? = nil) {
        var changed = false
        // Записи «на день» прежних версий из копии остаются запасными для тренировок того дня и на этом телефоне
        // (проверка 09.12.2026: после переноса они пропадали). Какие записи копии прежние — решает копия
        // (`BackupBundle.legacyDays`); nil — прежних нет.
        let incomingLegacy = legacyDays ?? []
        // Только дни, запись которых есть в копии, и не те, где у этого телефона своя запись «на день» этой версии:
        // она к тренировкам не подставляется (вариант «а»), и копия этого не меняет.
        let newLegacy = incomingLegacy.subtracting(legacyConditionDays).filter { other[$0] != nil && conditionsByDay[$0] == nil }
        if !newLegacy.isEmpty {
            legacyConditionDays.formUnion(newLegacy)
            defaults.set(Array(legacyConditionDays), forKey: Self.legacyConditionDaysKey)
        }
        // Своя тренировка, начатая в пределах 15 минут от тренировки другого телефона, — та же тренировка:
        // условия кладутся и в неё (у двух телефонов «Новая тренировка» нажата не в одну секунду). Никогда — «на
        // день»: запись дня к тренировкам не подставляется. Сначала точные ключи, потом сопоставленные.
        let own = pastTrainings.map(\.start) + (trainingStart == .distantPast ? [] : [trainingStart])
        var mapped: [(key: String, c: TrainingConditions)] = []
        for (key, c) in other.sorted(by: { $0.key < $1.key }) where !c.isEmpty {
            if conditionsByDay[key] == nil { conditionsByDay[key] = c; changed = true }
            let parts = key.split(separator: "|", omittingEmptySubsequences: false)
            guard parts.count == 2, let epoch = Double(parts[1]) else { continue }
            let start = Date(timeIntervalSince1970: epoch)
            let near = own.filter { abs($0.timeIntervalSince(start)) <= 15 * 60 }
            guard let mine = near.min(by: { abs($0.timeIntervalSince(start)) < abs($1.timeIntervalSince(start)) }) else { continue }
            let local = String(parts[0]) + "|" + String(Int(mine.timeIntervalSince1970))
            if local != key { mapped.append((local, c)) }
        }
        for m in mapped where conditionsByDay[m.key] == nil { conditionsByDay[m.key] = m.c; changed = true }
        if changed { defaults.set(try? JSONEncoder().encode(conditionsByDay), forKey: Self.conditionsKey) }
    }

    /// К чему относятся условия «сейчас»: идущая тренировка (её сегодняшняя часть); тренировка закончена сегодня —
    /// она; иначе — сегодняшний день. Условия дня в следующую тренировку не переходят.
    var currentDay: Date {
        // Тренировка идёт — её сегодняшняя часть; закончена сегодня — она (решение Алексея 09.12.2026, вариант «а»:
        // условия на вечер вписываются после «Новая тренировка»); иначе — сегодняшний день.
        if isTrainingActive { return Date() }
        // Закончена сегодня — её последний результат: тренировка шла за полночь — условия туда, где её результаты,
        // а не в пустую ночную часть (проверка 09.12.2026).
        if trainingStart != .distantPast, let end = trainingEnd, Calendar.current.isDateInToday(end) {
            return currentItems.map(\.date).max() ?? end
        }
        return Date()
    }

    /// Началась новая тренировка (задаётся при запуске приложения): цели дня переходят в неё.
    var onTrainingStart: ((Date) -> Void)?

    /// Идёт соревнование — его id (результат получит соревнование и номер попытки спортсмена).
    var competitionTag: (() -> UUID?)?

    private func fillName(_ r: inout RaceResult) {
        r.info = r.athlete.flatMap { lookup?($0) }
        // Запись старше начала соревнования (догруженная из журнала моста вчерашняя) — не его попытка (09.12.2026):
        // иначе она получала бы номер попытки 1, а настоящая первая — 2. Соревнование начинает свою тренировку.
        // Демо-финиш (кнопка «Демо» без моста) — не попытка соревнования.
        if r.competition == nil, !r.isDemo, let cid = competitionTag?(), let bib = r.athlete, r.date >= trainingStart {
            r.competition = cid
            r.run = nextRun(cid, bib: bib, except: r.id)
        }
    }

    /// Дисквалифицировать результат (DSQ) или снять дисквалификацию.
    func toggleDSQ(_ id: RaceResult.ID) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        if let original = items[i].dsqFrom {
            items[i].text = original
            items[i].dsqFrom = nil
            items[i].dsqReason = nil
        } else {
            items[i].dsqFrom = items[i].text
            items[i].text = "DSQ"
        }
        save()
    }

    init(fileURL: URL? = nil, defaults: UserDefaults = .standard) {
        self.fileURL = fileURL ?? FileManager.default
            .urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("results.json")
        self.defaults = defaults
        trainingStart = defaults.object(forKey: Self.trainingKey) as? Date ?? .distantPast
        trainingEnd = defaults.object(forKey: Self.trainingEndKey) as? Date
        if let data = defaults.data(forKey: Self.pastTrainingsKey),
           let p = try? JSONDecoder().decode([TrainingSpan].self, from: data) {
            pastTrainings = p
        }
        if let data = defaults.data(forKey: Self.conditionsKey),
           let c = try? JSONDecoder().decode([String: TrainingConditions].self, from: data) {
            conditionsByDay = c
        }
        autoEndedAt = defaults.object(forKey: Self.autoEndedKey) as? Date
        afterEndDismissed = defaults.object(forKey: Self.afterEndDismissedKey) as? Date
        // Отметка «Не надо» из будущего (часы моста убежали в прежней сборке) прятала бы настоящие заезды.
        // Обрезается до «сейчас», а не стирается: отклонённое остаётся отклонённым.
        if let d = afterEndDismissed, d > Date().addingTimeInterval(Self.clockSlack) {
            afterEndDismissed = Date()
            defaults.set(afterEndDismissed, forKey: Self.afterEndDismissedKey)
        }
        dismissedIDs = Set((defaults.stringArray(forKey: Self.dismissedIDsKey) ?? []).compactMap(UUID.init(uuidString:)))
        dismissedRiders = defaults.array(forKey: Self.dismissedRidersKey) as? [Int] ?? []
        verifiedUntil = defaults.object(forKey: Self.verifiedUntilKey) as? Date
        trainingStarts = defaults.array(forKey: Self.trainingStartsKey) as? [Date] ?? []
        // Один раз запомнить дни с записями «на день» прежних версий (запасные для тренировок того дня).
        if let saved = defaults.stringArray(forKey: Self.legacyConditionDaysKey) {
            legacyConditionDays = Set(saved)
        } else {
            legacyConditionDays = Set(conditionsByDay.keys.filter { !$0.contains("|") })
            defaults.set(Array(legacyConditionDays), forKey: Self.legacyConditionDaysKey)
        }
        load()
        loadDeleted()
        if let data = defaults.data(forKey: Self.uncountedKey),
           let list = try? JSONDecoder().decode([UncountedFinish].self, from: data) {
            uncounted = list
        }
    }

    // MARK: Удалённые результаты

    /// Что удалено: номер записи журнала моста (если уже был), исходная строка датчика и момент финиша.
    /// Удаление раньше не оставляло следа, и проверка «эта запись уже есть» (`hasBridgeSeq`) переставала её находить:
    /// «Загрузить всю историю с моста» или поздний «@logged» вносили удалённую строку снова, хотя на экране сказано,
    /// что восстановить нельзя (аудит 09.12.2026).
    struct DeletedLine: Codable, Equatable {
        var seq: Int?
        var text: String
        var dsqFrom: String?
        var manualFrom: String?
        var raw: Double?
        var date: Date
        /// Строка журнала, по которой удалённый без номера узнан и получил номер записи: «Загрузить всю историю»
        /// принесёт ту же запись с тем же номером и этой строкой (у финиша пульта своя строка — «28.482»).
        var logText: String? = nil
    }
    private(set) var deletedLines: [DeletedLine] = []
    static let deletedLimit = 5000
    private var deletedURL: URL { sibling("deleted") }

    private func loadDeleted() {
        guard let data = try? Data(contentsOf: deletedURL),
              let list = try? JSONDecoder().decode([DeletedLine].self, from: data) else { return }
        deletedLines = list
    }

    private func saveDeleted() {
        if let data = try? JSONEncoder().encode(deletedLines) { try? data.write(to: deletedURL, options: .atomic) }
    }

    /// Запомнить удаляемые результаты (демо — нет: их в журнале моста не бывает).
    private func rememberDeleted(_ removed: [RaceResult]) {
        let add = removed.filter { !$0.isDemo }.map {
            DeletedLine(seq: $0.bridgeSeq, text: $0.text.trimmingCharacters(in: .whitespaces),
                        dsqFrom: $0.dsqFrom, manualFrom: $0.manualFrom, raw: $0.rawSeconds, date: $0.date)
        }
        guard !add.isEmpty else { return }
        deletedLines.append(contentsOf: add)
        if deletedLines.count > Self.deletedLimit {
            deletedLines.sort { $0.date > $1.date }
            deletedLines.removeLast(deletedLines.count - Self.deletedLimit)
        }
        saveDeleted()
    }

    /// Запись журнала моста (или «@logged N строка») — удалённый результат: не вносить снова.
    /// Совпадение по номеру записи и строке; у результата, удалённого до того, как мост подтвердил запись, номера ещё
    /// нет — тогда по строке (или времени заезда) и моменту финиша ±2 мин, и номер записи запоминается.
    func wasDeleted(seq: Int, text: String, near date: Date?) -> Bool {
        let t = text.trimmingCharacters(in: .whitespaces)
        let sec = TimeParser.seconds(from: t)
        func sameText(_ d: DeletedLine) -> Bool {
            d.text == t || d.dsqFrom == t || (!t.isEmpty && (d.manualFrom?.hasSuffix(t) ?? false))
        }
        // По номеру записи — только точная строка. После «Очистить журнал» или с другим мостом номера идут заново:
        // если у записи есть дата, удалённый должен быть того же времени (±12 ч), иначе законную запись, пропущенную
        // вживую, молча отбросили бы (проверяющий 09.12.2026).
        if deletedLines.contains(where: { d in
            d.seq == seq && (sameText(d) || d.logText == t) && (date.map { abs(d.date.timeIntervalSince($0)) < 12 * 3600 } ?? true)
        }) { return true }
        guard let date else { return false }
        // Без номера — строка или время заезда (финиш пульта хранится с тысячными «31.482», в журнале — сотые
        // датчика «31.48»: допуск как в `consider`) и момент ±2 мин.
        guard let i = deletedLines.firstIndex(where: { d in
            guard d.seq == nil, abs(d.date.timeIntervalSince(date)) < 120 else { return false }
            if sameText(d) { return true }
            if let a = sec, let b = d.raw { return abs(a - b) < 0.02 }
            return false
        }) else { return false }
        deletedLines[i].seq = seq
        deletedLines[i].logText = t
        saveDeleted()
        return true
    }

    /// Что удалит «Удалить этот протокол» во вкладке «Протокол». Выбран день — показанные результаты.
    /// Текущая тренировка — вся она за все её дни (выбранного вида): список показывает тренировку, идущую с прошлого
    /// дня, только за последний день, а табло и родители — всю (аудит 09.12.2026). Если тренировку ни разу не начинали
    /// («Начать тренировку»), у неё нет начала и «текущая» значила бы всю историю — тогда только показанный день
    /// (проверяющий 09.12.2026).
    func protocolDeletion(current: Bool, shown: [RaceResult], mode: String?) -> [RaceResult] {
        guard current, trainingStart != .distantPast else { return shown }
        // Скрытые демо (или настоящие) при показанных других не удаляются — только тот вид, что на экране.
        let kinds = Set(shown.map(\.isDemo))
        // «Все виды» без служебных записей на экране — журнал моста и копии наблюдателя не удаляются: их в таблице
        // не было (проверка 09.12.2026: «Удалить 3» при двух показанных).
        let service = mode == nil && !shown.contains { Self.serviceModes.contains($0.mode) }
        return items.filter { inCurrentTraining($0.date) && (mode == nil || $0.mode == mode)
            && (kinds.isEmpty || kinds.contains($0.isDemo)) && !(service && Self.serviceModes.contains($0.mode)) }
    }

    /// Пояснение в окне удаления, если удалится больше, чем видно: с какого дня тренировка и за сколько дней.
    func trainingSpanNote(current: Bool, deletable: [RaceResult], shown: [RaceResult], calendar: Calendar = .current) -> String {
        guard current, deletable.count > shown.count else { return "" }
        let days = Set(deletable.map { calendar.startOfDay(for: $0.date) })
        let f = DateFormatter(); f.locale = Locale(identifier: "ru_RU"); f.dateFormat = "d MMMM"
        let first = deletable.map(\.date).min() ?? trainingStart
        let n = days.count
        let word = (n % 10 == 1 && n % 100 != 11) ? "день" : ((2...4).contains(n % 10) && !(12...14).contains(n % 100)) ? "дня" : "дней"
        let verb = trainingEnd == nil ? "идёт" : "шла"
        return "Тренировка \(verb) с \(f.string(from: first)) — удалятся результаты за все её дни (\(n) \(word)), не только показанный. "
    }

    /// Результаты текущей тренировки.
    var currentItems: [RaceResult] { items.filter { inCurrentTraining($0.date) } }

    /// Результаты прошлых тренировок.
    var previousCount: Int { items.count - currentItems.count }

    /// Начать новую тренировку; при желании — удалить все прошлые результаты.
    func startNewTraining(deletePrevious: Bool, now: Date = Date()) {
        if deletePrevious {
            rememberDeleted(items)
            items.removeAll()
            save()
        }
        // Новая тренировка поверх идущей — прошлая кончилась сейчас.
        if trainingStart != .distantPast {
            rememberTraining(TrainingSpan(start: trainingStart, end: Swift.max(trainingEnd ?? now, trainingStart)))
        }
        // Цели, заданные сегодня до тренировки (на день), переходят в неё — а не пропадают на старте.
        onTrainingStart?(now)
        trainingStart = now
        defaults.set(now, forKey: Self.trainingKey)
        trainingEnd = nil
        defaults.removeObject(forKey: Self.trainingEndKey)
        autoEndedAt = nil
        defaults.removeObject(forKey: Self.autoEndedKey)
        afterEndDismissed = nil
        defaults.removeObject(forKey: Self.afterEndDismissedKey)
        dismissedIDs = []
        defaults.removeObject(forKey: Self.dismissedIDsKey)
        dismissedRiders = []
        defaults.removeObject(forKey: Self.dismissedRidersKey)
        setVerified(nil)
        trainingStarts = []
        defaults.removeObject(forKey: Self.trainingStartsKey)
        clearUncounted()
    }

    /// Закончить текущую тренировку. Её результаты остаются «последней тренировкой».
    /// `auto` — закончена сама: 2 часа без стартов и финишей (предложение Алексея 09.12.2026); конец — последний заезд.
    func endTraining(now: Date = Date(), auto: Bool = false) {
        guard isTrainingActive else { return }
        // Часы телефона ушли назад раньше начала — конец не раньше начала, иначе тренировка не запишется.
        let end = Swift.max(now, trainingStart)
        trainingEnd = end
        defaults.set(end, forKey: Self.trainingEndKey)
        rememberTraining(TrainingSpan(start: trainingStart, end: end))
        autoEndedAt = auto ? end : nil
        if auto { defaults.set(end, forKey: Self.autoEndedKey) } else { defaults.removeObject(forKey: Self.autoEndedKey) }
    }

    /// Тренировка закончилась сама (без заездов 2 часа) — когда; nil — закончили кнопкой или она идёт.
    @Published private(set) var autoEndedAt: Date?
    static let autoEndedKey = "training.autoEnded"
    /// Сколько без стартов и финишей тренировка идёт, прежде чем закончиться сама.
    static let idleLimit: TimeInterval = 2 * 3600

    /// Запас на расхождение часов: записи «из будущего» дальше него не считаются стартами и финишами — часы моста
    /// или телефона убежали вперёд (проверка 09.12.2026: такая запись закрывала тренировку каждую минуту).
    static let clockSlack: TimeInterval = 5 * 60

    /// Конец непрерывной работы тренировки: от её начала по стартам и финишам, пока перерыв между ними не больше
    /// 2 часов. `broken` — после перерыва больше 2 часов заезды были (обед, вечер на другом склоне): они уже не эта
    /// тренировка (решение Алексея 09.12.2026). Старты и финиши раньше начала и «из будущего» не считаются.
    static func activeUntil(start: Date, activities: [Date], now: Date = .distantFuture,
                            limit: TimeInterval = idleLimit) -> (end: Date, broken: Bool) {
        var end = start
        let latest = now == .distantFuture ? now : now.addingTimeInterval(clockSlack)
        for a in activities.filter({ $0 >= start && $0 <= latest }).sorted() {
            if a.timeIntervalSince(end) > limit { return (end, true) }
            end = a
        }
        return (end, false)
    }

    /// Старты и финиши результатов: финиш и старт (финиш минус время заезда) — пауза 1 ч 59 мин и заезд после неё
    /// не рвут тренировку (проверка 09.12.2026: старт забывался после финиша).
    /// Время заезда берётся исходное (после DSQ — то, что было), и только правдоподобное — до 30 минут: случайный
    /// сигнал датчика с «временем» 1:55 не склеивает утро с вечером (проверка 09.12.2026).
    static func activityDates(_ list: [RaceResult]) -> [Date] {
        list.flatMap { r -> [Date] in
            let raw = r.dsqFrom.flatMap { TimeParser.seconds(from: $0) } ?? r.rawSeconds
            guard let s = raw, s > 0, s <= maxRunForStart else { return [r.date] }
            return [r.date, r.date.addingTimeInterval(-s)]
        }
    }
    static let maxRunForStart: TimeInterval = 30 * 60

    /// Старты и финиши СВОИХ заездов тренировки: без принятых с других телефонов и без демо, если есть настоящие
    /// (демо не продлевает настоящую тренировку — проверка 09.12.2026).
    static func ownActivityDates(_ list: [RaceResult]) -> [Date] {
        let own = list.filter { $0.imported != true }
        let real = own.filter { !$0.isDemo }
        return activityDates(real.isEmpty ? own : real)
    }

    /// До какого момента идущая тренировка уже точно шла без перерыва больше 2 ч: раньше него она сама не
    /// кончается, даже если потом заезд, который её связывал, изменился (DSQ) или перезапуск забыл старт —
    /// проверка 09.12.2026: тренировку обрезало задним числом. Удаление заезда и «Не стартовал» её опускают
    /// (`recheckVerified`), удаление всех результатов идущей тренировки и снятие с трассы «Сбросом» — нет.
    @Published private(set) var verifiedUntil: Date?
    static let verifiedUntilKey = "training.verifiedUntil"

    /// Заезд удалили или спортсмена убрали «Не стартовал» — отметка «шла без перерыва до…» опускается до конца
    /// непрерывной цепочки от начала тренировки по оставшимся своим заездам и запомненным стартам: удалённый ложный
    /// сигнал не склеивает утро с вечером, даже если его удалили уже после вечерних заездов (проверка 09.12.2026).
    /// `dropStarts` — старты убранного «Не стартовал» (нажатие и пересечение калитки): они из цепочки уходят. Старты снятых «Сбросом» или «Убрать с трассы»
    /// остаются — они держали тренировку (датчик не работал; проверка 10.12.2026).
    func recheckVerified(dropStarts: [Date] = []) {
        if trainingStarts.contains(where: { dropStarts.contains($0) }) {
            trainingStarts.removeAll { dropStarts.contains($0) }
            defaults.set(trainingStarts, forKey: Self.trainingStartsKey)
        }
        guard isTrainingActive, let v = verifiedUntil else { return }
        let acts = (Self.ownActivityDates(currentItems) + trainingStarts).filter { $0 <= v }
        let chain = Self.activeUntil(start: trainingStart, activities: acts)
        if chain.end < v { setVerified(Swift.max(chain.end, trainingStart)) }
    }

    /// Старты своей идущей тренировки (не демо): держат её наравне с финишами и после того, как спортсмена убрали
    /// с трассы без результата. Очищаются новой тренировкой.
    private(set) var trainingStarts: [Date] = []
    static let trainingStartsKey = "training.starts"

    /// Запомнить старты тех, кто на трассе (идущая тренировка, не раньше её начала и не «из будущего»).
    func noteStarts(_ starts: [Date], now: Date = Date()) {
        guard isTrainingActive else { return }
        let fresh = starts.filter { $0 >= trainingStart && $0 <= now.addingTimeInterval(Self.clockSlack) && !trainingStarts.contains($0) }
        guard !fresh.isEmpty else { return }
        trainingStarts = Array((trainingStarts + fresh).sorted().suffix(2000))
        defaults.set(trainingStarts, forKey: Self.trainingStartsKey)
    }

    private func setVerified(_ d: Date?) {
        verifiedUntil = d
        if let d { defaults.set(d, forKey: Self.verifiedUntilKey) } else { defaults.removeObject(forKey: Self.verifiedUntilKey) }
    }

    /// Закончить тренировку самой: 2 часа не было ни стартов, ни финишей — или после такого перерыва заезды
    /// пошли снова (телефон был в кармане, проверка не успела). Конец — последний заезд перед перерывом; поздние
    /// заезды остаются после конца, и плашка предлагает начать с них новую тренировку. true — закончена.
    @discardableResult
    /// `raiseFloor` — поднимать отметку «шла без перерыва до…»: не в тренировке из одного демо, иначе демо потом
    /// продлевало бы настоящую (проверка 09.12.2026).
    func endIfIdle(activities: [Date], allowed: Bool, now: Date = Date(), raiseFloor: Bool = true) -> Bool {
        guard allowed, isTrainingActive else { return false }
        let floor = Swift.max(trainingStart, verifiedUntil ?? trainingStart)
        let chain = Self.activeUntil(start: floor, activities: activities, now: now)
        guard chain.broken || now.timeIntervalSince(chain.end) > Self.idleLimit else {
            if raiseFloor, chain.end > (verifiedUntil ?? .distantPast) { setVerified(chain.end) }
            return false
        }
        endTraining(now: chain.end, auto: true)
        return true
    }

    /// Свои результаты после конца тренировки, закончившейся самой: не демо, не соревнование, не внутри другой
    /// записанной тренировки (чужие из «Сохранить к себе» и копии — не наши заезды), не «из будущего».
    private func ownAfterAutoEnd(now: Date, includeService: Bool) -> [RaceResult] {
        guard autoEndedAt != nil, !isTrainingActive, let end = trainingEnd else { return [] }
        let b = bounds, latest = now.addingTimeInterval(Self.clockSlack)
        return items.filter { r in
            guard r.date > end, r.date <= latest, !r.isDemo, r.competition == nil, r.imported != true else { return false }
            if !includeService, Self.serviceModes.contains(r.mode) { return false }
            if case .training = b.key(r.date) { return false }
            return true
        }
    }

    /// Финиши пришли поздно (журнал моста после связи, телефон спал), а по времени они в пределах 2 часов от конца
    /// тренировки, закончившейся самой, — это та же тренировка: она продолжается (09.12.2026, вместо ожидания
    /// журнала). Заезды после настоящего перерыва больше 2 часов так не возвращаются — для них плашка.
    @discardableResult
    func reopenIfContinued(starts: [Date] = [], now: Date = Date()) -> Bool {
        guard let end = trainingEnd, autoEndedAt != nil, !isTrainingActive else { return false }
        let late = Self.activityDates(ownAfterAutoEnd(now: now, includeService: true)).filter { $0 > end }
            + starts.filter { $0 > end && $0 <= now.addingTimeInterval(Self.clockSlack) }
        guard let first = late.min(), first.timeIntervalSince(end) <= Self.idleLimit else { return false }
        // После конца записана чужая тренировка (принятая с другого телефона): поверх неё своя не продолжается —
        // чужие времена попали бы на табло (проверка 09.12.2026). Свои поздние заезды до её начала — продолжение
        // закончившейся: её конец сдвигается на них, она остаётся законченной (иначе они пропали бы из всего).
        if let foreign = pastTrainings.filter({ $0.start != trainingStart && $0.start > end }).map(\.start).min() {
            let chain = Self.activeUntil(start: end, activities: late.filter { $0 < foreign })
            guard chain.end > end else { return false }
            trainingEnd = chain.end
            defaults.set(chain.end, forKey: Self.trainingEndKey)
            autoEndedAt = chain.end   // надпись на плашке — новый конец (проверка 10.12.2026)
            defaults.set(chain.end, forKey: Self.autoEndedKey)
            storeTrainings(pastTrainings.filter { $0.start != trainingStart } + [TrainingSpan(start: trainingStart, end: chain.end)])
            return true
        }
        trainingEnd = nil
        defaults.removeObject(forKey: Self.trainingEndKey)
        storeTrainings(pastTrainings.filter { $0.start != trainingStart })
        autoEndedAt = nil
        defaults.removeObject(forKey: Self.autoEndedKey)
        // «Не надо» остаётся: если тренировка снова кончится раньше отклонённых заездов, вопрос о них не вернётся.
        setVerified(Swift.max(end, verifiedUntil ?? end))
        return true
    }

    /// После момента начинается другая записанная тренировка (принятая с другого телефона или копией): своя
    /// тренировка поверх неё не продолжается и задним числом не начинается — иначе забрала бы её результаты.
    private func recordedTrainingStarts(after d: Date, until: Date = .distantFuture) -> Bool {
        pastTrainings.contains { $0.start != trainingStart && $0.start > d && $0.start <= until }
    }

    /// Последняя серия заездов после автоматического конца (после последнего перерыва больше 2 ч), не отклонённая
    /// «Не надо»: её результаты, сколько на трассе и начало (первый старт или финиш серии). Старты — только тех, кто
    /// сейчас на трассе и стартовал недавно. Серия, которая начинается не дальше 2 ч от конца, — продолжение той же
    /// тренировки (она продолжится сама), её не предлагаем; серия не заходит за начало записанной чужой тренировки.
    func runsAfterAutoEnd(starts: [Date] = [], now: Date = Date()) -> (results: [RaceResult], riders: Int, start: Date?) {
        guard let end = trainingEnd, autoEndedAt != nil, !isTrainingActive else { return ([], 0, nil) }
        var from = Swift.max(end, afterEndDismissed ?? .distantPast)
        // Серия — после конца последней записанной после нас чужой тренировки.
        if let last = pastTrainings.filter({ $0.start != trainingStart && $0.start > end && $0.start <= now }).map(\.end).max() {
            from = Swift.max(from, last)
        }
        func runStart(_ r: RaceResult) -> Date { Self.activityDates([r]).min() ?? r.date }
        // Заезд, начатый до «Не надо» (тот, от кого уже отказались), не возвращает вопрос своим финишем.
        // «Сошёл» у того, кто был на трассе, когда нажали «Не надо», — тот же отклонённый заезд (проверка 09.12.2026).
        let gone = dismissedIDs.union(dismissedRiderResults)
        let own = ownAfterAutoEnd(now: now, includeService: false).filter { !gone.contains($0.id) && $0.date > from && runStart($0) > from }
        let fresh = starts.filter { $0 > from && $0 <= now.addingTimeInterval(Self.clockSlack) && now.timeIntervalSince($0) <= Self.idleLimit }
        let all = (own.map(runStart) + own.map(\.date) + fresh).sorted()
        guard var first = all.first else { return ([], 0, nil) }
        for (prev, next) in zip(all, all.dropFirst()) where next.timeIntervalSince(prev) > Self.idleLimit { first = next }
        if first.timeIntervalSince(end) <= Self.idleLimit, !recordedTrainingStarts(after: end) { return ([], 0, nil) }
        return (own.filter { $0.date >= first }, fresh.filter { $0 >= first }.count, first)
    }

    /// С какого момента заезды после автоматического конца тренер отклонил («Не надо»).
    @Published private(set) var afterEndDismissed: Date?
    static let afterEndDismissedKey = "training.afterEndDismissed"

    /// «Не надо»: всё, что пришло до этой минуты, остаётся вне тренировки; плашка вернётся только с новыми заездами.
    /// `riders` — номера тех, кто на трассе: их «Сошёл» без времени потом — тот же отклонённый заезд.
    func dismissResultsAfterAutoEnd(riders: [Int] = [], now: Date = Date()) {
        guard trainingEnd != nil, autoEndedAt != nil else { return }
        // Момент нажатия и сами показанные заезды: запись с часами моста впереди не возвращает вопрос, а заезд,
        // начатый после «Не надо», его вернёт (проверка 09.12.2026).
        afterEndDismissed = now
        defaults.set(now, forKey: Self.afterEndDismissedKey)
        dismissedIDs.formUnion(ownAfterAutoEnd(now: now, includeService: false).map(\.id))
        defaults.set(dismissedIDs.map(\.uuidString), forKey: Self.dismissedIDsKey)
        // Только те, кто на трассе сейчас: прежние уже ушли с трассы и разобраны (`settleDismissedRiders`).
        dismissedRiders = Array(Set(riders)).sorted()
        defaults.set(dismissedRiders, forKey: Self.dismissedRidersKey)
    }

    /// Заезды, от которых отказались «Не надо».
    private(set) var dismissedIDs: Set<UUID> = []
    static let dismissedIDsKey = "training.afterEndDismissedIDs"
    /// Кто был на трассе при «Не надо».
    private(set) var dismissedRiders: [Int] = []
    static let dismissedRidersKey = "training.afterEndDismissedRiders"

    /// Кто был на трассе при «Не надо», ушёл с неё: его «Сошёл» (первый результат без времени после нажатия) —
    /// отклонённый заезд, запоминается навсегда; ушёл без результата — больше не отслеживается, и его новый заезд
    /// вопрос вернёт (проверка 10.12.2026: номер копился и скрывал новый сход).
    func settleDismissedRiders(onCourse bibs: Set<Int>) {
        guard !dismissedRiders.isEmpty else { return }
        let gone = dismissedRiders.filter { !bibs.contains($0) }
        guard !gone.isEmpty else { return }
        let ids = dismissedRiderResults
        let goneIDs = items.filter { ids.contains($0.id) && gone.contains($0.athlete ?? -1) }.map(\.id)
        if !goneIDs.isEmpty {
            dismissedIDs.formUnion(goneIDs)
            defaults.set(dismissedIDs.map(\.uuidString), forKey: Self.dismissedIDsKey)
        }
        dismissedRiders.removeAll { gone.contains($0) }
        defaults.set(dismissedRiders, forKey: Self.dismissedRidersKey)
    }

    /// Первый результат без времени (DNF) после «Не надо» у каждого, кто тогда был на трассе: у DNF нет времени
    /// заезда, его началом считался момент DNF — и вопрос возвращался (проверка 09.12.2026).
    private var dismissedRiderResults: Set<UUID> {
        guard let d = afterEndDismissed, !dismissedRiders.isEmpty else { return [] }
        var out: Set<UUID> = []
        for bib in dismissedRiders {
            let firstAfter = items.filter { $0.athlete == bib && $0.date > d }.min { $0.date < $1.date }
            if let r = firstAfter, Self.activityDates([r]).count == 1 { out.insert(r.id) }
        }
        return out
    }

    /// «Начать новую тренировку» с последней серии заездов после автоматического конца: её начало — первый
    /// результат или старт серии. Возвращает начало или nil, если таких заездов нет.
    @discardableResult
    func startTrainingFromResultsAfterAutoEnd(starts: [Date] = [], now: Date = Date()) -> Date? {
        guard let first = runsAfterAutoEnd(starts: starts, now: now).start else { return nil }
        startNewTraining(deletePrevious: false, now: first)
        return first
    }

    /// Границы тренировок для сравнения «та же тренировка» (см. `TrainingBounds`).
    var bounds: TrainingBounds { TrainingBounds(past: pastTrainings, currentStart: trainingStart, currentEnd: trainingEnd) }

    /// Старт раньше текущей тренировки: она идёт, а он стартовал до её начала, — или она закончилась сама, а он
    /// стартовал до её конца. Такой спортсмен на трассе — забытый.
    func startedBeforeCurrentTraining(_ d: Date, activities: [Date] = [], now: Date = Date()) -> Bool {
        if isTrainingActive {
            // Стартовал до конца прошлой тренировки (оставленные «Начать» — после него, они едут).
            if d < trainingStart { return pastTrainings.filter { $0.start < trainingStart }.map(\.end).max().map { d <= $0 } ?? false }
            // Тренировка ещё не закончена здесь, но перерыв больше 2 ч уже был (ведущий проверил раньше, проверка
            // 10.12.2026): старт до перерыва — забытый.
            let chain = Self.activeUntil(start: Swift.max(trainingStart, verifiedUntil ?? trainingStart), activities: activities, now: now)
            return (chain.broken || now.timeIntervalSince(chain.end) > Self.idleLimit) && d <= chain.end
        }
        if autoEndedAt != nil, let end = trainingEnd { return d <= end }
        return false
    }

    /// Своя тренировка (идущая или прошлая), в которую попадут чужие результаты при «Сохранить к себе»: их время —
    /// внутри неё (09.12.2026). nil — чужие результаты своих тренировок не задевают.
    func ownTraining(containing dates: [Date], now: Date = Date()) -> TrainingSpan? {
        var own = pastTrainings
        if trainingStart != .distantPast { own.append(TrainingSpan(start: trainingStart, end: trainingEnd ?? now)) }
        return own.sorted { $0.start > $1.start }.first { t in dates.contains { $0 >= t.start && $0 <= t.end } }
    }

    /// Для полной копии: прошлые тренировки и текущая (идущая — до момента копии).
    func trainingsForBackup(now: Date = Date()) -> [TrainingSpan] {
        var out = pastTrainings.filter { $0.start != trainingStart }
        if trainingStart != .distantPast { out.append(TrainingSpan(start: trainingStart, end: trainingEnd ?? now)) }
        return out
    }

    /// Из копии или сессии тренеров с другого телефона: добавить тренировки, которых здесь нет.
    /// Та же тренировка (то же начало) — продлевается до более позднего конца (копию могли снять посреди неё).
    /// Чужая тренировка, пересекающаяся со своей, не добавляется: свои границы главнее — иначе одна тренировка
    /// дробилась бы на части, а чужая длинная склеивала бы свои с промежутками вне тренировок.
    func mergeTrainings(_ other: [TrainingSpan]) {
        var list = pastTrainings
        var changed = false
        let ownCurrent: TrainingSpan? = trainingStart == .distantPast ? nil
            : TrainingSpan(start: trainingStart, end: trainingEnd ?? .distantFuture)
        // Пересечение — строгое: стык (конец одной = начало следующей, «Новая тренировка» поверх идущей) —
        // не пересечение, иначе вторая тренировка при восстановлении копии терялась (проверка 09.12.2026).
        func overlaps(_ t: TrainingSpan, except skip: Int? = nil) -> Bool {
            let own = list.enumerated().filter { $0.offset != skip }.map(\.element) + [ownCurrent].compactMap { $0 }
            // Своя пустая тренировка (начали, заездов не было, закончилась сама) длины ноль — не помеха: иначе
            // тренировка ведущего телефона из «Сохранить к себе» отбрасывалась (проверка 09.12.2026).
            return own.contains { $0.end > $0.start && $0.start < t.end && t.start < $0.end }
        }
        for t in other.sorted(by: { $0.start < $1.start }) where t.end >= t.start && t.start != trainingStart {
            if let i = list.firstIndex(where: { $0.start == t.start }) {
                // Та же тренировка — продлить, но не поверх своих следующих тренировок.
                let longer = TrainingSpan(start: t.start, end: t.end)
                if t.end > list[i].end, !overlaps(longer, except: i) { list[i] = longer; changed = true }
                continue
            }
            if overlaps(t) { continue }
            list.append(t)
            changed = true
        }
        guard changed else { return }
        storeTrainings(list)
    }

    /// Сохранить прошлые тренировки: по началу, не больше 1000 (выбрасываются самые старые).
    /// Растёт при каждом изменении границ тренировок (и когда их число не меняется — продление из копии).
    private(set) var spansRevision = 0

    private func storeTrainings(_ list: [TrainingSpan]) {
        spansRevision &+= 1
        var sorted = list.sorted { $0.start < $1.start }
        if sorted.count > 1000 { sorted.removeFirst(sorted.count - 1000) }
        pastTrainings = sorted
        if let data = try? JSONEncoder().encode(sorted) { defaults.set(data, forKey: Self.pastTrainingsKey) }
    }

    private func rememberTraining(_ span: TrainingSpan) {
        guard span.end >= span.start else { return }
        storeTrainings(pastTrainings.filter { $0.start != span.start } + [span])
    }

    /// Решить, считать ли строку датчика результатом, и если да — записать.
    /// - Parameters:
    ///   - lastCommand: последняя команда, отправленная датчику, и когда.
    /// - Returns: записанный результат или nil.
    @discardableResult
    func consider(_ line: String, athlete: Int?, mode: String,
                  lastCommand: (text: String, date: Date)?, now: Date = Date(),
                  demo: Bool = false, bridgeSeq: Int? = nil, fromBridgeLog: Bool = false,
                  fromPult: Bool = false) -> RaceResult? {
        if let bridgeSeq, hasBridgeSeq(bridgeSeq, text: line) { return nil }
        guard ResultDetector.looksLikeTime(line) else { return nil }
        // Запись журнала моста, которая уже пришла вживую: номер записи приклеивается к ней.
        if let bridgeSeq, attachBridgeSeq(bridgeSeq, text: line, near: now) { return nil }
        // Пульт и датчик сообщают один и тот же финиш. Сравнивается время, а не строка:
        // у пульта и датчика разный формат. Совмещаются только пара «пульт + датчик», и каждая запись —
        // один раз: раньше при одинаковом до сотой времени двух спортсменов вторая строка датчика
        // сливалась с первой записью пульта и пропадала.
        if let secs = TimeParser.seconds(from: line), let i = items.firstIndex(where: { item in
            // Окно 15 мин: пульт хранит финиш, пока мост не на связи, и может прислать его через минуты.
            guard abs(item.date.timeIntervalSince(now)) < 900, let s = item.rawSeconds, abs(s - secs) < 0.02 else { return false }
            // Запись журнала моста — копия строки датчика: помечает уже совмещённую пару, а не новый финиш.
            if fromBridgeLog { return item.fromPult == true }
            return item.paired != true && (item.fromPult == true) != fromPult
        }) {
            if !fromBridgeLog { items[i].paired = true }
            if items[i].athlete == nil, let athlete {
                items[i].athlete = athlete
                fillName(&items[i])
            } else if !fromBridgeLog, let athlete, let had = items[i].athlete, had != athlete, items[i].bibCheck == nil {
                // Номер первой записи уже выбран телефоном по времени старта — он остаётся,
                // а расхождение со вторым источником видно как «Проверить номер».
                items[i].bibCheck = String(format: fromPult ? "пульт дал № %03d" : "по строке датчика — № %03d", athlete)
            }
            if let bridgeSeq, items[i].bridgeSeq == nil { items[i].bridgeSeq = bridgeSeq }
            save()
            return nil
        }
        // Ответ на служебную команду (напряжение, версия, дата…) — не результат.
        // Строка «Fin: …» — всегда результат, даже сразу после служебной команды.
        let isFinishLine: Bool = { if case .finish = SensorReply.parse(line) { return true }; return false }()
        if !isFinishLine, let last = lastCommand, ResultDetector.isServiceCommand(last.text),
           now.timeIntervalSince(last.date) < 3 {
            return nil
        }
        var result = RaceResult(date: now, athlete: athlete, mode: mode,
                                text: fromPult ? TimeParser.seconds(from: line).map { TimeParser.precise($0) } ?? line : line,
                                demo: demo ? true : nil,
                                bridgeSeq: bridgeSeq, fromBridgeLog: fromBridgeLog ? true : nil,
                                fromPult: fromPult ? true : nil)
        fillName(&result)
        // Протокол упорядочен от новых к старым; загруженные из журнала могут быть старше.
        items.insert(result, at: items.firstIndex { $0.date < now } ?? items.count)
        save()
        return result
    }

    /// Строка «Num 5 St: … Fin: …» — не новый финиш: номер в ней сверяется с уже записанным результатом
    /// с тем же временем (за последние 15 мин). Не совпал — «Проверить номер». Возвращает true, если это такая строка.
    @discardableResult
    /// Параллельный старт: финиш дорожки приходит одной строкой «Num 1 Res: …», отдельной «Res» нет — он терялся
    /// (живой датчик, 20.12.2026). Возвращает строку финиша без «Num N» или nil: не такая строка, та же строка второй
    /// раз (`seen`) или время, уже пришедшее обычной строкой. `seen` — уже записанные так строки и их записи.
    func parallelNumFinish(_ line: String, seen: [(line: String, at: Date, id: UUID?)], now: Date = Date()) -> String? {
        guard SensorReply.numLineBib(line) != nil, case .finish(let secs) = SensorReply.parse(line),
              let r = line.range(of: #"(?:fin|res)\s*\d{0,3}\s*:"#, options: [.regularExpression, .caseInsensitive]) else { return nil }
        let fresh = seen.filter { now.timeIntervalSince($0.at) <= 900 }
        let known = Set(fresh.compactMap(\.id))
        if fresh.contains(where: { $0.line == line }) { return nil }
        let repeated = items.contains { item in
            guard !known.contains(item.id), abs(item.date.timeIntervalSince(now)) < 900, let s = item.rawSeconds else { return false }
            return abs(s - secs) < 0.02
        }
        return repeated ? nil : String(line[r.lowerBound...])
    }

    func checkNumLine(_ line: String, now: Date = Date()) -> Bool {
        guard let n = SensorReply.numLineBib(line) else { return false }
        guard case .finish(let secs) = SensorReply.parse(line) else { return true }
        guard let i = items.firstIndex(where: { item in
            guard abs(item.date.timeIntervalSince(now)) < 900, let s = item.rawSeconds else { return false }
            return abs(s - secs) < 0.02
        }) else { return true }
        if items[i].athlete != n, items[i].bibCheck == nil {
            items[i].bibCheck = String(format: "по строке датчика — № %03d", n)
            save()
        }
        return true
    }

    /// Записать результат вручную (например, DNF).
    func addManual(_ text: String, athlete: Int?, mode: String, now: Date = Date(), demo: Bool = false) {
        var r = RaceResult(date: now, athlete: athlete, mode: mode, text: text, demo: demo ? true : nil)
        fillName(&r)
        items.insert(r, at: 0)
        save()
    }

    /// Финиш, остановленный вручную кнопкой на телефоне (луч не сработал): время — по часам телефона.
    func addHandFinish(_ text: String, athlete: Int, mode: String, now: Date = Date()) {
        var r = RaceResult(date: now, athlete: athlete, mode: mode, text: text)
        fillName(&r)
        r.manual = true
        r.manualFrom = "ручной финиш с телефона"
        items.insert(r, at: 0)
        save()
    }

    /// Вписать результат попытки соревнования вручную (луч не сработал, время с ручного секундомера).
    @discardableResult
    func addCompetitionManual(_ text: String, athlete: Int, competition: UUID, run: Int, mode: String,
                              now: Date = Date()) -> RaceResult {
        var r = RaceResult(date: now, athlete: athlete, mode: mode, text: text)
        r.info = lookup?(athlete)
        r.competition = competition
        r.run = run
        r.manual = true
        r.manualFrom = "нет результата"
        items.insert(r, at: 0)
        save()
        return r
    }

    /// Исправить результат вручную: номер спортсмена и/или время или статус («31.47», «DNF», «DNS», «DSQ»).
    /// Результат получает пометку «изменено вручную»; исходные номер и время запоминаются при первой правке.
    /// Попытка соревнования остаётся той же.
    func editResult(_ id: RaceResult.ID, bib: Int?, text: String) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        let t = text.trimmingCharacters(in: .whitespaces)
        guard !t.isEmpty else { return }
        let old = items[i]
        guard old.athlete != bib || old.text != t else { return }
        if old.manualFrom == nil {
            items[i].manualFrom = [old.athlete.map { String(format: "№ %03d", $0) }, old.text].compactMap { $0 }.joined(separator: " · ")
        }
        func label(_ b: Int?, _ t: String) -> String { (b.map { String(format: "№ %03d", $0) } ?? "без номера") + " · " + t }
        logChange(i, label(old.athlete, old.text) + " → " + label(bib, t))
        items[i].manual = true
        if old.athlete != bib { applyBib(bib, at: i) }
        if old.text != t {
            items[i].text = t
            // Поставили время — дисквалификация снята; поставили DSQ вручную — без исходного времени.
            items[i].dsqFrom = nil
            if t.uppercased() != "DSQ" { items[i].dsqReason = nil }
        }
        save()
    }

    var hasDemo: Bool { items.contains { $0.isDemo } }

    /// Эта запись журнала моста уже есть в протоколе. Сравнивается и текст:
    /// у другой платы (или после стирания памяти) номера записей начинаются заново.
    /// После дисквалификации или ручной правки текст результата другой («DSQ», «31.480»), а исходная
    /// строка датчика хранится в `dsqFrom` / в конце `manualFrom` — иначе повторная загрузка журнала
    /// вернула бы снятый или исправленный результат второй записью.
    func hasBridgeSeq(_ seq: Int, text: String) -> Bool {
        let t = text.trimmingCharacters(in: .whitespaces)
        return items.contains { r in
            guard r.bridgeSeq == seq else { return false }
            return r.text == t || r.dsqFrom == t || (!t.isEmpty && (r.manualFrom?.hasSuffix(t) ?? false))
        }
    }

    /// Запись журнала моста (или «@logged N строка») совпадает с финишем, уже принятым вживую:
    /// приклеить к нему номер записи. Ищется строка с тем же текстом без номера, ±2 мин.
    /// При равенстве времени двух спортсменов каждая запись находит свою строку — отмеченные пропускаются.
    @discardableResult
    func attachBridgeSeq(_ seq: Int, text: String, near date: Date) -> Bool {
        let t = text.trimmingCharacters(in: .whitespaces)
        guard let i = items.firstIndex(where: {
            $0.bridgeSeq == nil && $0.text.trimmingCharacters(in: .whitespaces) == t
                && abs($0.date.timeIntervalSince(date)) < 120
        }) else { return false }
        items[i].bridgeSeq = seq
        save()
        return true
    }

    /// Отметить результат, полученный в реальном времени, номером записи журнала моста.
    func tagBridgeSeq(_ seq: Int, for id: RaceResult.ID) {
        guard let i = items.firstIndex(where: { $0.id == id }), !hasBridgeSeq(seq, text: items[i].text) else { return }
        items[i].bridgeSeq = seq
        save()
    }

    func removeDemo() {
        items.removeAll { $0.isDemo }
        save()
    }

    /// Пример тренировки для знакомства с приложением: 6 спортсменов по 3 попытки, один DNF.
    /// Насколько назад ложится пример тренировки (демо).
    static let sampleWindow: TimeInterval = 50 * 60

    func addSampleTraining(mode: String = RaceVariant.ski.title, now: Date = Date()) {
        var t = now.addingTimeInterval(-Self.sampleWindow)
        let base: [Int: Double] = [3: 31.2, 7: 29.8, 12: 33.5, 15: 30.6, 21: 34.9, 24: 32.1]
        var sample: [RaceResult] = []
        for attempt in 0..<3 {
            for bib in base.keys.sorted() {
                t = t.addingTimeInterval(Double.random(in: 40...90))
                if bib == 21 && attempt == 1 {
                    sample.append(RaceResult(date: t, athlete: bib, mode: mode, text: "DNF", demo: true))
                    continue
                }
                // С каждой попыткой спортсмены немного быстрее, плюс случайный разброс.
                let s = base[bib]! - Double(attempt) * Double.random(in: 0.2...0.6) + Double.random(in: -0.5...0.5)
                sample.append(RaceResult(date: t, athlete: bib, mode: mode, text: BLEManager.demoTimeString(s), demo: true))
            }
        }
        for i in sample.indices { fillName(&sample[i]) }
        items.insert(contentsOf: sample.reversed(), at: 0)
        items.sort { $0.date > $1.date }
        save()
    }

    /// Результаты текущей тренировки для экрана гонки (nil — все виды гонки).
    /// Что показывает табло: текущая тренировка и финиши, пришедшие уже после её окончания
    /// (они «без тренировки», но теряться с табло не должны).
    /// Табло, страница для родителей и места — та же тренировка, что в списке и итоге: после «Закончить» поздние
    /// финиши (датчик или пульт ещё работали) туда не попадают. Раньше табло брало всё с начала тренировки, и время
    /// без номера, пришедшее после «Закончить», висело на табло и у родителей, хотя в итоге его нет (аудит 08.12.2026).
    /// Табло: текущая тренировка — за день её последнего результата (09.12.2026). Тренировку забыли закончить
    /// вечером — назавтра с первым финишем табло, место, голос, итог и родители не сравнивают вчерашний склон с
    /// сегодняшним. Так же «Протокол» показывает «Текущую тренировку».
    var boardItems: [RaceResult] { boardItems() }

    func boardItems(now: Date = Date(), calendar: Calendar = .current) -> [RaceResult] {
        // Последний день — день последнего результата тренировки (а не «сейчас»): забытую тренировку закончили
        // наутро — табло и итог показывают её последний день, а не пусто (проверка 09.12.2026).
        let mine = items.filter { inCurrentTraining($0.date) }
        // Тренировку на этом телефоне не начинали — только сегодняшние, а не вся история.
        let day = trainingStart == .distantPast ? now : (mine.map(\.date).max() ?? trainingEnd ?? now)
        let today = mine.filter { calendar.isDate($0.date, inSameDayAs: day) }
        // На телефоне тренировку не начинали, а из копии пришли тренировки дня — только последняя из них: утро и
        // вечер не в одной таблице (проверка 09.12.2026).
        guard trainingStart == .distantPast, let key = latestTrainingKey(today) else { return today }
        let b = bounds
        return today.filter { b.key($0.date) == key }
    }

    /// Часть дня последнего результата — по последнему результату ВНУТРИ тренировки: финиш после «Закончить» не
    /// заменяет собой тренировку (проверка 09.12.2026: на табло нового телефона оставался он один). Внутри
    /// тренировок результатов нет — по последнему вообще.
    func latestTrainingKey(_ list: [RaceResult]) -> TrainingBounds.Key? {
        let b = bounds
        let inTraining = list.filter { if case .training = b.key($0.date) { return true }; return false }
        return (inTraining.isEmpty ? list : inTraining).map(\.date).max().map { b.key($0) }
    }

    /// Что видят другие (родители, тренеры в сессии): табло тренировки, а если тренировку на этом телефоне ни разу
    /// не начинали — только сегодняшние, а не вся история (09.12.2026).
    func sharedItems(now: Date = Date(), calendar: Calendar = .current) -> [RaceResult] {
        boardItems(now: now, calendar: calendar)
    }

    /// Что удалит корзина «Удалить результаты текущей тренировки» на экране гонки — ровно то, что на табло и в числе
    /// окна: тренировка (с учётом «Закончить»). Раньше удалялось всё с начала тренировки, вместе с поздними финишами
    /// после «Закончить», которых в числе не было; а если тренировку ни разу не начинали — вся история вида
    /// (проверяющий 09.12.2026). Без начатой тренировки — только сегодняшние.
    func boardDeletion(mode: String? = nil, now: Date = Date(), calendar: Calendar = .current) -> [RaceResult] {
        // Ровно то, что на табло: скрытые демо (или настоящие) табло не показывает — их корзина не трогает
        // (проверка 09.12.2026: 5 настоящих удалялись вместе с одним видимым демо).
        return items(for: mode)
    }

    /// Удалить результаты с табло насовсем (без сохранения в истории) — см. `boardDeletion`.
    func removeBoardItems(mode: String? = nil, now: Date = Date()) {
        let ids = Set(boardDeletion(mode: mode, now: now).map(\.id))
        guard !ids.isEmpty else { return }
        rememberDeleted(items.filter { ids.contains($0.id) })
        items.removeAll { ids.contains($0.id) }
        save()
        pruneVideos()
        // Отметку не опускаем: тренер очистил табло и катается дальше — иначе тренировка закончилась бы задним
        // числом в момент начала (проверка 09.12.2026).
    }

    func items(for mode: String?) -> [RaceResult] {
        RaceResult.sameKindAsLatest(boardItems(for: mode))
    }

    /// Всё, что на табло вида (и демо, и настоящие) — для корзины табло.
    func boardItems(for mode: String?) -> [RaceResult] {
        let current = boardItems
        guard let mode else { return current }
        return current.filter { $0.mode == mode }
    }

    func clear(mode: String) {
        rememberDeleted(items.filter { $0.mode == mode })
        items.removeAll { $0.mode == mode }
        save()
        pruneVideos()
    }

    /// Дисквалифицировать с причиной (`on == true`) или снять дисквалификацию.
    func setDSQ(_ on: Bool, reason: String? = nil, for id: RaceResult.ID, by: String? = nil) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        if on {
            let before = items[i].text
            if items[i].dsqFrom == nil, items[i].text.uppercased() != "DSQ" {
                items[i].dsqFrom = items[i].text
                items[i].text = "DSQ"
            }
            let r = reason?.trimmingCharacters(in: .whitespaces)
            items[i].dsqReason = r?.isEmpty == false ? r : nil
            logChange(i, before + " → DSQ" + (items[i].dsqReason.map { ": \($0)" } ?? ""), by: by)
        } else if let original = items[i].dsqFrom {
            items[i].text = original
            items[i].dsqFrom = nil
            items[i].dsqReason = nil
            logChange(i, "DSQ снята → " + original, by: by)
        }
        save()
    }

    /// Поменять номера у двух результатов. Времена остаются на своих строках. Обе строки помечаются правкой.
    func swapAthletes(_ a: RaceResult.ID, _ b: RaceResult.ID) {
        guard let i = items.firstIndex(where: { $0.id == a }), let j = items.firstIndex(where: { $0.id == b }), i != j else { return }
        let left = items[i], right = items[j]
        guard left.athlete != right.athlete else { return }
        func lbl(_ x: Int?) -> String { x.map { String(format: "№ %03d", $0) } ?? "без номера" }
        func was(_ r: RaceResult) -> String {
            [r.athlete.map { String(format: "№ %03d", $0) }, r.text].compactMap { $0 }.joined(separator: " · ")
        }
        logChange(i, "поменять с номером: \(lbl(left.athlete)) → \(lbl(right.athlete))")
        logChange(j, "поменять с номером: \(lbl(right.athlete)) → \(lbl(left.athlete))")
        if items[i].manualFrom == nil { items[i].manualFrom = was(left) }
        if items[j].manualFrom == nil { items[j].manualFrom = was(right) }
        items[i].manual = true
        items[j].manual = true
        items[i].bibCheck = nil
        items[j].bibCheck = nil
        items[i].athlete = right.athlete
        items[i].info = right.athlete.flatMap { lookup?($0) } ?? right.info
        items[j].athlete = left.athlete
        items[j].info = left.athlete.flatMap { lookup?($0) } ?? left.info
        save()
    }

    /// «Поменять с номером …»: вторая строка — последний результат с этим номером. Времена не трогаем.
    @discardableResult
    func swap(_ id: RaceResult.ID, withBib bib: Int) -> Bool {
        guard let mine = items.first(where: { $0.id == id }), mine.athlete != bib,
              let other = items.first(where: { $0.id != id && $0.athlete == bib }) else { return false }
        swapAthletes(id, other.id)
        return true
    }

    private static let uncountedKey = "results.uncounted"

    /// Годный финиш этого канала: от него считаются следующие 5 с.
    func noteValidFinish(at date: Date) {
        if let last = lastValidFinish, date < last { return }
        lastValidFinish = date
    }

    /// У номера уже есть время этого старта — повтор не садится поверх первой записи.
    func hasOfficialTime(_ bib: Int, since: Date) -> Bool {
        items.contains { $0.athlete == bib && $0.rawSeconds != nil && $0.date >= since.addingTimeInterval(-1) }
    }

    /// Та же сотая уже в протоколе — пара пульта и датчика, не новый импульс.
    func isSameFinish(line: String, at date: Date) -> Bool {
        guard let secs = TimeParser.seconds(from: line) else { return false }
        return items.contains { item in
            guard abs(item.date.timeIntervalSince(date)) < 900, let s = item.rawSeconds else { return false }
            return abs(s - secs) < 0.02
        }
    }

    /// true — импульс ушёл в «Не в зачёт» и на номер не садится.
    @discardableResult
    func parkFinish(line: String, at date: Date, variant: RaceVariant, hasLane: Bool,
                    athlete: Int?, startedAt: Date?) -> Bool {
        let already = athlete.flatMap { bib in startedAt.map { hasOfficialTime(bib, since: $0) } } ?? false
        let kind = UncountedBlock.decide(variant: variant, hasLane: hasLane, at: date, lastValid: lastValidFinish,
                                         alreadyTimed: already, sameFinish: isSameFinish(line: line, at: date))
        guard kind.parks else {
            if UncountedBlock.usesBlock(variant) { noteValidFinish(at: date) }
            return false
        }
        addUncounted(text: line, at: date, reason: kind.reason)
        return true
    }

    func addUncounted(text: String, at date: Date, reason: String) {
        let trimmed = text.trimmingCharacters(in: .whitespaces)
        // Живая строка и её копия из журнала моста — одна строка ленты (окно как у пары пульт/датчик).
        if uncounted.contains(where: { $0.text == trimmed && abs($0.date.timeIntervalSince(date)) < 900 }) { return }
        uncounted.insert(UncountedFinish(date: date, text: trimmed, reason: reason), at: 0)
        if uncounted.count > 200 { uncounted.removeLast(uncounted.count - 200) }
        saveUncounted()
    }

    /// Судья перенёс строку «Не в зачёт» на номер. Время заезда остаётся, строка помечается правкой.
    @discardableResult
    func assignUncounted(_ id: UUID, bib: Int, mode: String) -> RaceResult? {
        guard (1...998).contains(bib), let i = uncounted.firstIndex(where: { $0.id == id }) else { return nil }
        let row = uncounted.remove(at: i)
        saveUncounted()
        guard let saved = consider(row.text, athlete: bib, mode: mode, lastCommand: nil, now: row.date) else {
            uncounted.insert(row, at: min(i, uncounted.count))
            saveUncounted()
            return nil
        }
        guard let idx = items.firstIndex(where: { $0.id == saved.id }) else { return saved }
        if items[idx].manualFrom == nil { items[idx].manualFrom = "не в зачёт · " + row.clock }
        items[idx].manual = true
        logChange(idx, "не в зачёт → " + String(format: "№ %03d", bib))
        save()
        return items[idx]
    }

    func clearUncounted() {
        uncounted = []
        lastValidFinish = nil
        defaults.removeObject(forKey: Self.uncountedKey)
    }

    private func saveUncounted() {
        if let data = try? JSONEncoder().encode(uncounted) { defaults.set(data, forKey: Self.uncountedKey) }
    }

    func setHeatNotes(_ notes: [(id: UUID, note: String?)]) {
        var changed = false
        for pair in notes {
            guard let i = items.firstIndex(where: { $0.id == pair.id }), items[i].heatNote != pair.note else { continue }
            items[i].heatNote = pair.note
            changed = true
        }
        if changed { save() }
    }

    func setAthlete(_ athlete: Int?, for id: RaceResult.ID) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        if items[i].athlete != athlete {
            func b(_ x: Int?) -> String { x.map { String(format: "№ %03d", $0) } ?? "без номера" }
            logChange(i, "номер \(b(items[i].athlete)) → \(b(athlete))")
        }
        items[i].athlete = athlete
        fillName(&items[i])
        save()
    }

    /// Удалить ролики финиша, у которых больше нет результата.
    /// Удалить ролики финиша, на которые не ссылается ни один результат. Только файлы видео: если папка окажется
    /// не своей (на стенде она указывала на всю временную папку), чужие файлы не трогаются — 09.12.2026 очистка
    /// стёрла временную папку стенда целиком.
    func pruneVideos() {
        let used = Set(items.compactMap(\.video))
        let dir = FinishVideoRecorder.directory
        let video: Set<String> = ["mp4", "mov", "m4v"]
        for f in (try? FileManager.default.contentsOfDirectory(atPath: dir.path)) ?? []
            where !used.contains(f) && video.contains((f as NSString).pathExtension.lowercased()) {
            try? FileManager.default.removeItem(at: dir.appendingPathComponent(f))
        }
    }

    func setVideo(_ file: String, for id: RaceResult.ID) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        items[i].video = file
        save()
    }

    func setBackup(_ seconds: Double?, for id: RaceResult.ID) {
        guard let seconds, let i = items.firstIndex(where: { $0.id == id }) else { return }
        items[i].backup = seconds
        save()
    }

    func setSplits(_ splits: [Double], for id: RaceResult.ID) {
        guard !splits.isEmpty, let i = items.firstIndex(where: { $0.id == id }) else { return }
        items[i].splits = splits
        save()
    }

    /// Такое же время уже записано недавно (за `within` секунд) — например, строка датчика дошла.
    func hasRecent(seconds: Double, within: TimeInterval = 120, now: Date = Date()) -> Bool {
        items.contains { r in
            guard abs(now.timeIntervalSince(r.date)) < within, let s = r.rawSeconds else { return false }
            return abs(s - seconds) < 0.0005
        }
    }

    /// Кто правит на этом телефоне: место (старт, финиш, наблюдатель) и устройство — «Финиш · iPad»;
    /// если в «Сессии тренера» задано имя — «Тренер Петров (Финиш)».
    static func editorName(defaults: UserDefaults = .standard) -> String {
        let role = SessionRole(rawValue: defaults.string(forKey: SessionRole.storageKey) ?? "") ?? .start
        let place: String
        switch role {
        case .start: place = "Старт"
        case .finish: place = "Финиш"
        case .watch: place = "Наблюдатель"
        }
        let coach = (defaults.string(forKey: "coach.name") ?? "").trimmingCharacters(in: .whitespaces)
        return coach.isEmpty ? place + " · " + UIDevice.current.model : "\(coach) (\(place))"
    }

    /// Записать ручную правку в историю результата (`by` — правка пришла с другого телефона).
    private func logChange(_ i: Int, _ what: String, by: String? = nil, now: Date = Date()) {
        var h = items[i].history ?? []
        h.append(ResultChange(date: now, by: by ?? Self.editorName(), what: what))
        items[i].history = h
    }

    /// Режим копий: финиши, которые этот телефон записал, пока тренировкой управлял другой (протокол — на старте).
    /// Отдельный вид гонки — в «Статистике» они не смешиваются со своими тренировками.
    static let observerCopyMode = "Копия · протокол на старте"
    /// Записи журнала моста без даты и вида (догруженные старые) — служебный вид, не вид гонки.
    static let journalMode = "Журнал моста"
    /// Служебные «виды»: в выборе вида гонки и местах их не предлагаем.
    static let serviceModes: Set<String> = [observerCopyMode, journalMode]

    /// Сменить номер результата (на старте или с финиша) с учётом соревнования.
    private func applyBib(_ bib: Int?, at i: Int) {
        let old = items[i]
        items[i].athlete = bib
        items[i].info = bib.flatMap { lookup?($0) }
        guard let bib else { return }
        if let cid = old.competition {
            // Попытка соревнования переходит к другому спортсмену: номер попытки — его, а не прежнего.
            items[i].run = nextRun(cid, bib: bib, except: old.id)
        } else if old.athlete == nil, let cid = competitionTag?(), inCurrentTraining(old.date) {
            // Финиш пришёл без номера во время соревнования: с номером он попадает в протокол соревнования.
            items[i].competition = cid
            items[i].run = nextRun(cid, bib: bib, except: old.id)
        }
    }

    // MARK: Правки с телефона на финише (по сети моста)

    /// Финиш поставил другой номер.
    func remoteSetBib(_ bib: Int?, for id: RaceResult.ID, by: String) -> Bool {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return false }
        let old = items[i]
        guard old.athlete != bib else { return true }
        func lbl(_ x: Int?) -> String { x.map { String(format: "№ %03d", $0) } ?? "без номера" }
        if old.manualFrom == nil {
            items[i].manualFrom = [old.athlete.map { String(format: "№ %03d", $0) }, old.text].compactMap { $0 }.joined(separator: " · ")
        }
        applyBib(bib, at: i)
        items[i].manual = true
        items[i].bibCheck = nil
        logChange(i, "номер \(lbl(old.athlete)) → \(lbl(bib))", by: by)
        save()
        return true
    }

    /// Финиш подтвердил номер: пометка «Проверить номер» снимается.
    func remoteConfirmBib(for id: RaceResult.ID, by: String) -> Bool {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return false }
        items[i].bibCheck = nil
        logChange(i, "номер подтверждён", by: by)
        save()
        return true
    }

    /// Финиш дисквалифицировал результат (пропуск ворот, фальстарт…).
    func remoteDSQ(for id: RaceResult.ID, reason: String?, by: String) -> Bool {
        guard items.contains(where: { $0.id == id }) else { return false }
        setDSQ(true, reason: reason, for: id, by: by)
        return true
    }

    /// Финиш отметил: этот финиш — не спортсмена (он не доехал), время заменяется на DNF.
    func remoteMarkDNF(for id: RaceResult.ID, by: String) -> Bool {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return false }
        let old = items[i]
        guard old.text.uppercased() != "DNF" else { return true }
        if old.manualFrom == nil {
            items[i].manualFrom = [old.athlete.map { String(format: "№ %03d", $0) }, old.text].compactMap { $0 }.joined(separator: " · ")
        }
        items[i].text = "DNF"
        items[i].dsqFrom = nil
        items[i].dsqReason = nil
        items[i].manual = true
        logChange(i, old.text + " → DNF: не финишировал", by: by)
        save()
        return true
    }

    /// Финиш отметил: спортсмен не доехал (упал, сошёл).
    func remoteDNF(_ bib: Int, mode: String, by: String, now: Date = Date()) {
        // Повтор той же правки (двойное нажатие на финише, повтор запроса по сети) — вторая запись DNF не нужна (аудит 08.12).
        if items.prefix(50).contains(where: { $0.athlete == bib && $0.text.uppercased() == "DNF" && abs(now.timeIntervalSince($0.date)) < 60 }) { return }
        addManual("DNF", athlete: bib, mode: mode)
        items[0].manual = true
        items[0].manualFrom = "не финишировал"
        logChange(0, String(format: "№ %03d · DNF: не финишировал", bib), by: by)
        save()
    }

    /// Пометить номер результата как сомнительный (номер не меняется).
    func flagBib(_ note: String, for id: UUID) {
        guard let i = items.firstIndex(where: { $0.id == id }), items[i].bibCheck == nil else { return }
        items[i].bibCheck = note
        save()
    }

    /// Финиш с выносного пульта, если строка датчика с этим временем не дошла.
    @discardableResult
    func addFromPult(_ text: String, athlete: Int?, mode: String, now: Date = Date()) -> RaceResult? {
        guard TimeParser.seconds(from: text) != nil else { return nil }
        return consider(text, athlete: athlete, mode: mode, lastCommand: nil, now: now, fromPult: true)
    }

    /// Результат, принятый в реальном времени, который мост записал в журнал, но номер записи
    /// к нему не привязался (ответ «@logged» потерялся или пришёл поздно). Сравнивается время финиша
    /// и момент записи (±2 мин; без даты в журнале — за последние 3 часа).
    func liveMatch(_ text: String, near date: Date?, now: Date = Date()) -> RaceResult.ID? {
        let t = text.trimmingCharacters(in: .whitespaces)
        let sec = TimeParser.seconds(from: t)
        return items.first { r in
            guard r.bridgeSeq == nil, !r.isFromBridgeLog, !r.isDemo else { return false }
            if let a = sec, let b = r.rawSeconds { guard abs(a - b) < 0.0005 else { return false } }
            else if r.text != t { return false }
            if let date { return abs(r.date.timeIntervalSince(date)) < 120 }
            return now.timeIntervalSince(r.date) < 3 * 3600
        }?.id
    }

    func setLane(_ lane: Int?, name: String? = nil, for id: RaceResult.ID) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        items[i].lane = lane
        items[i].laneName = name
        save()
    }

    func delete(at offsets: IndexSet) {
        rememberDeleted(offsets.filter { items.indices.contains($0) }.map { items[$0] })
        items.remove(atOffsets: offsets)
        save()
        pruneVideos()
        recheckVerified()
    }

    /// Удалить результаты с этими номерами записей (протокол дня во вкладке «Протокол», одна попытка).
    /// `recheck: false` — удалили весь протокол текущей тренировки: отметку «шла без перерыва до…» не опускаем,
    /// тренировка идёт дальше (проверка 09.12.2026: она закрывалась в момент начала).
    func delete(ids: Set<RaceResult.ID>, recheck: Bool = true) {
        guard !ids.isEmpty else { return }
        rememberDeleted(items.filter { ids.contains($0.id) })
        items.removeAll { ids.contains($0.id) }
        save()
        pruneVideos()
        if recheck { recheckVerified() }
    }

    func clear() {
        rememberDeleted(items)
        items.removeAll()
        save()
        pruneVideos()
    }

    /// CSV для Excel/Numbers: разделитель «;», UTF-8 с BOM.
    func csv() -> String { Self.csv(for: items) }

    /// CSV по выбранным результатам (от новых к старым на входе, в файле — по порядку).
    static func csv(for items: [RaceResult]) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "dd.MM.yyyy HH:mm:ss"
        func esc(_ raw: String) -> String {
            let s = CSVText.safe(raw)
            return s.contains(";") || s.contains("\"") || s.contains("\n")
                ? "\"" + s.replacingOccurrences(of: "\"", with: "\"\"") + "\"" : s
        }
        // «Результат» — время, как на экране (или DNF / DSQ / DNS); «Секунды» — число для формул Excel;
        // исходная строка датчика («Res: 00:00:31:48») — отдельным последним столбцом.
        var rows = ["№;Спортсмен;Имя;Группа;Результат;Секунды;Получено;Режим;Дорожка;Отсечки;Причина DSQ;Строка датчика;Правки"]
        for (i, r) in items.reversed().enumerated() {
            rows.append([String(i + 1),
                         r.athlete.map { String(format: "%03d", $0) } ?? "",
                         esc(r.name ?? ""), esc(r.group ?? ""),
                         esc(r.seconds.map { TimeParser.format($0) } ?? r.text),
                         r.seconds.map { TrainingStats.ruSeconds($0) } ?? "",
                         f.string(from: r.date), esc(r.mode),
                         esc(r.laneName ?? r.lane.map(String.init) ?? ""),
                         esc(r.splitsText ?? ""), esc(r.dsqReason ?? ""), esc(r.text),
                         esc((r.history ?? []).map(\.line).joined(separator: " | "))].joined(separator: ";"))
        }
        return "\u{FEFF}" + rows.joined(separator: "\r\n") + "\r\n"
    }

    /// Записать CSV во временный файл для «Поделиться».
    func exportCSV() -> URL? {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd_HH-mm"
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("Результаты_\(f.string(from: Date())).csv")
        do {
            try csv().write(to: url, atomically: true, encoding: .utf8)
            return url
        } catch {
            return nil
        }
    }

    /// Файл результатов есть, но прочитать его не удалось (повреждён или записан другой версией приложения).
    /// Его копия сохранена рядом — см. `damagedCopy`.
    @Published private(set) var loadFailed = false
    private(set) var damagedCopy: URL?

    private func sibling(_ suffix: String) -> URL {
        let base = fileURL.deletingPathExtension().lastPathComponent
        return fileURL.deletingLastPathComponent().appendingPathComponent("\(base)-\(suffix).json")
    }

    private func load() {
        guard let data = try? Data(contentsOf: fileURL) else { return }
        if let list = try? JSONDecoder().decode([RaceResult].self, from: data) {
            items = list
            backupOncePerDay(data)
            return
        }
        // Раньше в этом случае список молча становился пустым, и первое же сохранение стирало файл.
        // Теперь нечитаемый файл остаётся рядом под другим именем — результаты можно восстановить.
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyyMMdd-HHmmss"
        let copy = sibling("damaged-" + f.string(from: Date()))
        if (try? data.write(to: copy, options: .atomic)) != nil { damagedCopy = copy }
        loadFailed = true
    }

    /// Приложение вернули на экран: если копии за сегодня ещё нет — делаем (оно может не перезапускаться днями).
    func backupIfNeeded() {
        guard !loadFailed, let data = try? Data(contentsOf: fileURL) else { return }
        backupOncePerDay(data)
    }

    /// Страховочная копия: раз в день, хранятся последние семь. Нужна на случай ошибочного удаления
    /// или сбоя записи — вернуть результаты можно из файла «…-backup-ГГГГММДД.json» в папке приложения.
    private func backupOncePerDay(_ data: Data) {
        guard !items.isEmpty else { return }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyyMMdd"
        let today = sibling("backup-" + f.string(from: Date()))
        let fm = FileManager.default
        guard !fm.fileExists(atPath: today.path) else { return }
        try? data.write(to: today, options: .atomic)
        let prefix = fileURL.deletingPathExtension().lastPathComponent + "-backup-"
        let dir = fileURL.deletingLastPathComponent()
        let old = ((try? fm.contentsOfDirectory(atPath: dir.path)) ?? [])
            .filter { $0.hasPrefix(prefix) && $0.hasSuffix(".json") }
            .sorted()
        for name in old.dropLast(7) { try? fm.removeItem(at: dir.appendingPathComponent(name)) }
    }

    /// Протокол не записался в память телефона (места нет — например, забита видео финиша). Пока так, результаты живут
    /// только в памяти приложения: при выключении телефона они пропали бы. Раньше ошибка записи проглатывалась молча (аудит 08.12).
    @Published private(set) var saveError: String?

    private func save() {
        do {
            let data = try JSONEncoder().encode(items)
            try data.write(to: fileURL, options: .atomic)
            if saveError != nil { saveError = nil }
        } catch {
            saveError = "Протокол не сохраняется в память телефона: \(error.localizedDescription). Освободите место (видео финиша, фото) — пока результаты только в приложении и журнале моста."
        }
    }
}

// MARK: - Экран результатов

struct ResultsView: View {
    @EnvironmentObject var results: ResultsStore
    /// Показать только этот вариант гонки (nil — все).
    var mode: String? = nil

    @AppStorage(SettingKey.autoIncrement) private var autoIncrement = false
    @AppStorage(SettingKey.metric) private var metric = ResultMetric.time
    @AppStorage(SettingKey.distance) private var distance = 30.0
    @AppStorage(SettingKey.order) private var order = ResultOrder.ranking
    @State private var share: ShareItem?
    @State private var confirmClear = false
    @State private var showBoard = false
    @State private var videoResult: RaceResult?
    @State private var courseClip: CourseClip?
    @State private var dsqResult: RaceResult?
    @State private var swapFrom: RaceResult?
    @State private var editResult: RaceResult?
    @AppStorage(SessionRole.storageKey) private var roleRaw = SessionRole.start.rawValue
    /// Роль «Я смотрю»: только просмотр.
    private var watching: Bool { roleRaw == SessionRole.watch.rawValue }

    private static let timeFormat: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f
    }()

    var body: some View {
        let items = results.items(for: mode)
        let stats = ResultStats(items)
        let ordered = order.apply(items)
        let heatNotes = Array(Set(items.compactMap(\.heatNote))).sorted()
        List {
            Section {
                Picker("Порядок", selection: $order) {
                    ForEach(ResultOrder.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                Picker("Показывать", selection: $metric) {
                    ForEach(ResultMetric.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                if metric == .speed {
                    Stepper(value: $distance, in: 5...1000, step: 5) {
                        Text("Дистанция: **\(Int(distance)) м**")
                    }
                }
                Toggle("Увеличивать номер спортсмена после результата", isOn: $autoIncrement)
                if results.hasDemo && !watching {
                    Button("Удалить демо-результаты", role: .destructive) { results.removeDemo() }
                }
            } footer: {
                Text("Номер спортсмена для результата берётся из стартового блока (кто стартовал первым, тот и финишировал), а если стартового блока нет — текущий номер на экране.")
            }
            .listRowBackground(Theme.card)

            Section {
                if watching {
                    Label("Роль «Я смотрю»: протокол только для просмотра. Чтобы исправить или удалить запись, смените роль на вкладке «Тренировка».",
                          systemImage: "eye")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                }
                if items.isEmpty {
                    Text("Результатов пока нет. Сюда попадают ответы датчика, похожие на время.")
                        .foregroundStyle(Theme.secondary)
                }
                if let first = swapFrom {
                    HStack {
                        Image(systemName: "arrow.left.arrow.right")
                        Text("Поменять с номером … — коснитесь второй строки. Времена останутся, номера поменяются, обе строки будут помечены.")
                            .font(.subheadline.weight(.semibold))
                        Spacer()
                        Button("Отмена") { swapFrom = nil }.buttonStyle(.borderless)
                    }
                    .foregroundStyle(Theme.accent)
                }
                ForEach(Array(ordered.enumerated()), id: \.element.id) { i, r in
                    VStack(alignment: .leading, spacing: 0) {
                        ResultRow(result: r, rank: i + 1, stats: stats, metric: metric, distance: distance)
                        HStack {
                            Text("\(Self.timeFormat.string(from: r.date)) · \(r.mode)" + (r.dsqReason.map { " · DSQ: \($0)" } ?? "")
                                 + (r.manualFrom.map { " · было: \($0)" } ?? "")
                                 + (r.bibCheck.map { " · проверить номер: \($0)" } ?? ""))
                                .font(.caption2).foregroundStyle(Theme.secondary)
                            Spacer()
                            if let clip = CourseClipStore.shared.clips(for: r, in: results.items).first {
                                Button { courseClip = clip } label: {
                                    Label("Трасса", systemImage: "film").font(.caption.weight(.semibold))
                                }
                                .buttonStyle(.borderless)
                                .tint(Theme.accent)
                            }
                            if r.video != nil {
                                Button { videoResult = r } label: {
                                    Label("Видео финиша", systemImage: "video.fill").font(.caption.weight(.semibold))
                                }
                                .buttonStyle(.borderless)
                                .tint(Theme.accent)
                            }
                        }
                    }
                    .swipeActions {
                        // В роли «Я смотрю» записи не удаляют и не правят — действий по смахиванию нет.
                        if !watching {
                            Button(role: .destructive) {
                                results.delete(at: IndexSet(results.items.indices.filter { results.items[$0].id == r.id }))
                            } label: { Label("Удалить", systemImage: "trash") }
                            // Дисквалификация: время заменяется на DSQ с причиной (попытка засчитана, места нет).
                            if r.dsqFrom != nil {
                                Button { results.setDSQ(false, for: r.id) } label: { Label("Снять DSQ", systemImage: "nosign") }
                                    .tint(Theme.wait)
                            } else if r.seconds != nil {
                                Button { dsqResult = r } label: { Label("DSQ", systemImage: "nosign") }
                                    .tint(Theme.wait)
                            }
                        }
                    }
                    .swipeActions(edge: .leading) {
                        if !watching {
                            // Финишировали не в том порядке — поменять только номера, времена остаются.
                            Button { swapFrom = r } label: { Label("Поменять с номером…", systemImage: "arrow.left.arrow.right") }
                                .tint(.blue)
                            Button { editResult = r } label: { Label("Изменить", systemImage: "pencil") }
                                .tint(.purple)
                        }
                    }
                    .contentShape(Rectangle())
                    .onTapGesture {
                        guard let first = swapFrom else { return }
                        if first.id != r.id { results.swapAthletes(first.id, r.id) }
                        swapFrom = nil
                    }
                    .listRowBackground(swapFrom?.id == r.id ? Theme.accent.opacity(0.25) : Theme.card)
                }
            } header: {
                Text("Протокол (\(items.count))")
            }
            .listRowBackground(Theme.card)
            if !heatNotes.isEmpty {
                Section {
                    ForEach(heatNotes, id: \.self) { note in
                        Text(note).font(.subheadline.monospacedDigit()).foregroundStyle(Theme.text)
                    }
                } header: {
                    Text("Заезды")
                }
                .listRowBackground(Theme.card)
            }
            if !results.uncounted.isEmpty {
                Section {
                    UncountedTape(mode: mode ?? RaceVariant.ski.title)
                } header: {
                    Text("Не в зачёт")
                }
                .listRowBackground(Theme.card)
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
        .navigationTitle(mode ?? "Все результаты")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .navigationBarTrailing) {
                Button { showBoard = true } label: { Image(systemName: "arrow.up.left.and.arrow.down.right") }
                    .accessibilityLabel("Табло на весь экран")
                Menu {
                    Button {
                        let data = TrainingReport.workbook(TrainingStats(items), period: "Весь протокол",
                                                           discipline: mode ?? "Все виды")
                        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Протокол.xlsx")
                        if (try? data.write(to: url, options: .atomic)) != nil { share = ShareItem(items: [url]) }
                    } label: { Label("Excel (.xlsx) — статистика и графики", systemImage: "tablecells") }
                    Button {
                        if let url = results.exportCSV() { share = ShareItem(items: [url]) }
                    } label: { Label("CSV — только таблица", systemImage: "doc.plaintext") }
                    Button {
                        if let url = FederationProtocol.export(items, title: mode ?? "Все результаты") { share = ShareItem(items: [url]) }
                    } label: { Label("Протокол для федерации (.txt, колонки)", systemImage: "doc.text") }
                    ForEach(ReceiptPrint.Width.allCases) { w in
                        Button {
                            ReceiptPrint.print(items, title: mode ?? "Результаты", width: w)
                        } label: { Label("Печать лентой \(w.title)", systemImage: "printer") }
                    }
                } label: { Image(systemName: "square.and.arrow.up") }
                .disabled(items.isEmpty)
                .accessibilityLabel("Выгрузить протокол")
                if !watching {
                    Button(role: .destructive) { confirmClear = true } label: { Image(systemName: "trash") }
                        .disabled(results.boardDeletion(mode: mode).isEmpty)
                        .accessibilityLabel("Очистить протокол")
                }
            }
        }
        .confirmationDialog(mode == nil ? "Удалить результаты этой тренировки?" : "Удалить результаты «\(mode!)» этой тренировки?",
                            isPresented: $confirmClear, titleVisibility: .visible) {
            // Удаляется ровно то, что в этом протоколе (текущая тренировка; без начатой — сегодняшнее), с числом в окне.
            // Раньше корзина «Весь протокол» стирала всю историю вида, а без вида — вообще все результаты (проверяющий 09.12.2026).
            Button("Удалить \(results.boardDeletion(mode: mode).count) — насовсем", role: .destructive) {
                results.removeBoardItems(mode: mode)
            }
        } message: {
            Text((results.trainingStart == .distantPast ? "Тренировку не начинали — удалятся результаты за сегодня. " : "")
                 + "Прошлые тренировки в «Статистике» не затрагиваются. Восстановить удалённое нельзя.")
        }
        .sheet(item: $share) { ShareSheet(items: $0.items) }
        .fullScreenCover(isPresented: $showBoard) { FullScreenBoard(mode: mode) }
        .sheet(item: $dsqResult) { r in DSQSheet(result: r) }
        .sheet(item: $editResult) { r in ResultEditSheet(result: r) }
        .sheet(item: $courseClip) { CourseClipPlayer(clip: $0) }
        .sheet(item: $videoResult) { r in
            if let file = r.video {
                FinishVideoPlayer(url: FinishVideoRecorder.url(for: file),
                                  title: r.athleteLabel + " · " + (r.seconds.map { TimeParser.format($0) } ?? r.text),
                                  total: r.rawSeconds)
            }
        }
    }
}

/// Лента «Не в зачёт» внизу протокола. «На номер…» переносит строку, время заезда остаётся.
struct UncountedTape: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var session: RaceSession
    var mode: String
    @State private var assign: UncountedFinish?
    @State private var bibText = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(results.uncounted) { row in
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(row.clock)
                            .font(.system(size: 17, weight: .semibold, design: .rounded).monospacedDigit())
                        Text(row.reason + (TimeParser.seconds(from: row.text).map { " · " + TimeParser.format($0) } ?? ""))
                            .font(.caption).foregroundStyle(Theme.secondary)
                    }
                    Spacer()
                    if !SessionRole.isWatching {
                        Button("На номер…") { assign = row; bibText = "" }
                            .font(.subheadline.weight(.semibold))
                    }
                }
            }
            Text("Импульс не сел на номер. «На номер…» переносит строку в протокол с пометкой правки.")
                .font(.caption2).foregroundStyle(Theme.secondary)
        }
        .alert("На номер", isPresented: Binding(get: { assign != nil }, set: { if !$0 { assign = nil } })) {
            TextField("Номер", text: $bibText).keyboardType(.numberPad)
            Button("Перенести") {
                if let row = assign, let n = Int(bibText) {
                    if let saved = results.assignUncounted(row.id, bib: n, mode: mode),
                       session.onCourse.contains(where: { $0.bib == n }) {
                        session.finished(saved.athlete, at: saved.date)
                    }
                }
                assign = nil
            }
            Button("Отмена", role: .cancel) { assign = nil }
        } message: {
            Text(assign.map { "Время суток \($0.clock) встанет на номер. Первая запись не затирается." } ?? "")
        }
    }
}

// MARK: - «Поделиться»

struct ShareItem: Identifiable {
    let id = UUID()
    let items: [Any]
}

struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}

// MARK: - Дисквалификация с причиной

struct DSQSheet: View {
    let result: RaceResult
    @EnvironmentObject var results: ResultsStore
    @Environment(\.dismiss) private var dismiss
    @State private var reason = "Пропуск ворот"
    @State private var gate = 0
    @State private var custom = ""

    static let reasons = ["Пропуск ворот", "Неправильное прохождение ворот", "Фальстарт", "Помощь посторонних",
                          "Снаряжение не по правилам", "Другое"]

    var body: some View {
        NavigationStack {
            Form {
                Section(result.athleteLabel + " · " + (result.seconds.map { TimeParser.format($0) } ?? result.text)) {
                    Picker("Причина", selection: $reason) { ForEach(Self.reasons, id: \.self) { Text($0).tag($0) } }
                        .pickerStyle(.inline).labelsHidden()
                    if reason.contains("ворот") {
                        Stepper(value: $gate, in: 0...99) { Text(gate == 0 ? "Номер ворот: не указан" : "Ворота № \(gate)") }
                    }
                    if reason == "Другое" { TextField("Причина", text: $custom) }
                }
                Section {
                    Text("Время сохраняется — DSQ можно снять смахиванием влево. В протоколе спортсмен без места в этой попытке, причина — в CSV и на странице результатов.")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                }
            }
            .navigationTitle("Дисквалификация")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("DSQ") {
                        var text = reason == "Другое" ? custom : reason
                        if reason.contains("ворот"), gate > 0 { text += " \(gate)" }
                        results.setDSQ(true, reason: text, for: result.id)
                        dismiss()
                    }
                    .disabled(reason == "Другое" && custom.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
    }
}

/// Текст для ячейки CSV. Строку, начинающуюся с «=», «+», «-», «@» (или табуляции), Excel читает
/// как формулу — имя из стартового списка могло бы выполнить её у тренера. Такой текст получает апостроф.
enum CSVText {
    static func safe(_ s: String) -> String {
        guard let c = s.first, "=+-@\t\r".contains(c) else { return s }
        return "'" + s
    }
}
