import Foundation
/// Телефон стенда: то, что делает BLEManager со строками моста (received / handleBridge), — в объёме, нужном обработчикам.
final class FakeLink {
    var onBridgeRecord: ((BridgeRecord) -> Bool)?
    var onBridgeLogged: ((Int, String?, Date) -> Void)?
    var raceInProgress: () -> Bool = { false }
    var onSensorLine: ((String) -> Void)?
    var pultCourse: (() -> [(bib: Int, seconds: Int)])?
    var onPultEvent: ((PultEvent) -> Void)?
    var isBridgeObserver = false
    var demoMode = false
    var canSendToSensor = true
    var lastSensorCommand: (text: String, date: Date)?
    var lineArrivedAt = Date()
    var lineStamped = false
    var lineUnsure = false
    var lineTrusted: Bool { lineDelay.lastTrusted }
    var chunkSensorLines = 0
    var prevSensorLineAt: Date?
    var pult = PultState()
    var lineDelay = BridgeLineDelay()
    var syncedSeq = 0
    var bridgeID: String?, bridgeBoot: Int?
    func identify() { if let id = bridgeID, let b = bridgeBoot { lineDelay.identified("\(id)#\(b)") } }   // как BLEManager
    var out: [String] = []          // команды телефона мосту
    var log: [String] = []
    var pultCourseAsked = false
    func send(_ s: String) { out.append(s); if !s.hasPrefix("@") { lastSensorCommand = (s, Date()) } }
    func pultCorrectFinish(was: Int, now: Int) {
        guard pult.online, !isBridgeObserver, was != now else { return }
        send("@pult W \(was) \(now)")
        pushPultCourse()
    }
    func pushPultCourse() {
        guard pult.online, let list = pultCourse?(), !list.isEmpty else { return }
        send(BLEManager.pultCourseCommand(list))
    }
    func received(_ line: String) {
        if let m = BridgeMessage.parse(line) {
            switch m {
            case .stamp(let ms): lineDelay.stamp(ms: ms, at: Date())
            case .logged(let seq, let text):
                let now = Date(); let late = text == nil ? 0 : lineDelay.lineArrived(at: now)
                onBridgeLogged?(seq, text, now.addingTimeInterval(-late))
                if seq == syncedSeq + 1 || syncedSeq == 0 { syncedSeq = seq } else if seq > syncedSeq + 1 { send("@log \(syncedSeq)") }
            case .record(var rec):
                rec.isNew = rec.seq > syncedSeq
                if rec.isNew { syncedSeq = rec.seq }
                _ = onBridgeRecord?(rec)
            case .pult(let payload):
                let e = PultEvent.parse(payload)
                let wasOnline = pult.online
                _ = pult.apply(e)
                if e == .resync || (!wasOnline && pult.online) { send("@pult R"); pultCourseAsked = true }
                onPultEvent?(e)
                if case .course = e, pultCourseAsked { pultCourseAsked = false; pushPultCourse() }
            case .logInfo(_, _, _, let id): bridgeID = id; identify()
            case .ok(let text) where BridgeDiag.boot(text) != nil: bridgeBoot = BridgeDiag.boot(text); identify()
            default: log.append(line)
            }
            return
        }
        let now = Date(); let d = lineDelay.lineArrived(at: now)
        lineArrivedAt = now.addingTimeInterval(-d)
        let gap = prevSensorLineAt.map { now.timeIntervalSince($0) } ?? .infinity; prevSensorLineAt = now
        lineUnsure = !lineDelay.lastTrusted && (chunkSensorLines >= 2 || gap < 0.05)   // как BLEManager
        onSensorLine?(line)
    }
}
