import Foundation
// Сквозная тренировка: настоящие обработчики приложения ⇄ настоящие прошивки моста и пульта (процесс srv).
var base = 1_800_000_000.0
struct Stat { var riders = 0, inv = 0, noBib = 0, finished = 0, ok = 0, silentWrong = 0, flaggedWrong = 0, flaggedOk = 0, missing = 0, dups = 0, noStartLine = 0 }
var examples: [String] = []
var lastProto: [String] = [], lastTruth: [String] = [], lastFlags: [String] = []
struct Cfg { var stall = 0, radio = 0, reboot = 0, dnf = 0, rtMin = 25, rtMax = 75, pultReboot = 0, sensorLoss = 0, interval = 8; var variant = RaceVariant.ski; var appRestart = 0; var dup = false; var shift = 0.0; var jitter = 0; var noStamps = false; var dupStart = false; var bytes = 0.0; var clockJump = 0.0; var invariants = true; var resFmt = 0; var fixedRt = 0; var reloadLog = false; var restartOnAuth = false; var bibBase = 0; var noPult = false }
func scenario(seed: Int, _ c: Cfg, minutes: Int) -> Stat {
    let stall = c.stall, radio = c.radio, reboot = c.reboot, dnf = c.dnf
    base = 1_800_000_000.0 + c.shift
    let p = Process(); p.executableURL = URL(fileURLWithPath: "../fw/" + (ProcessInfo.processInfo.environment["SRV"] ?? "srv"))
    p.arguments = ["\(seed)", "\(stall)", "\(radio)", "\(reboot)", "\(dnf)", "\(c.rtMin)", "\(c.rtMax)", "\(c.pultReboot)", "\(c.sensorLoss)", "\(c.jitter)", "\(c.resFmt)", "\(c.fixedRt)", "\(c.noPult ? 1 : 0)"]
    let inP = Pipe(), outP = Pipe(); p.standardInput = inP; p.standardOutput = outP
    try! p.run()
    let w = inP.fileHandleForWriting; let r = outP.fileHandleForReading
    var buf = Data()
    func readLine() -> String { while true { if let i = buf.firstIndex(of: 10) { let l = String(decoding: buf[buf.startIndex..<i], as: UTF8.self); buf.removeSubrange(buf.startIndex...i); return l }; let d = r.availableData; if d.isEmpty { return "E 0" }; buf.append(d) } }
    func cmd(_ s: String) { w.write((s + "\n").data(using: .utf8)!) }
    let suite = "e-\(UUID().uuidString)"
    let ud = UserDefaults(suiteName: suite)!
    let file = FileManager.default.temporaryDirectory.appendingPathComponent("e-\(UUID().uuidString).json")
    // На macOS каждое хранилище настроек — файл в ~/Library/Preferences: убрать за собой, иначе тысячи файлов.
    defer { ud.removePersistentDomain(forName: suite); try? FileManager.default.removeItem(at: file) }
    var store = ResultsStore(fileURL: file, defaults: ud)
    var session = RaceSession(defaults: ud); session.clearCourse(); session.variant = c.variant
    var link = FakeLink(); link.lineDelay = BridgeLineDelay(defaults: ud); Glue(ble: link, results: store, session: session).wire()
    // Перезапуск приложения: всё заново из сохранённого (протокол, «на трассе», номер журнала моста).
    func restartApp() { let seq = link.syncedSeq; let pult = link.pult; let out = link.out
        store = ResultsStore(fileURL: file, defaults: ud); session = RaceSession(defaults: ud)
        link = FakeLink(); link.lineDelay = BridgeLineDelay(defaults: ud); link.syncedSeq = seq; link.pult = pult; link.out = out; Glue(ble: link, results: store, session: session).wire(); link.send("@log \(seq)") }
    SensorStartClock.shared.reset()
    var needAuth = true
    var invBad = 0
    var splitter = LineSplitter()
    var byteRng = UInt64(seed) &* 2862933555777941757 &+ 3037000493
    func rnd() -> Double { byteRng = byteRng &* 6364136223846793005 &+ 1442695040888963407; return Double(byteRng >> 11) / Double(1 << 53) }
    // Сначала узнать время мира: раньше вход шёл одним шагом 2,5 с, телефон отвечал «@time» со временем начала шага,
    // и часы моста отставали от телефона на 2,5–3,5 с весь прогон (записи журнала «@rec» — не там).
    cmd("T 1")
    var t: UInt32 = 0
    func handle(_ line: String) {
            if line == "@auth required", needAuth { needAuth = false; link.send("@auth skiliberty") }
            else if line == "@auth ok" { if c.restartOnAuth, t > 20000 { restartApp() }; link.send("@time \(Int64(Date().timeIntervalSince1970 * 1000))"); link.send("@loginfo"); link.send("@diag"); link.send("@log \(link.syncedSeq)") }
            if c.noStamps, line.hasPrefix("@ts ") { return }   // и при трассировке: раньше она шла с отметками
            if ProcessInfo.processInfo.environment["TRACE"] == "\(seed)" { let before = session.onCourse.map { "\($0.bib)@" + String(format: "%.1f", (($0.crossedAt ?? $0.startedAt).timeIntervalSince1970 - base)) }.joined(separator: ","); link.received(line); let after = session.onCourse.map { "\($0.bib)@" + String(format: "%.1f", (($0.crossedAt ?? $0.startedAt).timeIntervalSince1970 - base)) }.joined(separator: ","); print(String(format: "%8.2f", Double(t) / 1000), line, before != after ? "   [трасса: \(after)]" : "") }
            else if c.noStamps, line.hasPrefix("@ts ") { }
            else { link.received(line); if c.dup, line.hasPrefix("@pult ") { link.received(line) }; if c.dupStart, line.hasPrefix("Start") { link.received(line) } }
    }
    // Строки одного шага (100 мс) — одна порция, как одно чтение из сети: приложение видит, что их пришло несколько.
    var chunk: [String] = []
    func flushChunk() { link.chunkSensorLines = chunk.filter { !$0.hasPrefix("@") }.count; vclockSet(base + Double(t) / 1000)
        for line in chunk { handle(line) }; chunk.removeAll(); link.chunkSensorLines = 0 }
    func pump() { while true { let l = readLine()
        if l.hasPrefix("E ") { flushChunk(); t = UInt32(l.dropFirst(2)) ?? t; vclockSet(base + Double(t) / 1000); return }
        if l == "C" { needAuth = true; link.lineDelay.connected(); link.bridgeID = nil; link.bridgeBoot = nil; continue }   // новое подключение к мосту — как BLEManager
        if l.hasPrefix("L "), c.bytes > 0 {
            var data = Data((String(l.dropFirst(2)) + "\r\n").utf8)
            var lines: [String] = []
            while !data.isEmpty { let n = max(1, min(data.count, Int(rnd() * 40))); lines += splitter.append(data.prefix(n)); data.removeFirst(n)
                if rnd() < c.bytes, splitter.hasPending { lines += splitter.flush() } }
            for line in lines { vclockSet(base + Double(t) / 1000); handle(line) }
            continue
        }
        if l.hasPrefix("L ") { chunk.append(String(l.dropFirst(2))) } } }
    pump(); cmd("P @auth skiliberty")
    for _ in 0..<25 { for c in link.out { cmd("P " + c) }; link.out.removeAll(); cmd("T 100"); pump() }
    // Как приложение: пульт 2.2 получает список одной командой «L», старый — по одному номеру «Q» раз в 0,5 с.
    for _ in 0..<40 { for c in link.out { cmd("P " + c) }; link.out.removeAll(); cmd("T 100"); pump() }
    var listQ: [Int] = []
    // Старт с телефона (пульта нет): судья раз в интервал нажимает «Старт» — #n, через 0,4 с #T, как SkiRaceView.start().
    var phoneNext = 1, phoneAt: UInt32 = t + 3000, phoneSync: UInt32 = 0, phoneWaitSince: UInt32 = 0, phoneRepress = 0
    if !c.noPult { link.send("@pult Z \(c.interval)") }
    if c.noPult {} else if BLEManager.versionAtLeast(link.pult.firmware, 2, 2) { link.send("@pult L a " + (1...40).map { String($0 + c.bibBase) }.joined(separator: " ")) } else { listQ = (1...40).map { $0 + c.bibBase } }
    var rr = UInt64(seed) &* 0x9E3779B97F4A7C15
    for _ in 0..<(minutes * 60 * 10) {
        rr = rr &* 6364136223846793005 &+ 1442695040888963407
        if c.appRestart > 0, (rr >> 33) % UInt64(c.appRestart * 10) == 0 { restartApp() }
        if c.noPult {
            if phoneSync != 0, t >= phoneSync { link.send(Cmd.sync); phoneSync = 0 }
            // Судья видит, что вызванный 45 с так и не ушёл (команда до датчика не дошла — мост перезагружался):
            // снимает его и нажимает «СТАРТ» ему же ещё раз.
            if session.hasWaitingStarter, phoneSync == 0 {
                if phoneWaitSince == 0 { phoneWaitSince = t }
                else if t - phoneWaitSince > 45_000, let w = session.onCourse.first(where: { $0.crossedAt == nil })?.bib {
                    session.remove(w); link.send(Cmd.athlete(w)); session.started(w); phoneSync = t + 400; phoneWaitSince = 0; phoneRepress += 1
                }
            } else { phoneWaitSince = 0 }
            if t >= phoneAt, phoneNext <= max(40, minutes * 5), phoneNext + c.bibBase <= 998, phoneSync == 0, !session.hasWaitingStarter, !session.gateArmedForNobody {
                let b = phoneNext + c.bibBase; phoneNext += 1
                link.send(Cmd.athlete(b)); session.started(b); phoneSync = t + 400
                phoneAt = t + UInt32(c.interval * 1000)
            }
        }
        if !listQ.isEmpty, rr % 5 == 0 { link.send("@pult Q \(listQ.removeFirst())") }
        if c.clockJump != 0, (rr >> 40) % 1500 == 0 { base += (rr >> 20) % 2 == 0 ? c.clockJump : -c.clockJump }
        if c.invariants {
            let bibs = session.onCourse.map(\.bib)
            if Set(bibs).count != bibs.count { invBad += 1; if examples.count < 12 { examples.append("seed \(seed): номер дважды на трассе \(bibs)") } }
            if session.onCourse.contains(where: { s in let x = s.crossedAt ?? s.startedAt; return x.timeIntervalSince1970 > Date().timeIntervalSince1970 + 5 }) { invBad += 1; if examples.count < 12 { examples.append("seed \(seed): старт в будущем") } }
            let ids = store.items.map(\.id); if Set(ids).count != ids.count { invBad += 1 }
        }
        for c in link.out { cmd("P " + c); if ProcessInfo.processInfo.environment["TRACE"] == "\(seed)" { print("            → ", c) } }; link.out.removeAll()
        cmd("T 100"); pump()
    }
    if ProcessInfo.processInfo.environment["STUCK"] != nil {
        print("  [seed \(seed)] повторных «СТАРТ» \(phoneRepress), вызвано \(phoneNext - 1), на трассе \(session.onCourse.map { "\($0.bib)\($0.crossedAt == nil ? "?" : "")" }), ждёт старта \(session.hasWaitingStarter), взвод ни для кого \(session.gateArmedForNobody)")
    }
    cmd("H"); for _ in 0..<1500 { for c in link.out { cmd("P " + c) }; link.out.removeAll(); cmd("T 100"); pump() }
    if c.reloadLog {
        // Повторная загрузка всего журнала моста («Загрузить всю историю») не должна менять протокол.
        let before = store.items.map { "\($0.athlete ?? -1) \($0.text)" }.sorted()
        link.send("@log 0"); for _ in 0..<200 { for c in link.out { cmd("P " + c) }; link.out.removeAll(); cmd("T 100"); pump() }
        let after = store.items.map { "\($0.athlete ?? -1) \($0.text)" }.sorted()
        if before != after { invBad += 1; if examples.count < 12 { examples.append("seed \(seed): после @log 0 записей \(before.count) → \(after.count)") } }
    }
    cmd("Q"); var truth: [(bib: Int, rt: Double, dnf: Bool, started: Bool, finished: Bool)] = []
    while true { let l = readLine(); if l.hasPrefix("E ") { break }
        let f = l.split(separator: " ").compactMap { Int($0) }; if f.count == 6 { truth.append((f[0], Double(f[2]) / 100, f[3] == 1, f[4] == 1, f[5] == 1)) } }
    lastTruth = truth.map { "\($0.bib) \(Int(($0.rt * 100).rounded())) \($0.started) \($0.finished)" }.sorted()
    lastProto = store.items.filter { $0.seconds != nil }.map { "\($0.athlete ?? -1) \(Int((($0.seconds ?? 0) * 100).rounded()))" }.sorted()
    lastFlags = store.items.filter { $0.bibCheck != nil }.map { "\($0.athlete ?? -1) \(Int((($0.seconds ?? 0) * 100).rounded()))" }.sorted()
    if c.fixedRt > 0 {   // у всех одинаковое время: сверяем только число записей и номера
        let recs = store.items.filter { $0.seconds != nil }; let fin = truth.filter { $0.started && $0.finished }
        var st = Stat(); st.riders = truth.count; st.inv = invBad; st.finished = fin.count
        st.ok = Set(recs.compactMap(\.athlete)).intersection(fin.map(\.bib)).count
        st.dups = max(0, recs.count - fin.count); st.missing = max(0, fin.count - recs.count); return st
    }
    try? w.close(); p.terminate()
    var st = Stat(); st.riders = truth.count; st.inv = invBad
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
        // Одинаковое время у нескольких: этому спортсмену — его запись, иначе любая запись этой группы, не занятая
        // другим спортсменом с тем же временем (раньше бралась первая — и чужая чистая запись соседа считалась ошибкой).
        let groupBibs = Set(truth.filter { $0.finished && abs($0.rt - x.rt) < 0.005 }.map(\.bib))
        let r = recs.first { $0.athlete == x.bib } ?? recs.first { !groupBibs.contains($0.athlete ?? -1) } ?? recs[0]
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
    ("последовательный старт", cfg { $0.variant = .turn }), ("датчик 3.3: «Res:» вместо «Fin:»", cfg { $0.resFmt = 1; $0.stall = 50 }),
    ("у всех одинаковое время 45,00", cfg { $0.fixedRt = 4500 }), ("короткие заезды 3–6 с", cfg { $0.rtMin = 3; $0.rtMax = 6 }),
    ("очень длинные 5–9 мин, трасса пульта переполняется", cfg { $0.rtMin = 300; $0.rtMax = 540; $0.interval = 3 }),
    ("повторная загрузка всего журнала", cfg { $0.reloadLog = true; $0.stall = 50 }), ("перезапуск приложения при входе", cfg { $0.restartOnAuth = true; $0.stall = 30 }),
    ("номера 501–540", cfg { $0.bibBase = 500 }), ("часы телефона прыгают на 2 с", cfg { $0.clockJump = 2 }),
    ("часы телефона прыгают на час", cfg { $0.clockJump = 3600 }), ("часы прыгают на 2 с + Wi-Fi", cfg { $0.clockJump = 2; $0.stall = 40 }), ("поток байтов: куски, без обрывов строк", cfg { $0.bytes = 0.0001 }),
    ("[до правки] поток байтов: обрыв строки паузой 5 %", cfg { $0.bytes = 0.05 }), ("поток байтов: паузы > 3 с (после правки)", cfg { $0.bytes = 0.0003; $0.jitter = 8 }), ("[до правки] поток байтов + рывки Wi-Fi", cfg { $0.bytes = 0.02; $0.jitter = 8 }), ("рывки Wi-Fi телефона", cfg { $0.jitter = 8 }),
    ("мост без отметок @ts + рывки Wi-Fi", cfg { $0.jitter = 8; $0.noStamps = true }), ("строка старта дважды", cfg { $0.dupStart = true }),
    ("частые старты + радио", cfg { $0.interval = 3; $0.radio = 40 }), ("долгие пропадания Wi-Fi + сходы", cfg { $0.stall = 20; $0.dnf = 5 }),
    ("пульт перезагружается + радио", cfg { $0.pultReboot = 200; $0.radio = 50 }), ("последовательный + сходы + рывки", cfg { $0.variant = .turn; $0.dnf = 5; $0.jitter = 10 }), ("последовательный + радио + Wi-Fi", cfg { $0.variant = .turn; $0.radio = 50; $0.stall = 50 }),
    ("телефон: без помех", cfg { $0.noPult = true }), ("телефон: Wi-Fi", cfg { $0.noPult = true; $0.stall = 40 }),
    ("телефон: рывки без @ts", cfg { $0.noPult = true; $0.jitter = 8; $0.noStamps = true }), ("телефон: сходы", cfg { $0.noPult = true; $0.dnf = 5 }),
    ("телефон: частые старты", cfg { $0.noPult = true; $0.interval = 4 }), ("телефон: последовательный", cfg { $0.noPult = true; $0.variant = .turn }),
    ("телефон: перезапуск приложения", cfg { $0.noPult = true; $0.appRestart = 90 }), ("телефон: мост перезагружается", cfg { $0.noPult = true; $0.reboot = 200 }),
    ("телефон: обгоны 20–150 с", cfg { $0.noPult = true; $0.rtMin = 20; $0.rtMax = 150 }), ("телефон: сдвиг часов", cfg { $0.noPult = true; $0.clockJump = 2 }),
    ("телефон: поток байтов", cfg { $0.noPult = true; $0.bytes = 0.0003; $0.jitter = 8 }),
    // 08.12 вечер: пульта нет — старты с телефона во всех сочетаниях
    ("тел2: номера 951–990", cfg { $0.noPult = true; $0.bibBase = 950; $0.stall = 30 }),
    ("тел2: мост и приложение перезапускаются", cfg { $0.noPult = true; $0.reboot = 180; $0.appRestart = 70 }),
    ("тел2: последовательный, рывки без @ts", cfg { $0.noPult = true; $0.variant = .turn; $0.jitter = 10; $0.noStamps = true }),
    ("тел2: последовательный, сходы, Wi-Fi", cfg { $0.noPult = true; $0.variant = .turn; $0.dnf = 6; $0.stall = 50 }),
    ("тел2: обгоны, рывки, поток байтов", cfg { $0.noPult = true; $0.rtMin = 15; $0.rtMax = 140; $0.jitter = 9; $0.bytes = 0.0003 }),
    ("тел2: старты каждые 3 с, Wi-Fi", cfg { $0.noPult = true; $0.interval = 3; $0.stall = 40 }),
    ("тел2: полгода вперёд и перезапуск", cfg { $0.noPult = true; $0.shift = 15_552_000; $0.appRestart = 60 }),
    ("тел2: долгие обрывы Wi-Fi", cfg { $0.noPult = true; $0.stall = 85; $0.restartOnAuth = true }),
    ("тел2: всё сразу без пульта", cfg { $0.noPult = true; $0.stall = 50; $0.reboot = 250; $0.dnf = 5; $0.jitter = 8; $0.appRestart = 120; $0.dupStart = true; $0.reloadLog = true })]
let only = args.count > 3 ? args[3] : ""
func report(_ name: String, _ tot: Stat) -> Bool {
    let bad = tot.silentWrong + tot.missing + tot.dups + tot.noStartLine + tot.inv
    print(String(format: "%@ %-28@ финишей %4d  верно %4d (с пометкой %d)  чужой без пометки %d  чужой с пометкой %d  нет результата %d  без номера %d  дубли %d  ушли без «Start» %d  инварианты %d",
                 bad == 0 ? "ok" : "!!", name as NSString, tot.finished, tot.ok + tot.flaggedOk, tot.flaggedOk, tot.silentWrong, tot.flaggedWrong, tot.missing, tot.noBib, tot.dups, tot.noStartLine, tot.inv))
    return bad == 0
}
func add(_ tot: inout Stat, _ st: Stat) {
    tot.riders += st.riders; tot.finished += st.finished; tot.ok += st.ok; tot.silentWrong += st.silentWrong; tot.flaggedWrong += st.flaggedWrong
    tot.flaggedOk += st.flaggedOk; tot.missing += st.missing; tot.dups += st.dups; tot.noStartLine += st.noStartLine; tot.noBib += st.noBib; tot.inv += st.inv
}
// Рой: в каждой конфигурации — случайная смесь помех со случайной силой (swarm testing): сочетания, которых нет в списке.
struct Rng { var s: UInt64
    mutating func next() -> UInt64 { s = s &* 6364136223846793005 &+ 1442695040888963407; return s >> 11 }
    mutating func p(_ x: Double) -> Bool { Double(next() % 10000) / 10000 < x }
    mutating func i(_ a: Int, _ b: Int) -> Int { a + Int(next() % UInt64(b - a + 1)) } }
func swarm(_ k: Int, phone: Bool) -> (String, Cfg) {
    var r = Rng(s: UInt64(k + 1) &* 0x9E3779B97F4A7C15 &+ (phone ? 7777 : 0)); _ = r.next()
    var c = Cfg(); var parts: [String] = []; c.noPult = phone
    if r.p(0.4) { c.stall = r.i(20, 80); parts.append("Wi-Fi/\(c.stall)") }
    if !phone, r.p(0.4) { c.radio = r.i(25, 80); parts.append("радио/\(c.radio)") }
    if r.p(0.3) { c.reboot = r.i(150, 400); parts.append("мост/\(c.reboot)") }
    if r.p(0.35) { c.dnf = r.i(4, 9); parts.append("сходы") }
    if !phone, r.p(0.3) { c.pultReboot = r.i(150, 400); parts.append("пульт/\(c.pultReboot)") }
    if r.p(0.4) { c.interval = r.i(3, 12); parts.append("инт \(c.interval)") }
    if r.p(0.25) { c.variant = .turn; parts.append("последоват.") }
    if r.p(0.3) { c.appRestart = r.i(60, 200); parts.append("перезапуск") }
    if !phone, r.p(0.25) { c.dup = true; parts.append("события×2") }
    if r.p(0.2) { c.dupStart = true; parts.append("Start×2") }
    if r.p(0.35) { c.jitter = r.i(6, 15); parts.append("рывки") }
    if c.jitter > 0, r.p(0.3) { c.noStamps = true; parts.append("без @ts") }
    if r.p(0.2) { c.bytes = 0.0003; parts.append("байты") }
    if r.p(0.3) { c.rtMin = r.i(5, 40); c.rtMax = c.rtMin + r.i(10, 120); parts.append("заезд \(c.rtMin)–\(c.rtMax)") }
    if r.p(0.15) { c.bibBase = 500; parts.append("501+") }
    if r.p(0.15) { c.resFmt = 1; parts.append("Res:") }
    if r.p(0.15) { c.reloadLog = true; parts.append("@log 0") }
    if c.stall > 0, r.p(0.25) { c.restartOnAuth = true; parts.append("перезапуск при входе") }
    if r.p(0.15) { c.shift = 15_552_000; parts.append("полгода") }
    return ((phone ? "рой Т" : "рой П") + String(format: "%02d", k) + ": " + (parts.isEmpty ? "без помех" : parts.joined(separator: ", ")), c)
}
if only.hasPrefix("рой") {
    let phone = only.contains("Т"); let from = args.count > 4 ? Int(args[4])! : 0; let cnt = args.count > 5 ? Int(args[5])! : 20
    for k in from..<(from + cnt) { let (name, c) = swarm(k, phone: phone); var tot = Stat()
        for i in 0..<N { add(&tot, scenario(seed: 50000 + k * 211 + i * 13 + (phone ? 7 : 0), c, minutes: mins)) }
        _ = report(name, tot) }
} else if only == "метаморф2" {
    // Метаморф-2: (а) мост без отметок «@ts» вместо моста с ними — меняться могут только записи с пометкой
    // «Проверить»: каждая запись без пометки должна быть и в протоколе с отметками; (б) сдвиг даты на полгода —
    // протокол тот же; (в) номера +500 — протокол тот же со сдвигом номеров.
    var runs = 0
    let bases: [(String, Cfg)] = [("телефон", cfg { $0.noPult = true; $0.jitter = 8 }), ("телефон + Wi-Fi", cfg { $0.noPult = true; $0.jitter = 8; $0.stall = 40 }),
                                  ("последовательный", cfg { $0.noPult = true; $0.variant = .turn; $0.jitter = 8 })]
    for (bn, bc) in bases {
        var pc = bc; pc.noStamps = true; var ok = 0, bad = 0, div = 0
        for i in 0..<N { let seed = 80000 + i * 37
            _ = scenario(seed: seed, bc, minutes: mins); let p0 = Set(lastProto), t0 = lastTruth
            _ = scenario(seed: seed, pc, minutes: mins)
            if lastTruth != t0 { div += 1; continue }
            let clean = Set(lastProto).subtracting(lastFlags)
            let extra = clean.subtracting(p0)
            if extra.isEmpty { ok += 1 } else { bad += 1; if examples.count < 12 { examples.append("метаморф2 \(bn) без @ts, seed \(seed): без пометки и не как с @ts: \(extra.sorted().prefix(4))") } } }
        runs += 1
        print(String(format: "%@ метаморф2 %-36@ совпало %d  расхождение без пометки %d  мир разошёлся %d", bad == 0 ? "ok" : "!!", "\(bn): без @ts" as NSString, ok, bad, div))
    }
    for (name, f, map) in [("телефон: полгода вперёд", { (c: inout Cfg) in c.shift = 15_552_000 }, { (s: String) in s }),
                           ("телефон: номера +500", { (c: inout Cfg) in c.bibBase = 500 }, { (s: String) -> String in
                               let p = s.split(separator: " "); guard let b = Int(p[0]) else { return s }; return "\(b > 0 ? b - 500 : b) \(p[1])" })] {
        let bc = cfg { $0.noPult = true; $0.stall = 30 }
        var pc = bc; f(&pc); var ok = 0, bad = 0
        for i in 0..<N { let seed = 81000 + i * 41
            _ = scenario(seed: seed, bc, minutes: mins); let p0 = lastProto
            _ = scenario(seed: seed, pc, minutes: mins)
            if lastProto.map(map).sorted() == p0 { ok += 1 } else { bad += 1; if examples.count < 12 { examples.append("метаморф2 \(name), seed \(seed): протокол другой") } } }
        runs += 1
        print(String(format: "%@ метаморф2 %-36@ совпало %d  протокол другой %d", bad == 0 ? "ok" : "!!", name as NSString, ok, bad))
    }
    print("метаморф2 пар: \(runs)")
} else if only == "метаморф" {
    // Метаморфная проверка: помеха только на стороне телефона (мир тот же) не должна менять протокол — те же номера
    // с тем же временем. Если мир всё же разошёлся (истина другая) — сравнение не делается, это не нарушение.
    let bases: [(String, Cfg)] = [("пульт", Cfg()), ("пульт + Wi-Fi", cfg { $0.stall = 40 }), ("телефон", cfg { $0.noPult = true }),
                                  ("телефон + Wi-Fi", cfg { $0.noPult = true; $0.stall = 40 }), ("последовательный", cfg { $0.variant = .turn })]
    let perts: [(String, (inout Cfg) -> Void)] = [("перезапуск приложения", { $0.appRestart = 60 }), ("события пульта ×2", { $0.dup = true }),
                                                  ("строка старта ×2", { $0.dupStart = true }), ("поток кусками", { $0.bytes = 0.0001 }), ("@log 0 в конце", { $0.reloadLog = true })]
    var runs = 0
    for (bn, bc) in bases { for (k, (pn, pf)) in perts.enumerated() where (bn.hasPrefix("пульт") || bn.hasPrefix("послед")) || k != 1 {
        var pc = bc; pf(&pc); var same = 0, diverged = 0, diff = 0, flagDiff = 0
        for i in 0..<N { let seed = 70000 + i * 31
            _ = scenario(seed: seed, bc, minutes: mins); let p0 = lastProto, t0 = lastTruth, f0 = lastFlags
            _ = scenario(seed: seed, pc, minutes: mins)
            if lastTruth != t0 { diverged += 1; continue }
            if lastProto != p0 { diff += 1; if examples.count < 12 { examples.append("метаморф \(bn) + \(pn), seed \(seed): было \(Set(p0).subtracting(lastProto).sorted().prefix(4)), стало \(Set(lastProto).subtracting(p0).sorted().prefix(4))") } }
            else { same += 1 }
            if lastFlags != f0 { flagDiff += 1 } }
        runs += 1
        print(String(format: "%@ метаморф %-40@ совпало %d  протокол изменился %d  мир разошёлся %d  пометки «Проверить» сменились %d", diff == 0 ? "ok" : "!!", "\(bn) + \(pn)" as NSString, same, diff, diverged, flagDiff))
    } }
    print("метаморфных пар: \(runs)")
} else {
for (k, (name, c)) in scen.enumerated() where only.isEmpty || name.contains(only) {
    var tot = Stat()
    for i in 0..<N { add(&tot, scenario(seed: 1000 + i * 17 + k * 101, c, minutes: mins)) }
    _ = report(name, tot)
}
}
for e in examples { print("  " + e) }
