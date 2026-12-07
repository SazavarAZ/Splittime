import Foundation
import Network

/// TCP-соединение с мостом ESP32 по Wi-Fi. Поток байтов тот же, что и по Bluetooth:
/// команды датчика, служебные строки «@…», журнал результатов.
final class WiFiLink {
    enum State: Equatable {
        case waiting(String)   // нет маршрута: iPhone не в сети моста
        case ready
        case failed(String)
        case closed
    }

    var onData: ((Data) -> Void)?
    var onState: ((State) -> Void)?
    private(set) var isReady = false
    private var connection: NWConnection?

    static let defaultHost = "192.168.4.1"
    static let defaultPort: UInt16 = 8888
    static let bonjourType = "_fotofinish._tcp"

    private static func parameters() -> NWParameters {
        let tcp = NWProtocolTCP.Options()
        tcp.noDelay = true
        tcp.connectionTimeout = 6
        // Замечаем, что мост пропал (вышли из зоны, выключили питание), но с запасом ~25 с:
        // пока мост ищет датчик по Bluetooth, эфир у него занят по несколько секунд.
        tcp.enableKeepalive = true
        tcp.keepaliveIdle = 10
        tcp.keepaliveInterval = 3
        tcp.keepaliveCount = 5
        let p = NWParameters(tls: nil, tcp: tcp)
        // Сеть моста без интернета — не даём iOS увести соединение в сотовую сеть.
        p.requiredInterfaceType = .wifi
        return p
    }

    /// Разобрать «адрес» или «адрес:порт».
    static func parse(_ text: String) -> (host: String, port: UInt16) {
        let t = text.trimmingCharacters(in: .whitespaces)
        if let i = t.lastIndex(of: ":"), let port = UInt16(t[t.index(after: i)...]), !t[..<i].isEmpty {
            return (String(t[..<i]), port)
        }
        return (t.isEmpty ? defaultHost : t, defaultPort)
    }

    func connect(host: String, port: UInt16) {
        start(NWConnection(host: NWEndpoint.Host(host),
                           port: NWEndpoint.Port(rawValue: port) ?? 8888,
                           using: Self.parameters()))
    }

    func connect(to endpoint: NWEndpoint) {
        start(NWConnection(to: endpoint, using: Self.parameters()))
    }

    func send(_ data: Data) {
        connection?.send(content: data, completion: .contentProcessed { _ in })
    }

    func cancel() {
        isReady = false
        connection?.cancel()
        connection = nil
    }

    private func start(_ c: NWConnection) {
        connection = c
        c.stateUpdateHandler = { [weak self, weak c] state in
            guard let self, let c, c === self.connection else { return }
            switch state {
            case .ready:
                self.isReady = true
                self.onState?(.ready)
                self.receive(on: c)
            case .waiting(let e):
                self.isReady = false
                self.onState?(.waiting(e.localizedDescription))
            case .failed(let e):
                self.isReady = false
                self.onState?(.failed(e.localizedDescription))
            case .cancelled:
                self.isReady = false
                self.onState?(.closed)
            default:
                break
            }
        }
        c.start(queue: .main)
    }

    private func receive(on c: NWConnection) {
        c.receive(minimumIncompleteLength: 1, maximumLength: 4096) { [weak self, weak c] data, _, done, error in
            guard let self, let c, c === self.connection else { return }
            if let data, !data.isEmpty { self.onData?(data) }
            if done || error != nil {
                self.isReady = false
                c.cancel()                    // → .cancelled → .closed
            } else {
                self.receive(on: c)
            }
        }
    }
}

/// Поиск моста в сети (Bonjour, служба «_fotofinish._tcp»): нужен, когда мост подключён к роутеру.
final class BridgeBrowser: ObservableObject {
    @Published private(set) var found: [NWBrowser.Result] = []
    private var browser: NWBrowser?

    func start() {
        guard browser == nil else { return }
        let b = NWBrowser(for: .bonjour(type: WiFiLink.bonjourType, domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            self?.found = Array(results)
        }
        b.start(queue: .main)
        browser = b
    }

    func stop() {
        browser?.cancel()
        browser = nil
        found = []
    }

    static func name(of result: NWBrowser.Result) -> String {
        if case let .service(name, _, _, _) = result.endpoint { return name }
        return "\(result.endpoint)"
    }
}
