import Foundation
// Заглушки только для расчётной проверки на Linux (не код приложения).
enum Gender: String, Codable { case male, female }
struct Athlete: Codable, Identifiable, Equatable {
    var id: Int { bib }
    var bib: Int
    var lastName: String
    var firstName: String
    var birthYear: Int
    var gender: Gender
    var rank: String = ""
    var club: String = ""
    var group: String { "\(gender.rawValue), \(birthYear) г.р." }
    var name: String { [lastName, firstName].filter { !$0.isEmpty }.joined(separator: " ") }
}
enum BibLabel {
    static func short(_ bib: Int?) -> String { bib.map { String(format: "№ %03d", $0) } ?? "без номера" }
    static func full(_ bib: Int?, _ name: String?) -> String {
        guard let name, !name.isEmpty else { return short(bib) }
        return short(bib) + " · " + name
    }
}
enum SessionRole: String { case start, finish, watch
    static let storageKey = "s.role" }
struct UIDeviceStub { var model = "iPhone" }
enum UIDevice { static let current = UIDeviceStub() }

enum CSVText { static func safe(_ s: String) -> String { s } }
extension Array {
    mutating func remove(atOffsets offsets: IndexSet) {
        for i in offsets.sorted(by: >) { remove(at: i) }
    }
}

enum BLEManager { static func demoTimeString(_ s: Double) -> String { String(format: "%.2f", s) } }
final class FinishVideoRecorder { static let shared = FinishVideoRecorder(); static let directory: URL = { let d = FileManager.default.temporaryDirectory.appendingPathComponent("splittime-stand-finish-videos", isDirectory: true); try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true); return d }()   // своя папка: очистка роликов однажды стёрла всю временную папку (09.12.2026)
    func captureFinish(at: Date, total: Double?, name: String, completion: @escaping (String) -> Void) {} }
enum FinishSignal { static func play() {} }
final class Announcer { static var voiceOn = false; static let shared = Announcer(); func result(_ r: RaceResult, place: Int?) {} }
enum LiveActivityController {
    static func pool(items: [RaceResult], boardItems: [RaceResult], competition: Competition?) -> [RaceResult] { items }
    static func place(of r: RaceResult, in pool: [RaceResult]) -> (place: Int, total: Int)? { nil }
}
/// Пробный заезд: в стенде не включается.
final class TrialRun { static let bib = 999; static let shared = TrialRun()
    func consume(_ line: String) -> Bool { false }
    func covers(text: String, at: Date?) -> Bool { false }
    func coversPult(bib: Int, result: String) -> Bool { false } }
/// Параллельный старт в стенде не используется.
final class ParallelHeat {
    static func journalLane(_ text: String, fresh: Bool, variant: RaceVariant, heat: ParallelHeat?) -> Int? { nil }
    static func sensorNumber(in line: String) -> Int? { nil }
    func laneFor(line: String) -> Int? { nil }
    func bib(lane: Int) -> Int? { nil }
    func name(_ lane: Int) -> String? { nil }
    func record(_ r: RaceResult, lane: Int) {}
    func laneIsFromSensor(line: String) -> Bool { false }
    var lanes: [Int] = []
    var previous: [Int] = []
    var heatStartedAt: Date? { nil }
    func writeProtocol(_ source: [Int], into results: ResultsStore) {}
    func waitingLane(bib: Int) -> Int? { nil }
    struct Lane { var id: Int; var bib: Int; var resultID: UUID? }
    func belongsToPrevious(start: Date) -> Bool { false }
    func previousLane(for line: String) -> Lane? { nil }
    func recordPrevious(_ r: RaceResult, lane: Int) {}
    func hasResult(lane: Int) -> Bool { false }
}

/// «Проверка луча» на стенде выключена: строки идут в обработку как обычно.
final class BeamCheck {
    static let shared = BeamCheck()
    var on = false
    func absorb(_ line: String) -> Bool { false }
    func armLater(_ ble: FakeLink) {}
}
