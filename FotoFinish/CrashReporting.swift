import SwiftUI
import Sentry

/// Отчёты о сбоях через Sentry (проект splittime-ios).
/// Уходит только техническая часть: место сбоя в коде, модель устройства, версии iOS и приложения.
/// Фамилии, результаты и адреса сетевых запросов (в них бывают токены Яндекс Диска и Telegram) не передаются.
/// Без интернета отчёт лежит на телефоне и уходит при следующем запуске с сетью.
enum CrashReporting {
    static let enabledKey = "s.crashReports"
    private static let dsn = "https://e877852e7ad98f4b8777ec681be5a95c@o4512556051660800.ingest.us.sentry.io/4512556055134208"

    static var isEnabled: Bool {
        UserDefaults.standard.object(forKey: enabledKey) as? Bool ?? true
    }

    private static var isRunningTests: Bool {
        ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
    }

    static func start() {
        guard isEnabled, !isRunningTests else { return }
        SentrySDK.start { options in
            options.dsn = dsn
            #if DEBUG
            options.environment = "debug"
            #else
            options.environment = "release"
            #endif
            options.sendDefaultPii = false
            // Сетевые запросы не записываем: в адресах есть токены.
            options.enableNetworkBreadcrumbs = false
            options.enableNetworkTracking = false
            options.enableCaptureFailedRequests = false
        }
    }

    static func setEnabled(_ on: Bool) {
        if on { start() } else { SentrySDK.close() }
    }

    /// «Тихие» неполадки: приложение не упало, но что-то пошло не так.
    /// Текст каждого отчёта постоянный — в него не попадают фамилии, номера, результаты и адреса запросов.
    enum Problem: String {
        case bridgeLost = "Связь с мостом по Wi-Fi потеряна"
        case sensorLost = "Связь с датчиком по Bluetooth потеряна"
        case clockRefused = "Датчик не принял время"
        case clockSyncRefused = "Датчик отказал в сверке времени"
        case startRefused = "Датчик не принял старт"
        case diskUpload = "Не удалась выгрузка на Яндекс Диск"
        case liveYandex = "Перестали обновляться живые результаты (Яндекс Облако)"
        case liveTelegram = "Перестали обновляться живые результаты (Telegram)"
    }

    private static let lock = NSLock()
    nonisolated(unsafe) private static var lastSent: [Problem: Date] = [:]
    nonisolated(unsafe) private static var sentThisLaunch = 0
    /// Одна и та же неполадка — не чаще раза в 2 минуты и не больше 15 отчётов за запуск:
    /// без интернета отчёты копятся на телефоне, и они не должны вытеснить отчёт о настоящем сбое.
    private static let minInterval: TimeInterval = 120
    private static let maxPerLaunch = 15

    /// Записать тихую неполадку. `code` — только технический код (например, «HTTP 507»), без текста.
    static func note(_ problem: Problem, code: String? = nil) {
        guard isEnabled, !isRunningTests else { return }
        lock.lock()
        let now = Date()
        let tooSoon = lastSent[problem].map { now.timeIntervalSince($0) < minInterval } ?? false
        let allowed = !tooSoon && sentThisLaunch < maxPerLaunch
        if allowed { lastSent[problem] = now; sentThisLaunch += 1 }
        lock.unlock()
        guard allowed else { return }
        SentrySDK.capture(message: problem.rawValue) { scope in
            scope.setLevel(.warning)
            scope.setTag(value: "quiet", key: "kind")
            if let code { scope.setTag(value: code, key: "code") }
        }
    }

    /// Код сетевой ошибки без адресов и текста. nil — «нет интернета»: это не неполадка приложения.
    static func code(of error: Error) -> String? {
        let e = error as NSError
        if e.domain == NSURLErrorDomain, [NSURLErrorNotConnectedToInternet, NSURLErrorDataNotAllowed,
                                          NSURLErrorNetworkConnectionLost, NSURLErrorTimedOut,
                                          NSURLErrorCannotFindHost, NSURLErrorCannotConnectToHost,
                                          NSURLErrorInternationalRoamingOff].contains(e.code) { return nil }
        return "\(e.domain) \(e.code)"
    }

    /// Проверка связи с Sentry: обычное сообщение, приложение не падает.
    static func sendTest() {
        SentrySDK.capture(message: "Тестовый отчёт SplitTime")
    }
}

/// «Настройки» → «Часы и диагностика» → «Отчёты о сбоях».
struct CrashReportsSection: View {
    @AppStorage(CrashReporting.enabledKey) private var enabled = true
    @State private var sent = false

    var body: some View {
        Section {
            Toggle(isOn: $enabled) {
                Label("Отправлять отчёты о сбоях", systemImage: "ladybug")
            }
            .onChange(of: enabled) { on in
                CrashReporting.setEnabled(on)
                sent = false
            }
            Button {
                CrashReporting.sendTest()
                sent = true
            } label: {
                Label(sent ? "Тестовый отчёт отправлен" : "Отправить тестовый отчёт", systemImage: "paperplane")
            }
            .disabled(!enabled)
        } header: {
            Text("Отчёты о сбоях")
        } footer: {
            Text("Если приложение упадёт, разработчик увидит, где именно: место в коде, модель телефона, версии iOS и приложения. Так же уходят «тихие» неполадки: потеря связи с мостом или датчиком, отказ датчика принять время или старт, неудачная выгрузка на Яндекс Диск, остановка живых результатов. Фамилии, номера и результаты не передаются. Без интернета отчёт сохраняется и уходит при следующем запуске с сетью, тренировке это не мешает.")
        }
    }
}
