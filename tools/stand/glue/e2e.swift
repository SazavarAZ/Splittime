import Foundation
@_silgen_name("vclock_set") func vclockSet(_ t: Double)
// Сквозная тренировка: настоящие обработчики приложения ⇄ настоящие прошивки моста и пульта (процесс srv).
var base = 1_800_000_000.0
struct Stat { var riders = 0, noBib = 0, finished = 0, ok = 0, silentWrong = 0, flaggedWrong = 0, flaggedOk = 0, missing = 0, dups = 0, noStartLine = 0 }
var examples: [String] = []
struct Cfg { var stall = 0, radio = 0, reboot = 0, dnf = 0, rtMin = 25, rtMax = 75, pultReboot = 0, sensorLoss = 0, interval = 8; var variant = RaceVariant.ski; var appRestart = 0; var dup = false; var shift = 0.0; var jitter = 0; var noStamps = false; var dupStart = false }
func scenario(seed: Int, _ c: Cfg, minutes: Int) -> Stat {
    let stall = c.stall, radio = c.radio, reboot = c.reboot, dnf = c.dnf
    base = 1_800_000_000.0 + c.shift
    let p = Process(); p.executableURL = URL(fileURLWithPath: "../fw/srv")
    p.arguments = ["\(seed)", "\(stall)", "\(radio)", "\(reboot)", "\(dnf)", "\(c.rtMin)", "\(c.rtMax)", "\(c.pultReboot)", "\(c.sensorLoss)", "\(c.jitter)"]
    let inP = Pipe(), outP = Pipe(); p.standardInput = inP; p.standardOutput = outP
    try! p.run()
    let w = inP.fileHandleForWriting; let r = outP.fileHandleForReading
    var buf = Data()
    func readLine() -> String { while true { if let i = buf.firstIndex(of: 10) { let l = String(decoding: buf[buf.startIndex..<i], as: UTF8.self); buf.removeSubrange(buf.startIndex...i); return l }; let d = r.availableData; if d.isEmpty { return "E 0" }; buf.append(d) } }
    func cmd(_ s: String) { w.write((s + "\n").data(using: .utf8)!) }
    let ud = UserDefaults(suiteName: "e-\(UUID().uuidString)")!
    let file = FileManager.default.temporaryDirectory.appendingPathComponent("e-\(UUID().uuidString).json")
    var store = ResultsStore(fileURL: file, defaults: ud)
    var session = RaceSession(defaults: ud); session.clearCourse(); session.variant = c.variant
    var link = FakeLink(); Glue(ble: link, results: store, session: session).wire()
    // Перезапуск приложения: всё заново из сохранённого (протокол, «на трассе», номер журнала моста).
    func restartApp() { let seq = link.syncedSeq; let pult = link.pult; let out = link.out
        store = ResultsStore(fileURL: file, defaults: ud); session = RaceSession(defaults: ud)
        link = FakeLink(); link.syncedSeq = seq; link.pult = pult; link.out = out; Glue(ble: link, results: store, session: session).wire(); link.send("@log \(seq)") }
    SensorStartClock.shared.reset()
    var needAuth = true
    cmd("P @auth skiliberty"); cmd("T 2500")
    var t: UInt32 = 0
    func pump() { while true { let l = readLine()
        if l.hasPrefix("E ") { t = UInt32(l.dropFirst(2)) ?? t; vclockSet(base + Double(t) / 1000); return }
        if l == "C" { needAuth = true; continue }
        if l.hasPrefix("L ") { let line = String(l.dropFirst(2)); vclockSet(base + Double(t) / 1000)
            if line == "@auth required", needAuth { needAuth = false; link.send("@auth skiliberty") }
            else if line == "@auth ok" { link.send("@time \(Int64(Date().timeIntervalSince1970 * 1000))"); link.send("@log \(link.syncedSeq)") }
            if ProcessInfo.processInfo.environment["TRACE"] == "\(seed)" { let before = session.onCourse.map { "\($0.bib)@" + String(format: "%.1f", (($0.crossedAt ?? $0.startedAt).timeIntervalSince1970 - base)) }.joined(separator: ","); link.received(line); let after = session.onCourse.map { "\($0.bib)@" + String(format: "%.1f", (($0.crossedAt ?? $0.startedAt).timeIntervalSince1970 - base)) }.joined(separator: ","); print(String(format: "%8.2f", Double(t) / 1000), line, before != after ? "   [трасса: \(after)]" : "") }
            else if c.noStamps, line.hasPrefix("@ts ") { }
            else { link.received(line); if c.dup, line.hasPrefix("@pult ") { link.received(line) }; if c.dupStart, line.hasPrefix("Start") { link.received(line) } } } } }
    pump()
    link.send("@pult Z \(c.interval)"); let bibs = (1...40).map(String.init).joined(separator: " "); link.send("@pult L a \(bibs)")
    var rr = UInt64(seed) &* 0x9E3779B97F4A7C15
    for _ in 0..<(minutes * 60 * 10) {
        rr = rr &* 6364136223846793005 &+ 1442695040888963407
        if c.appRestart > 0, (rr >> 33) % UInt64(c.appRestart * 10) == 0 { restartApp() }
        for c in link.out { cmd("P " + c); if ProcessInfo.processInfo.environment["TRACE"] == "\(seed)" { print("            → ", c) } }; link.out.removeAll()
        cmd("T 100"); pump()
    }
    cmd("H"); for _ in 0..<1500 { for c in link.out { cmd("P " + c) }; link.out.removeAll(); cmd("T 100"); pump() }
    cmd("Q"); var truth: [(bib: Int, rt: Double, dnf: Bool, started: Bool, finished: Bool)] = []
    while true { let l = readLine(); if l.hasPrefix("E ") { break }
        let f = l.split(separator: " ").compactMap { Int($0) }; if f.count == 6 { truth.append((f[0], Double(f[2]) / 100, f[3] == 1, f[4] == 1, f[5] == 1)) } }
    try? w.close(); p.terminate()
    var st = Stat(); st.riders = truth.count
    let timed = store.items.filter { $0.seconds != nil && $0.mode != ResultsStore.observerCopyMode }
    for x in truth {
        if !x.started { st.noStartLine += 1; continue }
        guard x.finished else { continue }
        st.finished += 1
        let recs = timed.filter { abs(($0.seconds ?? -1) - x.rt) < 0.005 }
        let sameTime = truth.filter { $0.finished && abs($0.rt - x.rt) < 0.005 }.count
        if !recs.contains(where: { $0.athlete == x.bib }), recs.first?.athlete == nil, !recs.isEmpty { st.noBib += 1; continue }
        if recs.isEmpty { st.missing += 1; if examples.count < 12 { examples.append("seed \(seed): нет результата № \(x.bib) \(x.rt)") }; continue }
        if recs.count > sameTime { st.dups += 1; if examples.count < 12 { examples.append("seed \(seed): дубль \(x.rt): " + recs.map { "\($0.athlete ?? -1) \($0.text)" }.joined(separator: ", ")) } }
        let r = recs.first { $0.athlete == x.bib } ?? recs[0]
        if r.athlete == x.bib { if r.bibCheck == nil { st.ok += 1 } else { st.flaggedOk += 1 } }
        else if r.bibCheck == nil { st.silentWrong += 1; if examples.count < 12 { examples.append("seed \(seed): \(x.rt) у № \(x.bib) записан № \(r.athlete ?? -1) без пометки") } }
        else { st.flaggedWrong += 1; if ProcessInfo.processInfo.environment["FW"] != nil, examples.count < 12 { examples.append("seed \(seed): \(x.rt) у № \(x.bib) записан № \(r.athlete ?? -1) [\(r.bibCheck ?? "")] dnf-соседи: " + truth.filter { $0.dnf }.map { "\($0.bib)" }.joined(separator: ",")) } }
    }
    if ProcessInfo.processInfo.environment["DUMP"] == "\(seed)" {
        for x in truth { print("ИСТИНА № \(x.bib) время \(x.rt) старт \(x.started) финиш \(x.finished)") }
        for i in store.items.reversed() { print("ПРОТОКОЛ № \(i.athlete ?? -1) \(i.text) \(i.bibCheck ?? "") \(i.date.timeIntervalSince1970 - base)") }
    }
    return st
}
let args = CommandLine.arguments
let N = args.count > 1 ? Int(args[1])! : 6
let mins = args.count > 2 ? Int(args[2])! : 6
func cfg(_ f: (inout Cfg) -> Void) -> Cfg { var c = Cfg(); f(&c); return c }
let scen: [(String, Cfg)] = [("без помех", Cfg()), ("у телефона пропадает Wi-Fi", cfg { $0.stall = 40 }), ("пульт теряет радио", cfg { $0.radio = 40 }),
    ("мост перезагружается", cfg { $0.reboot = 200 }), ("сходы спортсменов", cfg { $0.dnf = 5 }), ("всё сразу", cfg { $0.stall = 50; $0.radio = 50; $0.reboot = 300; $0.dnf = 6 }),
    ("пульт перезагружается", cfg { $0.pultReboot = 150 }), ("датчик пропадает у моста", cfg { $0.sensorLoss = 60 }),
    ("частые старты (интервал 3 с)", cfg { $0.interval = 3 }), ("длинные заезды и обгоны 20–150 с", cfg { $0.rtMin = 20; $0.rtMax = 150 }),
    ("перезапуск приложения", cfg { $0.appRestart = 90 }), ("события пульта дважды", cfg { $0.dup = true }), ("события пульта дважды + радио", cfg { $0.dup = true; $0.radio = 40 }),
    ("сдвиг часов на полгода", cfg { $0.shift = 15_552_000 }), ("Wi-Fi + перезапуск приложения", cfg { $0.stall = 40; $0.appRestart = 120 }),
    ("последовательный старт", cfg { $0.variant = .turn }), ("рывки Wi-Fi телефона", cfg { $0.jitter = 8 }),
    ("мост без отметок @ts + рывки Wi-Fi", cfg { $0.jitter = 8; $0.noStamps = true }), ("строка старта дважды", cfg { $0.dupStart = true }),
    ("частые старты + радио", cfg { $0.interval = 3; $0.radio = 40 }), ("долгие пропадания Wi-Fi + сходы", cfg { $0.stall = 20; $0.dnf = 5 }),
    ("пульт перезагружается + радио", cfg { $0.pultReboot = 200; $0.radio = 50 }), ("последовательный + сходы + рывки", cfg { $0.variant = .turn; $0.dnf = 5; $0.jitter = 10 }), ("последовательный + радио + Wi-Fi", cfg { $0.variant = .turn; $0.radio = 50; $0.stall = 50 })]
let only = args.count > 3 ? args[3] : ""
for (k, (name, c)) in scen.enumerated() where only.isEmpty || name.contains(only) {
    var tot = Stat()
    for i in 0..<N { let st = scenario(seed: 1000 + i * 17 + k * 101, c, minutes: mins)
        tot.riders += st.riders; tot.finished += st.finished; tot.ok += st.ok; tot.silentWrong += st.silentWrong; tot.flaggedWrong += st.flaggedWrong
        tot.flaggedOk += st.flaggedOk; tot.missing += st.missing; tot.dups += st.dups; tot.noStartLine += st.noStartLine; tot.noBib += st.noBib }
    let bad = tot.silentWrong + tot.missing + tot.dups + tot.noStartLine
    print(String(format: "%@ %-28@ финишей %4d  верно %4d (с пометкой %d)  чужой без пометки %d  чужой с пометкой %d  нет результата %d  без номера %d  дубли %d  ушли без «Start» %d",
                 bad == 0 ? "ok" : "!!", name as NSString, tot.finished, tot.ok + tot.flaggedOk, tot.flaggedOk, tot.silentWrong, tot.flaggedWrong, tot.missing, tot.noBib, tot.dups, tot.noStartLine))
}
for e in examples { print("  " + e) }
