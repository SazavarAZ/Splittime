import Foundation
import SwiftUI
import UIKit

// Общая сессия для нескольких тренеров: ведущий телефон (тот, что у моста) публикует результаты,
// другие тренеры по коду или QR видят их у себя в приложении в реальном времени.
// Два пути: рядом — по сети моста/телефона (без интернета), издалека — через Яндекс Облако.

// MARK: - Правка с телефона на финише

/// Правка, которую телефон на финише отправляет стартовому телефону (POST /edit?k=…).
struct FinishEdit: Codable, Equatable {
    /// dnf: с `bib` — тот, кто на трассе, не доехал; с `id` — этот финиш заменить на DNF. dsq — дисквалификация.
    /// hello ничего не меняет: телефон спрашивает у стартового, можно ли ему править протокол.
    enum Action: String, Codable { case bib, ok, dnf, dsq, hello }
    var action: Action
    /// Результат (для «bib», «ok», «dsq», «dnf» по финишу) — тот же id, что в протоколе стартового телефона.
    var id: UUID?
    /// Новый номер («bib») или кто не доехал («dnf»).
    var bib: Int?
    /// Кто правил: «Финиш · iPad».
    var by: String
    /// Причина DSQ («Пропуск ворот 3»).
    var reason: String? = nil
    /// Ключ правок телефона (EditorKey). Ключ просмотра из адреса права править не даёт:
    /// стартовый телефон принимает правки только от телефонов, которым судья разрешил.
    var editor: String? = nil

    /// Что ответил стартовый телефон.
    enum Reply: Equatable {
        /// Правка применена (для «hello» — править можно).
        case applied
        /// Судья на стартовом телефоне ещё не ответил.
        case waiting
        /// Судья не разрешил правки с этого телефона.
        case denied
        /// Нет связи, результат не найден или запрос не понят.
        case failed
    }

    /// Адрес для правок рядом с адресом сессии: …/session.json?k=… → …/edit?k=…
    static func url(from session: URL) -> URL? {
        guard var c = URLComponents(url: session, resolvingAgainstBaseURL: false), c.scheme == "http" else { return nil }
        c.path = "/edit"
        return c.url
    }

    /// Отправить правку от этого телефона — с его ключом правок.
    static func deliver(_ e: FinishEdit, session: URL) async -> Reply {
        var e = e
        if e.editor == nil { e.editor = EditorKey.mine() }
        guard let u = url(from: session), let body = try? JSONEncoder().encode(e) else { return .failed }
        var r = URLRequest(url: u)
        r.httpMethod = "POST"
        r.httpBody = body
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        r.timeoutInterval = 4
        guard let (data, resp) = try? await URLSession.shared.data(for: r),
              let code = (resp as? HTTPURLResponse)?.statusCode else { return .failed }
        if code == 200 { return .applied }
        guard code == 403 else { return .failed }
        // 403 бывает трёх видов: судья ещё не ответил, судья отказал, не тот ключ просмотра (адрес устарел).
        let answer = String(data: data, encoding: .utf8) ?? ""
        if answer == "wait" { return .waiting }
        if answer == "denied" { return .denied }
        return .failed
    }

    /// Отправить правку; true — стартовый телефон её применил.
    static func send(_ e: FinishEdit, session: URL) async -> Bool {
        await deliver(e, session: session) == .applied
    }
}

// MARK: - Данные сессии

struct CoachSessionPayload: Codable, Equatable {
    var version = 1
    var title: String
    var coach: String
    var updated: Date
    var results: [RaceResult]
    var onCourse: [Starter]
    var conditions: TrainingConditions
    var competition: String?
    /// Список спортсменов ведущего телефона («Все спортсмены») и номера тех, кто отмечен на сегодня.
    /// Наблюдатели на том же мосту берут список отсюда — у всех одни и те же имена и номера.
    /// Прежние версии приложения этих полей не шлют и не читают.
    var roster: [Athlete]? = nil
    var today: [Int]? = nil
    /// Границы тренировок ведущего телефона для этих результатов (09.12.2026): «Сохранить к себе» переносит их,
    /// иначе утренняя и вечерняя тренировки на втором телефоне слились бы. Прежние версии поле не шлют.
    var trainings: [ResultsStore.TrainingSpan]? = nil

    /// Тренировки для «Сохранить к себе»: присланные ведущим; от прежней версии — по самим результатам,
    /// если они укладываются в 12 часов (одна тренировка), иначе — без границ (только по дням).
    var trainingsForImport: [ResultsStore.TrainingSpan] {
        if let trainings { return trainings }
        let dates = results.map(\.date)
        guard let lo = dates.min(), let hi = dates.max(), hi.timeIntervalSince(lo) < 12 * 3600 else { return [] }
        return [ResultsStore.TrainingSpan(start: lo, end: hi)]
    }

    /// Без отметки времени — чтобы понять, изменилось ли что-то.
    var content: Data {
        var c = self
        c.updated = .distantPast
        return (try? JSONEncoder().encode(c)) ?? Data()
    }

    static func encode(_ p: CoachSessionPayload) -> Data {
        let e = JSONEncoder()
        e.dateEncodingStrategy = .millisecondsSince1970
        return (try? e.encode(p)) ?? Data("{}".utf8)
    }

    static func decode(_ d: Data) -> CoachSessionPayload? {
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .millisecondsSince1970
        return try? dec.decode(CoachSessionPayload.self, from: d)
    }
}

// MARK: - Код сессии → адреса

enum CoachSessionCode {
    static let scheme = "fotofinish"
    static let cloudHost = "storage.yandexcloud.net"   // как CloudLive.host
    static let localPort = 8080                         // как LiveServer.port

    static func cloudURL(bucket: String, token: String) -> URL? {
        URL(string: "https://\(cloudHost)/\(bucket)/coach/\(token).json")
    }

    /// Что ввёл или отсканировал тренер → адреса, по которым читать сессию (сначала ближние).
    /// Понимает: ссылку fotofinish://coach?…, http(s)-адрес, «192.168.4.2» и короткий код «бакет/код».
    static func urls(from input: String) -> [URL] {
        let s = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !s.isEmpty else { return [] }
        if s.lowercased().hasPrefix(scheme + "://"), let c = URLComponents(string: s) {
            let items = c.queryItems ?? []
            let local = items.filter { $0.name == "l" }.compactMap { $0.value.flatMap(URL.init(string:)) }
            let cloud = items.filter { $0.name == "c" }.compactMap { $0.value.flatMap(URL.init(string:)) }
            return local + cloud
        }
        if s.lowercased().hasPrefix("http://") || s.lowercased().hasPrefix("https://") {
            guard var u = URL(string: s) else { return [] }
            if !u.path.hasSuffix(".json") { u.appendPathComponent("session.json") }
            return [u]
        }
        // IP-адрес, возможно с портом и ключом доступа: «192.168.4.2:8080/session.json?k=abcd2345»
        // или «192.168.4.2 abcd2345» (без ключа телефон судьи сессию не отдаст).
        let words = s.split(separator: " ", omittingEmptySubsequences: true).map(String.init)
        let addr = words.first ?? s
        let ipPart = String(addr.prefix { $0 != ":" && $0 != "/" && $0 != "?" })
        let octets = ipPart.split(separator: ".")
        if octets.count == 4, octets.allSatisfy({ Int($0).map { (0...255).contains($0) } ?? false }) {
            // «192.168.4.2:» (порт ещё не дописан) — порт по умолчанию, а не выход за границы массива.
            let afterColon = addr.dropFirst(ipPart.count).drop { $0 == ":" }
            let digits = String(afterColon.prefix { $0.isNumber })
            let port = digits.isEmpty ? String(localPort) : digits
            var key = words.count > 1 ? words[1] : nil
            if let r = addr.range(of: "k=") { key = String(addr[r.upperBound...].prefix { $0.isLetter || $0.isNumber }) }
            let q = key.map { "?k=\($0)" } ?? ""
            return URL(string: "http://\(ipPart):\(port)/session.json\(q)").map { [$0] } ?? []
        }
        // «бакет/код».
        let parts = s.split(separator: "/").map(String.init)
        if parts.count == 2, !parts[0].isEmpty, !parts[1].isEmpty {
            return cloudURL(bucket: parts[0], token: parts[1]).map { [$0] } ?? []
        }
        return []
    }

    static func link(local: [String], cloud: String?) -> String {
        var c = URLComponents()
        c.scheme = scheme
        c.host = "coach"
        c.queryItems = local.map { URLQueryItem(name: "l", value: $0) } + (cloud.map { [URLQueryItem(name: "c", value: $0)] } ?? [])
        return c.string ?? ""
    }

    static func newToken() -> String {
        let chars = Array("abcdefghjkmnpqrstuvwxyz23456789")
        return String((0..<8).map { _ in chars.randomElement()! })
    }
}

// MARK: - Ведущий телефон: публикует сессию

@MainActor
final class CoachSessionHost: ObservableObject {
    static let shared = CoachSessionHost()

    @AppStorage("coach.share") var sharing = false { willSet { objectWillChange.send() } }
    @AppStorage("coach.token") var token = ""
    @AppStorage("coach.name") var coachName = "" { willSet { objectWillChange.send() } }
    @Published private(set) var cloudStatus: String?
    @Published private(set) var cloudOK = false

    /// Данные сессии — собираются в FotoFinishApp (результаты, «На трассе», условия).
    var payload: (() -> CoachSessionPayload)?
    private var timer: Timer?
    private var lastCloud: Data?
    private var busy = false

    func ensureToken() { if token.isEmpty { token = CoachSessionCode.newToken() } }

    /// Новый код — прежние ссылки перестают показывать новые результаты.
    func resetToken() {
        token = CoachSessionCode.newToken()
        lastCloud = nil
        objectWillChange.send()
    }

    func json() -> Data {
        guard sharing, let p = payload?() else { return Data("{}".utf8) }
        return CoachSessionPayload.encode(p)
    }

    var cloudReady: Bool { CloudLive.shared.hasYandexKeys && !CloudLive.shared.bucket.trimmingCharacters(in: .whitespaces).isEmpty }

    var cloudURL: String? {
        guard cloudReady, !token.isEmpty else { return nil }
        return CoachSessionCode.cloudURL(bucket: CloudLive.shared.bucket.trimmingCharacters(in: .whitespaces), token: token)?.absoluteString
    }

    /// Короткий код для ввода руками: «бакет/код».
    var shortCode: String? {
        guard cloudReady, !token.isEmpty else { return nil }
        return CloudLive.shared.bucket.trimmingCharacters(in: .whitespaces) + "/" + token
    }

    var localURLs: [(title: String, url: String)] {
        LiveServer.shared.addresses().map { ($0.title, $0.url.replacingOccurrences(of: "/?k=", with: "/session.json?k=")) }
    }

    var link: String { CoachSessionCode.link(local: localURLs.map(\.url), cloud: cloudURL) }

    func start() {
        guard timer == nil else { return }
        timer = Timer.scheduledTimer(withTimeInterval: 3, repeats: true) { [weak self] _ in
            Task { @MainActor in await self?.tick() }
        }
    }

    /// Включить: код, локальный сервер (для тренеров рядом), публикация в облако.
    func enable(_ on: Bool) {
        sharing = on
        if on {
            ensureToken()
            LiveServer.shared.start()
            lastCloud = nil
        }
    }

    private func tick() async {
        // В облако — только с ведущего телефона, как страница для родителей: наблюдатель и «Я смотрю» держат
        // копию без номеров (аудит 08.12.2026).
        guard sharing, cloudReady, !busy, CloudLive.shared.canPublish(), let p = payload?() else { return }
        let content = p.content
        guard content != lastCloud else { return }
        busy = true
        defer { busy = false }
        do {
            try await CloudLive.shared.put("coach/\(token).json", CoachSessionPayload.encode(p), type: "application/json; charset=utf-8")
            lastCloud = content
            cloudOK = true
            let f = DateFormatter()
            f.dateFormat = "HH:mm:ss"
            cloudStatus = "В облаке, обновлено \(f.string(from: Date()))"
        } catch {
            cloudOK = false
            cloudStatus = (error as? CloudLive.CloudError).map { e -> String in
                switch e { case .message(let m), .telegram(let m): return m }
            } ?? "Нет интернета — повторим"
        }
    }
}

// MARK: - Другой тренер: читает сессию

@MainActor
final class CoachSessionViewer: ObservableObject {
    @Published private(set) var payload: CoachSessionPayload?
    @Published private(set) var lastOK: Date?
    @Published private(set) var error: String?
    @Published private(set) var via: String?
    let urls: [URL]
    private var timer: Timer?
    private var busy = false

    /// Как часто спрашивать: телефону на финише — раз в секунду, остальным — раз в 3 с.
    let interval: TimeInterval

    init(urls: [URL], interval: TimeInterval = 3) { self.urls = urls; self.interval = interval }

    func start() {
        Task { await poll() }
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: interval, repeats: true) { [weak self] _ in
            Task { @MainActor in await self?.poll() }
        }
    }

    func stop() { timer?.invalidate(); timer = nil }

    /// Обновить сразу (после правки).
    func refresh() { Task { await poll() } }

    private func poll() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        for u in urls {
            var r = URLRequest(url: u, cachePolicy: .reloadIgnoringLocalCacheData)
            r.timeoutInterval = u.scheme == "http" ? 3 : 8
            guard let (data, resp) = try? await URLSession.shared.data(for: r),
                  (resp as? HTTPURLResponse)?.statusCode == 200 else { continue }
            guard let p = CoachSessionPayload.decode(data) else {
                error = "Сессия на ведущем телефоне выключена"
                return
            }
            payload = p
            lastOK = Date()
            error = nil
            via = u.scheme == "http" ? "рядом, по сети" : "через интернет"
            return
        }
        error = lastOK == nil ? "Нет связи с ведущим телефоном" : "Связь прервалась — показываю последнее"
    }
}

// MARK: - Экран «Общая сессия для тренеров»

struct CoachSessionView: View {
    @ObservedObject private var host = CoachSessionHost.shared
    @ObservedObject private var cloud = CloudLive.shared
    @ObservedObject private var server = LiveServer.shared
    @ObservedObject private var gate = EditorGate.shared
    @AppStorage("coach.recent") private var recent = ""
    @State private var code = ""
    @State private var watching: Watch?
    @State private var confirmReset = false

    struct Watch: Identifiable { let id = UUID(); let urls: [URL]; let code: String }

    var body: some View {
        Form {
            Section {
                Toggle("Делиться этой сессией", isOn: Binding(get: { host.sharing }, set: { host.enable($0) }))
                TextField("Как подписать (например «Тренер Петров»)", text: $host.coachName)
            } header: {
                HStack { Text("Я веду хронометраж"); Spacer(); HelpHint(step: "Ведущий телефон") }
            } footer: {
                Text("Другие тренеры видят результаты, «На трассе» и условия у себя в приложении. Править протокол с другого телефона можно только с вашего разрешения — приложение спросит вас один раз.")
            }

            if host.sharing {
                Section {
                    if let img = QRCode.image(host.link) {
                        HStack {
                            Spacer()
                            Image(uiImage: img).interpolation(.none).resizable().scaledToFit().frame(width: 200, height: 200)
                            Spacer()
                        }
                    }
                    if let s = host.shortCode {
                        LabeledContent("Код", value: s).font(.body.monospaced())
                            .contextMenu { Button("Скопировать") { UIPasteboard.general.string = s } }
                    }
                    ShareLink(item: host.link) { Label("Отправить ссылку тренерам", systemImage: "square.and.arrow.up") }
                } header: {
                    Text("Покажите QR второму тренеру")
                } footer: {
                    Text("Камера iPhone откроет QR сразу в «СплитТайм SBL». Или в разделе ниже на его телефоне — «Подключиться» и код.")
                }
                Section {
                    if host.localURLs.isEmpty {
                        Text("Телефон не в Wi-Fi-сети — рядом не подключиться. Подключитесь к сети моста или включите режим модема.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(host.localURLs, id: \.url) { a in
                        LabeledContent(a.title, value: a.url.replacingOccurrences(of: "http://", with: ""))
                            .font(.footnote.monospaced())
                    }
                    if host.cloudReady {
                        Label(host.cloudStatus ?? "Публикую в облако…",
                              systemImage: host.cloudOK ? "checkmark.icloud" : "icloud")
                            .foregroundStyle(host.cloudOK ? Theme.best : Theme.secondary)
                    } else {
                        Text("Через интернет: настройте Яндекс Облако в «Живых результатах для родителей» — тот же бакет.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    Button("Новый код (старые ссылки перестанут работать)", role: .destructive) { confirmReset = true }
                } header: {
                    Text("Как подключаются")
                } footer: {
                    Text("Рядом (в сети моста или по режиму модема) — без интернета, задержка около секунды. Издалека — через облако, раз в 3 секунды.")
                }
            }

            Section {
                if let q = gate.request {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("«\(q.name)» просит право править протокол").font(.subheadline.weight(.semibold))
                        HStack(spacing: 12) {
                            Button("Разрешить") { gate.answer(allow: true) }.buttonStyle(.borderedProminent)
                            Button("Не разрешать", role: .destructive) { gate.answer(allow: false) }.buttonStyle(.bordered)
                        }
                    }
                }
                if gate.names.isEmpty {
                    Text("Пока никому не разрешено.").font(.footnote).foregroundStyle(.secondary)
                }
                ForEach(Array(gate.names.enumerated()), id: \.offset) { _, name in
                    Label(name, systemImage: "pencil.circle")
                }
                // Сброс нужен и когда список пуст: он снимает отказ, данный по ошибке.
                Button("Сбросить разрешения и отказы", role: .destructive) { gate.revokeAll() }
            } header: {
                Text("Кто правит протокол с финиша")
            } footer: {
                Text("Телефон на финише меняет номер, ставит DNF и DSQ только после вашего «Разрешить» — приложение спросит один раз и запомнит. Просмотр разрешения не требует. После сброса телефоны спросят заново; отказ без сброса действует 10 минут.")
            }

            Section {
                TextField("Код, адрес или ссылка", text: $code)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .font(.body.monospaced())
                Button {
                    open(code)
                } label: {
                    Label("Подключиться", systemImage: "antenna.radiowaves.left.and.right")
                }
                .disabled(CoachSessionCode.urls(from: code).isEmpty)
                if !recent.isEmpty, recent != code {
                    Button { open(recent) } label: {
                        Label("Последняя: \(recent.count > 34 ? String(recent.prefix(34)) + "…" : recent)", systemImage: "clock.arrow.circlepath")
                    }
                }
            } header: {
                Text("Смотреть сессию другого тренера")
            } footer: {
                Text("Код вида «бакет/abcd2345» или адрес «192.168.4.2». Проще всего — отсканировать QR камерой iPhone.")
            }
            TwoCoursesSection()
        }
        .navigationTitle("Общая сессия")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $watching) { w in CoachSessionWatchView(urls: w.urls) }
        .confirmationDialog("Сменить код сессии?", isPresented: $confirmReset, titleVisibility: .visible) {
            Button("Сменить", role: .destructive) { host.resetToken() }
        }
    }

    private func open(_ input: String) {
        let urls = CoachSessionCode.urls(from: input)
        guard !urls.isEmpty else { return }
        recent = input.trimmingCharacters(in: .whitespacesAndNewlines)
        watching = Watch(urls: urls, code: input)
    }
}

extension Notification.Name {
    /// Открыть «Статистику» на дне (объект — Date).
    static let openStatsDay = Notification.Name("openStatsDay")
}

/// Результаты чужой сессии: обновляются сами.
struct CoachSessionWatchView: View {
    @StateObject private var viewer: CoachSessionViewer
    @EnvironmentObject var results: ResultsStore
    @Environment(\.dismiss) private var dismiss
    @State private var imported: Int?
    @State private var confirmSave = false
    /// Своя тренировка, в которую попадут сохраняемые результаты (их время внутри неё).
    @State private var clash: ResultsStore.TrainingSpan?

    private var clashText: String {
        let f = DateFormatter(); f.locale = Locale(identifier: "ru_RU"); f.dateFormat = "H:mm"
        let which = clash.map { "вашей тренировки \(f.string(from: $0.start))–\(f.string(from: $0.end))" } ?? "вашей идущей тренировки"
        return "Результаты, пришедшие за время \(which), войдут в неё: в протокол, итог, места и на страницу родителей — вместе с вашими. Если это другой склон, лучше не сохранять: время разных склонов сравнивать нельзя."
    }
    /// Телефон на финише: видео финиша, «Номер верный / Другой номер», DNF тем, кто на трассе.
    let finish: Bool
    @State private var showBoard = false
    @State private var showStats = false
    @State private var showCourseCamera = false
    @State private var showCourseVideos = false
    @State private var editing: RaceResult?
    @State private var newBib = ""
    @State private var sendError: String?
    /// Что стартовый телефон ответил на просьбу править протокол (nil — не спрашивали или ответа нет).
    @State private var editRight: FinishEdit.Reply?
    @State private var asking: Task<Void, Never>?
    struct Clip: Identifiable { let file: String; let total: Double?; let title: String; var id: String { file } }
    @State private var playing: Clip?
    @State private var confirmDNF: Int?
    @State private var dsqFor: RaceResult?
    @State private var dsqReason = ""
    @ObservedObject private var video = FinishVideoRecorder.shared

    init(urls: [URL], finish: Bool = false) {
        self.finish = finish
        _viewer = StateObject(wrappedValue: CoachSessionViewer(urls: urls, interval: finish ? 1 : 3))
    }

    /// Адрес сессии рядом (по сети моста) — туда же уходят правки.
    private var localURL: URL? { viewer.urls.first { $0.scheme == "http" } }

    private func send(_ e: FinishEdit) {
        guard let u = localURL else { sendError = "Правки уходят только по сети моста, рядом со стартом"; return }
        Task {
            switch await FinishEdit.deliver(e, session: u) {
            case .applied:
                editRight = .applied
                sendError = nil
                UINotificationFeedbackGenerator().notificationOccurred(.success)
            case .waiting:
                sendError = "Правка не принята: на стартовом телефоне ещё не нажали «Разрешить». После разрешения повторите правку."
                askEditRight()
            case .denied:
                editRight = .denied
                sendError = "Правка не принята: стартовый телефон не разрешил правки с этого телефона."
            case .failed:
                sendError = "Правка не дошла до стартового телефона — повторите"
            }
            viewer.refresh()
        }
    }

    /// Спросить у стартового телефона право править протокол и ждать ответа судьи (до двух минут).
    /// Спрашиваем сразу при открытии, чтобы судья ответил до первого финиша, а не во время него.
    private func askEditRight() {
        guard finish, let u = localURL else { return }
        asking?.cancel()
        asking = Task {
            let hello = FinishEdit(action: .hello, id: nil, bib: nil, by: ResultsStore.editorName())
            for _ in 0..<40 {
                let reply = await FinishEdit.deliver(hello, session: u)
                if Task.isCancelled { return }
                // Нет ответа или на старте прежняя версия приложения (она «hello» не знает) — надпись не показываем.
                editRight = reply == .failed ? nil : reply
                guard reply == .waiting else { return }
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                if Task.isCancelled { return }
            }
        }
    }

    /// Строка о праве править: ждём судью, отказано или разрешено.
    @ViewBuilder private var editRightLabel: some View {
        switch editRight {
        case .waiting?:
            Label("Правки ждут разрешения: на стартовом телефоне нажмите «Разрешить»", systemImage: "hourglass")
                .font(.footnote).foregroundStyle(Theme.wait)
        case .denied?:
            Label("Стартовый телефон не разрешил правки с этого телефона", systemImage: "hand.raised.fill")
                .font(.footnote).foregroundStyle(.red)
        case .applied?:
            Label("Правки с этого телефона разрешены", systemImage: "checkmark.seal.fill")
                .font(.footnote).foregroundStyle(Theme.best)
        default:
            EmptyView()
        }
    }

    /// Ролик этого финиша, снятый здесь: свой результат с тем же временем (±2 мин).
    private func localClip(for r: RaceResult) -> String? {
        guard let s = r.rawSeconds else { return nil }
        return results.items.prefix(200).first { mine in
            mine.video != nil && abs((mine.rawSeconds ?? -1) - s) < 0.005 && abs(mine.date.timeIntervalSince(r.date)) < 120
        }?.video
    }

    /// Внизу кадра: кто едет первым (по данным старта) и сколько он в пути.
    private var nextOnCourseLabel: some View {
        TimelineView(.periodic(from: .now, by: 0.1)) { ctx in
            if let p = viewer.payload, let s = p.onCourse.first {
                CourseOverlayLabel(overlay: CourseOverlay(
                    title: String(format: "№ %03d", s.bib) + (name(s.bib, in: p).map { " " + $0 } ?? ""),
                    clock: OnCourseBar.elapsed(ctx.date.timeIntervalSince(s.crossedAt ?? s.startedAt)), finished: false))
            } else {
                CourseOverlayLabel(overlay: CourseOverlay(title: "На трассе никого", clock: "0.00", finished: false))
            }
        }
    }

    @ViewBuilder private var finishTools: some View {
        Section {
            Button {
                if video.state == .running { video.stop() } else { video.start() }
            } label: {
                Label(video.state == .running ? "Видео финиша идёт — выключить" : "Включить видео финиша",
                      systemImage: video.state == .running ? "record.circle.fill" : "video")
                    .foregroundStyle(video.state == .running ? .red : Theme.accent)
            }
            if video.state == .running {
                // Что снимает камера — видно сразу: навести на линию финиша и не снять «не то».
                CameraPreview(session: video.session)
                    .frame(height: 260)
                    .overlay(alignment: .bottom) { nextOnCourseLabel.padding(8) }
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .listRowInsets(EdgeInsets(top: 6, leading: 8, bottom: 6, trailing: 8))
                Text("Наведите камеру на линию финиша. Вокруг каждого финиша сохраняется ролик, он появится у результата (кнопка ▶).")
                    .font(.caption2).foregroundStyle(Theme.secondary)
            }
            if video.state == .noPermission { Text("Нет доступа к камере: Настройки → СплитТайм SBL → Камера").font(.footnote) }
            // Видео заезда (не только финиша): номер и старт — со стартового телефона; потом — сравнение
            // двух заездов рядом или наложением (свои разные заезды или с лидером).
            Button { showCourseCamera = true } label: {
                Label("Снять заезд", systemImage: "video.badge.plus")
            }
            Button { showCourseVideos = true } label: {
                Label("Видео заездов и сравнение", systemImage: "rectangle.split.1x2")
            }
            editRightLabel
            if let e = sendError { Label(e, systemImage: "exclamationmark.triangle.fill").font(.footnote).foregroundStyle(Theme.wait) }
        } footer: {
            Text("Правки отсюда сразу попадают в протокол стартового телефона, в истории — «\(ResultsStore.editorName())». Стартовый телефон один раз спросит судью, разрешить ли правки с этого телефона.")
        }
    }

    struct Row: Identifiable { let result: RaceResult; let place: Int?; var id: UUID { result.id } }

    private func saveToMe() {
        // Тренер подтвердил, что результаты за время его тренировки войдут в неё, — они свои. Остальные (после её
        // конца, другой день) помечены принятыми: окно называло только его тренировку, а свои они продлевали бы её
        // чужими заездами (проверка 09.12.2026).
        let store = results
        imported = results.importShared(viewer.payload?.results ?? [], markImported: true) { r in
            store.ownTraining(containing: [r.date]) != nil
        }
        if let p = viewer.payload { results.mergeTrainings(p.trainingsForImport) }
    }

    /// «Челночный бег», «Демо», «Лыжи / сноуборд · демо» — только если в сессии несколько видов или есть демо.
    private func kindTag(_ r: RaceResult) -> String? {
        let all = viewer.payload?.results ?? []
        let several = Set(all.map(\.mode)).count > 1
        let mixedDemo = all.contains { $0.isDemo } && all.contains { !$0.isDemo }
        var parts: [String] = []
        if several { parts.append(r.mode) }
        if mixedDemo && r.isDemo { parts.append("демо") }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    private var ranked: [Row] {
        guard let p = viewer.payload else { return [] }
        // Места — среди лучших результатов каждого номера в том же виде гонки, демо отдельно от настоящих
        // (09.12.2026); список — по времени финиша, новые сверху.
        struct K: Hashable { let mode: String; let demo: Bool }
        var best: [K: [Int: Double]] = [:]
        for r in p.results {
            if let b = r.athlete, let s = r.seconds {
                let k = K(mode: r.mode, demo: r.isDemo)
                best[k, default: [:]][b] = min(best[k]?[b] ?? s, s)
            }
        }
        var order: [K: [Int]] = [:]
        for (k, v) in best { order[k] = v.sorted { $0.value < $1.value }.map(\.key) }
        return p.results.sorted { $0.date > $1.date }.map { r in
            let k = K(mode: r.mode, demo: r.isDemo)
            let place = r.athlete.flatMap { b in
                r.seconds == best[k]?[b] ? order[k]?.firstIndex(of: b).map { $0 + 1 } : nil
            }
            return Row(result: r, place: place)
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    if let p = viewer.payload {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(p.competition ?? p.title).font(.headline)
                            Text([p.coach.isEmpty ? nil : p.coach, viewer.via].compactMap { $0 }.joined(separator: " · "))
                                .font(.caption).foregroundStyle(Theme.secondary)
                            if !p.conditions.isEmpty { ConditionsLine(conditions: p.conditions) }
                        }
                    }
                    if let e = viewer.error {
                        Label(e, systemImage: "wifi.exclamationmark").foregroundStyle(Theme.wait)
                    } else if let t = viewer.lastOK {
                        TimelineView(.periodic(from: .now, by: 1)) { ctx in
                            Label("Обновлено \(max(0, Int(ctx.date.timeIntervalSince(t)))) с назад", systemImage: "dot.radiowaves.left.and.right")
                                .font(.caption).foregroundStyle(Theme.best)
                        }
                    } else {
                        HStack { ProgressView(); Text("Подключаюсь…") }
                    }
                }
                if viewer.payload != nil {
                    Section {
                        Button { showBoard = true } label: {
                            Label("Табло на весь экран", systemImage: "rectangle.on.rectangle")
                                .font(.headline).frame(maxWidth: .infinity, minHeight: 40)
                        }
                        Button { showStats = true } label: {
                            Label("Статистика текущей тренировки", systemImage: "chart.bar.xaxis")
                                .font(.headline).frame(maxWidth: .infinity, minHeight: 40)
                        }
                    }
                }
                if finish { finishTools }
                if let p = viewer.payload, !p.onCourse.isEmpty {
                    Section("На трассе") {
                        TimelineView(.periodic(from: .now, by: 0.5)) { ctx in
                            VStack(alignment: .leading, spacing: 6) {
                                ForEach(p.onCourse) { s in
                                    HStack {
                                        Text(String(format: "%03d", s.bib)).font(.headline.monospacedDigit()).foregroundStyle(Theme.accent)
                                        Text(name(s.bib, in: p) ?? "")
                                        Spacer()
                                        Text(OnCourseBar.status(crossedAt: s.crossedAt, now: ctx.date))
                                            .font(.body.monospacedDigit())
                                        if finish {
                                            Button("DNF") { confirmDNF = s.bib }
                                                .buttonStyle(.bordered).tint(.red)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if viewer.payload != nil {
                    Section("Результаты · \(viewer.payload?.results.count ?? 0)") {
                        ForEach(ranked) { row in
                            let r = row.result
                            let place = row.place
                            HStack(spacing: 10) {
                                Text(place.map { "\($0)" } ?? "")
                                    .font(.caption.weight(.bold).monospacedDigit()).frame(width: 22)
                                    .foregroundStyle(place == 1 ? Theme.best : Theme.secondary)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(r.athleteLabel)
                                    // Места считаются внутри вида и отдельно для демо — подпись, чтобы два «1» были понятны.
                                    if let tag = kindTag(r) { Text(tag).font(.caption2).foregroundStyle(Theme.secondary) }
                                    if let sp = r.splitsText { Text(sp).font(.caption2.monospacedDigit()).foregroundStyle(Theme.secondary) }
                                }
                                Spacer()
                                Text(r.seconds.map { TimeParser.format($0) } ?? r.text)
                                    .font(.body.monospacedDigit().weight(.semibold))
                            }
                            if r.isManual, let by = r.history?.last?.by {
                                Text("Изменено: \(by)").font(.caption2).foregroundStyle(.purple)
                            }
                            if finish, r.seconds != nil {
                                HStack(spacing: 8) {
                                    Button("Номер верный") {
                                        send(FinishEdit(action: .ok, id: r.id, bib: nil, by: ResultsStore.editorName()))
                                    }
                                    .tint(r.bibCheck != nil ? Theme.wait : Theme.best)
                                    Button("Другой номер") { newBib = ""; editing = r }
                                    Menu {
                                        Button("DNF — не финишировал", role: .destructive) {
                                            send(FinishEdit(action: .dnf, id: r.id, bib: nil, by: ResultsStore.editorName()))
                                        }
                                        Button("DSQ — дисквалификация…") { dsqReason = ""; dsqFor = r }
                                    } label: { Text("DNF / DSQ") }
                                    .tint(.red)
                                    if let clip = localClip(for: r) {
                                        Button { playing = Clip(file: clip, total: r.rawSeconds, title: r.athleteLabel) } label: { Image(systemName: "play.rectangle") }
                                    }
                                }
                                .buttonStyle(.bordered)
                                .font(.footnote)
                            }
                        }
                    }
                    Section {
                        Button {
                            // Своя тренировка идёт — по времени не отличить «та же тренировка с соседнего телефона»
                            // от «другой склон в то же время»: спросить (решение Алексея 09.12.2026, вариант «б»).
                            // И закончена своя тренировка того же времени — тоже спросить: чужие результаты войдут в неё.
                            clash = results.ownTraining(containing: viewer.payload?.results.map(\.date) ?? [])
                            if results.isTrainingActive || clash != nil { confirmSave = true } else { saveToMe() }
                        } label: {
                            Label("Сохранить эти результаты к себе", systemImage: "square.and.arrow.down")
                        }
                        .confirmationDialog(clash == nil ? "У вас идёт своя тренировка" : "Время совпадает с вашей тренировкой",
                                            isPresented: $confirmSave, titleVisibility: .visible) {
                            Button("Сохранить к себе") { saveToMe() }
                            Button("Отмена", role: .cancel) {}
                        } message: {
                            Text(clashText)
                        }
                        if let n = imported {
                            Text(n == 0 ? "Новых результатов нет — всё уже сохранено." : "Добавлено в вашу статистику: \(n)")
                                .font(.footnote).foregroundStyle(Theme.secondary)
                            if let day = viewer.payload?.results.map(\.date).max() {
                                Button {
                                    // «Протокол» по умолчанию показывает свою текущую тренировку —
                                    // сохранённые чужие результаты открываются по их дню.
                                    NotificationCenter.default.post(name: .openStatsDay, object: day)
                                    dismiss()
                                } label: {
                                    Label("Показать в «Протоколе»", systemImage: "chart.xyaxis.line")
                                }
                            }
                        }
                    } footer: {
                        Text("Повторное сохранение не создаёт дублей. Результаты попадут в «Статистику» и выгрузку в Excel.")
                    }
                }
            }
            .navigationTitle(finish ? "Финиш · по сети" : "Сессия тренера")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    // Табло на весь экран — результаты стартового телефона, обновляются сами.
                    Button { showBoard = true } label: { Label("Табло", systemImage: "rectangle.on.rectangle") }
                }
                ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } }
            }
            .fullScreenCover(isPresented: $showBoard) {
                FullScreenBoard(remote: viewer.payload?.results ?? [])
            }
            .sheet(isPresented: $showStats) { RemoteStatsView(urls: viewer.urls) }
            .sheet(isPresented: $showCourseVideos) { NavigationStack { CourseVideosView() } }
            .fullScreenCover(isPresented: $showCourseCamera) {
                CourseCameraView(remoteCourse: viewer.payload?.onCourse ?? [], remoteResults: viewer.payload?.results ?? [])
            }
            .sheet(item: $playing) { c in
                FinishVideoPlayer(url: FinishVideoRecorder.url(for: c.file), title: c.title, total: c.total)
            }
            .alert("Другой номер", isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } })) {
                TextField("Номер", text: $newBib).keyboardType(.numberPad)
                Button("Поставить") {
                    if let r = editing, let b = Int(newBib.trimmingCharacters(in: .whitespaces)), (1...998).contains(b) {
                        send(FinishEdit(action: .bib, id: r.id, bib: b, by: ResultsStore.editorName()))
                    }
                    editing = nil
                }
                Button("Отмена", role: .cancel) { editing = nil }
            } message: {
                Text("Кто на самом деле финишировал со временем \(editing.flatMap { $0.seconds.map { TimeParser.format($0) } } ?? "")?")
            }
            .alert("Дисквалификация", isPresented: Binding(get: { dsqFor != nil }, set: { if !$0 { dsqFor = nil } })) {
                TextField("Причина: пропуск ворот 3, фальстарт…", text: $dsqReason)
                Button("DSQ", role: .destructive) {
                    if let r = dsqFor {
                        send(FinishEdit(action: .dsq, id: r.id, bib: nil, by: ResultsStore.editorName(), reason: dsqReason))
                    }
                    dsqFor = nil
                }
                Button("Отмена", role: .cancel) { dsqFor = nil }
            } message: {
                Text(dsqFor.map { "\($0.athleteLabel) · \($0.seconds.map { TimeParser.format($0) } ?? $0.text)" } ?? "")
            }
            .confirmationDialog("Не финишировал?", isPresented: Binding(get: { confirmDNF != nil }, set: { if !$0 { confirmDNF = nil } }),
                                titleVisibility: .visible) {
                Button(String(format: "№ %03d — DNF (упал, сошёл)", confirmDNF ?? 0), role: .destructive) {
                    if let b = confirmDNF { send(FinishEdit(action: .dnf, id: nil, bib: b, by: ResultsStore.editorName())) }
                    confirmDNF = nil
                }
            }
            .onAppear { viewer.start(); askEditRight() }
            .onDisappear { viewer.stop(); asking?.cancel() }
        }
    }

    private func name(_ bib: Int, in p: CoachSessionPayload) -> String? {
        p.results.first { $0.athlete == bib && $0.name != nil }?.name
    }
}

/// Открытие сессии по ссылке fotofinish://coach?… (QR, отсканированный камерой iPhone).
@MainActor
final class CoachSessionLink: ObservableObject {
    static let shared = CoachSessionLink()
    struct Pending: Identifiable { let id = UUID(); let urls: [URL] }
    @Published var pending: Pending?

    func handle(_ url: URL) {
        guard url.scheme == CoachSessionCode.scheme else { return }
        let urls = CoachSessionCode.urls(from: url.absoluteString)
        if !urls.isEmpty { pending = Pending(urls: urls) }
    }
}
