import Foundation

// Кто может править протокол с другого телефона.
//
// Адрес тренировки с ключом просмотра мост раздаёт всем телефонам в своей сети, поэтому ключ просмотра
// права править не даёт. У каждого телефона свой ключ правок; стартовый телефон принимает правки только
// от тех, кому судья разрешил. Спрашивает один раз: дальше этот телефон правит без вопросов,
// пока разрешение не отозвано в «Общей сессии».

/// Ключ правок этого телефона: создаётся один раз и уходит вместе с каждой правкой.
enum EditorKey {
    static let storage = "editor.key"
    private static let alphabet = Array("abcdefghjkmnpqrstuvwxyz23456789")

    static func make() -> String { String((0..<20).map { _ in alphabet.randomElement()! }) }

    static func mine(defaults: UserDefaults = .standard) -> String {
        if let k = defaults.string(forKey: storage), EditorAccess.isValid(k) { return k }
        let k = make()
        defaults.set(k, forKey: storage)
        return k
    }
}

/// Решение стартового телефона: принять правку, ждать ответа судьи или отказать.
struct EditorAccess: Equatable {
    enum Decision: Equatable { case allowed, wait, denied }

    /// Телефон просит право править протокол.
    struct Request: Identifiable, Equatable {
        let key: String
        /// Как телефон подписался: «Финиш · iPad».
        let name: String
        let at: Date
        var id: String { key }
    }

    /// Кому разрешено: ключ правок → подпись телефона.
    private(set) var allowed: [String: String]
    /// Кому отказано и до какого времени: потом телефон может попросить снова.
    private(set) var denied: [String: Date] = [:]
    /// Запрос, который ждёт ответа судьи (по одному).
    private(set) var pending: Request?

    /// Отказ действует 10 минут.
    static let denyFor: TimeInterval = 600
    /// Запрос без ответа через 2 минуты уступает место запросу другого телефона.
    static let pendingFor: TimeInterval = 120

    init(allowed: [String: String] = [:]) {
        self.allowed = allowed.filter { Self.isValid($0.key) }
    }

    /// Ключ правок: 16–64 латинские буквы и цифры.
    static func isValid(_ key: String?) -> Bool {
        guard let key, (16...64).contains(key.count) else { return false }
        return key.unicodeScalars.allSatisfy {
            ("a"..."z").contains($0) || ("A"..."Z").contains($0) || ("0"..."9").contains($0)
        }
    }

    /// Подпись телефона приходит по сети: показываем только печатные знаки, не длиннее 40.
    static func cleanName(_ raw: String) -> String {
        let printable = raw.unicodeScalars.filter {
            !CharacterSet.controlCharacters.contains($0) && !CharacterSet.newlines.contains($0)
        }
        let t = String(String.UnicodeScalarView(printable)).trimmingCharacters(in: .whitespaces)
        return t.isEmpty ? "Телефон" : String(t.prefix(40))
    }

    /// Принимать ли правку с этим ключом. Незнакомый ключ становится запросом к судье.
    mutating func decide(key: String?, name: String, now: Date = Date()) -> Decision {
        guard let key, Self.isValid(key) else { return .denied }
        if allowed[key] != nil { return .allowed }
        if let until = denied[key] {
            if now < until { return .denied }
            denied[key] = nil
        }
        // Судья ещё отвечает другому телефону — этот подождёт своей очереди.
        if let p = pending, p.key != key, now.timeIntervalSince(p.at) < Self.pendingFor { return .wait }
        if pending?.key != key { pending = Request(key: key, name: Self.cleanName(name), at: now) }
        return .wait
    }

    /// Ответ судьи на текущий запрос.
    @discardableResult
    mutating func answer(allow: Bool, now: Date = Date()) -> Request? {
        guard let p = pending else { return nil }
        pending = nil
        denied = denied.filter { $0.value > now }
        if allow { allowed[p.key] = p.name } else { denied[p.key] = now.addingTimeInterval(Self.denyFor) }
        return p
    }

    /// Разрешить без запроса.
    mutating func allow(key: String, name: String) {
        guard Self.isValid(key) else { return }
        allowed[key] = Self.cleanName(name)
        denied[key] = nil
        if pending?.key == key { pending = nil }
    }

    /// Забрать разрешение у одного телефона.
    mutating func forget(key: String) { allowed[key] = nil }

    /// Отозвать все разрешения: каждому телефону придётся спросить снова.
    mutating func revokeAll() {
        allowed = [:]
        denied = [:]
        pending = nil
    }

    /// Подписи телефонов с правом правки — для экрана «Общая сессия».
    var names: [String] { allowed.values.sorted() }
}
