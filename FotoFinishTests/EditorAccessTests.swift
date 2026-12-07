import XCTest
@testable import FotoFinish

/// Кто может править протокол с другого телефона (EditorAccess): логика без сети.
final class EditorAccessTests: XCTestCase {
    private let a = "aaaaaaaaaaaaaaaa2345"
    private let b = "bbbbbbbbbbbbbbbb2345"
    private let t0 = Date(timeIntervalSince1970: 1_800_000_000)

    func testKeyFormat() {
        XCTAssertTrue(EditorAccess.isValid(a))
        XCTAssertFalse(EditorAccess.isValid(nil))
        XCTAssertFalse(EditorAccess.isValid("short"))
        XCTAssertFalse(EditorAccess.isValid(String(repeating: "a", count: 65)))
        XCTAssertFalse(EditorAccess.isValid("aaaaaaaaaaaaaaaa 345"))
        XCTAssertFalse(EditorAccess.isValid("ключключключключключ"))
        XCTAssertTrue(EditorAccess.isValid(EditorKey.make()))
        XCTAssertNotEqual(EditorKey.make(), EditorKey.make())
    }

    func testUnknownPhoneWaitsForJudge() {
        var acc = EditorAccess()
        XCTAssertEqual(acc.decide(key: a, name: "Финиш · iPad", now: t0), .wait)
        XCTAssertEqual(acc.pending?.name, "Финиш · iPad")
        // Повторный вопрос того же телефона запрос не меняет.
        XCTAssertEqual(acc.decide(key: a, name: "Другое имя", now: t0 + 5), .wait)
        XCTAssertEqual(acc.pending?.name, "Финиш · iPad")
        XCTAssertEqual(acc.pending?.at, t0)
        XCTAssertEqual(acc.answer(allow: true, now: t0 + 6)?.key, a)
        XCTAssertNil(acc.pending)
        XCTAssertEqual(acc.decide(key: a, name: "x", now: t0 + 7), .allowed)
        XCTAssertEqual(acc.names, ["Финиш · iPad"])
    }

    func testNoKeyIsDenied() {
        var acc = EditorAccess()
        XCTAssertEqual(acc.decide(key: nil, name: "Финиш", now: t0), .denied)
        XCTAssertEqual(acc.decide(key: "плохой ключ", name: "Финиш", now: t0), .denied)
        XCTAssertNil(acc.pending)   // телефон без ключа судью не беспокоит
        XCTAssertNil(acc.answer(allow: true, now: t0))
        XCTAssertTrue(acc.allowed.isEmpty)
    }

    func testDenialExpires() {
        var acc = EditorAccess()
        _ = acc.decide(key: a, name: "Финиш", now: t0)
        acc.answer(allow: false, now: t0 + 1)
        XCTAssertEqual(acc.decide(key: a, name: "Финиш", now: t0 + 60), .denied)
        XCTAssertNil(acc.pending)   // после отказа запрос не всплывает снова
        XCTAssertEqual(acc.decide(key: a, name: "Финиш", now: t0 + 2 + EditorAccess.denyFor), .wait)
        XCTAssertEqual(acc.pending?.key, a)
    }

    func testSecondPhoneWaitsItsTurn() {
        var acc = EditorAccess()
        _ = acc.decide(key: a, name: "Финиш · iPad", now: t0)
        XCTAssertEqual(acc.decide(key: b, name: "Чужой", now: t0 + 10), .wait)
        XCTAssertEqual(acc.pending?.key, a)   // судья ещё отвечает первому
        // Разрешение получает только тот, о ком спросили.
        acc.answer(allow: true, now: t0 + 11)
        XCTAssertEqual(acc.decide(key: b, name: "Чужой", now: t0 + 12), .wait)
        XCTAssertEqual(acc.pending?.key, b)
        XCTAssertEqual(acc.decide(key: a, name: "", now: t0 + 12), .allowed)
    }

    func testStaleRequestGivesWay() {
        var acc = EditorAccess()
        _ = acc.decide(key: a, name: "Первый", now: t0)
        XCTAssertEqual(acc.decide(key: b, name: "Второй", now: t0 + EditorAccess.pendingFor + 1), .wait)
        XCTAssertEqual(acc.pending?.name, "Второй")
        // Первый так и не получил ответа — прав у него нет.
        acc.answer(allow: true, now: t0 + EditorAccess.pendingFor + 2)
        XCTAssertEqual(acc.decide(key: a, name: "Первый", now: t0 + EditorAccess.pendingFor + 3), .wait)
        XCTAssertEqual(acc.decide(key: b, name: "Второй", now: t0 + EditorAccess.pendingFor + 3), .allowed)
    }

    func testRevokeAndRestore() {
        var acc = EditorAccess(allowed: [a: "Финиш · iPad", "плохой ключ": "x"])
        XCTAssertEqual(acc.allowed.count, 1)   // негодные ключи из настроек не берём
        XCTAssertEqual(acc.decide(key: a, name: "", now: t0), .allowed)
        acc.revokeAll()
        XCTAssertEqual(acc.decide(key: a, name: "Финиш · iPad", now: t0), .wait)
        acc.allow(key: a, name: "Финиш · iPad")
        XCTAssertNil(acc.pending)
        XCTAssertEqual(acc.decide(key: a, name: "", now: t0), .allowed)
        acc.forget(key: a)
        XCTAssertEqual(acc.decide(key: a, name: "", now: t0), .wait)
    }

    func testNameFromNetworkIsCleaned() {
        XCTAssertEqual(EditorAccess.cleanName("  Финиш · iPad \n"), "Финиш · iPad")
        XCTAssertEqual(EditorAccess.cleanName("a\u{0}b\r\nc\td"), "abcd")
        XCTAssertEqual(EditorAccess.cleanName(""), "Телефон")
        XCTAssertEqual(EditorAccess.cleanName(String(repeating: "я", count: 100)).count, 40)
    }

    func testMyKeyIsStable() {
        let suite = "EditorAccessTests"
        let d = UserDefaults(suiteName: suite)!
        d.removePersistentDomain(forName: suite)
        let k = EditorKey.mine(defaults: d)
        XCTAssertTrue(EditorAccess.isValid(k))
        XCTAssertEqual(EditorKey.mine(defaults: d), k)
        d.removePersistentDomain(forName: suite)
    }
}
