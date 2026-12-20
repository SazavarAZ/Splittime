import SwiftUI
import Charts

/// Вкладка «Статистика»: итоги тренировки по дню и виду гонки.
struct StatsView: View {
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var session: RaceSession
    @Environment(\.dismiss) private var dismiss
    /// Открыть сразу на текущей тренировке (кнопка «Статистика» на экране старта).
    private let initialCurrent: Bool
    /// Результаты текущей тренировки со стартового телефона (просмотр онлайн); nil — свои.
    private let remote: [RaceResult]?

    /// Вкладка «Протокол»: закрывать нечего, заголовок «Протокол».
    private let asTab: Bool
    /// Открыта окном из «Ещё»: кнопка «Готово».
    private let closable: Bool

    init(initialCurrent: Bool = false, remote: [RaceResult]? = nil, asTab: Bool = false, closable: Bool = false) {
        self.asTab = asTab
        self.closable = closable
        self.initialCurrent = initialCurrent || remote != nil
        self.remote = remote
        // Онлайн-статистику открывают ради неё самой — сразу показана.
        _showStats = State(initialValue: remote != nil)
    }
    @EnvironmentObject var disk: YandexDisk
    @EnvironmentObject var hub: HubController
    @State private var diskAlert = false
    @State private var day: Date?            // nil — все дни
    /// Тренировка выбранного дня (09.12.2026): за день их бывает несколько на разных склонах — рейтинг и протокол
    /// у каждой свой. nil — в этот день одна часть (тренировка или результаты вне тренировок).
    @State private var part: TrainingBounds.Key?
    /// Только текущая тренировка (с момента «Новая тренировка»).
    @State private var current = false
    @State private var didSetDefault = false
    /// День, выбранный сам при открытии (сегодня было пусто): когда пойдёт тренировка, вкладка «Протокол» перейдёт
    /// на «Текущую» — если тренер сам период не менял (проверка 09.12.2026: вкладка залипала на прошлом дне).
    @State private var autoDay: Date?
    @State private var mode: String?         // nil — все виды гонки
    @State private var share: ShareItem?
    /// Рейтинг спортсменов: по лучшей попытке или по сумме двух лучших.
    @AppStorage("stats.bySum") private var bySum = false
    @State private var editConditions = false
    @State private var publishAlert = false
    /// Выбор спортсменов для сравнения.
    @State private var picking = false
    @State private var picked: Set<Int> = []
    @State private var compareRows: [AthleteCompare.Row]?
    /// Статистика показана кнопкой «Показать статистику» (по умолчанию — только список попыток).
    @State private var showStats = false
    /// Удаление протокола выбранного дня (или тренировки) и одной попытки — только после подтверждения.
    @State private var confirmDeleteProtocol = false
    @State private var deleteAttempt: RaceResult?
    @AppStorage(SessionRole.storageKey) private var roleRaw = SessionRole.start.rawValue
    /// Роль «Я смотрю»: только просмотр — без удаления результатов и правки условий.
    private var watching: Bool { roleRaw == SessionRole.watch.rawValue }

    private static let dayFormat: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "d MMMM, EEEE"
        return f
    }()

    /// Статистика — не больше чем за один день: «Все дни» убраны. Текущая тренировка, если она идёт
    /// с прошлого дня, показывается за её последний день.
    /// Кэш на время отрисовки (09.12.2026): части дня и показанные результаты считались по 10 раз за отрисовку —
    /// вдвое медленнее, чем раньше. Ключ — всё, от чего они зависят.
    private final class Memo {
        var key: [AnyHashable] = []
        var filtered: [RaceResult] = []
        var partsKey: [AnyHashable] = []
        var parts: [TrainingBounds.Key] = []
        var modesKey: [AnyHashable] = []
        var modes: [String] = []
    }
    @State private var memo = Memo()

    private var memoBase: [AnyHashable] {
        [results.revision, results.spansRevision, results.trainingStart, results.trainingEnd ?? Date.distantPast,
         mode ?? "", day ?? Date.distantPast, current, Calendar.current.startOfDay(for: Date())]
    }

    /// Показанные результаты: один вид гонки (при нескольких видах «Все виды» не ранжирует их вместе —
    /// см. `modeChoices`), без демо при настоящих.
    private var filtered: [RaceResult] {
        if remote != nil { return RaceResult.withoutDemoIfReal(computeFiltered(mode: mode)) }   // онлайн — мало и меняется
        let key = memoBase + [part.map { AnyHashable($0) } ?? AnyHashable(0)]
        if key == memo.key { return memo.filtered }
        let value = RaceResult.withoutDemoIfReal(computeFiltered(mode: mode))
        memo.key = key
        memo.filtered = value
        return value
    }

    /// Виды гонки показанного периода (без учёта выбранного вида), последний по времени — первым.
    /// Без демо при настоящих и без служебных «видов» (журнал моста, копия наблюдателя) — они не выбираются сами.
    private var periodModes: [String] {
        let key = memoBase + [part.map { AnyHashable($0) } ?? AnyHashable(0), "modes"]
        if remote == nil, key == memo.modesKey { return memo.modes }
        var out: [String] = []
        let pool = RaceResult.withoutDemoIfReal(computeFiltered(mode: nil)).filter { !ResultsStore.serviceModes.contains($0.mode) }
        for r in pool.sorted(by: { $0.date > $1.date }) where !out.contains(r.mode) { out.append(r.mode) }
        memo.modesKey = key
        memo.modes = out
        return out
    }

    /// В периоде несколько видов, а выбраны «Все виды» — показать вид последнего результата: места и выгрузки
    /// разных видов вместе не считаются (09.12.2026: челнок за 9,8 с вставал первым среди лыжников).
    /// Выбранный вид в новом периоде (другой день, другая тренировка дня) не встречается — тоже выбрать заново,
    /// иначе протокол «залипал» пустым (проверка 09.12.2026).
    private func ensureSingleMode() {
        let modes = periodModes
        // Выбран список журнала моста (или копий наблюдателя) — оставить, пока такие записи в периоде есть.
        if let m = mode, ResultsStore.serviceModes.contains(m), !computeFiltered(mode: m).isEmpty { return }
        if let m = mode {
            if !modes.isEmpty, !modes.contains(m) { mode = modes.count > 1 ? modes.first : nil }
        } else if modes.count > 1 {
            mode = modes.first
        }
    }

    private func computeFiltered(mode: String?, keepService: Bool = false) -> [RaceResult] {
        // Онлайн у второго тренера выбора вида нет — один вид, последнего результата: места видов не смешиваются.
        if let remote { return mode == nil ? RaceResult.latestModeOnly(remote) : remote.filter { $0.mode == mode } }
        let cal = Calendar.current
        let bounds = results.bounds
        let shown = current ? nil : activePart
        // Тренировку на этом телефоне не начинали — «Текущая» как табло: только сегодня (проверка Алексея
        // 09.12.2026: табло пустое, а «Текущая» открывала вчерашние лыжи) и только последняя тренировка дня.
        let neverStarted = current && results.trainingStart == .distantPast
        let lastTrainingDay = current ? (neverStarted ? Date() : results.currentItems.map(\.date).max()) : nil
        // Часть дня — по последнему результату внутри тренировки: финиш после «Закончить» её не заменяет.
        let lastKey = neverStarted ? lastTrainingDay.flatMap { d in
            results.latestTrainingKey(results.items.filter { cal.isDate($0.date, inSameDayAs: d) }) } : nil
        let list = results.items.filter { r in
            guard mode == nil || r.mode == mode else { return false }
            if current {
                guard results.inCurrentTraining(r.date) else { return false }
                guard lastTrainingDay.map({ cal.isDate(r.date, inSameDayAs: $0) }) ?? true else { return false }
                return lastKey.map { bounds.key(r.date) == $0 } ?? true
            }
            guard let day, cal.isDate(r.date, inSameDayAs: day) else { return false }
            return shown.map { bounds.key(r.date) == $0 } ?? true
        }
        // «Все виды»: записи «Журнал моста» и копии наблюдателя рядом с настоящим видом не ранжируются с ним —
        // при одном настоящем виде они вставали первыми среди лыжников (проверка 09.12.2026). Только служебные
        // записи в периоде — показываются они.
        guard mode == nil, !keepService else { return list }
        let real = list.filter { !ResultsStore.serviceModes.contains($0.mode) }
        return real.isEmpty ? list : real
    }

    /// Пример тренировки (демо) ложится в последние 50 минут: только если там нет ни тренировки, ни настоящих
    /// результатов — иначе демо попало бы к ним.
    private var canShowSample: Bool {
        let since = Date().addingTimeInterval(-ResultsStore.sampleWindow)
        return !results.isTrainingActive && (results.trainingEnd ?? .distantPast) < since
            && !results.items.contains { !$0.isDemo && $0.date > since }
    }

    /// Части выбранного дня (с учётом выбранного вида): тренировки и промежутки вне тренировок.
    private var dayParts: [TrainingBounds.Key] {
        guard !current, remote == nil, let day else { return [] }
        if memo.partsKey == memoBase { return memo.parts }
        let items = mode == nil ? results.items : results.items.filter { $0.mode == mode }
        let value = results.bounds.parts(of: day, in: items)
        memo.partsKey = memoBase
        memo.parts = value
        return value
    }

    /// Показанная часть дня — считается при каждой отрисовке (09.12.2026): выбранная, если она ещё есть, иначе
    /// последняя тренировка дня (а не одиночный поздний финиш). Раньше выбор делался один раз при выборе дня, и
    /// вторая тренировка, появившаяся позже, смешивалась с первой — в рейтинге, выгрузке и удалении.
    private var activePart: TrainingBounds.Key? {
        let parts = dayParts
        guard parts.count > 1 else { return nil }
        if let part, parts.contains(part) { return part }
        return parts.last { $0.trainingStart != nil } ?? parts.last
    }

    /// Какая тренировка (или промежуток) показана: для подписей, условий, имён файлов и папки на Диске.
    private var shownKey: TrainingBounds.Key? {
        if remote != nil { return nil }
        if current {
            guard results.trainingStart != .distantPast else { return nil }
            let last = results.currentItems.map(\.date).max() ?? results.trainingStart
            return results.bounds.key(last)
        }
        if let a = activePart { return a }
        let parts = dayParts
        return parts.count == 1 ? parts.first : nil
    }

    /// Вкладка «Протокол» открылась на прошлом дне, потому что сегодня было пусто: началась тренировка или пошли
    /// сегодняшние заезды — показать «Текущую».
    private func followTraining() {
        guard let a = autoDay else { return }
        if current { autoDay = nil; return }   // тренер сам перешёл на «Текущую»
        guard day == a else { autoDay = nil; return }   // тренер сам выбрал другой период
        let started = results.trainingStart != .distantPast
        let hasCurrent = started ? !results.currentItems.isEmpty || results.isTrainingActive : !results.boardItems.isEmpty
        guard hasCurrent else { return }
        autoDay = nil
        current = true
        day = nil
        part = nil
        ensureSingleMode()
    }

    /// Выбрать день: показана будет последняя тренировка дня (время разных тренировок не смешивается).
    private func select(day d: Date) {
        current = false
        day = d
        part = nil
    }

    /// Вид гонки в подписях и выгрузках: выбранный; у второго тренера и при одном виде — тот, что показан.
    private var disciplineTitle: String {
        if let mode { return mode }
        let modes = Set(filtered.map(\.mode))
        return modes.count == 1 ? (modes.first ?? "Все виды") : "Все виды"
    }

    private var title: String {
        return "\(periodText) · \(mode ?? (remote != nil ? filtered.first?.mode : nil) ?? "все виды")"
    }

    private static let clockFormat: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm"
        return f
    }()

    private static let timeFormat: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "d MMMM, HH:mm"
        return f
    }()

    /// Подпись выбранного периода — в фильтре, отчётах и на Яндекс Диске.
    private var periodText: String {
        if remote != nil { return "Текущая тренировка (онлайн)" }
        if current {
            let start = results.trainingStart == .distantPast ? nil : results.trainingStart
            if let end = results.trainingEnd, let start {
                return "Последняя тренировка (\(Self.timeFormat.string(from: start)) – \(Self.clockFormat.string(from: end)))"
            }
            return "Текущая тренировка" + (start.map { " (с \(Self.timeFormat.string(from: $0)))" } ?? "")
        }
        guard let day else { return "Выберите день" }
        return Self.dayFormat.string(from: day) + (activePart.map { " · " + results.bounds.title($0) } ?? "")
    }

    /// К чему относятся условия: показанная часть дня — по любому её результату (тренировка и её день; для
    /// промежутка вне тренировок — сам день, а не полночь, которая могла попасть во вчерашнюю тренировку).
    private var conditionsDate: Date? {
        if remote != nil { return nil }
        if let d = filtered.first?.date { return d }
        return current ? results.currentDay : day.map { $0.addingTimeInterval(12 * 3600) }
    }
    private var conditionsText: String { conditionsDate.map { results.conditions(for: $0).summary } ?? "" }

    /// Дата для имён файлов и папки.
    private var fileDate: Date { current ? (TrainingStats(filtered).start ?? Date()) : (day ?? Date()) }

    /// «ГГГГ-ММ-ДД» и время начала показанной тренировки («ГГГГ-ММ-ДД 09-00»): у двух тренировок дня — разные
    /// файлы и папки на Яндекс Диске, вечерняя выгрузка не затирает утреннюю (09.12.2026).
    private var fileStamp: String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        let t = DateFormatter()
        t.locale = Locale(identifier: "en_US_POSIX")
        t.dateFormat = "HH-mm"
        switch shownKey {
        case .training(let start, let d)?:
            return f.string(from: d) + " " + (Calendar.current.isDate(start, inSameDayAs: d) ? t.string(from: start) : "00-00")
        case .outside(let d, let after?)?:
            return f.string(from: d) + " после " + t.string(from: after)
        default:
            return f.string(from: fileDate)
        }
    }

    var body: some View {
        let stats = TrainingStats(filtered)
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    if results.loadFailed {
                        // Файл результатов не прочитался: история не показана, но не потеряна — копия сохранена.
                        Label("Файл результатов не удалось прочитать — прошлые результаты не показаны. Копия файла сохранена в папке приложения; новые результаты записываются как обычно.",
                              systemImage: "exclamationmark.triangle.fill")
                            .font(.footnote).foregroundStyle(Theme.wait)
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
                    }
                    if remote == nil { filters } else {
                        Label("Текущая тренировка со стартового телефона — обновляется сама", systemImage: "dot.radiowaves.left.and.right")
                            .font(.footnote).foregroundStyle(Theme.best)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if let d = conditionsDate { conditionsCard(d) }
                    if stats.attempts == 0 && remote != nil {
                        Card { Text("Результатов в текущей тренировке пока нет.").foregroundStyle(Theme.secondary) }
                    } else if stats.attempts == 0 {
                        Card {
                            VStack(alignment: .leading, spacing: 12) {
                                Text("За выбранный период результатов нет. Статистика появится после первых попыток на вкладке «Тренировка».")
                                    .foregroundStyle(Theme.secondary)
                                // Демо ложится в последние 50 минут — во время тренировки, вскоре после неё или рядом
                                // с настоящими результатами оно смешалось бы с ними. Тогда кнопки нет (09.12.2026).
                                if canShowSample {
                                    Button {
                                        results.addSampleTraining()
                                        select(day: Calendar.current.startOfDay(for: Date()))
                                        mode = nil
                                    } label: {
                                        Label("Показать пример тренировки (демо)", systemImage: "wand.and.stars")
                                            .frame(maxWidth: .infinity)
                                    }
                                    .buttonStyle(.borderedProminent)
                                }
                            }
                        }
                    } else {
                        // Статистика (лучшее, ход трассы, таблица) — только по кнопке; при каждом открытии вкладки
                        // она снова убрана. Данные тренировки (все попытки) видны всегда.
                        Button {
                            withAnimation { showStats.toggle() }
                        } label: {
                            Label(showStats ? "Убрать статистику" : "Показать статистику",
                                  systemImage: showStats ? "chart.bar.xaxis" : "chart.bar.fill")
                                .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        .buttonStyle(.borderedProminent)
                        if !showStats { attemptsCard(stats) }
                    }
                    if stats.attempts > 0 && showStats {
                        summary(stats)
                        if stats.times.count > 1 {
                            Card {
                                VStack(alignment: .leading, spacing: 10) {
                                    SectionLabel("Ход трассы за тренировку")
                                    TrackTrendChart(results: stats.results, name: { bib in
                                        stats.athletes.first { $0.athlete == bib }?.name
                                    })
                                }
                            }
                        }
                        athletesCard(stats)
                        if remote == nil && results.hasDemo && !watching {
                            Button("Удалить демо-результаты", role: .destructive) { results.removeDemo() }
                                .font(.subheadline.weight(.semibold))
                        }
                    }
                    let heatNotes = Array(Set(stats.results.compactMap(\.heatNote))).sorted()
                    if !heatNotes.isEmpty {
                        Card {
                            VStack(alignment: .leading, spacing: 6) {
                                SectionLabel("Заезды")
                                ForEach(heatNotes, id: \.self) { Text($0).font(.subheadline.monospacedDigit()) }
                            }
                        }
                    }
                    if remote == nil, !results.uncounted.isEmpty {
                        Card {
                            VStack(alignment: .leading, spacing: 8) {
                                SectionLabel("Не в зачёт")
                                UncountedTape(mode: mode ?? session.variant.title)
                            }
                        }
                    }
                    // Ненужный протокол (пробный день, демо, ошибочная тренировка) — удалить целиком, с подтверждением.
                    if remote == nil && !watching && stats.attempts > 0 {
                        Button(role: .destructive) { confirmDeleteProtocol = true } label: {
                            Label("Удалить этот протокол", systemImage: "trash")
                                .frame(maxWidth: .infinity, minHeight: 44)
                        }
                        .buttonStyle(.bordered)
                        .tint(.red)
                        .padding(.top, 8)
                    }
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle(asTab ? "Протокол" : "Статистика")
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    if (initialCurrent && !asTab) || closable { Button("Готово") { dismiss() } } else { GuidesButton() }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Menu {
                        Button { share = excelItem(stats) } label: {
                            Label("Excel (.xlsx) — статистика и графики", systemImage: "tablecells")
                        }
                        Button { share = pdfItem(stats) } label: {
                            Label("PDF — протокол с логотипом", systemImage: "doc.richtext")
                        }
                        Button { share = exportItem(stats) } label: {
                            Label("CSV — протокол (номера и попытки)", systemImage: "doc.plaintext")
                        }
                        // FIS XML: время до сотых без округления — места как в протоколе соревнования (08.12.2026).
                        Button { share = fisItem(TrainingStats(filtered, fis: true)) } label: {
                            Label("FIS XML — для программ соревнований", systemImage: "chevron.left.forwardslash.chevron.right")
                        }
                        Divider()
                        Button { sendToDisk(stats) } label: {
                            Label("Отправить на Яндекс Диск", systemImage: "icloud.and.arrow.up")
                        }
                        .disabled(disk.uploading)
                        Button { publish(stats) } label: {
                            Label("Опубликовать протокол (ссылка)", systemImage: "link")
                        }
                        .disabled(disk.uploading)
                    } label: {
                        if disk.uploading { ProgressView() } else { Image(systemName: "square.and.arrow.up") }
                    }
                    .disabled(stats.attempts == 0)
                    .accessibilityLabel("Выгрузить статистику")
                }
            }
            .sheet(item: $share) { ShareSheet(items: $0.items) }
            .confirmationDialog("Удалить протокол «\(periodText)\(mode.map { " · " + $0 } ?? "")»?",
                                isPresented: $confirmDeleteProtocol, titleVisibility: .visible) {
                Button("Удалить \(deletable.count) \(Self.resultsWord(deletable.count)) — насовсем", role: .destructive) {
                    deleteProtocol()
                }
            } message: {
                Text(results.trainingSpanNote(current: current, deletable: deletable, shown: filtered)
                     + "Результаты пропадут из протокола, табло и статистики, восстановить их нельзя. Если протокол может понадобиться — сначала выгрузите его (значок вверху справа).")
            }
            .confirmationDialog(deleteAttempt.map { "Удалить попытку \($0.athleteLabel) · \($0.seconds.map { TimeParser.format($0) } ?? $0.text)?" } ?? "",
                                isPresented: Binding(get: { deleteAttempt != nil }, set: { if !$0 { deleteAttempt = nil } }),
                                titleVisibility: .visible) {
                Button("Удалить попытку", role: .destructive) {
                    if let r = deleteAttempt { results.delete(ids: [r.id]) }
                    deleteAttempt = nil
                }
            } message: {
                Text("Восстановить её будет нельзя.")
            }
            .sheet(isPresented: Binding(get: { compareRows != nil }, set: { if !$0 { compareRows = nil } })) {
                AthleteCompareView(rows: compareRows ?? [])
            }
            .sheet(isPresented: $editConditions) {
                if let d = conditionsDate { ConditionsEditor(date: d) }
            }
            .alert("Протокол опубликован", isPresented: $publishAlert) {
                if let url = disk.publicURL {
                    Button("Скопировать ссылку") { UIPasteboard.general.url = url }
                    Button("Поделиться") { share = ShareItem(items: [url]) }
                }
                Button("OK", role: .cancel) {}
            } message: {
                Text(disk.lastMessage ?? "")
            }
            .alert("Яндекс Диск", isPresented: $diskAlert) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(disk.lastMessage ?? "")
            }
        }
    }

    /// Книга Excel со сводкой, таблицами и диаграммами.
    private func excelItem(_ stats: TrainingStats) -> ShareItem? {
        let period = periodText
        let data = TrainingReport.workbook(stats, period: period, discipline: disciplineTitle, conditions: conditionsText)
        let name = "Тренировка_\(fileStamp.replacingOccurrences(of: " ", with: "_")).xlsx"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(name)
        guard (try? data.write(to: url, options: .atomic)) != nil else { return nil }
        return ShareItem(items: [url])
    }

    /// Отправка выбранной тренировки на Яндекс Диск — только по нажатию.
    /// Папка «Тренировка ГГГГ-ММ-ДД», внутри Excel-отчёт, CSV и JSON (исходные результаты).
    private func sendToDisk(_ stats: TrainingStats) {
        guard disk.isSignedIn else {
            disk.lastMessage = "Сначала войдите в Яндекс Диск: «?» → «Настройки» → «Результаты и данные»."
            diskAlert = true
            return
        }
        let folder = diskFolder
        let kind = (disciplineTitle).replacingOccurrences(of: "/", with: "-")
        let period = periodText
        let items = filtered
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        enc.dateEncodingStrategy = .iso8601
        let cond = conditionsText
        var files = [
            YandexDisk.UploadFile(name: "\(kind).xlsx",
                                  data: TrainingReport.workbook(stats, period: period, discipline: disciplineTitle, conditions: cond)),
            YandexDisk.UploadFile(name: "\(kind).csv",
                                  data: Data(stats.protocolCSV(date: period, discipline: disciplineTitle, conditions: cond).utf8)),
            YandexDisk.UploadFile(name: "\(kind).pdf",
                                  data: PDFReport.make(stats, period: period, discipline: disciplineTitle,
                                                       conditions: cond, bySum: bySum)),
        ]
        if let json = try? enc.encode(items) {
            files.append(YandexDisk.UploadFile(name: "\(kind).json", data: json))
        }
        Task {
            await disk.upload(files, folder: folder)
            diskAlert = true
        }
    }

    /// Папка на Яндекс Диске: «Тренировка ГГГГ-ММ-ДД ЧЧ-ММ» (своя у каждой тренировки дня) или «Все тренировки».
    private var diskFolder: String {
        (current || day != nil) ? "Тренировка \(fileStamp)" : "Все тренировки"
    }

    /// Протокол в формате FIS XML: коды FIS и старта пустые — их заполняет секретарь соревнований.
    private func fisItem(_ stats: TrainingStats) -> ShareItem? {
        let xml = FISXMLExport.make(stats, header: .init(date: fileDate, eventName: mode ?? ""), bySum: bySum)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("FIS_\(fileStamp.replacingOccurrences(of: " ", with: "_")).xml")
        guard (try? xml.write(to: url, atomically: true, encoding: .utf8)) != nil else { return nil }
        return ShareItem(items: [url])
    }

    /// PDF-протокол с логотипом: по группам, места, попытки, лучшее, сумма двух лучших.
    private func pdfItem(_ stats: TrainingStats) -> ShareItem? {
        let data = PDFReport.make(stats, period: periodText, discipline: disciplineTitle,
                                  conditions: conditionsText, bySum: bySum)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Протокол_\(fileStamp.replacingOccurrences(of: " ", with: "_")).pdf")
        guard (try? data.write(to: url, options: .atomic)) != nil else { return nil }
        return ShareItem(items: [url])
    }

    /// Опубликовать PDF-протокол на Яндекс Диске и получить ссылку для тренера и родителей.
    /// Повторная публикация заменяет файл — ссылка остаётся прежней.
    private func publish(_ stats: TrainingStats) {
        guard disk.isSignedIn else {
            disk.lastMessage = "Сначала войдите в Яндекс Диск: «?» → «Настройки» → «Результаты и данные»."
            diskAlert = true
            return
        }
        let data = PDFReport.make(stats, period: periodText, discipline: disciplineTitle,
                                  conditions: conditionsText, bySum: bySum)
        let folder = diskFolder
        Task {
            if await disk.publish(YandexDisk.UploadFile(name: "Протокол.pdf", data: data), folder: folder) != nil {
                publishAlert = true
            } else {
                diskAlert = true
            }
        }
    }

    // MARK: Условия

    private func conditionsCard(_ d: Date) -> some View {
        let c = results.conditions(for: d)
        return Card(padding: 12) {
            HStack(alignment: .top, spacing: 10) {
                VStack(alignment: .leading, spacing: 4) {
                    SectionLabel("Условия тренировки")
                    if c.isEmpty {
                        Text("Не записаны: трасса, погода, снег, мазь.").font(.caption).foregroundStyle(Theme.secondary)
                    } else {
                        Text(c.summary).font(.caption).foregroundStyle(Theme.text)
                    }
                }
                Spacer()
                if !watching {
                    Button(c.isEmpty ? "Добавить" : "Изменить") { editConditions = true }
                        .font(.caption.weight(.bold))
                        .buttonStyle(.bordered)
                }
            }
        }
    }

    private func exportItem(_ stats: TrainingStats) -> ShareItem? {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Протокол.csv")
        let period = periodText
        let csv = stats.protocolCSV(date: period, discipline: disciplineTitle, conditions: conditionsText)
        guard (try? csv.write(to: url, atomically: true, encoding: .utf8)) != nil else { return nil }
        return ShareItem(items: [url])
    }

    // MARK: Фильтры

    private var filters: some View {
        Card(padding: 12) {
          VStack(spacing: 8) {
            HStack(spacing: 10) {
                Menu {
                    Button {
                        current = true; day = nil; part = nil
                    } label: {
                        Label(results.trainingEnd == nil ? "Текущая тренировка" : "Последняя тренировка", systemImage: "stopwatch")
                    }
                    Divider()
                    ForEach(TrainingStats.trainingDays(results.items), id: \.self) { d in
                        Button(Self.dayFormat.string(from: d)) { select(day: d) }
                    }
                } label: {
                    filterLabel(icon: current ? "stopwatch" : "calendar", text: current ? (results.trainingEnd == nil ? "Текущая тренировка" : "Последняя тренировка") : (day.map { Self.dayFormat.string(from: $0) } ?? "Выберите день"))
                }
                Menu {
                    // Несколько видов в периоде — «Все виды» не предлагаем: места разных видов не смешиваются.
                    if periodModes.count <= 1 { Button("Все виды") { mode = nil } }
                    ForEach(RaceVariant.allCases) { v in
                        Button(v.title) { mode = v.title }
                    }
                    // Записи журнала моста и копии наблюдателя — отдельно, своим списком (в «Все виды» их нет).
                    let service = Set(computeFiltered(mode: nil, keepService: true).map(\.mode))
                        .intersection(ResultsStore.serviceModes).sorted()
                    if !service.isEmpty {
                        Divider()
                        ForEach(service, id: \.self) { m in Button(m) { mode = m } }
                    }
                } label: {
                    filterLabel(icon: "flag.checkered", text: disciplineTitle)
                }
            }
            // Несколько тренировок в выбранный день — выбор тренировки: у каждой свой протокол и рейтинг.
            let dayParts = self.dayParts
            if dayParts.count > 1 {
                Menu {
                    ForEach(dayParts, id: \.self) { k in
                        Button(results.bounds.title(k)) { part = k }
                    }
                } label: {
                    filterLabel(icon: "clock", text: activePart.map { results.bounds.title($0) } ?? "Тренировка")
                }
            }
          }
        }
        .onReceive(hub.$statsDay) { d in
            guard let d else { return }
            didSetDefault = true
            mode = nil
            select(day: Calendar.current.startOfDay(for: d))
            hub.statsDay = nil
            ensureSingleMode()
        }
        // Пришёл результат другого вида или выбран другой период — снова один вид (места не смешиваются).
        .onReceive(results.$items) { _ in DispatchQueue.main.async { ensureSingleMode(); followTraining() } }
        .onChange(of: results.trainingStart) { _ in DispatchQueue.main.async { followTraining() } }
        .onChange(of: day) { _ in ensureSingleMode() }
        .onChange(of: current) { _ in ensureSingleMode() }
        .onChange(of: part) { _ in ensureSingleMode() }
        .onAppear {
            // По умолчанию — текущая тренировка, если в ней уже есть попытки; иначе последний день.
            guard !didSetDefault else { return }
            didSetDefault = true
            // Тренировку не начинали — «Текущая» только сегодняшняя (как табло); сегодня пусто — последний день.
            let hasCurrent = results.trainingStart == .distantPast ? !results.boardItems.isEmpty : !results.currentItems.isEmpty
            // Вкладка «Протокол» тоже: тренировку не начинали и сегодня пусто — последний день (проверка 09.12.2026).
            if hasCurrent || remote != nil || (initialCurrent && results.trainingStart != .distantPast) {
                current = true
            } else if day == nil, let latest = TrainingStats.trainingDays(results.items).first {
                select(day: latest)
                if initialCurrent { autoDay = latest }
            }
            ensureSingleMode()
        }
    }

    private func filterLabel(icon: String, text: String) -> some View {
        HStack(spacing: 6) {
            Image(systemName: icon)
            Text(text).lineLimit(1)
            Image(systemName: "chevron.down").font(.caption2)
        }
        .font(.subheadline.weight(.semibold))
        .foregroundStyle(Theme.text)
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity)
        .background(RoundedRectangle(cornerRadius: 12).fill(Theme.cardHighlight))
    }

    // MARK: Сводка

    /// Попытки за период по порядку: время, номер и имя, результат — без лучшего, среднего и мест.
    private func attemptsCard(_ s: TrainingStats) -> some View {
        let list = filtered.sorted { $0.date < $1.date }
        return Card {
            VStack(alignment: .leading, spacing: 8) {
                SectionLabel("Попытки · \(list.count)")
                ForEach(list) { r in
                    HStack(spacing: 10) {
                        Text(Self.clockFormat.string(from: r.date)).foregroundStyle(Theme.secondary)
                            .frame(width: 52, alignment: .leading)
                        Text(r.athleteLabel).foregroundStyle(Theme.text).lineLimit(1)
                        Spacer()
                        Text(r.seconds.map { TimeParser.format($0) } ?? r.text).foregroundStyle(Theme.text)
                    }
                    .font(.system(size: 16, weight: .semibold, design: .rounded).monospacedDigit())
                    .contentShape(Rectangle())
                    // Долгое нажатие на попытку — удалить её (с подтверждением).
                    .contextMenu {
                        if remote == nil && !watching {
                            Button(role: .destructive) { deleteAttempt = r } label: { Label("Удалить попытку", systemImage: "trash") }
                        }
                    }
                }
            }
        }
    }

    /// Что удалит «Удалить этот протокол»: выбранный день и вид, а у текущей тренировки — вся она за все дни
    /// (выбранного вида). Список показывает тренировку, идущую с прошлого дня, только за последний день, и раньше
    /// удалялся только он: вчерашние финиши той же тренировки оставались на табло, у родителей и в местах,
    /// хотя окно называло всю тренировку (аудит 09.12.2026).
    private var deletable: [RaceResult] {
        if remote != nil { return [] }
        return results.protocolDeletion(current: current, shown: filtered, mode: mode)
    }

    /// Удалить показанный протокол (см. `deletable`). Затем показать последний оставшийся день,
    /// чтобы экран не оставался пустым.
    private func deleteProtocol() {
        // Удаляют протокол идущей тренировки («Текущая» или её часть в выбранном дне) — она идёт дальше: отметку
        // «шла без перерыва до…» не опускаем (проверка 10.12.2026: в виде дня тренировка закрывалась на начале).
        let ids = Set(deletable.map(\.id))
        let running = results.isTrainingActive && results.currentItems.contains { ids.contains($0.id) }
        results.delete(ids: ids, recheck: !running)
        if !current {
            if let d = TrainingStats.trainingDays(results.items).first { select(day: d) } else { day = nil; part = nil }
        }
    }

    static func resultsWord(_ n: Int) -> String {
        let m10 = n % 10, m100 = n % 100
        if m10 == 1 && m100 != 11 { return "результат" }
        if (2...4).contains(m10) && !(12...14).contains(m100) { return "результата" }
        return "результатов"
    }

    private func summary(_ s: TrainingStats) -> some View {
        let best = s.bestResult
        return VStack(spacing: 10) {
            Card(padding: 18) {
                VStack(alignment: .leading, spacing: 4) {
                    SectionLabel("Лучшее время тренировки", color: Theme.accent)
                    Text(best?.seconds.map { TimeParser.format($0) } ?? "—")
                        .font(Theme.digits(56))
                        .foregroundStyle(Theme.best)
                    Text(best.map { $0.athlete == nil ? "Без номера" : "Спортсмен " + $0.athleteLabel } ?? " ")
                        .font(.headline).foregroundStyle(Theme.text)
                }
            }
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10),
                                GridItem(.flexible())], spacing: 10) {
                tile("Попыток", "\(s.attempts)")
                tile("Спортсменов", "\(s.athleteCount)")
                tile("DNF", "\(s.dnfCount)", color: s.dnfCount > 0 ? Theme.worst : Theme.text)
                tile("Среднее", s.average.map { TimeParser.rounded($0) } ?? "—")
                tile("Медиана", s.median.map { TimeParser.rounded($0) } ?? "—")
                tile("Разброс", s.spread.map { String(format: "±%.2f", $0) } ?? "—")
            }
        }
    }

    private func tile(_ label: String, _ value: String, color: Color = Theme.text) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            SectionLabel(label)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            Text(value)
                .font(Theme.digits(22))
                .foregroundStyle(color)
                .lineLimit(1)
                .minimumScaleFactor(0.5)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Theme.card))
    }

    // MARK: Спортсмены

    private func athletesCard(_ s: TrainingStats) -> some View {
        Card {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    SectionLabel(bySum ? "Спортсмены · по сумме двух лучших" : "Спортсмены · по лучшему времени")
                    Spacer()
                    Button(picking ? "Отмена" : "Сравнить") { picking.toggle(); picked = [] }
                        .font(.subheadline.weight(.semibold))
                }
                if picking {
                    HStack {
                        Text(picked.count < 2 ? "Отметьте двух и больше спортсменов" : "Выбрано: \(picked.count)")
                            .font(.caption).foregroundStyle(Theme.secondary)
                        Spacer()
                        Button("Сравнить выбранных") { compareRows = AthleteCompare.rows(s.athletes, selected: picked) }
                            .buttonStyle(.borderedProminent).tint(Theme.accent)
                            .disabled(picked.count < 2)
                    }
                }
                if s.hasTwoRuns {
                    Picker("Рейтинг", selection: $bySum) {
                        Text("По лучшей").tag(false)
                        Text("Сумма 2 лучших").tag(true)
                    }
                    .pickerStyle(.segmented)
                }
                let sumMode = bySum && s.hasTwoRuns
                let list = sumMode ? s.byTwoRunSum : s.athletes
                HStack {
                    Text("№").frame(width: 56, alignment: .leading)
                    Text("Попыт.").frame(width: 50, alignment: .trailing)
                    Spacer()
                    Text("Лучшее").frame(width: 76, alignment: .trailing)
                    Text(sumMode ? "Сумма" : "Среднее").frame(width: 76, alignment: .trailing)
                    Spacer().frame(width: 20)
                }
                .font(.caption2.weight(.semibold))
                .foregroundStyle(Theme.secondary)
                ForEach(Array(list.enumerated()), id: \.element.id) { i, a in
                  HStack(spacing: 8) {
                    if picking {
                        Image(systemName: picked.contains(a.id) ? "checkmark.circle.fill" : "circle")
                            .font(.title3).foregroundStyle(picked.contains(a.id) ? Theme.accent : Theme.secondary)
                    }
                    NavigationLink {
                        AthleteStatsView(stats: a, results: s.results.filter { $0.athlete == a.athlete })
                    } label: {
                      VStack(alignment: .leading, spacing: 2) {
                        HStack {
                            Text(a.athlete.map { String(format: "%03d", $0) } ?? "—")
                                .font(.system(size: 17, weight: .bold, design: .rounded).monospacedDigit())
                                .foregroundStyle(i == 0 && TrainingStats.isRanked(a, bySum: sumMode) ? Theme.best : Theme.text)
                                .frame(width: 56, alignment: .leading)
                            Text("\(a.attempts)")
                                .frame(width: 50, alignment: .trailing)
                                .foregroundStyle(Theme.secondary)
                            Spacer()
                            Text(a.best.map { TimeParser.format($0) } ?? "DNF")
                                .frame(width: 76, alignment: .trailing)
                                .foregroundStyle(Theme.text)
                            Text((sumMode ? a.twoRunSum : a.average).map { TimeParser.format($0) } ?? "—")
                                .frame(width: 76, alignment: .trailing)
                                .foregroundStyle(sumMode ? Theme.text : Theme.secondary)
                            TrendIcon(trend: a.trend).frame(width: 20)
                        }
                        .font(.system(size: 15, weight: .semibold, design: .rounded).monospacedDigit())
                        if a.name != nil || a.group != nil {
                            Text([a.name, a.group].compactMap { $0 }.joined(separator: " · "))
                                .font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                        }
                      }
                    }
                    .buttonStyle(.plain)
                    .disabled(picking)
                  }
                  .contentShape(Rectangle())
                  .onTapGesture {
                      guard picking else { return }
                      if picked.contains(a.id) { picked.remove(a.id) } else { picked.insert(a.id) }
                  }
                    if i < list.count - 1 { Divider().overlay(Theme.text.opacity(0.08)) }
                }
                Text("Стрелка — прогресс: последняя попытка быстрее первой (зелёная вниз) или медленнее (красная вверх). Нажмите на спортсмена, чтобы увидеть все попытки.")
                    .font(.caption2).foregroundStyle(Theme.secondary)
            }
        }
    }
}

/// Стрелка прогресса.
struct TrendIcon: View {
    let trend: Double?
    var body: some View {
        if let t = trend, abs(t) >= 0.0005 {
            Image(systemName: t < 0 ? "arrow.down.right" : "arrow.up.right")
                .font(.caption.weight(.bold))
                .foregroundStyle(t < 0 ? Theme.best : Theme.worst)
                .accessibilityLabel(t < 0 ? "быстрее" : "медленнее")
        } else {
            Text("·").foregroundStyle(Theme.secondary)
        }
    }
}

/// График времени по попыткам: одна серия, пунктир — среднее, касание показывает значение.
struct AttemptsChart: View {
    let times: [Double]
    let average: Double?
    var height: CGFloat = 200
    @State private var selected: Int?

    var body: some View {
        let lo = (times.min() ?? 0), hi = (times.max() ?? 1)
        let pad = max(0.05, (hi - lo) * 0.15)
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                if let i = selected, times.indices.contains(i) {
                    Text("Попытка \(i + 1): ").foregroundColor(Theme.secondary)
                    + Text(TimeParser.format(times[i])).foregroundColor(Theme.text).bold()
                } else {
                    Text("Коснитесь графика, чтобы увидеть время").foregroundStyle(Theme.secondary)
                }
                Spacer()
                if let average {
                    Text("среднее \(TimeParser.format(average))").foregroundStyle(Theme.secondary)
                }
            }
            .font(.caption.monospacedDigit())

            Chart {
                if let average {
                    RuleMark(y: .value("Среднее", average))
                        .foregroundStyle(Theme.text.opacity(0.35))
                        .lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 4]))
                }
                ForEach(Array(times.enumerated()), id: \.offset) { i, t in
                    LineMark(x: .value("Попытка", Double(i + 1)), y: .value("Время, с", t))
                        .foregroundStyle(Theme.accent)
                        .lineStyle(StrokeStyle(lineWidth: 2))
                        .interpolationMethod(.monotone)
                    PointMark(x: .value("Попытка", Double(i + 1)), y: .value("Время, с", t))
                        .foregroundStyle(selected == i ? Theme.text : Theme.accent)
                        .symbolSize(selected == i ? 120 : 50)
                }
                if let i = selected, times.indices.contains(i) {
                    RuleMark(x: .value("Попытка", Double(i + 1)))
                        .foregroundStyle(Theme.text.opacity(0.25))
                }
            }
            .chartYScale(domain: (lo - pad)...(hi + pad))
            .chartXScale(domain: 0.5...(Double(times.count) + 0.5))
            .chartXAxis {
                AxisMarks(values: .automatic(desiredCount: min(times.count, 8))) { _ in
                    AxisGridLine()
                    AxisValueLabel()
                }
            }
            .chartYAxis {
                AxisMarks(position: .leading, values: .automatic(desiredCount: 4)) { value in
                    AxisGridLine()
                    AxisValueLabel {
                        if let v = value.as(Double.self) {
                            Text(TimeParser.format(v)).foregroundColor(Theme.secondary)
                        }
                    }
                }
            }
            .chartOverlay { proxy in
                GeometryReader { geo in
                    Rectangle().fill(.clear).contentShape(Rectangle())
                        .gesture(DragGesture(minimumDistance: 0)
                            .onChanged { g in
                                let x = g.location.x - geo[proxy.plotAreaFrame].origin.x
                                if let v: Double = proxy.value(atX: x) {
                                    selected = min(times.count - 1, max(0, Int(v.rounded()) - 1))
                                }
                            }
                            .onEnded { _ in })
                }
            }
            .frame(height: height)
            .accessibilityLabel("График времени по попыткам, попыток: \(times.count)")
        }
    }
}

/// Все попытки одного спортсмена.
struct AthleteStatsView: View {
    let stats: AthleteStats
    let results: [RaceResult]

    private static let timeFormat: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f
    }()

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible())], spacing: 10) {
                    tile("Лучшее", stats.best.map { TimeParser.format($0) } ?? "—", Theme.best)
                    tile("Среднее", stats.average.map { TimeParser.rounded($0) } ?? "—", Theme.text)
                    tile("Разброс", stats.spread.map { String(format: "±%.2f", $0) } ?? "—", Theme.text)
                    tile("Прогресс", stats.trend.map { String(format: "%+.2f", $0) } ?? "—",
                         (stats.trend ?? 0) < 0 ? Theme.best : (stats.trend ?? 0) > 0 ? Theme.worst : Theme.text)
                }
                if stats.times.count > 1 {
                    Card {
                        VStack(alignment: .leading, spacing: 10) {
                            SectionLabel("Попытки")
                            AttemptsChart(times: stats.times, average: stats.average)
                        }
                    }
                }
                Card {
                    VStack(alignment: .leading, spacing: 8) {
                        SectionLabel("Все попытки · \(stats.attempts)")
                        ForEach(Array(results.enumerated()), id: \.element.id) { i, r in
                            HStack {
                                Text("\(i + 1)").foregroundStyle(Theme.secondary).frame(width: 28, alignment: .leading)
                                Text(Self.timeFormat.string(from: r.date)).foregroundStyle(Theme.secondary)
                                Spacer()
                                Text(r.seconds.map { TimeParser.format($0) } ?? r.text)
                                    .foregroundStyle(r.seconds != nil && r.seconds == stats.best ? Theme.best : Theme.text)
                                if let s = r.seconds, let best = stats.best {
                                    Text(TimeParser.formatGap(s - best))
                                        .foregroundStyle(Theme.secondary)
                                        .frame(width: 70, alignment: .trailing)
                                }
                            }
                            .font(.system(size: 16, weight: .semibold, design: .rounded).monospacedDigit())
                        }
                    }
                }
            }
            .padding()
        }
        .background(Theme.background.ignoresSafeArea())
        .navigationTitle(stats.athlete == nil ? "Без номера" : stats.label)
        .navigationBarTitleDisplayMode(.inline)
    }

    private func tile(_ label: String, _ value: String, _ color: Color) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            SectionLabel(label).lineLimit(1).minimumScaleFactor(0.6)
            Text(value).font(Theme.digits(26)).foregroundStyle(color).lineLimit(1).minimumScaleFactor(0.5)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Theme.card))
    }
}
