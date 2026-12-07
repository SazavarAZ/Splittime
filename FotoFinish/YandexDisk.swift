import Foundation
import Security
import SwiftUI
import WebKit

/// Выгрузка тренировок на Яндекс Диск — только по кнопке.
/// Приложение обращается напрямую к REST API Яндекс Диска (cloud-api.yandex.net),
/// никакие другие сервисы не участвуют. Доступ — только к папке приложения
/// «Приложения/<название приложения на oauth.yandex.ru>».
@MainActor
final class YandexDisk: ObservableObject {
    /// ClientID приложения, зарегистрированного на oauth.yandex.ru.
    @Published var clientID: String {
        didSet { UserDefaults.standard.set(clientID.trimmingCharacters(in: .whitespaces), forKey: Self.clientKey) }
    }
    @Published private(set) var isSignedIn = false
    @Published private(set) var uploading = false
    /// Итог последней выгрузки — показывается пользователю.
    @Published var lastMessage: String?
    /// Публичная ссылка последнего опубликованного протокола.
    @Published private(set) var publicURL: URL?

    static let clientKey = "yadisk.clientID"
    static let redirect = "https://oauth.yandex.ru/verification_code"
    private static let keychainAccount = "yadisk.token"

    init() {
        clientID = UserDefaults.standard.string(forKey: Self.clientKey) ?? ""
        isSignedIn = Keychain.read(Self.keychainAccount) != nil
    }

    /// Адрес страницы входа Яндекса (ответ — токен в адресе страницы verification_code).
    var authorizeURL: URL? {
        let id = clientID.trimmingCharacters(in: .whitespaces)
        guard !id.isEmpty else { return nil }
        var c = URLComponents(string: "https://oauth.yandex.ru/authorize")!
        c.queryItems = [
            URLQueryItem(name: "response_type", value: "token"),
            URLQueryItem(name: "client_id", value: id),
            URLQueryItem(name: "redirect_uri", value: Self.redirect),
            URLQueryItem(name: "force_confirm", value: "yes"),
        ]
        return c.url
    }

    /// Достать токен из адреса, на который Яндекс вернул после входа (…#access_token=…&expires_in=…).
    nonisolated static func token(from url: URL) -> String? {
        guard let fragment = url.fragment ?? URLComponents(url: url, resolvingAgainstBaseURL: false)?.query else { return nil }
        for pair in fragment.split(separator: "&") {
            let kv = pair.split(separator: "=", maxSplits: 1).map(String.init)
            if kv.count == 2, kv[0] == "access_token", !kv[1].isEmpty { return kv[1].removingPercentEncoding ?? kv[1] }
        }
        return nil
    }

    func signIn(token: String) {
        let t = token.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        Keychain.save(t, account: Self.keychainAccount)
        isSignedIn = true
        lastMessage = "Вход в Яндекс Диск выполнен."
    }

    func signOut() {
        Keychain.delete(Self.keychainAccount)
        isSignedIn = false
        lastMessage = nil
    }

    // MARK: Выгрузка

    struct UploadFile {
        let name: String
        let data: Data
    }

    enum DiskError: LocalizedError {
        case notSignedIn, unauthorized, http(Int, String), badResponse
        var errorDescription: String? {
            switch self {
            case .notSignedIn: return "Сначала войдите в Яндекс Диск: «?» → «Настройки» → «Результаты и данные»."
            case .unauthorized: return "Яндекс не принял вход (истёк или отозван). Войдите заново: «?» → «Настройки» → «Результаты и данные»."
            case let .http(code, text): return "Яндекс Диск ответил ошибкой \(code). \(text)"
            case .badResponse: return "Непонятный ответ Яндекс Диска."
            }
        }
    }

    /// Отправить файлы в папку приложения, в подпапку `folder`. Существующие файлы перезаписываются.
    func upload(_ files: [UploadFile], folder: String) async {
        guard !uploading else { return }
        uploading = true
        defer { uploading = false }
        do {
            guard let token = Keychain.read(Self.keychainAccount) else { throw DiskError.notSignedIn }
            // Папку создаём, если получится; если папки приложения ещё нет и подпапка не создалась,
            // файлы кладутся прямо в папку приложения с названием тренировки в имени.
            let hasFolder = (try? await makeFolder("app:/\(folder)", token: token)) != nil
            for f in files {
                let path = hasFolder ? "app:/\(folder)/\(f.name)" : "app:/\(folder) — \(f.name)"
                try await put(f.data, path: path, token: token)
            }
            lastMessage = hasFolder
                ? "Отправлено на Яндекс Диск: \(files.count) файла в папку «\(folder)»."
                : "Отправлено на Яндекс Диск: \(files.count) файла в папку приложения."
        } catch DiskError.unauthorized {
            signOut()
            lastMessage = DiskError.unauthorized.errorDescription
        } catch {
            lastMessage = (error as? LocalizedError)?.errorDescription ?? "Не удалось отправить: \(error.localizedDescription). Проверьте интернет."
            Self.report(error)
        }
    }

    /// Отчёт о неудачной выгрузке: только код ответа. «Не вошли» и «нет интернета» — не неполадка.
    nonisolated private static func report(_ error: Error) {
        switch error {
        case DiskError.notSignedIn: return
        case DiskError.http(let status, _): CrashReporting.note(.diskUpload, code: "HTTP \(status)")
        case DiskError.badResponse: CrashReporting.note(.diskUpload, code: "bad response")
        default: if let c = CrashReporting.code(of: error) { CrashReporting.note(.diskUpload, code: c) }
        }
    }

    /// Загрузить файл в папку и опубликовать его: вернуть публичную ссылку (https://disk.yandex.ru/…).
    /// Файл перезаписывается, публикация сохраняется — ссылка у тренера и родителей остаётся прежней.
    @discardableResult
    func publish(_ file: UploadFile, folder: String) async -> URL? {
        guard !uploading else { return nil }
        uploading = true
        defer { uploading = false }
        do {
            guard let token = Keychain.read(Self.keychainAccount) else { throw DiskError.notSignedIn }
            let hasFolder = (try? await makeFolder("app:/\(folder)", token: token)) != nil
            let path = hasFolder ? "app:/\(folder)/\(file.name)" : "app:/\(folder) — \(file.name)"
            try await put(file.data, path: path, token: token)
            let pub = request(apiURL("/publish", [URLQueryItem(name: "path", value: path)]), method: "PUT", token: token)
            let (d1, r1) = try await URLSession.shared.data(for: pub)
            try check(r1, d1)
            let info = request(apiURL("", [URLQueryItem(name: "path", value: path),
                                          URLQueryItem(name: "fields", value: "public_url")]), method: "GET", token: token)
            let (d2, r2) = try await URLSession.shared.data(for: info)
            try check(r2, d2)
            guard let obj = try JSONSerialization.jsonObject(with: d2) as? [String: Any],
                  let s = obj["public_url"] as? String, let url = URL(string: s) else { throw DiskError.badResponse }
            publicURL = url
            lastMessage = "Ссылка на протокол: \(url.absoluteString)\nПри повторной публикации файл обновится, ссылка останется той же."
            return url
        } catch DiskError.unauthorized {
            signOut()
            lastMessage = DiskError.unauthorized.errorDescription
        } catch {
            lastMessage = (error as? LocalizedError)?.errorDescription ?? "Не удалось опубликовать: \(error.localizedDescription). Проверьте интернет."
            Self.report(error)
        }
        return nil
    }

    private func apiURL(_ path: String, _ items: [URLQueryItem]) -> URL {
        var c = URLComponents(string: "https://cloud-api.yandex.net/v1/disk/resources" + path)!
        c.queryItems = items
        return c.url!
    }

    private func request(_ url: URL, method: String, token: String) -> URLRequest {
        var r = URLRequest(url: url, timeoutInterval: 30)
        r.httpMethod = method
        r.setValue("OAuth \(token)", forHTTPHeaderField: "Authorization")
        r.setValue("application/json", forHTTPHeaderField: "Accept")
        return r
    }

    private func check(_ response: URLResponse, _ data: Data, allow: Set<Int> = []) throws {
        guard let http = response as? HTTPURLResponse else { throw DiskError.badResponse }
        if (200..<300).contains(http.statusCode) || allow.contains(http.statusCode) { return }
        if http.statusCode == 401 { throw DiskError.unauthorized }
        let text = (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["message"] as? String ?? ""
        throw DiskError.http(http.statusCode, text)
    }

    /// Создать папку; если уже есть (409) — не ошибка.
    private func makeFolder(_ path: String, token: String) async throws {
        let r = request(apiURL("", [URLQueryItem(name: "path", value: path)]), method: "PUT", token: token)
        let (data, resp) = try await URLSession.shared.data(for: r)
        try check(resp, data, allow: [409])
    }

    /// Загрузка в два шага: получить адрес для загрузки, затем PUT файла на него.
    private func put(_ body: Data, path: String, token: String) async throws {
        let r = request(apiURL("/upload", [URLQueryItem(name: "path", value: path),
                                           URLQueryItem(name: "overwrite", value: "true")]),
                        method: "GET", token: token)
        let (data, resp) = try await URLSession.shared.data(for: r)
        try check(resp, data)
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let href = obj["href"] as? String, let url = URL(string: href) else { throw DiskError.badResponse }
        var up = URLRequest(url: url, timeoutInterval: 120)
        up.httpMethod = (obj["method"] as? String) ?? "PUT"
        let (d2, r2) = try await URLSession.shared.upload(for: up, from: body)
        try check(r2, d2)
    }
}

// MARK: - Хранение токена в Связке ключей

enum Keychain {
    private static let service = "ru.fotofinish.yadisk"

    static func save(_ value: String, account: String) {
        delete(account)
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                kSecAttrService as String: service,
                                kSecAttrAccount as String: account,
                                kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                                kSecValueData as String: Data(value.utf8)]
        SecItemAdd(q as CFDictionary, nil)
    }

    static func read(_ account: String) -> String? {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                kSecAttrService as String: service,
                                kSecAttrAccount as String: account,
                                kSecReturnData as String: true,
                                kSecMatchLimit as String: kSecMatchLimitOne]
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let d = out as? Data else { return nil }
        return String(data: d, encoding: .utf8)
    }

    static func delete(_ account: String) {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                kSecAttrService as String: service,
                                kSecAttrAccount as String: account]
        SecItemDelete(q as CFDictionary)
    }
}

// MARK: - Экран входа (страница Яндекса внутри приложения)

struct YandexLoginView: UIViewRepresentable {
    let url: URL
    let onToken: (String) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onToken: onToken) }

    func makeUIView(context: Context) -> WKWebView {
        let v = WKWebView(frame: .zero, configuration: WKWebViewConfiguration())
        v.navigationDelegate = context.coordinator
        v.load(URLRequest(url: url))
        return v
    }

    func updateUIView(_ v: WKWebView, context: Context) {}

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate {
        let onToken: (String) -> Void
        private var done = false
        init(onToken: @escaping (String) -> Void) { self.onToken = onToken }

        private func look(_ url: URL?) {
            guard !done, let url, let t = YandexDisk.token(from: url) else { return }
            done = true
            onToken(t)
        }

        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            look(action.request.url)
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            look(webView.url)
        }
    }
}

// MARK: - Раздел настроек

struct YandexDiskSection: View {
    @EnvironmentObject var disk: YandexDisk
    @State private var showLogin = false
    @State private var manualToken = ""

    var body: some View {
        Section {
            if disk.isSignedIn {
                Label("Вход выполнен", systemImage: "checkmark.icloud")
                    .foregroundStyle(.green)
                Button("Выйти из Яндекс Диска", role: .destructive) { disk.signOut() }
            } else {
                TextField("ClientID приложения с oauth.yandex.ru", text: $disk.clientID)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .font(.footnote.monospaced())
                Button {
                    showLogin = true
                } label: {
                    Label("Войти в Яндекс Диск", systemImage: "person.badge.key")
                }
                .disabled(disk.authorizeURL == nil)
                DisclosureGroup("Вставить токен вручную") {
                    SecureField("OAuth-токен", text: $manualToken)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button("Сохранить токен") {
                        disk.signIn(token: manualToken)
                        manualToken = ""
                    }
                    .disabled(manualToken.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            if let m = disk.lastMessage {
                Text(m).font(.footnote).foregroundStyle(.secondary)
            }
        } header: {
            Text("Яндекс Диск")
        } footer: {
            Text("Тренировки отправляются только по кнопке в «Протоколе» или «Ещё» → «Статистика» — в папку «Приложения» на вашем Диске. Приложение видит только свою папку. Во время тренировки интернет не нужен.")
        }
        .sheet(isPresented: $showLogin) {
            NavigationStack {
                Group {
                    if let url = disk.authorizeURL {
                        YandexLoginView(url: url) { token in
                            disk.signIn(token: token)
                            showLogin = false
                        }
                    }
                }
                .navigationTitle("Вход в Яндекс")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Отмена") { showLogin = false } }
                }
            }
        }
    }
}
