import Foundation
// Аудит входных форматов: мусор во все разборщики приложения — без падений и без абсурдных значений.
struct SM: RandomNumberGenerator { var x: UInt64; mutating func next() -> UInt64 { x &+= 0x9E3779B97F4A7C15; var z = x; z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9; z = (z ^ (z >> 27)) &* 0x94D049BB133111EB; return z ^ (z >> 31) } }
var g = SM(x: UInt64(CommandLine.arguments.count > 1 ? Int(CommandLine.arguments[1])! : 77))
func r(_ n: Int) -> Int { Int.random(in: 0..<n, using: &g) }
let alpha = Array("0123456789 :;.,-+_=@#!?/\\abcdefnstxyzSFRIKQXGCOVWHLNTFinStartResNum@ts@rec@logged@pult@state@ok@err@warn\t\r\nЁёПрФин\u{0}\u{7f}\u{1F3BF}")
func junk(_ n: Int) -> String { String((0..<n).map { _ in alpha[r(alpha.count)] }) }
let seeds = ["Fin: 00-00-31-48", "Start 12: 26/12/08 10-00-00", "@rec 5 1800000000000 12 Fin: 00-00-31-48", "@logged 7 Fin: 00-00-31-48", "@pult K 7:12 12:5",
             "@pult F 12 0:31.48", "@ts 123456", "z: !=0001_i=1-2_ver=3.3_b=0_Vbat=3.92_p=6_o=1_h=2_f=0_a=h", "Num 005 St: 07-42-11 Fin: 00-00-45-31", "Res: 00:00:10:43", "Int 1: 00:00:10:43",
             "@state connected HC-06", "@loginfo 12 300 921600 24:0A:C4:12:34:56", "@bat 3950mV charging", "@log done 3 15", "t1: 00:00:12.34"]
func mutate(_ s: String) -> String {
    var c = Array(s)
    for _ in 0..<(1 + r(4)) { guard !c.isEmpty else { break }
        switch r(5) { case 0: c[r(c.count)] = alpha[r(alpha.count)]; case 1: c.insert(alpha[r(alpha.count)], at: r(c.count + 1)); case 2: c.remove(at: r(c.count))
        case 3: c.insert(contentsOf: Array(String(r(2) == 0 ? Int.max : r(100000))), at: r(c.count + 1)); default: c += Array(junk(r(20))) } }
    return String(c)
}
var bad: [String: Int] = [:]; var runs = 0
func check(_ k: String, _ ok: Bool, _ m: @autoclosure () -> String) { if !ok { bad[k, default: 0] += 1; if bad[k]! <= 2 { print("НАРУШЕНИЕ [\(k)]:", m()) } } }
let ud = UserDefaults(suiteName: "tz-\(UUID().uuidString)")!
let st = ResultsStore(fileURL: FileManager.default.temporaryDirectory.appendingPathComponent("tz-\(UUID().uuidString).json"), defaults: ud)
var splitter = LineSplitter()
for i in 0..<200_000 {
    runs += 1
    let line = r(3) == 0 ? junk(r(120)) : mutate(seeds[r(seeds.count)])
    _ = BridgeMessage.parse(line)
    _ = PultEvent.parse(line.hasPrefix("@pult ") ? String(line.dropFirst(6)) : line)
    let rep = SensorReply.parse(line)
    if case .finish(let s) = rep { check("время финиша конечное", s.isFinite, line) }
    if let s = TimeParser.seconds(from: line) { check("время в пределах суток", s >= 0 && s < TimeParser.maxSeconds, "\(line) → \(s)")
        _ = TimeParser.format(s); _ = TimeParser.precise(s); _ = FIS.format(s) }
    _ = SensorConfig.parse(line)
    _ = SensorStartClock.stamp(of: line)
    if ResultDetector.looksLikeTime(line) { check("результат разбирается", TimeParser.seconds(from: line) != nil, line) }
    _ = BridgeLineDelay.self
    if i % 50 == 0 { _ = st.consider(line, athlete: r(5) == 0 ? nil : r(1000), mode: "Лыжи", lastCommand: nil); _ = st.checkNumLine(line) }
    var bytes = Data(line.utf8); if r(4) == 0 { bytes.append(contentsOf: (0..<r(8)).map { _ in UInt8(r(256)) }) }
    for l in splitter.append(bytes) { _ = BridgeMessage.parse(l) }
    if r(10) == 0 { _ = splitter.flush() }
    _ = BLEManager.maskSecrets(line); _ = BLEManager.isSettingCommand(line); _ = BLEManager.versionAtLeast(line, 2, 2)
}
// Испорченный файл протокола: не падает, копия остаётся, сохранение не стирает её.
for k in 0..<300 { runs += 1
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("tzf-\(UUID().uuidString).json")
    let good = try! JSONEncoder().encode([RaceResult(date: Date(), athlete: 5, mode: "Лыжи", text: "31.48")])
    var d = good; for _ in 0..<(1 + r(6)) { if d.isEmpty { break }; d[r(d.count)] = UInt8(r(256)) }; if k % 3 == 0 { d = d.prefix(r(d.count)) }
    try! d.write(to: url)
    let s = ResultsStore(fileURL: url, defaults: UserDefaults(suiteName: "tzf\(k)-\(UUID().uuidString)")!)
    if s.items.isEmpty, (try? JSONDecoder().decode([RaceResult].self, from: d)) == nil { check("испорченный файл сохранён рядом", s.damagedCopy != nil, "\(k)") }
}
print("разборщики: \(runs) входов; нарушений: \(bad.isEmpty ? "0" : bad.description)")
