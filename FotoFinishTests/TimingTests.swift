import XCTest
@testable import FotoFinish

final class TimingTests: XCTestCase {
    override func tearDown() { ClockCorrection.ppm = 0; super.tearDown() }

    func testBackupRunTime() {
        let start = Date(timeIntervalSince1970: 1000)
        XCTAssertEqual(BackupTime.runTime(crossedAt: start, finishedAt: start.addingTimeInterval(31.4))!, 31.4, accuracy: 1e-6)
        XCTAssertNil(BackupTime.runTime(crossedAt: nil, finishedAt: start))
        XCTAssertNil(BackupTime.runTime(crossedAt: start, finishedAt: start.addingTimeInterval(-1)))
    }

    func testBackupMismatchThreshold() {
        XCTAssertFalse(BackupTime.isSuspicious(sensor: 31.48, backup: 31.9))   // доставка ~0,5 с — норма
        XCTAssertFalse(BackupTime.isSuspicious(sensor: 31.48, backup: 32.6))   // 1,12 < 1,5 + 0,65
        XCTAssertTrue(BackupTime.isSuspicious(sensor: 31.48, backup: 35.0))    // чужой финиш
        XCTAssertTrue(BackupTime.isSuspicious(sensor: 31.48, backup: 28.0))
    }

    func testResultMismatchFlag() {
        var r = RaceResult(date: Date(), athlete: 7, mode: "Лыжи", text: "Res: 00:00:31:48")
        XCTAssertFalse(r.backupMismatch)
        r.backup = 31.9
        XCTAssertFalse(r.backupMismatch)
        r.backup = 40
        XCTAssertTrue(r.backupMismatch)
        r.manual = true   // время вписал судья — резервное не сверяем
        XCTAssertFalse(r.backupMismatch)
    }

    func testClockCorrection() {
        let r = RaceResult(date: Date(), athlete: 1, mode: "Лыжи", text: "Res: 00:00:30:00")
        XCTAssertEqual(r.seconds!, 30, accuracy: 1e-9)
        ClockCorrection.ppm = ClockCorrection.measuredPPM
        XCTAssertEqual(r.seconds!, 29.9196, accuracy: 1e-9)
        // По FIS лишнее отбрасывается: 29,9196 → «29.91». Прежнее округление до тысячных давало «29.92» (08.12.2026).
        XCTAssertEqual(TimeParser.format(r.seconds!), "29.91")
        XCTAssertEqual(FIS.hundredths(r.seconds!), 29.91, accuracy: 1e-9)
        XCTAssertEqual(r.rawSeconds!, 30, accuracy: 1e-9)
        var hand = r
        hand.manual = true
        XCTAssertEqual(hand.seconds!, 30, accuracy: 1e-9)
        var pult = r
        pult.fromPult = true
        XCTAssertEqual(pult.seconds!, 30, accuracy: 1e-9)
    }

    /// Аудит 08.12.2026: сверка с резервом — по времени с поправкой; родителям и в протоколе — пометка о поправке.
    func testBackupUsesCorrectedTimeAndNotes() {
        ClockCorrection.ppm = 20000   // 2 %: 10,00 → 9,80
        defer { ClockCorrection.ppm = 0 }
        var r = RaceResult(date: Date(), athlete: 1, mode: "Лыжи", text: "Res: 00:00:10:00")
        r.backup = 11.6
        // Без поправки расхождение 1,60 < 1,5 + 0,23 — не заметили бы; с поправкой 1,80 — заметно.
        XCTAssertTrue(r.backupMismatch)
        XCTAssertEqual(LiveSnapshot.correctionPercent(2680), "−0,27")
        XCTAssertNil(LiveSnapshot.correctionPercent(0))
        XCTAssertEqual(LiveSnapshot.notes(competition: false, ppm: 0), "Результаты предварительные")
        XCTAssertTrue(LiveSnapshot.notes(competition: true, ppm: 2680).contains("итоги объявит судья"))
        XCTAssertTrue(LiveSnapshot.notes(competition: false, ppm: 2680).contains("(−0,27 %), на экране датчика — без неё"))
    }

    /// Перекрёстный анализ 08.12.2026: мусор в эфире с огромным числом не результат и не роняет показ.
    func testAbsurdTimeIsNotResult() {
        let junk = "99999999999999999999:00.50"
        XCTAssertNil(TimeParser.seconds(from: junk))
        XCTAssertFalse(ResultDetector.looksLikeTime(junk))
        XCTAssertNil(TimeParser.seconds(from: "Res: 99:99:99:99"))      // больше суток
        XCTAssertEqual(TimeParser.seconds(from: "Fin: 00-99-99-99")!, 6039.99, accuracy: 1e-9)
        XCTAssertEqual(TimeParser.format(1e30), TimeParser.format(TimeParser.maxSeconds))
        XCTAssertEqual(TimeParser.format(.nan), "0.00")
        XCTAssertEqual(TimeParser.precise(-5), "0.000")
        XCTAssertEqual(FIS.format(.infinity), "0.00")
        XCTAssertTrue(ResultDetector.looksLikeTime("Fin: 00-00-31-48"))
        XCTAssertTrue(ResultDetector.looksLikeTime("1:02.50"))
    }

    /// Аудит 08.12.2026: ссылку на страницу родителей не угадать по имени бакета.
    func testCloudFolderUnguessable() {
        XCTAssertTrue(CloudLive.isGuessable("live"))
        XCTAssertTrue(CloudLive.isGuessable(""))
        XCTAssertTrue(CloudLive.isGuessable("kids"))
        let f = CloudLive.randomFolder()
        XCTAssertFalse(CloudLive.isGuessable(f))
        XCTAssertEqual(CloudLive.cleanFolder(f), f)
        XCTAssertNotEqual(f, CloudLive.randomFolder())
    }

    /// Поправка не мешает узнать дубль: сверка идёт по строке датчика.
    func testDuplicateDetectionIgnoresCorrection() {
        ClockCorrection.ppm = ClockCorrection.measuredPPM
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".json")
        let store = ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: UUID().uuidString)!)
        let now = Date()
        XCTAssertNotNil(store.consider("Res: 00:00:30:00", athlete: 1, mode: "Лыжи", lastCommand: nil, now: now, fromPult: true))
        XCTAssertNil(store.consider("Res: 00:00:30:00", athlete: 1, mode: "Лыжи", lastCommand: nil, now: now))
        XCTAssertEqual(store.items.count, 1)
    }
}

final class BibRecognitionTests: XCTestCase {
    func testNumbersFromText() {
        XCTAssertEqual(BibRecognition.numbers(in: ["№ 017", "SBL 2026", "12"]), [17, 12])
        XCTAssertEqual(BibRecognition.numbers(in: ["0", "1000", "abc"]), [])
    }

    func testPickPrefersRoster() {
        XCTAssertEqual(BibRecognition.pick([5, 17], known: [17, 20]), 17)
        XCTAssertNil(BibRecognition.pick([5], known: [17]))       // цифра с фона, не из списка
        XCTAssertEqual(BibRecognition.pick([5, 17], known: []), 5)  // список пуст — что видно крупнее
    }

    func testStableReading() {
        var r = StableReading(need: 3)
        XCTAssertNil(r.feed(17)); XCTAssertNil(r.feed(17)); XCTAssertEqual(r.feed(17), 17)
        XCTAssertNil(r.feed(18))
        XCTAssertNil(r.feed(nil)); XCTAssertNil(r.feed(17))
    }
}

/// Протокол федерации: фамилии выдуманные.
final class FederationProtocolTests: XCTestCase {
    let sample = """
                                   Стартовый протокол
      Номе  Старт   Катего   Фамилия, Имя              Год     Спорт   Территория              Клуб
     р п/п  .       -рия     частника                  рожд.   .
      1        73   С-1м   Тестов Пробник              2011    1       Энская                  СШ «Снежинка», клуб
                                                                       обл.                    «Вираж»
      2        74   С-1м   Примеров Образец            2012    кмс     Условный                СШ №4

      3        75   К-1ж   Выдумкина Анна-Мария        2010    б/р     Пример кр.              ДЮСШ
    """

    func testDetectAndParse() throws {
        XCTAssertTrue(FederationProtocol.looksLike(sample))
        XCTAssertFalse(FederationProtocol.looksLike("№;Фамилия;Имя\n1;Тестов;Пробник\n"))
        let rows = FederationProtocol.rows(sample)
        XCTAssertEqual(rows.count, 4)
        XCTAssertEqual(rows[1], ["73", "Тестов", "Пробник", "2011", "1", "СШ «Снежинка», клуб"])
        XCTAssertEqual(rows[3][1], "Выдумкина")
        XCTAssertEqual(rows[3][2], "Анна-Мария")
        let out = StartListImport.athletes(from: rows)
        XCTAssertEqual(out.athletes.map(\.bib), [73, 74, 75])
        XCTAssertEqual(out.athletes[1].rank, "кмс")
    }

    func testCP1251Import() throws {
        let data = sample.data(using: .windowsCP1251)!
        let rows = try StartListImport.rows(from: data)
        XCTAssertEqual(rows.count, 4)
    }

    func testResultsText() {
        func r(_ bib: Int, _ t: String) -> RaceResult { RaceResult(date: Date(), athlete: bib, mode: "Лыжи", text: t) }
        let items = [r(2, "Res: 00:00:31:00"), r(1, "Res: 00:00:30:50"), r(2, "Res: 00:00:30:90"), r(3, "DNF")]
        let lines = FederationProtocol.lines(items)
        XCTAssertEqual(lines.map(\.bib), [1, 2, 3])
        XCTAssertEqual(lines.map(\.place), [1, 2, nil])
        XCTAssertEqual(lines[1].gap, "+0.40")
        let text = FederationProtocol.text(items, title: "Тренировка")
        XCTAssertTrue(text.contains("DNF"))
        XCTAssertNotNil(text.data(using: .windowsCP1251))
    }
}

final class ReceiptPrintTests: XCTestCase {
    func testReceipt() {
        func r(_ bib: Int, _ t: String) -> RaceResult { RaceResult(date: Date(), athlete: bib, mode: "Лыжи", text: t) }
        let items = [r(2, "Res: 00:00:31:00"), r(1, "Res: 00:00:30:50")]
        XCTAssertEqual(ReceiptPrint.lines(items), ["1. №001\t30.50", "2. №002\t31.00"])
        let pdf = ReceiptPrint.pdf(items, title: "Тренировка", width: .mm58)
        XCTAssertTrue(pdf.starts(with: Data("%PDF".utf8)))
        XCTAssertEqual(ReceiptPrint.Width.mm80.points, 226.77, accuracy: 0.01)
    }
}

final class TwoCoursesTests: XCTestCase {
    func testMergeNewestFirstWithoutDemo() {
        let t = Date()
        let a = [RaceResult(date: t.addingTimeInterval(-10), athlete: 1, mode: "Лыжи", text: "Res: 00:00:30:00")]
        var demo = RaceResult(date: t, athlete: 9, mode: "Лыжи", text: "Res: 00:00:10:00"); demo.demo = true
        let b = [RaceResult(date: t.addingTimeInterval(-5), athlete: 2, mode: "Лыжи", text: "Res: 00:00:31:00"), demo]
        let rows = TwoCoursesMerge.rows(a, b)
        XCTAssertEqual(rows.map(\.course), [2, 1])
        XCTAssertEqual(rows.map { $0.result.athlete }, [2, 1])
    }
}

final class AthleteCompareTests: XCTestCase {
    func testOnlySelectedRankedWithGap() {
        let a = AthleteStats(athlete: 1, times: [31.0, 30.5], dnf: 0)
        let b = AthleteStats(athlete: 2, times: [30.0], dnf: 0)
        let c = AthleteStats(athlete: 3, times: [29.0], dnf: 0)   // не выбран
        let d = AthleteStats(athlete: 4, times: [], dnf: 1)
        let rows = AthleteCompare.rows([a, b, c, d], selected: [1, 2, 4])
        XCTAssertEqual(rows.map(\.id), [2, 1, 4])
        XCTAssertEqual(rows.map(\.place), [1, 2, nil])
        XCTAssertEqual(rows[1].gap!, 0.5, accuracy: 1e-9)
        XCTAssertNil(rows[2].gap)
    }
}

final class TrackTrendTests: XCTestCase {
    private func r(_ bib: Int?, _ secs: Double, _ min: Double, mode: String = "Лыжи") -> RaceResult {
        let cs = Int((secs * 100).rounded())
        let text = String(format: "Res: 00:%02d:%02d:%02d", cs / 6000, cs / 100 % 60, cs % 100)
        return RaceResult(date: Date(timeIntervalSince1970: 36000 + min * 60), athlete: bib, mode: mode, text: text)
    }

    func testPercentToPersonalBestAndSingleRunsDropped() {
        let pts = TrackTrend.points([r(1, 30, 0), r(1, 33, 10), r(2, 40, 5), r(2, 40, 15), r(3, 25, 7), r(nil, 20, 8)])
        XCTAssertEqual(pts.map(\.athlete), [1, 2, 1, 2])
        XCTAssertEqual(pts[2].percent, 10, accuracy: 0.01)
        XCTAssertEqual(pts[0].percent, 0, accuracy: 0.01)
    }

    func testBestIsPerDiscipline() {
        let pts = TrackTrend.points([r(1, 30, 0), r(1, 31, 1), r(1, 10, 2, mode: "Челнок"), r(1, 11, 3, mode: "Челнок")])
        XCTAssertEqual(pts.map(\.percent).max()!, 10, accuracy: 0.01)
    }

    func testVerdictSlowingTrack() {
        var items: [RaceResult] = []
        for i in 0..<6 { items.append(r(1, 30 + Double(i) * 0.6, Double(i) * 10)); items.append(r(2, 40 + Double(i) * 0.8, Double(i) * 10 + 5)) }
        let v = TrackTrend.verdict(TrackTrend.points(items))!
        XCTAssertTrue(v.hasPrefix("К концу тренировки медленнее"), v)
        XCTAssertEqual(TrackTrend.smooth(TrackTrend.points(items)).count, 12)
    }
}
