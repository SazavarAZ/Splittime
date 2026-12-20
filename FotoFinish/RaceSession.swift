import Foundation

/// Вариант гонки. Главный экран — лыжи и сноуборд, остальные — на вкладке «Режимы».
enum RaceVariant: String, CaseIterable, Identifiable {
    case ski, timeTrial, shuttle, parallel, turn, shortTrack

    var id: String { rawValue }

    var title: String {
        switch self {
        case .ski: return "Лыжи / сноуборд"
        case .timeTrial: return "По времени"
        case .shuttle: return "Челночный бег"
        case .parallel: return "Параллельный старт"
        case .turn: return "Последовательный старт"
        case .shortTrack: return "Шорт-трек"
        }
    }

    var subtitle: String {
        switch self {
        case .ski: return "Старт по номеру, один спортсмен на трассе"
        case .timeTrial: return "Classic: старт — финиш, промежуточные отсечки"
        case .shuttle: return "Челнок с заданным числом отрезков"
        case .parallel: return "Один старт и до 14 финишей"
        case .turn: return "Друг за другом, до 20 спортсменов на трассе"
        case .shortTrack: return "Круги на одном датчике"
        }
    }

    var icon: String {
        switch self {
        case .ski: return "figure.skiing.downhill"
        case .timeTrial: return "stopwatch"
        case .shuttle: return "arrow.left.arrow.right"
        case .parallel: return "equal"
        case .turn: return "list.number"
        case .shortTrack: return "arrow.triangle.2.circlepath"
        }
    }

    var timerMode: TimerMode {
        switch self {
        case .ski, .timeTrial: return .classic
        case .shuttle: return .shuttle
        case .parallel: return .parallel
        case .turn: return .turn
        case .shortTrack: return .shortTrack
        }
    }

    /// Типичное время забега для демо-режима, секунды.
    var demoTimeRange: ClosedRange<Double> {
        switch self {
        case .ski: return 25...45
        case .timeTrial: return 10...14
        case .shuttle: return 8...16
        case .parallel: return 6...9
        case .turn: return 10...14
        case .shortTrack: return 9...12
        }
    }

    /// Варианты для вкладки «Режимы» (лыжи — на главном экране).
    static var others: [RaceVariant] { allCases.filter { $0 != .ski } }
}

/// Спортсмен на трассе.
struct Starter: Identifiable, Equatable, Codable {
    var id: Int { bib }
    let bib: Int
    /// Когда судья нажал «СТАРТ» (датчик взведён).
    let startedAt: Date
    /// Когда датчик сообщил настоящий старт («Start n: …» — пересечён луч или открыта калитка).
    var crossedAt: Date? = nil
    /// СТАРТ нажали, но датчик не принял или его взвели заново для следующего, а старт достался тому.
    /// Такой спортсмен остаётся в списке «ждёт старта», но чужой финиш ему не отдаётся.
    var passedOver: Bool? = nil
    /// Шорт-трек: прежние отметки (старт и круги) до `crossedAt`. Круг, пришедший из журнала моста позже
    /// следующего круга, сверяется и с ними — иначе он доставался соседу (прогон 28.11: 6 из 511).
    var marks: [Date]? = nil
    /// Последовательный старт: датчик ведёт его по чужому старту. Его вернули на трассу правкой «Другой номер»: финиш,
    /// засчитанный ему, датчик снял по его старту, а старт того, кто финишировал на самом деле, остался у датчика —
    /// время датчик посчитает от него (находка 10.12.2026: время уходило следующему).
    var slotAt: Date? = nil

    /// Все отметки, от которых мог начаться круг или заезд.
    var allMarks: [Date] { (crossedAt.map { [$0] } ?? []) + (marks ?? []) + (slotAt.map { [$0] } ?? []) }
    /// Старт, по которому его держит датчик (последовательный старт).
    var sensorStart: Date? { crossedAt.map { slotAt ?? $0 } }
}

/// Текущая гонка: какой вариант открыт и кто сейчас на трассе.
final class RaceSession: ObservableObject {
    /// Стартовавшие и ещё не финишировавшие, в порядке старта.
    @Published private(set) var onCourse: [Starter] = [] {
        didSet { saveCourse() }
    }
    @Published var variant: RaceVariant = .ski
    /// Когда последний спортсмен ушёл со старта — для интервала старта соревнования.
    @Published private(set) var lastStartAt: Date?

    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        // Режим, выбранный на вкладке «Режимы», — сразу после запуска, до появления экранов.
        variant = defaults.string(forKey: "race.variant").flatMap(RaceVariant.init(rawValue:)) ?? .ski
        // «На трассе» переживает перезапуск приложения (не старше 3 часов).
        if let data = defaults.data(forKey: Self.courseKey),
           let saved = try? JSONDecoder().decode([Starter].self, from: data) {
            onCourse = saved.filter { Date().timeIntervalSince($0.startedAt) < Self.courseMaxAge }
        }
        loadGhosts()
    }

    private static let courseKey = "race.onCourse"

    private func saveCourse() {
        if let data = try? JSONEncoder().encode(onCourse) { defaults.set(data, forKey: Self.courseKey) }
    }

    /// Следующий номер для стартового блока.
    var nextBib: Int {
        get { defaults.object(forKey: SettingKey.nextBib) as? Int ?? 1 }
        set {
            objectWillChange.send()
            // 999 — номер пробного заезда (`TrialRun.bib`), спортсменам его не предлагаем.
            defaults.set(min(998, max(0, newValue)), forKey: SettingKey.nextBib)
        }
    }

    /// Спортсмен ушёл со старта. `crossed` — старт уже зафиксирован датчиком (например, через пульт).
    func started(_ bib: Int, at date: Date = Date(), crossed: Bool = false) {
        gateArmedForNobody = false   // датчик взведён заново — для этого спортсмена
        if disownedArm != bib { disownedArm = nil }
        onCourse.removeAll { $0.bib == bib }
        onCourse.append(Starter(bib: bib, startedAt: date, crossedAt: crossed ? date : nil))
        lastStartAt = date
        nextBib = bib + 1
    }

    /// Датчик сообщил старт. Отмечаем последнего взведённого, кто ещё не стартовал:
    /// каждое «СТАРТ» заново взводит датчик (#T), поэтому старт относится к последнему нажатию.
    /// Если раньше взведённый так и не ушёл (судья нажал «СТАРТ» следующему), он остаётся «ждёт старта»
    /// и финиш ему не достанется.
    /// Есть взведённый, кто ещё не пересёк калитку (ему достанется строка старта).
    var hasWaitingStarter: Bool { onCourse.contains { $0.crossedAt == nil && $0.passedOver != true } }

    /// true — взмах открыл номер (кто-то из взведённых ушёл). false — пересечение ничьё или взведённых нет.
    @discardableResult
    func sensorStarted(at date: Date = Date()) -> Bool {
        // Старт отменили, а калитка осталась взведённой (сброс оборвал бы едущих): пересечение — ничьё.
        if gateArmedForNobody {
            gateArmedForNobody = false
            strayStart = (date, Set(onCourse.filter { $0.crossedAt != nil }.map(\.bib)))
            return false
        }
        // Обойдённый следующим «СТАРТ» уже не стартует — старт ему не отдаём (раньше доставался «соседу»).
        // Старт — последнего взведённого ДО момента пересечения (с запасом 1 с на часы датчика): строка старта,
        // опоздавшая на рывке связи, приходила уже после «СТАРТ» следующему и отмечала его, а не того, кто ушёл
        // (стресс-тест 08.12.2026: «По времени», старты через 5–8 с, рывки 20% — 19% чужих номеров без пометки).
        // Взведённых до пересечения нет (часы датчика сбились) — как раньше, последний взведённый.
        let waiting: (Starter) -> Bool = { $0.crossedAt == nil && $0.passedOver != true }
        guard let i = onCourse.lastIndex(where: { waiting($0) && $0.startedAt <= date.addingTimeInterval(1) })
                ?? onCourse.lastIndex(where: waiting) else { return false }
        markCrossed(i, at: date)
        lastStartAt = date
        return true
    }

    /// Соревнование, лыжи: после принятого старта канал глухой. Следующий взмах номер не открывает,
    /// пока стартер не нажмёт «Старт готов» или пульт не подтвердит старт своей кнопкой. В тренировке не взводится.
    @Published private(set) var startGateOpen = false
    /// Пульт прислал «Старт готов» или сигнал «СТАРТ»: следующая волна — старт с его кнопки.
    @Published private(set) var pultStartConfirmed = false

    func holdStartGate(competition: Bool) {
        guard StartGate.shouldHold(competition: competition, ski: variant == .ski) else { return }
        startGateOpen = true
        pultStartConfirmed = false
    }

    /// Подтверждение пульта в соревновании на лыжах, пока калитка глухая. В тренировке флаг не ставится.
    func notePultStartReady(competition: Bool) {
        guard startGateOpen, StartGate.shouldHold(competition: competition, ski: variant == .ski) else { return }
        pultStartConfirmed = true
    }

    /// Волна, которую пустило подтверждение пульта, подтверждение расходует.
    func takePultConfirmedWave() { pultStartConfirmed = false }

    /// «Старт готов» на телефоне снова взводит канал.
    func releaseStartGate() {
        startGateOpen = false
        pultStartConfirmed = false
    }

    func dropsGateWave(competition: Bool) -> Bool {
        StartGate.dropsWave(open: startGateOpen, competition: competition, ski: variant == .ski,
                            pultConfirmed: pultStartConfirmed)
    }

    /// Старт отменили за 5 секунд, но сброс датчику не ушёл (на трассе едут другие): калитка взведена ни для кого.
    /// Следующее её пересечение до нового «СТАРТ» никому не засчитывается (аудит 08.12.2026).
    @Published var gateArmedForNobody = false
    /// Калитку пересекли без спортсмена: когда и кто тогда был на трассе. Их финиши — «Проверить»: датчик мог
    /// посчитать время от этого пересечения. Сбрасывается, когда все они финишировали или трасса очищена.
    @Published private(set) var strayStart: (at: Date, riders: Set<Int>)?
    static let strayNote = "калитка сработала без спортсмена (отменённый старт) — проверьте время"

    /// Финиш этого номера — под сомнением из-за пересечения калитки без спортсмена; номер вычёркивается.
    func takeStrayFinish(_ bib: Int?) -> Bool {
        guard let bib, var s = strayStart, s.riders.contains(bib) else { return false }
        s.riders.remove(bib)
        strayStart = s.riders.isEmpty ? nil : s
        return true
    }
    func clearStrayStart() { strayStart = nil; gateArmedForNobody = false }

    /// Старт достался взведённому под номером `i`. Кроме последовательного старта (там датчик держит
    /// несколько стартов сразу), взведённые раньше него и не ушедшие уже не стартуют: «СТАРТ» следующему
    /// взвёл датчик заново. Раньше такой спортсмен висел «ждёт старта» и, когда трасса пустела, молча
    /// получал следующий финиш или круг (прогон 27.11, шорт-трек: круг 24-го записан 23-му).
    private func markCrossed(_ i: Int, at date: Date) {
        onCourse[i].crossedAt = date
        guard variant != .turn else { return }
        for k in onCourse.indices where k < i && onCourse[k].crossedAt == nil { onCourse[k].passedOver = true }
    }

    /// Строки «Start …», уже учтённые. Одна и та же строка может прийти дважды: вживую и уведомлением
    /// журнала моста («@logged»/«@rec»). В строке — номер старта и время до секунды, так что она уникальна.
    private var seenStarts: [(line: String, at: Date)] = []

    /// Эту строку старта ещё не учитывали — запоминаем и отвечаем true; повтор — false.
    func takeStartLine(_ line: String, now: Date = Date()) -> Bool {
        let key = line.trimmingCharacters(in: .whitespaces)
        seenStarts.removeAll { now.timeIntervalSince($0.at) > 900 || $0.at > now.addingTimeInterval(60) }
        guard !seenStarts.contains(where: { $0.line == key }) else { return false }
        seenStarts.append((key, now))
        if seenStarts.count > 200 { seenStarts.removeFirst(seenStarts.count - 200) }
        return true
    }

    /// Старт, который вживую не дошёл (обрыв связи с датчиком или мостом) и пришёл из журнала моста.
    /// Без него спортсмен так и оставался «ждёт старта»: его финиш не находил старта по времени
    /// и доставался следующему, а дальше сдвиг тянулся цепочкой (прогон 26–27.11: 21 из 581).
    /// Взведённых позже этого старта не трогаем, «следующий номер» не меняем.
    ///
    /// `journalBib` — номер из записи журнала (последний «#n», который мост отправил датчику). Если взведённого
    /// нет — телефон был без связи, а лыжи вёл пульт (его события мост отдаёт только подключённым телефонам), —
    /// этот номер заводится на трассе со временем пересечения, и финиш из журнала находит его по времени.
    /// Раньше такой финиш приходил без номера (аудит «после обрыва», 08.12.2026).
    func lateSensorStart(number: Int?, at date: Date, journalBib: Int? = nil) {
        if variant == .turn, let number, takeDisownedStart(journalBib ?? number, at: date) { return }
        if variant == .turn, let number {
            // Последовательный старт: номер — из строки датчика; спортсмена взвели раньше, он на своём месте.
            // Номера нет на трассе — заводим, только если и запись журнала говорит тот же номер: одной строке
            // датчика без взведённого не верим (случайное пересечение калитки, прогон 26–27.11).
            // Номер записи журнала («#n») надёжнее числа в «Start N»: оно бывает счётчиком (20.12.2026).
            let own = journalBib.flatMap { jb in onCourse.contains { $0.bib == jb && $0.crossedAt == nil } ? jb : nil }
                ?? turnBib(number, at: date)
            if !(own.map { stampWaitingTurn($0, at: date) } ?? false), let jb = journalBib {
                // Номер записи журнала — тот, кого взвёл мост («#n»): ему и верим, даже если номер в строке датчика
                // другой (находка 10.12.2026: старт из журнала номер не заводил). Одной строке датчика без записи —
                // нет (случайное пересечение калитки, прогон 26–27.11).
                if !stampWaitingTurn(jb, at: date) { addMissedStart(jb, at: date) }
            }
            return
        }
        // Старт — последнего взведённого до этого момента (с запасом на точность часов датчика).
        let slack: TimeInterval = 2
        if let i = onCourse.lastIndex(where: { $0.crossedAt == nil && $0.startedAt <= date.addingTimeInterval(slack) }) {
            markCrossed(i, at: date)
        } else if let journalBib {
            addMissedStart(journalBib, at: date)
        }
    }

    /// Пульт прислал, кто у него на трассе («K», после обрыва связи телефона). Добавляем тех, кого телефон не знал,
    /// кроме уже финишировавших или сошедших после этого старта (`hasResult`): финиш, который телефон записал,
    /// пока пульт был без связи, не должен вернуть спортсмена на трассу. Возвращает, сколько добавлено.
    @discardableResult
    func mergePultCourse(_ list: [(bib: Int, seconds: Int)], now: Date = Date(),
                         hasResult: (Int, Date) -> Bool) -> Int {
        var added = 0
        for item in list where !onCourse.contains(where: { $0.bib == item.bib }) {
            let at = now.addingTimeInterval(-Double(item.seconds))
            guard !hasResult(item.bib, at.addingTimeInterval(-2)) else { continue }
            let before = onCourse.count
            addMissedStart(item.bib, at: at)
            if onCourse.count > before { added += 1 }
        }
        return added
    }

    /// Живая строка «Start n» в последовательном старте. Номер уже в очереди — его взвели «СТАРТ».
    /// Ставим время пересечения на его месте, как журнал моста. В конец очереди не переносим и номер
    /// в стартовом блоке не меняем: иначе финиш без совпадения по времени достаётся другому, а номер
    /// из старт-листа затирается. Номера нет в очереди — не заводим (одной строке без взведённого не верим).
    /// Номер в «Start N» последовательного старта — не всегда спортсмен: прошивка 3.3 после «#n005» и «#n006» оба раза
    /// прислала «Start 1», а открытую без взвода калитку посчитала как «Start 2» (живой датчик, 20.12.2026).
    /// Верим ему, пока он совпадает с кем-то из ждущих; иначе ушёл тот, кого взвели последним. nil — старт ничей.
    /// `observer` — взводят не с этого телефона (ведущий или пульт): его «СТАРТ» мог не дойти, и ждущих здесь нет.
    func turnBib(_ number: Int, at date: Date, pultGate: Int? = nil, pultQueue: [Int] = [], observer: Bool = false) -> Int? {
        let waiting: (Starter) -> Bool = { $0.crossedAt == nil && $0.passedOver != true }
        guard let armed = onCourse.last(where: { waiting($0) && $0.startedAt <= date.addingTimeInterval(1) })
                ?? onCourse.last(where: waiting) else {
            if let disownedArm { return disownedArm }
            // Номер из очереди пульта надёжнее его «ждёт калитку»: тот мог уже уйти, а сообщение об этом опоздать.
            if pultQueue.contains(number) { return number }
            if let pultGate, !onCourse.contains(where: { $0.bib == pultGate && $0.crossedAt != nil }) { return pultGate }
            return observer && !turnNumberIsNotBib ? number : nil
        }
        if !turnNumberIsNotBib, onCourse.contains(where: { $0.bib == number && $0.crossedAt == nil }) { return number }
        turnNumberIsNotBib = true
        return armed.bib
    }
    private var turnNumberIsNotBib = false

    /// Калитку или луч прошли без «СТАРТ»: датчик ведёт лишнего, финиши едущих — на проверку.
    func noteStrayStart(at date: Date) {
        strayStart = (date, Set(onCourse.filter { $0.crossedAt != nil }.map(\.bib)))
    }

    func liveTurnStart(_ number: Int, at date: Date) {
        guard stampWaitingTurn(number, at: date) else { return }
        // Интервал старта — от настоящего пересечения, но опоздавшая строка более раннего старта его не откатывает.
        if date > (lastStartAt ?? .distantPast) { lastStartAt = date }
        gateArmedForNobody = false
        if disownedArm != number { disownedArm = nil }
    }

    /// Последовательный старт: пересечение у того, кто уже ждёт в очереди. Место в очереди не меняется.
    private func stampWaitingTurn(_ number: Int, at date: Date) -> Bool {
        guard variant == .turn, let i = onCourse.firstIndex(where: { $0.bib == number && $0.crossedAt == nil }) else { return false }
        onCourse[i].crossedAt = date
        return true
    }

    /// Старт, о котором телефон не знал, — на трассу по порядку пересечения. «Следующий номер» не меняем.
    /// Шорт-трек (круги) и параллельный (дорожки) так не заводим; кто уже на трассе — не трогаем.
    /// Уже финишировавший или снятый после этого старта не возвращается: запись журнала о старте может прийти
    /// после его финиша (живая строка старта пропала, а старт и финиш пришли событиями пульта) — перепроверка 08.12.
    /// Старт из журнала моста старше 10 минут: едущих он не отмечает, но того, о ком телефон не знал, заводит —
    /// если старт не старше `courseMaxAge` и после него у спортсмена нет результата (`hasResult`).
    func journalOldStart(_ bib: Int, at date: Date, now: Date = Date(), hasResult: (Int, Date) -> Bool) {
        guard now.timeIntervalSince(date) < Self.courseMaxAge, !hasResult(bib, date) else { return }
        addMissedStart(bib, at: date)
    }

    private func addMissedStart(_ bib: Int, at date: Date) {
        guard bib > 0, variant != .shortTrack, variant != .parallel,
              !onCourse.contains(where: { $0.bib == bib }),
              !recentlyFinished.contains(where: { $0.starter.bib == bib && $0.at > date }),
              !recentlyRemoved.contains(where: { $0.bib == bib && $0.at > date }) else { return }
        let starter = Starter(bib: bib, startedAt: date, crossedAt: date)
        let i = onCourse.firstIndex { ($0.crossedAt ?? $0.startedAt) > date } ?? onCourse.endIndex
        onCourse.insert(starter, at: i)
    }

    /// Кому принадлежит следующий результат: первому из тех, чей старт подтвердил датчик.
    /// Если датчик старты не сообщает (ни у кого нет отметки) — первому, кого отправили со старта,
    /// кроме тех, чей старт достался следующему.
    var nextFinisher: Int? {
        (onCourse.first { $0.crossedAt != nil } ?? onCourse.first { $0.passedOver != true })?.bib
    }

    /// Допуск сверки «время забега ↔ момент старта», секунды.
    static let matchTolerance: TimeInterval = 2.5

    /// Кому принадлежит финиш со временем забега `runTime`, пришедший в `now`.
    /// Старт этого спортсмена — около `now − runTime`: так финиш находит своего, даже если кто-то
    /// впереди упал и не доехал, а его не сняли кнопкой DNF. Если подходящего нет — первый на трассе.
    func finisher(runTime: Double?, at now: Date = Date()) -> Int? {
        finisherMatch(runTime: runTime, at: now).bib
    }

    /// То же, что `finisher`, и вдобавок: `byTime` — номер найден по времени старта;
    /// `guessed` — старты на трассе отмечены, но ни один не подошёл по времени, и номер взят «первый на трассе»
    /// (такой результат надо проверить: задержка строки «Start» или частые старты могли дать чужой номер).
    /// До какого момента строки от датчика приходят пачкой с опозданием: строка старта только что пришла
    /// позже, чем должна (связь с мостом пропадала, мост досылает накопленное). Финиш из той же пачки
    /// тоже опоздал: «пришёл минус время заезда» в нём — не момент старта.
    var lateBurstUntil: Date?

    /// Строка старта пришла с опозданием — следующие за ней строки той же пачки тоже запоздали.
    func noteLateLine(at now: Date = Date()) { lateBurstUntil = now.addingTimeInterval(Self.lateBurstGap) }

    /// Строки одной пачки приходят в пределах долей секунды.
    static let lateBurstGap: TimeInterval = 1.5

    /// Финиш пришёл в запоздавшей пачке — сейчас.
    func inLateBurst(_ now: Date = Date()) -> Bool { lateBurstUntil.map { now <= $0 } ?? false }

    /// Когда пришла последняя строка старта (по часам телефона, как пришла).
    private(set) var lastStartLineAt: Date?
    func noteStartLine(at now: Date = Date()) { lastStartLineAt = now }

    /// Строки одной пачки идут друг за другом за миллисекунды; живые старт и финиш одного заезда — через время заезда.
    static let sameBurstGap: TimeInterval = 0.5

    /// Запоздавший финиш: момент прихода ничего не говорит о том, когда он был, известно только, что не позже.
    /// Два признака опоздания:
    /// 1) строка старта в этой пачке распознана как опоздавшая (по часам датчика) — тогда подходят те, чей финиш
    ///    «старт + время заезда» уже наступил; момент финиша известен точно (`exact`);
    /// 2) сдвиг часов датчика ещё не известен (приложение только что открыто), но строка старта пришла меньше
    ///    чем за полсекунды до финиша, а финиш по времени заезда должен был быть раньше её прихода, —
    ///    живой финиш так прийти не может, это пачка. Номер — первого стартовавшего, момент финиша неизвестен.
    /// Подходят несколько — пометка «по времени подходят два старта».
    static let lateLineMax: TimeInterval = 30

    func lateFinisher(runTime: Double, at now: Date) -> (bib: Int, finishedAt: Date, ambiguous: Bool, exact: Bool)? {
        let crossed = onCourse.compactMap { s in s.crossedAt.map { (bib: s.bib, at: $0) } }.sorted { $0.at < $1.at }
        if inLateBurst(now) {
            // Живая строка опаздывает не больше, чем мост держит её для телефона (12 с), — с запасом 30 с. Раньше нижней
            // границы не было: сошедший без отметки, давно стоящий «на трассе», получал чужой финиш «из пачки», а его момент
            // уходил на минуты назад, и запись журнала потом не узнавала этот финиш — второй финиш (стенд, мост 2.7).
            let fits = crossed.map { (bib: $0.bib, at: $0.at.addingTimeInterval(runTime)) }
                .filter { $0.at <= now.addingTimeInterval(Self.matchTolerance) && $0.at >= now.addingTimeInterval(-Self.lateLineMax) }
            if let first = fits.first { return (first.bib, first.at, fits.count > 1, true) }
        }
        guard let lastLine = lastStartLineAt, now.timeIntervalSince(lastLine) >= 0,
              now.timeIntervalSince(lastLine) <= Self.sameBurstGap,
              let last = crossed.last, last.at.addingTimeInterval(runTime) > now.addingTimeInterval(Self.matchTolerance),
              let first = crossed.first else { return nil }
        return (first.bib, now, crossed.count > 1, false)
    }

    /// `ambiguous` — по времени подходят два старта почти одинаково (старты через 2–3 с, короткий заезд):
    /// выбран ближний, но номер под сомнением.
    /// `unsure` — момент прихода строки неточен (нет отметки моста, строка пришла пачкой): точное совпадение со
    /// стартом не исключает, что это опоздавший финиш стартовавшего раньше.
    func finisherMatch(runTime: Double?, at now: Date = Date(), unsure: Bool = false) -> (bib: Int?, byTime: Bool, guessed: Bool, ambiguous: Bool) {
        var hadCandidates = false
        if let runTime, runTime > 0 {
            let expected = now.addingTimeInterval(-runTime)
            // Отметка, от которой начался этот заезд или круг: у шорт-трека — и прежние круги спортсмена.
            let candidates = onCourse.compactMap { s in
                s.allMarks.map { abs($0.timeIntervalSince(expected)) }.min().map { (s.bib, $0) }
            }
            .sorted { $0.1 < $1.1 }
            hadCandidates = !candidates.isEmpty
            if let best = candidates.first, best.1 <= Self.matchTolerance {
                let rival = candidates.dropFirst().first
                let close = rival.map { $0.1 <= Self.matchTolerance && $0.1 - best.1 < Self.ambiguityGap } ?? false
                let ambiguous = close || lateRival(of: best.0, runTime: runTime, at: now, unsure: unsure) != nil
                    || finishedRival(expected: expected, than: best.1, except: best.0) != nil
                return (best.0, true, false, ambiguous)
            }
            // Шорт-трек: после круга спортсмен остаётся на трассе, поэтому «первый на трассе» — чаще всего
            // давно закончивший. Если круг не нашёл своего (предыдущий круг пришёл позже, из журнала моста),
            // он скорее у того, кто проходил отметку последним до начала этого круга (прогон 28.11:
            // третий круг № 24 ушёл № 21, закончившему за две минуты до того).
            if variant == .shortTrack {
                let limit = expected.addingTimeInterval(Self.matchTolerance)
                let latest = onCourse.compactMap { s in s.allMarks.filter { $0 <= limit }.max().map { (s.bib, $0) } }
                if let recent = latest.max(by: { $0.1 < $1.1 }) { return (recent.0, false, true, false) }
            }
        }
        let next = nextFinisher
        return (next, false, hadCandidates && next != nil, false)
    }

    /// Шорт-трек: спортсмен прошёл круг — остаётся на трассе, следующий круг отсчитывается от этого момента;
    /// в очереди он встаёт за остальными (следующим круг заканчивает другой).
    func lapFinished(_ bib: Int, at date: Date) {
        guard let i = onCourse.firstIndex(where: { $0.bib == bib }) else { return }
        var s = onCourse[i]
        var marks = (s.marks ?? []).filter { date.timeIntervalSince($0) < 900 }
        if let last = s.crossedAt, last > date {
            // Круг пришёл из журнала позже следующего — последняя отметка и место в очереди не меняются.
            marks.append(date)
            s.marks = Array(marks.suffix(12))
            onCourse[i] = s
            return
        }
        if let last = s.crossedAt { marks.append(last) }
        s.marks = Array(marks.suffix(12))
        s.crossedAt = date
        onCourse.remove(at: i)
        onCourse.append(s)
    }

    /// Второй старт ближе к ожидаемому, чем на столько секунд, — выбор между ними ненадёжен.
    static let ambiguityGap: TimeInterval = 1.5

    /// На сколько строка финиша может опоздать на пути датчик → плата А → мост (повторы Bluetooth и радио).
    /// Отметка «@ts» моста 2.8 этот участок не видит (аудит 08.12.2026).
    static let lateLineWindow: TimeInterval = 8
    /// Строка своего финиша при обычной доставке расходится с его стартом не больше чем на столько:
    /// такое совпадение — его финиш, а не чужой опоздавший (обгон — обычное дело при частых стартах).
    static let cleanFit: TimeInterval = 0.9

    /// Строка финиша только опаздывает, раньше она не приходит. Если финиш достался `bib`, но совпал с его
    /// стартом неточно (больше `cleanFit`), а на трассе ещё едет стартовавший раньше него, и строка,
    /// опоздав не больше `lateLineWindow`, могла быть его, — номер этого соперника (старты через 3–6 с:
    /// финиш с задержкой 3 с и больше уходил соседу без пометки). В симуляции (8 тысяч финишей) это убрало
    /// чужие номера без пометки при рывках связи и не добавило ни одной лишней пометки.
    /// Шорт-трек — круги, там порядок другой — не проверяем.
    /// Строка без отметки моста, пришедшая пачкой: опоздание не известно и после обрыва Wi-Fi бывает десятки
    /// секунд (стенд 08.12.2026: пачка через 10 с — финиш № 1 ушёл № 2 без пометки, окно было 8 с).
    static let lateLineWindowUnsure: TimeInterval = 60

    func lateRival(of bib: Int, runTime: Double?, at now: Date, unsure: Bool = false) -> Int? {
        guard variant != .shortTrack, let runTime, runTime > 0,
              let mine = onCourse.first(where: { $0.bib == bib })?.crossedAt else { return nil }
        let expected = now.addingTimeInterval(-runTime)
        guard unsure || abs(expected.timeIntervalSince(mine)) > Self.cleanFit else { return nil }
        return onCourse
            .compactMap { s -> (bib: Int, at: Date)? in
                guard s.bib != bib, let at = s.crossedAt, at < mine,
                      expected.timeIntervalSince(at) <= (unsure ? Self.lateLineWindowUnsure : Self.lateLineWindow) else { return nil }
                return (s.bib, at)
            }
            .max { $0.at < $1.at }?.bib
    }

    /// Финиш по времени лучше (и в пределах допуска) подходит тому, кто уже финишировал за последние 30 минут, чем
    /// выбранному `bib` с расхождением `myDiff`: прежний финиш, вероятно, достался ему по ошибке (строка опоздала), а
    /// этот — его. Раньше первая ошибка получала пометку, а вторая, следствие первой, — нет: соседу записывался чужой
    /// финиш без пометки (рой помех, старты с телефона, мост без «@ts», 08.12.2026). Шорт-трек — круги, не проверяем.
    func finishedRival(expected: Date, than myDiff: TimeInterval, except bib: Int) -> Int? {
        guard variant != .shortTrack else { return nil }
        return recentlyFinished
            .compactMap { f -> (bib: Int, diff: TimeInterval)? in
                guard f.starter.bib != bib, expected.timeIntervalSince(f.at) < 0,
                      let d = f.starter.allMarks.map({ abs($0.timeIntervalSince(expected)) }).min(),
                      d < myDiff, d <= Self.matchTolerance else { return nil }
                return (f.starter.bib, d)
            }
            .min { $0.diff < $1.diff }?.bib
    }

    /// Пояснение «Проверить номер», когда номер под сомнением: опоздавшая строка или два близких старта.
    func doubtNote(for bib: Int?, runTime: Double?, at now: Date, unsure: Bool = false) -> String {
        if let bib, let rival = lateRival(of: bib, runTime: runTime, at: now, unsure: unsure) {
            return String(format: "строка финиша могла опоздать — возможно, это № %03d", rival)
        }
        if let bib, let runTime, runTime > 0, let mine = onCourse.first(where: { $0.bib == bib }) {
            let expected = now.addingTimeInterval(-runTime)
            if let d = mine.allMarks.map({ abs($0.timeIntervalSince(expected)) }).min(),
               let rival = finishedRival(expected: expected, than: d, except: bib) {
                return String(format: "по времени лучше подходит № %03d, у него уже есть финиш — проверьте оба", rival)
            }
        }
        return Self.ambiguousNote
    }

    /// Пояснение для «Проверить номер», когда номер взят наугад.
    static let guessNote = "старт по времени не найден — взят первый на трассе"
    /// Финиш пришёл из журнала моста с опозданием, старт по времени не найден.
    static let lateJournalNote = "финиш пришёл из журнала моста с опозданием, старт по времени не найден — впишите номер"
    /// Два старта подходят по времени почти одинаково.
    static let ambiguousNote = "по времени подходят два старта — выбран ближний"
    /// Старт не отмечен, номер — из поля «текущий номер» на этом телефоне.
    static let currentNote = "на трассе никого — номер из поля «текущий»"
    /// Параллельный старт: дорожка не определилась по номеру датчика.
    static let laneGuessNote = "номер датчика в строке не найден — дорожка выбрана первой свободной"

    /// Спортсмены, которых взвели, но датчик так и не сообщил их старт, хотя следом уже стартовали другие.
    var notStarted: [Int] {
        guard let last = onCourse.lastIndex(where: { $0.crossedAt != nil }) else { return [] }
        return onCourse[..<last].filter { $0.crossedAt == nil }.map(\.bib)
    }

    /// Результат записан — финишировал `bib` (по умолчанию — тот, кому он и полагался).
    func finished(_ bib: Int? = nil, at now: Date = Date()) {
        guard let b = bib ?? nextFinisher else { return }
        if let s = onCourse.first(where: { $0.bib == b }) {
            recentlyFinished.removeAll { $0.starter.bib == b || now.timeIntervalSince($0.at) > 1800 }
            recentlyFinished.append((s, now))
            if recentlyFinished.count > 40 { recentlyFinished.removeFirst(recentlyFinished.count - 40) }
        }
        onCourse.removeAll { $0.bib == b }
    }

    /// Снятые с трассы финишем за последние 30 минут: правка номера может вернуть того, кому финиш достался
    /// по ошибке (аудит 08.12.2026). Между запусками не хранится.
    private(set) var recentlyFinished: [(starter: Starter, at: Date)] = []

    /// Номер результата исправили с `old` на `new`; `finishAt` — когда этот финиш записан.
    /// Новый номер снимается с трассы, только если он стартовал раньше этого финиша: иначе правят старый
    /// результат, а спортсмен едет сейчас. Старый номер возвращается на трассу со своим стартом, если с трассы
    /// его снял именно этот финиш (в пределах 2 минут) и у него нет другого результата после старта
    /// (`hasOtherResult`). Раньше правка с финиша снимала едущего и не возвращала старого.
    /// `runTime` — время заезда этой строки датчика: от чьего старта датчик его считал. Последовательный старт:
    /// датчик снял у себя того, от чьего старта считал (первого в своей очереди). Если это не настоящий
    /// финишировавший (обгон), его старт у датчика остаётся: возвращённого на трассу датчик дальше ведёт по этому
    /// старту, а если вернуть некого — старт снимается «#u» (`sensorGhostsToDrop`). Раньше датчику ничего не
    /// уходило, и время уходило следующему (находка 10.12.2026).
    func bibEdited(from old: Int?, to new: Int?, finishAt: Date, runTime: Double? = nil, hasOtherResult: (Int, Date) -> Bool) {
        guard old != new, variant != .parallel, variant != .shortTrack else { return }   // круги и дорожки — по-своему
        var leftSlot: (bib: Int, at: Date)?
        if let new, let s = onCourse.first(where: { $0.bib == new }), (s.crossedAt ?? s.startedAt) < finishAt {
            if variant == .turn, let runTime, runTime > 0, let slot = s.sensorStart,
               abs(finishAt.addingTimeInterval(-runTime).timeIntervalSince(slot)) > Self.matchTolerance {
                leftSlot = (new, slot)
            }
            finished(new, at: Date())
        }
        defer { if let l = leftSlot { sensorGhosts.removeAll { $0.bib == l.bib }; sensorGhosts.append((l.bib, l.at, false, false)) } }
        guard let old, !onCourse.contains(where: { $0.bib == old }),
              let k = recentlyFinished.lastIndex(where: { $0.starter.bib == old && abs($0.at.timeIntervalSince(finishAt)) <= 120 })
        else { return }
        var s = recentlyFinished[k].starter
        let start = s.crossedAt ?? s.startedAt
        guard start < finishAt, !hasOtherResult(old, start) else { return }
        recentlyFinished.remove(at: k)
        if let l = leftSlot, s.crossedAt != nil { s.slotAt = l.at; leftSlot = nil }
        let i = onCourse.firstIndex { ($0.crossedAt ?? $0.startedAt) > start } ?? onCourse.endIndex
        onCourse.insert(s, at: i)
    }

    /// Датчику ушла команда снять первого (#u) не ради схода (ручной финиш, снятый раньше в приложении), он
    /// ответит «DNF». Этот ответ — не сход: его надо пропустить (в течение нескольких секунд). Команд может быть
    /// несколько подряд — по одному ожиданию на каждую.
    private var skipSensorDNF: [Date] = []
    /// Ответы датчика на «#u» пульта: ждём 60 с — пульт шлёт «#u», когда сам получит строку финиша, а мост при помехах
    /// доставляет её пульту до ~12 с; 6 с телефона не хватало, и ответ записывался сходом едущего. Без срока одна
    /// потерянная строка «DNF» оставляла ожидание до конца тренировки, и оно глотало настоящий сход с телефона
    /// (проверяющий 09.12.2026). Сбрасываются и вместе с трассой.
    private var pultDNFReplies: [Date] = []
    static let pultReplyWait: TimeInterval = 60
    private func expectPultDNF(now: Date) { pultDNFReplies.append(now.addingTimeInterval(Self.pultReplyWait)) }
    func expectSensorDNF(now: Date = Date()) { skipSensorDNF.append(now.addingTimeInterval(6)) }
    func consumeSensorDNF(now: Date = Date()) -> Bool {
        skipSensorDNF.removeAll { $0 < now }
        if !skipSensorDNF.isEmpty { skipSensorDNF.removeFirst(); return true }
        pultDNFReplies.removeAll { $0 < now }
        if !pultDNFReplies.isEmpty { pultDNFReplies.removeFirst(); return true }
        return false
    }

    // MARK: Очередь датчика в последовательном старте

    /// Последовательный старт: датчик сам держит очередь стартовавших и снимает по «#u» только первого.
    /// Спортсмены, снятые в приложении не первыми (DNF, ручной финиш), у датчика ещё в очереди: «#u» за них
    /// уходит, когда они станут первыми. Раньше «#u» уходил сразу — датчик снимал первого, и DNF записывался
    /// первому на трассе, а не выбранному в диалоге (аудит 08.12.2026).
    /// `byPult` — сошёл с пульта: «#u» за него пошлёт сам пульт (2.3), телефон только ждёт ответ датчика «DNF».
    /// `byLeader` — снятый на наблюдателе: у датчика его снимет ведущий («#u»), ответ «DNF» — его, а не едущего.
    /// Ждём без срока (15 минут не хватало, если ведущий в кармане — проверка 10.12.2026): ожидание снимает ответ
    /// «DNF», финиш, который датчик посчитал от его старта (`takeGhostFinish`), или очистка трассы.
    /// Ожидания переживают перезапуск приложения.
    private(set) var sensorGhosts: [(bib: Int, crossedAt: Date, byPult: Bool, byLeader: Bool)] = [] {
        didSet { saveGhosts() }
    }
    static let ghostsKey = "race.sensorGhosts"
    private func saveGhosts() {
        let list = sensorGhosts.map { ["bib": $0.bib, "at": $0.crossedAt.timeIntervalSince1970, "pult": $0.byPult, "leader": $0.byLeader] as [String: Any] }
        defaults.set(list, forKey: Self.ghostsKey)
    }
    private func loadGhosts() {
        let list = defaults.array(forKey: Self.ghostsKey) as? [[String: Any]] ?? []
        sensorGhosts = list.compactMap { d in
            guard let bib = d["bib"] as? Int, let at = d["at"] as? Double else { return nil }
            let date = Date(timeIntervalSince1970: at)
            guard Date().timeIntervalSince(date) < Self.courseMaxAge else { return nil }
            return (bib, date, d["pult"] as? Bool ?? false, d["leader"] as? Bool ?? false)
        }
    }

    /// Финиш, который датчик посчитал от старта снятого в приложении (время заезда указывает на его старт): датчик
    /// снял его у себя — ожидание «#u» или ответа ведущего больше не нужно. true — такой был.
    @discardableResult
    func takeGhostFinish(runTime: Double?, at now: Date) -> Bool {
        guard variant == .turn, let runTime, runTime > 0 else { return false }
        let expected = now.addingTimeInterval(-runTime)
        guard let g = sensorGhosts.firstIndex(where: { abs($0.crossedAt.timeIntervalSince(expected)) <= Self.matchTolerance }),
              !onCourse.contains(where: { s in s.allMarks.contains { abs($0.timeIntervalSince(expected)) < abs(sensorGhosts[g].crossedAt.timeIntervalSince(expected)) } })
        else { return false }
        sensorGhosts.remove(at: g)
        return true
    }
    /// Дольше этого на трассе не держим: при запуске такие забываются, старт пульта такой давности не заводится.
    static let courseMaxAge: TimeInterval = 3 * 3600
    static let slotNote = "датчик считал время от старта того, кто финишировал раньше (обгон, номер поправлен) — верное время резервное"

    /// Первый в очереди датчика: самый ранний подтверждённый датчиком старт среди едущих и ещё не снятых у датчика.
    var sensorHead: Int? { sensorHead(now: Date()) }
    func sensorHead(now: Date) -> Int? {
        let riders = onCourse.compactMap { s in s.sensorStart.map { (s.bib, $0) } }
        return (riders + sensorGhosts.map { ($0.bib, $0.crossedAt) }).min { $0.1 < $1.1 }?.0
    }

    /// Что послать датчику, сняв спортсмена без финиша от датчика.
    enum SensorStep: Equatable { case none, dropHead, reset }

    /// Снять спортсмена с трассы без финиша от датчика — и у датчика: «Не стартовал», DNF кнопкой и с телефона на
    /// финише (находки 09–10.12.2026). `started: false` — «Не стартовал». `live` — не демо. `mayReset` — сброс
    /// разрешён (стартами не управляет пульт, не «Я смотрю»).
    /// - Последовательный старт: датчик видел его старт — снять и в очереди датчика (первый — «#u» сейчас, иначе
    ///   когда станет первым; наблюдатель — ждёт «#u» ведущего); не видел, а датчик взведён на его номер — строка
    ///   старта с этим номером его не вернёт (`takeDisownedStart`).
    /// - Лыжи: на трассе больше никого — сброс; калитку пересекли, а он «не стартовал» — пересечение ничьё
    ///   (финиши едущих — «Проверить»); взведена на него — следующее пересечение ничьё.
    func release(_ bib: Int, started: Bool, live: Bool, canSend: Bool, observer: Bool, mayReset: Bool,
                 now: Date = Date()) -> SensorStep {
        guard let s = onCourse.first(where: { $0.bib == bib }) else { return .none }
        let alone = onCourse.count <= 1
        let waiting = onCourse.filter { $0.crossedAt == nil && $0.passedOver != true }
        let armed = s.crossedAt == nil && waiting.last?.bib == bib
        var step = SensorStep.none
        if live, variant == .turn {
            if s.crossedAt != nil {
                if observer { leaveToLeader(bib, now: now) }
                else if dropFromSensorQueue(bib) {
                    if canSend { expectSensorDNF(now: now); step = .dropHead } else { keepSensorGhost(bib) }
                }
            } else if armed { disownedArm = bib }
            remove(bib, at: now)
            return step
        }
        remove(bib, at: now)
        guard live else { return .none }
        if alone, mayReset, canSend, !observer { return .reset }
        if let crossed = s.crossedAt, !started {
            strayStart = (crossed, Set(onCourse.filter { $0.crossedAt != nil && $0.crossedAt! > crossed.addingTimeInterval(-3 * 3600) }.map(\.bib)))
        } else if armed {
            gateArmedForNobody = true
        }
        return .none
    }

    /// Последовательный старт: датчик взведён на номер того, кого убрали «Не стартовал».
    private(set) var disownedArm: Int?
    /// Строка старта с номером убранного «Не стартовал»: пересечение ничьё. У датчика этот старт в очереди — снять
    /// его «#u», когда станет первым (`sensorGhostsToDrop`). true — строка принята так.
    func takeDisownedStart(_ number: Int, at date: Date) -> Bool {
        guard variant == .turn, disownedArm == number, !onCourse.contains(where: { $0.bib == number }) else { return false }
        disownedArm = nil
        sensorGhosts.removeAll { $0.bib == number }
        sensorGhosts.append((number, date, false, false))
        return true
    }

    /// Наблюдатель на мосту снимает спортсмена у себя (забытый, «Не стартовал», ручной финиш): датчику он не шлёт,
    /// а ответ датчика «DNF» на «снять» ведущего за этого спортсмена — не сход едущего (проверка 09.12.2026).
    func leaveToLeader(_ bib: Int, now: Date = Date()) {
        guard variant == .turn, let s = onCourse.first(where: { $0.bib == bib }), let crossed = s.sensorStart else { return }
        sensorGhosts.removeAll { $0.bib == bib }
        sensorGhosts.append((bib, crossed, false, true))
    }

    /// Датчик ответил «DNF», а первым у него — уже снятый в приложении (ответ на чужое «#u»): ответ его, он
    /// уходит из очереди, никому не записывается. true — ответ поглощён.
    func consumeHeadGhost(now: Date = Date()) -> Bool {
        guard let head = sensorHead(now: now), let g = sensorGhosts.firstIndex(where: { $0.bib == head }) else { return false }
        sensorGhosts.remove(at: g)
        return true
    }

    /// `bib` снимают в приложении. true — он первый у датчика: «#u» можно слать сейчас. Иначе он остаётся
    /// у датчика в очереди до своей очереди (`sensorGhostsToDrop`).
    func dropFromSensorQueue(_ bib: Int, byPult: Bool = false) -> Bool {
        guard variant == .turn, let s = onCourse.first(where: { $0.bib == bib }), let crossed = s.sensorStart else { return false }
        if sensorHead == bib { return true }
        sensorGhosts.removeAll { $0.bib == bib }
        sensorGhosts.append((bib, crossed, byPult, false))
        return false
    }

    /// Первого у датчика сняли в приложении, а «#u» послать нельзя (нет связи): помнить его, чтобы «#u» ушёл потом.
    func keepSensorGhost(_ bib: Int) {
        guard variant == .turn, let s = onCourse.first(where: { $0.bib == bib }), let crossed = s.sensorStart else { return }
        sensorGhosts.removeAll { $0.bib == bib }
        sensorGhosts.append((bib, crossed, false, false))
    }

    /// Сколько «#u» послать сейчас: снятые раньше в приложении стали первыми у датчика. За сошедших с пульта «#u»
    /// шлёт пульт — телефон их не считает, только ждёт ответ датчика «DNF», чтобы не принять его за сход едущего.
    /// `canSend: false` — телефон сейчас не может слать датчику: свои сошедшие ждут, а сошедших с пульта
    /// (за них шлёт пульт) это не держит.
    func sensorGhostsToDrop(canSend: Bool = true, now: Date = Date()) -> Int {
        var n = 0
        while let head = sensorHead(now: now), let g = sensorGhosts.firstIndex(where: { $0.bib == head }) {
            if sensorGhosts[g].byLeader { break }   // его снимет ведущий
            if sensorGhosts[g].byPult { expectPultDNF(now: now) }
            else if canSend { n += 1 }
            else { break }
            sensorGhosts.remove(at: g)
        }
        return n
    }

    /// Пульт сообщил сход («N»). Последовательный старт: пульт сам снимает спортсмена у датчика («#u» сразу, если
    /// он первый, иначе — когда станет первым), а датчик ответит «DNF». Раньше телефон этот ответ принимал за сход
    /// первого у датчика и записывал DNF тому, кто реально едет (проверяющий 09.12.2026).
    /// `deferred: false` — старый пульт (2.2): «#u» он шлёт сразу, даже за не первого, — ответ ждём сейчас, а
    /// своей очереди у датчика не держим (иначе ждали бы второй ответ, которого не будет).
    func pultDNF(_ bib: Int, deferred: Bool = true, now: Date = Date()) {
        if variant == .turn, onCourse.contains(where: { $0.bib == bib && $0.crossedAt != nil }) {
            if !deferred || dropFromSensorQueue(bib, byPult: true) { expectPultDNF(now: now) }
        }
        remove(bib, at: now)
    }

    /// Спортсмен сошёл (DNF) — убираем его с трассы.
    func remove(_ bib: Int, at now: Date = Date()) {
        if onCourse.contains(where: { $0.bib == bib }) {
            recentlyRemoved.removeAll { $0.bib == bib || now.timeIntervalSince($0.at) > 1800 }
            recentlyRemoved.append((bib, now))
        }
        onCourse.removeAll { $0.bib == bib }
        _ = takeStrayFinish(bib)   // сошёл — его финиша под сомнением уже не будет
    }

    /// Снятые кнопкой (DNF, «Убрать с трассы») за 30 минут: список пульта и старт из журнала их не возвращают.
    private(set) var recentlyRemoved: [(bib: Int, at: Date)] = []

    /// Отмена ручного финиша или DNF: вернуть спортсмена на прежнее место в списке «На трассе».
    func restore(_ s: Starter, at index: Int) {
        sensorGhosts.removeAll { $0.bib == s.bib }   // вернули на трассу — у датчика он и так в очереди
        onCourse.removeAll { $0.bib == s.bib }
        onCourse.insert(s, at: min(max(0, index), onCourse.count))
    }

    func clearCourse() {
        onCourse.removeAll()
        sensorGhosts.removeAll()
        pultDNFReplies.removeAll()
        recentlyFinished.removeAll()
        recentlyRemoved.removeAll()
        strayStart = nil
        gateArmedForNobody = false
        startGateOpen = false
        pultStartConfirmed = false
    }
}
