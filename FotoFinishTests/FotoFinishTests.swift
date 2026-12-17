import XCTest
import AVFoundation
@testable import FotoFinish

final class CommandTests: XCTestCase {
    func testPaddedCommands() {
        XCTAssertEqual(Cmd.group(5), "#!0005")
        XCTAssertEqual(Cmd.group(12345), "#!12345")
        XCTAssertEqual(Cmd.sensorId(1, of: 2), "#i1-2")
        XCTAssertEqual(Cmd.board(true), "#b1")
        XCTAssertEqual(Cmd.board(false), "#b0")
        XCTAssertEqual(Cmd.width(40), "#w040")
        XCTAssertEqual(Cmd.mode(.turn), "#f04")
        XCTAssertEqual(Cmd.segments(2), "#h02")
        XCTAssertEqual(Cmd.auto(true), "#aa")
        XCTAssertEqual(Cmd.auto(false), "#ah")
        XCTAssertEqual(Cmd.splits(true), "#y1")
        XCTAssertEqual(Cmd.displayTime(6), "#p06")
        XCTAssertEqual(Cmd.athlete(5), "#n005")
        XCTAssertEqual(Cmd.athlete(-3), "#n000")
        XCTAssertEqual(Cmd.sensor(11), "#o11")
    }

    func testDateAndTime() {
        var c = DateComponents()
        c.year = 2019; c.month = 9; c.day = 28; c.hour = 17; c.minute = 45; c.second = 0
        let date = Calendar(identifier: .gregorian).date(from: c)!
        XCTAssertEqual(Cmd.date(date), "#d19.09.28")
        XCTAssertEqual(Cmd.time(date), "#t17.45.00")
    }

    func testSecretsAreMaskedInLog() {
        XCTAssertEqual(BLEManager.maskSecrets("@auth 1234"), "@auth ••••")
        XCTAssertEqual(BLEManager.maskSecrets("@setpass qwerty"), "@setpass ••••")
        XCTAssertEqual(BLEManager.maskSecrets("#T"), "#T")
        // Системный пароль владельца (мост 2.9) — и в ответе старого моста, который повторяет команду.
        XCTAssertEqual(BLEManager.maskSecrets("@setadmin owner123"), "@setadmin ••••")
        XCTAssertEqual(BLEManager.maskSecrets("@admin owner123 @setpass newpass"), "@admin ••••")
        XCTAssertEqual(BLEManager.maskSecrets("неизвестная команда моста: @admin owner123 @setpass x"),
                       "неизвестная команда моста: @admin ••••")
    }

    /// Аудит 08.12.2026: смена пароля моста с системным паролем владельца.
    func testOwnerPasswordCommand() {
        XCTAssertEqual(BLEManager.setPasswordCommand("newpass", owner: ""), "@setpass newpass")
        XCTAssertEqual(BLEManager.setPasswordCommand("newpass", owner: " owner123 "), "@admin owner123 @setpass newpass")
    }

    /// Аудит 08.12.2026: после команд настройки датчика пульт ждёт; «#T» (старт готов) — не настройка, «#t…» (время) — настройка.
    func testSettingCommandsHoldPult() {
        XCTAssertTrue(BLEManager.isSettingCommand("#f01"))
        XCTAssertTrue(BLEManager.isSettingCommand("#ah"))
        XCTAssertTrue(BLEManager.isSettingCommand("#o3"))
        XCTAssertTrue(BLEManager.isSettingCommand("#t12.30.00"))
        XCTAssertTrue(BLEManager.isSettingCommand("#d26.12.08"))
        XCTAssertFalse(BLEManager.isSettingCommand("#T"))
        XCTAssertFalse(BLEManager.isSettingCommand("#n012"))
        XCTAssertFalse(BLEManager.isSettingCommand("#c"))
        XCTAssertFalse(BLEManager.isSettingCommand("#u"))
        XCTAssertFalse(BLEManager.isSettingCommand("@pult H 3"))
    }
}

final class LineSplitterTests: XCTestCase {
    func testCRLFAndPartialLines() {
        var s = LineSplitter()
        XCTAssertEqual(s.append(Data("OK\r\n00:12".utf8)), ["OK"])
        XCTAssertTrue(s.hasPending)
        XCTAssertEqual(s.append(Data(".345\n".utf8)), ["00:12.345"])
        XCTAssertFalse(s.hasPending)
    }

    func testLoneCRAndLF() {
        var s = LineSplitter()
        XCTAssertEqual(s.append(Data("A\rB\nC\r\n".utf8)), ["A", "B", "C"])
    }

    func testFlushTail() {
        var s = LineSplitter()
        XCTAssertEqual(s.append(Data("Err2".utf8)), [])
        XCTAssertEqual(s.flush(), ["Err2"])
        XCTAssertEqual(s.flush(), [])
    }

    func testWindows1251() {
        var s = LineSplitter()
        let cp1251 = "Старт".data(using: .windowsCP1251)!
        XCTAssertEqual(s.append(cp1251 + Data("\n".utf8)), ["Старт"])
    }

    func testGluedBridgeLineIsSplit() {
        var s = LineSplitter()
        XCTAssertEqual(s.append(Data("12.345@state connected HC-06\r\n".utf8)),
                       ["12.345", "@state connected HC-06"])
    }

    func testBridgeLineAloneIsNotSplit() {
        XCTAssertEqual(LineSplitter.splitGluedBridgeLine("@state connected HC-06"), ["@state connected HC-06"])
        XCTAssertEqual(LineSplitter.splitGluedBridgeLine("a@ok target x@err y"), ["a", "@ok target x", "@err y"])
    }
}

final class BridgeMessageTests: XCTestCase {
    func testState() {
        XCTAssertEqual(BridgeMessage.parse("@state connected 98:D3:31:F5:12:34"),
                       .state(.connected("98:D3:31:F5:12:34")))
        XCTAssertEqual(BridgeMessage.parse("@state paused HC-06"), .state(.paused("HC-06")))
        XCTAssertEqual(BridgeMessage.parse("@state connecting HC-06"), .state(.connecting("HC-06")))
        XCTAssertEqual(BridgeMessage.parse("@state disconnected HC-06"), .state(.disconnected("HC-06")))
    }

    func testDeviceWithSpacesInName() {
        XCTAssertEqual(BridgeMessage.parse("@dev 98:D3:31:F5:12:34 -61 My Sensor 2"),
                       .device(BridgeDevice(mac: "98:D3:31:F5:12:34", rssi: -61, name: "My Sensor 2")))
    }

    func testScanAndAuth() {
        XCTAssertEqual(BridgeMessage.parse("@scan start"), .scanStarted)
        XCTAssertEqual(BridgeMessage.parse("@scan done 3"), .scanFinished(3))
        XCTAssertEqual(BridgeMessage.parse("@auth ok"), .authOK)
        XCTAssertEqual(BridgeMessage.parse("@auth fail"), .authFailed)
        XCTAssertEqual(BridgeMessage.parse("@auth required"), .authRequired)
        XCTAssertEqual(BridgeMessage.parse("@err датчик не подключён"), .error("датчик не подключён"))
        XCTAssertNil(BridgeMessage.parse("00:12.345"))
    }

    func testTargetOfState() {
        XCTAssertEqual(BridgeSensorState.paused("98:D3:31:F5:12:34").target, "98:D3:31:F5:12:34")
        XCTAssertNil(BridgeSensorState.unknown.target)
        XCTAssertNil(BridgeSensorState.paused("").target)
    }
}

final class ResultsTests: XCTestCase {
    private var url: URL!

    override func setUp() {
        url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
    }

    override func tearDown() {
        try? FileManager.default.removeItem(at: url)
        try? FileManager.default.removeItem(at: url.deletingLastPathComponent()
            .appendingPathComponent(url.deletingPathExtension().lastPathComponent + "-deleted.json"))
    }

    func testDetector() {
        XCTAssertTrue(ResultDetector.looksLikeTime("00:12.345"))
        XCTAssertTrue(ResultDetector.looksLikeTime("12.34"))
        XCTAssertTrue(ResultDetector.looksLikeTime("[демо] Результат: 00:05.123"))
        XCTAssertFalse(ResultDetector.looksLikeTime("OK"))
        XCTAssertFalse(ResultDetector.looksLikeTime("Err1"))
        XCTAssertFalse(ResultDetector.looksLikeTime("@state connected 98:D3:31"))
        XCTAssertFalse(ResultDetector.looksLikeTime("DNF"))
    }

    func testServiceCommands() {
        XCTAssertTrue(ResultDetector.isServiceCommand("#e"))
        XCTAssertTrue(ResultDetector.isServiceCommand("#t17.45.00"))
        XCTAssertTrue(ResultDetector.isServiceCommand("#d19.09.28"))
        XCTAssertFalse(ResultDetector.isServiceCommand("#T"))
        XCTAssertFalse(ResultDetector.isServiceCommand("#c"))
    }

    func testStoreRecordsAndSkipsServiceReplies() {
        let store = ResultsStore(fileURL: url)
        let now = Date()
        XCTAssertNotNil(store.consider("00:12.345", athlete: 7, mode: "Classic", lastCommand: ("#T", now), now: now))
        XCTAssertNil(store.consider("3.92", athlete: 7, mode: "Classic", lastCommand: ("#e", now), now: now))
        // Через 5 с после #e число снова считается результатом.
        XCTAssertNotNil(store.consider("11.20", athlete: 8, mode: "Classic",
                                       lastCommand: ("#e", now), now: now.addingTimeInterval(5)))
        XCTAssertNil(store.consider("OK", athlete: 8, mode: "Classic", lastCommand: nil))
        XCTAssertEqual(store.items.count, 2)
        XCTAssertEqual(store.items.first?.text, "11.20")

        // Протокол сохраняется между запусками.
        let reloaded = ResultsStore(fileURL: url)
        XCTAssertEqual(reloaded.items, store.items)
    }

    /// Вкладка «Протокол»: удалить протокол дня или одну попытку — только эти записи, остальные на месте.
    func testDeleteByIDs() {
        let store = ResultsStore(fileURL: url)
        let now = Date()
        let a = store.consider("31.20", athlete: 3, mode: "Classic", lastCommand: nil, now: now)!
        let b = store.consider("32.40", athlete: 7, mode: "Classic", lastCommand: nil, now: now.addingTimeInterval(60))!
        store.consider("33.10", athlete: 9, mode: "Classic", lastCommand: nil, now: now.addingTimeInterval(120))
        store.delete(ids: [a.id, b.id])
        XCTAssertEqual(store.items.map(\.athlete), [9])
        store.delete(ids: [])
        XCTAssertEqual(ResultsStore(fileURL: url).items.count, 1)
        XCTAssertEqual(StatsView.resultsWord(1), "результат")
        XCTAssertEqual(StatsView.resultsWord(3), "результата")
        XCTAssertEqual(StatsView.resultsWord(11), "результатов")
        XCTAssertEqual(StatsView.resultsWord(22), "результата")
        XCTAssertEqual(StatsView.resultsWord(25), "результатов")
    }

    /// Удалённое не возвращается из журнала моста (аудит 09.12.2026): ни «Загрузить всю историю» по номеру записи,
    /// ни поздний «@logged» финиша, удалённого до подтверждения моста. Помнится и после перезапуска.
    func testDeletedNotReimportedFromBridgeLog() {
        let store = ResultsStore(fileURL: url)
        let now = Date()
        let logged = store.consider("31.20", athlete: 3, mode: "Classic", lastCommand: nil, now: now, bridgeSeq: 5)!
        let live = store.consider("32.40", athlete: 7, mode: "Classic", lastCommand: nil, now: now.addingTimeInterval(60))!
        let kept = store.consider("33.10", athlete: 9, mode: "Classic", lastCommand: nil, now: now.addingTimeInterval(120), bridgeSeq: 7)!
        store.delete(ids: [logged.id, live.id])
        XCTAssertTrue(store.wasDeleted(seq: 5, text: " 31.20", near: nil))
        XCTAssertFalse(store.wasDeleted(seq: 6, text: "31.20", near: nil))               // другая запись с тем же временем
        XCTAssertFalse(store.wasDeleted(seq: 7, text: kept.text, near: kept.date))       // не удалялся
        // Поздний «@logged 6» удалённого живого финиша — узнаётся по строке и моменту, номер записи запоминается.
        XCTAssertFalse(store.wasDeleted(seq: 6, text: "32.40", near: now.addingTimeInterval(60 + 600)))
        XCTAssertTrue(store.wasDeleted(seq: 6, text: "32.40", near: now.addingTimeInterval(62)))
        let reopened = ResultsStore(fileURL: url)
        XCTAssertTrue(reopened.wasDeleted(seq: 6, text: "32.40", near: nil))
        XCTAssertTrue(reopened.wasDeleted(seq: 5, text: "31.20", near: nil))
        XCTAssertEqual(reopened.items.map(\.athlete), [9])
    }

    /// «Удалить этот протокол» (проверяющий 09.12.2026): тренировку ни разу не начинали — только показанный день,
    /// а не вся история; начатая вчера и идущая сегодня — вся, с пояснением, с какого дня и за сколько дней.
    func testProtocolDeletionScope() {
        let suite = "pd-\(UUID().uuidString)"
        let ud = UserDefaults(suiteName: suite)!
        defer { ud.removePersistentDomain(forName: suite) }
        let store = ResultsStore(fileURL: url, defaults: ud)
        let cal = Calendar.current
        let today = cal.date(bySettingHour: 10, minute: 0, second: 0, of: Date())!
        let yesterday = today.addingTimeInterval(-86400), old = today.addingTimeInterval(-5 * 86400)
        let o = store.consider("40.00", athlete: 1, mode: "Classic", lastCommand: nil, now: old)!
        let shown = [store.consider("31.20", athlete: 3, mode: "Classic", lastCommand: nil, now: today)!]
        XCTAssertEqual(store.protocolDeletion(current: true, shown: shown, mode: nil).map(\.id), shown.map(\.id))
        // Корзина на экране гонки без начатой тренировки — только сегодняшние, не вся история.
        XCTAssertEqual(store.boardDeletion(mode: "Classic", now: today.addingTimeInterval(60)).map(\.id), shown.map(\.id))
        store.startNewTraining(deletePrevious: false, now: yesterday.addingTimeInterval(-60))
        let y = store.consider("32.40", athlete: 7, mode: "Classic", lastCommand: nil, now: yesterday)!
        let other = store.consider("29.10", athlete: 9, mode: "Slalom", lastCommand: nil, now: today)!
        let all = store.protocolDeletion(current: true, shown: shown, mode: "Classic")
        XCTAssertEqual(Set(all.map(\.id)), Set([shown[0].id, y.id]))      // без старой истории и без другого вида
        XCTAssertFalse(all.contains { $0.id == o.id || $0.id == other.id })
        XCTAssertEqual(store.protocolDeletion(current: false, shown: shown, mode: "Classic").count, 1)
        let note = store.trainingSpanNote(current: true, deletable: all, shown: shown)
        XCTAssertTrue(note.contains("2 дня"), note)
        XCTAssertEqual(store.trainingSpanNote(current: true, deletable: shown, shown: shown), "")
    }

    /// Удалённые не узнаются по случайному совпадению номера записи после очистки журнала (другая дата),
    /// а финиш пульта с тысячными узнаётся по сотым журнала. Очистка роликов не трогает чужие файлы.
    func testDeletedMatchingDateAndPultPrecision() {
        let store = ResultsStore(fileURL: url)
        let now = Date()
        let a = store.consider("31.20", athlete: 3, mode: "Classic", lastCommand: nil, now: now, bridgeSeq: 5)!
        let p = store.consider("28.482", athlete: 4, mode: "Classic", lastCommand: nil, now: now.addingTimeInterval(30))!
        store.delete(ids: [a.id, p.id])
        XCTAssertTrue(store.wasDeleted(seq: 5, text: "31.20", near: now.addingTimeInterval(5)))
        XCTAssertFalse(store.wasDeleted(seq: 5, text: "31.20", near: now.addingTimeInterval(3 * 86400)))   // журнал очищен, номера заново
        XCTAssertTrue(store.wasDeleted(seq: 9, text: "Fin: 00-00-28-48", near: now.addingTimeInterval(31)))
        // Та же запись потом из «Загрузить всю историю с моста» — узнаётся по номеру и строке журнала.
        XCTAssertTrue(store.wasDeleted(seq: 9, text: "Fin: 00-00-28-48", near: nil))
        XCTAssertFalse(store.wasDeleted(seq: 9, text: "Fin: 00-00-28-49", near: nil))
        let dir = FinishVideoRecorder.directory
        let foreign = dir.appendingPathComponent("не-видео-\(UUID().uuidString).txt")
        try? "x".write(to: foreign, atomically: true, encoding: .utf8)
        defer { try? FileManager.default.removeItem(at: foreign) }
        store.pruneVideos()
        XCTAssertTrue(FileManager.default.fileExists(atPath: foreign.path))
    }

    func testCSV() {
        let store = ResultsStore(fileURL: url)
        store.consider("00:12.345", athlete: 7, mode: "Classic · hand", lastCommand: nil)
        store.consider("1;23.45", athlete: nil, mode: "Turn", lastCommand: nil)
        let csv = store.csv()
        XCTAssertTrue(csv.hasPrefix("\u{FEFF}№;Спортсмен;Имя;Группа;Результат;Секунды;Получено;Режим;Дорожка;Отсечки;Причина DSQ;Строка датчика;Правки\r\n"))
        let rows = csv.components(separatedBy: "\r\n")
        XCTAssertTrue(rows[1].hasPrefix("1;007;;;12.34;12,34;"))             // время как на экране и число для Excel
        XCTAssertTrue(rows[1].hasSuffix(";Classic · hand;;;;00:12.345;"))     // дорожка, отсечки, причина DSQ пустые; в конце — строка датчика
        XCTAssertTrue(rows[2].hasPrefix("2;;;;23.45;23,45;"))
        XCTAssertTrue(rows[2].hasSuffix(";\"1;23.45\";"))
    }
}

final class TimeParserTests: XCTestCase {
    func testParse() {
        XCTAssertEqual(TimeParser.seconds(from: "00:12.345")!, 12.345, accuracy: 1e-9)
        XCTAssertEqual(TimeParser.seconds(from: "1:02,50")!, 62.5, accuracy: 1e-9)
        XCTAssertEqual(TimeParser.seconds(from: "11.23")!, 11.23, accuracy: 1e-9)
        XCTAssertEqual(TimeParser.seconds(from: "1:00:03.4")!, 3603.4, accuracy: 1e-9)
        XCTAssertEqual(TimeParser.seconds(from: "[демо] Результат: 00:05.123")!, 5.123, accuracy: 1e-9)
        XCTAssertNil(TimeParser.seconds(from: "DNF"))
    }

    func testFormat() {
        XCTAssertEqual(TimeParser.precise(12.345), "12.345")
        XCTAssertEqual(TimeParser.precise(62.5), "1:02.500")
        // На экране и в протоколах — сотые, тысячные отбрасываются без округления.
        XCTAssertEqual(TimeParser.format(12.345), "12.34")
        XCTAssertEqual(TimeParser.format(31.48), "31.48")
        XCTAssertEqual(TimeParser.format(62.5), "1:02.50")
        XCTAssertEqual(TimeParser.formatGap(0.231), "+0.23")           // отставание — тоже в сотых
        XCTAssertEqual(TimeParser.formatGap(0), "—")
        XCTAssertEqual(TimeParser.speed(distance: 30, seconds: 3.6)!, 30, accuracy: 1e-9)
    }

    func testStatsBestWorstGap() {
        let a = RaceResult(date: Date(), athlete: 1, mode: "m", text: "12.500")
        let b = RaceResult(date: Date(), athlete: 2, mode: "m", text: "11.900")
        let c = RaceResult(date: Date(), athlete: 3, mode: "m", text: "DNF")
        let stats = ResultStats([a, b, c])
        XCTAssertTrue(stats.isBest(b))
        XCTAssertTrue(stats.isWorst(a))
        XCTAssertFalse(stats.isWorst(c))
        XCTAssertEqual(stats.gap(a)!, 0.6, accuracy: 1e-9)
        XCTAssertEqual(ResultOrder.ranking.apply([a, c, b]).map(\.athlete), [2, 1, 3])
    }
}

final class RaceSessionTests: XCTestCase {
    func testFirstStartedFinishesFirst() {
        let defaults = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let s = RaceSession(defaults: defaults)
        XCTAssertEqual(s.nextBib, 1)
        s.started(17)
        s.started(18)
        XCTAssertEqual(s.nextBib, 19)
        XCTAssertEqual(s.nextFinisher, 17)
        s.finished()
        XCTAssertEqual(s.nextFinisher, 18)
        s.remove(18)
        XCTAssertNil(s.nextFinisher)
        s.finished() // пустая трасса — ничего не ломается
        XCTAssertTrue(s.onCourse.isEmpty)
    }

    /// Прогон 26–27.11: «Start 17» не дошёл вживую, пришёл из журнала моста — финиш 17-го не уходит 18-му.
    func testLateJournalStartTurn() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        s.variant = .turn
        let t0 = Date()
        s.started(17, at: t0)
        s.started(18, at: t0.addingTimeInterval(55))
        s.started(18, at: t0.addingTimeInterval(55), crossed: true)   // живой «Start 18»
        s.lateSensorStart(number: 17, at: t0.addingTimeInterval(0.4))
        XCTAssertEqual(s.onCourse.map(\.bib), [17, 18])
        XCTAssertEqual(s.nextBib, 19)
        let m = s.finisherMatch(runTime: 63.2, at: t0.addingTimeInterval(63.6))
        XCTAssertEqual(m.bib, 17); XCTAssertTrue(m.byTime)
        // Старт номера, которого нет на трассе, ничего не добавляет.
        s.lateSensorStart(number: 40, at: t0)
        XCTAssertEqual(s.onCourse.map(\.bib), [17, 18])
    }

    /// Живая «Start» в последовательном старте не переставляет очередь и не затирает номер в блоке.
    /// Строка более позднего старта пришла первой — финиш без совпадения по времени всё равно первому, кто ушёл.
    func testLiveTurnStartStaysInPlace() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        s.variant = .turn
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        s.started(17, at: t0)
        s.started(18, at: t0.addingTimeInterval(55))
        s.nextBib = 25
        s.liveTurnStart(18, at: t0.addingTimeInterval(56))
        s.liveTurnStart(17, at: t0.addingTimeInterval(1))
        XCTAssertEqual(s.onCourse.map(\.bib), [17, 18])
        XCTAssertEqual(s.onCourse[0].crossedAt, t0.addingTimeInterval(1))
        XCTAssertEqual(s.onCourse[1].crossedAt, t0.addingTimeInterval(56))
        XCTAssertEqual(s.nextBib, 25)
        XCTAssertEqual(s.lastStartAt, t0.addingTimeInterval(56))
        XCTAssertEqual(s.finisher(runTime: nil, at: t0.addingTimeInterval(80)), 17)
        s.liveTurnStart(40, at: t0.addingTimeInterval(90))
        XCTAssertEqual(s.onCourse.map(\.bib), [17, 18])
        XCTAssertEqual(s.nextBib, 25)
    }

    func testLateJournalStartMarksArmedBeforeIt() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        s.variant = .ski
        let t0 = Date()
        s.started(5, at: t0)
        s.started(6, at: t0.addingTimeInterval(20))    // следующего взвели, пока строка старта 5-го шла через журнал
        s.lateSensorStart(number: 3, at: t0.addingTimeInterval(1))
        XCTAssertNotNil(s.onCourse.first { $0.bib == 5 }?.crossedAt)
        XCTAssertNil(s.onCourse.first { $0.bib == 6 }?.crossedAt)
        XCTAssertEqual(s.finisherMatch(runTime: 30, at: t0.addingTimeInterval(31)).bib, 5)
    }

    func testStartLineCountedOnce() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        let line = "Start 17: 26/11/26  23-57-57"
        XCTAssertTrue(s.takeStartLine(line))
        XCTAssertFalse(s.takeStartLine(line + " "))
        XCTAssertTrue(s.takeStartLine("Start 18: 26/11/26  23-58-52"))
        XCTAssertTrue(s.takeStartLine(line, now: Date().addingTimeInterval(1000)))   // через 15 мин — снова
    }

    func testCourseSurvivesRestart() {
        let defaults = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let s = RaceSession(defaults: defaults)
        s.started(7)
        s.started(8, crossed: true)
        let again = RaceSession(defaults: defaults)
        XCTAssertEqual(again.onCourse.map(\.bib), [7, 8])
        XCTAssertNil(again.onCourse[0].crossedAt)
        XCTAssertNotNil(again.onCourse[1].crossedAt)
    }

    func testBridgeBatteryParse() {
        XCTAssertEqual(BridgeMessage.parse("@bat 3950mV charging"), .battery(BridgeBattery(millivolts: 3950, charging: true)))
        XCTAssertEqual(BridgeMessage.parse("@bat 3600mV"), .battery(BridgeBattery(millivolts: 3600, charging: false)))
        XCTAssertEqual(BridgeMessage.parse("@bat none"), .battery(nil))
        XCTAssertEqual(BridgeBattery(millivolts: 4200, charging: false).percent, 100)
        XCTAssertEqual(BridgeBattery(millivolts: 3200, charging: false).percent, 0)
        XCTAssertTrue(BridgeBattery(millivolts: 3500, charging: false).isLow)
        XCTAssertFalse(BridgeBattery(millivolts: 3500, charging: true).isLow)
    }

    func testParallelLanes() {
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let h = ParallelHeat(defaults: d)
        XCTAssertEqual(h.lanes.map(\.id), [1, 2])
        h.setBib(12, lane: 1); h.setBib(15, lane: 2)
        XCTAssertNil(ParallelHeat.sensorNumber(in: "Fin:  00-00-31-48"))
        XCTAssertEqual(ParallelHeat.sensorNumber(in: "Fin3: 00-00-31-48"), 3)
        XCTAssertEqual(h.laneFor(line: "Fin3: 00-00-31-48"), 2)      // датчик № 3 → дорожка 2
        XCTAssertEqual(h.laneFor(line: "Fin:  00-00-31-48"), 1)      // без номера — первая свободная
        let r = RaceResult(date: Date(), athlete: 12, mode: "x", text: "Fin: 00-00-31-48")
        h.record(r, lane: 1)
        XCTAssertEqual(h.laneFor(line: "Fin: 00-00-32-10"), 2)
        h.nextHeat()
        XCTAssertEqual(h.lanes.map(\.bib), [14, 17])
        XCTAssertNil(h.lanes[0].seconds)
        XCTAssertEqual(h.name(2), "Дорожка 2")
        h.laneCount = 6
        h.style = .color                       // цветами — не больше 4 дорожек
        XCTAssertEqual(h.laneCount, 4)
        XCTAssertEqual(h.lanes.count, 4)
        XCTAssertEqual(h.name(1), "Красная")
        XCTAssertEqual(h.name(4), "Зелёная")
        h.setColor(3, lane: 1)                 // дорожке 1 вручную — зелёный: дорожка 4 забирает красный
        XCTAssertEqual(h.name(1), "Зелёная")
        XCTAssertEqual(h.name(4), "Красная")
        XCTAssertEqual(h.name(2), "Синяя")
        // Убрали дорожку и вернули: цвета не повторяются.
        h.laneCount = 3
        h.laneCount = 4
        let names = (1...4).map { h.name($0) }
        XCTAssertEqual(Set(names).count, 4)
        XCTAssertEqual(h.name(1), "Зелёная")
        // Смена номера дорожки с результатом возвращает id результата для протокола.
        let r2 = RaceResult(date: Date(), athlete: 17, mode: "x", text: "Fin: 00-00-30-00")
        h.record(r2, lane: 2)
        XCTAssertEqual(h.setBib(21, lane: 2), r2.id)
        XCTAssertNil(h.setBib(22, lane: 3))
    }

    /// Финиш пульта садится на дорожку своего номера. Строка датчика с тем же временем потом отбрасывается,
    /// а следующий финиш без номера датчика берёт уже следующую свободную дорожку.
    func testPultFinishFillsWaitingLane() {
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let h = ParallelHeat(defaults: d)
        h.setBib(12, lane: 1); h.setBib(15, lane: 2)
        let store = ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json"),
                                 defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        let now = Date()
        let saved = store.addFromPult("31.48", athlete: 12, mode: RaceVariant.parallel.title, now: now)!
        let lane = h.waitingLane(bib: 12)
        XCTAssertEqual(lane, 1)
        h.record(saved, lane: lane!)
        store.setLane(lane, name: h.name(lane!), for: saved.id)
        XCTAssertEqual(h.lanes[0].resultID, saved.id)
        XCTAssertEqual(h.lanes[0].seconds ?? 0, 31.48, accuracy: 0.001)
        XCTAssertNil(h.waitingLane(bib: 12))
        XCTAssertNil(store.consider("Fin: 00-00-31-48", athlete: 12, mode: RaceVariant.parallel.title, lastCommand: nil, now: now))
        XCTAssertEqual(h.laneFor(line: "Fin: 00-00-32-10"), 2)
        XCTAssertEqual(store.items.first?.lane, 1)
        XCTAssertEqual(store.items.first?.laneName, "Дорожка 1")
    }

    func testFinishWithSensorNumber() {
        func secs(_ line: String) -> Double? {
            if case .finish(let s) = SensorReply.parse(line) { return s }
            return nil
        }
        XCTAssertEqual(secs("Fin: 00-00-31-48") ?? 0, 31.48, accuracy: 0.001)
        XCTAssertEqual(secs("Fin2: 00-00-31-48") ?? 0, 31.48, accuracy: 0.001)
        XCTAssertEqual(secs("Fin2:00-01-02-50") ?? 0, 62.5, accuracy: 0.001)
        XCTAssertEqual(secs("Fin 00-00-31-48") ?? 0, 31.48, accuracy: 0.001)
    }

    func testPultFirmwareVersionEvent() {
        XCTAssertEqual(PultEvent.parse("V 2.1 06.12.2026"), .version("2.1 06.12.2026"))
        var st = PultState()
        XCTAssertEqual(st.apply(.version("2.1 06.12.2026")), "прошивка пульта 2.1 06.12.2026")
        XCTAssertEqual(st.firmware, "2.1 06.12.2026")
        XCTAssertEqual(PultEvent.parse("V"), .other("V"))
    }

    func testPultCourseResetEvent() {
        XCTAssertEqual(PultEvent.parse("C"), .courseReset)
        var st = PultState()
        _ = st.apply(.started(bib: 3, early: false))
        _ = st.apply(.courseReset)
        XCTAssertTrue(st.onCourse.isEmpty)
    }
}

final class TrainingStatsTests: XCTestCase {
    func testAthleteAggregates() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        func r(_ a: Int?, _ text: String, _ dt: Double) -> RaceResult {
            RaceResult(date: t0.addingTimeInterval(dt), athlete: a, mode: "Лыжи / сноуборд", text: text)
        }
        let items = [r(7, "12.000", 0), r(8, "11.500", 1), r(7, "11.000", 2), r(9, "DNF", 3), r(7, "11.600", 4)]
        let s = TrainingStats(items.reversed())
        XCTAssertEqual(s.attempts, 5)
        XCTAssertEqual(s.dnfCount, 1)
        XCTAssertEqual(s.athleteCount, 3)
        XCTAssertEqual(s.bestResult?.athlete, 7)
        XCTAssertEqual(s.athletes.map(\.athlete), [7, 8, 9])   // по лучшему, DNF в конце
        let a7 = s.athletes[0]
        XCTAssertEqual(a7.times, [12.0, 11.0, 11.6])           // в порядке попыток
        XCTAssertEqual(a7.average!, 11.533333, accuracy: 1e-5)
        XCTAssertEqual(a7.trend!, -0.4, accuracy: 1e-9)        // стал быстрее
        XCTAssertEqual(s.median!, 11.55, accuracy: 1e-9)
        XCTAssertEqual(s.athletes[2].dnf, 1)
        XCTAssertTrue(s.csv(title: "t").contains("007;;3;0;11.00;11.53;12.00;"))   // в таблице — сотые
    }
}

final class DemoTests: XCTestCase {
    func testDemoTimeStringIsParsedBack() {
        // Демо отвечает в формате настоящего датчика: «Fin: чч-мм-сс-hh» (сотые доли).
        XCTAssertEqual(BLEManager.demoTimeString(31.482), "Fin: 00-00-31-48")
        XCTAssertEqual(BLEManager.demoTimeString(75.2), "Fin: 00-01-15-20")
        XCTAssertEqual(TimeParser.seconds(from: BLEManager.demoTimeString(31.482))!, 31.48, accuracy: 1e-9)
    }
}

/// Ответы настоящего датчика ФОТО-ФИНИШ.РФ (прошивка 3.3), снятые 12.11 через мост.
final class SensorReplyTests: XCTestCase {
    func testConfigFromRealSensor() {
        let line = "z: !=0001_i=2-2_ver=3.3_b=1_Vbat=3.77_n=0_p=7_o=10_h=2_f=0_a=a_w=10,200,10_y=0_j=1_g=10,5,0_S=7_B=6_s=0,0,0"
        guard case .config(let c) = SensorReply.parse(line) else { return XCTFail("не распознано") }
        XCTAssertEqual(c.group, "0001")
        XCTAssertEqual(c.number, 2); XCTAssertEqual(c.total, 2)
        XCTAssertEqual(c.roleTitle, "ФИНИШ")
        XCTAssertFalse(c.isStart)
        XCTAssertEqual(c.board, 1)
        XCTAssertEqual(c.battery!, 3.77, accuracy: 1e-9)
        XCTAssertEqual(c.version, "3.3")
        XCTAssertEqual(c.mode, 0)
        XCTAssertEqual(c.isAuto, true)
        XCTAssertEqual(c.external, 10)
        XCTAssertEqual(c.displayTime, 7)
        XCTAssertEqual(c.contacts, 1)
        XCTAssertEqual(Cmd.contacts(normallyOpen: true), "#j1")
        XCTAssertEqual(Cmd.contacts(normallyOpen: false), "#j0")
    }

    func testShortReplies() {
        XCTAssertEqual(SensorReply.parse("Vbat= 3.77"), .battery(3.77))
        XCTAssertEqual(SensorReply.parse("ver=3.3"), .version("3.3"))
        XCTAssertEqual(SensorReply.parse("i=2-2"), .id(number: 2, total: 2))
        XCTAssertEqual(SensorReply.parse("i=2-B"), .id(number: 2, total: 11))
        XCTAssertEqual(SensorReply.parse("Ok"), .ok)
        XCTAssertEqual(SensorReply.parse("Invalid action"), .invalidAction)
        XCTAssertEqual(SensorReply.parse("Err2"), .err2)
        // Тест радиоканала — как прислал настоящий датчик
        XCTAssertEqual(SensorReply.parse("Rssi:-88 Snr:9.00(2)"), .radio(device: 2, rssi: -88, snr: 9))
        XCTAssertEqual(SensorReply.parse("(1)Rssi:-89 Snr:9.00"), .radio(device: 1, rssi: -89, snr: 9))
        XCTAssertFalse(ResultDetector.looksLikeTime("Rssi:-88 Snr:9.00(2)"))
        XCTAssertTrue(BLEManager.explain("", reply: .radio(device: 2, rssi: -88, snr: 9), command: "#r").contains("хороший"))
    }

    func testStartFinishAndSplit() {
        XCTAssertEqual(SensorReply.parse("Start 3: 26/11/12  22-40-01"), .start(number: 3))
        if case .finish(let s) = SensorReply.parse("Fin:  00-00-31-48") { XCTAssertEqual(s, 31.48, accuracy: 1e-9) } else { XCTFail() }
        if case .finish(let s) = SensorReply.parse("Fin: 00-01-05-51") { XCTAssertEqual(s, 65.51, accuracy: 1e-9) } else { XCTFail() }
        if case .split(let i, let s) = SensorReply.parse("t1:00:01:05:51") {
            XCTAssertEqual(i, 1); XCTAssertEqual(s, 65.51, accuracy: 1e-9)
        } else { XCTFail() }
    }

    /// Прошивка моста с ролью оператора: служебные строки разбираются как «@ok …».
    func testBridgeOperatorLines() {
        XCTAssertEqual(BridgeMessage.parse("@ok operator"), .ok("operator"))
        XCTAssertEqual(BridgeMessage.parse("@ok observer"), .ok("observer"))
        XCTAssertEqual(BridgeMessage.parse("@ok phones 2 authed 2"), .ok("phones 2 authed 2"))
        if case .state(let st) = BridgeMessage.parse("@state searching 00:21:13:01:84:65") {
            XCTAssertFalse(st.isConnected)
        } else { XCTFail("@state searching — мост ищет датчик") }
    }

    /// Проверка радио: оценка по уровням и распознавание строк теста (журнал моста 19.11.2026).
    func testRadioCheckVerdict() {
        XCTAssertEqual(BLEManager.radioVerdict([], lines: 0).level, .none)
        XCTAssertTrue(BLEManager.radioVerdict([], lines: 0).text.contains("не ответил"))
        XCTAssertTrue(BLEManager.radioVerdict([], lines: 3).text.contains("Нет связи"))
        // −123 дБм: пакеты доходят, но на пределе — это не «нет связи»
        XCTAssertEqual(BLEManager.radioVerdict([-123, -124], lines: 2).level, .weak)
        XCTAssertTrue(BLEManager.radioVerdict([-123], lines: 1).text.contains("на пределе"))
        XCTAssertEqual(BLEManager.radioVerdict([-101, -99], lines: 2).level, .weak)
        XCTAssertEqual(BLEManager.radioVerdict([-88, -120], lines: 2).level, .good)
        XCTAssertTrue(BLEManager.radioVerdict([-60], lines: 1).text.contains("отличная"))
        XCTAssertTrue(BLEManager.isRadioTestLine("Rssi:-124 Snr:0.75(2)"))
        XCTAssertTrue(BLEManager.isRadioTestLine("(1)Rssi:NO"))
        XCTAssertTrue(BLEManager.isRadioTestLine("(2)NO SIGNAL"))
        XCTAssertFalse(BLEManager.isRadioTestLine("Res: 00:00:10:43"))
        XCTAssertFalse(BLEManager.isRadioTestLine("No response from 2/2"))
    }

    /// Строки настоящего датчика (прошивка 3.3), снятые из журнала моста 18.11.2026.
    func testRealSensorLines() {
        if case .finish(let s) = SensorReply.parse("Res: 00:00:10:43") { XCTAssertEqual(s, 10.43, accuracy: 1e-9) } else { XCTFail("Res — итог") }
        if case .finish(let s) = SensorReply.parse("Res: 00:01:05:51") { XCTAssertEqual(s, 65.51, accuracy: 1e-9) } else { XCTFail() }
        if case .split(let i, let s) = SensorReply.parse("Int 1: 00:00:10:43") {
            XCTAssertEqual(i, 1); XCTAssertEqual(s, 10.43, accuracy: 1e-9)
        } else { XCTFail("Int — отсечка, а не результат") }
        if case .start(let n) = SensorReply.parse("Start 23: 26/11/18  07-42-11") { XCTAssertEqual(n, 23) } else { XCTFail() }
        // Отсечка и служебные строки в протокол не попадают, итог — попадает, и сотые не теряются.
        XCTAssertFalse(ResultDetector.looksLikeTime("Int 1: 00:00:10:43"))
        XCTAssertFalse(ResultDetector.looksLikeTime("Start 23: 26/11/18  07-42-11"))
        XCTAssertFalse(ResultDetector.looksLikeTime("No response from 2/2"))
        XCTAssertTrue(ResultDetector.looksLikeTime("Res: 00:00:10:43"))
        XCTAssertEqual(TimeParser.seconds(from: "Res: 00:00:10:43")!, 10.43, accuracy: 1e-9)
    }

    /// Финиш одного не должен снимать с трассы второго: «Int 1» и «Res» — одно событие, а не два результата.
    func testFinishTakesOneAthleteOffCourse() {
        let session = RaceSession(defaults: UserDefaults(suiteName: "t-\(UUID().uuidString)")!)
        let t0 = Date()
        session.started(23, at: t0); session.sensorStarted(at: t0)
        session.started(24, at: t0.addingTimeInterval(10)); session.sensorStarted(at: t0.addingTimeInterval(10))
        var finished: [Int] = []
        for line in ["Int 1: 00:00:20:43", "Res: 00:00:20:43"] where ResultDetector.looksLikeTime(line) {
            if let bib = session.finisher(runTime: TimeParser.seconds(from: line), at: t0.addingTimeInterval(20.5)) {
                session.finished(bib); finished.append(bib)
            }
        }
        XCTAssertEqual(finished, [23])
        XCTAssertEqual(session.onCourse.map(\.bib), [24])
    }

    func testOnlyFinishIsAResult() {
        XCTAssertTrue(ResultDetector.looksLikeTime("Fin:  00-00-31-48"))
        XCTAssertEqual(TimeParser.seconds(from: "Fin:  00-00-31-48")!, 31.48, accuracy: 1e-9)
        for notResult in ["Start 1: 26/11/12  22-40-01", "Vbat= 3.77", "ver=3.3", "Ok", "Invalid action",
                          "z: !=0001_i=2-2_ver=3.3_b=1_Vbat=3.77", "i=2-2"] {
            XCTAssertFalse(ResultDetector.looksLikeTime(notResult), notResult)
        }
    }

    func testExplainInvalidAction() {
        let text = BLEManager.explain("Invalid action", reply: .invalidAction, command: "#f00")
        XCTAssertTrue(text.contains("стартовый"), text)
        XCTAssertTrue(BLEManager.explain("Vbat= 3.77", reply: .battery(3.77), command: "#e").contains("3.77"))
    }

    func testSensorStartMarksLastArmedStarter() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        // Обычный ход: взвели — стартовал, взвели — стартовал.
        s.started(5); s.sensorStarted()
        s.started(6); s.sensorStarted()
        XCTAssertNotNil(s.onCourse[0].crossedAt)
        XCTAssertNotNil(s.onCourse[1].crossedAt)
        XCTAssertEqual(s.nextFinisher, 5)
        XCTAssertTrue(s.notStarted.isEmpty)
    }

    func testFinishGoesToConfirmedStarterNotToOneWhoStayed() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        // № 5 взвели, но он не ушёл; судья нажал «СТАРТ» № 6, датчик сообщил старт.
        s.started(5); s.started(6)
        s.sensorStarted()
        XCTAssertNil(s.onCourse[0].crossedAt)
        XCTAssertNotNil(s.onCourse[1].crossedAt)
        XCTAssertEqual(s.nextFinisher, 6)
        XCTAssertEqual(s.notStarted, [5])
        s.finished(6)
        XCTAssertEqual(s.onCourse.map(\.bib), [5])
        // Датчик старты не сообщает вовсе — финиш первому отправленному.
        let t = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        t.started(1); t.started(2)
        XCTAssertEqual(t.nextFinisher, 1)
        XCTAssertTrue(t.notStarted.isEmpty)
    }

    /// Ночь 28.11: первый круг № 23 пришёл из журнала уже после второго — он находит № 23 по отметке старта,
    /// а не уходит № 22, а последняя отметка № 23 не откатывается назад.
    func testShortTrackLapFromJournalAfterNextLap() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        s.variant = .shortTrack
        let t0 = Date()
        s.started(22, at: t0, crossed: true); s.lapFinished(22, at: t0.addingTimeInterval(30.4))
        s.started(23, at: t0.addingTimeInterval(54.9), crossed: true)        // старт 23-го
        // второй круг 23-го (5,11) пришёл вживую первым
        let live = s.finisherMatch(runTime: 5.11, at: t0.addingTimeInterval(66.0))
        XCTAssertEqual(live.bib, 23)
        s.lapFinished(23, at: t0.addingTimeInterval(66.0))
        // первый круг (5,98, закончен в 60,8) — из журнала
        let late = s.finisherMatch(runTime: 5.98, at: t0.addingTimeInterval(60.8))
        XCTAssertEqual(late.bib, 23); XCTAssertTrue(late.byTime)
        s.lapFinished(23, at: t0.addingTimeInterval(60.8))
        XCTAssertEqual(s.onCourse.first { $0.bib == 23 }?.crossedAt, t0.addingTimeInterval(66.0))
        // третий круг 23-го считается от 66,0
        XCTAssertEqual(s.finisherMatch(runTime: 4.2, at: t0.addingTimeInterval(70.2)).bib, 23)
    }

    /// Прогон 28.11: второй круг № 24 не дошёл вживую, третий пришёл раньше него — круг не уходит № 21,
    /// который закончил давно и всё ещё числится на трассе.
    func testShortTrackLapWithMissingPreviousLap() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        s.variant = .shortTrack
        let t0 = Date()
        s.started(21, at: t0, crossed: true); s.lapFinished(21, at: t0.addingTimeInterval(20))
        s.started(24, at: t0.addingTimeInterval(100), crossed: true)
        s.lapFinished(24, at: t0.addingTimeInterval(110.16))          // первый круг
        // второй круг (6,94) пропал; третий 10,76 пришёл в 127,86
        let m = s.finisherMatch(runTime: 10.76, at: t0.addingTimeInterval(127.86))
        XCTAssertEqual(m.bib, 24); XCTAssertTrue(m.guessed); XCTAssertFalse(m.byTime)
        // Пропавший круг пришёл из журнала — по времени он находит № 24.
        XCTAssertEqual(s.finisherMatch(runTime: 6.94, at: t0.addingTimeInterval(117.1)).bib, 24)
    }

    /// Прогон 27.11: № 23 взвели, датчик старт не принял, взвели № 24 — он и поехал. Когда № 24 сняли
    /// с трассы, следующий финиш не должен молча уйти № 23.
    func testPassedOverStarterGetsNoStrayFinish() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        s.variant = .shortTrack
        s.started(23); s.started(24)
        s.sensorStarted()
        XCTAssertEqual(s.onCourse.first { $0.bib == 23 }?.passedOver, true)
        XCTAssertEqual(s.notStarted, [23])
        s.finished(24)
        XCTAssertEqual(s.onCourse.map(\.bib), [23])     // в списке остаётся — судья видит «ждёт старта»
        XCTAssertNil(s.nextFinisher)
        XCTAssertNil(s.finisherMatch(runTime: 10, at: Date()).bib)
        // Судья снова нажал «СТАРТ» № 23 — он снова в очереди.
        s.started(23)
        XCTAssertEqual(s.nextFinisher, 23)
        // Поздний старт из журнала тоже отмечает пропущенных раньше.
        let t = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        let t0 = Date()
        t.started(7, at: t0); t.started(8, at: t0.addingTimeInterval(5))
        t.lateSensorStart(number: nil, at: t0.addingTimeInterval(6))
        XCTAssertEqual(t.onCourse.first { $0.bib == 7 }?.passedOver, true)
        // Последовательный старт: несколько стартов сразу — раньше взведённых не отмечаем.
        let u = RaceSession(defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        u.variant = .turn
        u.started(1); u.started(2); u.sensorStarted()
        XCTAssertNil(u.onCourse.first { $0.bib == 1 }?.passedOver)
    }

    func testBridgeRecordMatchesLiveResult() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        let now = Date()
        let live = store.consider("Fin: 00-00-31-48", athlete: 7, mode: "Лыжи", lastCommand: nil, now: now)!
        // Та же запись из журнала (без привязки номера) находится, другое время — нет.
        XCTAssertEqual(store.liveMatch("Fin: 00-00-31-48", near: now.addingTimeInterval(1)), live.id)
        XCTAssertNil(store.liveMatch("Fin: 00-00-31-49", near: now))
        XCTAssertNil(store.liveMatch("Fin: 00-00-31-48", near: now.addingTimeInterval(600)))
        store.tagBridgeSeq(12, for: live.id)
        XCTAssertNil(store.liveMatch("Fin: 00-00-31-48", near: now))   // уже привязан
        XCTAssertTrue(store.hasBridgeSeq(12, text: "Fin: 00-00-31-48"))
    }

    func testPultFinishOnlyWhenSensorLineMissing() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        store.consider("Fin: 00-00-31-48", athlete: 7, mode: "Лыжи", lastCommand: nil)
        XCTAssertNil(store.addFromPult("31.48", athlete: 7, mode: "Лыжи"))       // датчик уже прислал
        let r = store.addFromPult("00:29.10", athlete: 8, mode: "Лыжи")          // строка датчика потерялась
        XCTAssertEqual(r?.athlete, 8)
        XCTAssertEqual(r?.fromPult, true)
        XCTAssertEqual(r?.seconds ?? 0, 29.1, accuracy: 1e-9)
        XCTAssertEqual(store.items.count, 2)
    }

    func testSplitsAttachedAndShown() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        XCTAssertEqual(SensorReply.parse("t1:00:00:12:34"), .split(index: 1, seconds: 12.34))
        let r = store.consider("Fin: 00-00-31-48", athlete: 7, mode: "По времени", lastCommand: nil)!
        store.setSplits([12.34, 25.1], for: r.id)
        XCTAssertEqual(store.items.first?.splitsText, "t1 12.34 · t2 25.10")   // отсечки — в сотых, как на экране
        XCTAssertTrue(store.csv().contains(";t1 12.34 · t2 25.10"))
        XCTAssertEqual(ResultsStore(fileURL: url).items.first?.splits, [12.34, 25.1])
    }

    func testResultsWithoutBibAreNotRanked() {
        let t0 = Date()
        let items = [RaceResult(date: t0, athlete: nil, mode: "Лыжи", text: "20.00"),
                     RaceResult(date: t0.addingTimeInterval(60), athlete: 3, mode: "Лыжи", text: "30.00"),
                     RaceResult(date: t0.addingTimeInterval(120), athlete: 4, mode: "Лыжи", text: "31.00")]
        let s = TrainingStats(items)
        XCTAssertEqual(s.athletes.map(\.athlete), [3, 4, nil])
        XCTAssertFalse(TrainingStats.isRanked(s.athletes[2]))
        let table = ProtocolTable(s, bySum: false)
        let rows = table.groups.flatMap(\.rows)
        XCTAssertEqual(rows.first { $0.bib == 3 }?.place, 1)
        XCTAssertNil(rows.first { $0.bib == nil }?.place)
        XCTAssertNil(rows.first { $0.bib == nil }?.gap)
    }

    func testCompetitionReverseOrderAndRuns() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        let c = Competition(name: "Кубок", attempts: 2, reverseTop: 2, startList: [1, 2, 3, 4])
        store.competitionTag = { c.id }
        let t0 = Date()
        // Попытка 1: 4 — лучший, 2 — второй, 1 — третий, 3 сошёл.
        for (i, (bib, text)) in [(1, "30.00"), (2, "29.00"), (3, "DNF"), (4, "28.00")].enumerated() {
            if text == "DNF" { store.addManual(text, athlete: bib, mode: "m", now: t0.addingTimeInterval(Double(i))) }
            else { store.consider(text, athlete: bib, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(Double(i))) }
        }
        let mine = store.items.filter { $0.competition == c.id }
        XCTAssertEqual(mine.count, 4)
        XCTAssertTrue(mine.allSatisfy { $0.run == 1 })
        XCTAssertEqual(CompetitionRules.order(c, results: mine, run: 1), [1, 2, 3, 4])
        // Попытка 2: первые двое (4, 2) — в обратном порядке, затем 1; сошедший № 3 не стартует.
        XCTAssertEqual(CompetitionRules.order(c, results: mine, run: 2), [2, 4, 1])
        // Если в настройках выбрано «сошедшие стартуют» — № 3 последним.
        var c2 = c
        c2.dnfContinue = true
        XCTAssertEqual(CompetitionRules.order(c2, results: mine, run: 2), [2, 4, 1, 3])
        // Вторая запись того же спортсмена — попытка 2; DNS попыткой не считается.
        store.consider("31.00", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(10))
        XCTAssertEqual(store.items.first { $0.athlete == 2 && $0.text == "31.00" }?.run, 2)
        store.addManual("DNS", athlete: 1, mode: "m", now: t0.addingTimeInterval(11))
        let all = store.items.filter { $0.competition == c.id }
        XCTAssertEqual(CompetitionRules.usedAttempts(all, bib: 1), 1)
        XCTAssertEqual(CompetitionRules.usedAttempts(all, bib: 2), 2)
        // Сумма двух попыток — места в протоколе.
        let stats = TrainingStats(all)
        XCTAssertEqual(stats.athletes.first { $0.athlete == 2 }?.twoRunSum ?? 0, 60, accuracy: 1e-9)
        XCTAssertEqual(stats.attempts, 5)   // DNS не попытка
    }

    func testDSQCountsAsAttemptWithoutTime() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        let r = store.consider("30.00", athlete: 5, mode: "m", lastCommand: nil)!
        store.toggleDSQ(r.id)
        XCTAssertEqual(store.items.first?.text, "DSQ")
        let s = TrainingStats(store.items)
        XCTAssertEqual(s.athletes.first?.attempts, 1)
        XCTAssertNil(s.athletes.first?.best)
        store.toggleDSQ(r.id)
        XCTAssertEqual(store.items.first?.text, "30.00")
    }

    func testBracketOrderFollowsFIS() {
        XCTAssertEqual(Bracket.order(8), [1, 8, 4, 5, 2, 7, 3, 6])
        XCTAssertEqual(Bracket.order(16), [1, 16, 8, 9, 4, 13, 5, 12, 2, 15, 7, 10, 3, 14, 6, 11])
    }

    func testSnowboardCrossHeatsOfFour() {
        let b32 = Bracket(format: .snowboardCross, size: 32, seeds: Array(1...32)).firstRoundSeeds()
        XCTAssertEqual(b32.count, 8)
        XCTAssertEqual(b32[0], [1, 16, 17, 32])
        XCTAssertEqual(b32[1], [8, 9, 24, 25])
        XCTAssertTrue(b32.contains([5, 12, 21, 28]))
        XCTAssertEqual(Set(b32.flatMap { $0 }), Set(1...32))
        XCTAssertEqual(Bracket(format: .snowboardCross, size: 16, seeds: []).firstRoundSeeds()[0], [1, 8, 9, 16])
        XCTAssertEqual(Bracket(format: .snowboardCross, size: 8, seeds: []).firstRoundSeeds(), [[1, 4, 5, 8], [2, 3, 6, 7]])
    }

    func testParallelSecondRunCarriesHalfSecondAtMost() {
        var o = HeatOutcome()
        o[1] = HeatEntry(run1: 20.0, run2: 20.6)
        o[2] = HeatEntry(run1: 20.8, run2: 20.0)
        let p = Bracket.parallel(1, 2, o, seed: { $0 })
        XCTAssertEqual(p.penalties[2] ?? 0, 0.5, accuracy: 1e-9)
        XCTAssertEqual(p.ranking, [2, 1])          // 20.0 + 0.5 < 20.6
        o[1] = HeatEntry(run1: 20.0, run2: 20.5)
        XCTAssertEqual(Bracket.parallel(1, 2, o, seed: { $0 }).ranking, [2, 1])   // равенство — победитель второго заезда
        o[2] = HeatEntry(run1: 20.8, run2: 20.2)
        XCTAssertEqual(Bracket.parallel(1, 2, o, seed: { $0 }).ranking, [1, 2])
        o[1] = HeatEntry(run1Status: "DNF", run2: 19.0)
        o[2] = HeatEntry(run1: 21.0, run2: 19.4)
        XCTAssertEqual(Bracket.parallel(1, 2, o, seed: { $0 }).ranking, [2, 1])   // 19.0 + 0.5 > 19.4
    }

    func testParallelBracketWithByesAndSmallFinal() {
        var b = Bracket(format: .parallel, size: 8, seeds: [11, 12, 13, 14, 15, 16])
        var r0 = b.rounds()[0].heats
        XCTAssertEqual(r0[0].ranking, [11])
        XCTAssertTrue(r0[0].walkover)
        XCTAssertEqual(r0[1].bibs, [14, 15])
        b.outcomes["R0-H1"] = { var o = HeatOutcome(); o[14] = HeatEntry(run1: 20, run2: 20); o[15] = HeatEntry(run1: 21, run2: 20.2); return o }()
        b.outcomes["R0-H3"] = { var o = HeatOutcome(); o[13] = HeatEntry(run1Status: "DNF", run2: 19); o[16] = HeatEntry(run1: 21, run2: 19.4); return o }()
        r0 = b.rounds()[0].heats
        XCTAssertEqual(r0[3].ranking, [16, 13])
        let semis = b.rounds()[1].heats
        XCTAssertEqual(semis.map(\.bibs), [[11, 14], [12, 16]])
        b.outcomes["R1-H0"] = { var o = HeatOutcome(); o[11] = HeatEntry(run1: 20, run2: 20); o[14] = HeatEntry(run1: 20.3, run2: 20); return o }()
        b.outcomes["R1-H1"] = { var o = HeatOutcome(); o[12] = HeatEntry(run1Status: "DNS"); o[16] = HeatEntry(run1: 21); return o }()
        let finals = b.rounds().last!.heats
        XCTAssertEqual(finals.first { $0.isBigFinal }?.bibs, [11, 16])
        XCTAssertEqual(finals.first { $0.isSmallFinal }?.bibs, [14, 12])
        b.outcomes["F-big"] = { var o = HeatOutcome(); o[11] = HeatEntry(run1: 20, run2Status: "DSQ"); o[16] = HeatEntry(run1: 20.1, run2: 20.4); return o }()
        b.outcomes["F-small"] = { var o = HeatOutcome(); o[14] = HeatEntry(run1: 20); o[12] = HeatEntry(run1Status: "DNS"); return o }()
        let st = b.standings()
        XCTAssertEqual(st.map(\.bib), [16, 11, 14, 12, 15, 13])
        XCTAssertEqual(st.map(\.place), [1, 2, 3, 4, 5, 6])
    }

    func testSnowboardCrossFinalsAndRanking() {
        var b = Bracket(format: .snowboardCross, size: 8, seeds: Array(101...108))
        func heat(_ places: [Int: Int], dsq: [Int] = [], dnf: [Int] = []) -> HeatOutcome {
            var o = HeatOutcome()
            for (bib, p) in places { o[bib] = HeatEntry(place: p) }
            for bib in dsq { o[bib] = HeatEntry(status: "DSQ") }
            for bib in dnf { o[bib] = HeatEntry(status: "DNF") }
            return o
        }
        XCTAssertEqual(b.rounds()[0].heats.map(\.bibs), [[101, 104, 105, 108], [102, 103, 106, 107]])
        b.outcomes["R0-H0"] = heat([105: 1, 101: 2, 108: 3], dnf: [104])
        XCTAssertNil(b.rounds().last!.heats.first { $0.isBigFinal }?.ranking)
        b.outcomes["R0-H1"] = heat([102: 1, 107: 2, 103: 3, 106: 4])
        let finals = b.rounds().last!.heats
        XCTAssertEqual(finals.first { $0.isBigFinal }?.bibs, [105, 101, 102, 107])
        XCTAssertEqual(finals.first { $0.isSmallFinal }?.bibs, [108, 104, 103, 106])
        b.outcomes["F-big"] = heat([102: 1, 105: 2, 101: 3], dsq: [107])
        b.outcomes["F-small"] = heat([103: 1, 104: 2, 108: 3, 106: 4])
        XCTAssertEqual(b.standings().map(\.bib), [102, 105, 101, 107, 103, 104, 108, 106])
    }

    func testSnowboardCrossQuarterfinalLosersRankedByHeatPlaceThenSeed() {
        var b = Bracket(format: .snowboardCross, size: 16, seeds: Array(1...16))
        for (i, h) in b.rounds()[0].heats.enumerated() {
            var o = HeatOutcome()
            for (k, bib) in h.bibs.enumerated() { o[bib] = HeatEntry(place: k + 1) }
            b.outcomes["R0-H\(i)"] = o
        }
        let st = b.standings().filter { $0.stage == "1/4 финала" }
        // Третьи места — посев 9..12 (по посеву), затем четвёртые — 13..16.
        XCTAssertEqual(st.map(\.bib), [9, 10, 11, 12, 13, 14, 15, 16])
        XCTAssertEqual(st.first?.place, 9)
    }

    func testPultCourseCommand() {
        XCTAssertEqual(BLEManager.pultCourseCommand([(bib: 7, seconds: 12), (bib: 12, seconds: -1)]), "@pult O 7:12 12:0")
        XCTAssertEqual(BLEManager.pultCourseCommand([]), "@pult O")
    }

    func testAppearanceOptions() {
        XCTAssertEqual(Appearance.allCases.map(\.title), ["Тёмная", "Светлая", "Снег", "Как в системе"])   // «Снег» — с 07.12.2026
        XCTAssertEqual(Appearance.dark.colorScheme, .dark)
        XCTAssertEqual(Appearance.light.colorScheme, .light)
        XCTAssertNil(Appearance.system.colorScheme)
        XCTAssertEqual(Appearance(rawValue: "x") ?? .dark, .dark)   // по умолчанию — как раньше, тёмная
    }

    func testBridgePasswordMovesToKeychain() throws {
        // Автопроверка на GitHub собирает без подписи — там у симулятора нет доступа к связке ключей.
        let probe = "test-probe-\(UUID().uuidString)"
        Keychain.save("1", account: probe)
        defer { Keychain.delete(probe) }
        try XCTSkipIf(Keychain.read(probe) == nil, "связка ключей недоступна (сборка без подписи)")
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        Keychain.delete(BLEManager.bridgePasswordAccount)
        defer { Keychain.delete(BLEManager.bridgePasswordAccount) }
        d.set("secret1", forKey: "bridgePassword")
        XCTAssertEqual(BLEManager.loadBridgePassword(defaults: d), "secret1")
        XCTAssertNil(d.string(forKey: "bridgePassword"))                 // из настроек стёрт
        XCTAssertEqual(Keychain.read(BLEManager.bridgePasswordAccount), "secret1")
        XCTAssertEqual(BLEManager.loadBridgePassword(defaults: d), "secret1")
    }

    func testSampleTrainingIsDemoAndRemovable() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        store.consider("00:12.000", athlete: 1, mode: "Классика", lastCommand: nil)
        store.addSampleTraining()
        XCTAssertEqual(store.items.count, 19)
        XCTAssertTrue(store.hasDemo)
        let stats = TrainingStats(store.items.filter { $0.mode == RaceVariant.ski.title })
        XCTAssertEqual(stats.athleteCount, 6)
        XCTAssertEqual(stats.dnfCount, 1)
        store.removeDemo()
        XCTAssertEqual(store.items.map(\.text), ["00:12.000"])
    }
}

final class XLSXTests: XCTestCase {
    /// Распаковать ZIP без сжатия (как его пишет ZipWriter) и проверить CRC.
    private func unzip(_ d: Data) throws -> [String: Data] {
        var out: [String: Data] = [:]
        var i = d.startIndex
        func u16(_ o: Int) -> Int { Int(d[i + o]) | Int(d[i + o + 1]) << 8 }
        func u32(_ o: Int) -> UInt32 { UInt32(u16(o)) | UInt32(u16(o + 2)) << 16 }
        while i + 30 <= d.endIndex, u32(0) == 0x04034b50 {
            let crc = u32(14), size = Int(u32(18)), nameLen = u16(26), extra = u16(28)
            let name = String(decoding: d[(i + 30)..<(i + 30 + nameLen)], as: UTF8.self)
            let start = i + 30 + nameLen + extra
            let body = Data(d[start..<(start + size)])
            XCTAssertEqual(ZipWriter.crc32(body), crc, name)
            out[name] = body
            i = start + size
        }
        return out
    }

    func testWorkbookIsWellFormed() throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        store.addSampleTraining()
        store.consider("00:31.000", athlete: nil, mode: "Лыжи / сноуборд", lastCommand: nil)
        let data = TrainingReport.workbook(TrainingStats(store.items), period: "Сегодня", discipline: "Лыжи <&> сноуборд")
        XCTAssertEqual(Array(data.prefix(2)), [0x50, 0x4B]) // «PK»
        let files = try unzip(data)
        for part in ["[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/styles.xml",
                     "xl/worksheets/sheet1.xml", "xl/worksheets/sheet4.xml",
                     "xl/charts/chart1.xml", "xl/charts/chart4.xml", "xl/drawings/drawing4.xml",
                     "xl/worksheets/sheet6.xml"] {
            XCTAssertNotNil(files[part], part)
        }
        for (name, body) in files where name.hasSuffix(".xml") || name.hasSuffix(".rels") {
            let parser = XMLParser(data: body)
            XCTAssertTrue(parser.parse(), "\(name): \(parser.parserError?.localizedDescription ?? "")")
        }
        let progress = String(decoding: files["xl/charts/chart4.xml"]!, as: UTF8.self)
        XCTAssertTrue(progress.contains("<c:legend>"))          // несколько спортсменов — есть легенда
        XCTAssertTrue(progress.contains("2A78D6"))              // первый цвет палитры
        XCTAssertTrue(progress.contains("<c:min val="))
        let athletes = String(decoding: files["xl/worksheets/sheet3.xml"]!, as: UTF8.self)
        XCTAssertTrue(athletes.contains("Лыжи &lt;&amp;&gt; сноуборд"))
        let proto = String(decoding: files["xl/worksheets/sheet1.xml"]!, as: UTF8.self)
        XCTAssertTrue(proto.contains("Протокол тренировки"))
    }

    func testColumnsAndDates() {
        XCTAssertEqual(XLSX.column(0), "A")
        XCTAssertEqual(XLSX.column(25), "Z")
        XCTAssertEqual(XLSX.column(26), "AA")
        let utcMidnight = Date(timeIntervalSince1970: 0).addingTimeInterval(-Double(TimeZone.current.secondsFromGMT(for: Date(timeIntervalSince1970: 0))))
        XCTAssertEqual(XLSX.excelDate(utcMidnight), 25569, accuracy: 1e-6)
    }
}

final class BridgeJournalTests: XCTestCase {
    func testParseJournalMessages() {
        XCTAssertEqual(BridgeMessage.parse("@rec 12 1794170000000 7 00:31.482"),
                       .record(BridgeRecord(seq: 12, date: Date(timeIntervalSince1970: 1_794_170_000), athlete: 7, text: "00:31.482")))
        XCTAssertEqual(BridgeMessage.parse("@rec 13 0 - Результат 00:05.100"),
                       .record(BridgeRecord(seq: 13, date: nil, athlete: nil, text: "Результат 00:05.100")))
        XCTAssertEqual(BridgeMessage.parse("@logged 42"), .logged(42))
        XCTAssertEqual(BridgeMessage.parse("@logged 43 Fin: 00-00-31-48"), .logged(43, text: "Fin: 00-00-31-48"))
        XCTAssertEqual(BridgeMessage.parse("@log done 3 42"), .logDone(count: 3, last: 42))
        XCTAssertEqual(BridgeMessage.parse("@loginfo 42 8192 983040"), .logInfo(last: 42, used: 8192, total: 983040, id: nil))
        XCTAssertEqual(BridgeMessage.parse("@loginfo 42 8192 983040 24:0a:c4:12:34:56"), .logInfo(last: 42, used: 8192, total: 983040, id: "24:0A:C4:12:34:56"))
        XCTAssertEqual(BridgeMessage.parse("@ok time"), .ok("time"))
    }

    func testGluedJournalLineIsSplit() {
        XCTAssertEqual(LineSplitter.splitGluedBridgeLine("00:31.482@logged 5"), ["00:31.482", "@logged 5"])
    }

    func testJournalImportHasNoDuplicatesAndKeepsOrder() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        let now = Date()
        // Получен в реальном времени, затем мост сообщил номер записи 5.
        let live = store.consider("00:30.000", athlete: 1, mode: "m", lastCommand: nil, now: now)!
        store.tagBridgeSeq(5, for: live.id)
        // Полная загрузка истории: запись 5 уже есть, запись 4 — старее и добавляется ниже.
        XCTAssertNil(store.consider("00:30.000", athlete: 1, mode: "m", lastCommand: nil, now: now, bridgeSeq: 5))
        let old = store.consider("00:33.000", athlete: 2, mode: "m", lastCommand: nil,
                                 now: now.addingTimeInterval(-600), bridgeSeq: 4, fromBridgeLog: true)
        XCTAssertNotNil(old)
        XCTAssertEqual(store.items.map(\.bridgeSeq), [5, 4])
        XCTAssertTrue(store.items[1].isFromBridgeLog)
        XCTAssertNil(store.consider("00:33.000", athlete: 2, mode: "m", lastCommand: nil, bridgeSeq: 4))
        XCTAssertEqual(store.items.count, 2)
    }

    func testJournalOfNewBoardIsNotMistakenForDuplicates() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        // Старая плата: запись 3.
        XCTAssertNotNil(store.consider("00:30.000", athlete: 1, mode: "m", lastCommand: nil, bridgeSeq: 3, fromBridgeLog: true))
        // Новая плата начала нумерацию заново: у её записи 3 другой результат — это не дубль.
        XCTAssertNotNil(store.consider("00:41.250", athlete: 2, mode: "m", lastCommand: nil, bridgeSeq: 3, fromBridgeLog: true))
        // А та же запись повторно — дубль.
        XCTAssertNil(store.consider("00:41.250", athlete: 2, mode: "m", lastCommand: nil, bridgeSeq: 3, fromBridgeLog: true))
        XCTAssertEqual(store.items.count, 2)
        // Живой результат новой платы получает номер 3, хотя он уже был у другого результата.
        let live = store.consider("00:29.900", athlete: 4, mode: "m", lastCommand: nil)!
        store.tagBridgeSeq(3, for: live.id)
        XCTAssertEqual(store.items.first { $0.id == live.id }?.bridgeSeq, 3)
    }

    func testBridgeLogRestartDetection() {
        XCTAssertTrue(BLEManager.bridgeLogRestarted(bridgeLast: 2, synced: 40))   // новая плата
        XCTAssertFalse(BLEManager.bridgeLogRestarted(bridgeLast: 40, synced: 40))
        XCTAssertFalse(BLEManager.bridgeLogRestarted(bridgeLast: 45, synced: 40))
        XCTAssertFalse(BLEManager.bridgeLogRestarted(bridgeLast: 0, synced: 0))   // журнал пуст и ничего не загружали
    }
}

final class WiFiLinkTests: XCTestCase {
    func testParseAddress() {
        XCTAssertEqual(WiFiLink.parse("192.168.4.1").host, "192.168.4.1")
        XCTAssertEqual(WiFiLink.parse("192.168.4.1").port, 8888)
        XCTAssertEqual(WiFiLink.parse("10.0.0.7:9000").host, "10.0.0.7")
        XCTAssertEqual(WiFiLink.parse("10.0.0.7:9000").port, 9000)
        XCTAssertEqual(WiFiLink.parse(" fotofinish.local ").host, "fotofinish.local")
        XCTAssertEqual(WiFiLink.parse("").host, WiFiLink.defaultHost)
    }

    func testBridgeWiFiMessages() {
        XCTAssertEqual(BridgeMessage.parse("@pong"), .pong)
        XCTAssertEqual(BridgeMessage.parse("@wifi ap SplitTimeSBL 192.168.4.1 fotofinish.local:8888"),
                       .wifiInfo("ap SplitTimeSBL 192.168.4.1 fotofinish.local:8888"))
        XCTAssertEqual(LineSplitter.splitGluedBridgeLine("00:31.482@pong"), ["00:31.482", "@pong"])
    }

    func testBridgeNameOverWiFiCountsAsBridge() {
        XCTAssertTrue(BLEManager.wifiName.hasPrefix(BLEManager.bridgeName))
    }
}

final class NewTrainingTests: XCTestCase {
    func testNewTrainingHidesPreviousButKeepsHistory() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let defaults = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url, defaults: defaults)
        let t0 = Date()
        store.consider("00:30.000", athlete: 1, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(-60))
        XCTAssertEqual(store.items(for: "m").count, 1)

        store.startNewTraining(deletePrevious: false, now: t0)
        XCTAssertTrue(store.items(for: "m").isEmpty)        // табло чистое
        XCTAssertEqual(store.items.count, 1)                // история на месте
        XCTAssertEqual(store.previousCount, 1)
        store.consider("00:29.000", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(5))
        XCTAssertEqual(store.items(for: "m").map(\.athlete), [2])

        // Начало тренировки сохраняется между запусками.
        let reopened = ResultsStore(fileURL: url, defaults: defaults)
        XCTAssertEqual(reopened.items(for: "m").map(\.athlete), [2])
    }

    func testEndTraining() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let defaults = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url, defaults: defaults)
        let t0 = Date()
        XCTAssertFalse(store.isTrainingActive)              // не начата — кнопка «Новая тренировка»
        store.startNewTraining(deletePrevious: false, now: t0)
        XCTAssertTrue(store.isTrainingActive)               // идёт — кнопка «Закончить тренировку»
        store.consider("00:30.000", athlete: 1, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(10))
        store.endTraining(now: t0.addingTimeInterval(20))
        XCTAssertFalse(store.isTrainingActive)
        // Результат после окончания сохраняется, но ни в тренировку, ни на табло не входит (аудит 08.12.2026).
        store.consider("00:31.000", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(30))
        XCTAssertEqual(store.currentItems.map(\.athlete), [1])
        XCTAssertEqual(store.items(for: "m").map(\.athlete), [1])
        XCTAssertEqual(store.boardItems.map(\.athlete), [1])
        XCTAssertEqual(store.items.count, 2)
        XCTAssertEqual(store.afterEndCount, 1)
        // Окончание сохраняется между запусками.
        let reopened = ResultsStore(fileURL: url, defaults: defaults)
        XCTAssertFalse(reopened.isTrainingActive)
        XCTAssertEqual(reopened.currentItems.map(\.athlete), [1])
        // Корзина в карточке «Результаты» удаляет с табло насовсем — только то, что на табло (поздний финиш после
        // «Закончить» в числе окна не был и остаётся; проверяющий 09.12.2026).
        XCTAssertEqual(reopened.boardDeletion(mode: "m").map(\.athlete), [1])
        reopened.removeBoardItems(mode: "m")
        XCTAssertEqual(reopened.items.map(\.athlete), [2])
        // Новая тренировка снова активна.
        reopened.startNewTraining(deletePrevious: false, now: t0.addingTimeInterval(40))
        XCTAssertTrue(reopened.isTrainingActive)
        XCTAssertEqual(reopened.afterEndCount, 0)
    }

    func testNewTrainingWithDeletion() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let defaults = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url, defaults: defaults)
        store.consider("00:30.000", athlete: 1, mode: "m", lastCommand: nil)
        store.startNewTraining(deletePrevious: true)
        XCTAssertTrue(store.items.isEmpty)
        XCTAssertTrue(ResultsStore(fileURL: url, defaults: defaults).items.isEmpty)
    }
}

final class GuidesTests: XCTestCase {
    func testGuidesAreCompleteAndUnique() {
        let all = Guides.all
        XCTAssertGreaterThanOrEqual(all.count, 20)
        for id in ["pult", "competition", "startlist", "knockout", "judging", "parents", "board", "readiness", "phones", "flash"] {
            XCTAssertTrue(all.contains { $0.id == id }, id)
        }
        XCTAssertEqual(Set(all.map(\.id)).count, all.count)
        for g in all {
            XCTAssertFalse(g.title.isEmpty)
            XCTAssertGreaterThanOrEqual(g.steps.count, 3, g.id)
            XCTAssertTrue(g.steps.allSatisfy { !$0.title.isEmpty && !$0.text.isEmpty }, g.id)
        }
        // Каждая группа не пустая.
        XCTAssertTrue(GuideGroup.allCases.allSatisfy { !Guides.guides(in: $0).isEmpty })
    }
}

final class RosterTests: XCTestCase {
    private func tmpStore() -> RosterStore {
        let d = UserDefaults(suiteName: "roster-\(UUID().uuidString)")!
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("rosters-\(UUID().uuidString).json")
        return RosterStore(defaults: d, fileURL: url)
    }

    func testParseRequiresAllMandatoryFields() {
        let text = """
        Номер;Фамилия;Имя;Год;Пол
        7; Иванов; Пётр; 2014; М; II; СШОР
        12\tПетрова\tАнна\t2013\tж
        15 Сидоров Олег 2012 m КМС
        21; Без; Года; ; М
        """
        let r = Roster.parse(text)
        XCTAssertEqual(r.athletes.map(\.bib), [7, 12, 15])
        XCTAssertEqual(r.skipped, 1)                         // строка без года
        let a = r.athletes[0]
        XCTAssertEqual(a.name, "Иванов Пётр")
        XCTAssertEqual(a.rank, "II"); XCTAssertEqual(a.club, "СШОР")
        XCTAssertEqual(r.athletes[1].gender, .female)
        XCTAssertEqual(r.athletes[2].rank, "КМС")
        XCTAssertEqual(a.group, "М, 2014 г.р.")
        XCTAssertFalse(Athlete(bib: 1, lastName: "", firstName: "А", birthYear: 2014, gender: .male).isComplete)
    }

    /// Эталон «Все спортсмены» и список на сегодня, набранный галочками.
    func testMasterListAndTodayChecks() {
        let st = tmpStore()
        let a = Athlete(bib: 5, lastName: "Орлов", firstName: "Иван", birthYear: 2015, gender: .male)
        let b = Athlete(bib: 8, lastName: "Зайцева", firstName: "Мария", birthYear: 2014, gender: .female)
        st.update(st.master.id) { $0.upsert(a); $0.upsert(b) }
        XCTAssertEqual(st.master.athletes.count, 2)
        XCTAssertTrue(st.temporary.athletes.isEmpty)           // в эталоне есть, на сегодня никто не отмечен
        st.setToday(a, true)
        XCTAssertTrue(st.isToday(5)); XCTAssertFalse(st.isToday(8))
        XCTAssertEqual(st.name(5), "Орлов Иван"); XCTAssertNil(st.name(8))
        // Новичок из списка с галочками — и в эталон, и на сегодня.
        st.addNewForToday(Athlete(bib: 11, lastName: "Новиков", firstName: "Олег", birthYear: 2016, gender: .male))
        XCTAssertEqual(st.master.athletes.map(\.bib), [5, 8, 11])
        XCTAssertEqual(st.temporary.athletes.map(\.bib), [5, 11])
        // Новичок, вписанный в стартовом блоке, тоже попадает в эталон.
        st.upsertActive(Athlete(bib: 20, lastName: "Белов", firstName: "Яков", birthYear: 2015, gender: .male))
        XCTAssertNotNil(st.master.athlete(20))
        // Правка карточки в эталоне видна и в списке на сегодня.
        st.update(st.master.id) { $0.upsert(Athlete(bib: 5, lastName: "Орлов", firstName: "Илья", birthYear: 2015, gender: .male)) }
        XCTAssertEqual(st.name(5), "Орлов Илья")
        // Снятая галочка убирает из «сегодня», но не из эталона.
        st.setToday(a, false)
        XCTAssertFalse(st.isToday(5)); XCTAssertNotNil(st.master.athlete(5))
        st.markAllToday(true)
        XCTAssertEqual(st.temporary.athletes.count, 4)
    }

    func testTemporaryAndSavedLists() {
        let st = tmpStore()
        XCTAssertEqual(st.source, .temporary)
        st.upsertActive(Athlete(bib: 3, lastName: "Орлов", firstName: "Иван", birthYear: 2015, gender: .male))
        XCTAssertEqual(st.name(3), "Орлов Иван")
        let g = st.addSaved(title: "Группа 2014",
                            athletes: [Athlete(bib: 3, lastName: "Зайцева", firstName: "Мария", birthYear: 2014, gender: .female)])
        st.source = .saved
        XCTAssertNil(st.name(3))                              // список ещё не выбран
        st.selectedID = g.id
        XCTAssertEqual(st.name(3), "Зайцева Мария")
        XCTAssertEqual(st.activeTitle, "Группа 2014 · 1")
        st.source = .temporary
        XCTAssertEqual(st.name(3), "Орлов Иван")
        let copy = st.saveTemporaryAs("Вторник")
        XCTAssertEqual(st.saved.count, 2)
        XCTAssertEqual(copy.athletes.count, 1)
        st.deleteSaved(g.id)
        XCTAssertEqual(st.saved.map(\.title), ["Вторник"])
    }

    func testResultKeepsAthleteCard() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("res-\(UUID().uuidString).json")
        let store = ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "r-\(UUID().uuidString)")!)
        let ivanov = Athlete(bib: 7, lastName: "Иванов", firstName: "Пётр", birthYear: 2014, gender: .male, rank: "II")
        store.lookup = { $0 == 7 ? ivanov : nil }
        let r = store.consider("Fin: 00-00-31-48", athlete: 7, mode: "m", lastCommand: nil)!
        XCTAssertEqual(r.athleteLabel, "№ 007 · Иванов Пётр")
        XCTAssertEqual(r.info?.rank, "II")
        store.setAthlete(8, for: r.id)
        XCTAssertNil(store.items[0].info)                     // у № 8 карточки нет
        // Финиш сразу после служебной команды всё равно записывается.
        XCTAssertNotNil(store.consider("Fin: 00-00-30-00", athlete: 7, mode: "m", lastCommand: ("#e", Date())))
    }

    func testTwoRunSumAndProtocolGroups() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let a = Athlete(bib: 1, lastName: "А", firstName: "А", birthYear: 2014, gender: .male)
        let b = Athlete(bib: 2, lastName: "Б", firstName: "Б", birthYear: 2014, gender: .male)
        let c = Athlete(bib: 3, lastName: "В", firstName: "В", birthYear: 2013, gender: .female)
        func r(_ x: Athlete, _ text: String, _ dt: Double) -> RaceResult {
            RaceResult(date: t0.addingTimeInterval(dt), athlete: x.bib, mode: "m", text: text, info: x)
        }
        // № 1: 30 + 32 = 62 (лучшее 30); № 2: 31 + 30.5 = 61.5 (лучшее 30.5); № 3: 29 и DNF.
        let items = [r(a, "30.000", 0), r(b, "31.000", 1), r(c, "29.000", 2),
                     r(a, "32.000", 3), r(b, "30.500", 4), r(c, "DNF", 5)]
        let s = TrainingStats(items)
        XCTAssertEqual(s.athletes.first { $0.athlete == 2 }?.twoRunSum ?? 0, 61.5, accuracy: 1e-9)
        XCTAssertNil(s.athletes.first { $0.athlete == 3 }?.twoRunSum)
        XCTAssertEqual(s.byTwoRunSum.map(\.athlete), [2, 1, 3])
        XCTAssertEqual(s.groups, ["Ж, 2013 г.р.", "М, 2014 г.р."])
        let bySum = ProtocolTable(s, bySum: true)
        let boys = bySum.groups.first { $0.title == "М, 2014 г.р." }!
        XCTAssertEqual(boys.rows.map(\.bib), [2, 1])
        XCTAssertEqual(boys.rows[1].gap ?? 0, 0.5, accuracy: 1e-9)
        let byBest = ProtocolTable(s, bySum: false)
        XCTAssertEqual(byBest.groups.first { $0.title == "М, 2014 г.р." }!.rows.map(\.bib), [1, 2])
        let pdf = PDFReport.make(s, period: "Тест", discipline: "Лыжи", conditions: "Трасса: склон 2", bySum: true)
        XCTAssertEqual(String(decoding: pdf.prefix(4), as: UTF8.self), "%PDF")
        XCTAssertTrue(s.protocolCSV(date: "d", discipline: "x", conditions: "Погода: солнце").contains("Условия;Погода: солнце"))
    }

    /// Пример PDF-протокола: сохраняется в папку проекта на Mac (если тесты идут на симуляторе этого Mac).
    func testSamplePDFProtocol() throws {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let people = [
            Athlete(bib: 3, lastName: "Иванов", firstName: "Пётр", birthYear: 2014, gender: .male, rank: "II", club: "СШОР"),
            Athlete(bib: 7, lastName: "Смирнов", firstName: "Артём", birthYear: 2014, gender: .male, rank: "III"),
            Athlete(bib: 12, lastName: "Кузнецов", firstName: "Лев", birthYear: 2014, gender: .male),
            Athlete(bib: 15, lastName: "Петрова", firstName: "Анна", birthYear: 2013, gender: .female, rank: "I", club: "Ski&Board Liberty"),
            Athlete(bib: 21, lastName: "Соколова", firstName: "Мария", birthYear: 2013, gender: .female),
        ]
        let base: [Int: Double] = [3: 31.2, 7: 29.8, 12: 33.5, 15: 30.6, 21: 34.9]
        var items: [RaceResult] = []
        var t = t0
        for k in 0..<3 {
            for p in people {
                t = t.addingTimeInterval(60)
                let text = (p.bib == 21 && k == 1) ? "DNF" : BLEManager.demoTimeString(base[p.bib]! - Double(k) * 0.4 + Double(p.bib % 3) * 0.1)
                items.append(RaceResult(date: t, athlete: p.bib, mode: "Лыжи / сноуборд", text: text, info: p))
            }
        }
        let s = TrainingStats(items)
        let pdf = PDFReport.make(s, period: "Текущая тренировка", discipline: "Лыжи / сноуборд",
                                 conditions: "Трасса: склон 2, гигант; Погода и снег: солнце, жёсткий; Температура: −8 °C",
                                 bySum: true)
        XCTAssertGreaterThan(pdf.count, 5000)
        let dir = URL(fileURLWithPath: "/Users/alexeyzyuzin/Desktop/FotoFinish-iOS-fixed")
        if FileManager.default.fileExists(atPath: dir.path) {
            try pdf.write(to: dir.appendingPathComponent("Пример_протокола.pdf"))
        }
    }

    func testSumOfTwoBestWhenMoreAttempts() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        func r(_ text: String, _ dt: Double) -> RaceResult {
            RaceResult(date: t0.addingTimeInterval(dt), athlete: 5, mode: "m", text: text)
        }
        // 33, DNF, 30, 31 → две лучшие: 30 + 31 = 61.
        let s = TrainingStats([r("33.000", 0), r("DNF", 1), r("30.000", 2), r("31.000", 3)])
        XCTAssertEqual(s.athletes[0].twoRunSum ?? 0, 61, accuracy: 1e-9)
        // Один финиш — суммы нет.
        XCTAssertNil(TrainingStats([r("33.000", 0), r("DNF", 1)]).athletes[0].twoRunSum)
    }

    func testConditionsSummary() {
        var c = TrainingConditions()
        XCTAssertTrue(c.isEmpty)
        c.track = "Гигант"; c.temperature = "−8"
        XCTAssertEqual(c.summary, "Трасса: Гигант; Температура: −8")
    }

    // MARK: - Перенесено из «Тайминга»

    private func tempStore() -> ResultsStore {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        return ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "t-\(UUID().uuidString)")!)
    }

    func testPultFinishFirstSensorLineDropped() {
        let store = tempStore()
        let now = Date()
        let p = store.addFromPult("31.48", athlete: 7, mode: "Лыжи", now: now)
        XCTAssertEqual(p?.fromPult, true)
        XCTAssertEqual(p?.text, "31.480")
        // Строка датчика с тем же временем — тот же финиш, второй записи нет.
        XCTAssertNil(store.consider("Fin: 00-00-31-48", athlete: 8, mode: "Лыжи", lastCommand: nil, now: now.addingTimeInterval(1)))
        XCTAssertEqual(store.items.count, 1)
        XCTAssertEqual(store.items.first?.athlete, 7)          // номер не перезаписан
        // Журнал моста помечает тот же финиш (по времени), а не создаёт новый.
        XCTAssertNil(store.consider("Fin: 00-00-31-48", athlete: nil, mode: "Лыжи", lastCommand: nil,
                                    now: now.addingTimeInterval(2), bridgeSeq: 5, fromBridgeLog: true))
        XCTAssertEqual(store.items.first?.bridgeSeq, 5)
        // Одинаковое время у двух спортсменов без пульта — два результата.
        store.consider("Fin: 00-00-29-00", athlete: 1, mode: "Лыжи", lastCommand: nil, now: now)
        store.consider("Fin: 00-00-29-00", athlete: 2, mode: "Лыжи", lastCommand: nil, now: now)
        XCTAssertEqual(store.items.count, 3)
    }

    func testLoggedTextAttachesToLiveLine() {
        let store = tempStore()
        let now = Date()
        let a = store.consider("Fin: 00-00-30-00", athlete: 1, mode: "m", lastCommand: nil, now: now)!
        let b = store.consider("Fin: 00-00-30-00", athlete: 2, mode: "m", lastCommand: nil, now: now.addingTimeInterval(0.5))!
        // Равное время: каждая запись журнала находит свою строку.
        XCTAssertTrue(store.attachBridgeSeq(10, text: "Fin: 00-00-30-00", near: now))
        XCTAssertTrue(store.attachBridgeSeq(11, text: "Fin: 00-00-30-00", near: now))
        XCTAssertFalse(store.attachBridgeSeq(12, text: "Fin: 00-00-30-00", near: now))   // живой строки нет — восстановить
        XCTAssertEqual(Set(store.items.filter { [a.id, b.id].contains($0.id) }.compactMap(\.bridgeSeq)), [10, 11])
    }

    func testFinisherMatchedByRunTime() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "rs-\(UUID().uuidString)")!)
        let t0 = Date()
        s.started(1, at: t0, crossed: true)          // упал, не доехал
        s.started(2, at: t0.addingTimeInterval(20), crossed: true)
        // Финиш через 50 с после старта № 1 со временем 30 с — это № 2.
        XCTAssertEqual(s.finisher(runTime: 30, at: t0.addingTimeInterval(50)), 2)
        // Время не совпадает ни с кем — первый на трассе.
        XCTAssertEqual(s.finisher(runTime: 10, at: t0.addingTimeInterval(50)), 1)
        XCTAssertEqual(s.finisher(runTime: nil), 1)
        XCTAssertNotNil(s.lastStartAt)
    }

    func testFISHundredthsAndTiedPlaces() {
        XCTAssertEqual(FIS.hundredths(31.479), 31.47, accuracy: 1e-9)
        XCTAssertEqual(FIS.format(31.479), "31.47")
        XCTAssertEqual(FIS.format(62.5), "1:02.50")
        XCTAssertEqual(FIS.format(31.47 + 30.12), "1:01.59")      // сумма сотых без потерь
        let store = tempStore()
        let t0 = Date()
        store.consider("30.001", athlete: 1, mode: "m", lastCommand: nil, now: t0)
        store.consider("30.009", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(1))
        store.consider("30.50", athlete: 3, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(2))
        let table = ProtocolTable(TrainingStats(store.items, fis: true), bySum: false, fis: true)
        let rows = table.groups.flatMap(\.rows)
        // До сотых у 1 и 2 одно время — одно место, следующий — третий.
        XCTAssertEqual(rows.map(\.place), [1, 1, 3])
        XCTAssertEqual(rows.first?.attempts.first, "30.00")
        // Без FIS — тысячные различаются.
        XCTAssertEqual(ProtocolTable(TrainingStats(store.items), bySum: false).groups.flatMap(\.rows).map(\.place), [1, 2, 3])
    }

    func testReverseGroupIncludesTiesAtLastPlace() {
        let store = tempStore()
        let c = Competition(name: "К", attempts: 2, reverseTop: 2, startList: [1, 2, 3, 4])
        store.competitionTag = { c.id }
        let t0 = Date()
        for (i, (bib, text)) in [(1, "30.00"), (2, "31.004"), (3, "31.009"), (4, "32.00")].enumerated() {
            store.consider(text, athlete: bib, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(Double(i)))
        }
        // Второй и третий — 31.00 до сотых: оба в обратной группе (старший номер — раньше).
        XCTAssertEqual(CompetitionRules.order(c, results: store.items, run: 2), [3, 2, 1, 4])
    }

    func testSwapAthletesAndDSQReason() {
        let store = tempStore()
        let t0 = Date()
        let a = store.consider("30.00", athlete: 1, mode: "m", lastCommand: nil, now: t0)!
        let b = store.consider("31.00", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(1))!
        store.swapAthletes(a.id, b.id)
        XCTAssertEqual(store.items.first { $0.id == a.id }?.athlete, 2)
        XCTAssertEqual(store.items.first { $0.id == b.id }?.athlete, 1)
        store.setDSQ(true, reason: "Пропуск ворот 12", for: a.id)
        var r = store.items.first { $0.id == a.id }!
        XCTAssertEqual(r.text, "DSQ"); XCTAssertEqual(r.dsqReason, "Пропуск ворот 12"); XCTAssertEqual(r.dsqFrom, "30.00")
        XCTAssertTrue(store.csv().contains("Пропуск ворот 12"))
        store.setDSQ(false, for: a.id)
        r = store.items.first { $0.id == a.id }!
        XCTAssertEqual(r.text, "30.00"); XCTAssertNil(r.dsqReason)
    }

    func testStartIntervalAndVoiceText() {
        let t0 = Date()
        XCTAssertNil(StartInterval.secondsLeft(interval: nil, lastStart: t0))
        XCTAssertNil(StartInterval.secondsLeft(interval: 30, lastStart: nil))
        XCTAssertEqual(StartInterval.secondsLeft(interval: 30, lastStart: t0, now: t0.addingTimeInterval(12)) ?? 0, 18, accuracy: 1e-6)
        XCTAssertEqual(Announcer.timeWords(31.259), "31 и 25")
        XCTAssertEqual(Announcer.timeWords(62.05), "1 мин 2 и 05")
        let r = RaceResult(date: t0, athlete: 12, mode: "m", text: "31.25")
        XCTAssertEqual(Announcer.resultText(r, place: 2), "Номер 12. 31 и 25. второе место")
        XCTAssertEqual(Announcer.resultText(RaceResult(date: t0, athlete: 3, mode: "m", text: "DNF"), place: nil), "Номер 3. сошёл")
    }

    func testPlaceForLiveActivity() {
        let t0 = Date()
        let pool = [RaceResult(date: t0, athlete: 1, mode: "m", text: "30.00"),
                    RaceResult(date: t0, athlete: 1, mode: "m", text: "29.00"),
                    RaceResult(date: t0, athlete: 2, mode: "m", text: "31.00")]
        let last = RaceResult(date: t0.addingTimeInterval(5), athlete: 3, mode: "m", text: "30.50")
        let p = LiveActivityController.place(of: last, in: pool + [last])
        XCTAssertEqual(p?.place, 2)
        XCTAssertEqual(p?.gap ?? 0, 1.5, accuracy: 1e-9)
        XCTAssertEqual(ExternalBoardView.ranking(pool + [last]).compactMap(\.athlete), [1, 3, 2])
    }

    // MARK: - Публикация в интернет

    func testS3SigningKeyMatchesAWSExample() {
        // Пример из документации AWS Signature V4.
        let k = S3Signer.signingKey(secret: "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY", date: "20150830",
                                    region: "us-east-1", service: "iam")
        XCTAssertEqual(k.map { String(format: "%02x", $0) }.joined(),
                       "c4afb1cc5771d871763a393e44b703571b55cc28424d1a5e86da6ed3c154a4b9")
        let r = S3Signer.putRequest(host: "storage.yandexcloud.net", region: "ru-central1", bucket: "b", key: "live/data.json",
                                    body: Data("{}".utf8), contentType: "application/json", accessKey: "AK", secret: "S",
                                    now: Date(timeIntervalSince1970: 0))
        XCTAssertEqual(r.url?.absoluteString, "https://storage.yandexcloud.net/b/live/data.json")
        XCTAssertEqual(r.httpMethod, "PUT")
        XCTAssertEqual(r.value(forHTTPHeaderField: "x-amz-date"), "19700101T000000Z")
        XCTAssertTrue(r.value(forHTTPHeaderField: "Authorization")?
            .hasPrefix("AWS4-HMAC-SHA256 Credential=AK/19700101/ru-central1/s3/aws4_request, SignedHeaders=host;x-amz-acl;x-amz-content-sha256;x-amz-date, Signature=") == true)
        XCTAssertEqual(CloudLive.cleanFolder("Кубок 2026!"), "2026")
        XCTAssertEqual(CloudLive.cleanFolder(""), "live")
    }

    func testTelegramMessageAndCloudPage() {
        let table = LiveSnapshot.Table(title: "Лучшее время", columns: ["Место", "№", "Спортсмен", "Время"],
                                       rows: (1...40).map { ["\($0)", String(format: "%03d", $0), "Иванов <Пётр>", "31.25"] })
        let s = LiveSnapshot(title: "Тренировка", subtitle: "Результатов: 40", updated: "12:00:00", tables: [table])
        let m = TelegramText.message(s, link: "https://example.org/live/index.html")
        XCTAssertTrue(m.hasPrefix("<b>Тренировка</b>"))
        XCTAssertTrue(m.contains("&lt;Пётр&gt;"))
        XCTAssertTrue(m.contains("… ещё 15"))
        XCTAssertTrue(m.contains("Подробно: https://example.org/live/index.html"))
        XCTAssertLessThanOrEqual(m.count, 4096)
        let big = LiveSnapshot(title: "T", subtitle: "", updated: "", tables: Array(repeating: table, count: 10))
        XCTAssertLessThanOrEqual(TelegramText.message(big, link: nil).count, 4096)
        let page = LivePage.page(refreshSeconds: 5, offline: "нет связи")
        XCTAssertTrue(page.contains("setInterval(tick,5000)"))
        XCTAssertFalse(page.contains("__"))
        XCTAssertTrue(LivePage.html.contains("setInterval(tick,2000)"))
    }

    func testOneQualificationRunSeedsByTime() {
        let store = tempStore()
        var c = Competition(name: "SBX", attempts: 1, reverseTop: 0, startList: [1, 2, 3])
        c.knockout = .snowboardCross
        store.competitionTag = { c.id }
        let t0 = Date()
        store.consider("31.00", athlete: 1, mode: "m", lastCommand: nil, now: t0)
        store.consider("30.00", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(1))
        store.consider("32.00", athlete: 3, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(2))
        XCTAssertEqual(CompetitionRules.waiting(c, results: store.items, onCourse: []), [])
        // Одна попытка: места по лучшему (единственному) времени — посев 2, 1, 3.
        let rows = ProtocolTable(TrainingStats(store.items, fis: true), bySum: true, fis: true).groups.flatMap(\.rows)
        XCTAssertEqual(rows.compactMap(\.bib), [2, 1, 3])
        XCTAssertEqual(rows.map(\.place), [1, 2, 3])
    }

    func testStartListEditedDuringCompetition() {
        let store = tempStore()
        let comps = CompetitionStore(defaults: UserDefaults(suiteName: "cs-\(UUID().uuidString)")!)
        comps.start(Competition(name: "К", attempts: 2, reverseTop: 0, startList: [1, 2]))
        // Первая попытка: добавили номер 5 перед стартом — он в порядке старта.
        comps.setStartList([5, 1, 2])
        var c = comps.active!
        XCTAssertEqual(CompetitionRules.waiting(c, results: [], onCourse: []), [5, 1, 2])
        store.competitionTag = { c.id }
        let t0 = Date()
        store.consider("31.00", athlete: 5, mode: "m", lastCommand: nil, now: t0)
        store.consider("30.00", athlete: 1, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(1))
        store.consider("32.00", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(2))
        comps.nextRun()
        // Во второй попытке опоздавший № 9 стартует в конце.
        comps.setStartList([5, 1, 2, 9])
        c = comps.active!
        XCTAssertEqual(c.joined?[9], 2)
        XCTAssertEqual(CompetitionRules.order(c, results: store.items, run: 2), [1, 5, 2, 9])
    }

    func testManualTimeParsing() {
        XCTAssertEqual(ManualTime.parse("29.85")!, 29.85, accuracy: 1e-9)
        XCTAssertEqual(ManualTime.parse("29,85")!, 29.85, accuracy: 1e-9)
        XCTAssertEqual(ManualTime.parse("1:02.31")!, 62.31, accuracy: 1e-9)
        XCTAssertEqual(ManualTime.parse("30")!, 30, accuracy: 1e-9)
        XCTAssertNil(ManualTime.parse(""))
        XCTAssertNil(ManualTime.parse("abc"))
        XCTAssertNil(ManualTime.parse("1:75"))
        XCTAssertNil(ManualTime.parse("0"))
    }

    func testEditResultMarksManualAndKeepsOriginal() {
        let store = tempStore()
        store.consider("31.479", athlete: 12, mode: "m", lastCommand: nil, now: Date())
        let id = store.items[0].id
        store.editResult(id, bib: 21, text: "30.50")
        XCTAssertEqual(store.items[0].athlete, 21)
        XCTAssertEqual(store.items[0].seconds!, 30.5, accuracy: 1e-9)
        XCTAssertTrue(store.items[0].isManual)
        XCTAssertEqual(store.items[0].manualFrom, "№ 012 · 31.479")
        // Вторая правка не стирает исходное.
        store.editResult(id, bib: 21, text: "DNF")
        XCTAssertEqual(store.items[0].text, "DNF")
        XCTAssertEqual(store.items[0].manualFrom, "№ 012 · 31.479")
        // В PDF-таблице — звёздочка.
        let row = ProtocolTable(TrainingStats(store.items), bySum: false).groups.flatMap(\.rows).first
        XCTAssertEqual(row?.attempts, ["DNF*"])
    }

    func testCompetitionStandingsBestOrSumAndManualAttempt() {
        let store = tempStore()
        var c = Competition(name: "SBX", attempts: 2, reverseTop: 0, startList: [1, 2, 3])
        c.knockout = .snowboardCross
        store.competitionTag = { c.id }
        let t0 = Date()
        store.consider("31.00", athlete: 1, mode: "m", lastCommand: nil, now: t0)
        store.consider("33.00", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(1))
        store.consider("32.00", athlete: 3, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(2))
        store.consider("34.00", athlete: 1, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(3))
        store.consider("30.00", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(4))
        // У № 3 вторая попытка не записалась — вписали вручную.
        store.addCompetitionManual("31.50", athlete: 3, competition: c.id, run: 2, mode: "m")
        let none: (Int) -> String? = { _ in "М" }
        // Сумма: 1 → 65.00, 2 → 63.00, 3 → 63.50.
        c.qualBest = false
        XCTAssertEqual(CompetitionRules.qualification(c, results: store.items, group: none), [2, 3, 1])
        // Лучшая: 1 → 31.00, 2 → 30.00, 3 → 31.50.
        c.qualBest = true
        XCTAssertEqual(CompetitionRules.qualification(c, results: store.items, group: none), [2, 1, 3])
        let rows = CompetitionRules.standings(c, results: store.items, group: none)
        XCTAssertEqual(rows.map(\.place), [1, 2, 3])
        XCTAssertEqual(rows.last?.runs.last??.isManual, true)
        XCTAssertEqual(c.rankingTitle, "по лучшей из двух попыток")
    }

    /// DNS и ручная попытка соревнования вне лыж остаются на табло текущего вида, а не в «Лыжи / сноуборд».
    func testCompetitionMarksStayOnCurrentMode() {
        let store = tempStore()
        let now = Date()
        store.startNewTraining(deletePrevious: false, now: now.addingTimeInterval(-600))
        let mode = RaceVariant.timeTrial.title
        let comp = UUID()
        store.addManual("DNS", athlete: 4, mode: mode, now: now.addingTimeInterval(-80))
        store.addCompetitionManual("31.50", athlete: 5, competition: comp, run: 1, mode: mode, now: now.addingTimeInterval(-70))
        XCTAssertEqual(store.items(for: mode).map(\.athlete), [5, 4])
        XCTAssertTrue(store.items(for: RaceVariant.ski.title).isEmpty)
        XCTAssertEqual(store.items.first?.competition, comp)
        XCTAssertEqual(store.items.first?.mode, mode)
    }

    func testCompetitionForOneGroupAndTies() {
        let store = tempStore()
        var c = Competition(name: "Слалом", attempts: 2, reverseTop: 0, startList: [1, 2, 3])
        c.group = "Ж, 2014 г.р."
        store.competitionTag = { c.id }
        let t0 = Date()
        for (i, (b, t)) in [(1, "30.00"), (2, "30.00"), (3, "31.00"), (1, "30.00"), (2, "30.00"), (3, "29.00")].enumerated() {
            store.consider(t, athlete: b, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(Double(i)))
        }
        // Группа у всех — выбранная, даже если в карточках другая; равная сумма — одно место.
        let rows = CompetitionRules.standings(c, results: store.items, group: { $0 == 3 ? "М, 2013 г.р." : nil })
        XCTAssertEqual(Set(rows.map(\.group)), ["Ж, 2014 г.р."])
        XCTAssertEqual(rows.map(\.place), [1, 1, 1])
        XCTAssertEqual(rows.map(\.bib), [1, 2, 3])
    }
}

final class StartListImportTests: XCTestCase {
    func testCSVWithHeadersSemicolonAndQuotes() {
        let csv = "№;Фамилия;Имя;Год рождения;Пол;Разряд;Команда\n12;Иванов;Пётр;2014;М;II;\"СШОР \"\"Юность\"\"\"\n7;Петрова;Анна;12.03.2013;ж;;Ski&Board\n"
        let o = StartListImport.athletes(from: StartListImport.csvRows(csv))
        XCTAssertEqual(o.athletes.map(\.bib), [12, 7])          // порядок как в файле
        XCTAssertEqual(o.athletes[0].club, "СШОР \"Юность\"")
        XCTAssertEqual(o.athletes[1].birthYear, 2013)
        XCTAssertEqual(o.athletes[1].gender, .female)
        XCTAssertTrue(o.skipped.isEmpty)
        XCTAssertTrue(o.guessedGender.isEmpty)
    }

    func testFIOWithoutBibAndGenderCommaSeparated() {
        let csv = "ФИО,Г.р.,Клуб\nСоколова Мария Ивановна,2013,ДЮСШ\nВолков Даниил,13,\n"
        let o = StartListImport.athletes(from: StartListImport.csvRows(csv), taken: [1])
        XCTAssertEqual(o.athletes.map(\.lastName), ["Соколова", "Волков"])
        XCTAssertEqual(o.athletes.map(\.firstName), ["Мария", "Даниил"])
        XCTAssertEqual(o.athletes.map(\.bib), [2, 3])            // 1 занят
        XCTAssertEqual(o.assignedBibs, [2, 3])
        XCTAssertEqual(o.athletes.map(\.gender), [.female, .male])
        XCTAssertEqual(Set(o.guessedGender), [2, 3])
    }

    func testNoHeaderUsesPasteOrderAndSkipsWithReason() {
        let rows = [["3", "Кузнецов", "Лев", "2014", "М"], ["4", "Без", "Года", "", "М"]]
        let o = StartListImport.athletes(from: rows)
        XCTAssertEqual(o.athletes.map(\.bib), [3])
        XCTAssertEqual(o.skipped.count, 1)
        XCTAssertTrue(o.skipped[0].contains("Строка 2"))
    }

    func testYearFormats() {
        XCTAssertEqual(StartListImport.year("2014"), 2014)
        XCTAssertEqual(StartListImport.year("05.06.2012"), 2012)
        XCTAssertEqual(StartListImport.year("2012-06-05"), 2012)
        XCTAssertEqual(StartListImport.year("41700"), 2014)       // число-дата Excel
        XCTAssertEqual(StartListImport.year("14"), 2014)
        XCTAssertNil(StartListImport.year("abc"))
    }

    func testGenderWords() {
        XCTAssertEqual(StartListImport.gender("Девушки"), .female)
        XCTAssertEqual(StartListImport.gender("юноши"), .male)
        XCTAssertEqual(StartListImport.gender("Ж12"), .female)
        XCTAssertEqual(StartListImport.gender("F"), .female)
        XCTAssertEqual(StartListImport.genderByLastName("Смирнова"), .female)
        XCTAssertEqual(StartListImport.genderByLastName("Смирнов"), .male)
    }

    func testCP1251AndBOM() {
        let text = "Фамилия;Имя;Год;Пол\nИванов;Пётр;2014;М\n"
        let cp = text.data(using: .windowsCP1251)!
        XCTAssertEqual(StartListImport.decodeText(cp), text)
        let bom = Data([0xEF, 0xBB, 0xBF]) + Data(text.utf8)
        XCTAssertEqual(StartListImport.decodeText(bom), text)
    }

    func testXLSXRoundTripWithOurWriter() throws {
        var s = XSheet(name: "Старт")
        s.row((.text("Ст. №"), .header), (.text("Фамилия"), .header), (.text("Имя"), .header), (.text("Дата рождения"), .header), (.text("Пол"), .header))
        s.row((.number(21), .normal), (.text("Соколова"), .normal), (.text("Мария"), .normal), (.number(41700), .normal), (.text("Ж"), .normal))
        s.row((.number(5), .normal), (.text("Волков"), .normal), (.text("Даниил"), .normal), (.number(2013), .normal), (.text("М"), .normal))
        let data = XLSX.build([s])
        let rows = try StartListImport.rows(from: data)
        let o = StartListImport.athletes(from: rows)
        XCTAssertEqual(o.athletes.map(\.bib), [21, 5])
        XCTAssertEqual(o.athletes.map(\.birthYear), [2014, 2013])
        XCTAssertEqual(o.athletes.first?.gender, .female)
    }

    func testXLSXSharedStringsAndDeflate() throws {
        // Книга как из Excel: общие строки и сжатие DEFLATE.
        let shared = "<sst><si><t>Фамилия</t></si><si><t>Имя</t></si><si><t>Год</t></si><si><r><t>Ива</t></r><r><t>нов</t></r></si><si><t>Пётр</t></si></sst>"
        let sheet = "<worksheet><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c><c r=\"D1\" t=\"s\"><v>2</v></c></row>"
            + "<row r=\"3\"><c r=\"A3\" t=\"s\"><v>3</v></c><c r=\"B3\" t=\"s\"><v>4</v></c><c r=\"D3\"><v>2014</v></c></row></sheetData></worksheet>"
        let rows = SheetParser.parse(Data(sheet.utf8), shared: SharedStringsParser.parse(Data(shared.utf8)))
        XCTAssertEqual(rows[0], ["Фамилия", "Имя", "", "Год"])
        XCTAssertEqual(rows[1], [])
        XCTAssertEqual(rows[2], ["Иванов", "Пётр", "", "2014"])
        XCTAssertEqual(XLSXReader.columnIndex("AB12"), 27)
        // DEFLATE: «сырой» поток из одного несжатого блока.
        let payload = Data("привет".utf8)
        var raw = Data([0x01, UInt8(payload.count & 0xFF), UInt8(payload.count >> 8)])
        raw.append(UInt8(~payload.count & 0xFF)); raw.append(UInt8((~payload.count >> 8) & 0xFF))
        raw.append(payload)
        XCTAssertEqual(try XLSXReader.inflate(raw, size: payload.count), payload)
    }

    func testHeaderFields() {
        XCTAssertEqual(StartListImport.field(forHeader: "№ п/п"), .rowNo)
        XCTAssertEqual(StartListImport.field(forHeader: "Нагрудный номер"), .bib)
        XCTAssertEqual(StartListImport.field(forHeader: "Фамилия, имя"), .fio)
        XCTAssertEqual(StartListImport.field(forHeader: "Год рожд."), .year)
        XCTAssertEqual(StartListImport.field(forHeader: "Команда"), .club)
        XCTAssertEqual(StartListImport.field(forHeader: "Возрастная группа"), .group)
    }
}

final class WeatherTests: XCTestCase {
    func testParseOpenMeteo() {
        let json = """
        {"elevation":1450,"current":{"time":"2026-11-17T10:00","temperature_2m":-8.2,"apparent_temperature":-13.4,
        "relative_humidity_2m":85,"weather_code":73,"cloud_cover":100,"wind_speed_10m":4.2,"wind_gusts_10m":9.1,
        "wind_direction_10m":315,"snowfall":0.42}}
        """
        let w = WeatherNow.parse(Data(json.utf8))!
        XCTAssertEqual(w.temperatureText, "−8 °C, ощущается −13 °C")
        XCTAssertEqual(w.weatherText, "снег, снег 0.4 см/ч, ветер СЗ 4 м/с (порывы 9), влажность 85 %")
        XCTAssertEqual(w.elevation, 1450)
        XCTAssertNil(WeatherNow.parse(Data("{}".utf8)))
    }

    func testCompassAndCodes() {
        XCTAssertEqual(WeatherNow.compass(0), "С")
        XCTAssertEqual(WeatherNow.compass(359), "С")
        XCTAssertEqual(WeatherNow.compass(90), "В")
        XCTAssertEqual(WeatherNow.describe(0), "ясно")
        XCTAssertEqual(WeatherNow.describe(45), "туман")
        let u = WeatherNow.url(latitude: 43.68, longitude: 40.26).absoluteString
        XCTAssertTrue(u.contains("latitude=43.6800") && u.contains("wind_speed_unit=ms"))
    }
}

final class CourseVideoTests: XCTestCase {
    func testClipMatchesResultByBibAndTime() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let r1 = RaceResult(date: t0.addingTimeInterval(30), athlete: 7, mode: "m", text: "30.000")   // заезд t0…t0+30
        let r2 = RaceResult(date: t0.addingTimeInterval(130), athlete: 7, mode: "m", text: "29.000")  // t0+101…t0+130
        let r3 = RaceResult(date: t0.addingTimeInterval(32), athlete: 9, mode: "m", text: "31.000")
        let clip = CourseClip(file: "x.mov", start: t0.addingTimeInterval(10), duration: 15, bib: 7)
        XCTAssertEqual(CourseClipMatch.result(for: clip, in: [r2, r3, r1])?.id, r1.id)
        let later = CourseClip(file: "y.mov", start: t0.addingTimeInterval(110), duration: 25, bib: 7)
        XCTAssertEqual(CourseClipMatch.result(for: later, in: [r2, r3, r1])?.id, r2.id)
        let other = CourseClip(file: "z.mov", start: t0.addingTimeInterval(500), duration: 10, bib: 7)
        XCTAssertNil(CourseClipMatch.result(for: other, in: [r1, r2]))
    }

    /// Ролик без номера (аудит 09.12.2026): двое на трассе одновременно — ролик ничей, пока не назначат номер;
    /// старт, известный при съёмке, выбирает свой заезд; значок у результата — по тому же правилу.
    func testClipWithoutBibOnlyWhenUnambiguous() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let a = RaceResult(date: t0.addingTimeInterval(30), athlete: 7, mode: "m", text: "30.000")   // t0…t0+30
        let b = RaceResult(date: t0.addingTimeInterval(41), athlete: 9, mode: "m", text: "31.000")   // t0+10…t0+41
        let items = [a, b]
        let both = CourseClip(file: "x.mov", start: t0.addingTimeInterval(12), duration: 15, bib: nil)
        XCTAssertNil(CourseClipMatch.result(for: both, in: items))
        var known = both; known.runStart = t0.addingTimeInterval(10.4)
        XCTAssertEqual(CourseClipMatch.result(for: known, in: items)?.id, b.id)
        var far = both; far.runStart = t0.addingTimeInterval(5)
        XCTAssertNil(CourseClipMatch.result(for: far, in: items))
        let alone = CourseClip(file: "y.mov", start: t0.addingTimeInterval(1), duration: 6, bib: nil)   // до старта второго (−5 с запаса)
        XCTAssertEqual(CourseClipMatch.result(for: alone, in: [a, RaceResult(date: t0.addingTimeInterval(60), athlete: 9, mode: "m", text: "20.000")])?.id, a.id)
    }

    func testOverlayClockSplitsAndFinish() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        var r = RaceResult(date: t0.addingTimeInterval(30), athlete: 7, mode: "m", text: "30.000")
        r.splits = [12.34, 25.11]
        let clip = CourseClip(file: "x.mov", start: t0.addingTimeInterval(-2), duration: 40, bib: 7)
        let start = CourseClipMatch.runStart(clip, result: r)!
        XCTAssertEqual(start.timeIntervalSince(t0), 0, accuracy: 0.001)
        let before = CourseOverlay.make(clip: clip, result: r, runStart: start, wall: t0.addingTimeInterval(-1.5))
        XCTAssertEqual(before.clock, "старт через 1.5")
        let mid = CourseOverlay.make(clip: clip, result: r, runStart: start, wall: t0.addingTimeInterval(13))
        XCTAssertEqual(mid.clock, "13.00")
        XCTAssertEqual(mid.detail, "t1 12.34")
        let end = CourseOverlay.make(clip: clip, result: r, runStart: start, wall: t0.addingTimeInterval(33), place: 2)
        XCTAssertTrue(end.finished)
        XCTAssertEqual(end.clock, "30.00")
        XCTAssertEqual(end.result, "30.00 · 2-е место")
        XCTAssertEqual(end.detail, "t1 12.34 · t2 25.11")
    }
}

/// Встроенный основной список: ставится один раз, прежние списки не теряются.
final class SensorClockTests: XCTestCase {
    /// Датчик отвергает время раньше чем через 3 с после даты; отправляем ровно на границе секунды.
    func testTimeGoesAfterPauseOnSecondBoundary() {
        for f in stride(from: 0.0, to: 1.0, by: 0.05) {
            let now = 1_795_639_518 + f
            let d = BLEManager.clockTimeDelay(now: now)
            XCTAssertGreaterThanOrEqual(d, 3.99)
            XCTAssertLessThan(d, 5.01)
            XCTAssertEqual((now + d).truncatingRemainder(dividingBy: 1), 0, accuracy: 0.001)
        }
    }

    /// «Переподключить» до прихода состояния моста не заменяет выбранный датчик именем HC-06 (05.12.2026).
    func testReconnectKeepsRememberedSensor() {
        XCTAssertEqual(BLEManager.reconnectTarget(current: nil, remembered: "00:21:13:01:84:65"), "00:21:13:01:84:65")
        XCTAssertEqual(BLEManager.reconnectTarget(current: "98:D3:31:F5:12:34", remembered: "00:21:13:01:84:65"), "98:D3:31:F5:12:34")
        XCTAssertEqual(BLEManager.reconnectTarget(current: nil, remembered: nil), BLEManager.defaultSensorName)
    }

    /// После установки времени — сверка (#T), чтобы время получил и финишный датчик; с одним датчиком она не нужна.
    func testClockSyncOnlyWithSecondSensor() {
        XCTAssertTrue(BLEManager.clockSyncNeeded(sensors: 2))
        XCTAssertTrue(BLEManager.clockSyncNeeded(sensors: 3))
        XCTAssertTrue(BLEManager.clockSyncNeeded(sensors: nil))   // состав системы ещё не прочитан
        XCTAssertFalse(BLEManager.clockSyncNeeded(sensors: 1))
        // Финишу нужно время ответить по радио до сброса; сверку отправляем, когда датчик освободился после времени.
        XCTAssertGreaterThanOrEqual(BLEManager.clockSyncWait, 3)
        XCTAssertGreaterThanOrEqual(BLEManager.clockSettle, 3)
    }
}

final class BuiltinRosterTests: XCTestCase {
    private func store(_ dir: URL, _ d: UserDefaults) -> RosterStore {
        RosterStore(defaults: d, fileURL: dir.appendingPathComponent("rosters.json"))
    }

    func testBundledListIsReadable() {
        let list = RosterStore.builtinAthletes()
        XCTAssertEqual(list.count, 46)
        XCTAssertEqual(list.map(\.bib), Array(1...46))
        XCTAssertTrue(list.allSatisfy(\.isComplete))
        for (a, b) in zip(list, list.dropFirst()) {
            XCTAssertTrue(a.birthYear > b.birthYear || (a.birthYear == b.birthYear && !(a.gender == .male && b.gender == .female)))
        }
    }

    func testInstallOnceKeepsOldLists() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let d = UserDefaults(suiteName: "b-\(UUID().uuidString)")!
        let s = store(dir, d)
        let old = Athlete(bib: 5, lastName: "Старый", firstName: "Пётр", birthYear: 2012, gender: .male)
        s.master.upsert(old)
        s.setToday(old, true)
        let list = RosterStore.builtinAthletes()
        XCTAssertTrue(s.installBuiltinIfNeeded(list))
        XCTAssertEqual(s.master.athletes, list)
        XCTAssertTrue(s.temporary.athletes.isEmpty)
        XCTAssertEqual(s.saved.map(\.athletes), [[old], [old]])
        XCTAssertTrue(FileManager.default.fileExists(atPath: dir.appendingPathComponent("rosters-before-builtin.json").path))
        // Правка тренера после установки не затирается при следующем запуске.
        s.master.remove(1)
        XCTAssertFalse(s.installBuiltinIfNeeded(list))
        let again = store(dir, d)
        XCTAssertFalse(again.installBuiltinIfNeeded(list))
        XCTAssertEqual(again.master.athletes.count, 45)
    }
}

/// Видео финиша: время внизу кадра и синхронизация со временем на трассе.
final class FinishVideoTests: XCTestCase {
    private let t0 = Date(timeIntervalSince1970: 1_800_000_000)

    func testClipClockEndsExactlyAtResult() {
        let before = FinishVideoClock.overlay(total: 31.47, finish: t0, wall: t0.addingTimeInterval(-3))
        XCTAssertEqual(before.clock, "28.47")
        XCTAssertFalse(before.finished)
        let at = FinishVideoClock.overlay(total: 31.47, finish: t0, wall: t0)
        XCTAssertEqual(at.clock, TimeParser.format(31.47))
        XCTAssertTrue(at.finished)
        XCTAssertEqual(FinishVideoClock.overlay(total: 31.47, finish: t0, wall: t0.addingTimeInterval(2)).clock, at.clock)
        XCTAssertEqual(FinishVideoClock.overlay(total: 1, finish: t0, wall: t0.addingTimeInterval(-3)).clock, "0.00")
    }

    func testLiveClockFollowsCourse() {
        let a = Starter(bib: 7, startedAt: t0, crossedAt: t0.addingTimeInterval(1))
        let b = Starter(bib: 9, startedAt: t0.addingTimeInterval(10))
        let now = t0.addingTimeInterval(21)
        XCTAssertEqual(FinishVideoClock.live(now: now, onCourse: [a, b], nextFinisher: 7, last: nil)?.clock, "20.00")
        XCTAssertEqual(FinishVideoClock.live(now: now, onCourse: [a, b], nextFinisher: 9, last: nil)?.clock, "11.00")
        let r = RaceResult(date: now.addingTimeInterval(-1), athlete: 7, mode: "m", text: "30.000")
        XCTAssertEqual(FinishVideoClock.live(now: now, onCourse: [b], nextFinisher: 9, last: r)?.finished, true)
        XCTAssertEqual(FinishVideoClock.live(now: now.addingTimeInterval(5), onCourse: [b], nextFinisher: 9, last: r)?.clock, "16.00")
        XCTAssertNil(FinishVideoClock.live(now: now, onCourse: [], nextFinisher: nil, last: nil))
    }

    /// Камера не включается сама: ни при запуске, ни при переходе на финиш.
    func testCameraIsOffByDefault() {
        XCTAssertEqual(FinishVideoRecorder.shared.state, .off)
    }

    /// Два серых куска с разрывом → ролик, в котором внизу впечатана плашка, а верх кадра не тронут.
    func testTimeIsBurnedIntoBottomOfClip() async throws {
        let s1 = try await grayClip(seconds: 2), s2 = try await grayClip(seconds: 2)
        let f = await FinishVideoRecorder.compose([(s1, t0.addingTimeInterval(-2.1)), (s2, t0)],
                                                  from: t0.addingTimeInterval(-2), to: t0.addingTimeInterval(1), name: "test-\(UUID().uuidString)") {
            FinishVideoClock.overlay(total: 31.47, finish: self.t0, wall: $0)
        }
        let file = try XCTUnwrap(f)
        let url = FinishVideoRecorder.url(for: file)
        defer { try? FileManager.default.removeItem(at: url) }
        let asset = AVURLAsset(url: url)
        let duration = try await asset.load(.duration).seconds
        XCTAssertEqual(duration, 2.9, accuracy: 0.15)
        let gen = AVAssetImageGenerator(asset: asset)
        for t in [0.2, 1.0, 2.6] {
            let cg = try await gen.image(at: CMTime(seconds: t, preferredTimescale: 600)).image
            XCTAssertEqual(brightness(cg, y: 0.1), 128, accuracy: 15, "верх, \(t) с")
            XCTAssertLessThan(brightness(cg, y: 0.975), 100, "низ, \(t) с")
            let shot = XCTAttachment(image: UIImage(cgImage: cg))
            shot.name = "finish-\(t)"
            shot.lifetime = .keepAlways
            add(shot)
        }
    }

    /// Средняя яркость полоски у середины ширины (y — доля высоты сверху).
    private func brightness(_ cg: CGImage, y: Double) -> Double {
        let r = CGRect(x: Double(cg.width) / 2 - 20, y: Double(cg.height) * y, width: 40, height: 4)
        guard let part = cg.cropping(to: r) else { return -1 }
        var px = [UInt8](repeating: 0, count: 4)
        let ctx = CGContext(data: &px, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
                            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        ctx.interpolationQuality = .high
        ctx.draw(part, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        return Double(px[0])
    }

    private func grayClip(seconds: Int) async throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".mp4")
        let w = try AVAssetWriter(outputURL: url, fileType: .mp4)
        let inp = AVAssetWriterInput(mediaType: .video, outputSettings: [AVVideoCodecKey: AVVideoCodecType.h264,
                                                                         AVVideoWidthKey: 720, AVVideoHeightKey: 1280])
        let ad = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: inp, sourcePixelBufferAttributes: nil)
        w.add(inp)
        w.startWriting()
        w.startSession(atSourceTime: .zero)
        for i in 0..<(seconds * 30) {
            while !inp.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 2_000_000) }
            var pb: CVPixelBuffer?
            CVPixelBufferCreate(nil, 720, 1280, kCVPixelFormatType_32BGRA, nil, &pb)
            CVPixelBufferLockBaseAddress(pb!, [])
            memset(CVPixelBufferGetBaseAddress(pb!)!, 128, CVPixelBufferGetDataSize(pb!))
            CVPixelBufferUnlockBaseAddress(pb!, [])
            ad.append(pb!, withPresentationTime: CMTime(value: CMTimeValue(i), timescale: 30))
        }
        inp.markAsFinished()
        await w.finishWriting()
        return url
    }
}

final class CoachSessionTests: XCTestCase {
    func testCodesToURLs() {
        XCTAssertEqual(CoachSessionCode.urls(from: "myclub/abcd2345").map(\.absoluteString),
                       ["https://storage.yandexcloud.net/myclub/coach/abcd2345.json"])
        XCTAssertEqual(CoachSessionCode.urls(from: " 192.168.4.2 ").map(\.absoluteString), ["http://192.168.4.2:8080/session.json"])
        XCTAssertEqual(CoachSessionCode.urls(from: "http://172.20.10.1:8080/").map(\.absoluteString), ["http://172.20.10.1:8080/session.json"])
        let link = CoachSessionCode.link(local: ["http://192.168.4.2:8080/session.json"],
                                         cloud: "https://storage.yandexcloud.net/myclub/coach/abcd2345.json")
        XCTAssertTrue(link.hasPrefix("fotofinish://coach?"))
        XCTAssertEqual(CoachSessionCode.urls(from: link).map(\.absoluteString),
                       ["http://192.168.4.2:8080/session.json", "https://storage.yandexcloud.net/myclub/coach/abcd2345.json"])
        XCTAssertTrue(CoachSessionCode.urls(from: "что-то").isEmpty)
        XCTAssertEqual(CoachSessionCode.newToken().count, 8)
        // Ключ доступа к телефону судьи (аудит: живая страница и сессия были открыты всей сети).
        XCTAssertEqual(CoachSessionCode.urls(from: "192.168.4.2:8080/session.json?k=abcd2345").map(\.absoluteString),
                       ["http://192.168.4.2:8080/session.json?k=abcd2345"])
        XCTAssertEqual(CoachSessionCode.urls(from: "192.168.4.2 abcd2345").map(\.absoluteString),
                       ["http://192.168.4.2:8080/session.json?k=abcd2345"])
        XCTAssertEqual(CoachSessionCode.urls(from: "http://172.20.10.1:8080/?k=abcd2345").map(\.absoluteString),
                       ["http://172.20.10.1:8080/session.json?k=abcd2345"])
        let keyed = CoachSessionCode.link(local: ["http://192.168.4.2:8080/session.json?k=abcd2345"], cloud: nil)
        XCTAssertEqual(CoachSessionCode.urls(from: keyed).map(\.absoluteString), ["http://192.168.4.2:8080/session.json?k=abcd2345"])
        XCTAssertEqual(LiveServer.key(of: "GET /data.json?k=abcd2345 HTTP/1.1\r\nHost: x\r\n"), "abcd2345")
        XCTAssertNil(LiveServer.key(of: "GET /data.json HTTP/1.1\r\n"))
        XCTAssertEqual(LiveServer.path(of: "GET /session.json?k=abcd2345 HTTP/1.1\r\n"), "/session.json")
    }

    func testPayloadRoundTripAndImportWithoutDuplicates() {
        let t = Date(timeIntervalSince1970: 1_800_000_000.123)
        let r = RaceResult(date: t, athlete: 3, mode: "m", text: "31.479")
        let p = CoachSessionPayload(title: "Тренировка", coach: "Петров", updated: t, results: [r],
                                    onCourse: [Starter(bib: 5, startedAt: t)], conditions: TrainingConditions(), competition: nil)
        let back = CoachSessionPayload.decode(CoachSessionPayload.encode(p))
        XCTAssertEqual(back?.results.first?.id, r.id)
        XCTAssertEqual(back?.results.first?.date.timeIntervalSince1970 ?? 0, t.timeIntervalSince1970, accuracy: 0.002)
        XCTAssertEqual(back?.onCourse.first?.bib, 5)

        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let store = ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "t-\(UUID().uuidString)")!)
        XCTAssertEqual(store.importShared([r]), 1)
        XCTAssertEqual(store.importShared([r]), 0)
        XCTAssertEqual(store.items.count, 1)
    }
}

/// Исправления после углублённой проверки 21.11: журнал моста, соревнование, файл результатов, адрес сессии.
final class AuditFixTests: XCTestCase {
    private func tempStore() -> ResultsStore {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        return ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "a-\(UUID().uuidString)")!)
    }

    func testBridgeRecordKnownAfterDSQAndManualEdit() {
        let store = tempStore()
        let line = "Res: 00:00:31:48"
        let saved = store.consider(line, athlete: 7, mode: "m", lastCommand: nil, bridgeSeq: 5)!
        XCTAssertTrue(store.hasBridgeSeq(5, text: line))
        // Дисквалификация: текст стал «DSQ», но запись журнала по-прежнему узнаётся — дубля не будет.
        store.setDSQ(true, reason: "Пропуск ворот", for: saved.id)
        XCTAssertTrue(store.hasBridgeSeq(5, text: line))
        XCTAssertNil(store.consider(line, athlete: 7, mode: "m", lastCommand: nil, bridgeSeq: 5, fromBridgeLog: true))
        store.setDSQ(false, for: saved.id)
        // Ручная правка: текст переписан в «31.480», исходная строка датчика осталась в manualFrom.
        store.editResult(saved.id, bib: 9, text: "31.480")
        XCTAssertTrue(store.hasBridgeSeq(5, text: line))
        XCTAssertFalse(store.hasBridgeSeq(5, text: "Res: 00:00:40:00"))   // другая плата: тот же номер записи, другой текст
        XCTAssertEqual(store.items.count, 1)
    }

    func testFinishWithoutBibJoinsCompetitionWhenBibIsEntered() {
        let store = tempStore()
        let cid = UUID()
        store.startNewTraining(deletePrevious: false, now: Date().addingTimeInterval(-60))
        store.competitionTag = { cid }
        let r = store.consider("31.48", athlete: nil, mode: "m", lastCommand: nil)!
        XCTAssertNil(r.competition)                        // без номера результат в соревнование не попал
        store.editResult(r.id, bib: 12, text: "31.480")    // судья вписал номер
        XCTAssertEqual(store.items[0].competition, cid)
        XCTAssertEqual(store.items[0].run, 1)
    }

    func testCoachAddressWithUnfinishedPortDoesNotCrash() {
        XCTAssertEqual(CoachSessionCode.urls(from: "192.168.4.2:").map(\.absoluteString), ["http://192.168.4.2:8080/session.json"])
        XCTAssertEqual(CoachSessionCode.urls(from: "192.168.4.2:9000").map(\.absoluteString), ["http://192.168.4.2:9000/session.json"])
    }

    func testUnreadableResultsFileIsKeptNotOverwritten() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let garbage = Data("это не JSON".utf8)
        try? garbage.write(to: url)
        let store = ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "a-\(UUID().uuidString)")!)
        XCTAssertTrue(store.loadFailed)
        XCTAssertTrue(store.items.isEmpty)
        let copy = store.damagedCopy
        XCTAssertNotNil(copy)
        store.consider("31.48", athlete: 1, mode: "m", lastCommand: nil)   // новое сохранение поверх исходного файла
        XCTAssertEqual(copy.flatMap { try? Data(contentsOf: $0) }, garbage)
    }

    func testPultLineGluedToSensorLineIsSplit() {
        XCTAssertEqual(LineSplitter.splitGluedBridgeLine("Res: 00:00:31:48@pult F 12 31.48"),
                       ["Res: 00:00:31:48", "@pult F 12 31.48"])
    }

    func testRerunFreesTheAttempt() {
        let store = tempStore()
        let cid = UUID()
        store.startNewTraining(deletePrevious: false, now: Date().addingTimeInterval(-60))
        store.competitionTag = { cid }
        let first = store.consider("31.48", athlete: 5, mode: "m", lastCommand: nil)!
        store.consider("30.10", athlete: 5, mode: "m", lastCommand: nil, now: Date().addingTimeInterval(1))
        XCTAssertEqual(first.run, 1)
        store.markRerun(first.id)                                   // первая попытка не засчитана
        let again = store.consider("29.90", athlete: 5, mode: "m", lastCommand: nil, now: Date().addingTimeInterval(2))!
        XCTAssertEqual(again.run, 1)                                // новый результат занял именно её
        XCTAssertEqual(store.items.filter { $0.competition == cid }.compactMap(\.run).sorted(), [1, 2])
        XCTAssertNil(store.items.first { $0.id == first.id }?.competition)
    }

    func testBackupBundleReadsBothFormats() {
        let r = RaceResult(date: Date(), athlete: 3, mode: "m", text: "31.48")
        let full = try? JSONEncoder().encode(BackupBundle(results: [r], rosters: nil, conditions: nil))
        XCTAssertEqual(full.flatMap { BackupBundle.read($0) }?.results.first?.id, r.id)
        let plain = try? JSONEncoder().encode([r])                  // страховочная копия за день — просто список
        XCTAssertEqual(plain.flatMap { BackupBundle.read($0) }?.results.count, 1)
        XCTAssertNil(BackupBundle.read(Data("не копия".utf8)))
    }
}

final class SettingsTopicTests: XCTestCase {
    /// Каждая тема настроек стоит в списке ровно один раз и подписана.
    func testEveryTopicIsListedOnce() {
        let listed = SettingsTopic.app + SettingsTopic.hardware
        XCTAssertEqual(listed.count, SettingsTopic.allCases.count)
        XCTAssertEqual(Set(listed), Set(SettingsTopic.allCases))
        XCTAssertEqual(Set(SettingsTopic.allCases.map(\.title)).count, SettingsTopic.allCases.count)
        for t in SettingsTopic.allCases {
            XCTAssertFalse(t.title.isEmpty, t.rawValue)
            XCTAssertFalse(t.subtitle.isEmpty, t.rawValue)
            XCTAssertFalse(t.icon.isEmpty, t.rawValue)
        }
    }

    /// Роль «Я смотрю» читается из настроек: по ней закрыты «Закончить» и правка записей.
    func testWatchRoleIsReadFromSettings() {
        let d = UserDefaults.standard
        let saved = d.string(forKey: SessionRole.storageKey)
        defer { d.set(saved, forKey: SessionRole.storageKey) }
        d.set(SessionRole.watch.rawValue, forKey: SessionRole.storageKey)
        XCTAssertTrue(SessionRole.isWatching)
        d.set(SessionRole.start.rawValue, forKey: SessionRole.storageKey)
        XCTAssertFalse(SessionRole.isWatching)
        d.removeObject(forKey: SessionRole.storageKey)
        XCTAssertFalse(SessionRole.isWatching)
    }
}

final class AuditBibTests: XCTestCase {
    private func tempStore() -> ResultsStore {
        ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json"))
    }

    // Аудит: два спортсмена с одинаковым до сотой временем, первым пришёл пульт — оба результата на месте.
    func testSameTimeTwoAthletesWithPultKeepsBoth() {
        let store = tempStore()
        let now = Date()
        store.addFromPult("31.48", athlete: 7, mode: "Лыжи", now: now)
        XCTAssertNil(store.consider("Fin: 00-00-31-48", athlete: 7, mode: "Лыжи", lastCommand: nil, now: now))   // пара пульта
        XCTAssertNotNil(store.consider("Fin: 00-00-31-48", athlete: 9, mode: "Лыжи", lastCommand: nil, now: now)) // второй финиш
        XCTAssertEqual(store.items.count, 2)
        XCTAssertNil(store.addFromPult("31.48", athlete: 9, mode: "Лыжи", now: now))   // пульт второго — его пара
        XCTAssertEqual(store.items.count, 2)
    }

    // Аудит: пульт и телефон разошлись в номере — номер не перезаписывается, запись помечена.
    func testPultBibMismatchIsFlagged() {
        let store = tempStore()
        let now = Date()
        store.consider("Fin: 00-00-31-48", athlete: 7, mode: "Лыжи", lastCommand: nil, now: now)
        XCTAssertNil(store.addFromPult("31.48", athlete: 12, mode: "Лыжи", now: now))
        XCTAssertEqual(store.items.first?.athlete, 7)
        XCTAssertEqual(store.items.first?.bibCheck, "пульт дал № 012")
    }

    // Аудит: старты отмечены, но ни один не подошёл по времени — номер «наугад» помечается.
    func testFinisherGuessIsReported() {
        let s = RaceSession(defaults: UserDefaults(suiteName: UUID().uuidString)!)
        let t0 = Date()
        s.started(5, at: t0, crossed: true)
        s.started(6, at: t0.addingTimeInterval(20), crossed: true)
        let ok = s.finisherMatch(runTime: 30, at: t0.addingTimeInterval(50))
        XCTAssertEqual(ok.bib, 6); XCTAssertTrue(ok.byTime); XCTAssertFalse(ok.guessed)
        let miss = s.finisherMatch(runTime: 30, at: t0.addingTimeInterval(40))
        XCTAssertEqual(miss.bib, 5); XCTAssertFalse(miss.byTime); XCTAssertTrue(miss.guessed)
    }
}

final class CSVSafetyTests: XCTestCase {
    func testFormulaLikeNamesAreNeutralised() {
        XCTAssertEqual(CSVText.safe("=HYPERLINK(\"x\")"), "'=HYPERLINK(\"x\")")
        XCTAssertEqual(CSVText.safe("+7 999"), "'+7 999")
        XCTAssertEqual(CSVText.safe("@x"), "'@x")
        XCTAssertEqual(CSVText.safe("Иванов Пётр"), "Иванов Пётр")
        XCTAssertEqual(CSVText.safe(""), "")
    }
}

final class OperatorRequestTests: XCTestCase {
    func testOperatorRequestParsing() {
        XCTAssertEqual(BridgeMessage.parse("@operator request 192.168.4.5"), .operatorRequest("192.168.4.5"))
        XCTAssertEqual(BridgeMessage.parse("@operator request cancel"), .operatorRequest(nil))
    }
}

final class SensorClockAndHistoryTests: XCTestCase {
    func testStartStampParsed() {
        let d = SensorStartClock.stamp(of: "Start 5: 26/11/26  10-42-18")!
        let c = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute, .second], from: d)
        XCTAssertEqual([c.year, c.month, c.day, c.hour, c.minute, c.second], [2026, 11, 26, 10, 42, 18])
        XCTAssertNil(SensorStartClock.stamp(of: "Start 5"))
    }

    // Строка старта пришла с опозданием — момент старта берётся по часам датчика.
    func testLateStartLineUsesSensorClock() {
        let clock = SensorStartClock()
        let base = SensorStartClock.stamp(of: "Start 1: 26/11/26  10-00-00")!
        // Часы датчика на 13 с впереди телефона, обычная доставка — 0,3 с.
        let r1 = base.addingTimeInterval(-13 + 0.3)
        XCTAssertEqual(clock.crossing(line: "Start 1: 26/11/26  10-00-00", receivedAt: r1), r1)
        // Второй старт ровно через 30 с по датчику, но строка дошла на 5 с позже.
        let late = base.addingTimeInterval(30 - 13 + 0.3 + 5)
        let fixed = clock.crossing(line: "Start 2: 26/11/26  10-00-30", receivedAt: late)
        XCTAssertEqual(fixed.timeIntervalSince(r1), 30.0, accuracy: 0.01)   // как пришла бы при обычной доставке
        // Без отметки времени — как пришло.
        XCTAssertEqual(clock.crossing(line: "Start 3", receivedAt: late), late)
    }

    func testEditHistoryIsKept() {
        let store = ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json"))
        let r = store.consider("Fin: 00-00-31-48", athlete: 7, mode: "Лыжи", lastCommand: nil)!
        store.editResult(r.id, bib: 8, text: "Fin: 00-00-31-48")
        store.setDSQ(true, reason: "Пропуск ворот 3", for: r.id)
        store.setDSQ(false, for: r.id)
        let h = store.items.first!.history ?? []
        XCTAssertEqual(h.count, 3)
        XCTAssertTrue(h[0].what.contains("№ 007") && h[0].what.contains("№ 008"))
        XCTAssertTrue(h[1].what.contains("DSQ: Пропуск ворот 3"))
        XCTAssertTrue(h[2].what.hasPrefix("DSQ снята"))
        XCTAssertFalse(h[0].by.isEmpty)
        XCTAssertTrue(ResultsStore.csv(for: store.items).contains("Пропуск ворот 3"))
    }
}

final class FinishEditTests: XCTestCase {
    func testEditURLAndRequestParsing() {
        let u = URL(string: "http://192.168.4.3:8080/session.json?k=abcd2345")!
        XCTAssertEqual(FinishEdit.url(from: u)?.absoluteString, "http://192.168.4.3:8080/edit?k=abcd2345")
        XCTAssertNil(FinishEdit.url(from: URL(string: "https://storage.yandexcloud.net/a/coach/x.json")!))
        let body = "{\"action\":\"ok\",\"by\":\"x\"}"
        let head = "POST /edit?k=abcd2345 HTTP/1.1\r\nContent-Length: \(body.utf8.count)\r\n\r\n"
        XCTAssertFalse(LiveServer.isComplete(Data(head.utf8)))
        XCTAssertTrue(LiveServer.isComplete(Data((head + body).utf8)))
        XCTAssertEqual(String(data: LiveServer.body(of: Data((head + body).utf8)), encoding: .utf8), body)
    }

    func testRemoteEditsAreMarkedWithWho() {
        let store = ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json"))
        let r = store.consider("Fin: 00-00-31-48", athlete: 7, mode: "Лыжи", lastCommand: nil)!
        XCTAssertTrue(store.remoteSetBib(9, for: r.id, by: "Финиш · iPad"))
        XCTAssertEqual(store.items.first?.athlete, 9)
        XCTAssertEqual(store.items.first?.isManual, true)
        XCTAssertEqual(store.items.first?.history?.last?.by, "Финиш · iPad")
        XCTAssertTrue(store.remoteConfirmBib(for: r.id, by: "Финиш · iPad"))
        store.remoteDNF(12, mode: "Лыжи", by: "Финиш · iPad")
        XCTAssertEqual(store.items.first?.text, "DNF")
        XCTAssertEqual(store.items.first?.athlete, 12)
        XCTAssertEqual(store.items.first?.history?.first?.by, "Финиш · iPad")
        XCTAssertFalse(store.remoteSetBib(1, for: UUID(), by: "x"))
        // DSQ и DNF по финишу — с финиша, с причиной и меткой.
        XCTAssertTrue(store.remoteDSQ(for: r.id, reason: "Пропуск ворот 3", by: "Финиш · iPad"))
        let d = store.items.first { $0.id == r.id }!
        XCTAssertEqual(d.text, "DSQ")
        XCTAssertEqual(d.dsqReason, "Пропуск ворот 3")
        XCTAssertEqual(d.history?.last?.by, "Финиш · iPad")
        let r2 = store.consider("Fin: 00-00-40-00", athlete: 3, mode: "Лыжи", lastCommand: nil)!
        XCTAssertTrue(store.remoteMarkDNF(for: r2.id, by: "Финиш · iPad"))
        XCTAssertEqual(store.items.first { $0.id == r2.id }?.text, "DNF")
    }
}

final class MultiDeviceFixTests: XCTestCase {
    // Правка номера в соревновании: попытка переходит к новому спортсмену с его номером попытки.
    func testBibChangeInCompetitionRenumbersRun() {
        let store = ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json"))
        let cid = UUID()
        store.competitionTag = { cid }
        let a = store.consider("Fin: 00-00-31-48", athlete: 7, mode: "Лыжи", lastCommand: nil)!
        _ = store.consider("Fin: 00-00-33-00", athlete: 9, mode: "Лыжи", lastCommand: nil, now: Date().addingTimeInterval(5))
        XCTAssertEqual(store.items.first { $0.id == a.id }?.run, 1)
        XCTAssertTrue(store.remoteSetBib(9, for: a.id, by: "Финиш · iPad"))
        let moved = store.items.first { $0.id == a.id }!
        XCTAssertEqual(moved.athlete, 9)
        XCTAssertEqual(moved.competition, cid)
        XCTAssertEqual(moved.run, 2)
    }

    // DNF с финиша в параллельном старте занимает дорожку спортсмена.
    func testParallelDNFFillsLane() {
        let d = UserDefaults(suiteName: UUID().uuidString)!
        let lanes = ParallelHeat(defaults: d)
        let bib = lanes.lanes.first!.bib
        let r = RaceResult(date: Date(), athlete: bib, mode: "Параллельный старт", text: "DNF")
        XCTAssertEqual(lanes.recordDNF(r, bib: bib), lanes.lanes.first!.id)
        XCTAssertNil(lanes.recordDNF(r, bib: bib))       // второй раз — дорожка уже с результатом
        XCTAssertNotEqual(lanes.laneFor(line: "Fin: 00-00-31-48"), lanes.lanes.first!.id)
    }
}

/// Полоса «На трассе»: секунды идут только после настоящего старта.
final class OnCourseStatusTests: XCTestCase {
    func testWaitingAthleteShowsNoRunningTime() {
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        // «СТАРТ» нажат, датчик взведён, луч ещё не пересечён — «ждёт», сколько бы ни прошло.
        XCTAssertEqual(OnCourseBar.status(crossedAt: nil, now: now), "ждёт")
        // Датчик сообщил старт — секунды с этого момента.
        XCTAssertEqual(OnCourseBar.status(crossedAt: now.addingTimeInterval(-12.6), now: now), "12 с")
        XCTAssertEqual(OnCourseBar.status(crossedAt: now.addingTimeInterval(-75), now: now), "1:15")
        // Часы датчика чуть впереди телефона — время не отрицательное.
        XCTAssertEqual(OnCourseBar.status(crossedAt: now.addingTimeInterval(1), now: now), "0 с")
    }
}

/// Мост досылает старт и финиш одной пачкой после пропадания Wi-Fi телефона (05.12.2026, номера 7 и 9).
final class LateBurstTests: XCTestCase {
    private let f: DateFormatter = { let f = DateFormatter(); f.dateFormat = "yy/MM/dd  HH-mm-ss"; return f }()

    func testBurstFinishGetsStartPlusRunTime() {
        let clock = SensorStartClock()
        let s = RaceSession(defaults: UserDefaults(suiteName: "late-\(UUID().uuidString)")!)
        let t0 = Date(timeIntervalSince1970: 1_796_418_000)
        // Обычный старт номера 8: строка дошла за 0,5 с, часы датчика на 0,5 с впереди.
        s.started(8, at: t0)
        let c8 = clock.crossing(line: "Start 8: " + f.string(from: t0.addingTimeInterval(6)), receivedAt: t0.addingTimeInterval(5.5))
        s.sensorStarted(at: c8)
        s.finished(8)
        // Через 3 минуты: «СТАРТ» номеру 9, Wi-Fi пропал, через 19 с пришли старт и финиш одной пачкой.
        let press = t0.addingTimeInterval(180)
        s.started(9, at: press)
        let truthStart = press.addingTimeInterval(3)
        let burst = press.addingTimeInterval(19.5)
        let c9 = clock.crossing(line: "Start 9: " + f.string(from: truthStart.addingTimeInterval(0.5)), receivedAt: burst)
        XCTAssertEqual(c9.timeIntervalSince(truthStart), 0, accuracy: 1.2)
        XCTAssertGreaterThan(burst.timeIntervalSince(c9), SensorStartClock.lateAfter)
        s.sensorStarted(at: c9)
        s.noteLateLine(at: burst)
        // Финиш 7,38: по моменту прихода старт не находится.
        let arrived = burst.addingTimeInterval(0.002)
        XCTAssertFalse(s.finisherMatch(runTime: 7.38, at: arrived).byTime)
        XCTAssertTrue(s.inLateBurst(arrived))
        let late = s.lateFinisher(runTime: 7.38, at: arrived)
        XCTAssertEqual(late?.bib, 9)
        XCTAssertEqual(late?.ambiguous, false)
        XCTAssertEqual(late?.exact, true)
        XCTAssertEqual(late!.finishedAt.timeIntervalSince(c9), 7.38, accuracy: 0.001)
        // Пачка кончилась — следующие строки обычные.
        XCTAssertFalse(s.inLateBurst(burst.addingTimeInterval(5)))
    }

    func testOffsetRememberedAfterQuietMinutes() {
        let clock = SensorStartClock()
        let t0 = Date(timeIntervalSince1970: 1_796_418_000)
        _ = clock.crossing(line: "Start 1: " + f.string(from: t0.addingTimeInterval(1)), receivedAt: t0.addingTimeInterval(0.5))
        // 6 минут тишины, затем строка старта опоздала на 15 с — распознаётся по запомненному сдвигу.
        let truth = t0.addingTimeInterval(360)
        let got = clock.crossing(line: "Start 2: " + f.string(from: truth.addingTimeInterval(1)), receivedAt: truth.addingTimeInterval(15))
        XCTAssertEqual(got.timeIntervalSince(truth), 0.5, accuracy: 1.2)
        // Через час без стартов сдвиг уже не верен — строка принимается как пришла.
        let much = truth.addingTimeInterval(3600)
        XCTAssertEqual(clock.crossing(line: "Start 3: " + f.string(from: much), receivedAt: much.addingTimeInterval(15)),
                       much.addingTimeInterval(15))
    }

    /// Приложение только что открыто: сдвиг часов датчика неизвестен, старт не распознан как опоздавший.
    /// Но старт пришёл за 4 мс до финиша 7,40 — такой финиш живым быть не может (05.12.2026, номер 7).
    func testFirstBurstAfterLaunch() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "late3-\(UUID().uuidString)")!)
        let t0 = Date(timeIntervalSince1970: 1_796_419_826)
        s.started(7, at: t0)
        let burst = t0.addingTimeInterval(16.6)
        s.sensorStarted(at: burst)          // как пришла: опоздание не распознано
        s.noteStartLine(at: burst)
        let arrived = burst.addingTimeInterval(0.004)
        XCTAssertFalse(s.finisherMatch(runTime: 7.40, at: arrived).byTime)
        let late = s.lateFinisher(runTime: 7.40, at: arrived)
        XCTAssertEqual(late?.bib, 7)
        XCTAssertEqual(late?.ambiguous, false)
        XCTAssertEqual(late?.exact, false)
        // Обычный живой финиш через время заезда после старта — не пачка.
        XCTAssertNil(s.lateFinisher(runTime: 7.40, at: burst.addingTimeInterval(7.6)))
    }

    func testTwoOnCourseInBurstIsMarkedAmbiguous() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "late2-\(UUID().uuidString)")!)
        let t0 = Date(timeIntervalSince1970: 1_796_418_000)
        s.started(1, at: t0); s.sensorStarted(at: t0.addingTimeInterval(1))
        s.started(2, at: t0.addingTimeInterval(4)); s.sensorStarted(at: t0.addingTimeInterval(5))
        s.noteLateLine(at: t0.addingTimeInterval(30))
        let late = s.lateFinisher(runTime: 10, at: t0.addingTimeInterval(30))
        XCTAssertEqual(late?.bib, 1)
        XCTAssertEqual(late?.ambiguous, true)
        // Финиш, который ещё не мог наступить ни у кого, — не запоздавший.
        XCTAssertNil(s.lateFinisher(runTime: 40, at: t0.addingTimeInterval(30)))
    }
}

/// Наблюдатель берёт список спортсменов у ведущего телефона (05.12.2026).
final class LeaderRosterTests: XCTestCase {
    private func store() -> RosterStore {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return RosterStore(defaults: UserDefaults(suiteName: "leader-\(UUID().uuidString)")!,
                           fileURL: dir.appendingPathComponent("rosters.json"))
    }
    private func a(_ bib: Int, _ last: String) -> Athlete {
        Athlete(bib: bib, lastName: last, firstName: "И", birthYear: 2014, gender: .male)
    }

    func testObserverTakesLeaderList() {
        let s = store()
        s.master.athletes = [a(1, "Свой"), a(2, "Свой")]
        let leader = [a(3, "Павловская"), a(1, "Прозорова"), a(2, "Зюзин")]
        XCTAssertTrue(s.adoptLeader(leader, today: [1, 3]))
        XCTAssertEqual(s.master.athletes.map(\.bib), [1, 2, 3])
        XCTAssertEqual(s.name(1), "Прозорова И")
        XCTAssertEqual(s.temporary.athletes.map(\.bib), [1, 3])
        XCTAssertEqual(s.source, .temporary)
        // Свой список сохранён один раз.
        XCTAssertEqual(s.saved.filter { $0.title == RosterStore.ownListTitle }.first?.athletes.map(\.lastName), ["Свой", "Свой"])
        // Тот же список ещё раз — ничего не меняется, копии не копятся.
        XCTAssertFalse(s.adoptLeader(leader, today: [1, 3]))
        XCTAssertTrue(s.adoptLeader(leader + [a(4, "Новый")], today: [1, 3, 4]))
        XCTAssertEqual(s.saved.filter { $0.title == RosterStore.ownListTitle }.count, 1)
        XCTAssertEqual(s.saved.first { $0.title == RosterStore.ownListTitle }?.athletes.map(\.lastName), ["Свой", "Свой"])
        XCTAssertFalse(s.adoptLeader([], today: []))
    }

    func testLeaderListIncludesActiveExtras() {
        let s = store()
        s.master.athletes = [a(1, "А")]
        s.temporary.athletes = [a(1, "А"), a(7, "Новенький")]
        XCTAssertEqual(s.leaderList.map(\.bib), [1, 7])
    }

    /// Прежняя версия приложения шлёт сессию без списка — читается, список пустой.
    func testPayloadWithoutRosterStillDecodes() {
        let p = CoachSessionPayload(title: "Т", coach: "", updated: Date(), results: [], onCourse: [],
                                    conditions: TrainingConditions(), competition: nil)
        var obj = try! JSONSerialization.jsonObject(with: CoachSessionPayload.encode(p)) as! [String: Any]
        obj["roster"] = nil; obj["today"] = nil
        let back = CoachSessionPayload.decode(try! JSONSerialization.data(withJSONObject: obj))
        XCTAssertNotNil(back)
        XCTAssertNil(back?.roster)
        var q = p
        q.roster = [a(5, "Б")]; q.today = [5]
        XCTAssertEqual(CoachSessionPayload.decode(CoachSessionPayload.encode(q))?.roster?.first?.bib, 5)
    }
}

/// Табло системы: настройка, перенос прежней галочки, запоминание адресов датчиков (06.12.2026).
final class ScoreboardTests: XCTestCase {
    private func defaults() -> UserDefaults { UserDefaults(suiteName: "board-\(UUID().uuidString)")! }

    func testStoredPlaceAndLegacyToggle() {
        let d = defaults()
        XCTAssertEqual(ScoreboardPlace.stored(d), ScoreboardPlace.none)
        d.set(true, forKey: SettingKey.board)
        XCTAssertEqual(ScoreboardPlace.stored(d), .finish)
        d.set(ScoreboardPlace.start.rawValue, forKey: ScoreboardPlace.storageKey)
        XCTAssertEqual(ScoreboardPlace.stored(d), .start)
        XCTAssertEqual(ScoreboardPlace.finish.command, "#b1")
        XCTAssertEqual(ScoreboardPlace.none.command, "#b0")
    }

    func testMatchesSensorBoard() {
        XCTAssertEqual(ScoreboardPlace.matches(.finish, sensorBoard: 1), true)
        XCTAssertEqual(ScoreboardPlace.matches(.none, sensorBoard: 1), false)
        XCTAssertNil(ScoreboardPlace.matches(.finish, sensorBoard: nil))
    }

    func testLearnSensorAddresses() {
        let start = SensorConfig.parse("z: !=0115_i=1-2_ver=3.3_b=1")!
        let finish = SensorConfig.parse("z: !=0115_i=2-2_ver=3.3_b=1")!
        XCTAssertEqual(SensorAddresses.learn(target: "00:21:13:01:84:65", config: start).start, "00:21:13:01:84:65")
        XCTAssertEqual(SensorAddresses.learn(target: "00:21:13:01:6d:a4", config: finish).finish, "00:21:13:01:6D:A4")
        // По имени HC-06 адрес не запоминается — их может быть несколько.
        XCTAssertNil(SensorAddresses.learn(target: "HC-06", config: start).start)
        let d = defaults()
        SensorAddresses.remember(target: "00:21:13:01:84:65", config: start, in: d)
        SensorAddresses.remember(target: "00:21:13:01:6D:A4", config: finish, in: d)
        XCTAssertEqual(d.string(forKey: SensorAddresses.finishKey), "00:21:13:01:6D:A4")
        // Датчики поменяли местами: бывший финиш стал стартом — запись о финише с этим адресом стирается.
        SensorAddresses.remember(target: "00:21:13:01:6D:A4", config: start, in: d)
        XCTAssertEqual(d.string(forKey: SensorAddresses.startKey), "00:21:13:01:6D:A4")
        XCTAssertNil(d.string(forKey: SensorAddresses.finishKey))
    }

    // MARK: - 07.12.2026: пробный заезд, роли датчиков, заряд, цель, FIS XML, страница родителей, оформление

    func testSnowAppearanceIsLight() {
        XCTAssertEqual(Appearance.snow.colorScheme, .light)
        XCTAssertEqual(Appearance.allCases.count, 4)
    }

    func testBatteryForecast() throws {
        var f = BatteryForecast()
        let t0 = Date(timeIntervalSince1970: 1_000_000)
        // 10 % за 30 минут → 20 %/ч; с 70 % до 5 % — 3,25 ч.
        for i in 0...6 { f.record("bridge", percent: 80 - Double(i) * 10.0 / 6.0, charging: false, at: t0.addingTimeInterval(Double(i) * 300)) }
        let h = try XCTUnwrap(f.hoursLeft("bridge"))
        XCTAssertEqual(h, 3.25, accuracy: 0.05)
        XCTAssertNotNil(f.text("bridge", now: t0))
        // Мало времени — прогноза нет; на зарядке — тоже.
        var g = BatteryForecast()
        g.record("phone", percent: 90, charging: false, at: t0)
        g.record("phone", percent: 85, charging: false, at: t0.addingTimeInterval(120))
        XCTAssertNil(g.hoursLeft("phone"))
        f.record("bridge", percent: 60, charging: true, at: t0.addingTimeInterval(4000))
        XCTAssertNil(f.hoursLeft("bridge"))
    }

    func testSensorNamesAndRoles() {
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        d.set("00:21:13:01:84:65", forKey: SensorAddresses.startKey)
        d.set("00:21:13:01:6D:A4", forKey: SensorAddresses.finishKey)
        XCTAssertEqual(SensorAddresses.name("00:21:13:01:84:65", in: d), "Старт · 84:65")
        XCTAssertEqual(SensorAddresses.name("00:21:13:01:6d:a4", in: d), "Финиш · 6D:A4")
        XCTAssertEqual(SensorAddresses.name("00:21:13:01:11:22", in: d), "11:22")
        var c = SensorConfig(); c.number = 2; c.total = 2
        XCTAssertNotNil(SensorAddresses.roleProblem(config: c))   // мост на «финишном» — старт не засечётся
        c.number = 1
        XCTAssertNil(SensorAddresses.roleProblem(config: c))
        XCTAssertNil(SensorAddresses.roleProblem(config: nil))
    }

    func testTrialRunKeepsLinesOutOfProtocol() {
        let t = TrialRun()
        XCTAssertFalse(t.consume("Start 1: 26/12/07 10-00-00"))   // не активен — строки идут в протокол
        t.armForTest()
        XCTAssertTrue(t.consume("Start 1: 26/12/07 10-00-00"))
        XCTAssertTrue(t.consume("Fin: 00-00-12-34"))
        XCTAssertEqual(t.phase, .done(12.34))
        XCTAssertTrue(t.covers(text: "Fin: 00-00-12-34", at: Date()))
        XCTAssertFalse(t.covers(text: "Fin: 00-00-15-00", at: Date()))
        // Пульт сообщил тот же финиш своим событием «F 0 …» — тоже пробный заезд, не результат (07.12.2026).
        XCTAssertTrue(t.coversPult(bib: 0, result: "0:12.34"))
        XCTAssertFalse(t.coversPult(bib: 0, result: "0:15.00"))
        XCTAssertFalse(t.coversPult(bib: 7, result: "0:12.34"))   // у пульта был спортсмен — настоящий финиш
        let early = TrialRun()
        early.armForTest()
        XCTAssertTrue(early.coversPult(bib: 0, result: "0:12.34"))   // событие пульта пришло раньше строки датчика
        XCTAssertFalse(TrialRun().coversPult(bib: 0, result: "0:12.34"))   // пробного заезда не было
        XCTAssertFalse(TrialRun.verdict(0.25).ok)   // финиш сработал сам (06.12.2026)
        XCTAssertTrue(TrialRun.verdict(12.34).ok)
    }

    func testRunComparisonAndGoal() {
        let t0 = Date(timeIntervalSince1970: 2_000_000)
        let today1 = RaceResult(date: t0, athlete: 7, mode: "Лыжи", text: "1:00.98")
        let demo = RaceResult(date: t0.addingTimeInterval(10), athlete: 7, mode: "Лыжи", text: "50.00", demo: true)
        let now = RaceResult(date: t0.addingTimeInterval(100), athlete: 7, mode: "Лыжи", text: "1:01.28")
        let notes = RunComparison.notes(for: now, all: [today1, demo, now], goal: 61.5)
        XCTAssertEqual(notes.count, 2)
        XCTAssertFalse(notes[0].good)                       // +0.30 к лучшей в тренировке (демо не в счёт)
        XCTAssertTrue(notes[0].text.contains("0.30"))
        XCTAssertTrue(notes[1].good)                        // цель 1:01.50 выполнена
        let better = RaceResult(date: t0.addingTimeInterval(200), athlete: 7, mode: "Лыжи", text: "1:00.50")
        XCTAssertTrue(RunComparison.notes(for: better, all: [today1, now, better], goal: nil)[0].good)
        // Вчерашнее время на другой трассе не сравнивается.
        let yesterday = RaceResult(date: t0.addingTimeInterval(-86_400), athlete: 7, mode: "Лыжи", text: "55.00")
        XCTAssertNil(RunComparison.bestToday(before: today1, in: [yesterday, today1]))
        XCTAssertFalse(RunComparison.sameTraining(yesterday, today1))
        // Цель — на день (явно `on:`); без него — на идущую тренировку.
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        AthleteGoals.set(7, 61.5, on: t0, d)
        XCTAssertEqual(AthleteGoals.goal(7, on: t0, d), 61.5)
        XCTAssertNil(AthleteGoals.goal(7, on: t0.addingTimeInterval(86_400), d))
        XCTAssertEqual(GoalEditor.parse("1:01.50") ?? 0, 61.5, accuracy: 0.001)
        XCTAssertEqual(GoalEditor.parse("61,5") ?? 0, 61.5, accuracy: 0.001)
        XCTAssertNil(GoalEditor.parse("abc"))
    }

    func testFISXMLExport() {
        let t0 = Date(timeIntervalSince1970: 1_796_600_000)
        let a = Athlete(bib: 5, lastName: "Орлов", firstName: "Иван", birthYear: 2015, gender: .male)
        let items = [RaceResult(date: t0, athlete: 5, mode: "Лыжи", text: "55.87", info: a),
                     RaceResult(date: t0.addingTimeInterval(60), athlete: 5, mode: "Лыжи", text: "54.11", info: a),
                     RaceResult(date: t0.addingTimeInterval(120), athlete: 6, mode: "Лыжи", text: "DNF")]
        let xml = FISXMLExport.make(TrainingStats(items), header: .init(date: t0), bySum: true)
        XCTAssertTrue(xml.contains("<Fisresults>"))
        XCTAssertTrue(xml.contains("<Lastname>ОРЛОВ</Lastname>"))
        XCTAssertTrue(xml.contains("<Totaltime>1:49.98</Totaltime>"))
        XCTAssertTrue(xml.contains("<AL_notranked Status=\"DNF\">"))
        XCTAssertTrue(xml.contains("<Season>2027</Season>"))   // декабрь 2026 — сезон 2027
        XCTAssertEqual(FISXMLExport.e("A&B<"), "A&amp;B&lt;")
    }

    /// FIS XML строится по времени до сотых: 31,481 и 31,489 — одно место, как в протоколе соревнования (08.12.2026).
    func testFISXMLTiesByHundredths() {
        let t0 = Date(timeIntervalSince1970: 1_796_600_000)
        var a = RaceResult(date: t0, athlete: 5, mode: "Лыжи", text: "31.489"); a.manual = true
        var b = RaceResult(date: t0.addingTimeInterval(60), athlete: 6, mode: "Лыжи", text: "31.481"); b.manual = true
        let xml = FISXMLExport.make(TrainingStats([a, b], fis: true), header: .init(date: t0), bySum: false)
        XCTAssertEqual(xml.components(separatedBy: "<Rank>1</Rank>").count - 1, 2)
        XCTAssertFalse(xml.contains("<Rank>2</Rank>"))
    }

    /// Мост 2.8: «@ts <мс>» перед строкой датчика — задержка доставки считается от самой быстрой строки (08.12.2026).
    func testBridgeLineDelay() {
        XCTAssertEqual(BridgeMessage.parse("@ts 123456"), .stamp(123456))
        XCTAssertEqual(BridgeMessage.parse("@ts x"), .other("@ts x"))
        XCTAssertEqual(LineSplitter.splitGluedBridgeLine("Fin: 00-00-31-48@ts 5000"), ["Fin: 00-00-31-48", "@ts 5000"])
        var d = BridgeLineDelay()
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        // Строки приходят через 0,2 с после моста, одна — застряла на 4,5 с.
        XCTAssertEqual(d.lineArrived(at: t0), 0)                       // без отметки — 0, как со старым мостом
        d.stamp(ms: 10_000, at: t0.addingTimeInterval(0.2)); XCTAssertEqual(d.lineArrived(at: t0.addingTimeInterval(0.2)), 0, accuracy: 1e-6)
        d.stamp(ms: 40_000, at: t0.addingTimeInterval(30.3)); XCTAssertEqual(d.lineArrived(at: t0.addingTimeInterval(30.3)), 0.1, accuracy: 1e-6)
        d.stamp(ms: 70_000, at: t0.addingTimeInterval(64.7)); XCTAssertEqual(d.lineArrived(at: t0.addingTimeInterval(64.7)), 4.5, accuracy: 1e-6)
        d.stamp(ms: 80_000, at: t0.addingTimeInterval(70.15)); XCTAssertEqual(d.lineArrived(at: t0.addingTimeInterval(70.15)), 0, accuracy: 1e-6)
        // Телефон 2 с разбирал пачку журнала между отметкой и строкой — отметка всё равно её (аудит «после обрыва»):
        // строка пришла на мост на 1,85 с раньше, чем её разобрал телефон. Раньше при паузе больше 1 с — 0.
        d.stamp(ms: 90_000, at: t0.addingTimeInterval(80)); XCTAssertEqual(d.lineArrived(at: t0.addingTimeInterval(82)), 1.85, accuracy: 1e-6)
        // Отметка, пролежавшая больше минуты, — не от этой строки.
        d.stamp(ms: 95_000, at: t0.addingTimeInterval(85)); XCTAssertEqual(d.lineArrived(at: t0.addingTimeInterval(146)), 0)
        // Мост перезапустился (часы с нуля) — история сброшена, задержка не выдумывается.
        d.stamp(ms: 1_000, at: t0.addingTimeInterval(100)); XCTAssertEqual(d.lineArrived(at: t0.addingTimeInterval(100)), 0)
    }

    /// Аудит 08.12.2026: опора задержки хранилась без имени моста. Запасной мост, включённый на 2 минуты позже
    /// основного, давал «задержку» 120 с у строк без задержки, и оценка считалась надёжной. Теперь опора — для
    /// «адрес#номер включения» и возвращается после подключения, только когда мост назвал себя тем же.
    func testBridgeLineDelayBoundToBridge() {
        let suite = "delay-\(UUID().uuidString)"
        let ud = UserDefaults(suiteName: suite)!
        defer { ud.removePersistentDomain(forName: suite) }
        let t0 = Date().addingTimeInterval(-600)
        func line(_ d: inout BridgeLineDelay, ms: Double, at t: Date) -> TimeInterval {
            d.stamp(ms: UInt64(ms * 1000), at: t); return d.lineArrived(at: t)
        }
        // Основной мост AA, включение 7: две строки без задержки — опора подтверждена.
        var d = BridgeLineDelay(defaults: ud)
        d.connected(); d.identified("AA#7", at: t0)
        XCTAssertEqual(line(&d, ms: 300, at: t0), 0, accuracy: 1e-6)
        XCTAssertEqual(line(&d, ms: 310, at: t0.addingTimeInterval(10)), 0, accuracy: 1e-6)
        XCTAssertTrue(d.lastTrusted)

        // Перезапуск приложения, тот же мост: первая строка пришла пачкой после рывка (9 с) — опора прежняя.
        var same = BridgeLineDelay(defaults: ud)
        same.connected(); same.identified("AA#7")
        let t1 = t0.addingTimeInterval(400)
        XCTAssertEqual(line(&same, ms: 300 + 400 - 9, at: t1), 9, accuracy: 1e-3)
        XCTAssertTrue(same.lastTrusted)

        // Запасной мост BB, включён на 2 минуты позже основного; строки без задержки.
        var spare = BridgeLineDelay(defaults: ud)
        spare.connected()
        let t2 = t0.addingTimeInterval(500)
        let up = 300 + 500 - 120.0
        XCTAssertEqual(line(&spare, ms: up, at: t2), 0, accuracy: 1e-6)            // ещё не назвал себя: только свежие строки
        XCTAssertFalse(spare.lastTrusted)
        spare.identified("BB#3", at: t2)
        XCTAssertEqual(line(&spare, ms: up + 15, at: t2.addingTimeInterval(15)), 0, accuracy: 1e-6)
        XCTAssertTrue(spare.lastTrusted)
        // Две строки одной пачкой (рывок Wi-Fi) опору не подтверждают.
        var burst = BridgeLineDelay()
        XCTAssertEqual(line(&burst, ms: 100, at: t2), 0, accuracy: 1e-6)
        XCTAssertEqual(line(&burst, ms: 100.5, at: t2.addingTimeInterval(0.1)), 0, accuracy: 0.5)
        XCTAssertFalse(burst.lastTrusted)

        // Основной мост перезагрузился (включение 8), приложение не перезапускали: прежняя опора не годится.
        var rebooted = BridgeLineDelay(defaults: ud)
        rebooted.connected(); rebooted.identified("AA#7", at: t0)
        _ = line(&rebooted, ms: 320, at: t0.addingTimeInterval(20))
        rebooted.connected(); rebooted.identified("AA#8", at: t0.addingTimeInterval(200))
        XCTAssertEqual(line(&rebooted, ms: 600, at: t0.addingTimeInterval(200)), 0, accuracy: 1e-6)
        XCTAssertFalse(rebooted.lastTrusted)

        // Новый мост назвал себя, а приложение закрыли до его первой строки (аудит 09.12.2026): после запуска опора
        // основного моста не должна считаться опорой нового — его строки без задержки дают 0, а не 60 с.
        let suite2 = "delay-\(UUID().uuidString)"
        let ud2 = UserDefaults(suiteName: suite2)!
        defer { ud2.removePersistentDomain(forName: suite2) }
        var main = BridgeLineDelay(defaults: ud2)
        main.connected(); main.identified("AA#7", at: t0)
        _ = line(&main, ms: 300, at: t0); _ = line(&main, ms: 310, at: t0.addingTimeInterval(10))
        var other = BridgeLineDelay(defaults: ud2)
        other.connected(); other.identified("CC#1", at: t0.addingTimeInterval(30))   // строк ещё не было — приложение закрыто
        XCTAssertEqual(ud2.string(forKey: "bridgeDelay.boot"), "AA#7")   // сохранённая опора по-прежнему подписана своим мостом
        var relaunched = BridgeLineDelay(defaults: ud2)
        relaunched.connected(); relaunched.identified("CC#1", at: t0.addingTimeInterval(40))
        XCTAssertEqual(line(&relaunched, ms: 300 + 40 - 60, at: t0.addingTimeInterval(40)), 0, accuracy: 1e-6)
        XCTAssertFalse(relaunched.lastTrusted)

        XCTAssertEqual(BridgeDiag.boot("diag ver 2.9 08.12.2026 boards 2 up 812 boot 45 reset питание"), 45)
        XCTAssertNil(BridgeDiag.boot("diag ver 2.9 up 812"))
        XCTAssertNil(BridgeDiag.boot("пароль установлен boot 4"))
    }

    /// Стартовый список в пульт (08.12.2026): порядок списка, без повторов, № 999 и тех, кто на трассе;
    /// при добавлении — без стоящих в очереди и не больше, чем поместится; команды по 40 номеров.
    /// Прогон 08.12 (40 прогонов): версия «2.10» как дробь — 2.1, и новый пульт считался бы старым.
    func testPultVersionComparedByParts() {
        XCTAssertTrue(BLEManager.versionAtLeast("2.2 08.12.2026", 2, 2))
        XCTAssertTrue(BLEManager.versionAtLeast("2.10 01.02.2027", 2, 2))
        XCTAssertTrue(BLEManager.versionAtLeast("3.0", 2, 2))
        XCTAssertFalse(BLEManager.versionAtLeast("2.1 20.11.2026", 2, 2))
        XCTAssertFalse(BLEManager.versionAtLeast("1.9", 2, 2))
        XCTAssertFalse(BLEManager.versionAtLeast(nil, 2, 2))
        XCTAssertFalse(BLEManager.versionAtLeast("пульт", 2, 2))
    }

    func testPultStartList() {
        XCTAssertEqual(BLEManager.pultStartList([5, 3, 5, 999, 7, 0, 9], replace: false, queue: [3], onCourse: [7]), [5, 9])
        XCTAssertEqual(BLEManager.pultStartList([5, 3, 7], replace: true, queue: [3], onCourse: [7]), [5, 3])
        let many = Array(1...100)
        XCTAssertEqual(BLEManager.pultStartList(many, replace: true, queue: [], onCourse: []).count, 60)
        XCTAssertEqual(BLEManager.pultStartList(many, replace: false, queue: Array(200..<250), onCourse: []).count, 10)
        let cmds = BLEManager.pultListCommands(Array(1...45), replace: true)
        XCTAssertEqual(cmds.count, 2)
        XCTAssertTrue(cmds[0].hasPrefix("@pult L r 1 2 "))
        XCTAssertEqual(cmds[1], "@pult L a 41 42 43 44 45")
        XCTAssertEqual(BLEManager.pultListCommands([4, 8], replace: false), ["@pult L a 4 8"])
        XCTAssertLessThan(cmds[0].count, 240)
    }

    /// Аудит «после обрыва», 08.12.2026: пульт присылает, кто у него на трассе («K»).
    func testPultCourseEvent() {
        XCTAssertEqual(PultEvent.parse("K 7:12 12:5"), .course([PultQueueItem(bib: 7, seconds: 12), PultQueueItem(bib: 12, seconds: 5)]))
        XCTAssertEqual(PultEvent.parse("K"), .course([]))
        XCTAssertEqual(PultEvent.parse("K x:1 7:-1 0:3 5"), .course([]))
        XCTAssertEqual(BLEManager.pultCourseCommand([(bib: 7, seconds: 12)]), "@pult O 7:12")
        // Сообщение по радио — до 240 байт: длинный список укорачивается с ранних, записи не режутся посередине.
        let long = (1...30).map { (bib: 900 + $0, seconds: 10_000 + $0) }
        let cmd = BLEManager.pultCourseCommand(long)
        XCTAssertLessThanOrEqual(cmd.count, 210)
        XCTAssertTrue(cmd.hasSuffix("930:10030"))
        XCTAssertTrue(cmd.dropFirst("@pult O ".count).split(separator: " ").allSatisfy { $0.split(separator: ":").count == 2 })
        XCTAssertEqual(PultEvent.parse("O 12"), .other("трасса пульта полна — № 012 убран из его списка"))
    }

    /// № 999 — номер пробного заезда: «следующий номер» его не предлагает (08.12.2026).
    func testTrialBibIsReserved() {
        let session = RaceSession(defaults: UserDefaults(suiteName: UUID().uuidString)!)
        XCTAssertEqual(TrialRun.bib, 999)
        session.nextBib = 999
        XCTAssertEqual(session.nextBib, 998)
        session.started(998)
        XCTAssertEqual(session.nextBib, 998)
    }

    /// Отказ датчика относится к пульту, только если команда пульта — последняя и свежая; очистку трассы пульта
    /// не шлём, пока мост держит канал за пультом (08.12.2026).
    func testPultCommandRefusalAndChannel() {
        let now = Date()
        XCTAssertTrue(BLEManager.refusalIsPults(pult: ("#T", now.addingTimeInterval(-1)), phone: nil, now: now))
        XCTAssertTrue(BLEManager.refusalIsPults(pult: ("#n005", now.addingTimeInterval(-1)), phone: ("?z", now.addingTimeInterval(-3)), now: now))
        XCTAssertFalse(BLEManager.refusalIsPults(pult: ("#T", now.addingTimeInterval(-2)), phone: ("#T", now.addingTimeInterval(-1)), now: now))
        XCTAssertFalse(BLEManager.refusalIsPults(pult: ("#T", now.addingTimeInterval(-5)), phone: nil, now: now))
        XCTAssertFalse(BLEManager.refusalIsPults(pult: ("#c", now.addingTimeInterval(-1)), phone: nil, now: now))
        XCTAssertTrue(BLEManager.pultHoldsChannel(("#T", now.addingTimeInterval(-1)), now: now))
        XCTAssertFalse(BLEManager.pultHoldsChannel(("#T", now.addingTimeInterval(-2)), now: now))
        XCTAssertFalse(BLEManager.pultHoldsChannel(nil, now: now))
    }

    func testLiveAthletesForParents() {
        let cal = Calendar.current
        let today = cal.date(bySettingHour: 12, minute: 0, second: 0, of: Date())!
        let past = cal.date(byAdding: .day, value: -7, to: today)!
        let p3 = Athlete(bib: 3, lastName: "Петров", firstName: "Пётр", birthYear: 2014, gender: .male)
        let p4 = Athlete(bib: 4, lastName: "Орлов", firstName: "Иван", birthYear: 2014, gender: .male)
        let p9 = Athlete(bib: 9, lastName: "Старший", firstName: "Олег", birthYear: 2011, gender: .male)
        let items = [RaceResult(date: past, athlete: 3, mode: "Лыжи", text: "40.00", info: p3),
                     RaceResult(date: past, athlete: 4, mode: "Лыжи", text: "38.00", info: p4),
                     RaceResult(date: past, athlete: 9, mode: "Лыжи", text: "35.00", info: p9),
                     RaceResult(date: today, athlete: 3, mode: "Лыжи", text: "38.50", info: p3),
                     RaceResult(date: today.addingTimeInterval(60), athlete: 3, mode: "Лыжи", text: "38.00", info: p3),
                     RaceResult(date: today.addingTimeInterval(120), athlete: 4, mode: "Лыжи", text: "38.00", info: p4),
                     RaceResult(date: today.addingTimeInterval(180), athlete: 9, mode: "Лыжи", text: "34.00", info: p9)]
        let current = Array(items.suffix(4))
        // Тренер ориентир не выбирал — ровесник (2014), а не самый быстрый (2011).
        let list = LiveAthlete.build(current: current, all: items, onCourse: [], name: { _ in nil }, benchmarks: [:])
        let me = try! XCTUnwrap(list.first { $0.bib == "003" })
        XCTAssertEqual(me.finishes, 2)
        XCTAssertEqual(me.best, "38.00")
        XCTAssertEqual(me.ref, "004")
        XCTAssertEqual(me.year, 2014)
        XCTAssertEqual(me.season, [5.3, 0.0])             // 40.00 к 38.00 — +5,3 %; сегодня наравне
        XCTAssertEqual(me.dayTimes, [40.0, 38.0])
        // Тренер выбрал ориентиром старшего — отставание считается от него.
        let vsOlder = LiveAthlete.build(current: current, all: items, onCourse: [], name: { _ in nil }, benchmarks: [3: 9])
        XCTAssertEqual(vsOlder.first { $0.bib == "003" }?.season, [14.3, 11.8])
        XCTAssertTrue(LivePage.html.contains("sbl.mine"))
        XCTAssertTrue(LivePage.html.contains("sbl.ref."))
        XCTAssertFalse(LivePage.html.contains("__OK__"))
    }

    func testAthleteBenchmarkStorageAndGaps() {
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        AthleteBenchmark.set(5, 7, d)
        AthleteBenchmark.set(6, 6, d)                      // сам с собой — не ориентир
        XCTAssertEqual(AthleteBenchmark.ref(5, d), 7)
        XCTAssertNil(AthleteBenchmark.ref(6, d))
        let g = AthleteBenchmark.gaps(mine: ["2026-12-01": 50, "2026-12-03": 48], ref: ["2026-12-01": 49, "2026-12-02": 47])
        XCTAssertEqual(g.count, 1)                          // общий только один день
        XCTAssertEqual(g[0].gap, (50.0 / 49.0 - 1) * 100, accuracy: 0.001)
    }

    func testHelpHintsPointToRealSteps() {
        for title in ["Стартовая калитка", "Штатное табло системы", "Главное", "Установите пароль",
                      "Ведущий телефон", "Оператор и наблюдатели", "Стартовый список в пульт",
                      "Системный пароль владельца"] {
            XCTAssertNotNil(Guides.step(title), title)
        }
    }

    func testSettingsByMomentCoverEveryTopic() {
        let all = SettingsTopic.before + SettingsTopic.during + SettingsTopic.after
        XCTAssertEqual(Set(all), Set(SettingsTopic.allCases))
        XCTAssertEqual(all.count, SettingsTopic.allCases.count)
    }
    // 07.12.2026: четыре вкладки — сезон по общим дням, переход на «Тренировку».
    func testSeasonSeriesUsesOnlyCommonDays() {
        let cal = Calendar.current
        let d1 = cal.date(bySettingHour: 12, minute: 0, second: 0, of: Date())!
        let d0 = cal.date(byAdding: .day, value: -3, to: d1)!
        let items = [RaceResult(date: d0, athlete: 3, mode: "Лыжи", text: "40.00"),
                     RaceResult(date: d0, athlete: 4, mode: "Лыжи", text: "38.00"),
                     RaceResult(date: d1, athlete: 3, mode: "Лыжи", text: "39.00"),
                     RaceResult(date: d1.addingTimeInterval(60), athlete: 3, mode: "Лыжи", text: "38.00"),
                     RaceResult(date: d1, athlete: 4, mode: "Сноуборд", text: "30.00")]   // другой режим — не общий день
        let s = SeasonSeries.compute(bib: 3, all: items, years: [3: 2014, 4: 2014], benchmark: nil)
        XCTAssertEqual(s.ref, 4)
        XCTAssertEqual(s.gaps.count, 1)
        XCTAssertEqual(s.gaps[0].gap, (40.0 / 38.0 - 1) * 100, accuracy: 0.001)
        XCTAssertEqual(SeasonSeries.dayLabel("2026-11-12|Лыжи"), "12.11")
        XCTAssertEqual(SeasonSeries.perDay(items)[3]?.count, 2)
    }

    /// 09.12.2026: в демо сравнение с ориентиром работает по демо-результатам, пока настоящих нет; настоящие их вытесняют.
    func testSeasonSeriesFallsBackToDemoOnlyWithoutRealResults() {
        let d = Calendar.current.date(bySettingHour: 12, minute: 0, second: 0, of: Date())!
        var demo = [RaceResult(date: d, athlete: 3, mode: "Лыжи", text: "31.00", demo: true),
                    RaceResult(date: d, athlete: 7, mode: "Лыжи", text: "30.00", demo: true)]
        let real = SeasonSeries.perDay(demo), demoDays = SeasonSeries.perDay(demo, demo: true)
        XCTAssertNil(real[3])
        let pick = SeasonSeries.days(for: 3, real: real, demo: demoDays)
        XCTAssertTrue(pick.isDemo)
        let s = SeasonSeries.compute(bib: 3, days: pick.days, years: [:], benchmark: 7)
        XCTAssertEqual(s.gaps.count, 1)
        XCTAssertEqual(s.gaps[0].gap, (31.0 / 30.0 - 1) * 100, accuracy: 0.001)
        demo.append(RaceResult(date: d.addingTimeInterval(-86400), athlete: 3, mode: "Лыжи", text: "32.00"))
        XCTAssertFalse(SeasonSeries.days(for: 3, real: SeasonSeries.perDay(demo), demo: SeasonSeries.perDay(demo, demo: true)).isDemo)
        // Настоящий результат есть только у другого спортсмена — демо всё равно больше не берётся ни у кого.
        XCTAssertFalse(SeasonSeries.days(for: 7, real: SeasonSeries.perDay(demo), demo: SeasonSeries.perDay(demo, demo: true)).isDemo)
    }

    // 09.12.2026, проверка: «сегодня» в карточке — у каждого спортсмена отдельно, без смешения видов, демо и тренировок.
    func testTodayAttemptsPerAthlete() {
        let cal = Calendar.current
        let now = cal.date(bySettingHour: 12, minute: 0, second: 0, of: Date())!
        let start = now.addingTimeInterval(-40 * 60)
        func r(_ min: Double, _ bib: Int, _ t: String, mode: String = "Лыжи", demo: Bool? = nil) -> RaceResult {
            RaceResult(date: now.addingTimeInterval(-min * 60), athlete: bib, mode: mode, text: t, demo: demo)
        }
        let items = [
            r(48, 3, "31.00", demo: true), r(30, 3, "30.50", demo: true),   // демо частью до начала, частью в тренировке
            r(45, 7, "29.00", demo: true), r(44, 7, "29.50", demo: true),   // демо целиком до начала
            r(10, 5, "33.00"),                                               // настоящий финиш в текущей тренировке
            r(200, 9, "28.00"), r(190, 9, "40.00", mode: "Сноуборд"),       // утренняя тренировка, последний — другой вид
            r(60 * 24 * 3, 11, "27.00"),                                     // три дня назад
        ]
        let t = TodayAttempts(items: items, trainingStart: start, trainingEnd: nil, now: now, calendar: cal)
        XCTAssertEqual(t.attempts[3]?.map(\.text), ["30.50"])            // есть в тренировке — только её попытки
        XCTAssertEqual(t.attempts[7]?.count, 2)                             // в тренировке нет — его попытки за сегодня
        XCTAssertEqual(t.attempts[9]?.map(\.text), ["40.00"])            // вид последнего заезда, без смешения видов
        XCTAssertNil(t.attempts[11])
        XCTAssertEqual(t.places[3], 1)
        XCTAssertEqual(t.places[5], 1)                                      // демо и настоящие — разные выборки
        XCTAssertEqual(t.places[7], 1)                                      // вне тренировки — свой рейтинг
        XCTAssertEqual(t.best(7), 29.0)
        // Тренировку не начинали: только сегодняшние, без истории.
        let none = TodayAttempts(items: items, trainingStart: .distantPast, trainingEnd: nil, now: now, calendar: cal)
        XCTAssertNil(none.attempts[11])
        XCTAssertEqual(none.attempts[3]?.count, 2)
        // Тренировка идёт со вчера: в «сегодня» только её сегодняшние попытки.
        let y = [r(60 * 22, 4, "29.00"), r(5, 4, "31.00")]
        let fromYesterday = TodayAttempts(items: y, trainingStart: now.addingTimeInterval(-86_400), trainingEnd: nil, now: now, calendar: cal)
        XCTAssertEqual(fromYesterday.attempts[4]?.map(\.text), ["31.00"])
        // Последний заезд — другой вид: лыжное время всё равно в лыжном рейтинге.
        let m = [r(30, 5, "28.00"), r(20, 5, "40.00", mode: "Сноуборд"), r(25, 6, "31.00")]
        let modes = TodayAttempts(items: m, trainingStart: start, trainingEnd: nil, now: now, calendar: cal)
        XCTAssertEqual(modes.places[6], 2)
        XCTAssertEqual(modes.places[5], 1)                                  // в сноуборде он один
        XCTAssertEqual(modes.attempts[5]?.map(\.text), ["40.00"])
        // Финиши после «Закончить» — отдельно от попыток до начала тренировки.
        let ended = [r(39, 8, "30.00"), r(5, 8, "35.00"), r(50, 10, "29.00")]
        let after = TodayAttempts(items: ended, trainingStart: start, trainingEnd: now.addingTimeInterval(-38 * 60), now: now, calendar: cal)
        XCTAssertEqual(after.attempts[8]?.map(\.text), ["30.00"])           // есть в тренировке
        XCTAssertEqual(after.places[10], 1)                                 // до начала — свой рейтинг
        // Ехал только до тренировки и после «Закончить» — показываются попытки той части, где был последний заезд.
        let both = [r(50, 12, "30.00"), r(10, 12, "32.00"), r(9, 13, "31.00")]
        let ba = TodayAttempts(items: both, trainingStart: start, trainingEnd: now.addingTimeInterval(-30 * 60), now: now, calendar: cal)
        XCTAssertEqual(ba.attempts[12]?.map(\.text), ["32.00"])
        XCTAssertEqual(ba.places[12], 2); XCTAssertEqual(ba.places[13], 1)
        // Последний заезд — DNF в другом виде: в карточке лыжное время, а не один DNF.
        let dnf = [r(30, 14, "28.00"), r(20, 14, "DNF", mode: "Сноуборд")]
        let d = TodayAttempts(items: dnf, trainingStart: start, trainingEnd: nil, now: now, calendar: cal)
        XCTAssertEqual(d.attempts[14]?.map(\.text), ["28.00"])
        XCTAssertEqual(d.best(14), 28.0)
        // Утром A, B, C ехали вне записанных тренировок, потом A — в текущей: его утреннее время в утреннем рейтинге.
        let morning = [r(200, 21, "30.00"), r(199, 22, "31.00"), r(198, 23, "32.00"), r(10, 21, "29.00")]
        let mm = TodayAttempts(items: morning, trainingStart: start, trainingEnd: nil, now: now, calendar: cal)
        XCTAssertEqual(mm.places[22], 2); XCTAssertEqual(mm.places[23], 3); XCTAssertEqual(mm.attempts[21]?.map(\.text), ["29.00"])
    }

    // 09.12.2026: за день несколько тренировок на разных склонах — их время не сравнивается.
    func testTodayAttemptsSeparateTrainingsOfDay() {
        let cal = Calendar.current
        let now = cal.date(bySettingHour: 19, minute: 0, second: 0, of: Date())!
        func at(_ h: Int, _ m: Int) -> Date { cal.date(bySettingHour: h, minute: m, second: 0, of: now)! }
        let morning = ResultsStore.TrainingSpan(start: at(9, 0), end: at(11, 0))
        let day = ResultsStore.TrainingSpan(start: at(13, 0), end: at(15, 0))
        let items = [
            RaceResult(date: at(9, 30), athlete: 1, mode: "Лыжи", text: "25.00"),    // утро: быстрый склон
            RaceResult(date: at(9, 40), athlete: 2, mode: "Лыжи", text: "26.00"),
            RaceResult(date: at(13, 30), athlete: 2, mode: "Лыжи", text: "40.00"),   // день: другой склон
            RaceResult(date: at(13, 40), athlete: 3, mode: "Лыжи", text: "41.00"),
            RaceResult(date: at(18, 30), athlete: 3, mode: "Лыжи", text: "35.00"),   // вечер: текущая
        ]
        let t = TodayAttempts(items: items, trainingStart: at(18, 0), trainingEnd: nil,
                              pastTrainings: [morning, day], now: now, calendar: cal)
        XCTAssertEqual(t.attempts[2]?.map(\.text), ["40.00"])        // только дневная, без утренней
        XCTAssertEqual(t.places[2], 1)                                 // в дневной быстрее №3 (41.00)
        XCTAssertEqual(t.attempts[1]?.map(\.text), ["25.00"])
        XCTAssertEqual(t.places[1], 1)                                 // утром — среди утренних
        XCTAssertEqual(t.attempts[3]?.map(\.text), ["35.00"])        // есть в текущей
        XCTAssertEqual(t.places[3], 1)
    }

    // 09.12.2026: одно правило «та же тренировка» везде — утром один склон, вечером другой.
    func testTrainingBoundsAcrossTheApp() {
        let cal = Calendar.current
        let base = cal.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_800_000_000))!
        func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let morning = ResultsStore.TrainingSpan(start: at(9), end: at(11))
        let b = TrainingBounds(past: [morning], currentStart: at(18), currentEnd: nil)
        XCTAssertEqual(b.key(at(10)), .training(at(9), day: base))
        XCTAssertEqual(b.key(at(19)), .training(at(18), day: base))
        XCTAssertEqual(b.key(at(8)), .outside(day: base, after: nil))
        XCTAssertEqual(b.key(at(12)), .outside(day: base, after: at(11)))
        XCTAssertEqual(b.key(at(30)), .training(at(18), day: base.addingTimeInterval(86_400)))   // идущая — но назавтра другой день
        XCTAssertFalse(b.same(at(19), at(30)))
        XCTAssertFalse(b.same(at(10), at(19)))
        XCTAssertEqual(TrainingBounds.none.key(at(10)), TrainingBounds.none.key(at(19)))   // без границ — по дню
        XCTAssertEqual(b.parts(of: base, in: [RaceResult(date: at(19), athlete: 1, mode: "Лыжи", text: "30.00"),
                                              RaceResult(date: at(10), athlete: 1, mode: "Лыжи", text: "30.00")]),
                       [.training(at(9), day: base), .training(at(18), day: base)])
        XCTAssertEqual(b.title(.training(at(9), day: base)), "Тренировка 9:00–11:00")
        XCTAssertEqual(b.title(.training(at(18), day: base)), "Тренировка с 18:00")
        XCTAssertTrue(b.seasonKey(at(10)).hasPrefix(b.seasonKey(at(9)).prefix(10)))
        XCTAssertNotEqual(b.seasonKey(at(10)), b.seasonKey(at(19)))
        // Финиш: «к лучшей в тренировке» — без утреннего времени.
        let am = RaceResult(date: at(10), athlete: 7, mode: "Лыжи", text: "25.00")
        let pm1 = RaceResult(date: at(18.5), athlete: 7, mode: "Лыжи", text: "40.00")
        let pm2 = RaceResult(date: at(19), athlete: 7, mode: "Лыжи", text: "39.00")
        XCTAssertEqual(RunComparison.bestToday(before: pm2, in: [am, pm1, pm2], bounds: b), 40.0)
        XCTAssertEqual(RunComparison.bestToday(before: pm2, in: [am, pm1, pm2]), 25.0)            // без границ — по дню
        XCTAssertTrue(RunComparison.notes(for: pm2, all: [am, pm1, pm2], goal: nil, bounds: b)[0].good)
        // Прогресс по сезону: утро и вечер — разные «дни» сравнения.
        let ref = [RaceResult(date: at(10), athlete: 8, mode: "Лыжи", text: "24.00"),
                   RaceResult(date: at(19), athlete: 8, mode: "Лыжи", text: "38.00")]
        let days = SeasonSeries.perDay([am, pm2] + ref, bounds: b)
        XCTAssertEqual(days[7]?.count, 2)
        let s = SeasonSeries.compute(bib: 7, days: days, years: [:], benchmark: 8)
        XCTAssertEqual(s.gaps.map { ($0.gap * 10).rounded() / 10 }, [4.2, 2.6])   // 25/24 и 39/38, не 25/38
        // Страница родителей — так же.
        let live = LiveAthlete.build(current: [pm2], all: [am, pm2] + ref, onCourse: [], name: { _ in nil },
                                     benchmarks: [7: 8], bounds: b)
        XCTAssertEqual(live.first { $0.bib == "007" }?.season, [4.2, 2.6])
        // Цель — на тренировку: новая тренировка — цели нет (проверяется по сегодняшнему дню).
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let today9 = cal.date(bySettingHour: 0, minute: 0, second: 1, of: Date())!
        d.set(today9, forKey: ResultsStore.trainingKey)
        AthleteGoals.set(7, 30, d)
        XCTAssertEqual(AthleteGoals.goal(7, d), 30)
        d.set(today9.addingTimeInterval(1), forKey: ResultsStore.trainingKey)
        XCTAssertNil(AthleteGoals.goal(7, d))
        // Полная копия переносит границы тренировок.
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
        store.mergeTrainings([morning, .init(start: at(13), end: at(15))])
        XCTAssertEqual(store.pastTrainings.count, 2)
        store.mergeTrainings([morning])
        XCTAssertEqual(store.pastTrainings.count, 2)
        store.startNewTraining(deletePrevious: false, now: at(18))
        XCTAssertEqual(store.trainingsForBackup(now: at(19)).last, .init(start: at(18), end: at(19)))
    }

    // 09.12.2026, 10 проверяющих: края правила «та же тренировка».
    private func day0(_ cal: Calendar = .current) -> Date {
        cal.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_800_000_000))!
    }
    private func tmpStore() -> ResultsStore {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
    }

    func testTrainingNotEndedSplitsByDay() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let b = TrainingBounds(past: [], currentStart: at(9), currentEnd: nil)
        XCTAssertFalse(b.same(at(10), at(34)))                       // забыли «Закончить» — назавтра другой день
        XCTAssertTrue(b.same(at(34), at(35)))
        let d1 = RaceResult(date: at(10), athlete: 1, mode: "Лыжи", text: "25.00")
        let d2 = RaceResult(date: at(34), athlete: 1, mode: "Лыжи", text: "40.00")
        XCTAssertNil(RunComparison.bestToday(before: d2, in: [d1, d2], bounds: b))
        XCTAssertNotEqual(b.seasonKey(at(34)).prefix(10), b.seasonKey(at(10)).prefix(10))   // день — свой
        XCTAssertEqual(SeasonSeries.perDay([d1, d2], bounds: b)[1]?.count, 2)
        XCTAssertTrue(b.title(b.key(at(34))).contains("."))          // «Тренировка с 08.12 9:00» — с датой
    }

    func testLongTrainingKeepsItsLastResults() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let long = ResultsStore.TrainingSpan(start: at(9), end: at(24 * 4 + 9))       // не закончили 4 дня
        let b = TrainingBounds(past: [long], currentStart: at(24 * 5), currentEnd: nil)
        XCTAssertEqual(b.key(at(24 * 4 + 8)).trainingStart, at(9))
        XCTAssertNil(b.key(at(24 * 4 + 10)).trainingStart)
    }

    func testOverlapsBoundariesAndMidnight() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        // Текущая — в приоритете над пересекающейся записанной.
        let cur = TrainingBounds(past: [.init(start: at(18.5), end: at(19.5))], currentStart: at(18), currentEnd: nil)
        XCTAssertEqual(cur.key(at(19)).trainingStart, at(18))
        // Две записанные пересекаются — позже начатая.
        let two = TrainingBounds(past: [.init(start: at(9), end: at(12)), .init(start: at(10), end: at(11))], currentStart: .distantPast, currentEnd: nil)
        XCTAssertEqual(two.key(at(10.5)).trainingStart, at(10))
        // Начало и конец входят в тренировку.
        let t = TrainingBounds(past: [.init(start: at(9), end: at(11)), .init(start: at(13), end: at(15))], currentStart: .distantPast, currentEnd: nil)
        XCTAssertEqual(t.key(at(9)).trainingStart, at(9))
        XCTAssertEqual(t.key(at(11)).trainingStart, at(9))
        XCTAssertEqual(t.key(at(16)), .outside(day: base, after: at(15)))
        XCTAssertFalse(t.same(at(12), at(16)))
        XCTAssertNotEqual(t.seasonKey(at(8)), t.seasonKey(at(12)))
        XCTAssertNil(t.span(t.key(at(12))))
        XCTAssertEqual(t.span(t.key(at(10)))?.end, at(11))
        XCTAssertNil(cur.span(cur.key(at(19)))?.end)                  // идущая — без конца
        // Через полночь: одна тренировка, но сравнение — в пределах дня.
        let night = TrainingBounds(past: [.init(start: at(22), end: at(25))], currentStart: .distantPast, currentEnd: nil)
        XCTAssertEqual(night.key(at(24.5)).trainingStart, at(22))
        XCTAssertFalse(night.same(at(23.5), at(24.5)))
        XCTAssertEqual(night.key(at(32)), .outside(day: base.addingTimeInterval(86_400), after: at(25)))
    }

    func testTrainingSpansBookkeeping() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        XCTAssertEqual(st.trainingsForBackup(), [])
        st.endTraining(now: at(10))                                   // без начатой — ничего
        XCTAssertNil(st.trainingEnd); XCTAssertTrue(st.pastTrainings.isEmpty)
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.endTraining(now: at(11))
        st.endTraining(now: at(12))                                   // повторно — конец прежний
        XCTAssertEqual(st.pastTrainings, [.init(start: at(9), end: at(11))])
        XCTAssertEqual(st.trainingsForBackup(now: at(12)), [.init(start: at(9), end: at(11))])   // без дубля
        // Часы ушли назад: конец не раньше начала, тренировка записана.
        st.startNewTraining(deletePrevious: false, now: at(13))
        st.endTraining(now: at(12.5))
        XCTAssertEqual(st.pastTrainings.last, .init(start: at(13), end: at(13)))
        // Копия: сортировка, продление той же, пропуск пересекающейся со своей, дубли во входе.
        st.mergeTrainings([.init(start: at(20), end: at(21)), .init(start: at(5), end: at(6)), .init(start: at(5), end: at(6))])
        XCTAssertEqual(st.pastTrainings.map(\.start), [at(5), at(9), at(13), at(20)])
        st.mergeTrainings([.init(start: at(20), end: at(22))])
        XCTAssertEqual(st.pastTrainings.last?.end, at(22))
        st.mergeTrainings([.init(start: at(9.1), end: at(10.9))])     // та же утренняя с другого телефона
        XCTAssertEqual(st.pastTrainings.count, 4)
        st.startNewTraining(deletePrevious: false, now: at(30))
        st.mergeTrainings([.init(start: at(31), end: at(32))])        // пересекается со своей идущей
        XCTAssertFalse(st.pastTrainings.contains { $0.start == at(31) })
        // Предел 1000 — остаются самые новые, после перезапуска — те же.
        st.mergeTrainings((0..<1100).map { i in .init(start: at(-2000 + Double(i)), end: at(-1999.5 + Double(i))) })
        XCTAssertEqual(st.pastTrainings.count, 1000)
        XCTAssertEqual(st.pastTrainings.first?.start, at(-2000 + 104))     // выброшены самые старые
        XCTAssertEqual(st.pastTrainings.last?.start, at(20))
    }

    func testTodayAttemptsDNFOnlyAndPerDayMin() {
        let cal = Calendar.current
        let now = cal.date(bySettingHour: 19, minute: 0, second: 0, of: Date())!
        func at(_ h: Int) -> Date { cal.date(bySettingHour: h, minute: 0, second: 0, of: now)! }
        let items = [RaceResult(date: at(10), athlete: 1, mode: "Лыжи", text: "30.00"),
                     RaceResult(date: at(18), athlete: 1, mode: "Лыжи", text: "DNF")]
        let t = TodayAttempts(items: items, trainingStart: at(17), trainingEnd: nil,
                              pastTrainings: [.init(start: at(9), end: at(11))], now: now, calendar: cal)
        XCTAssertEqual(t.attempts[1]?.map(\.text), ["30.00"])
        XCTAssertEqual(t.best(1), 30)
        let b = TrainingBounds(past: [], currentStart: at(17), currentEnd: nil)
        let two = [RaceResult(date: at(18), athlete: 2, mode: "Лыжи", text: "39.00"),
                   RaceResult(date: at(18) + 60, athlete: 2, mode: "Лыжи", text: "38.00")]
        XCTAssertEqual(SeasonSeries.perDay(two, bounds: b)[2]?.values.first, 38)
    }

    func testRunComparisonEdges() {
        let t0 = Date(timeIntervalSince1970: 2_000_000)
        func r(_ dt: Double, _ t: String, mode: String = "Лыжи", comp: UUID? = nil, demo: Bool? = nil) -> RaceResult {
            var x = RaceResult(date: t0.addingTimeInterval(dt), athlete: 7, mode: mode, text: t, demo: demo)
            x.competition = comp
            return x
        }
        let a = r(0, "30.00"), later = r(200, "29.00")
        XCTAssertNil(RunComparison.bestToday(before: a, in: [a, later]))                         // позже — не в счёт
        XCTAssertNil(RunComparison.bestToday(before: r(100, "31.00", comp: UUID()), in: [a]))   // соревнование
        XCTAssertNil(RunComparison.bestToday(before: r(100, "31.00", mode: "Сноуборд"), in: [a]))
        let demoRun = r(100, "26.00", demo: true)
        XCTAssertNil(RunComparison.bestToday(before: demoRun, in: [a, demoRun]))                 // демо — не с настоящим
        XCTAssertEqual(RunComparison.bestToday(before: r(150, "27.00", demo: true), in: [a, demoRun]), 26)
        let eq = RunComparison.notes(for: r(100, "30.00"), all: [a], goal: 30)
        XCTAssertFalse(eq[0].good)
        XCTAssertTrue(eq[1].good)                                                                  // ровно цель — выполнена
    }

    func testGoalsFollowTraining() {
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        defer { try? FileManager.default.removeItem(at: url) }
        let st = ResultsStore(fileURL: url, defaults: d)
        st.onTrainingStart = { AthleteGoals.adoptDayGoals(intoTrainingAt: $0, d) }   // как в приложении
        AthleteGoals.set(7, 31, d)                                   // до начала — на день
        st.startNewTraining(deletePrevious: false, now: Date())
        XCTAssertEqual(AthleteGoals.goal(7, d), 31)                  // перешла в тренировку
        AthleteGoals.set(7, 28, d)
        st.endTraining(now: Date())
        XCTAssertNil(AthleteGoals.goal(7, d))                        // после «Закончить» старая 31 не всплывает
        AthleteGoals.set(5, 0, d)
        XCTAssertNil(AthleteGoals.goal(5, d))
    }

    func testParentsSeparateModesAndDemo() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let items = [RaceResult(date: t0, athlete: 3, mode: "Лыжи", text: "40.00"),
                     RaceResult(date: t0 + 60, athlete: 3, mode: "Челнок", text: "12.00"),
                     RaceResult(date: t0 + 120, athlete: 4, mode: "Лыжи", text: "38.00"),
                     RaceResult(date: t0 + 180, athlete: 9, mode: "Лыжи", text: "20.00", demo: true)]
        let real = RaceResult.withoutDemoIfReal(items)
        XCTAssertEqual(real.count, 3)
        XCTAssertEqual(RaceResult.withoutDemoIfReal([items[3]]).count, 1)
        let live = LiveAthlete.build(current: real, all: items, onCourse: [], name: { _ in nil }, benchmarks: [3: 4])
        let me = live.first { $0.bib == "003" }
        XCTAssertEqual(me?.season, [5.3])                             // лыжи к лыжам, не челнок к лыжам
        XCTAssertEqual(me?.place, 1)                                  // последний вид — челнок, там он один
        XCTAssertEqual(me?.best, "12.00")
        XCTAssertEqual(live.first { $0.bib == "004" }?.place, 1)
        // 12 последних тренировок на странице.
        var many: [RaceResult] = []
        for i in 0..<14 { many.append(RaceResult(date: t0 + Double(i) * 86_400, athlete: 3, mode: "Лыжи", text: "40.00")) }
        let l2 = LiveAthlete.build(current: [many.last!], all: many, onCourse: [], name: { _ in nil }, benchmarks: [:])
        XCTAssertEqual(l2.first?.dayKeys.count, 12)
    }

    func testParentsBestTablePerMode() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let real = [RaceResult(date: t0, athlete: 3, mode: "Лыжи", text: "40.00"),
                    RaceResult(date: t0 + 60, athlete: 3, mode: "Челнок", text: "12.00"),
                    RaceResult(date: t0 + 120, athlete: 4, mode: "Лыжи", text: "38.00")]
        let tables = LiveSnapshot.trainingTables(real, now: t0)
        XCTAssertEqual(tables.filter { $0.title.hasPrefix("Лучшее время") }.count, 2)
        XCTAssertEqual(tables.first { $0.title == "Лучшее время · Лыжи" }?.rows.map { $0[1] }, ["004", "003"])
    }

    func testConditionsPerTrainingAndSharedToday() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        var legacy = TrainingConditions(); legacy.track = "старый"
        st.setConditions(legacy, for: at(8))                          // вне тренировок — на день
        st.startNewTraining(deletePrevious: false, now: at(9))
        XCTAssertEqual(st.conditions(for: at(9)).track, "")          // вариант «а»: в тренировку не переходят
        XCTAssertEqual(st.conditions(for: at(8)).track, "старый")
        var a = TrainingConditions(); a.track = "склон A"
        st.setConditions(a, for: at(9))
        st.endTraining(now: at(11))
        st.startNewTraining(deletePrevious: false, now: at(17))
        var b = TrainingConditions(); b.track = "склон B"
        st.setConditions(b, for: at(17))
        XCTAssertEqual(st.conditions(for: at(10)).track, "склон A")
        XCTAssertEqual(st.conditions(for: at(18)).track, "склон B")
        // Тренировку не начинали — другим видно только сегодняшнее.
        let fresh = tmpStore()
        fresh.addManual("30.00", athlete: 1, mode: "Лыжи", now: Date().addingTimeInterval(-3 * 86_400))
        fresh.addManual("31.00", athlete: 1, mode: "Лыжи")
        XCTAssertEqual(fresh.sharedItems().map(\.text), ["31.00"])
    }

    func testOldJournalRecordNotTaggedWithCompetition() {
        let st = tmpStore()
        let cid = UUID()
        st.startNewTraining(deletePrevious: false, now: Date())
        st.competitionTag = { cid }
        st.addManual("30.00", athlete: 12, mode: "Лыжи", now: Date().addingTimeInterval(-86_400))
        st.addManual("31.00", athlete: 12, mode: "Лыжи", now: Date().addingTimeInterval(1))
        XCTAssertNil(st.items.first { $0.text == "30.00" }?.competition)
        XCTAssertEqual(st.items.first { $0.text == "31.00" }?.run, 1)
    }

    // 09.12.2026, второй раунд проверки: недостающие тесты (мутации) и исправления раунда 3.
    // K14
    func testP01_horizonUsesLongestSpan() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let b = TrainingBounds(past: [.init(start: at(9), end: at(24 * 4 + 9)), .init(start: at(24 * 4 + 12), end: at(24 * 4 + 13))],
                               currentStart: .distantPast, currentEnd: nil)
        XCTAssertEqual(b.key(at(24 * 4 + 8)).trainingStart, at(9))
    }
    // S01, S03
    func testP02_spanAndTitleOfCurrent() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let run = TrainingBounds(past: [], currentStart: at(18), currentEnd: nil)
        XCTAssertEqual(run.span(run.key(at(19)))?.start, at(18))
        let ended = TrainingBounds(past: [], currentStart: at(9), currentEnd: at(11))
        XCTAssertEqual(ended.span(ended.key(at(10)))?.end, at(11))
        XCTAssertEqual(ended.title(ended.key(at(10))), "Тренировка 9:00–11:00")
    }
    // Q01, Q07
    func testP03_seasonKeyOrderAcrossMidnightAndSeconds() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let b = TrainingBounds(past: [.init(start: at(22), end: at(25)), .init(start: at(33), end: at(35))],
                               currentStart: .distantPast, currentEnd: nil)
        let k = [b.seasonKey(at(24.5)), b.seasonKey(at(26)), b.seasonKey(at(34))]
        XCTAssertEqual(k, k.sorted())
        let s = TrainingBounds(past: [.init(start: at(9), end: at(9) + 20), .init(start: at(9) + 30, end: at(10))],
                               currentStart: .distantPast, currentEnd: nil)
        XCTAssertNotEqual(s.seasonKey(at(9) + 10), s.seasonKey(at(9) + 40))
    }
    // X03
    func testP04_outsideTitle() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let t = TrainingBounds(past: [.init(start: at(9), end: at(11))], currentStart: .distantPast, currentEnd: nil)
        XCTAssertEqual(t.title(t.key(at(12))), "Вне тренировок, после 11:00")
        XCTAssertEqual(t.title(t.key(at(8))), "Вне тренировок")
    }
    // C02
    func testP05_conditionsOfTrainingSplitAtMidnight() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(22))
        var c = TrainingConditions(); c.track = "ночь"
        st.setConditions(c, for: at(22))
        XCTAssertEqual(st.conditions(for: at(23)).track, "ночь")
        XCTAssertEqual(st.conditions(for: at(25)).track, "")          // за полночь — другой день, свои условия
    }
    // E01
    func testP06_startOverRunningWithClockBack() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(13))
        st.startNewTraining(deletePrevious: false, now: at(12.5))
        XCTAssertEqual(st.pastTrainings.last, .init(start: at(13), end: at(13)))
    }
    // G02, G07, G09
    func testP07_mergeNoShrinkNoNegativeSorted() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.mergeTrainings([.init(start: at(20), end: at(22))])
        st.mergeTrainings([.init(start: at(20), end: at(21))])
        XCTAssertEqual(st.pastTrainings.last?.end, at(22))
        st.mergeTrainings([.init(start: at(5), end: at(4))])
        XCTAssertFalse(st.pastTrainings.contains { $0.start == at(5) })
        st.mergeTrainings([.init(start: at(10), end: at(12)), .init(start: at(9), end: at(11))])
        XCTAssertTrue(st.pastTrainings.contains { $0.start == at(9) })
    }
    // Y01
    func testP08_goalsYesterdaysRunningTrainingUseDay() {
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let now = Date()
        d.set(now.addingTimeInterval(-86_400), forKey: ResultsStore.trainingKey)
        XCTAssertEqual(AthleteGoals.currentKey(now: now, d), AthleteGoals.key(for: now))
    }
    // L01, L03, L05, L07
    func testP09_parentsModePlaceBestDemo() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let items = [RaceResult(date: t0, athlete: 3, mode: "Лыжи", text: "40.00"),
                     RaceResult(date: t0 + 60, athlete: 3, mode: "Челнок", text: "DNF"),
                     RaceResult(date: t0 + 120, athlete: 4, mode: "Лыжи", text: "38.00"),
                     RaceResult(date: t0 + 130, athlete: 5, mode: "Челнок", text: "11.00"),
                     RaceResult(date: t0 + 140, athlete: 6, mode: "Лыжи", text: "10.00"),
                     RaceResult(date: t0 + 150, athlete: 6, mode: "Челнок", text: "12.00"),
                     RaceResult(date: t0 + 160, athlete: 7, mode: "Челнок", text: "10.50"),
                     RaceResult(date: t0 + 170, athlete: 7, mode: "Лыжи", text: "39.00")]
        let demo = RaceResult(date: t0 - 86_400, athlete: 3, mode: "Лыжи", text: "30.00", demo: true)
        let live = LiveAthlete.build(current: items, all: items + [demo], onCourse: [], name: { _ in nil }, benchmarks: [:])
        func a(_ b: String) -> LiveAthlete? { live.first { $0.bib == b } }
        XCTAssertEqual(a("003")?.best, "40.00")      // DNF в челноке не переключает вид
        XCTAssertEqual(a("003")?.place, 4)
        XCTAssertEqual(a("006")?.best, "12.00")      // лучшее — только в показанном виде
        XCTAssertEqual(a("006")?.place, 3)           // в челноке: 10.50, 11.00, 12.00
        XCTAssertEqual(a("007")?.place, 3)           // в лыжах: 10.00, 38.00, 39.00
        XCTAssertEqual(a("003")?.dayKeys.count, 1)   // демо — не в прогрессе
    }
    // R04
    func testP10_sameMomentNotBefore() {
        let t0 = Date(timeIntervalSince1970: 2_000_000)
        let a = RaceResult(date: t0, athlete: 7, mode: "Лыжи", text: "30.00")
        let b = RaceResult(date: t0, athlete: 7, mode: "Лыжи", text: "31.00")
        XCTAssertNil(RunComparison.bestToday(before: b, in: [a, b]))
    }
    // K05, K07
    func testP11_trainingEndingAtMidnight() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let b = TrainingBounds(past: [.init(start: at(22), end: at(24))], currentStart: .distantPast, currentEnd: nil)
        XCTAssertEqual(b.key(at(25)), .outside(day: at(24), after: at(24)))
    }
    // K13
    func testP12_negativeSpanIgnored() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let b = TrainingBounds(past: [.init(start: at(10), end: at(9))], currentStart: .distantPast, currentEnd: nil)
        XCTAssertEqual(b.key(at(10.5)), .outside(day: base, after: nil))
    }

    func testMergeKeepsTouchingTrainingsAndOwnBounds() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.mergeTrainings([.init(start: at(9), end: at(11)), .init(start: at(11), end: at(13))])   // «Новая» поверх идущей
        XCTAssertEqual(st.pastTrainings.map(\.start), [at(9), at(11)])
        let own = tmpStore()
        own.mergeTrainings([.init(start: at(10), end: at(10.5))])
        own.startNewTraining(deletePrevious: false, now: at(11))
        own.endTraining(now: at(12))
        own.mergeTrainings([.init(start: at(10), end: at(13))])              // продление не накрывает свою
        XCTAssertEqual(own.pastTrainings.first { $0.start == at(10) }?.end, at(10.5))
    }

    // Вариант «а» (09.12.2026): условия, вписанные после «Закончить», — к закончившейся тренировке; в следующую
    // тренировку не переходят; вечер — после «Новая тренировка».
    func testConditionsBetweenTrainingsAndPerDay() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        var a = TrainingConditions(); a.track = "склон A"
        st.setConditions(a, for: at(9.5))
        st.endTraining(now: at(11))
        var a2 = TrainingConditions(); a2.track = "склон A, дописали"
        st.setConditions(a2, for: at(11))                                   // currentDay после «Закончить» = конец
        XCTAssertEqual(st.conditions(for: at(10)).track, "склон A, дописали")
        var gap = TrainingConditions(); gap.track = "между"
        st.setConditions(gap, for: at(14))                                  // вне тренировок после утренней
        XCTAssertEqual(st.conditionsKey(for: at(14)), ResultsStore.dayKey(at(14)) + "|после|" + String(Int(at(11).timeIntervalSince1970)))
        XCTAssertEqual(st.conditions(for: at(10)).track, "склон A, дописали")
        st.startNewTraining(deletePrevious: false, now: at(17))
        XCTAssertEqual(st.conditions(for: at(18)).track, "")                // ничего не перешло
        var b = TrainingConditions(); b.track = "склон B"
        st.setConditions(b, for: at(18))
        XCTAssertEqual(st.conditions(for: at(18)).track, "склон B")
        XCTAssertEqual(st.conditions(for: at(10)).track, "склон A, дописали")
        // Тренировку не закончили: назавтра свои условия.
        var c = TrainingConditions(); c.track = "второй день"
        st.setConditions(c, for: at(24 + 10))
        XCTAssertEqual(st.conditions(for: at(18)).track, "склон B")
        XCTAssertEqual(st.conditions(for: at(24 + 10)).track, "второй день")
        // До первой тренировки дня — на день, к тренировке не подставляется.
        st.endTraining(now: at(24 + 12))
        var d = TrainingConditions(); d.track = "утро до старта"
        st.setConditions(d, for: at(48 + 7))
        XCTAssertEqual(st.conditionsKey(for: at(48 + 7)), ResultsStore.dayKey(at(48 + 7)))
        // Условия с другого телефона, начавшего ту же тренировку на 5 минут раньше.
        let other = tmpStore()
        other.startNewTraining(deletePrevious: false, now: at(9 + 5.0 / 60))
        var x = TrainingConditions(); x.track = "с другого телефона"
        other.mergeConditions([ResultsStore.dayKey(at(9)) + "|" + String(Int(at(9).timeIntervalSince1970)): x])
        XCTAssertEqual(other.conditions(for: at(9.5)).track, "с другого телефона")
        XCTAssertNil(other.conditionsByDay[ResultsStore.dayKey(at(9))])     // «на день» не пишется
    }

    // Условия «на день» прежних версий — запасные для тренировок того дня; новые «на день» — нет.
    func testLegacyDayConditionsFallback() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        var old = TrainingConditions(); old.track = "старая запись дня"
        ud.set(try? JSONEncoder().encode([ResultsStore.dayKey(at(9)): old]), forKey: ResultsStore.conditionsKey)
        let st = ResultsStore(fileURL: url, defaults: ud)
        st.startNewTraining(deletePrevious: false, now: at(9))
        XCTAssertEqual(st.conditions(for: at(10)).track, "старая запись дня")
        var fresh = TrainingConditions(); fresh.track = "новая на день"
        st.setConditions(fresh, for: at(24 + 7))                            // другой день, тренировка идёт
        st.endTraining(now: at(12))
        st.setConditions(fresh, for: at(48 + 7))                            // до тренировок дня
        st.startNewTraining(deletePrevious: false, now: at(48 + 9))
        XCTAssertEqual(st.conditions(for: at(48 + 10)).track, "")
        XCTAssertEqual(ResultsStore(fileURL: url, defaults: ud).conditions(for: at(10)).track, "старая запись дня")
    }

    // Предложение Алексея 09.12.2026: 2 часа без стартов и финишей — тренировка заканчивается сама, концом
    // последнего заезда; не в «Я смотрю» и не в соревновании (allowed = false).
    func testTrainingEndsItselfAfterTwoIdleHours() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: t0)
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: t0 + 600)
        let acts = st.currentItems.map(\.date) + [t0 + 300]
        XCTAssertEqual(ResultsStore.activeUntil(start: t0, activities: acts).end, t0 + 600)
        XCTAssertFalse(st.endIfIdle(activities: acts, allowed: true, now: t0 + 600 + ResultsStore.idleLimit))   // ровно 2 ч — ещё нет
        XCTAssertFalse(st.endIfIdle(activities: acts, allowed: false, now: t0 + 600 + 3 * 3600))
        XCTAssertTrue(st.isTrainingActive)
        XCTAssertNil(st.autoEndedAt)
        XCTAssertTrue(st.endIfIdle(activities: acts, allowed: true, now: t0 + 600 + ResultsStore.idleLimit + 1))
        XCTAssertFalse(st.isTrainingActive)
        XCTAssertEqual(st.trainingEnd, t0 + 600)
        XCTAssertEqual(st.autoEndedAt, t0 + 600)
        XCTAssertEqual(st.currentItems.map(\.text), ["30.00"])            // последний заезд — внутри
        XCTAssertEqual(st.pastTrainings.last, .init(start: t0, end: t0 + 600))
        XCTAssertFalse(st.endIfIdle(activities: acts, allowed: true, now: t0 + 5 * 3600))   // уже закончена
        XCTAssertEqual(ResultsStore.activeUntil(start: t0, activities: []).end, t0)
        // Пометка снимается новой тренировкой; «Закончить» кнопкой её не ставит.
        st.startNewTraining(deletePrevious: false, now: t0 + 9 * 3600)
        XCTAssertNil(st.autoEndedAt)
        st.endTraining(now: t0 + 10 * 3600)
        XCTAssertNil(st.autoEndedAt)
    }

    func testAutoEndedMarkPersists() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let st = ResultsStore(fileURL: url, defaults: ud)
        st.startNewTraining(deletePrevious: false, now: t0)
        st.endIfIdle(activities: [], allowed: true, now: t0 + 3 * 3600)
        XCTAssertEqual(ResultsStore(fileURL: url, defaults: ud).autoEndedAt, t0)
    }

    // Перерыв больше 2 ч, после него заезды (обед, телефон в кармане, проверка не успела): тренировка кончается на
    // последнем заезде до перерыва, а не склеивает утро с вечером (проверка 09.12.2026).
    func testGapLongerThanTwoHoursEndsTrainingBeforeIt() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.addManual("31.00", athlete: 2, mode: "Лыжи", now: at(11.5))
        st.addManual("29.00", athlete: 1, mode: "Лыжи", now: at(14))          // после обеда 2,5 ч
        let acts = st.currentItems.map(\.date) + [at(13.9)]                   // старт после перерыва
        let chain = ResultsStore.activeUntil(start: at(9), activities: acts)
        XCTAssertEqual(chain.end, at(11.5)); XCTAssertTrue(chain.broken)
        XCTAssertTrue(st.endIfIdle(activities: acts, allowed: true, now: at(14.01)))
        XCTAssertEqual(st.trainingEnd, at(11.5))
        XCTAssertEqual(st.currentItems.map(\.text).sorted(), ["30.00", "31.00"])
        // Ровно 2 ч перерыва — та же тренировка; старт до начала тренировки не считается.
        XCTAssertFalse(ResultsStore.activeUntil(start: at(9), activities: [at(10), at(12)]).broken)
        XCTAssertEqual(ResultsStore.activeUntil(start: at(9), activities: [at(6), at(10)]).end, at(10))
        XCTAssertTrue(ResultsStore.activeUntil(start: at(9), activities: [at(11.5)]).broken)   // от начала 2,5 ч
    }

    // Плашка «Пришло N заездов после окончания — начать с них новую тренировку?» (решение Алексея 09.12.2026).
    func testResultsAfterAutoEndOfferNewTraining() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(st.runsAfterAutoEnd(now: at(10)).results.isEmpty)
        st.endIfIdle(activities: st.currentItems.map(\.date), allowed: true, now: at(12.5))
        XCTAssertNil(st.runsAfterAutoEnd(now: at(12.5)).start)
        st.addManual("28.00", athlete: 1, mode: "Лыжи", now: at(13))
        st.addManual("28.50", athlete: 2, mode: "Лыжи", now: at(13.2))
        st.addManual("20.00", athlete: 5, mode: "Лыжи", now: at(13.25), demo: true)          // демо не считается
        st.addManual("9.80", athlete: nil, mode: ResultsStore.journalMode, now: at(13.3))   // журнал — тоже
        XCTAssertEqual(st.runsAfterAutoEnd(now: at(13.4)).results.count, 2)
        XCTAssertEqual(IdleTraining.runsWord(2), "заезда"); XCTAssertEqual(IdleTraining.runsWord(1), "заезд")
        XCTAssertEqual(IdleTraining.runsWord(11), "заездов"); XCTAssertEqual(IdleTraining.runsWord(21), "заезд")
        XCTAssertEqual(IdleTraining.cameText(1), "Пришёл 1 заезд"); XCTAssertEqual(IdleTraining.cameText(5), "Пришло 5 заездов")
        // «Не надо» — до новых заездов; старт, сделанный до «Не надо», их не возвращает.
        st.dismissResultsAfterAutoEnd(now: at(13.4))
        XCTAssertNil(st.runsAfterAutoEnd(starts: [at(13.1)], now: at(13.4)).start)
        st.addManual("27.00", athlete: 3, mode: "Лыжи", now: at(13.5))
        XCTAssertEqual(st.runsAfterAutoEnd(starts: [at(13.1)], now: at(13.6)).results.map(\.text), ["27.00"])
        // Спортсмен уже на трассе (стартовал после «Не надо»), финиша ещё нет — тоже спросить.
        let r = st.runsAfterAutoEnd(starts: [at(13.45)], now: at(13.6))
        XCTAssertEqual(r.riders, 1); XCTAssertEqual(r.start, at(13.45))
        // «Начать новую тренировку» — с первого заезда или старта серии.
        XCTAssertEqual(st.startTrainingFromResultsAfterAutoEnd(starts: [at(13.45), at(9.5)], now: at(13.6)), at(13.45))
        XCTAssertTrue(st.isTrainingActive)
        XCTAssertEqual(st.currentItems.filter { !$0.isDemo && $0.mode == "Лыжи" }.map(\.text), ["27.00"])
        XCTAssertNil(st.afterEndDismissed)
        XCTAssertFalse(st.bounds.same(at(10), at(13.5)))
        // После «Закончить» кнопкой плашки нет.
        st.endTraining(now: at(14))
        st.addManual("26.00", athlete: 1, mode: "Лыжи", now: at(15))
        XCTAssertNil(st.runsAfterAutoEnd(now: at(15)).start)
        XCTAssertNil(st.startTrainingFromResultsAfterAutoEnd(now: at(15)))
    }

    // Новая тренировка с плашки — с последней серии: вчерашний случайный сигнал и старый старт её не начинают.
    func testAfterEndStartsFromLatestSeries() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.endIfIdle(activities: st.currentItems.map(\.date), allowed: true, now: at(12.5))
        st.addManual("0.85", athlete: nil, mode: "Лыжи", now: at(14))                 // случайный сигнал
        st.addManual("29.00", athlete: 1, mode: "Лыжи", now: at(24 + 10))
        st.addManual("28.00", athlete: 2, mode: "Лыжи", now: at(24 + 10.3))
        let r = st.runsAfterAutoEnd(starts: [at(13.9)], now: at(24 + 10.4))         // упал вчера, не снят
        XCTAssertEqual(r.results.count, 2); XCTAssertEqual(r.riders, 0); XCTAssertEqual(r.start, at(24 + 10) - 29)   // старт заезда
    }

    // Чужие результаты (из «Сохранить к себе» или копии) — внутри их тренировки: в плашку не попадают.
    func testForeignResultsNotOfferedAfterAutoEnd() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(9.2))
        st.endIfIdle(activities: st.currentItems.map(\.date), allowed: true, now: at(11.5))
        st.importShared([RaceResult(date: at(11.7), athlete: 7, mode: "Лыжи", text: "41.00"),
                         RaceResult(date: at(11.8), athlete: 8, mode: "Лыжи", text: "42.00")])
        st.mergeTrainings([.init(start: at(11.5), end: at(12))])
        XCTAssertNil(st.runsAfterAutoEnd(now: at(12.1)).start)
        XCTAssertFalse(st.reopenIfContinued(now: at(12.1)))
    }

    // Финиши пришли поздно (журнал моста), по времени в пределах 2 ч от конца — тренировка продолжается сама.
    func testLateResultsReopenAutoEndedTraining() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: t0)
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: t0 + 3600)
        XCTAssertTrue(st.endIfIdle(activities: st.currentItems.map(\.date), allowed: true, now: t0 + 4 * 3600))
        XCTAssertFalse(st.reopenIfContinued(now: t0 + 4 * 3600))
        for k in 1...4 { st.addManual("31.00", athlete: k, mode: "Лыжи", now: t0 + 3600 + Double(k) * 2400) }
        XCTAssertTrue(st.reopenIfContinued(now: t0 + 4 * 3600 + 60))
        XCTAssertTrue(st.isTrainingActive); XCTAssertNil(st.autoEndedAt)
        XCTAssertFalse(st.pastTrainings.contains { $0.start == t0 })
        XCTAssertFalse(st.endIfIdle(activities: ResultsStore.activityDates(st.currentItems), allowed: true, now: t0 + 4 * 3600 + 60))
        XCTAssertEqual(st.currentItems.count, 5)                                // табло делит по дням — не во всех поясах 5
        // После настоящего перерыва больше 2 ч — не продолжается, а плашка.
        st.endIfIdle(activities: ResultsStore.activityDates(st.currentItems), allowed: true, now: t0 + 10 * 3600)
        st.addManual("29.00", athlete: 1, mode: "Лыжи", now: t0 + 10 * 3600)
        XCTAssertFalse(st.reopenIfContinued(now: t0 + 10 * 3600))
        XCTAssertEqual(st.runsAfterAutoEnd(now: t0 + 10 * 3600).results.count, 1)
    }

    // Запись «из будущего» (часы ушли вперёд) не рвёт тренировку; пауза 1 ч 59 мин и заезд — та же тренировка.
    func testFutureActivityIgnoredAndRunStartCounts() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        XCTAssertFalse(ResultsStore.activeUntil(start: t0, activities: [t0 + 600, t0 + 6 * 3600], now: t0 + 900).broken)
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: t0)
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: t0 + 600)
        st.addManual("31.00", athlete: 2, mode: "Лыжи", now: t0 + 6 * 3600)          // «из будущего»
        XCTAssertFalse(st.endIfIdle(activities: ResultsStore.activityDates(st.currentItems), allowed: true, now: t0 + 900))
        let first = RaceResult(date: t0 + 600, athlete: 1, mode: "Лыжи", text: "30.00")
        let run = RaceResult(date: t0 + 600 + 7200 + 30, athlete: 1, mode: "Лыжи", text: "60.00")   // старт через 1 ч 59,5 мин
        XCTAssertFalse(ResultsStore.activeUntil(start: t0, activities: ResultsStore.activityDates([first, run])).broken)
        XCTAssertTrue(ResultsStore.activeUntil(start: t0, activities: [first.date, run.date]).broken)
    }

    // «Удалить этот протокол» в «Все виды» не удаляет скрытые записи «Журнал моста».
    func testProtocolDeletionKeepsHiddenServiceRecords() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: t0)
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: t0 + 60)
        st.addManual("31.00", athlete: 2, mode: "Лыжи", now: t0 + 120)
        st.addManual("9.80", athlete: nil, mode: ResultsStore.journalMode, now: t0 + 180)
        let shown = st.currentItems.filter { $0.mode == "Лыжи" }
        XCTAssertEqual(st.protocolDeletion(current: true, shown: shown, mode: nil).count, 2)
        XCTAssertEqual(st.protocolDeletion(current: true, shown: st.currentItems, mode: nil).count, 3)
        XCTAssertEqual(st.protocolDeletion(current: true, shown: [], mode: ResultsStore.journalMode).count, 1)
    }

    // Пометка «закончена автоматически» — с датой, если не сегодня.
    func testAutoEndedWhenText() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        XCTAssertEqual(IdleTraining.when(at(19), now: at(20)), "в 19:00")
        XCTAssertTrue(IdleTraining.when(at(19), now: at(24 + 9)).hasSuffix("в 19:00"))
        XCTAssertNotEqual(IdleTraining.when(at(19), now: at(24 + 9)), "в 19:00")
        let lastYear = IdleTraining.when(at(19), now: at(400 * 24))
        XCTAssertTrue(lastYear.range(of: #" \d{4} в "#, options: .regularExpression) != nil, lastYear)
    }

    // Итог той же тренировки — одна страница: имя постоянное для начала тренировки и вида.
    func testSummarySlugStablePerTraining() {
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let a = TrainingSummary.slug(for: t0, day: t0, mode: "Лыжи", defaults: ud)
        XCTAssertEqual(TrainingSummary.slug(for: t0, day: t0 + 600, mode: "Лыжи", defaults: ud), a)
        XCTAssertNotEqual(TrainingSummary.slug(for: t0, day: t0, mode: "Челнок", defaults: ud), a)
        XCTAssertNotEqual(TrainingSummary.slug(for: t0 + 3600, day: t0, mode: "Лыжи", defaults: ud), a)
        XCTAssertNotEqual(TrainingSummary.slug(for: t0, day: t0 + 86_400, mode: "Лыжи", defaults: ud), a)   // второй день
    }

    // Тренировка за полночь: условия после «Закончить» — в её часть с результатами.
    func testCurrentDayIsLastResultOfTrainingEndedToday() {
        let st = tmpStore()
        let now = Date()
        st.startNewTraining(deletePrevious: false, now: now.addingTimeInterval(-3 * 3600))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: now.addingTimeInterval(-2 * 3600))
        st.endTraining(now: now.addingTimeInterval(-60))
        if Calendar.current.isDateInToday(now.addingTimeInterval(-60)) {
            XCTAssertEqual(st.currentDay, now.addingTimeInterval(-2 * 3600))
        }
    }

    // Своя пустая тренировка, закончившаяся сама (длина ноль), не мешает перенести тренировку ведущего.
    func testZeroLengthOwnTrainingDoesNotBlockMerge() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(10))
        st.endIfIdle(activities: [], allowed: true, now: at(12.5))
        XCTAssertEqual(st.trainingEnd, at(10))
        st.mergeTrainings([.init(start: at(9.9), end: at(12))])
        XCTAssertTrue(st.pastTrainings.contains(.init(start: at(9.9), end: at(12))))
        XCTAssertTrue(st.bounds.same(at(10.5), at(11.5)))
    }

    // Новый телефон (тренировку не начинали) с копией двух тренировок дня — табло только последняя из них.
    func testNeverStartedBoardIsLastTrainingOfDay() {
        let st = tmpStore()
        let now = Date()
        let m = now.addingTimeInterval(-6 * 3600), e = now.addingTimeInterval(-3600)
        guard Calendar.current.isDate(m, inSameDayAs: now) else { return }
        st.addManual("40.00", athlete: 1, mode: "Лыжи", now: m)
        st.addManual("25.00", athlete: 1, mode: "Лыжи", now: e)
        st.mergeTrainings([.init(start: m.addingTimeInterval(-600), end: m.addingTimeInterval(600)),
                           .init(start: e.addingTimeInterval(-600), end: e.addingTimeInterval(600))])
        XCTAssertEqual(st.boardItems().map(\.text), ["25.00"])
        XCTAssertEqual(st.sharedItems().map(\.text), ["25.00"])
        // Финиш после «Закончить» вечерней тренировки не заменяет её на табло.
        let late = e.addingTimeInterval(900)
        st.addManual("33.00", athlete: 9, mode: "Лыжи", now: late)
        if Calendar.current.isDate(late, inSameDayAs: now), late < Date() {
            XCTAssertEqual(st.boardItems().map(\.text), ["25.00"])
        }
    }

    // Записи «на день» прежних версий переходят копией и остаются запасными на другом телефоне.
    func testBackupCarriesLegacyConditionDays() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        var old = TrainingConditions(); old.track = "старая запись дня"
        let day = ResultsStore.dayKey(at(9))
        var bundle = BackupBundle(results: [], conditions: [day: old], trainings: [.init(start: at(9), end: at(11))])
        XCTAssertEqual(bundle.legacyDays, [])                                  // с границами: день не раньше 09.12 — не прежний
        var mixed = bundle; mixed.conditions?[day + "|1"] = old
        XCTAssertEqual(mixed.legacyDays, [])                                   // сборки 09.12 с ключами тренировок — дни позже 09.12 не прежние
        XCTAssertEqual(BackupBundle(results: [], conditions: [day: old]).legacyDays, [day])   // копия 08.17 — все
        var withList = bundle; withList.legacyConditionDays = []
        XCTAssertEqual(withList.legacyDays, [])
        bundle.legacyConditionDays = [day]
        let st = tmpStore()
        st.mergeTrainings(bundle.trainings ?? [])
        st.mergeConditions(bundle.conditions ?? [:], legacyDays: bundle.legacyDays)
        XCTAssertEqual(st.conditions(for: at(10)).track, "старая запись дня")
        let other = tmpStore()
        other.mergeTrainings(withList.trainings ?? [])
        other.mergeConditions(withList.conditions ?? [:], legacyDays: withList.legacyDays)
        XCTAssertEqual(other.conditions(for: at(10)).track, "")
    }

    // «Сохранить к себе»: спрашивать и тогда, когда чужие результаты ложатся в свою уже законченную тренировку.
    func testOwnTrainingContainingForeignResults() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        XCTAssertNil(st.ownTraining(containing: [at(10)], now: at(12)))
        st.startNewTraining(deletePrevious: false, now: at(9)); st.endTraining(now: at(11))
        XCTAssertEqual(st.ownTraining(containing: [at(10)], now: at(20))?.start, at(9))
        XCTAssertEqual(st.ownTraining(containing: [at(11)], now: at(20))?.start, at(9))   // конец включительно
        XCTAssertNil(st.ownTraining(containing: [at(13)], now: at(20)))
        st.startNewTraining(deletePrevious: false, now: at(17))
        XCTAssertEqual(st.ownTraining(containing: [at(13), at(18)], now: at(19))?.start, at(17))
        XCTAssertNil(st.ownTraining(containing: [at(19.5)], now: at(19)))                // идущая — до «сейчас»
    }

    // Удаление текущего протокола не трогает скрытый вид (демо при настоящих или наоборот).
    func testProtocolDeletionKeepsHiddenKind() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: t0)
        st.addManual("25.00", athlete: 1, mode: "Лыжи", now: t0 + 60, demo: true)
        st.addManual("30.00", athlete: 2, mode: "Лыжи", now: t0 + 120)
        let shown = RaceResult.withoutDemoIfReal(st.currentItems)
        XCTAssertEqual(st.protocolDeletion(current: true, shown: shown, mode: "Лыжи").map(\.athlete), [2])
        XCTAssertEqual(st.protocolDeletion(current: true, shown: [], mode: "Лыжи").count, 2)
    }

    // Счётчик финишей родителям — все финиши спортсмена в тренировке, попытки — в показанном виде.
    func testLiveFinishesCountAllModes() {
        let t = Date(timeIntervalSince1970: 1_800_000_000)
        let cur = [RaceResult(date: t, athlete: 1, mode: "Лыжи", text: "30.00"),
                   RaceResult(date: t + 60, athlete: 1, mode: "Челнок", text: "9.80")]
        let live = LiveAthlete.build(current: cur, all: cur, onCourse: [], name: { _ in nil }, benchmarks: [:])
        let a = live.first { $0.bib == "001" }
        XCTAssertEqual(a?.finishes, 2)
        XCTAssertEqual(a?.attempts, 1)
    }

    func testBoardIsLastDayAndOneKind() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(18))
        st.addManual("28.00", athlete: 1, mode: "Лыжи", now: at(19))
        st.addManual("40.00", athlete: 1, mode: "Лыжи", now: at(24 + 10))
        XCTAssertEqual(st.boardItems(now: at(24 + 11)).map(\.text), ["40.00"])   // забыли «Закончить»
        XCTAssertEqual(st.sharedItems(now: at(24 + 11)).map(\.text), ["40.00"])
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let mixed = [RaceResult(date: t0, athlete: 1, mode: "Лыжи", text: "30.00"),
                     RaceResult(date: t0 + 60, athlete: 2, mode: "Лыжи", text: "25.00", demo: true),
                     RaceResult(date: t0 + 120, athlete: 3, mode: "Челнок", text: "9.80")]
        XCTAssertEqual(RaceResult.sameKindAsLatest(mixed).map(\.athlete), [1, 3])
        XCTAssertEqual(RaceResult.sameKindAsLatest(Array(mixed.prefix(2))).map(\.athlete), [2])
        XCTAssertEqual(RaceResult.latestModeOnly(mixed).map(\.athlete), [3])
    }

    func testDemoFinishNotACompetitionAttempt() {
        let st = tmpStore()
        let cid = UUID()
        st.startNewTraining(deletePrevious: false, now: Date())
        st.competitionTag = { cid }
        st.addManual("25.00", athlete: 7, mode: "Лыжи", now: Date().addingTimeInterval(1), demo: true)
        st.addManual("30.00", athlete: 7, mode: "Лыжи", now: Date().addingTimeInterval(2))
        XCTAssertNil(st.items.first { $0.isDemo }?.competition)
        XCTAssertEqual(st.items.first { !$0.isDemo }?.run, 1)
    }

    func testPastTrainingsRemembered() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let defaults = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url, defaults: defaults)
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        store.startNewTraining(deletePrevious: false, now: t0)
        XCTAssertTrue(store.pastTrainings.isEmpty)
        store.endTraining(now: t0.addingTimeInterval(3600))
        store.startNewTraining(deletePrevious: false, now: t0.addingTimeInterval(7200))
        store.startNewTraining(deletePrevious: false, now: t0.addingTimeInterval(9000))   // поверх идущей
        XCTAssertEqual(store.pastTrainings, [.init(start: t0, end: t0.addingTimeInterval(3600)),
                                             .init(start: t0.addingTimeInterval(7200), end: t0.addingTimeInterval(9000))])
        XCTAssertEqual(ResultsStore(fileURL: url, defaults: defaults).pastTrainings.count, 2)   // переживает перезапуск
    }

    @MainActor func testGoTrainingClosesSheetAndOpensFirstTab() {
        let hub = HubController()
        hub.tab = 3; hub.todayOpen = true
        hub.goTraining()
        XCTAssertEqual(hub.tab, 0)
        XCTAssertFalse(hub.todayOpen)
        XCTAssertNotNil(Guides.step("Главный экран"))
    }
    // 07.12.2026, проверка аудита: пароль моста, журнал параллели, калитка пульта.
    func testBridgePasswordRulesMatchFirmware() {
        XCTAssertFalse(BLEManager.canSetBridgePassword(""))          // снять — только по USB
        XCTAssertFalse(BLEManager.canSetBridgePassword("  12345 "))  // короче 6 — мост откажет
        XCTAssertTrue(BLEManager.canSetBridgePassword("123456"))
        XCTAssertEqual(BLEManager.bridgePasswordMinLength, 6)
    }

    func testJournalLaneInParallel() {
        let d = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let h = ParallelHeat(defaults: d)
        _ = h.setBib(12, lane: 1); _ = h.setBib(15, lane: 2)
        // Номер датчика есть и совпал с дорожкой — дорожка 2 (датчик № 3).
        XCTAssertEqual(ParallelHeat.journalLane("Fin3: 00-00-31-48", fresh: true, variant: .parallel, heat: h), 2)
        // Без номера датчика «первую свободную» по журналу не угадываем.
        XCTAssertNil(ParallelHeat.journalLane("Fin:  00-00-31-48", fresh: true, variant: .parallel, heat: h))
        // Старая запись и другой режим — без дорожки.
        XCTAssertNil(ParallelHeat.journalLane("Fin3: 00-00-31-48", fresh: false, variant: .parallel, heat: h))
        XCTAssertNil(ParallelHeat.journalLane("Fin3: 00-00-31-48", fresh: true, variant: .ski, heat: h))
        // У дорожки уже есть результат в этом заезде — не перезаписываем.
        h.record(RaceResult(date: Date(), athlete: 15, mode: "x", text: "Fin3: 00-00-30-00"), lane: 2)
        XCTAssertNil(ParallelHeat.journalLane("Fin3: 00-00-31-48", fresh: true, variant: .parallel, heat: h))
    }

    func testPultGateCommandIsWithoutFixation() {
        XCTAssertEqual(Cmd.sensor(3), "#o3")
        XCTAssertEqual(ExternalSensor.options.first { $0.code == 3 }?.title, "Калитка без фиксации")
        XCTAssertTrue(Guides.step("Калитка из меню пульта")?.step.text.contains("без фиксации (#o3)") ?? false)
    }
    func testRedChecksThatLoseTimeBlockStart() {
        let checks = [ReadinessCheck(id: "sensor-roles", icon: "x", title: "Роли датчиков", detail: "", state: .bad),
                      ReadinessCheck(id: "phone-bat", icon: "x", title: "Заряд телефона", detail: "", state: .bad),
                      ReadinessCheck(id: "scoreboard", icon: "x", title: "Табло", detail: "", state: .warn),
                      ReadinessCheck(id: "radio", icon: "x", title: "Радио", detail: "", state: .bad)]
        // Заряд телефона — только предупреждение; жёлтое табло — не запрет.
        XCTAssertEqual(Readiness.startBlockers(checks).map(\.id), ["sensor-roles", "radio"])
        XCTAssertTrue(Readiness.startBlockers([]).isEmpty)
    }

    /// Проверка режима датчика сверяет его с режимом тренировки, а не всегда с Classic (07.12.2026).
    func testSensorModeCheckFollowsVariant() {
        var c = SensorConfig(); c.number = 1; c.total = 2; c.mode = TimerMode.classic.rawValue
        // Последовательный старт, датчик в Classic: предупреждение и кнопка включить именно этот режим.
        let turn = Readiness.sensorModeCheck(c, variant: .turn, courseEmpty: true) {}
        XCTAssertEqual(turn.state, .warn)
        XCTAssertEqual(turn.actionTitle, "Включить «Последовательный старт»")
        XCTAssertNotNil(turn.action)
        // На трассе есть люди — режим не переключаем (сброс отсчёта), кнопки нет.
        let busy = Readiness.sensorModeCheck(c, variant: .turn, courseEmpty: false) {}
        XCTAssertEqual(busy.state, .warn)
        XCTAssertNil(busy.actionTitle)
        XCTAssertNil(busy.action)
        // Пульт ведёт старты (или «Я смотрю», наблюдатель) — отсюда не переключить, кнопки нет, причина в тексте.
        let held = Readiness.sensorModeCheck(c, variant: .turn, courseEmpty: true, blockedBy: "пульт ведёт старты") {}
        XCTAssertEqual(held.state, .warn)
        XCTAssertNil(held.action)
        XCTAssertTrue(held.detail.hasSuffix("пульт ведёт старты"))
        // Лыжи и «По времени» — тот же Classic: всё в порядке.
        XCTAssertEqual(Readiness.sensorModeCheck(c, variant: .ski, courseEmpty: true) {}.state, .ok)
        XCTAssertEqual(Readiness.sensorModeCheck(c, variant: .timeTrial, courseEmpty: true) {}.state, .ok)
        c.mode = TimerMode.turn.rawValue
        let ski = Readiness.sensorModeCheck(c, variant: .ski, courseEmpty: true) {}
        XCTAssertEqual(ski.actionTitle, "Включить «Лыжи / сноуборд»")
        XCTAssertEqual(Readiness.sensorModeCheck(c, variant: .turn, courseEmpty: true) {}.state, .ok)
        // Лыжи: Classic, но подрежим «Авто» — предупреждение и та же кнопка (она шлёт и #ah).
        c.mode = TimerMode.classic.rawValue; c.isAuto = true
        XCTAssertEqual(Readiness.sensorModeCheck(c, variant: .ski, courseEmpty: true) {}.state, .warn)
        XCTAssertEqual(Readiness.sensorModeCheck(c, variant: .timeTrial, courseEmpty: true) {}.state, .ok)
    }

    /// Конец тренировки и смена режима шлют датчику сброс, только если на трассе кто-то был и стартом
    /// управляет этот телефон (07.12.2026).
    func testResetAfterClearingCourseRules() {
        XCTAssertTrue(BLEManager.shouldResetAfterClearing(hadRiders: true, canSend: true, watching: false, pultBusy: false))
        XCTAssertFalse(BLEManager.shouldResetAfterClearing(hadRiders: false, canSend: true, watching: false, pultBusy: false))
        XCTAssertFalse(BLEManager.shouldResetAfterClearing(hadRiders: true, canSend: false, watching: false, pultBusy: false))
        XCTAssertFalse(BLEManager.shouldResetAfterClearing(hadRiders: true, canSend: true, watching: true, pultBusy: false))
        XCTAssertFalse(BLEManager.shouldResetAfterClearing(hadRiders: true, canSend: true, watching: false, pultBusy: true))
    }

    /// Пока пульт ведёт старты, телефон не взводит и не сбрасывает датчик; в демо пульта нет (07.12.2026).
    func testPultHoldsSensor() {
        XCTAssertTrue(BLEManager.pultHoldsSensor(pultBusy: true, demo: false))
        XCTAssertFalse(BLEManager.pultHoldsSensor(pultBusy: false, demo: false))
        XCTAssertFalse(BLEManager.pultHoldsSensor(pultBusy: true, demo: true))
    }

    /// Лыжам всегда уходит ручной подрежим, даже если в «По времени» выбран «Авто» (07.12.2026).
    func testSkiSetupForcesHandSubmode() {
        let d = UserDefaults.standard
        let saved = d.object(forKey: SettingKey.auto)
        defer { if let saved { d.set(saved, forKey: SettingKey.auto) } else { d.removeObject(forKey: SettingKey.auto) } }
        d.set(true, forKey: SettingKey.auto)
        XCTAssertEqual(ModeSetup.commands(for: .ski), [Cmd.mode(.classic), "#ah"])
        XCTAssertTrue(ModeSetup.commands(for: .timeTrial).contains("#aa"))
    }

    /// «Num 5 St: … Fin: …»: время — после «Fin:»; сама строка не новый финиш (датчик может повторить ею
    /// последний результат в ответ на ?z) — только сверка номера с уже записанным (аудит 07.12.2026).
    func testNumLineUsesFinishTime() throws {
        for line in ["Num 5 St: 12:30:15.20 Fin: 00:00:31.48", "Num 5 St: 12-30-15-20 Fin: 00-00-31-48"] {
            guard case .finish(let secs) = SensorReply.parse(line) else { return XCTFail(line) }
            XCTAssertEqual(secs, 31.48, accuracy: 0.001)
            XCTAssertFalse(ResultDetector.looksLikeTime(line))
        }
        XCTAssertEqual(try XCTUnwrap(TimeParser.seconds(from: "Num 5 St: 12:30:15.20 Fin: 00:00:31.48")), 31.48, accuracy: 0.001)
        XCTAssertFalse(ResultDetector.looksLikeTime("Num 5 St: 12:30:15.20"))
        XCTAssertEqual(SensorReply.numLineBib("Num 5 St: 12:30:15.20 Fin: 00:00:31.48"), 5)
        XCTAssertNil(SensorReply.numLineBib("Fin: 00-00-31-48"))

        let url = FileManager.default.temporaryDirectory.appendingPathComponent("num-\(UUID().uuidString).json")
        defer { try? FileManager.default.removeItem(at: url) }
        let store = ResultsStore(fileURL: url)
        // Строка «Num» сразу после служебной команды (?z) — не второй финиш.
        XCTAssertNil(store.consider("Num 6 St: 12-31-15-20 Fin: 00-00-40-12", athlete: 6, mode: "Classic",
                                    lastCommand: ("?z", Date())))
        XCTAssertTrue(store.items.isEmpty)
        let fin = try XCTUnwrap(store.consider("Fin: 00-00-40-12", athlete: 6, mode: "Classic", lastCommand: nil))
        // Номер совпал — пометки нет, новой записи нет.
        XCTAssertTrue(store.checkNumLine("Num 6 St: 12-31-15-20 Fin: 00-00-40-12"))
        XCTAssertEqual(store.items.count, 1)
        XCTAssertNil(store.items.first { $0.id == fin.id }?.bibCheck)
        // Не совпал — «Проверить номер», номер не меняется, новой записи нет.
        XCTAssertTrue(store.checkNumLine("Num 7 St: 12-31-15-20 Fin: 00-00-40-12"))
        XCTAssertEqual(store.items.count, 1)
        XCTAssertEqual(store.items[0].athlete, 6)
        XCTAssertEqual(store.items[0].bibCheck, "по строке датчика — № 007")
        // Времени нет в протоколе — строка просто не учитывается.
        XCTAssertTrue(store.checkNumLine("Num 8 St: 12-35-15-20 Fin: 00-00-55-00"))
        XCTAssertEqual(store.items.count, 1)
        XCTAssertFalse(store.checkNumLine("Fin: 00-00-55-00"))
    }

    /// Пульт заново нашёл мост: 5 с он считается занятым, пока не придёт его очередь (аудит 07.12.2026).
    func testPultResyncHoldsStart() {
        var st = PultState()
        _ = st.apply(.queued(bib: 4, seconds: 10))
        _ = st.apply(.resync)
        XCTAssertTrue(st.queue.isEmpty)
        let at = try? XCTUnwrap(st.resyncAt)
        XCTAssertNotNil(at)
        XCTAssertLessThan(Date().timeIntervalSince(at ?? .distantPast), BLEManager.pultResyncHold)
    }
    // MARK: Прогон 08.12 (100 прогонов, стенд прошивок)

    /// «@warn …» моста — отдельное сообщение (карточка «Мост предупреждает»), а не строка терминала.
    func testBridgeWarningParsed() {
        XCTAssertEqual(BridgeMessage.parse("@warn журнал моста не записал результат"), .warning("журнал моста не записал результат"))
        XCTAssertEqual(BridgeMessage.parse("@warn связь с датчиком оборвалась — переподключаюсь"), .warning("связь с датчиком оборвалась — переподключаюсь"))
    }

    /// Пульт дал сигнал «СТАРТ»: 10 с настройку датчика не шлём; убрали номер, он ушёл или пульт переподключился — окно закрыто.
    func testPultGateWindow() {
        var p = PultState()
        _ = p.apply(.online)
        _ = p.apply(.queued(bib: 7, seconds: 10))
        _ = p.apply(.countdownDone(bib: 7))
        let now = p.waitingGateAt!
        XCTAssertEqual(BLEManager.gateOpen(p, now: now.addingTimeInterval(3)), 7)
        XCTAssertNil(BLEManager.gateOpen(p, now: now.addingTimeInterval(11)))
        var started = p; _ = started.apply(.started(bib: 7, early: false))
        XCTAssertNil(BLEManager.gateOpen(started, now: now))
        var removed = p; _ = removed.apply(.removed(bib: 7))
        XCTAssertNil(removed.waitingGate)
        var resynced = p; _ = resynced.apply(.resync)
        XCTAssertNil(resynced.waitingGate)
    }

    /// Повторный старт того же номера (Classic) не задваивает «на трассе» в копии пульта.
    func testPultStateRestartNoDuplicate() {
        var p = PultState()
        _ = p.apply(.started(bib: 5, early: false))
        _ = p.apply(.started(bib: 5, early: false))
        XCTAssertEqual(p.onCourse, [5])
    }

    /// Взведённый, кто ещё не пересёк калитку, — есть; после строки старта — нет.
    func testHasWaitingStarter() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "w-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = .ski
        XCTAssertFalse(s.hasWaitingStarter)
        s.started(5)
        XCTAssertTrue(s.hasWaitingStarter)
        s.sensorStarted(at: Date())
        XCTAssertFalse(s.hasWaitingStarter)
        // Строка старта без взведённого, но с номером, который взвёл пульт, заводит его на трассу.
        s.lateSensorStart(number: 9, at: Date(), journalBib: 9)
        XCTAssertTrue(s.onCourse.contains { $0.bib == 9 && $0.crossedAt != nil })
    }

    /// Пачка опоздавших строк: давно стоящий «на трассе» (сошёл без отметки) чужой финиш не получает — строка не опаздывает
    /// больше 30 с. Раньше он брал финиш, его момент уходил на минуты назад, и запись журнала давала второй финиш.
    func testLateBurstIgnoresLongGoneRider() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "lb-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = .ski
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        s.started(14, at: t0, crossed: true)                       // сошёл без отметки, давно на трассе
        s.started(26, at: t0.addingTimeInterval(160), crossed: true)
        let now = t0.addingTimeInterval(200)
        s.noteLateLine(at: now)
        let late = s.lateFinisher(runTime: 39.0, at: now)
        XCTAssertEqual(late?.bib, 26)
        XCTAssertNil(s.lateFinisher(runTime: 5.0, at: now.addingTimeInterval(0.1)).flatMap { $0.bib == 14 ? $0 : nil })
    }

    /// По Wi-Fi половинка строки ждёт продолжения 3 с: разрезанная в сети строка не уходит двумя «строками».
    func testTailFlushDelay() {
        XCTAssertEqual(BLEManager.tailFlushDelay(wifi: true), 3)
        XCTAssertEqual(BLEManager.tailFlushDelay(wifi: false), 0.35)
    }

    // MARK: Аудит 08.12 (третьи 100 прогонов)

    /// «Content-Length:» без значения не роняет веб-сервер приложения.
    func testLiveServerEmptyContentLength() {
        XCTAssertTrue(LiveServer.isComplete(Data("POST /edit?k=x HTTP/1.1\r\nContent-Length:\r\n\r\n".utf8)))
        XCTAssertTrue(LiveServer.isComplete(Data("POST /edit HTTP/1.1\r\nContent-Length: -5\r\n\r\n".utf8)))
        XCTAssertFalse(LiveServer.isComplete(Data("POST /edit HTTP/1.1\r\nContent-Length: 10\r\n\r\nabc".utf8)))
    }

    /// Протокол не записался (папки нет, места нет) — ошибка видна, а не проглатывается.
    func testSaveErrorVisible() {
        let bad = URL(fileURLWithPath: "/nonexistent-\(UUID().uuidString)/r.json")
        let st = ResultsStore(fileURL: bad, defaults: UserDefaults(suiteName: "se-\(UUID().uuidString)")!)
        st.addManual("DNF", athlete: 5, mode: "Лыжи")
        XCTAssertNotNil(st.saveError)
    }

    /// Двойное нажатие «сошёл» на финише — одна запись DNF.
    func testRemoteDNFOnce() {
        let st = ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent("dnf-\(UUID().uuidString).json"),
                              defaults: UserDefaults(suiteName: "dnf-\(UUID().uuidString)")!)
        st.remoteDNF(7, mode: "Лыжи", by: "Финиш")
        st.remoteDNF(7, mode: "Лыжи", by: "Финиш")
        XCTAssertEqual(st.items.filter { $0.athlete == 7 && $0.text == "DNF" }.count, 1)
    }

    /// Поправка хода часов — не больше ±2 %, мусор — ноль.
    // Одна неверная оценка (запись журнала по отстающим часам моста) не должна навсегда делать все старты
    // «опоздавшими»: запись журнала в оценку не входит, а одинаково «опоздавшие» подряд строки — новый сдвиг.
    func testSensorClockRecoversFromBadSample() {
        let clock = SensorStartClock()
        let base = SensorStartClock.stamp(of: "Start 1: 26/11/26  10-00-00")!
        // Запись журнала: часы моста на 4 с отстают — в оценку не входит.
        _ = clock.crossing(line: "Start 1: 26/11/26  10-00-00", receivedAt: base.addingTimeInterval(-13 - 4), learn: false)
        let r2 = base.addingTimeInterval(20 - 13 + 0.3)
        XCTAssertEqual(clock.crossing(line: "Start 2: 26/11/26  10-00-20", receivedAt: r2), r2)
        // Часы датчика сдвинулись на 6 с: первый такой старт ещё считается опоздавшим…
        let r3 = base.addingTimeInterval(40 - 13 + 0.3 + 6)
        XCTAssertNotEqual(clock.crossing(line: "Start 3: 26/11/26  10-00-40", receivedAt: r3), r3)
        // …второй, пришедший отдельно и с тем же сдвигом, без отметки моста — тоже ещё опоздание: две строки, по отдельности
        // задержанные рывками Wi-Fi на похожее время, раньше принимались за сдвиг часов (стенд 08.12.2026, правило с 08.12 22:20)…
        let r4 = base.addingTimeInterval(60 - 13 + 0.5 + 6)
        XCTAssertNotEqual(clock.crossing(line: "Start 4: 26/11/26  10-01-00", receivedAt: r4), r4)
        // …третий подряд — новый сдвиг, а не опоздание.
        let r5 = base.addingTimeInterval(80 - 13 + 0.4 + 6)
        XCTAssertEqual(clock.crossing(line: "Start 5: 26/11/26  10-01-20", receivedAt: r5), r5)
        // Пачка после обрыва (две строки одновременно) — по-прежнему опоздание.
        let burst = base.addingTimeInterval(120 - 13 + 6)
        XCTAssertEqual(clock.crossing(line: "Start 6: 26/11/26  10-01-40", receivedAt: burst).timeIntervalSince(r5), 20, accuracy: 1.2)
        XCTAssertEqual(clock.crossing(line: "Start 7: 26/11/26  10-01-50", receivedAt: burst.addingTimeInterval(0.01)).timeIntervalSince(r5), 30, accuracy: 1.2)
        // Часы датчика сброшены (батарея) — разница в часы: сразу новая оценка.
        let r8 = base.addingTimeInterval(150)
        XCTAssertEqual(clock.crossing(line: "Start 8: 26/11/26  00-00-05", receivedAt: r8), r8)
        // Строки с отметкой моста («trusted»: опоздать по Wi-Fi не могли) — сдвиг признаётся со второй.
        let t = SensorStartClock()
        let q1 = base.addingTimeInterval(20 - 13 + 0.3)
        XCTAssertEqual(t.crossing(line: "Start 2: 26/11/26  10-00-20", receivedAt: q1, trusted: true), q1)
        let q2 = base.addingTimeInterval(40 - 13 + 0.3 + 6)
        XCTAssertNotEqual(t.crossing(line: "Start 3: 26/11/26  10-00-40", receivedAt: q2, trusted: true), q2)
        let q3 = base.addingTimeInterval(60 - 13 + 0.5 + 6)
        XCTAssertEqual(t.crossing(line: "Start 4: 26/11/26  10-01-00", receivedAt: q3, trusted: true), q3)
    }

    // MARK: Аудит Cursor 08.12 (вечер, пункты 6–10)

    /// Пульт 2.2 сообщает, сколько секунд назад был старт: «S 12 a35» — 3,5 с.
    func testPultStartAgeParsed() {
        if case .started(let b, let early, let age) = PultEvent.parse("S 12 a35") {
            XCTAssertEqual(b, 12); XCTAssertFalse(early); XCTAssertEqual(age ?? -1, 3.5, accuracy: 0.001)
        } else { XCTFail("не разобрано") }
        if case .started(_, let early, let age) = PultEvent.parse("S 7 early a7") {
            XCTAssertTrue(early); XCTAssertEqual(age ?? -1, 0.7, accuracy: 0.001)
        } else { XCTFail("не разобрано") }
        if case .started(_, _, let age) = PultEvent.parse("S 7") { XCTAssertNil(age) } else { XCTFail("не разобрано") }
        // Возраст больше часа сохраняется: такой старт приложение не заводит, если он старше 3 ч, а не делает «сейчас»
        // (находка 10.12.2026).
        if case .started(_, _, let age) = PultEvent.parse("S 7 a999999") { XCTAssertEqual(age ?? -1, 99999.9, accuracy: 0.01) } else { XCTFail("не разобрано") }
    }

    /// Список «на трассе» пульта («K») — это его трасса: пульт занят, пока там кто-то есть.
    func testPultCourseListUpdatesCourse() {
        var p = PultState()
        _ = p.apply(.resync)
        _ = p.apply(.course([PultQueueItem(bib: 7, seconds: 12), PultQueueItem(bib: 12, seconds: 5)]))
        XCTAssertEqual(p.onCourse, [7, 12])
        _ = p.apply(.course([]))
        XCTAssertEqual(p.onCourse, [])
    }

    // MARK: Аудит Cursor 08.12 (вечер)

    /// Последовательный старт: DNF не первого не снимает у датчика первого — «#u» уйдёт, когда он станет первым.
    func testTurnDNFOfNotFirstWaitsForSensorHead() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "tq-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = .turn
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        for (i, b) in [1, 2, 3].enumerated() { s.started(b, at: t0.addingTimeInterval(Double(i) * 10), crossed: true) }
        XCTAssertEqual(s.sensorHead, 1)
        XCTAssertFalse(s.dropFromSensorQueue(2))   // не первый — у датчика пока остаётся
        s.remove(2)
        XCTAssertEqual(s.sensorGhostsToDrop(), 0)  // впереди № 1
        XCTAssertEqual(s.sensorHead, 1)
        s.finished(1)
        XCTAssertEqual(s.sensorHead, 2)            // у датчика первым стал снятый № 2
        XCTAssertEqual(s.sensorGhostsToDrop(), 1)  // — за него «#u»
        XCTAssertEqual(s.sensorHead, 3)
        XCTAssertTrue(s.dropFromSensorQueue(3))    // первый — «#u» сразу
        // Ответы датчика «DNF» на несколько «#u» подряд — не сходы.
        s.expectSensorDNF(); s.expectSensorDNF()
        XCTAssertTrue(s.consumeSensorDNF()); XCTAssertTrue(s.consumeSensorDNF()); XCTAssertFalse(s.consumeSensorDNF())
    }

    /// Сход с пульта (проверяющий 09.12.2026): «#u» шлёт пульт, телефон только ждёт ответ датчика «DNF» — и не
    /// записывает сход тому, кто реально едет. Не первый — ждёт своей очереди, даже когда телефон слать не может.
    func testPultDNFExpectsSensorReplyNotAnotherDNF() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "tp-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = .turn
        let t0 = Date()
        for (i, b) in [1, 2, 3].enumerated() { s.started(b, at: t0.addingTimeInterval(Double(i) * 10), crossed: true) }
        s.pultDNF(2, now: t0)                          // не первый: пульт пошлёт «#u» позже
        XCTAssertFalse(s.onCourse.contains { $0.bib == 2 })
        XCTAssertFalse(s.consumeSensorDNF(now: t0))    // датчику пока ничего не уходило
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: false, now: t0), 0)
        s.finished(1)
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: false, now: t0), 0)   // за № 2 «#u» шлёт пульт, не телефон…
        XCTAssertTrue(s.consumeSensorDNF(now: t0))     // …а его ответ «DNF» — не сход № 3
        XCTAssertEqual(s.sensorHead, 3)
        s.pultDNF(3, now: t0)                          // первый: пульт шлёт «#u» сразу
        XCTAssertTrue(s.consumeSensorDNF(now: t0.addingTimeInterval(20)))   // ответ пульту — без 6-секундного срока
        XCTAssertFalse(s.consumeSensorDNF(now: t0))
        XCTAssertTrue(s.onCourse.isEmpty)
        // Старый пульт 2.2 шлёт «#u» сразу и за не первого: ответ ждём сейчас, своей очереди не держим.
        for (i, b) in [4, 5].enumerated() { s.started(b, at: t0.addingTimeInterval(100 + Double(i) * 10), crossed: true) }
        s.pultDNF(5, deferred: false, now: t0)
        XCTAssertTrue(s.consumeSensorDNF(now: t0))
        s.finished(4)
        XCTAssertEqual(s.sensorGhostsToDrop(now: t0), 0)
        XCTAssertFalse(s.consumeSensorDNF(now: t0))
        // Ручной финиш первого без связи с датчиком — «#u» уйдёт, как только связь будет.
        s.started(6, at: t0.addingTimeInterval(200), crossed: true)
        XCTAssertTrue(s.dropFromSensorQueue(6))
        s.keepSensorGhost(6); s.remove(6)
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: false, now: t0), 0)
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: true, now: t0), 1)
        // Ответ пульту ждётся 60 с, не до конца тренировки: потерянная строка «DNF» не глотает сход через 20 минут.
        s.started(8, at: t0.addingTimeInterval(250), crossed: true)
        s.pultDNF(8, now: t0)
        XCTAssertFalse(s.consumeSensorDNF(now: t0.addingTimeInterval(61)))
        // Сброс трассы забывает ожидания ответов пульту.
        s.started(7, at: t0.addingTimeInterval(300), crossed: true)
        s.pultDNF(7, now: t0); s.clearCourse()
        XCTAssertFalse(s.consumeSensorDNF(now: t0))
    }

    /// Отмена DNF возвращает спортсмена — за него «#u» уже не уйдёт.
    func testTurnDNFUndoForgetsGhost() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "tu-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = .turn
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        s.started(1, at: t0, crossed: true); s.started(2, at: t0.addingTimeInterval(10), crossed: true)
        let two = s.onCourse[1]
        XCTAssertFalse(s.dropFromSensorQueue(2)); s.remove(2)
        s.restore(two, at: 1)
        s.finished(1)
        XCTAssertEqual(s.sensorGhostsToDrop(), 0)
        XCTAssertEqual(s.nextFinisher, 2)
    }

    /// Параллель: финиш, стартовавший до «Старт готов» нового заезда, — из прошлого заезда, с его номером.
    func testParallelLateFinishBelongsToPreviousHeat() {
        let h = ParallelHeat(defaults: UserDefaults(suiteName: "pl-\(UUID().uuidString)")!)
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        h.markStart(at: t0)
        XCTAssertFalse(h.belongsToPrevious(start: t0.addingTimeInterval(-30)))   // прошлого заезда ещё не было
        let first = RaceResult(date: t0.addingTimeInterval(30), athlete: h.bib(lane: 1), mode: "m", text: "30.000")
        h.record(first, lane: 1)
        h.nextHeat()                                     // номера сдвинулись, результаты очищены
        h.markStart(at: t0.addingTimeInterval(60))
        XCTAssertTrue(h.belongsToPrevious(start: t0))                              // стартовал в прошлом заезде
        XCTAssertFalse(h.belongsToPrevious(start: t0.addingTimeInterval(60.3)))    // стартовал в этом
        let late = h.previousLane(for: "00:31.200")      // без номера датчика — первая дорожка прошлого заезда без времени
        XCTAssertEqual(late?.id, 2)
        XCTAssertEqual(late?.bib, 2)                     // номер прошлого заезда, а не сдвинутый
        XCTAssertFalse(h.hasResult(lane: 1))
    }

    // MARK: 100 прогонов, рой помех (08.12)

    /// Строка без отметки моста, пришедшая пачкой: точное совпадение со стартом соседа — номер под сомнением.
    func testUnsureLineFlagsLateRival() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "un-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = .ski
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        s.started(503, at: t0, crossed: true)
        s.started(504, at: t0.addingTimeInterval(2.8), crossed: true)
        // Финиш № 503 (66,53) пришёл на 2,5 с позже — совпал со стартом № 504 на 0,33 с.
        let now = t0.addingTimeInterval(66.53 + 2.5)
        XCTAssertEqual(s.finisherMatch(runTime: 66.53, at: now).bib, 504)
        XCTAssertFalse(s.finisherMatch(runTime: 66.53, at: now).ambiguous)            // строка с отметкой моста — верим
        XCTAssertTrue(s.finisherMatch(runTime: 66.53, at: now, unsure: true).ambiguous) // без отметки и пачкой — сомнение
        XCTAssertTrue(s.doubtNote(for: 504, runTime: 66.53, at: now, unsure: true).contains("503"))
    }

    /// Финиш, который по времени лучше подходит уже финишировавшему, — под сомнением (вторая ошибка вслед за первой).
    func testFinishFitsFinishedRiderIsDoubtful() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "fr-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = .ski
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        s.started(502, at: t0, crossed: true)
        s.started(503, at: t0.addingTimeInterval(1.7), crossed: true)
        // Опоздавший финиш № 502 достался № 503 (с пометкой), № 503 снят с трассы.
        s.finished(503, at: t0.addingTimeInterval(16.6))
        // Настоящий финиш № 503: по времени ближе к старту № 503, чем к № 502.
        let now = t0.addingTimeInterval(1.7 + 92.53)
        let m = s.finisherMatch(runTime: 92.53, at: now)
        XCTAssertEqual(m.bib, 502)
        XCTAssertTrue(m.ambiguous)
        XCTAssertTrue(s.doubtNote(for: 502, runTime: 92.53, at: now).contains("503"))
        // Обычный случай: свой старт точный — сомнения нет.
        XCTAssertFalse(s.finisherMatch(runTime: 92.53 + 1.7, at: now).ambiguous)
    }

    /// После шорт-трека номер датчика ждёт подтверждения: без ответа «?z» повтор нужен (на пустую трассу).
    func testSensorIdRestoreWaitsForSensorReply() {
        let d = UserDefaults.standard
        let keys = [SettingKey.sensorNum, SettingKey.sensorTotal, ModeSetup.savedNumKey, ModeSetup.savedTotalKey, ModeSetup.restorePendingKey, SettingKey.mode]
        let saved = keys.map { d.object(forKey: $0) }
        defer { for (k, v) in zip(keys, saved) { if let v { d.set(v, forKey: k) } else { d.removeObject(forKey: k) } } }
        d.set(1, forKey: SettingKey.sensorNum); d.set(2, forKey: SettingKey.sensorTotal)
        _ = ModeSetup.apply(.shortTrack)
        XCTAssertFalse(ModeSetup.restorePending)
        let back = ModeSetup.apply(.ski)
        XCTAssertEqual(back.first, Cmd.sensorId(1, of: 2))
        XCTAssertTrue(ModeSetup.restorePending)
        XCTAssertFalse(ModeSetup.needsRestore(for: .ski))                          // настройки уже «из 2»
        XCTAssertTrue(ModeSetup.needsRestore(for: .ski, includePending: true))    // но датчик не подтвердил
        ModeSetup.sensorReported(SensorConfig.parse("z: !=0115_i=2-2_ver=3.3_b=1")!)   // ответил финишный — не тот
        XCTAssertTrue(ModeSetup.restorePending)
        ModeSetup.sensorReported(SensorConfig.parse("z: !=0115_i=1-2_ver=3.3_b=1")!)
        XCTAssertFalse(ModeSetup.restorePending)
        XCTAssertFalse(ModeSetup.needsRestore(for: .ski, includePending: true))
    }

    func testClockCorrectionClamped() {
        XCTAssertEqual(ClockCorrection.clamped(2_680_000), 20_000)
        XCTAssertEqual(ClockCorrection.clamped(-1e9), -20_000)
        XCTAssertEqual(ClockCorrection.clamped(.nan), 0)
        XCTAssertEqual(ClockCorrection.clamped(2680), 2680)
    }

}

/// Проверки третьего круга проверяющих (09.12.2026), приведённые к варианту «а» для условий.
final class ReviewRoundProbeTests: XCTestCase {
    private func day0() -> Date { Calendar.current.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_800_000_000))! }
    private var ud: UserDefaults!
    private var url: URL!
    private func tmpStore() -> ResultsStore {
        url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let u = url!
        addTeardownBlock { try? FileManager.default.removeItem(at: u) }
        ud = UserDefaults(suiteName: "probe-\(UUID().uuidString)")!
        return ResultsStore(fileURL: url, defaults: ud)
    }
    private func cond(_ s: String) -> TrainingConditions { var c = TrainingConditions(); c.track = s; return c }
    private func r(_ d: Date, _ bib: Int, _ mode: String, _ text: String, demo: Bool = false) -> RaceResult {
        RaceResult(date: d, athlete: bib, mode: mode, text: text, demo: demo ? true : nil)
    }

    func testK_conditionsNotAdoptedAndPersist() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9)); st.endTraining(now: at(11))
        st.setConditions(cond("склон B"), for: at(16))
        st.startNewTraining(deletePrevious: false, now: at(17))
        XCTAssertEqual(st.conditions(for: at(18)).track, "")
        XCTAssertEqual(st.conditions(for: at(10)).track, "")
        st.setConditions(cond("вечер"), for: at(18))
        let again = ResultsStore(fileURL: url, defaults: ud)
        XCTAssertEqual(again.conditions(for: at(10)).track, "")
        XCTAssertEqual(again.conditions(for: at(18)).track, "вечер")
        XCTAssertEqual(again.conditions(for: at(16)).track, "склон B")
    }
    func testK_mergeConditionsKeepsOwn() {          // MC05, MC02
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.setConditions(cond("своё"), for: at(9.5))
        let ownKey = st.conditionsKey(for: at(9.5))
        st.mergeConditions([ownKey: cond("чужое")])
        XCTAssertEqual(st.conditions(for: at(9.5)).track, "своё")
        let later = at(9 + 5.0 / 60)
        st.mergeConditions([ResultsStore.dayKey(later) + "|" + String(Int(later.timeIntervalSince1970)): cond("чужое2")])
        XCTAssertEqual(st.conditions(for: at(9.5)).track, "своё")
    }
    func testK_mergeConditionsRemapLaterStartGoesToOwnTraining() {   // MC04
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9)); st.endTraining(now: at(11))
        st.startNewTraining(deletePrevious: false, now: at(17))
        let f = at(17 + 5.0 / 60)
        st.mergeConditions([ResultsStore.dayKey(f) + "|" + String(Int(f.timeIntervalSince1970)): cond("вечер")])
        XCTAssertEqual(st.conditions(for: at(18)).track, "вечер")
        XCTAssertEqual(st.conditions(for: at(10)).track, "")
    }
    func testK_mergeConditionsSecondDayOfForeignTraining() {       // MC03
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(17 + 59.0 / 60))   // свою тоже не закончили
        let fs = at(18)
        st.mergeConditions([ResultsStore.dayKey(at(24 + 10)) + "|" + String(Int(fs.timeIntervalSince1970)): cond("день 2")])
        XCTAssertEqual(st.conditions(for: at(24 + 10)).track, "день 2")
        XCTAssertEqual(st.conditions(for: at(19)).track, "")
    }
    func testK_mergeEmptyConditionsIgnored() {   // MC06
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.mergeConditions([ResultsStore.dayKey(at(9)): cond("старое на день")])
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.mergeConditions([ResultsStore.dayKey(at(9)): cond("старое на день")])
        let k = st.conditionsKey(for: at(9.5))
        st.mergeConditions([k + "x": TrainingConditions()])
        st.mergeConditions([ResultsStore.dayKey(at(9)) + "|" + String(Int(at(9).timeIntervalSince1970)): TrainingConditions()])
        XCTAssertFalse(st.conditionsByDay.values.contains { $0.isEmpty })
    }
    func testK_currentDayAfterEnd() {
        let st = tmpStore()
        let end = Date().addingTimeInterval(-60)
        st.startNewTraining(deletePrevious: false, now: end.addingTimeInterval(-3600))
        XCTAssertLessThan(abs(st.currentDay.timeIntervalSinceNow), 5)      // идёт — сейчас
        st.endTraining(now: end)
        if Calendar.current.isDateInToday(end) { XCTAssertEqual(st.currentDay, end) }   // закончена сегодня — она
        else { XCTAssertLessThan(abs(st.currentDay.timeIntervalSinceNow), 5) }
    }
    func testK_boardAfterEndIsTrainingsLastDay() {  // BI02
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(18))
        st.addManual("28.00", athlete: 1, mode: "Лыжи", now: at(19))
        st.endTraining(now: at(19.5))
        XCTAssertEqual(st.boardItems(now: at(24 + 10)).map(\.text), ["28.00"])
    }
    func testK_sharedOnlyTrainingNotWholeDay() {     // BI04
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.endTraining(now: at(11))
        st.addManual("31.00", athlete: 1, mode: "Лыжи", now: at(12))
        XCTAssertEqual(st.sharedItems(now: at(13)).map(\.text), ["30.00"])
    }
    func testK_itemsForModeAndKind() {               // IT01, IT02, IT03
        let st = tmpStore()
        let now = Date()
        st.startNewTraining(deletePrevious: false, now: now.addingTimeInterval(-600))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: now.addingTimeInterval(-300))
        st.addManual("9.80", athlete: 2, mode: "Челнок", now: now.addingTimeInterval(-200))
        st.addManual("25.00", athlete: 3, mode: "Лыжи", now: now.addingTimeInterval(-60), demo: true)
        XCTAssertEqual(st.items(for: "Лыжи").map(\.athlete), [3])
        XCTAssertEqual(st.items(for: "Челнок").map(\.athlete), [2])
        XCTAssertEqual(st.boardDeletion(mode: "Лыжи").map(\.athlete), [3])   // удаляется ровно показанное
    }
    func testK_sampleInsideWindow() {                // SW01, SW02
        let st = tmpStore()
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        st.addSampleTraining(mode: "Лыжи", now: now)
        XCTAssertFalse(st.items.isEmpty)
        for x in st.items {
            XCTAssertGreaterThan(x.date, now.addingTimeInterval(-ResultsStore.sampleWindow))
            XCTAssertLessThanOrEqual(x.date, now)
        }
    }
    func testK_liveAttemptsInShownMode() {          // LA01, LA03
        let t = Date(timeIntervalSince1970: 1_800_000_000)
        let cur = [r(t, 1, "Лыжи", "30.00"), r(t + 60, 1, "Лыжи", "29.00"), r(t + 120, 1, "Челнок", "9.80"),
                   r(t, 2, "Лыжи", "31.00"), r(t + 60, 2, "Лыжи", "DNF")]
        let live = LiveAthlete.build(current: cur, all: cur, onCourse: [], name: { _ in nil }, benchmarks: [:])
        XCTAssertEqual(live.first { $0.bib == "001" }?.attempts, 1)
        XCTAssertEqual(live.first { $0.bib == "002" }?.attempts, 2)
    }
    func testK_titleNonGregorianCalendar() {         // TG02
        var cal = Calendar(identifier: .hebrew); cal.timeZone = TimeZone(identifier: "Europe/Moscow")!
        var g = Calendar(identifier: .gregorian); g.timeZone = cal.timeZone
        let s = g.date(from: DateComponents(year: 2026, month: 12, day: 8, hour: 18))!
        let b = TrainingBounds(past: [], currentStart: s, currentEnd: nil)
        let next = s.addingTimeInterval(16 * 3600)
        XCTAssertEqual(b.title(b.key(next, calendar: cal), calendar: cal), "Тренировка с 08.12 18:00")
    }
    func testK_revisionBumps() {                      // RV01
        let st = tmpStore()
        let r0 = st.revision
        st.addManual("30.00", athlete: 1, mode: "Лыжи")
        XCTAssertNotEqual(st.revision, r0)
    }
    func testK_competitionAtStartMoment() {          // FN02
        let st = tmpStore(); let cid = UUID()
        let s = Date(timeIntervalSince1970: 1_800_000_000)
        st.startNewTraining(deletePrevious: false, now: s)
        st.competitionTag = { cid }
        st.addManual("30.00", athlete: 7, mode: "Лыжи", now: s)
        XCTAssertEqual(st.items.first?.competition, cid)
    }
    func testK_attemptsPreferEndedCurrentAcrossMidnight() {   // A04
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let items = [r(at(24 + 11), 1, "Лыжи", "31.00"), r(at(24 + 9), 1, "Лыжи", "30.00")]
        let a = TodayAttempts(items: items, trainingStart: at(18), trainingEnd: at(24 + 10),
                              pastTrainings: [.init(start: at(18), end: at(24 + 10))], now: at(24 + 12))
        XCTAssertEqual(a.attempts[1]?.map(\.text), ["30.00"])
    }
}

/// Проверки мутационного тестирования 4-го круга (09.12.2026): ловят изменения, которые прежние тесты пропускали.
final class MutationKillTests: XCTestCase {
    private func day0(_ cal: Calendar = .current) -> Date {
        cal.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_800_000_000))!
    }
    private func tmpStore() -> ResultsStore {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
    }

    // Гонщик стартовал после последнего финиша и ещё на трассе — тренировка не кончается; старт, оставшийся на трассе
    // с прошлой тренировки (раньше «Новая тренировка»), не активность новой.
    func testIdleCountsLaterStartNotStaleOne() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        XCTAssertEqual(ResultsStore.activeUntil(start: t0, activities: [t0 + 600, t0 + 5400]).end, t0 + 5400)
        XCTAssertEqual(ResultsStore.activeUntil(start: t0, activities: [t0 - 3 * 3600]).end, t0)
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: t0)
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: t0 + 600)
        let acts = st.currentItems.map(\.date) + [t0 + 5400]
        XCTAssertFalse(st.endIfIdle(activities: acts, allowed: true, now: t0 + 600 + ResultsStore.idleLimit + 60))
        XCTAssertTrue(st.isTrainingActive)
    }

    // Порог — ровно 2 часа (просьба Алексея), а не «примерно».
    func testIdleLimitIsTwoHours() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        XCTAssertEqual(ResultsStore.idleLimit, 2 * 3600)
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: t0)
        XCTAssertFalse(st.endIfIdle(activities: [], allowed: true, now: t0 + 2 * 3600 - 30))
        XCTAssertTrue(st.endIfIdle(activities: [], allowed: true, now: t0 + 2 * 3600 + 1))
    }

    // Пометка «закончена сама» снимается новой тренировкой и на диске — после перезапуска её нет.
    func testAutoEndedMarkClearedOnDiskByNewTraining() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let st = ResultsStore(fileURL: url, defaults: ud)
        st.startNewTraining(deletePrevious: false, now: t0)
        st.endIfIdle(activities: [], allowed: true, now: t0 + 3 * 3600)
        st.startNewTraining(deletePrevious: false, now: t0 + 4 * 3600)
        XCTAssertNil(ResultsStore(fileURL: url, defaults: ud).autoEndedAt)
    }

    // Запись «на день» этой версии не становится «прежней» после перезапуска и к тренировке не подставляется.
    func testNewDayConditionsStayNonLegacyAfterRestart() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let st = ResultsStore(fileURL: url, defaults: ud)
        var morning = TrainingConditions(); morning.track = "утро до старта"
        st.setConditions(morning, for: at(7))
        let again = ResultsStore(fileURL: url, defaults: ud)
        again.startNewTraining(deletePrevious: false, now: at(9))
        XCTAssertEqual(again.conditions(for: at(10)).track, "")
        XCTAssertEqual(again.conditions(for: at(7)).track, "утро до старта")
    }

    // Чужая тренировка: в пределах 15 минут — своя ближайшая; дальше — не своя.
    func testMergeConditionsWindowAndNearestOwn() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        func key(_ d: Date) -> String { ResultsStore.dayKey(d) + "|" + String(Int(d.timeIntervalSince1970)) }
        var x = TrainingConditions(); x.track = "чужие"
        // Две свои рядом (9:00 и «Новая» поверх в 9:08) — чужая 9:10 ложится в ближайшую, 9:08.
        let two = tmpStore()
        two.startNewTraining(deletePrevious: false, now: at(9))
        two.startNewTraining(deletePrevious: false, now: at(9 + 8.0 / 60))
        two.mergeConditions([key(at(9 + 10.0 / 60)): x])
        XCTAssertEqual(two.conditions(for: at(9 + 9.0 / 60)).track, "чужие")
        XCTAssertEqual(two.conditions(for: at(9 + 2.0 / 60)).track, "")
        // 12 минут — та же тренировка; ровно 15 — тоже; 30 — уже нет.
        for (minutes, expected) in [(12.0, "чужие"), (15.0, "чужие"), (30.0, "")] {
            let st = tmpStore()
            st.startNewTraining(deletePrevious: false, now: at(9))
            st.mergeConditions([key(at(9 + minutes / 60)): x])
            XCTAssertEqual(st.conditions(for: at(10)).track, expected, "\(minutes) мин")
        }
    }

    // Точный ключ своей тренировки главнее сопоставленного чужого, даже если тот раньше по сортировке.
    func testMergeConditionsExactKeyWinsOverMapped() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        func key(_ d: Date) -> String { ResultsStore.dayKey(d) + "|" + String(Int(d.timeIntervalSince1970)) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        var exact = TrainingConditions(); exact.track = "точно эта"
        var near = TrainingConditions(); near.track = "соседний телефон"
        st.mergeConditions([key(at(9 - 5.0 / 60)): near, key(at(9)): exact])
        XCTAssertEqual(st.conditions(for: at(9.5)).track, "точно эта")
    }

    // Тренировку закончили вчера — сегодняшние условия не уходят во вчерашнюю.
    func testCurrentDayAfterTrainingEndedYesterday() {
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: Date().addingTimeInterval(-30 * 3600))
        st.endTraining(now: Date().addingTimeInterval(-26 * 3600))
        XCTAssertLessThan(abs(st.currentDay.timeIntervalSinceNow), 5)
    }

    // Забытую тренировку закончили наутро — табло показывает её последний день с результатами, а не пусто.
    func testBoardAfterForgottenTrainingEndedNextMorning() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(18))
        st.addManual("28.00", athlete: 1, mode: "Лыжи", now: at(19))
        st.endTraining(now: at(24 + 9))
        XCTAssertEqual(st.boardItems(now: at(24 + 10)).map(\.text), ["28.00"])
    }

    // Тренировку не начинали ни разу — вчерашнее не на табло и не у родителей.
    func testNeverStartedBoardIsTodayOnly() {
        let st = tmpStore()
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: Date().addingTimeInterval(-86_400))
        XCTAssertTrue(st.boardItems().isEmpty)
        XCTAssertTrue(st.sharedItems().isEmpty)
    }

    // «Удалить этот протокол»: только выбранный вид; без начатой тренировки — только показанное, не вся история.
    func testProtocolDeletionModeAndNeverStarted() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: t0)
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: t0 + 60)
        st.addManual("9.80", athlete: 2, mode: "Челнок", now: t0 + 120)
        let shown = st.currentItems.filter { $0.mode == "Лыжи" }
        XCTAssertEqual(st.protocolDeletion(current: true, shown: shown, mode: "Лыжи").map(\.athlete), [1])
        let fresh = tmpStore()
        fresh.addManual("30.00", athlete: 1, mode: "Лыжи", now: t0)
        fresh.addManual("31.00", athlete: 1, mode: "Лыжи", now: t0 + 86_400)
        let today = fresh.items.filter { $0.text == "31.00" }
        XCTAssertEqual(fresh.protocolDeletion(current: true, shown: today, mode: "Лыжи").map(\.text), ["31.00"])
    }

    // Прежняя запись «на день» — запасная только для тренировок того дня, не для промежутка после тренировки.
    func testLegacyDayConditionsNotForGapAfterTraining() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        var old = TrainingConditions(); old.track = "старая запись дня"
        ud.set(try? JSONEncoder().encode([ResultsStore.dayKey(at(9)): old]), forKey: ResultsStore.conditionsKey)
        let st = ResultsStore(fileURL: url, defaults: ud)
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.endTraining(now: at(11))
        XCTAssertEqual(st.conditions(for: at(10)).track, "старая запись дня")
        XCTAssertEqual(st.conditions(for: at(14)).track, "")
    }

    // Чужой результат ровно в момент начала своей тренировки — в ней (граница включительно).
    func testOwnTrainingStartInclusive() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9)); st.endTraining(now: at(11))
        XCTAssertEqual(st.ownTraining(containing: [at(9)], now: at(20))?.start, at(9))
        st.startNewTraining(deletePrevious: false, now: at(17))
        XCTAssertEqual(st.ownTraining(containing: [at(10), at(18)], now: at(19))?.start, at(17))   // в окне — последняя
    }

    // ===== Круг 5 (09.12.2026) =====
    // «Не надо» помнится после перезапуска; «Новая тренировка» снимает его и на диске.
    func testAfterEndDismissedPersistsAndIsClearedOnDisk() {
        let base = Date(timeIntervalSince1970: 1_700_000_000); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let st = ResultsStore(fileURL: url, defaults: ud)
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.endIfIdle(activities: st.currentItems.map(\.date), allowed: true, now: at(12.5))
        st.addManual("28.00", athlete: 1, mode: "Лыжи", now: at(13))
        st.dismissResultsAfterAutoEnd(now: at(13.1))
        XCTAssertTrue(ResultsStore(fileURL: url, defaults: ud).runsAfterAutoEnd(now: at(13.2)).results.isEmpty)
        st.startNewTraining(deletePrevious: false, now: at(14))
        XCTAssertNil(ResultsStore(fileURL: url, defaults: ud).afterEndDismissed)
    }

    // Склонение «заезд» на всех формах.
    func testRunsWordForms() {
        let expected: [Int: String] = [0: "заездов", 1: "заезд", 3: "заезда", 4: "заезда", 5: "заездов", 12: "заездов",
                                       14: "заездов", 22: "заезда", 101: "заезд", 111: "заездов", 112: "заездов"]
        for (n, w) in expected { XCTAssertEqual(IdleTraining.runsWord(n), w, "\(n)") }
    }

    // Пометка: час без нуля впереди, месяц словом в родительном падеже.
    func testAutoEndedWhenExactText() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        XCTAssertEqual(IdleTraining.when(at(9), now: at(10)), "в 9:00")
        let f = DateFormatter(); f.locale = Locale(identifier: "ru_RU"); f.calendar = Calendar(identifier: .gregorian)
        f.dateFormat = "d MMMM"                                                 // день — в поясе телефона
        XCTAssertEqual(IdleTraining.when(at(19), now: at(24 + 9)), f.string(from: at(19)) + " в 19:00")
    }

    // Закончена сегодня: условия — к ПОСЛЕДНЕМУ результату; без результатов — к концу тренировки, а не к «сейчас».
    func testCurrentDayLastOfSeveralAndEmptyTraining() {
        let now = Date()
        guard Calendar.current.isDate(now.addingTimeInterval(-3 * 3600), inSameDayAs: now) else { return }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: now.addingTimeInterval(-3 * 3600))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: now.addingTimeInterval(-2.5 * 3600))
        st.addManual("29.00", athlete: 1, mode: "Лыжи", now: now.addingTimeInterval(-1.5 * 3600))
        st.endTraining(now: now.addingTimeInterval(-60))
        XCTAssertEqual(st.currentDay, now.addingTimeInterval(-1.5 * 3600))
        let empty = tmpStore()
        empty.startNewTraining(deletePrevious: false, now: now.addingTimeInterval(-2 * 3600))
        empty.endTraining(now: now.addingTimeInterval(-3600))
        XCTAssertEqual(empty.currentDay, now.addingTimeInterval(-3600))
    }

    // (иначе новая запись этого дня «до тренировки» подставилась бы к тренировке).
    func testMergeLegacyDaysRecordedPersistedAndOnlyWithRecord() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        var old = TrainingConditions(); old.track = "старая запись дня"
        let day = ResultsStore.dayKey(at(9))
        let st = ResultsStore(fileURL: url, defaults: ud)
        st.mergeTrainings([.init(start: at(9), end: at(11))])
        st.mergeConditions([day: old], legacyDays: [day])
        XCTAssertEqual(st.conditions(for: at(10)).track, "старая запись дня")
        XCTAssertEqual(ResultsStore(fileURL: url, defaults: ud).conditions(for: at(10)).track, "старая запись дня")
        let other = tmpStore()
        other.mergeConditions([:], legacyDays: [ResultsStore.dayKey(at(24 + 9))])
        var fresh = TrainingConditions(); fresh.track = "до тренировки"
        other.setConditions(fresh, for: at(24 + 7))
        other.startNewTraining(deletePrevious: false, now: at(24 + 9))
        XCTAssertEqual(other.conditions(for: at(24 + 10)).track, "")
    }

}

/// Проверки мутационного тестирования 6-го круга (09.12.2026).
final class R63KillTests: XCTestCase {
    private func day0(_ cal: Calendar = .current) -> Date {
        cal.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_800_000_000))!
    }
    private func tmpStore() -> ResultsStore {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
    }
    /// Тренировка 9:00, заезд 10:00, закончилась сама в 12:30 (конец — 10:00).
    private func autoEnded(_ st: ResultsStore, _ at: (Double) -> Date) {
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(st.endIfIdle(activities: st.currentItems.map(\.date), allowed: true, now: at(12.5)))
        XCTAssertEqual(st.trainingEnd, at(10))
    }

    // Запас часов 5 мин: запись на 2 мин «из будущего» — активность, на 10 мин — нет (AU1, AU2, AU3).
    func testR63_clockSlackWindow() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        XCTAssertEqual(ResultsStore.activeUntil(start: t0, activities: [t0 + 600, t0 + 1020], now: t0 + 900).end, t0 + 1020)
        XCTAssertEqual(ResultsStore.activeUntil(start: t0, activities: [t0 + 600, t0 + 1500], now: t0 + 900).end, t0 + 600)
        XCTAssertEqual(ResultsStore.activeUntil(start: t0, activities: [t0 + 600, t0 + 4 * 3600], now: t0 + 900).end, t0 + 600)
    }

    // Старт заезда считается только для правдоподобного времени — до 30 мин (AD2, AD3, AD4); после DSQ — по исходному.
    func testR63_runStartBounds() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let ok = RaceResult(date: t0 + 3600, athlete: 1, mode: "Лыжи", text: "25:00.00")
        XCTAssertEqual(ResultsStore.activityDates([ok]).sorted(), [t0 + 2100, t0 + 3600])
        let edge = RaceResult(date: t0 + 3600, athlete: 1, mode: "Лыжи", text: "30:00.00")
        XCTAssertEqual(ResultsStore.activityDates([edge]).sorted(), [t0 + 1800, t0 + 3600])
        let tooLong = RaceResult(date: t0 + 5 * 3600, athlete: 1, mode: "Лыжи", text: "1:55:00.00")
        XCTAssertEqual(ResultsStore.activityDates([tooLong]), [t0 + 5 * 3600])
        var dsq = RaceResult(date: t0 + 3600, athlete: 1, mode: "Лыжи", text: "DSQ"); dsq.dsqFrom = "25:00.00"
        XCTAssertEqual(ResultsStore.activityDates([dsq]).sorted(), [t0 + 2100, t0 + 3600])
    }

    // Закончили кнопкой — поздний финиш тренировку не открывает (RO1).
    func testR63_manualEndNeverReopens() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.endTraining(now: at(10.5))
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(10.7))
        XCTAssertFalse(st.reopenIfContinued(starts: [at(10.8)], now: at(10.9)))
        XCTAssertFalse(st.isTrainingActive)
        XCTAssertEqual(st.trainingEnd, at(10.5))
    }

    // Граница 2 ч включительно; 3 ч — уже нет (RO2, RO3).
    func testR63_reopenWindowBoundary() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let a = tmpStore(); autoEnded(a, at)
        a.addManual("DNF", athlete: 2, mode: "Лыжи", now: at(12))            // ровно 2 ч после конца (10:00)
        XCTAssertTrue(a.reopenIfContinued(now: at(12.6)))
        let b = tmpStore(); autoEnded(b, at)
        b.addManual("DNF", athlete: 2, mode: "Лыжи", now: at(13))            // 3 ч после конца
        XCTAssertFalse(b.reopenIfContinued(now: at(13.1)))
    }

    // Старты гонщиков на трассе: до конца, «из будущего» — не продолжение; в пределах 2 ч — продолжение (RO4–RO6).
    func testR63_reopenByStarts() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        XCTAssertFalse(st.reopenIfContinued(starts: [at(9.9)], now: at(12.6)))                 // старт до конца
        XCTAssertFalse(st.reopenIfContinued(starts: [at(11)], now: at(10.5)))                  // старт «из будущего»
        XCTAssertFalse(st.isTrainingActive)
        XCTAssertTrue(st.reopenIfContinued(starts: [at(11)], now: at(12.6)))                   // на трассе с 11:00
        XCTAssertTrue(st.isTrainingActive)
    }

    // Поздний финиш через 2,5 ч, но старт его заезда — через 1 ч 50 мин после конца: продолжение (RO7).
    // Финиш через 2,5 ч заезда 2 ч 36 мин (старт раньше конца) — не продолжение (RO8).
    func testR63_reopenUsesRunStartAfterEndOnly() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let a = tmpStore(); autoEnded(a, at)
        a.addManual("25:00.00", athlete: 2, mode: "Лыжи", now: at(12.3))       // старт 11:53 — 1 ч 53 мин от конца
        XCTAssertTrue(a.reopenIfContinued(now: at(12.6)))
        let b = tmpStore(); autoEnded(b, at)
        b.addManual("2:36:00.00", athlete: 2, mode: "Лыжи", now: at(12.5))
        XCTAssertFalse(b.reopenIfContinued(now: at(12.6)))
    }

    // Служебная запись «Журнал моста» в пределах 2 ч — продолжение (RO9 / OA4); соревнование и запись
    // «из будущего» — нет (OA2, OA6); финиш через 2 мин «из будущего» — да (OA8).
    func testR63_reopenFilters() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let j = tmpStore(); autoEnded(j, at)
        j.addManual("9.80", athlete: nil, mode: ResultsStore.journalMode, now: at(11))
        XCTAssertTrue(j.reopenIfContinued(now: at(12.6)))
        let c = tmpStore(); autoEnded(c, at)
        c.addCompetitionManual("31.00", athlete: 3, competition: UUID(), run: 1, mode: "Лыжи", now: at(11))
        XCTAssertFalse(c.reopenIfContinued(now: at(12.6)))
        XCTAssertNil(c.runsAfterAutoEnd(now: at(12.6)).start)
        let f = tmpStore(); autoEnded(f, at)
        f.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(11.5))         // часы ушли вперёд на 50 мин
        XCTAssertFalse(f.reopenIfContinued(now: at(10.7)))
        XCTAssertNil(f.runsAfterAutoEnd(now: at(10.7)).start)
        let s = tmpStore(); autoEnded(s, at)
        s.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(11) + 120)     // на 2 мин впереди часов телефона
        XCTAssertTrue(s.reopenIfContinued(now: at(11)))
    }

    // Продолжение снимает конец, пометку, «Не надо» и на диске; прошлые тренировки остаются (RO10, RO12, RO14–RO16).
    func testR63_reopenClearsStateOnDisk() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let st = ResultsStore(fileURL: url, defaults: ud)
        st.startNewTraining(deletePrevious: false, now: at(6)); st.endTraining(now: at(7))   // утренняя
        autoEnded(st, at)
        st.addManual("28.00", athlete: 1, mode: "Лыжи", now: at(13))           // после перерыва 3 ч
        st.dismissResultsAfterAutoEnd(now: at(13.1))
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(11.5))         // поздний журнал: 1,5 ч после конца
        XCTAssertTrue(st.reopenIfContinued(now: at(13.2)))
        XCTAssertEqual(st.afterEndDismissed, at(13.1))                          // «Не надо» помнится
        XCTAssertEqual(st.verifiedUntil, at(10))
        XCTAssertEqual(st.pastTrainings.map(\.start), [at(6)])
        let again = ResultsStore(fileURL: url, defaults: ud)
        XCTAssertTrue(again.isTrainingActive)
        XCTAssertNil(again.autoEndedAt)
        XCTAssertNil(again.trainingEnd)
        XCTAssertEqual(again.verifiedUntil, at(10))
        XCTAssertEqual(again.pastTrainings.map(\.start), [at(6)])
    }

    // Плашка: старт «из будущего» и старт больше 2 ч назад — не «на трассе» (RA5, RA6); серия после перерыва ровно
    // 2 ч — та же серия (RA7).
    func testR63_afterEndFreshStartsAndSeriesBoundary() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        XCTAssertNil(st.runsAfterAutoEnd(starts: [at(14)], now: at(13)).start)        // «из будущего»
        XCTAssertNil(st.runsAfterAutoEnd(starts: [at(12.5)], now: at(15)).start)      // забытый, 2,5 ч назад
        st.addManual("28.00", athlete: 1, mode: "Лыжи", now: at(13))
        st.addManual("27.00", athlete: 2, mode: "Лыжи", now: at(15))                  // ровно 2 ч
        let r = st.runsAfterAutoEnd(now: at(15.1))
        XCTAssertEqual(r.start, at(13) - 28); XCTAssertEqual(r.results.count, 2)      // с её старта
    }

    // Последний результат внутри тренировки, а не вне её; без результатов в тренировках — последний вообще (LT1–LT3).
    func testR63_latestTrainingKey() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.mergeTrainings([.init(start: at(9), end: at(10)), .init(start: at(14), end: at(15))])
        let r = [RaceResult(date: at(9.5), athlete: 1, mode: "Лыжи", text: "30.00"),
                 RaceResult(date: at(14.5), athlete: 1, mode: "Лыжи", text: "31.00"),
                 RaceResult(date: at(16), athlete: 1, mode: "Лыжи", text: "32.00")]
        XCTAssertEqual(st.latestTrainingKey(r), st.bounds.key(at(14.5)))
        let outside = [RaceResult(date: at(8), athlete: 1, mode: "Лыжи", text: "30.00"),
                       RaceResult(date: at(16), athlete: 1, mode: "Лыжи", text: "32.00")]
        XCTAssertEqual(st.latestTrainingKey(outside), st.bounds.key(at(16)))
    }

    // Запись дня копии — прежняя, только если у телефона нет своей записи этого дня (MC2).
    func testR63_legacyNotMarkedOverOwnDayRecord() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        var mine = TrainingConditions(); mine.track = "своя на день"
        st.setConditions(mine, for: at(7))
        let day = ResultsStore.dayKey(at(7))
        var old = TrainingConditions(); old.track = "из копии"
        st.mergeConditions([day: old], legacyDays: [day])
        XCTAssertFalse(st.legacyConditionDays.contains(day))
        st.startNewTraining(deletePrevious: false, now: at(9))
        XCTAssertEqual(st.conditions(for: at(10)).track, "")
    }

    // Год в пометке — календарный (29.12.2025 — «2025», а не год недели «2026») (IW2); «Пришло 11/21 заездов» (IC1, IC2).
    func testR63_whenYearAndCameText() {
        var c = DateComponents(); c.year = 2025; c.month = 12; c.day = 29; c.hour = 19
        let d = Calendar(identifier: .gregorian).date(from: c)!
        XCTAssertEqual(IdleTraining.when(d, now: d.addingTimeInterval(200 * 86_400)), "29 декабря 2025 в 19:00")
        XCTAssertEqual(IdleTraining.cameText(11), "Пришло 11 заездов")
        XCTAssertEqual(IdleTraining.cameText(21), "Пришёл 21 заезд")
    }

    // ===== Исправления 6-го круга (09.12.2026) =====

    // Принятые с другого телефона результаты не открывают свою тренировку и не попадают в вопрос — даже если их
    // тренировка пересекалась со своей и её границы не приняты.
    func testImportedResultsNeverOwn() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        XCTAssertEqual(st.importShared([RaceResult(date: at(10.75), athlete: 7, mode: "Лыжи", text: "41.00"),
                                        RaceResult(date: at(13.5), athlete: 8, mode: "Лыжи", text: "42.00")]), 2)
        st.mergeTrainings([.init(start: at(9.5), end: at(13.5))])               // пересекается — не принята
        XCTAssertTrue(st.items.filter { $0.athlete == 7 || $0.athlete == 8 }.allSatisfy { $0.imported == true })
        XCTAssertFalse(st.reopenIfContinued(now: at(13.6)))
        XCTAssertNil(st.runsAfterAutoEnd(now: at(13.6)).start)
        XCTAssertEqual(ResultsStore.ownActivityDates(st.items.filter { $0.imported == true }), [])
    }

    // Поверх записанной чужой тренировки после конца своя не продолжается, и новая с вопроса её не захватывает.
    func testNoReopenOverRecordedForeignTraining() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        st.mergeTrainings([.init(start: at(10.25), end: at(11))])
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(11.8))          // свой поздний из журнала
        XCTAssertFalse(st.reopenIfContinued(now: at(12.6)))
        let r = st.runsAfterAutoEnd(now: at(12.6))
        XCTAssertEqual(r.results.map(\.text), ["29.00"])                         // предложен — продолжения не будет
        XCTAssertGreaterThanOrEqual(r.start ?? .distantPast, at(11))           // не раньше конца чужой
        st.startTrainingFromResultsAfterAutoEnd(now: at(12.6))
        XCTAssertFalse(st.bounds.same(at(10.5), at(11.8)))
    }

    // Серия в пределах 2 ч от конца — продолжение той же тренировки: в вопрос не попадает.
    func testSeriesWithinTwoHoursIsNotOffered() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(11))
        XCTAssertNil(st.runsAfterAutoEnd(now: at(12.6)).start)
        XCTAssertTrue(st.reopenIfContinued(now: at(12.6)))
    }

    // Тренировка не обрезается раньше уже проверенного: DSQ или удаление связующего заезда задним числом.
    func testVerifiedContinuityFloor() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(0))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(1))
        st.addManual("1.00", athlete: 2, mode: "Лыжи", now: at(2.9))           // связующий
        st.addManual("30.00", athlete: 3, mode: "Лыжи", now: at(4.5))
        XCTAssertFalse(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(4.6)))
        XCTAssertEqual(st.verifiedUntil, at(4.5))
        // DSQ связующего отметку не опускает…
        let bridge = st.items.first { $0.athlete == 2 }!
        st.setDSQ(true, for: bridge.id)
        XCTAssertFalse(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(4.7)))
        XCTAssertTrue(st.isTrainingActive)
        // …а удаление — пересчёт от начала: без связующего утро и вечер — разные тренировки (9-й круг, 09.12.2026).
        st.delete(ids: [bridge.id])
        XCTAssertTrue(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(4.8)))
        XCTAssertEqual(st.trainingEnd, at(1))
        st.startNewTraining(deletePrevious: false, now: at(7))
        XCTAssertNil(st.verifiedUntil)
    }

    // Демо не продлевает настоящую тренировку; тренировка только из демо — по демо.
    func testDemoDoesNotExtendRealTraining() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let real = RaceResult(date: t0, athlete: 1, mode: "Лыжи", text: "30.00")
        let demo = RaceResult(date: t0 + 3600, athlete: 2, mode: "Лыжи", text: "29.00", demo: true)
        XCTAssertEqual(ResultsStore.ownActivityDates([real, demo]).max(), t0)
        XCTAssertEqual(ResultsStore.ownActivityDates([demo]).max(), t0 + 3600)
    }

    // «Не надо»: отказ от гонщика на трассе — его финиш вопрос не возвращает; часы моста на 3 мин впереди — тоже.
    func testDismissCoversRiderAndClockSkew() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        XCTAssertEqual(st.runsAfterAutoEnd(starts: [at(13)], now: at(13.05)).riders, 1)
        st.dismissResultsAfterAutoEnd(now: at(13.05))
        st.addManual("10:00.00", athlete: 4, mode: "Лыжи", now: at(13) + 600)  // его финиш: старт 13:00
        XCTAssertNil(st.runsAfterAutoEnd(now: at(13.2)).start)
        st.addManual("28.00", athlete: 5, mode: "Лыжи", now: at(14) + 180)     // часы моста на 3 мин впереди
        XCTAssertEqual(st.runsAfterAutoEnd(now: at(14)).results.count, 1)
        st.dismissResultsAfterAutoEnd(now: at(14))
        XCTAssertNil(st.runsAfterAutoEnd(now: at(14.01)).start)
    }

    // Отметка «Не надо» из будущего (прежняя сборка) при запуске сбрасывается.
    func testFutureDismissedClearedOnLoad() {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        ud.set(Date().addingTimeInterval(86_400), forKey: ResultsStore.afterEndDismissedKey)
        let d = ResultsStore(fileURL: url, defaults: ud).afterEndDismissed
        XCTAssertNotNil(d); XCTAssertLessThanOrEqual(d ?? .distantFuture, Date())   // обрезано до «сейчас»
        XCTAssertLessThanOrEqual(ud.object(forKey: ResultsStore.afterEndDismissedKey) as? Date ?? .distantFuture, Date())
        ud.set(Date().addingTimeInterval(-60), forKey: ResultsStore.afterEndDismissedKey)
        XCTAssertNotNil(ResultsStore(fileURL: url, defaults: ud).afterEndDismissed)
    }


    // ===== Исправления 7-го круга (09.12.2026) =====

    // Серия — только после конца ПОСЛЕДНЕЙ записанной чужой тренировки.
    func testSeriesStartsAfterLastForeignSpan() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        st.mergeTrainings([.init(start: at(10.25), end: at(11)), .init(start: at(11.5), end: at(12))])
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(12.1))
        let r = st.runsAfterAutoEnd(starts: [at(11.75)], now: at(12.2))
        XCTAssertEqual(r.riders, 0)
        XCTAssertEqual(r.results.count, 1)
        XCTAssertEqual(r.start, at(12.1) - 29)
        XCTAssertEqual(st.startTrainingFromResultsAfterAutoEnd(starts: [at(11.75)], now: at(12.2)), at(12.1) - 29)
    }

    // Из трёх серий предлагается последняя.
    func testSeriesIsTheLatestOfThree() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        for (i, h) in [12.5, 15.0, 17.5].enumerated() { st.addManual("29.00", athlete: 10 + i, mode: "Лыжи", now: at(h)) }
        let r = st.runsAfterAutoEnd(now: at(17.6))
        XCTAssertEqual(r.start, at(17.5) - 29)
        XCTAssertEqual(r.results.map(\.athlete), [12])
    }

    // Результат без старта заезда (> 30 мин), с которого начинается серия, в ней считается.
    func testSeriesCountsResultWithoutRunStart() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        st.addManual("45:00.00", athlete: 2, mode: "Лыжи", now: at(13))
        let r = st.runsAfterAutoEnd(now: at(13.1))
        XCTAssertEqual(r.start, at(13))
        XCTAssertEqual(r.results.count, 1)
    }

    // 30:30 — старта заезда нет.
    func testRunJustOverThirtyMinutesHasNoStart() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let r = RaceResult(date: t0 + 7200, athlete: 1, mode: "Лыжи", text: "30:30.00")
        XCTAssertEqual(ResultsStore.activityDates([r]), [t0 + 7200])
    }

    // «Не надо»: запись «из будущего», бывшая на экране, вопрос не возвращает; заезд, начатый после, — возвращает.
    func testDismissByShownRecordsAndTime() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(13))
        st.addManual("28.00", athlete: 3, mode: "Лыжи", now: at(13) + 240)      // часы моста на 4 мин впереди
        st.dismissResultsAfterAutoEnd(now: at(13))
        XCTAssertEqual(st.afterEndDismissed, at(13))
        XCTAssertNil(st.runsAfterAutoEnd(now: at(13.02)).start)
        st.addManual("30.00", athlete: 4, mode: "Лыжи", now: at(13) + 120)      // старт 13:01:30 — после «Не надо»
        XCTAssertEqual(st.runsAfterAutoEnd(now: at(13.05)).results.map(\.athlete), [4])
        st.startNewTraining(deletePrevious: false, now: at(14))
        XCTAssertTrue(st.dismissedIDs.isEmpty)
    }

    // Копия сборок 09.12 без списка: «на день» до 09.12 — прежние, 09.12 и позже — нет; копия первой сборки 09.12
    // (условия только «на день») — все прежние.
    func testLegacyDaysDateRule() {
        var g = Calendar(identifier: .gregorian); g.timeZone = .current
        func day(_ d: Int) -> String { ResultsStore.dayKey(g.date(from: DateComponents(year: 2026, month: 12, day: d, hour: 12))!) }
        let c = TrainingConditions()
        let t0 = g.date(from: DateComponents(year: 2026, month: 12, day: 9, hour: 9))!
        let b = BackupBundle(results: [], conditions: [day(8): c, day(9): c, day(10): c, day(9) + "|1765260000": c],
                             trainings: [.init(start: t0, end: t0 + 3600)])
        XCTAssertEqual(b.legacyDays, [day(8)])
        let first = BackupBundle(results: [], conditions: [day(9): c], trainings: [.init(start: t0, end: t0 + 3600)])
        XCTAssertEqual(first.legacyDays, [])   // правило для сборки 1732bf4 убрано: она на телефоны не ставилась
    }

    // Удалённый ложный сигнал не склеивает утро с вечером: отметка опускается.
    func testDeletedPhantomLowersVerified() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.addManual("0.85", athlete: nil, mode: "Лыжи", now: at(11.9))
        XCTAssertFalse(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(11.95)))
        XCTAssertEqual(st.verifiedUntil, at(11.9))
        st.delete(ids: [st.items.first { $0.text == "0.85" }!.id])
        XCTAssertEqual(st.verifiedUntil, at(10))
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(13.5))
        XCTAssertTrue(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(13.6)))
        XCTAssertEqual(st.trainingEnd, at(10))
    }

    // Демо до настоящих заездов отметку не поднимает.
    func testDemoOnlyPhaseDoesNotRaiseFloor() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(8))
        st.addManual("29.00", athlete: 1, mode: "Лыжи", now: at(9.8), demo: true)
        XCTAssertFalse(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(9.9), raiseFloor: false))
        XCTAssertNil(st.verifiedUntil)
    }

    // Свой поздний финиш до записанной позже чужой тренировки — продолжает свою.
    func testLaterForeignSpanDoesNotBlockEarlierLate() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); autoEnded(st, at)
        st.mergeTrainings([.init(start: at(15), end: at(16))])
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(11))
        XCTAssertTrue(st.reopenIfContinued(now: at(16.5)))
        XCTAssertTrue(st.bounds.same(at(10), at(11)))
    }

    // Своя копия — свои результаты; «Сохранить к себе» без своей тренировки — принятые.
    func testImportMarking() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        let st = tmpStore()
        st.importShared([RaceResult(date: t0, athlete: 1, mode: "Лыжи", text: "30.00")], markImported: false)
        st.importShared([RaceResult(date: t0 + 60, athlete: 2, mode: "Лыжи", text: "31.00")])
        XCTAssertNil(st.items.first { $0.athlete == 1 }?.imported)
        XCTAssertEqual(st.items.first { $0.athlete == 2 }?.imported, true)
    }

}

final class R80KillTests: XCTestCase {
    private func day0() -> Date {
        Calendar.current.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_800_000_000))!
    }
    private func tmpStore(_ ud: UserDefaults? = nil, _ url: URL? = nil) -> ResultsStore {
        let url = url ?? FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return ResultsStore(fileURL: url, defaults: ud ?? UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
    }
    private func autoEnded(_ st: ResultsStore, _ at: (Double) -> Date) {
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(st.endIfIdle(activities: st.currentItems.map(\.date), allowed: true, now: at(12.5)))
        XCTAssertEqual(st.trainingEnd, at(10))
    }
    /// Тренировка 9:00, заезд 10:00, ложный сигнал 11:54 — отметка 11:54.
    private func phantom(_ st: ResultsStore, _ at: (Double) -> Date) {
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.addManual("0.85", athlete: nil, mode: "Лыжи", now: at(11.9))
        XCTAssertFalse(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(11.95)))
        XCTAssertEqual(st.verifiedUntil, at(11.9))
    }

    // Ложный сигнал удалили уже после следующего финиша (до очередной проверки): отметка всё равно опускается.
    func testRecheckIgnoresActivityNewerThanMark() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); phantom(st, at)
        st.addManual("29.00", athlete: 2, mode: "Лыжи", now: at(12.5))
        st.delete(ids: [st.items.first { $0.text == "0.85" }!.id])
        XCTAssertEqual(st.verifiedUntil, at(10))
        XCTAssertTrue(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(12.55)))
        XCTAssertEqual(st.trainingEnd, at(10))
    }

    // Отметка, равная оставшемуся заезду, не опускается.
    func testRecheckKeepsMarkOnRemainingActivity() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.addManual("30.00", athlete: 2, mode: "Лыжи", now: at(11))
        st.addManual("45:00.00", athlete: 3, mode: "Лыжи", now: at(11.9))     // без старта заезда
        XCTAssertFalse(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(11.95)))
        st.delete(ids: [st.items.first { $0.athlete == 2 }!.id])
        XCTAssertEqual(st.verifiedUntil, at(11.9))
    }

    // Удаление строкой опускает отметку; корзина табло — нет: тренер очистил табло и катается дальше (9-й круг).
    func testBoardKeepsMarkRowDeletionLowers() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let a = tmpStore(); phantom(a, at)
        a.removeBoardItems()
        XCTAssertTrue(a.currentItems.isEmpty)
        XCTAssertEqual(a.verifiedUntil, at(11.9))
        XCTAssertFalse(a.endIfIdle(activities: [], allowed: true, now: at(12)))
        let b = tmpStore(); phantom(b, at)
        b.delete(at: IndexSet(integer: b.items.firstIndex { $0.text == "0.85" }!))
        XCTAssertEqual(b.verifiedUntil, at(10))
    }

    // Принятые чужие (imported) и демо при настоящих отметку не держат.
    func testRecheckUsesOwnRealActivity() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore(); phantom(st, at)
        st.importShared([RaceResult(date: at(11.5), athlete: 7, mode: "Лыжи", text: "41.00")])
        st.addManual("29.00", athlete: 8, mode: "Лыжи", now: at(11.6), demo: true)
        st.delete(ids: [st.items.first { $0.text == "0.85" }!.id])
        XCTAssertEqual(st.verifiedUntil, at(10))
    }

    // «Не надо» переживает перезапуск: и показанные заезды, и момент нажатия.
    func testDismissSurvivesRelaunch() {
        // День в прошлом: при запуске отметка «из будущего» обрезается до «сейчас».
        let base = Calendar.current.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_750_000_000))!
        func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let st = tmpStore(ud, url); autoEnded(st, at)
        st.addManual("28.00", athlete: 3, mode: "Лыжи", now: at(13) + 240)      // часы моста на 4 мин впереди
        XCTAssertEqual(st.runsAfterAutoEnd(starts: [at(13)], now: at(13)).riders, 1)
        st.dismissResultsAfterAutoEnd(now: at(13))
        let re = tmpStore(ud, url)
        XCTAssertEqual(re.afterEndDismissed, at(13))
        XCTAssertNil(re.runsAfterAutoEnd(now: at(13.02)).start)                  // показанный — не вернулся
        re.addManual("10:00.00", athlete: 4, mode: "Лыжи", now: at(13) + 600)  // финиш гонщика, стартовавшего до «Не надо»
        XCTAssertNil(re.runsAfterAutoEnd(now: at(13.2)).start)
        re.startNewTraining(deletePrevious: false, now: at(14))
        XCTAssertTrue(tmpStore(ud, url).dismissedIDs.isEmpty)
    }

    // Отметка «Не надо» в пределах запаса часов при запуске не трогается.
    func testDismissedWithinSlackKeptExactlyOnLoad() {
        let ud = UserDefaults(suiteName: "test-\(UUID().uuidString)")!
        let past = Date().addingTimeInterval(-60), soon = Date().addingTimeInterval(120)
        ud.set(past, forKey: ResultsStore.afterEndDismissedKey)
        XCTAssertEqual(tmpStore(ud).afterEndDismissed, past)
        ud.set(soon, forKey: ResultsStore.afterEndDismissedKey)
        XCTAssertEqual(tmpStore(ud).afterEndDismissed, soon)
    }

    // Копия без границ, но с ключами по тренировке (не бывает в сборках, но правило «нет границ — все прежние»).
    func testLegacyDaysWithoutTrainingsAreAllDays() {
        var g = Calendar(identifier: .gregorian); g.timeZone = .current
        let d9 = ResultsStore.dayKey(g.date(from: DateComponents(year: 2026, month: 12, day: 9, hour: 12))!)
        let c = TrainingConditions()
        XCTAssertEqual(BackupBundle(results: [], conditions: [d9: c, d9 + "|1765260000": c], trainings: nil).legacyDays, [d9])
    }
}

/// Восьмой круг проверки (09.12.2026): находки и правки.
final class R81Tests: XCTestCase {
    private func day0() -> Date {
        Calendar.current.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_750_000_000))!
    }
    private func tmpStore(_ ud: UserDefaults? = nil) -> ResultsStore {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return ResultsStore(fileURL: url, defaults: ud ?? UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
    }
    private func check(_ st: ResultsStore, _ now: Date, starts: [Date] = []) -> Bool {
        st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems) + starts, allowed: true, now: now)
    }

    // Ложный сигнал удалили уже после вечерних заездов: утро и вечер разделяются (r80-1, r80-4, r80-6, r80-7).
    func testFalseSignalDeletedAfterEveningSplits() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        st.addManual("0.85", athlete: nil, mode: "Лыжи", now: at(11.5))
        XCTAssertFalse(check(st, at(11.6)))
        st.addManual("30.00", athlete: 2, mode: "Лыжи", now: at(13.2))
        XCTAssertFalse(check(st, at(13.3)))
        st.addManual("30.00", athlete: 3, mode: "Лыжи", now: at(14))
        XCTAssertFalse(check(st, at(14.1)))
        XCTAssertEqual(st.verifiedUntil, at(14))
        st.delete(ids: [st.items.first { $0.text == "0.85" }!.id])
        XCTAssertEqual(st.verifiedUntil, at(10))
        XCTAssertTrue(check(st, at(14.5)))
        XCTAssertEqual(st.trainingEnd, at(10))
        XCTAssertEqual(st.runsAfterAutoEnd(now: at(14.5)).results.count, 2)   // вечер — в вопрос о новой
    }

    // «Удалить этот протокол» текущей тренировки (recheck: false) её не заканчивает (r80-4 #2).
    func testDeleteWholeProtocolKeepsTraining() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        for i in 0..<10 { st.addManual("30.00", athlete: i + 1, mode: "Лыжи", now: at(9.25 + Double(i) * 0.25)) }
        XCTAssertFalse(check(st, at(11.6)))
        st.delete(ids: Set(st.currentItems.map(\.id)), recheck: false)
        XCTAssertFalse(check(st, at(11.7), starts: [at(11.65)]))
        XCTAssertTrue(st.isTrainingActive)
    }

    // Чужая тренировка записана после конца и позже первого позднего финиша: своя не продолжается поверх неё,
    // свои поздние заезды до её начала входят в закончившуюся (r80-1 #2, r80-2, r80-7, r80-10).
    func testLateOwnBeforeForeignExtendsEndedTraining() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(check(st, at(12.02)))
        st.importShared([RaceResult(date: at(11.1), athlete: 50, mode: "Лыжи", text: "41.00"),
                         RaceResult(date: at(11.2), athlete: 51, mode: "Лыжи", text: "42.00")])
        st.mergeTrainings([ResultsStore.TrainingSpan(start: at(11), end: at(11.5))])
        st.addManual("30.00", athlete: 2, mode: "Лыжи", now: at(10.5))
        XCTAssertTrue(st.reopenIfContinued(now: at(12.2)))
        XCTAssertFalse(st.isTrainingActive)
        XCTAssertEqual(st.trainingEnd, at(10.5))
        XCTAssertEqual(Set(st.currentItems.compactMap(\.athlete)), [1, 2])
        XCTAssertFalse(st.reopenIfContinued(now: at(12.3)))   // второй раз ничего не меняет
    }

    // «Сохранить к себе»: своими становятся только результаты внутри своей тренировки (r80-5 #3, r80-10 #2).
    func testSaveToMeOwnOnlyInsideOwnTraining() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(check(st, at(12.1)))
        let list = [9.9, 10.6, 11, 11.5].enumerated().map { RaceResult(date: at($0.element), athlete: 20 + $0.offset, mode: "Лыжи", text: "40.00") }
        st.importShared(list) { r in st.ownTraining(containing: [r.date]) != nil }
        XCTAssertEqual(st.items.filter { $0.imported != true }.compactMap(\.athlete).sorted(), [1, 20])
        XCTAssertFalse(st.reopenIfContinued(now: at(12.2)))
    }

    // Своя копия снимает ошибочную пометку «принятый» у своих результатов (r80-6 #3).
    func testOwnCopyClearsImportedMark() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        let r = RaceResult(date: at(10), athlete: 1, mode: "Лыжи", text: "30.00")
        st.importShared([r])                                   // как в 9aa95a6: помечен
        XCTAssertEqual(st.items.first?.imported, true)
        st.importShared([r], markImported: false)              // своя копия, в ней без пометки
        XCTAssertNil(st.items.first?.imported)
        let other = RaceResult(date: at(11), athlete: 2, mode: "Лыжи", text: "31.00")
        var foreign = other; foreign.imported = true
        st.importShared([foreign])
        st.importShared([foreign], markImported: false)        // в копии помечен — остаётся принятым
        XCTAssertEqual(st.items.first { $0.athlete == 2 }?.imported, true)
    }

    // «Сошёл» того, кто был на трассе при «Не надо», вопрос не возвращает (r80-9 #3).
    func testDNFOfDismissedRiderStaysDismissed() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(check(st, at(12.5)))
        XCTAssertEqual(st.runsAfterAutoEnd(starts: [at(13)], now: at(13.01)).riders, 1)
        st.dismissResultsAfterAutoEnd(riders: [5], now: at(13.02))
        st.addManual("DNF", athlete: 5, mode: "Лыжи", now: at(13.2))
        XCTAssertNil(st.runsAfterAutoEnd(now: at(13.25)).start)
        st.addManual("DNF", athlete: 6, mode: "Лыжи", now: at(13.3))           // другой — вопрос есть
        XCTAssertEqual(st.runsAfterAutoEnd(now: at(13.35)).results.map(\.athlete), [6])
        st.startNewTraining(deletePrevious: false, now: at(14))
        XCTAssertTrue(st.dismissedRiders.isEmpty)
    }

    // Копия с границами и одними записями «на день» с 09.12 — не прежние (r80-6 #2, правило 9aa95a6).
    func testLegacyDaysWithTrainingsOnlyBeforeNinth() {
        var g = Calendar(identifier: .gregorian); g.timeZone = .current
        let d9 = ResultsStore.dayKey(g.date(from: DateComponents(year: 2026, month: 12, day: 9, hour: 12))!)
        let d8 = ResultsStore.dayKey(g.date(from: DateComponents(year: 2026, month: 12, day: 8, hour: 12))!)
        let c = TrainingConditions()
        XCTAssertEqual(BackupBundle(results: [], conditions: [d9: c, d8: c], trainings: []).legacyDays, [d8])
    }

    // Наблюдатель в последовательном старте: снятый у себя ждёт ответа ведущего, ответ «DNF» — его, не едущего.
    func testObserverLeaderGhost() {
        let s = RaceSession(defaults: UserDefaults(suiteName: "tq-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = .turn
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        s.started(5, at: t0, crossed: true)
        s.started(6, at: t0 + 3600, crossed: true)
        s.leaveToLeader(5, now: t0 + 3700); s.remove(5)
        XCTAssertEqual(s.sensorHead(now: t0 + 3710), 5)
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: true, now: t0 + 3710), 0)   // за него шлёт ведущий
        XCTAssertTrue(s.consumeHeadGhost(now: t0 + 3720))
        XCTAssertEqual(s.sensorHead(now: t0 + 3720), 6)
        XCTAssertFalse(s.consumeHeadGhost(now: t0 + 3720))                      // DNF едущего — настоящий
        // Без срока: ответ ведущего через час — всё равно его (10.12.2026); финиш от его старта тоже снимает ожидание.
        s.leaveToLeader(6, now: t0 + 3800); s.remove(6)
        XCTAssertEqual(s.sensorHead(now: t0 + 7400), 6)
        XCTAssertTrue(s.takeGhostFinish(runTime: 4000, at: t0 + 3600 + 4000))
        XCTAssertNil(s.sensorHead(now: t0 + 7700))
    }

    // Старт до текущей тренировки — забытый.
    func testStartedBeforeCurrentTraining() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        XCTAssertFalse(st.startedBeforeCurrentTraining(at(8)))
        st.startNewTraining(deletePrevious: false, now: at(9))
        XCTAssertFalse(st.startedBeforeCurrentTraining(at(8.9)))   // прошлой тренировки нет — едет (10.12.2026)
        XCTAssertFalse(st.startedBeforeCurrentTraining(at(9.1)))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(check(st, at(12.5)))
        XCTAssertTrue(st.startedBeforeCurrentTraining(at(10)))
        XCTAssertFalse(st.startedBeforeCurrentTraining(at(11)))
    }
}

/// Находки 10.12.2026: снятие без финиша датчика, правка номера с финиша, старт пульта и журнала.
final class SensorReleaseTests: XCTestCase {
    private func session(_ v: RaceVariant) -> RaceSession {
        let s = RaceSession(defaults: UserDefaults(suiteName: "sr-\(UUID().uuidString)")!)
        s.clearCourse(); s.variant = v
        return s
    }
    private let t0 = Date(timeIntervalSince1970: 1_800_000_000)

    // Последовательный старт: «Не стартовал» первого у датчика — «#u» сейчас, ответ «DNF» пропускается.
    func testTurnReleaseHead() {
        let s = session(.turn)
        s.started(1, at: t0, crossed: true); s.started(2, at: t0 + 10, crossed: true)
        XCTAssertEqual(s.release(1, started: false, live: true, canSend: true, observer: false, mayReset: true, now: t0 + 20), .dropHead)
        XCTAssertTrue(s.consumeSensorDNF(now: t0 + 21))
        XCTAssertEqual(s.sensorHead(now: t0 + 21), 2)
    }

    // Не первый — у датчика остаётся до своей очереди; без связи — тоже ждёт.
    func testTurnReleaseNotHeadAndOffline() {
        let s = session(.turn)
        s.started(1, at: t0, crossed: true); s.started(2, at: t0 + 10, crossed: true); s.started(3, at: t0 + 20, crossed: true)
        XCTAssertEqual(s.release(2, started: false, live: true, canSend: true, observer: false, mayReset: true, now: t0 + 30), .none)
        XCTAssertEqual(s.release(1, started: true, live: true, canSend: false, observer: false, mayReset: true, now: t0 + 31), .none)
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: true, now: t0 + 40), 2)   // № 1 и № 2 — по «#u»
        XCTAssertEqual(s.sensorHead(now: t0 + 40), 3)
    }

    // Не стартовал, датчик взведён на его номер: строка старта с этим номером его не возвращает, старт снимается «#u».
    func testTurnDisownedArm() {
        let s = session(.turn)
        s.started(1, at: t0, crossed: true)
        s.started(2, at: t0 + 10)
        XCTAssertEqual(s.release(2, started: false, live: true, canSend: true, observer: false, mayReset: true, now: t0 + 20), .none)
        XCTAssertTrue(s.takeDisownedStart(2, at: t0 + 25))
        XCTAssertFalse(s.onCourse.contains { $0.bib == 2 })
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: true, now: t0 + 26), 0)    // впереди № 1
        s.finished(1, at: t0 + 60)
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: true, now: t0 + 61), 1)
        // журнал моста с тем же номером тоже не возвращает
        s.started(3, at: t0 + 70)
        _ = s.release(3, started: false, live: true, canSend: true, observer: false, mayReset: true, now: t0 + 71)
        s.lateSensorStart(number: 3, at: t0 + 72, journalBib: 3)
        XCTAssertFalse(s.onCourse.contains { $0.bib == 3 })
        // новый «СТАРТ» другому снимает взведение
        s.started(4, at: t0 + 80)
        _ = s.release(4, started: false, live: true, canSend: true, observer: false, mayReset: true, now: t0 + 81)
        s.started(5, at: t0 + 90)
        XCTAssertFalse(s.takeDisownedStart(4, at: t0 + 91))
    }

    // Лыжи: один — сброс; пересекли калитку, а «не стартовал», и на трассе есть другие — пересечение ничьё;
    // не дошёл до старта — калитка ни для кого; демо — ничего.
    func testSkiRelease() {
        let a = session(.ski)
        a.started(1, at: t0)
        XCTAssertEqual(a.release(1, started: false, live: true, canSend: true, observer: false, mayReset: true, now: t0 + 5), .reset)
        let b = session(.ski)
        b.started(1, at: t0, crossed: true); b.started(2, at: t0 + 30, crossed: true)
        XCTAssertEqual(b.release(2, started: false, live: true, canSend: true, observer: false, mayReset: true, now: t0 + 40), .none)
        XCTAssertEqual(b.strayStart?.riders, [1])
        let c = session(.ski)
        c.started(1, at: t0, crossed: true); c.started(2, at: t0 + 30)
        XCTAssertEqual(c.release(2, started: false, live: true, canSend: true, observer: false, mayReset: true, now: t0 + 40), .none)
        XCTAssertTrue(c.gateArmedForNobody)
        let d = session(.ski)
        d.started(1, at: t0)
        XCTAssertEqual(d.release(1, started: false, live: true, canSend: true, observer: false, mayReset: false, now: t0 + 5), .none)
        let e = session(.ski)
        e.started(1, at: t0)
        XCTAssertEqual(e.release(1, started: false, live: false, canSend: true, observer: false, mayReset: true, now: t0 + 5), .none)
        XCTAssertFalse(e.gateArmedForNobody)
    }

    // «Другой номер» в последовательном старте при обгоне: датчик снял № 1 (по его старту считал), а финишировал № 2.
    // № 1 возвращается и дальше идёт по старту № 2 у датчика: его финиш — ему, не следующему.
    func testTurnBibEditOvertake() {
        let s = session(.turn)
        s.started(1, at: t0, crossed: true); s.started(2, at: t0 + 10, crossed: true); s.started(3, at: t0 + 20, crossed: true)
        s.finished(1, at: t0 + 60)                                   // строка датчика: 60 с от старта № 1
        s.bibEdited(from: 1, to: 2, finishAt: t0 + 60, runTime: 60) { _, _ in false }
        XCTAssertEqual(s.onCourse.map(\.bib), [1, 3])
        XCTAssertEqual(s.onCourse.first?.slotAt, t0 + 10)
        XCTAssertEqual(s.sensorHead(now: t0 + 61), 1)
        // № 1 пересёк финиш: датчик считает от старта № 2 → 60 с
        XCTAssertEqual(s.finisherMatch(runTime: 60, at: t0 + 70).bib, 1)
        // ошибочная приписка (датчик считал от старта № 2): очередь датчика та же — ничего не меняется
        let o = session(.turn)
        o.started(1, at: t0, crossed: true); o.started(2, at: t0 + 10, crossed: true)
        o.finished(1, at: t0 + 60)
        o.bibEdited(from: 1, to: 2, finishAt: t0 + 60, runTime: 50) { _, _ in false }
        XCTAssertEqual(o.onCourse.map(\.bib), [1])
        XCTAssertNil(o.onCourse.first?.slotAt)
        XCTAssertEqual(o.sensorGhostsToDrop(canSend: true, now: t0 + 61), 0)
        // «Изменить» без времени заезда слот датчика не переносит — время ушло бы следующему.
        let plain = session(.turn)
        plain.started(1, at: t0, crossed: true); plain.started(2, at: t0 + 10, crossed: true)
        plain.finished(1, at: t0 + 60)
        plain.bibEdited(from: 1, to: 2, finishAt: t0 + 60) { _, _ in false }
        XCTAssertEqual(plain.onCourse.map(\.bib), [1])
        XCTAssertNil(plain.onCourse.first?.slotAt)
    }

    // Обгон, а вернуть некого (у него уже есть результат): старт финишировавшего у датчика — снять «#u».
    func testTurnBibEditOvertakeNoRestore() {
        let s = session(.turn)
        s.started(1, at: t0, crossed: true); s.started(2, at: t0 + 10, crossed: true)
        s.finished(1, at: t0 + 60)
        s.bibEdited(from: 1, to: 2, finishAt: t0 + 60, runTime: 60) { _, _ in true }
        XCTAssertTrue(s.onCourse.isEmpty)
        XCTAssertEqual(s.sensorGhostsToDrop(canSend: true, now: t0 + 61), 1)
    }

    // Старт из журнала старше 10 минут: заводит по номеру записи, если результата после него нет; старше 3 ч — нет.
    func testJournalOldStart() {
        let s = session(.ski)
        s.journalOldStart(7, at: t0, now: t0 + 1200) { _, _ in false }
        XCTAssertEqual(s.onCourse.map(\.bib), [7])
        s.journalOldStart(8, at: t0, now: t0 + 1200) { _, _ in true }
        s.journalOldStart(9, at: t0, now: t0 + RaceSession.courseMaxAge + 1) { _, _ in false }
        XCTAssertEqual(s.onCourse.map(\.bib), [7])
        // последовательный старт: номер в строке датчика другой — верим номеру записи журнала
        let t = session(.turn)
        t.lateSensorStart(number: 5, at: t0, journalBib: 6)
        XCTAssertEqual(t.onCourse.map(\.bib), [6])
    }

    // Возраст старта с пульта больше часа сохраняется (раньше становился «сейчас»).
    func testPultStartAge() {
        XCTAssertEqual(PultEvent.parse("S 12 a54000"), .started(bib: 12, early: false, age: 5400))
        XCTAssertEqual(PultEvent.parse("S 12 a-5"), .started(bib: 12, early: false, age: nil))
    }

    // Лыжи: второй «СТАРТ» до строки «Start» — старт достаётся тому, кто пересёк до второго нажатия.
    func testSkiSecondStartBeforeStartLine() {
        let s = session(.ski)
        s.started(1, at: t0)
        s.started(2, at: t0 + 5)
        s.sensorStarted(at: t0 + 3)                                   // строка № 1 пришла после второго «СТАРТ»
        XCTAssertEqual(s.onCourse.first { $0.bib == 1 }?.crossedAt, t0 + 3)
        s.sensorStarted(at: t0 + 8)
        XCTAssertEqual(s.onCourse.first { $0.bib == 2 }?.crossedAt, t0 + 8)
        XCTAssertEqual(s.finisherMatch(runTime: 40, at: t0 + 43).bib, 1)
        XCTAssertEqual(s.finisherMatch(runTime: 40, at: t0 + 48).bib, 2)
    }
}

/// Девятый круг проверки (10.12.2026).
final class R91Tests: XCTestCase {
    private func day0() -> Date {
        Calendar.current.date(bySettingHour: 0, minute: 0, second: 0, of: Date(timeIntervalSince1970: 1_750_000_000))!
    }
    private func tmpStore(_ ud: UserDefaults? = nil) -> ResultsStore {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return ResultsStore(fileURL: url, defaults: ud ?? UserDefaults(suiteName: "test-\(UUID().uuidString)")!)
    }

    // Датчик не работал: старты держат тренировку и после снятия «Сбросом»; «Не стартовал» убирает только свой старт.
    func testNotedStartsHoldTraining() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        for k in 0..<8 { st.noteStarts([at(9.1 + Double(k) * 0.2)], now: at(9.1 + Double(k) * 0.2)) }   // до 10:30
        XCTAssertFalse(st.endIfIdle(activities: st.trainingStarts, allowed: true, now: at(10.6)))
        st.recheckVerified()                                   // сняли «Сбросом» — старты остаются
        XCTAssertFalse(st.endIfIdle(activities: st.trainingStarts, allowed: true, now: at(12.2)))
        XCTAssertTrue(st.isTrainingActive)
        // ложный старт в 12:30, убран «Не стартовал» после вечернего старта в 14:20 — утро и вечер разделены
        st.noteStarts([at(12.5)], now: at(12.5))
        XCTAssertFalse(st.endIfIdle(activities: st.trainingStarts, allowed: true, now: at(12.6)))
        st.noteStarts([at(14.3)], now: at(14.3))
        XCTAssertFalse(st.endIfIdle(activities: st.trainingStarts, allowed: true, now: at(14.35)))
        st.recheckVerified(dropStarts: [at(12.5)])
        XCTAssertTrue(st.endIfIdle(activities: st.trainingStarts, allowed: true, now: at(14.4)))
        XCTAssertEqual(st.trainingEnd, at(10.5))
        st.startNewTraining(deletePrevious: false, now: at(15))
        XCTAssertTrue(st.trainingStarts.isEmpty)
    }

    // «Не надо»: ушёл с трассы без результата — больше не отслеживается; второй «Не надо» не копит прежних.
    func testDismissedRidersSettle() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(12.5)))
        st.dismissResultsAfterAutoEnd(riders: [5, 6], now: at(13))
        st.addManual("DNF", athlete: 5, mode: "Лыжи", now: at(13.1))
        st.settleDismissedRiders(onCourse: [])                 // № 5 сошёл (тот же заезд), № 6 убран без результата
        XCTAssertTrue(st.dismissedRiders.isEmpty)
        XCTAssertNil(st.runsAfterAutoEnd(now: at(13.2)).start)
        st.addManual("DNF", athlete: 6, mode: "Лыжи", now: at(15))   // новый заезд № 6
        XCTAssertEqual(st.runsAfterAutoEnd(now: at(15.1)).results.map(\.athlete), [6])
        st.dismissResultsAfterAutoEnd(riders: [7], now: at(15.2))
        XCTAssertEqual(st.dismissedRiders, [7])
    }

    // Сдвиг конца из-за принятой чужой тренировки двигает и время на пометке.
    func testForeignShiftMovesAutoEndedAt() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(10))
        XCTAssertTrue(st.endIfIdle(activities: ResultsStore.ownActivityDates(st.currentItems), allowed: true, now: at(12.02)))
        st.mergeTrainings([ResultsStore.TrainingSpan(start: at(11), end: at(11.5))])
        st.addManual("30.00", athlete: 2, mode: "Лыжи", now: at(10.5))
        XCTAssertTrue(st.reopenIfContinued(now: at(12.2)))
        XCTAssertEqual(st.autoEndedAt, at(10.5))
    }

    // Наблюдатель: тренировка у него ещё идёт, но перерыв больше 2 ч уже был — старт до перерыва забытый;
    // оставленный «Начать» (стартовал после конца прошлой) — не забытый.
    func testStartedBeforeCurrentTrainingByChain() {
        let base = day0(); func at(_ h: Double) -> Date { base.addingTimeInterval(h * 3600) }
        let st = tmpStore()
        st.startNewTraining(deletePrevious: false, now: at(9))
        st.addManual("30.00", athlete: 1, mode: "Лыжи", now: at(11))
        let acts = ResultsStore.ownActivityDates(st.currentItems) + [at(10.98), at(14)]
        XCTAssertTrue(st.startedBeforeCurrentTraining(at(10.98), activities: acts, now: at(14.01)))
        XCTAssertFalse(st.startedBeforeCurrentTraining(at(14), activities: acts, now: at(14.01)))
        XCTAssertTrue(st.endIfIdle(activities: acts, allowed: true, now: at(14.02)))
        XCTAssertNotNil(st.startTrainingFromResultsAfterAutoEnd(starts: [at(13.9), at(14)], now: at(14.05)))
        XCTAssertFalse(st.startedBeforeCurrentTraining(at(13.5)))     // после конца прошлой — едет
        XCTAssertTrue(st.startedBeforeCurrentTraining(at(10.5)))      // до конца прошлой — забытый
    }

    // Ожидания «#u» переживают перезапуск.
    func testGhostsSurviveRelaunch() {
        let ud = UserDefaults(suiteName: "gh-\(UUID().uuidString)")!
        let s = RaceSession(defaults: ud)
        s.clearCourse(); s.variant = .turn
        let t0 = Date().addingTimeInterval(-600)
        s.started(1, at: t0, crossed: true); s.started(2, at: t0 + 10, crossed: true)
        s.leaveToLeader(1, now: t0 + 20); s.remove(1)
        let re = RaceSession(defaults: ud); re.variant = .turn
        XCTAssertEqual(re.sensorHead, 1)
        XCTAssertTrue(re.consumeHeadGhost())
        XCTAssertEqual(re.sensorHead, 2)
    }
}

/// Пять правок 15.12.2026: глухая калитка, «Не в зачёт», проверка луча, обмен номерами, разница дорожек.
final class RaceJudgementTests: XCTestCase {
    private func store() -> ResultsStore {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        return ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "judge-\(UUID().uuidString)")!)
    }

    private func session() -> RaceSession {
        RaceSession(defaults: UserDefaults(suiteName: "judge-s-\(UUID().uuidString)")!)
    }

    func testDeafGateOnlyInSkiCompetition() {
        let s = session()
        s.variant = .ski
        s.holdStartGate(competition: false)
        XCTAssertFalse(s.startGateOpen)
        s.variant = .parallel
        s.holdStartGate(competition: true)
        XCTAssertFalse(s.startGateOpen)
        s.variant = .ski
        // Пульт подключён — калитка всё равно глухая, пока он не подтвердит старт.
        s.holdStartGate(competition: true)
        XCTAssertTrue(s.startGateOpen)
        XCTAssertTrue(s.dropsGateWave(competition: true))
        XCTAssertFalse(s.dropsGateWave(competition: false))
        s.notePultStartReady(competition: false)
        XCTAssertFalse(s.pultStartConfirmed)
        s.notePultStartReady(competition: true)
        XCTAssertTrue(s.pultStartConfirmed)
        XCTAssertFalse(s.dropsGateWave(competition: true))
        s.takePultConfirmedWave()
        XCTAssertTrue(s.dropsGateWave(competition: true))
        s.variant = .timeTrial
        XCTAssertFalse(s.dropsGateWave(competition: true))
        s.variant = .ski
        s.releaseStartGate()
        XCTAssertFalse(s.startGateOpen)
        XCTAssertFalse(s.pultStartConfirmed)
        XCTAssertFalse(s.dropsGateWave(competition: true))
        s.holdStartGate(competition: true)
        s.notePultStartReady(competition: true)
        s.clearCourse()
        XCTAssertFalse(s.startGateOpen)
        XCTAssertFalse(s.pultStartConfirmed)
        XCTAssertTrue(StartGate.isPultReady("#T"))
        XCTAssertTrue(StartGate.isPultReady("  #T  "))
        XCTAssertFalse(StartGate.isPultReady("#t12.30.00"))
        XCTAssertFalse(StartGate.isPultReady("#n013"))
    }

    func testSensorStartedReportsWhetherANumberOpened() {
        let s = session()
        XCTAssertFalse(s.sensorStarted())
        s.started(4)
        XCTAssertTrue(s.sensorStarted())
        XCTAssertFalse(s.sensorStarted())
        s.started(5)
        s.gateArmedForNobody = true
        XCTAssertFalse(s.sensorStarted())
    }

    func testUncountedWindowIsFiveSeconds() {
        let t0 = Date(timeIntervalSince1970: 1_800_000_000)
        func kind(_ variant: RaceVariant, _ gap: TimeInterval, lane: Bool = false, timed: Bool = false, same: Bool = false) -> UncountedKind {
            UncountedBlock.decide(variant: variant, hasLane: lane, at: t0.addingTimeInterval(gap), lastValid: t0,
                                  alreadyTimed: timed, sameFinish: same)
        }
        XCTAssertEqual(kind(.ski, 4), .blocked)
        XCTAssertEqual(kind(.ski, 4.999), .blocked)
        XCTAssertEqual(kind(.ski, 5), .accept)
        XCTAssertEqual(kind(.timeTrial, 1), .blocked)
        XCTAssertEqual(kind(.turn, 2), .blocked)
        XCTAssertEqual(kind(.shuttle, 1), .accept)
        XCTAssertEqual(kind(.shortTrack, 1), .accept)
        XCTAssertEqual(kind(.parallel, 0, lane: true), .accept)
        XCTAssertEqual(kind(.parallel, 0, lane: false), .noLane)
        XCTAssertEqual(kind(.ski, 1, timed: true, same: true), .accept)
        XCTAssertEqual(kind(.ski, -3), .accept)
        XCTAssertEqual(kind(.ski, 20, timed: true), .repeatFinish)
        XCTAssertEqual(UncountedBlock.window, 5)
    }

    func testParkDoesNotSeatACloseImpulse() {
        let st = store()
        let t0 = Date(timeIntervalSince1970: 1_800_000_100)
        XCTAssertFalse(st.parkFinish(line: "30.00", at: t0, variant: .ski, hasLane: false, athlete: 1, startedAt: nil))
        XCTAssertTrue(st.items.isEmpty)
        XCTAssertTrue(st.uncounted.isEmpty)
        XCTAssertEqual(st.lastValidFinish, t0)
        XCTAssertTrue(st.parkFinish(line: "31.00", at: t0.addingTimeInterval(4), variant: .ski, hasLane: false, athlete: nil, startedAt: nil))
        XCTAssertTrue(st.items.isEmpty)
        XCTAssertEqual(st.uncounted.count, 1)
        XCTAssertEqual(st.uncounted[0].reason, "блок 5 с")
        XCTAssertEqual(st.uncounted[0].clock.count, 8)
        // Ровно 5 с от годного — следующий годный, не лента.
        XCTAssertFalse(st.parkFinish(line: "32.00", at: t0.addingTimeInterval(5), variant: .ski, hasLane: false, athlete: nil, startedAt: nil))
        XCTAssertEqual(st.uncounted.count, 1)
        let saved = st.assignUncounted(st.uncounted[0].id, bib: 7, mode: "Лыжи")
        XCTAssertEqual(saved?.athlete, 7)
        XCTAssertEqual(saved?.manual, true)
        XCTAssertTrue(saved?.manualFrom?.contains("не в зачёт") == true)
        XCTAssertTrue(st.uncounted.isEmpty)
        XCTAssertEqual(st.items.filter { $0.athlete == 7 }.count, 1)
    }

    func testRepeatFinishAndSamePairAndParallelLane() {
        let st = store()
        let t0 = Date(timeIntervalSince1970: 1_800_000_200)
        st.consider("30.00", athlete: 5, mode: "Лыжи", lastCommand: nil, now: t0)
        st.noteValidFinish(at: t0)
        XCTAssertFalse(st.parkFinish(line: "30.00", at: t0.addingTimeInterval(1), variant: .ski, hasLane: false,
                                     athlete: 5, startedAt: t0.addingTimeInterval(-2)))
        XCTAssertTrue(st.uncounted.isEmpty)
        XCTAssertEqual(st.items.count, 1)
        XCTAssertTrue(st.parkFinish(line: "40.00", at: t0.addingTimeInterval(30), variant: .ski, hasLane: false,
                                    athlete: 5, startedAt: t0.addingTimeInterval(-2)))
        XCTAssertEqual(st.uncounted.first?.reason, "повторный финиш")
        XCTAssertEqual(st.items.count, 1)
        XCTAssertTrue(st.parkFinish(line: "12.00", at: t0, variant: .parallel, hasLane: false, athlete: nil, startedAt: nil))
        XCTAssertEqual(st.uncounted.first?.reason, "нет дорожки")
        let clock = st.lastValidFinish
        XCTAssertFalse(st.parkFinish(line: "11.00", at: t0.addingTimeInterval(1), variant: .parallel, hasLane: true, athlete: 1, startedAt: nil))
        XCTAssertEqual(st.lastValidFinish, clock)
        st.startNewTraining(deletePrevious: false, now: t0.addingTimeInterval(100))
        XCTAssertTrue(st.uncounted.isEmpty)
        XCTAssertNil(st.lastValidFinish)
    }

    func testSwapKeepsTimesAndMarksBothRows() {
        let st = store()
        let t0 = Date(timeIntervalSince1970: 1_800_000_300)
        let a = st.consider("30.00", athlete: 1, mode: "m", lastCommand: nil, now: t0)!
        let b = st.consider("31.00", athlete: 2, mode: "m", lastCommand: nil, now: t0.addingTimeInterval(1))!
        XCTAssertTrue(st.swap(a.id, withBib: 2))
        let left = st.items.first { $0.id == a.id }!
        let right = st.items.first { $0.id == b.id }!
        XCTAssertEqual(left.athlete, 2)
        XCTAssertEqual(right.athlete, 1)
        XCTAssertEqual(left.text, "30.00")
        XCTAssertEqual(right.text, "31.00")
        XCTAssertEqual(left.manual, true)
        XCTAssertEqual(right.manual, true)
        XCTAssertFalse(st.swap(a.id, withBib: 404))
    }

    func testHeatGapLine() {
        let a = LaneClock(lane: 1, name: "Дорожка 1", seconds: 31.48)
        let b = LaneClock(lane: 2, name: "Дорожка 2", seconds: 31.80)
        XCTAssertEqual(HeatGap.cardLine([a, b]), "дорожка 1 быстрее на 0,32")
        XCTAssertEqual(HeatGap.protocolLine([a, b]), "Дорожка 1 31.48, Дорожка 2 31.80 — дорожка 1 быстрее на 0,32")
        XCTAssertEqual(HeatGap.cardLine([a, LaneClock(lane: 2, name: "Дорожка 2", seconds: 31.48)]),
                       "дорожка 1 и дорожка 2 — одинаковое время")
        XCTAssertNil(HeatGap.cardLine([a]))
        let c = LaneClock(lane: 3, name: "Дорожка 3", seconds: 32.00)
        XCTAssertEqual(HeatGap.cardLine([c, b, a]), "дорожка 1 быстрее на 0,32")
        XCTAssertTrue(HeatGap.protocolLine([a, b, c])?.hasPrefix("Дорожка 1 31.48, Дорожка 2 31.80, Дорожка 3 32.00") == true)
    }

    func testBeamCheckConsumesOnlyCrossings() {
        let check = BeamCheck.shared
        check.close()
        let before = check.hits
        XCTAssertFalse(check.absorb("Fin: 00-00-01-00"))
        check.on = true
        XCTAssertTrue(check.absorb("Fin: 00-00-01-00"))
        XCTAssertTrue(check.absorb("Start 3"))
        XCTAssertFalse(check.absorb("Ver=3.3"))
        XCTAssertEqual(check.hits, before + 2)
        XCTAssertTrue(check.status().hasPrefix("Луч жив"))
        check.close()
        XCTAssertFalse(check.on)
        XCTAssertFalse(check.absorb("Start 1"))
    }

    /// 17.12.2026: кнопка меняла только флаг, датчик не взводился и о пересечениях молчал.
    func testBeamCheckArmsSensor() {
        let check = BeamCheck.shared
        let ble = BLEManager()
        ble.demoMode = true
        check.begin(ble)
        XCTAssertTrue(check.on)
        XCTAssertEqual(check.hits, 0)
        let armed = expectation(description: "#T ушла на датчик")
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) {
            XCTAssertEqual(ble.lastSensorCommand?.text, Cmd.sync)
            armed.fulfill()
        }
        wait(for: [armed], timeout: 3)
        XCTAssertFalse(check.absorb("Invalid action"))
        XCTAssertTrue(check.refused)
        XCTAssertTrue(check.absorb("Start 1"))
        XCTAssertFalse(check.refused)
        XCTAssertEqual(check.waiting, .finish)
        XCTAssertTrue(check.absorb("Fin: 00-00-05-00"))
        XCTAssertEqual(check.waiting, .start)
        ble.demoMode = true   // новый BLEManager сам пошёл подключаться по Wi-Fi и вышел из демо
        check.finish(ble)
        XCTAssertFalse(check.on)
        XCTAssertEqual(ble.lastSensorCommand?.text, Cmd.reset)
        ble.demoMode = false
    }

    func testBeamCheckSaysWhyBlocked() {
        func why(connected: Bool = true, observer: Bool = false, watching: Bool = false, riders: Bool = false,
                 pult: Bool = false, busy: Bool = false) -> String? {
            BeamCheck.blocked(connected: connected, observer: observer, watching: watching, riders: riders,
                              pultBusy: pult, sensorBusy: busy)
        }
        XCTAssertNil(why())
        XCTAssertNotNil(why(connected: false))
        XCTAssertNotNil(why(observer: true))
        XCTAssertNotNil(why(watching: true))
        XCTAssertNotNil(why(riders: true))
        XCTAssertNotNil(why(pult: true))
        XCTAssertNotNil(why(busy: true))
    }
}

final class SessionLogTests: XCTestCase {
    private var folder: URL!

    override func setUp() {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    }

    override func tearDown() {
        try? FileManager.default.removeItem(at: folder)
    }

    func testOnlyDaysTheAppWrote() throws {
        let store = SessionLog(folder: folder)
        XCTAssertTrue(store.days().isEmpty)
        XCTAssertNil(store.export(day: "2026-12-15"))
        var c = DateComponents()
        c.calendar = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone.current
        c.year = 2026; c.month = 12; c.day = 15; c.hour = 10; c.minute = 0; c.second = 1
        let day = c.date!
        let earlier = c.calendar!.date(byAdding: .day, value: -1, to: day)!
        store.append(LogLine(date: day, kind: .info, text: "приложение запущено"))
        store.append(LogLine(date: day.addingTimeInterval(3), kind: .error, text: "Связь\nпотеряна"))
        store.append(LogLine(date: earlier, kind: .sent, text: "#T"))
        FileManager.default.createFile(atPath: store.file("2026-01-01").path, contents: Data())
        XCTAssertEqual(store.days(), [store.key(day), store.key(earlier)])
        XCTAssertFalse(store.days().contains("2026-01-01"))
        XCTAssertTrue(store.text(day: store.key(day)).contains("приложение запущено"))
        XCTAssertTrue(store.text(day: store.key(day)).contains("Связь потеряна"))
        XCTAssertFalse(store.text(day: store.key(day)).contains("\nпотеряна"))
        let tail = store.tail(day: store.key(day), maxLines: 1)
        XCTAssertEqual(tail.count, 1)
        XCTAssertEqual(tail[0].kind, .error)
        XCTAssertEqual(tail[0].text, "Связь потеряна")
        let sent = store.tail(day: store.key(earlier), maxLines: 1)
        XCTAssertEqual(sent.first?.kind, .sent)
        XCTAssertEqual(sent.first?.text, "#T")
        let url = try XCTUnwrap(store.export(day: store.key(day)))
        XCTAssertEqual(try String(contentsOf: url, encoding: .utf8), store.text(day: store.key(day)))
        XCTAssertTrue(store.hasEntries(on: day))
        XCTAssertFalse(store.hasEntries(on: c.calendar!.date(byAdding: .day, value: 1, to: day)!))
    }
}
