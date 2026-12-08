import CryptoKit
import Foundation
import SwiftUI

// MARK: - Подпись запросов к Яндекс Object Storage (совместимо с Amazon S3, AWS Signature V4)

enum S3Signer {
    static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    static func hmac(_ key: Data, _ text: String) -> Data {
        Data(HMAC<SHA256>.authenticationCode(for: Data(text.utf8), using: SymmetricKey(data: key)))
    }

    /// Ключ подписи: HMAC по дате, региону, сервису и «aws4_request».
    static func signingKey(secret: String, date: String, region: String, service: String) -> Data {
        let kDate = hmac(Data(("AWS4" + secret).utf8), date)
        let kRegion = hmac(kDate, region)
        let kService = hmac(kRegion, service)
        return hmac(kService, "aws4_request")
    }

    /// Кодирование пути: всё, кроме A–Z a–z 0–9 - _ . ~ и «/», — в %XX.
    static func encodePath(_ path: String) -> String {
        let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.~/")
        return path.addingPercentEncoding(withAllowedCharacters: allowed) ?? path
    }

    /// Запрос PUT объекта с подписью. `headers` — дополнительные подписываемые заголовки (x-amz-…).
    static func putRequest(host: String, region: String, bucket: String, key: String, body: Data,
                           contentType: String, accessKey: String, secret: String, now: Date = Date()) -> URLRequest {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "UTC")
        f.dateFormat = "yyyyMMdd'T'HHmmss'Z'"
        let amzDate = f.string(from: now)
        let day = String(amzDate.prefix(8))
        let payloadHash = sha256Hex(body)
        let path = encodePath("/\(bucket)/\(key)")
        let signed: [(String, String)] = [("host", host), ("x-amz-acl", "public-read"),
                                          ("x-amz-content-sha256", payloadHash), ("x-amz-date", amzDate)]
        let canonicalHeaders = signed.map { "\($0.0):\($0.1)\n" }.joined()
        let signedHeaders = signed.map(\.0).joined(separator: ";")
        let canonical = ["PUT", path, "", canonicalHeaders, signedHeaders, payloadHash].joined(separator: "\n")
        let scope = "\(day)/\(region)/s3/aws4_request"
        let toSign = ["AWS4-HMAC-SHA256", amzDate, scope, sha256Hex(Data(canonical.utf8))].joined(separator: "\n")
        let signature = hmac(signingKey(secret: secret, date: day, region: region, service: "s3"), toSign)
            .map { String(format: "%02x", $0) }.joined()

        var r = URLRequest(url: URL(string: "https://\(host)\(path)")!)
        r.httpMethod = "PUT"
        r.httpBody = body
        r.timeoutInterval = 15
        r.setValue(contentType, forHTTPHeaderField: "Content-Type")
        r.setValue("no-cache, max-age=0", forHTTPHeaderField: "Cache-Control")
        r.setValue("public-read", forHTTPHeaderField: "x-amz-acl")
        r.setValue(payloadHash, forHTTPHeaderField: "x-amz-content-sha256")
        r.setValue(amzDate, forHTTPHeaderField: "x-amz-date")
        r.setValue("AWS4-HMAC-SHA256 Credential=\(accessKey)/\(scope), SignedHeaders=\(signedHeaders), Signature=\(signature)",
                   forHTTPHeaderField: "Authorization")
        return r
    }
}

// MARK: - Текст для Telegram

enum TelegramText {
    static func esc(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;").replacingOccurrences(of: ">", with: "&gt;")
    }

    /// Таблица моноширинным текстом: столбцы выровнены, длинные имена обрезаны.
    static func table(_ t: LiveSnapshot.Table, maxRows: Int) -> String {
        let rows = Array(t.rows.prefix(maxRows))
        let all = [t.columns] + rows
        let count = all.map(\.count).max() ?? 0
        var widths = (0..<count).map { i in all.map { i < $0.count ? $0[i].count : 0 }.max() ?? 0 }
        widths = widths.map { min($0, 18) }
        func line(_ r: [String]) -> String {
            (0..<count).map { i -> String in
                let c = i < r.count ? r[i] : ""
                let cut = c.count > widths[i] ? String(c.prefix(widths[i] - 1)) + "…" : c
                return cut.padding(toLength: widths[i], withPad: " ", startingAt: 0)
            }
            .joined(separator: " ").trimmingCharacters(in: .whitespaces)
        }
        var out = all.map(line).joined(separator: "\n")
        if t.rows.count > maxRows { out += "\n… ещё \(t.rows.count - maxRows)" }
        return out
    }

    /// Сообщение целиком (HTML Telegram, не длиннее 4096 знаков): заголовок, таблицы, время обновления.
    static func message(_ s: LiveSnapshot, link: String?) -> String {
        var parts = ["<b>\(esc(s.title))</b>", esc(s.subtitle)]
        for t in s.tables where !t.rows.isEmpty {
            // «Последние результаты» на тренировке — короче, остальное до 25 строк.
            let rows = t.title.hasPrefix("Последние") ? 8 : 25
            parts.append("\n<b>\(esc(t.title))</b>\n<pre>\(esc(table(t, maxRows: rows)))</pre>")
        }
        parts.append("\n<i>обновлено \(esc(s.updated))</i>")
        if let link { parts.append("Подробно: \(esc(link))") }
        var text = parts.joined(separator: "\n")
        // Не влезает — таблицы с конца отбрасываются, ссылка остаётся.
        var drop = s.tables.count
        while text.count > 4000, drop > 0 {
            drop -= 1
            var cut = s
            cut.tables = Array(s.tables.prefix(drop))
            text = message(cut, link: link)
        }
        return text
    }
}

// MARK: - Публикация в интернет: Яндекс Облако и Telegram

/// Пока приложение открыто, раз в несколько секунд отправляет снимок результатов, если он изменился:
/// страница в Яндекс Object Storage (родители открывают ссылку) и сообщение в Telegram-канале (бот правит одно сообщение).
@MainActor
final class CloudLive: ObservableObject {
    static let shared = CloudLive()

    /// Папка ещё не записана: у того, кто уже выкладывал (бакет указан), оставляем прежнюю «live» — ссылка у
    /// родителей не меняется; новая настройка получает случайную папку.
    private init() {
        let d = UserDefaults.standard
        if d.string(forKey: "cloud.folder") == nil {
            let configured = !(d.string(forKey: "cloud.bucket") ?? "").trimmingCharacters(in: .whitespaces).isEmpty
            d.set(configured ? "live" : Self.randomFolder(), forKey: "cloud.folder")
        }
    }

    // Яндекс Облако
    @AppStorage("cloud.on") var yandexOn = false { willSet { objectWillChange.send() } }
    @AppStorage("cloud.bucket") var bucket = "" { willSet { objectWillChange.send() } }
    @AppStorage("cloud.folder") var folder = "live" { willSet { objectWillChange.send() } }
    @Published private(set) var yandexStatus: String?
    @Published private(set) var yandexOK = false
    private var pagePutFor: String?          // для какой папки уже выложена страница
    private var lastYandex: Data?

    // Telegram
    @AppStorage("tg.on") var telegramOn = false { willSet { objectWillChange.send() } }
    @AppStorage("tg.chat") var chat = "" { willSet { objectWillChange.send() } }
    @AppStorage("tg.message") var messageID = 0
    @Published private(set) var telegramStatus: String?
    @Published private(set) var telegramOK = false
    struct FoundChat: Identifiable, Equatable { let id: String; let title: String }
    @Published private(set) var foundChats: [FoundChat] = []
    private var lastTelegram: String?
    private var lastTelegramAt = Date.distantPast

    static let host = "storage.yandexcloud.net"
    static let region = "ru-central1"
    static let keyAccount = "cloud.keyId"
    static let secretAccount = "cloud.secret"
    static let tokenAccount = "tg.token"

    private var timer: Timer?
    private var busy = false

    /// Можно ли этому телефону выкладывать протокол. Наблюдатель на мосту держит копию тренировки без номеров:
    /// раньше он заливал её родителям поверх протокола ведущего (аудит 08.12.2026). Задаёт приложение.
    var canPublish: () -> Bool = { true }
    @Published private(set) var blockedAsObserver = false

    /// Случайное имя папки: ссылку не угадать по имени бакета. Прежнее «live» угадывалось.
    nonisolated static func randomFolder() -> String {
        let a = Array("abcdefghjkmnpqrstuvwxyz23456789")
        return "live-" + String((0..<10).map { _ in a.randomElement()! })
    }
    /// Папку легко угадать: «live», пусто или слишком короткое имя.
    var folderGuessable: Bool { Self.isGuessable(folder) }
    nonisolated static func isGuessable(_ folder: String) -> Bool {
        let f = cleanFolder(folder)
        return f == "live" || f.count < 10
    }
    func makeFolderUnguessable() {
        folder = Self.randomFolder()
        pagePutFor = nil
        lastYandex = nil
    }

    var hasYandexKeys: Bool { Keychain.read(Self.keyAccount) != nil && Keychain.read(Self.secretAccount) != nil }
    var hasTelegramToken: Bool { Keychain.read(Self.tokenAccount) != nil }

    /// Папка в хранилище: только латиница, цифры, «-» и «_».
    nonisolated static func cleanFolder(_ s: String) -> String {
        let ok = s.lowercased().filter { ("a"..."z").contains($0) || ("0"..."9").contains($0) || $0 == "-" || $0 == "_" }
        return ok.isEmpty ? "live" : ok
    }

    var publicURL: String? {
        let b = bucket.trimmingCharacters(in: .whitespaces)
        guard !b.isEmpty else { return nil }
        return "https://\(Self.host)/\(b)/\(Self.cleanFolder(folder))/index.html"
    }

    func setKeys(id: String, secret: String) {
        let i = id.trimmingCharacters(in: .whitespacesAndNewlines), s = secret.trimmingCharacters(in: .whitespacesAndNewlines)
        if i.isEmpty || s.isEmpty { Keychain.delete(Self.keyAccount); Keychain.delete(Self.secretAccount) }
        else { Keychain.save(i, account: Self.keyAccount); Keychain.save(s, account: Self.secretAccount) }
        pagePutFor = nil
        lastYandex = nil
        objectWillChange.send()
    }

    func setToken(_ token: String) {
        let t = token.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.isEmpty { Keychain.delete(Self.tokenAccount) } else { Keychain.save(t, account: Self.tokenAccount) }
        lastTelegram = nil
        objectWillChange.send()
    }

    func start() {
        guard timer == nil else { return }
        timer = Timer.scheduledTimer(withTimeInterval: 3, repeats: true) { [weak self] _ in
            Task { @MainActor in await self?.tick() }
        }
    }

    /// Снимок без строки «обновлено»: по нему решаем, изменилось ли что-то.
    private static func content(_ s: LiveSnapshot) -> Data {
        var c = s
        c.updated = ""
        return (try? JSONEncoder().encode(c)) ?? Data()
    }

    private func tick() async {
        guard !busy, yandexOn || telegramOn else { return }
        blockedAsObserver = !canPublish()
        guard !blockedAsObserver, let snap = LiveServer.shared.snapshot?() else { return }
        busy = true
        defer { busy = false }
        if yandexOn, Self.content(snap) != lastYandex { await putYandex(snap) }
        // Telegram: правка сообщения не чаще раза в 5 секунд.
        if telegramOn, Date().timeIntervalSince(lastTelegramAt) >= 5 {
            let text = TelegramText.message(snap, link: yandexOn && yandexOK ? publicURL : nil)
            let key = TelegramText.message({ var c = snap; c.updated = ""; return c }(), link: nil)
            if key != lastTelegram { await sendTelegram(text, key: key) }
        }
    }

    // MARK: Яндекс

    func publishNow() async {
        guard canPublish() else { blockedAsObserver = true; return }
        lastYandex = nil
        pagePutFor = nil
        if let s = LiveServer.shared.snapshot?() { await putYandex(s) }
    }

    func put(_ key: String, _ body: Data, type: String) async throws {
        guard let id = Keychain.read(Self.keyAccount), let secret = Keychain.read(Self.secretAccount) else {
            throw CloudError.message("Нет ключа доступа")
        }
        let b = bucket.trimmingCharacters(in: .whitespaces)
        guard !b.isEmpty else { throw CloudError.message("Не указан бакет") }
        let r = S3Signer.putRequest(host: Self.host, region: Self.region, bucket: b, key: key, body: body,
                                    contentType: type, accessKey: id, secret: secret)
        let (data, resp) = try await URLSession.shared.data(for: r)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code) else {
            let text = String(data: data, encoding: .utf8) ?? ""
            let reason = text.range(of: "<Code>").flatMap { a in text.range(of: "</Code>").map { String(text[a.upperBound..<$0.lowerBound]) } }
            throw CloudError.message("Хранилище ответило \(code)" + (reason.map { " (\($0))" } ?? ""))
        }
    }

    private func putYandex(_ s: LiveSnapshot) async {
        let dir = Self.cleanFolder(folder)
        do {
            if pagePutFor != dir {
                let page = LivePage.page(refreshSeconds: 5, offline: "нет связи, пробуем снова…")
                try await put("\(dir)/index.html", Data(page.utf8), type: "text/html; charset=utf-8")
                pagePutFor = dir
            }
            try await put("\(dir)/data.json", (try? JSONEncoder().encode(s)) ?? Data(), type: "application/json; charset=utf-8")
            lastYandex = Self.content(s)
            yandexOK = true
            yandexStatus = "Обновлено \(Self.clock())"
        } catch {
            // Только переход «работало → перестало» и только не из-за пропавшего интернета.
            if yandexOK, let c = CrashReporting.code(of: error) { CrashReporting.note(.liveYandex, code: c) }
            yandexOK = false
            yandexStatus = Self.describe(error)
        }
    }

    // MARK: Telegram

    private func api(_ method: String, _ params: [String: Any]) async throws -> [String: Any] {
        guard let token = Keychain.read(Self.tokenAccount) else { throw CloudError.message("Нет токена бота") }
        var r = URLRequest(url: URL(string: "https://api.telegram.org/bot\(token)/\(method)")!)
        r.httpMethod = "POST"
        r.timeoutInterval = 15
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        r.httpBody = try JSONSerialization.data(withJSONObject: params)
        let (data, _) = try await URLSession.shared.data(for: r)
        guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw CloudError.message("Непонятный ответ Telegram")
        }
        if json["ok"] as? Bool == true { return json }
        throw CloudError.telegram(json["description"] as? String ?? "ошибка Telegram")
    }

    /// Новый пост в канале (следующая тренировка или соревнование) — дальше бот правит уже его.
    func newMessage() {
        messageID = 0
        lastTelegram = nil
        lastTelegramAt = .distantPast
    }

    private func sendTelegram(_ text: String, key: String) async {
        lastTelegramAt = Date()
        let chatID = chat.trimmingCharacters(in: .whitespaces)
        guard !chatID.isEmpty else { telegramOK = false; telegramStatus = "Не указан канал"; return }
        var params: [String: Any] = ["chat_id": chatID, "text": text, "parse_mode": "HTML", "disable_web_page_preview": true]
        do {
            if messageID != 0 {
                params["message_id"] = messageID
                do {
                    _ = try await api("editMessageText", params)
                } catch CloudError.telegram(let d) where d.contains("not modified") {
                    // То же самое — уже стоит.
                } catch CloudError.telegram(let d) where d.contains("not found") || d.contains("can't be edited") {
                    messageID = 0   // сообщение удалили — пишем новое
                }
            }
            if messageID == 0 {
                params["message_id"] = nil
                let r = try await api("sendMessage", params)
                if let m = (r["result"] as? [String: Any])?["message_id"] as? Int {
                    messageID = m
                    // Закрепить, чтобы родители сразу видели (нужно право «Закреплять сообщения»; нет — не страшно).
                    _ = try? await api("pinChatMessage", ["chat_id": chatID, "message_id": m, "disable_notification": true])
                }
            }
            lastTelegram = key
            telegramOK = true
            telegramStatus = "Обновлено \(Self.clock())"
        } catch {
            if telegramOK, let c = CrashReporting.code(of: error) { CrashReporting.note(.liveTelegram, code: c) }
            telegramOK = false
            telegramStatus = Self.describe(error)
        }
    }

    /// Найти каналы и группы, куда добавили бота (из последних событий бота).
    func discoverChats() async {
        do {
            let r = try await api("getUpdates", ["allowed_updates": ["my_chat_member", "channel_post", "message"]])
            var out: [(String, String)] = []
            for u in (r["result"] as? [[String: Any]]) ?? [] {
                for k in ["my_chat_member", "channel_post", "message"] {
                    guard let obj = u[k] as? [String: Any], let c = obj["chat"] as? [String: Any], let id = c["id"] else { continue }
                    let idText = "\(id)"
                    let title = (c["title"] as? String) ?? (c["username"] as? String).map { "@" + $0 } ?? idText
                    if !out.contains(where: { $0.0 == idText }) { out.append((idText, title)) }
                }
            }
            foundChats = out.map { FoundChat(id: $0.0, title: $0.1) }
            telegramStatus = out.isEmpty
                ? "Каналов не найдено. Добавьте бота администратором канала и опубликуйте там любой пост, затем повторите."
                : "Найдено: \(out.count)"
        } catch {
            telegramStatus = Self.describe(error)
        }
    }

    func testTelegram() async {
        guard canPublish() else { blockedAsObserver = true; return }
        lastTelegram = nil
        lastTelegramAt = .distantPast
        guard let s = LiveServer.shared.snapshot?() else { return }
        await sendTelegram(TelegramText.message(s, link: yandexOn && yandexOK ? publicURL : nil), key: "")
    }

    // MARK: Общее

    /// Можно ли публиковать в хранилище (есть ключи и бакет).
    var canPublishArchive: Bool { hasYandexKeys && !bucket.trimmingCharacters(in: .whitespaces).isEmpty }

    /// Постоянная страница законченной тренировки: `<папка>/t/<slug>/index.html` и рядом protocol.pdf.
    /// Возвращает ссылку или текст ошибки.
    func publishArchive(slug: String, html: String, pdf: Data?) async -> (link: String?, error: String?) {
        let dir = "\(Self.cleanFolder(folder))/t/\(slug)"
        do {
            if let pdf { try await put("\(dir)/protocol.pdf", pdf, type: "application/pdf") }
            try await put("\(dir)/index.html", Data(html.utf8), type: "text/html; charset=utf-8")
            let b = bucket.trimmingCharacters(in: .whitespaces)
            return ("https://\(Self.host)/\(b)/\(dir)/index.html", nil)
        } catch {
            return (nil, Self.describe(error))
        }
    }

    enum CloudError: Error { case message(String), telegram(String) }

    private static func describe(_ e: Error) -> String {
        switch e {
        case CloudError.message(let m): return m
        case CloudError.telegram(let d): return "Telegram: \(d)"
        default:
            let ns = e as NSError
            if ns.domain == NSURLErrorDomain {
                return ns.code == NSURLErrorTimedOut ? "Нет ответа (медленный интернет?) — повторим" : "Нет интернета — повторим"
            }
            return e.localizedDescription
        }
    }

    private static func clock() -> String {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f.string(from: Date())
    }
}

// MARK: - Настройки и ссылки (на экране «Страница для родителей»)

struct CloudLiveSections: View {
    @ObservedObject var cloud = CloudLive.shared
    @State private var keyID = ""
    @State private var secret = ""
    @State private var token = ""
    @State private var share: ShareItem?
    @State private var showYandexHelp = false
    @State private var showTelegramHelp = false

    var body: some View {
        Group {
            yandexSection
            telegramSection
        }
        .sheet(item: $share) { ShareSheet(items: $0.items) }
    }

    private var yandexSection: some View {
        Section {
            Toggle("Публиковать страницу", isOn: $cloud.yandexOn)
                .disabled(!cloud.hasYandexKeys || cloud.bucket.isEmpty)
            if let url = cloud.publicURL, cloud.hasYandexKeys {
                if let img = QRCode.image(url) {
                    Image(uiImage: img).interpolation(.none).resizable().scaledToFit().frame(width: 180, height: 180)
                        .padding(8).background(Color.white).clipShape(RoundedRectangle(cornerRadius: 10))
                        .frame(maxWidth: .infinity)
                }
                Text(url).font(.footnote.monospaced()).textSelection(.enabled)
                HStack {
                    Button { UIPasteboard.general.string = url } label: { Label("Копировать", systemImage: "doc.on.doc") }
                    if let u = URL(string: url) {
                        Button { share = ShareItem(items: [u]) } label: { Label("Отправить", systemImage: "square.and.arrow.up") }
                    }
                    Spacer()
                    Button { Task { await cloud.publishNow() } } label: { Label("Сейчас", systemImage: "arrow.clockwise") }
                }
                .buttonStyle(.bordered)
            }
            if let s = cloud.yandexStatus {
                Label(s, systemImage: cloud.yandexOK ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                    .font(.caption).foregroundStyle(cloud.yandexOK ? Theme.best : Theme.worst)
            }
            if cloud.blockedAsObserver {
                Label("Этот телефон — наблюдатель на мосту: протокол выкладывает ведущий телефон", systemImage: "person.2.fill")
                    .font(.caption).foregroundStyle(Theme.secondary)
            }
            if cloud.folderGuessable {
                VStack(alignment: .leading, spacing: 6) {
                    Label("Ссылку легко угадать: страница открыта всем, кто знает имя бакета", systemImage: "eye.trianglebadge.exclamationmark")
                        .font(.caption).foregroundStyle(Theme.wait)
                    Button("Сделать ссылку неугадываемой") { cloud.makeFolderUnguessable() }
                        .font(.caption)
                    Text("Ссылка изменится — отправьте родителям новую.").font(.caption2).foregroundStyle(Theme.secondary)
                }
            }
            DisclosureGroup("Настройка хранилища") {
                TextField("Бакет (имя хранилища)", text: $cloud.bucket)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                TextField("Папка (латиница, цифры, «-»)", text: $cloud.folder)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                if cloud.hasYandexKeys {
                    HStack {
                        Label("Ключ доступа сохранён", systemImage: "key.fill").foregroundStyle(Theme.best)
                        Spacer()
                        Button("Удалить", role: .destructive) { cloud.setKeys(id: "", secret: ""); cloud.yandexOn = false }
                    }
                } else {
                    TextField("Идентификатор ключа", text: $keyID)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                    SecureField("Секретный ключ", text: $secret)
                    Button("Сохранить ключ") { cloud.setKeys(id: keyID, secret: secret); keyID = ""; secret = "" }
                        .disabled(keyID.isEmpty || secret.isEmpty)
                }
                Button("Как настроить") { showYandexHelp = true }
            }
        } header: {
            Text("Страница в интернете · Яндекс Облако")
        } footer: {
            Text("Для любого числа родителей: ссылка или QR-код, страница обновляется сама каждые 5 секунд. Телефон отправляет результаты, пока «СплитТайм SBL» открыт, — нужен мобильный интернет. Ссылка постоянная: одна на все тренировки, можно один раз отправить в чат. Выкладывает только ведущий телефон: наблюдатель на мосту протокол родителям не отправляет. На странице помечено, что результаты предварительные.")
        }
        .alert("Яндекс Облако — один раз", isPresented: $showYandexHelp) {
            Button("Понятно", role: .cancel) {}
        } message: {
            Text("1. console.yandex.cloud → Object Storage → «Создать бакет». Имя — латиницей (например, skiliberty-live), доступ на чтение объектов — «Публичный».\n2. «Сервисные аккаунты» → создать, роль storage.editor.\n3. В аккаунте → «Создать новый ключ» → «Статический ключ доступа». Скопируйте идентификатор и секрет сюда.\n4. Включите «Публиковать страницу» и отправьте ссылку родителям.")
        }
    }

    private var telegramSection: some View {
        Section {
            Toggle("Публиковать в канал", isOn: $cloud.telegramOn)
                .disabled(!cloud.hasTelegramToken || cloud.chat.isEmpty)
            if let s = cloud.telegramStatus {
                Label(s, systemImage: cloud.telegramOK ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                    .font(.caption).foregroundStyle(cloud.telegramOK ? Theme.best : Theme.worst)
            }
            if cloud.hasTelegramToken, !cloud.chat.isEmpty {
                HStack {
                    Button { Task { await cloud.testTelegram() } } label: { Label("Отправить сейчас", systemImage: "paperplane") }
                    Spacer()
                    Button { cloud.newMessage() } label: { Label("Новый пост", systemImage: "plus.bubble") }
                }
                .buttonStyle(.bordered)
            }
            DisclosureGroup("Настройка бота") {
                if cloud.hasTelegramToken {
                    HStack {
                        Label("Токен бота сохранён", systemImage: "key.fill").foregroundStyle(Theme.best)
                        Spacer()
                        Button("Удалить", role: .destructive) { cloud.setToken(""); cloud.telegramOn = false }
                    }
                } else {
                    SecureField("Токен бота от @BotFather", text: $token)
                    Button("Сохранить токен") { cloud.setToken(token); token = "" }.disabled(token.isEmpty)
                }
                TextField("Канал: @имя или числовой id", text: $cloud.chat)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                if cloud.hasTelegramToken {
                    Button("Найти каналы бота") { Task { await cloud.discoverChats() } }
                    ForEach(cloud.foundChats) { c in
                        Button { cloud.chat = c.id } label: {
                            HStack { Text(c.title); Spacer(); if cloud.chat == c.id { Image(systemName: "checkmark") } }
                        }
                    }
                }
                Button("Как настроить") { showTelegramHelp = true }
            }
        } header: {
            Text("Telegram-канал")
        } footer: {
            Text("Бот публикует один пост с таблицей и правит его после каждого финиша (не чаще раза в 5 секунд) — родители подписываются на канал. «Новый пост» — для следующей тренировки или соревнования. В России Telegram сейчас замедляют: пост может обновляться с задержкой, страница в Яндекс Облаке надёжнее.")
        }
        .alert("Telegram — один раз", isPresented: $showTelegramHelp) {
            Button("Понятно", role: .cancel) {}
        } message: {
            Text("1. В Telegram откройте @BotFather → /newbot, придумайте имя. Скопируйте токен сюда.\n2. Создайте канал для родителей. «Администраторы» → добавьте бота, разрешите публиковать, редактировать и закреплять сообщения.\n3. Публичный канал — впишите @имя. Закрытый — опубликуйте в нём любой пост и нажмите «Найти каналы бота».\n4. Включите «Публиковать в канал».")
        }
    }
}
