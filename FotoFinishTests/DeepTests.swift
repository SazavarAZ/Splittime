import XCTest
@testable import FotoFinish

// Углублённые тесты (27.11.2026): сеть между телефонами, совмещение финишей пульта и датчика на случайных
// последовательностях, устойчивость разбора к мусору, сохранение и чтение протокола, сопоставление
// финишей со стартами при частых стартах и уходе часов датчика.

/// Простой повторяемый генератор случайных чисел — один и тот же прогон при каждом запуске.
struct SeededRandom: RandomNumberGenerator {
    var state: UInt64
    init(_ seed: UInt64) { state = seed &+ 0x9E3779B97F4A7C15 }
    mutating func next() -> UInt64 {
        state = state &* 6364136223846793005 &+ 1442695040888963407
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9
        z = (z ^ (z >> 27)) &* 0x94D049BB133111EB
        return z ^ (z >> 31)
    }
}

private func tempStore() -> ResultsStore {
    ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json"),
                 defaults: UserDefaults(suiteName: "deep-\(UUID().uuidString)")!)
}

private func sensorLine(_ s: Double) -> String {
    let cs = Int((s * 100).rounded())
    return String(format: "Fin: 00-%02d-%02d-%02d", cs / 6000, (cs / 100) % 60, cs % 100)
}

// MARK: - Сеть: страница и правки на телефоне ведущего

@MainActor
final class LiveServerNetworkTests: XCTestCase {
    private var server: LiveServer { LiveServer.shared }

    override func setUp() async throws {
        server.start()
        // Сокет открывается асинхронно.
        for _ in 0..<50 where !server.running { try await Task.sleep(nanoseconds: 50_000_000) }
        try XCTSkipUnless(server.running, "порт 8080 в симуляторе не открылся")
    }

    override func tearDown() async throws {
        server.onEdit = nil
        // Сервер не останавливаем между тестами: порт после закрытия освобождается не сразу.
    }

    private func get(_ path: String) async throws -> Int {
        let (_, r) = try await URLSession.shared.data(from: URL(string: "http://127.0.0.1:8080\(path)")!)
        return (r as? HTTPURLResponse)?.statusCode ?? -1
    }

    private func post(_ body: Data, key: String) async throws -> Int {
        var q = URLRequest(url: URL(string: "http://127.0.0.1:8080/edit?k=\(key)")!)
        q.httpMethod = "POST"
        q.httpBody = body
        q.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let (_, r) = try await URLSession.shared.data(for: q)
        return (r as? HTTPURLResponse)?.statusCode ?? -1
    }

    func testPagesNeedKey() async throws {
        let k = LiveServer.accessKey
        let noKey = try await get("/data.json")
        let badKey = try await get("/session.json?k=wrong")
        let ok = try await get("/data.json?k=\(k)")
        let page = try await get("/?k=\(k)")
        let missing = try await get("/nope?k=\(k)")
        XCTAssertEqual(noKey, 403)
        XCTAssertEqual(badKey, 403)
        XCTAssertEqual(ok, 200)
        XCTAssertEqual(page, 200)
        XCTAssertEqual(missing, 404)
    }

    /// Ключ правок «телефона на финише», которому судья уже разрешил.
    private let editor = "deeptestsfinishphone"

    func testEditReachesHandler() async throws {
        EditorGate.shared.allow(key: editor, name: "Финиш · iPad")
        defer { EditorGate.shared.forget(key: editor) }
        var got: [FinishEdit] = []
        server.onEdit = { e in got.append(e); return e.action != .ok }
        let id = UUID()
        let edit = FinishEdit(action: .dsq, id: id, bib: nil, by: "Финиш · iPad", reason: "Пропуск ворот 3", editor: editor)
        let dsq = try JSONEncoder().encode(edit)
        let code1 = try await post(dsq, key: LiveServer.accessKey)
        XCTAssertEqual(code1, 200)
        XCTAssertEqual(got.last, edit)
        // Обработчик сказал «не нашёл» — 404, без ключа — 403, мусор — 400.
        let ok = try JSONEncoder().encode(FinishEdit(action: .ok, id: id, bib: nil, by: "x", editor: editor))
        let code2 = try await post(ok, key: LiveServer.accessKey)
        let code3 = try await post(ok, key: "wrong")
        let code4 = try await post(Data("не json".utf8), key: LiveServer.accessKey)
        XCTAssertEqual(code2, 404)
        XCTAssertEqual(code3, 403)
        XCTAssertEqual(code4, 400)
        XCTAssertEqual(got.count, 2)   // без ключа и с мусором обработчик не вызывался
    }

    /// Телефон на финише шлёт правки через FinishEdit.send — тот же путь, что в приложении.
    func testFinishEditSendRoundTrip() async throws {
        // Правка уходит с ключом правок этого телефона; судья его уже разрешил.
        EditorGate.shared.allow(key: EditorKey.mine(), name: "Финиш · iPhone")
        defer { EditorGate.shared.forget(key: EditorKey.mine()) }
        var got: FinishEdit?
        server.onEdit = { e in got = e; return true }
        let session = URL(string: "http://127.0.0.1:8080/session.json?k=\(LiveServer.accessKey)")!
        let ok = await FinishEdit.send(FinishEdit(action: .dnf, id: nil, bib: 12, by: "Финиш · iPhone"), session: session)
        XCTAssertTrue(ok)
        XCTAssertEqual(got?.bib, 12)
        XCTAssertEqual(got?.action, .dnf)
        XCTAssertEqual(got?.editor, EditorKey.mine())
    }

    /// Ключ просмотра знает любой телефон в сети моста — править может только тот, кому разрешил судья.
    func testEditNeedsJudgePermission() async throws {
        let gate = EditorGate.shared
        let stranger = "stranger" + EditorKey.make()   // новый при каждом прогоне: отказ помнится 10 минут
        if gate.request != nil { gate.answer(allow: false) }
        gate.forget(key: stranger)
        defer { gate.forget(key: stranger) }
        var calls = 0
        server.onEdit = { _ in calls += 1; return true }
        let id = UUID()

        // Без ключа правок (прежняя версия приложения на финише) — отказ, судью не беспокоим.
        let old = try JSONEncoder().encode(FinishEdit(action: .ok, id: id, bib: nil, by: "Прежняя версия"))
        let noKey = try await post(old, key: LiveServer.accessKey)
        XCTAssertEqual(noKey, 403)
        XCTAssertNil(gate.request)

        // Незнакомый телефон: правка не применяется, судье — вопрос с подписью телефона.
        let edit = try JSONEncoder().encode(FinishEdit(action: .ok, id: id, bib: nil, by: "Финиш · iPhone", editor: stranger))
        let first = try await post(edit, key: LiveServer.accessKey)
        XCTAssertEqual(first, 403)
        XCTAssertEqual(gate.request?.key, stranger)
        XCTAssertEqual(gate.request?.name, "Финиш · iPhone")
        XCTAssertEqual(calls, 0)

        // Судья разрешил — та же правка проходит, телефон виден в списке.
        gate.answer(allow: true)
        XCTAssertNil(gate.request)
        XCTAssertTrue(gate.names.contains("Финиш · iPhone"))
        let allowed = try await post(edit, key: LiveServer.accessKey)
        XCTAssertEqual(allowed, 200)
        XCTAssertEqual(calls, 1)

        // «hello» только спрашивает: до протокола не доходит.
        let session = URL(string: "http://127.0.0.1:8080/session.json?k=\(LiveServer.accessKey)")!
        let ask = FinishEdit(action: .hello, id: nil, bib: nil, by: "Финиш · iPhone", editor: stranger)
        let hello = await FinishEdit.deliver(ask, session: session)
        XCTAssertEqual(hello, .applied)
        XCTAssertEqual(calls, 1)

        // Разрешение отозвали — снова ждём судью; он отказал — отказ.
        gate.forget(key: stranger)
        let waiting = await FinishEdit.deliver(ask, session: session)
        XCTAssertEqual(waiting, .waiting)
        gate.answer(allow: false)
        let denied = await FinishEdit.deliver(ask, session: session)
        XCTAssertEqual(denied, .denied)
        XCTAssertEqual(calls, 1)

        // Устаревший адрес тренировки (не тот ключ просмотра) — это не отказ судьи.
        let stale = await FinishEdit.deliver(ask, session: URL(string: "http://127.0.0.1:8080/session.json?k=wrong")!)
        XCTAssertEqual(stale, .failed)
    }

    /// Несколько телефонов спрашивают одновременно (8 устройств на мосту).
    func testParallelViewers() async throws {
        let k = LiveServer.accessKey
        let codes = try await withThrowingTaskGroup(of: Int.self) { g in
            for i in 0..<16 { g.addTask { try await self.get(i % 2 == 0 ? "/session.json?k=\(k)" : "/data.json?k=\(k)") } }
            return try await g.reduce(into: [Int]()) { $0.append($1) }
        }
        XCTAssertEqual(codes.count, 16)
        XCTAssertTrue(codes.allSatisfy { $0 == 200 }, "\(codes)")
    }
}

// MARK: - Совмещение финишей пульта и датчика

final class MergeFuzzTests: XCTestCase {
    /// Каждый настоящий финиш приходит строкой датчика и сообщением пульта в случайном порядке, часть —
    /// только одним из них; часть спортсменов — с одинаковым до сотой временем. Ни одна запись не теряется
    /// и не задваивается.
    func testRandomPultSensorSequencesKeepEveryFinish() {
        var rng = SeededRandom(2711)
        for round in 0..<40 {
            let store = tempStore()
            let n = Int.random(in: 3...14, using: &rng)
            var times: [Double] = []
            for _ in 0..<n {
                // Каждый третий — то же время, что у предыдущего (одинаковое до сотой).
                if let last = times.last, Int.random(in: 0..<3, using: &rng) == 0 { times.append(last) }
                else { times.append(Double(Int.random(in: 2500...4500, using: &rng)) / 100) }
            }
            enum Ev { case sensor(Int), pult(Int) }
            var events: [Ev] = []
            // Известный предел: если у двух спортсменов одно и то же до сотой время и у одного потерялась
            // строка датчика, а у другого — сообщение пульта, две половинки неотличимы от одного финиша.
            // Такие (очень редкие) сочетания здесь не генерируются: у финишей с общим временем есть оба источника.
            let shared = Set(times.indices.filter { i in times.indices.contains { $0 != i && times[$0] == times[i] } })
            for i in 0..<n {
                switch shared.contains(i) ? 9 : Int.random(in: 0..<10, using: &rng) {
                case 0: events.append(.sensor(i))                 // пульт не дошёл
                case 1: events.append(.pult(i))                   // строка датчика не дошла
                default: events += Int.random(in: 0..<2, using: &rng) == 0 ? [.sensor(i), .pult(i)] : [.pult(i), .sensor(i)]
                }
            }
            // Перемешиваем соседей: события разных финишей могут прийти вперемешку.
            for k in stride(from: events.count - 1, to: 0, by: -1) where Int.random(in: 0..<4, using: &rng) == 0 {
                events.swapAt(k, k - 1)
            }
            let t0 = Date()
            for (k, e) in events.enumerated() {
                let now = t0.addingTimeInterval(Double(k))
                switch e {
                case .sensor(let i): store.consider(sensorLine(times[i]), athlete: 100 + i, mode: "Лыжи", lastCommand: nil, now: now)
                case .pult(let i): store.addFromPult(String(format: "%.2f", times[i]), athlete: 100 + i, mode: "Лыжи", now: now)
                }
            }
            XCTAssertEqual(store.items.count, n, "раунд \(round): \(times)")
        }
    }

    /// Журнал моста после переподключения повторяет уже принятые финиши — новых строк не появляется.
    func testBridgeLogReplayAddsNothing() {
        let store = tempStore()
        let t0 = Date()
        for i in 0..<20 {
            let line = sensorLine(30 + Double(i) * 0.37)
            store.consider(line, athlete: i + 1, mode: "Лыжи", lastCommand: nil, now: t0.addingTimeInterval(Double(i) * 20),
                           bridgeSeq: i + 1)
        }
        for i in 0..<20 {
            let line = sensorLine(30 + Double(i) * 0.37)
            XCTAssertNil(store.consider(line, athlete: nil, mode: "Журнал моста", lastCommand: nil,
                                        now: t0.addingTimeInterval(Double(i) * 20), bridgeSeq: i + 1, fromBridgeLog: true))
        }
        XCTAssertEqual(store.items.count, 20)
    }
}

// MARK: - Разбор: мусор не роняет программу

final class ParserRobustnessTests: XCTestCase {
    func testGarbageNeverCrashes() {
        var rng = SeededRandom(42)
        let alphabet = Array("Fin:Res Start@#0123456789-:./,;=()[]<>abcxyzАБВ \t\r\n\u{0}é😀")
        let seeds = ["Fin: 00-00-31-48", "Res: 00:00:10:43", "Start 5: 26/11/26  10-42-18", "@ok share http://192.168.4.2:8080/session.json?k=x",
                     "@operator request 192.168.4.5", "@pult F 12 31.48", "@log 5 1795678925 12 Fin: 00-00-31-48", "Int 1: 00:00:10:43"]
        for i in 0..<3000 {
            var s: String
            if i % 3 == 0 {
                s = String((0..<Int.random(in: 0...60, using: &rng)).map { _ in alphabet.randomElement(using: &rng)! })
            } else {
                // Испорченная настоящая строка: вырезан, вставлен или заменён кусок.
                var c = Array(seeds.randomElement(using: &rng)!)
                for _ in 0..<Int.random(in: 1...4, using: &rng) where !c.isEmpty {
                    let p = Int.random(in: 0..<c.count, using: &rng)
                    switch Int.random(in: 0..<3, using: &rng) {
                    case 0: c.remove(at: p)
                    case 1: c.insert(alphabet.randomElement(using: &rng)!, at: p)
                    default: c[p] = alphabet.randomElement(using: &rng)!
                    }
                }
                s = String(c)
            }
            _ = SensorReply.parse(s)
            _ = BridgeMessage.parse(s)
            _ = TimeParser.seconds(from: s)
            _ = ResultDetector.looksLikeTime(s)
            _ = SensorStartClock.stamp(of: s)
            _ = CSVText.safe(s)
            _ = CoachSessionCode.urls(from: s)
            _ = LiveServer.key(of: s)
            _ = LiveServer.path(of: s)
            _ = LiveServer.isComplete(Data(s.utf8))
        }
    }

    func testTimeRoundTripsAtHundredths() {
        var rng = SeededRandom(7)
        for _ in 0..<2000 {
            let cs = Int.random(in: 1...(59 * 6000), using: &rng)
            let s = Double(cs) / 100
            XCTAssertEqual(TimeParser.seconds(from: sensorLine(s)) ?? -1, s, accuracy: 0.0001)
            XCTAssertEqual(TimeParser.seconds(from: TimeParser.format(s)) ?? -1, s, accuracy: 0.0001)
        }
    }
}

// MARK: - Протокол на диске

final class PersistenceTests: XCTestCase {
    func testHistoryFlagsAndSplitsSurviveRestart() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let d = UserDefaults(suiteName: "persist-\(UUID().uuidString)")!
        do {
            let s = ResultsStore(fileURL: url, defaults: d)
            let r = s.consider("Fin: 00-00-31-48", athlete: 7, mode: "Лыжи", lastCommand: nil)!
            s.flagBib("пульт дал № 012", for: r.id)
            s.setSplits([12.34, 25.11], for: r.id)
            s.editResult(r.id, bib: 8, text: "Fin: 00-00-31-48")
            s.setDSQ(true, reason: "Фальстарт", for: r.id)
        }
        let again = ResultsStore(fileURL: url, defaults: d)
        let r = again.items.first!
        XCTAssertEqual(r.athlete, 8)
        XCTAssertEqual(r.text, "DSQ")
        XCTAssertEqual(r.dsqReason, "Фальстарт")
        XCTAssertEqual(r.bibCheck, "пульт дал № 012")
        XCTAssertEqual(r.splits, [12.34, 25.11])
        XCTAssertEqual(r.history?.count, 2)
        XCTAssertFalse(again.loadFailed)
    }

    func testSessionPayloadRoundTrip() {
        var r = RaceResult(date: Date(), athlete: 5, mode: "Лыжи", text: "Fin: 00-00-31-48")
        r.history = [ResultChange(date: Date(), by: "Финиш · iPad", what: "номер № 004 → № 005")]
        r.bibCheck = "пульт дал № 004"
        let p = CoachSessionPayload(title: "Тренировка", coach: "Тренер", updated: Date(), results: [r],
                                    onCourse: [Starter(bib: 6, startedAt: Date())], conditions: TrainingConditions(), competition: nil)
        let back = CoachSessionPayload.decode(CoachSessionPayload.encode(p))
        XCTAssertEqual(back?.results.first?.history?.first?.by, "Финиш · iPad")
        XCTAssertEqual(back?.results.first?.bibCheck, "пульт дал № 004")
        XCTAssertEqual(back?.onCourse.first?.bib, 6)
    }
}

// MARK: - Финиш находит своего: частые старты, уход часов датчика

final class MatchingStressTests: XCTestCase {
    /// Старты каждые 8 с, время заезда 25–40 с: на трассе одновременно до пяти человек. Каждый финиш
    /// по времени забега находит своего, даже если финишируют не в порядке старта.
    func testFrequentStartsMatchByRunTime() {
        var rng = SeededRandom(99)
        let s = RaceSession(defaults: UserDefaults(suiteName: "match-\(UUID().uuidString)")!)
        let t0 = Date()
        var runs: [(bib: Int, start: Date, run: Double)] = []
        for i in 0..<30 {
            let start = t0.addingTimeInterval(Double(i) * 8)
            s.started(i + 1, at: start, crossed: true)
            runs.append((i + 1, start, Double(Int.random(in: 2500...4000, using: &rng)) / 100))
        }
        var wrong = 0
        for r in runs.sorted(by: { $0.start.addingTimeInterval($0.run) < $1.start.addingTimeInterval($1.run) }) {
            // Строка финиша доходит с задержкой до 0,6 с.
            let arrived = r.start.addingTimeInterval(r.run + Double(Int.random(in: 0...60, using: &rng)) / 100)
            let m = s.finisherMatch(runTime: r.run, at: arrived)
            if m.bib != r.bib { wrong += 1 }
            s.finished(m.bib)
        }
        XCTAssertEqual(wrong, 0)
    }

    /// Часы датчика уходят на 10 с в час: часовая тренировка, старт каждые 40 с, каждая пятая строка старта
    /// опаздывает на 3–6 с. Опоздавшие получают момент старта по часам датчика с точностью ±1 с.
    func testSensorClockDriftOverAnHour() {
        var rng = SeededRandom(5)
        let clock = SensorStartClock()
        let f = DateFormatter()
        f.dateFormat = "yy/MM/dd  HH-mm-ss"
        let phone0 = Date(timeIntervalSince1970: 1_795_670_000)
        for i in 0..<90 {
            let truth = phone0.addingTimeInterval(Double(i) * 40 + Double(Int.random(in: 0...99, using: &rng)) / 100)
            let drift = 13 + truth.timeIntervalSince(phone0) * 10 / 3600      // часы датчика впереди и уходят
            let sensorTime = truth.addingTimeInterval(drift)
            let late = i % 5 == 4 ? Double(Int.random(in: 300...600, using: &rng)) / 100 : 0.3
            let line = "Start \(i + 1): " + f.string(from: sensorTime)
            let got = clock.crossing(line: line, receivedAt: truth.addingTimeInterval(late))
            // Цель — момент, когда строка пришла бы при обычной доставке (0,3 с после старта).
            XCTAssertEqual(got.timeIntervalSince(truth), late <= 1.5 ? late : 0.3, accuracy: 1.2, "старт \(i + 1)")
        }
    }
}

// MARK: - Замечания 27.11: шорт-трек, короткие интервалы

final class ModeEdgeTests: XCTestCase {
    private func session() -> RaceSession { RaceSession(defaults: UserDefaults(suiteName: "mode-\(UUID().uuidString)")!) }

    /// Шорт-трек: после круга спортсмен остаётся на трассе, следующий круг находит его же, часы — от конца круга.
    func testShortTrackLapsKeepAthleteOnCourse() {
        let s = session()
        let t0 = Date()
        s.started(7, at: t0, crossed: true)
        let lap1 = s.finisherMatch(runTime: 10.0, at: t0.addingTimeInterval(10.2))
        XCTAssertEqual(lap1.bib, 7)
        s.lapFinished(7, at: t0.addingTimeInterval(10.2))
        XCTAssertEqual(s.onCourse.map(\.bib), [7])
        XCTAssertEqual(s.onCourse.first?.crossedAt, t0.addingTimeInterval(10.2))
        let lap2 = s.finisherMatch(runTime: 9.8, at: t0.addingTimeInterval(20.3))
        XCTAssertEqual(lap2.bib, 7)
        XCTAssertTrue(lap2.byTime)
    }

    /// Шорт-трек вдвоём: после круга первый встаёт за вторым.
    func testShortTrackRotation() {
        let s = session()
        let t0 = Date()
        s.started(1, at: t0, crossed: true)
        s.started(2, at: t0.addingTimeInterval(1), crossed: true)
        s.lapFinished(1, at: t0.addingTimeInterval(11))
        XCTAssertEqual(s.onCourse.map(\.bib), [2, 1])
    }

    /// Аудит 08.12.2026: старты через 4 с, строка финиша № 1 опоздала на 5 с (повтор на пути датчик → мост).
    /// По времени она ближе к старту № 2 — номер уходит ему, но с пометкой «возможно, это № 001».
    /// Обгон со строкой, пришедшей вовремя, — без пометки.
    func testLateFinishLineFlagsEarlierRider() {
        let s = session()
        s.variant = .turn
        let t0 = Date()
        s.started(1, at: t0, crossed: true)
        s.started(2, at: t0.addingTimeInterval(4), crossed: true)
        let late = s.finisherMatch(runTime: 30.0, at: t0.addingTimeInterval(35))
        XCTAssertEqual(late.bib, 2)
        XCTAssertTrue(late.ambiguous)
        XCTAssertEqual(s.lateRival(of: 2, runTime: 30.0, at: t0.addingTimeInterval(35)), 1)
        XCTAssertTrue(s.doubtNote(for: 2, runTime: 30.0, at: t0.addingTimeInterval(35)).contains("001"))
        // № 2 обогнал № 1, строка пришла через 0,3 с — совпадение точное, пометки нет.
        let overtake = s.finisherMatch(runTime: 28.0, at: t0.addingTimeInterval(32.3))
        XCTAssertEqual(overtake.bib, 2)
        XCTAssertFalse(overtake.ambiguous)
        // Стартовавший раньше больше чем на 8 с до ожидаемого старта — опозданием не объяснить.
        XCTAssertNil(s.lateRival(of: 2, runTime: 20.0, at: t0.addingTimeInterval(35)))
        // Шорт-трек не проверяем.
        s.variant = .shortTrack
        XCTAssertNil(s.lateRival(of: 2, runTime: 30.0, at: t0.addingTimeInterval(35)))
    }

    /// Аудит «после обрыва», 08.12.2026: лыжи вёл пульт, телефон был без связи — старт из журнала заводит
    /// спортсмена с номером из записи, и финиш из журнала находит его по времени (раньше — без номера).
    func testJournalStartAddsMissedRider() {
        let s = session()
        s.variant = .ski
        let t0 = Date().addingTimeInterval(-120)
        s.lateSensorStart(number: nil, at: t0, journalBib: 12)
        XCTAssertEqual(s.onCourse.map(\.bib), [12])
        XCTAssertEqual(s.onCourse.first?.crossedAt, t0)
        let m = s.finisherMatch(runTime: 30.0, at: t0.addingTimeInterval(30.3))
        XCTAssertEqual(m.bib, 12)
        XCTAssertTrue(m.byTime)
        // Повтор того же старта и номер, который уже на трассе, — второй записи нет.
        s.lateSensorStart(number: nil, at: t0.addingTimeInterval(1), journalBib: 12)
        XCTAssertEqual(s.onCourse.count, 1)
        // Есть взведённый, ещё не стартовавший, — отмечается он, номер журнала не заводится.
        s.started(20, at: t0.addingTimeInterval(9))
        s.lateSensorStart(number: nil, at: t0.addingTimeInterval(10), journalBib: 19)
        XCTAssertEqual(s.onCourse.map(\.bib), [12, 20])
        XCTAssertNotNil(s.onCourse.last?.crossedAt)
        // Старт раньше уже стоящих — встаёт по порядку пересечения.
        s.lateSensorStart(number: nil, at: t0.addingTimeInterval(-5), journalBib: 7)
        XCTAssertEqual(s.onCourse.map(\.bib), [7, 12, 20])
        // Последовательный старт: номер из строки датчика, взведённого нет — заводится, только если запись журнала
        // говорит тот же номер (одной строке датчика не верим — см. testLateJournalStartTurn).
        let t = session()
        t.variant = .turn
        t.lateSensorStart(number: 5, at: t0, journalBib: 6)
        XCTAssertTrue(t.onCourse.isEmpty)
        t.lateSensorStart(number: 5, at: t0, journalBib: 5)
        XCTAssertEqual(t.onCourse.map(\.bib), [5])
    }

    /// Стресс-тест 08.12.2026: строка старта, опоздавшая на рывке связи, приходит уже после «СТАРТ» следующему —
    /// старт достаётся тому, кого взвели до пересечения, а не последнему взведённому.
    func testLateStartLineGoesToArmedBeforeCrossing() {
        let s = session()
        s.variant = .timeTrial
        let t0 = Date().addingTimeInterval(-60)
        s.started(1, at: t0)
        s.started(2, at: t0.addingTimeInterval(6))       // «СТАРТ» второму, а строка старта первого ещё в пути
        s.sensorStarted(at: t0.addingTimeInterval(2))    // момент пересечения по часам датчика
        XCTAssertNotNil(s.onCourse.first { $0.bib == 1 }?.crossedAt)
        XCTAssertNil(s.onCourse.first { $0.bib == 2 }?.crossedAt)
        s.sensorStarted(at: t0.addingTimeInterval(8))
        XCTAssertNotNil(s.onCourse.first { $0.bib == 2 }?.crossedAt)
        // Часы датчика сбились (пересечение «раньше» всех взводов) — как раньше, последний взведённый.
        let u = session()
        u.variant = .timeTrial
        u.started(5, at: t0.addingTimeInterval(10))
        u.sensorStarted(at: t0)
        XCTAssertNotNil(u.onCourse.first?.crossedAt)
    }

    /// Перепроверка 08.12.2026: запись журнала о старте, пришедшая после финиша (старт и финиш — событиями пульта),
    /// и список пульта не возвращают на трассу финишировавшего или снятого кнопкой; новый старт после снятия — заводится.
    func testMissedStartSkipsFinishedAndRemoved() {
        let s = session()
        s.variant = .ski
        let t0 = Date().addingTimeInterval(-200)
        s.started(4, at: t0, crossed: true)
        s.finished(4, at: t0.addingTimeInterval(30))
        s.lateSensorStart(number: nil, at: t0, journalBib: 4)
        XCTAssertTrue(s.onCourse.isEmpty)
        s.started(6, at: t0.addingTimeInterval(40), crossed: true)
        s.remove(6, at: t0.addingTimeInterval(50))
        s.mergePultCourse([(bib: 6, seconds: 160)], now: t0.addingTimeInterval(200)) { _, _ in false }
        XCTAssertTrue(s.onCourse.isEmpty)
        s.lateSensorStart(number: nil, at: t0.addingTimeInterval(60), journalBib: 6)
        XCTAssertEqual(s.onCourse.map(\.bib), [6])
    }

    /// Аудит 08.12.2026: правка номера — новый снимается с трассы, только если стартовал до финиша;
    /// тот, кому финиш достался по ошибке, возвращается со своим стартом.
    func testBibEditRestoresWronglyFinished() {
        let s = session()
        s.variant = .ski
        let t0 = Date().addingTimeInterval(-100)
        s.started(5, at: t0, crossed: true)
        s.started(6, at: t0.addingTimeInterval(10), crossed: true)
        let finishAt = t0.addingTimeInterval(40)
        s.finished(5, at: finishAt)            // финиш записан 5-му по ошибке, на самом деле финишировал 6-й
        XCTAssertEqual(s.onCourse.map(\.bib), [6])
        s.bibEdited(from: 5, to: 6, finishAt: finishAt) { _, _ in false }
        XCTAssertEqual(s.onCourse.map(\.bib), [5])
        XCTAssertEqual(s.onCourse.first?.crossedAt, t0)
        // Правят старый результат, а спортсмен едет сейчас (стартовал после того финиша) — с трассы не снимаем.
        s.started(9, at: Date(), crossed: true)
        s.bibEdited(from: nil, to: 9, finishAt: finishAt) { _, _ in false }
        XCTAssertTrue(s.onCourse.contains { $0.bib == 9 })
        // У старого есть другой результат после старта — не возвращаем.
        let u = session()
        u.variant = .ski
        u.started(3, at: t0, crossed: true)
        u.finished(3, at: finishAt)
        u.bibEdited(from: 3, to: 4, finishAt: finishAt) { bib, _ in bib == 3 }
        XCTAssertTrue(u.onCourse.isEmpty)
    }

    /// Аудит 08.12.2026: старт отменён, калитка осталась взведённой — пересечение никому; финиши тех, кто
    /// тогда ехал, — «Проверить»; обойдённый следующим «СТАРТ» старт не получает.
    func testStrayGateCrossing() {
        let s = session()
        s.variant = .ski
        let t0 = Date().addingTimeInterval(-60)
        s.started(1, at: t0, crossed: true)
        s.gateArmedForNobody = true
        s.sensorStarted(at: t0.addingTimeInterval(5))
        XCTAssertFalse(s.gateArmedForNobody)
        XCTAssertEqual(s.strayStart?.riders, [1])
        XCTAssertTrue(s.takeStrayFinish(1))
        XCTAssertNil(s.strayStart)
        XCTAssertFalse(s.takeStrayFinish(1))
        // Новый «СТАРТ» снимает «взведена ни для кого».
        s.gateArmedForNobody = true
        s.started(2, at: t0.addingTimeInterval(20))
        XCTAssertFalse(s.gateArmedForNobody)
        // Обойдённый (passedOver) — не получает следующий старт.
        let o = session()
        o.variant = .ski
        o.started(7, at: t0)
        o.started(8, at: t0.addingTimeInterval(5))
        o.sensorStarted(at: t0.addingTimeInterval(6))          // ушёл 8-й, 7-й обойдён
        o.sensorStarted(at: t0.addingTimeInterval(30))         // лишнее пересечение
        XCTAssertNil(o.onCourse.first { $0.bib == 7 }?.crossedAt)
    }

    /// Аудит 08.12.2026: датчик сам сообщил «№ 1 из 1» после шорт-трека — номер возвращается при настройке,
    /// даже если в приложении уже записано «из 2»; готовность показывает это.
    func testSensorLeftAloneAfterShortTrack() {
        UserDefaults.standard.set(2, forKey: SettingKey.sensorTotal)
        XCTAssertFalse(ModeSetup.needsRestore(for: .ski))
        XCTAssertTrue(ModeSetup.needsRestore(for: .ski, sensorTotal: 1))
        XCTAssertFalse(ModeSetup.needsRestore(for: .shortTrack, sensorTotal: 1))
        XCTAssertTrue(ModeSetup.preview(.ski, sensorTotal: 1).first?.hasPrefix("#i") == true)
        var c = SensorConfig(); c.number = 1; c.total = 1; c.mode = TimerMode.classic.rawValue
        let check = Readiness.sensorModeCheck(c, variant: .ski, courseEmpty: true) {}
        XCTAssertEqual(check.state, .warn)
        XCTAssertNotNil(check.action)
        XCTAssertTrue(check.detail.contains("№ 1 из 1"))
    }

    /// Аудит «после обрыва», 08.12.2026: список пульта добавляет тех, кого телефон не знал,
    /// но не возвращает на трассу финишировавших после своего старта.
    func testMergePultCourse() {
        let s = session()
        s.variant = .ski
        let now = Date()
        s.started(5, at: now.addingTimeInterval(-10), crossed: true)
        let added = s.mergePultCourse([(bib: 5, seconds: 10), (bib: 8, seconds: 20), (bib: 9, seconds: 40)], now: now) { bib, _ in bib == 9 }
        XCTAssertEqual(added, 1)
        XCTAssertEqual(s.onCourse.map(\.bib), [8, 5])
        XCTAssertEqual(s.mergePultCourse([], now: now) { _, _ in false }, 0)
        XCTAssertEqual(s.onCourse.count, 2)
    }

    /// Старты через 3 с, финиш 4,0 с на пятой секунде: оба старта подходят — пометка «под сомнением».
    func testCloseStartsAreAmbiguous() {
        let s = session()
        let t0 = Date()
        s.started(1, at: t0, crossed: true)
        s.started(2, at: t0.addingTimeInterval(3), crossed: true)
        let m = s.finisherMatch(runTime: 4.0, at: t0.addingTimeInterval(5))
        XCTAssertEqual(m.bib, 1)
        XCTAssertTrue(m.ambiguous)
        // Однозначный случай — без пометки.
        let clear = s.finisherMatch(runTime: 30.0, at: t0.addingTimeInterval(33.2))
        XCTAssertEqual(clear.bib, 2)
        XCTAssertFalse(clear.ambiguous)
    }

    /// Параллельный старт: номер датчика в строке определяет дорожку; без него — первая свободная (это и помечается).
    func testParallelLaneFromSensorNumber() {
        let lanes = ParallelHeat(defaults: UserDefaults(suiteName: "lanes-\(UUID().uuidString)")!)
        XCTAssertNil(ParallelHeat.sensorNumber(in: "Fin: 00-00-31-48"))
        XCTAssertEqual(ParallelHeat.sensorNumber(in: "Fin2: 00-00-31-48"), 2)
        XCTAssertNotNil(lanes.laneFor(line: "Fin: 00-00-31-48"))
        // Чужой номер датчика (Fin9 при двух дорожках) — дорожка не «по датчику»: будет пометка.
        XCTAssertFalse(lanes.laneIsFromSensor(line: "Fin9: 00-00-31-48"))
        XCTAssertFalse(lanes.laneIsFromSensor(line: "Fin: 00-00-31-48"))
        XCTAssertTrue(lanes.laneIsFromSensor(line: "Fin2: 00-00-31-48") || lanes.laneIsFromSensor(line: "Fin1: 00-00-31-48"))
    }
}

/// Строки живого датчика (прошивка 3.3), прогон всех режимов на мосту с калиткой 20.12.2026.
final class LiveSensorTests: XCTestCase {
    private let t0 = Date(timeIntervalSince1970: 1_800_000_000)
    private func session(_ v: RaceVariant) -> RaceSession {
        let s = RaceSession(defaults: UserDefaults(suiteName: "live-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = v
        return s
    }
    private func store() -> ResultsStore {
        ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent("live-\(UUID().uuidString).json"),
                     defaults: UserDefaults(suiteName: "live-\(UUID().uuidString)")!)
    }

    // «Sum: 00:00:52:08» записывался как 52.00.
    func testShuttleSumKeepsHundredths() {
        XCTAssertEqual(TimeParser.seconds(from: "Sum: 00:00:52:08") ?? 0, 52.08, accuracy: 0.0001)
        XCTAssertEqual(TimeParser.seconds(from: "1:02,50") ?? 0, 62.5, accuracy: 0.0001)
        XCTAssertEqual(TimeParser.seconds(from: "31.48") ?? 0, 31.48, accuracy: 0.0001)
    }

    // Параллельный старт: финиш дорожки приходит только строкой «Num 1 Res» — он терялся как сверка.
    func testParallelFinishComesOnlyAsNumLine() {
        let st = store()
        XCTAssertEqual(st.parallelNumFinish("Num 1 Res: 00:00:05:95", seen: []), "Res: 00:00:05:95")
        XCTAssertEqual(st.parallelNumFinish("Num 2 Res: 00:00:05:95", seen: [("Num 1 Res: 00:00:05:95", Date(), UUID())]),
                       "Res: 00:00:05:95")                                       // вторая дорожка с тем же временем
        XCTAssertNil(st.parallelNumFinish("Num 1 Res: 00:00:05:95", seen: [("Num 1 Res: 00:00:05:95", Date(), UUID())]))
        XCTAssertNil(st.parallelNumFinish("Fin: 00-00-05-95", seen: []))
        st.consider("Fin: 00-00-05-95", athlete: 1, mode: "m", lastCommand: nil)
        XCTAssertNil(st.parallelNumFinish("Num 1 Fin: 00-00-05-95", seen: []))     // время уже пришло обычной строкой
    }

    // Последовательный старт: после «#n005» и «#n006» датчик оба раза прислал «Start 1».
    func testTurnStartNumberIsNotTheBib() {
        let s = session(.turn)
        s.started(5, at: t0)
        if let b = s.turnBib(1, at: t0 + 5) { s.liveTurnStart(b, at: t0 + 5) }
        s.started(6, at: t0 + 10)
        if let b = s.turnBib(1, at: t0 + 15) { s.liveTurnStart(b, at: t0 + 15) }
        XCTAssertEqual(s.onCourse.map(\.bib), [5, 6])
        XCTAssertTrue(s.onCourse.allSatisfy { $0.crossedAt != nil })
    }

    // Калитку открыли без взвода: «Start 2», «Start 3» — ничьи; с пультом номер из его очереди — его.
    func testTurnGateWithoutArming() {
        let s = session(.turn)
        s.started(7, at: t0)
        if let b = s.turnBib(1, at: t0 + 5) { s.liveTurnStart(b, at: t0 + 5) }
        XCTAssertNil(s.turnBib(2, at: t0 + 60))
        XCTAssertNil(s.turnBib(3, at: t0 + 70))
        s.noteStrayStart(at: t0 + 70)
        XCTAssertEqual(s.strayStart?.riders, [7])
        let p = session(.turn)
        XCTAssertEqual(p.turnBib(4, at: t0, pultQueue: [4, 5]), 4)
        XCTAssertEqual(p.turnBib(4, at: t0, observer: true), 4)
    }

    // После «#i» датчик 2 с отвергал «#f» — режим шорт-трека не включался.
    func testSensorGetsTimeToChangeItsNumber() {
        XCTAssertEqual(Cmd.offsets(["#i1-1", "#f02", "#ah"]), [0, 4.5, 4.9])
        XCTAssertEqual(Cmd.offsets(["#n005", "#T"]), [0, 0.4])
        XCTAssertEqual(Cmd.span([Cmd.reset, "#f03", "#ah"]), 3.4, accuracy: 0.001)
    }
}
