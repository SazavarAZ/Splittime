import CoreLocation
import Foundation
import SwiftUI

// Погода к тренировке автоматически: место — по геопозиции телефона, данные — Open-Meteo
// (бесплатно, без ключа и регистрации). Подставляется в «Условия» (погода и температура),
// дальше тренер может поправить текст вручную.

/// Погода сейчас в точке.
struct WeatherNow: Equatable, Codable {
    var temperature: Double
    var apparent: Double?
    var humidity: Double?
    var code: Int
    var cloudCover: Double?
    var wind: Double?          // м/с
    var gusts: Double?         // м/с
    var windDirection: Double? // градусы, откуда дует
    var snowfall: Double?      // см за последний час
    var elevation: Double?     // м над уровнем моря (высота точки сетки модели)

    /// WMO-код погоды → по-русски.
    static func describe(_ code: Int) -> String {
        switch code {
        case 0: return "ясно"
        case 1: return "преимущественно ясно"
        case 2: return "переменная облачность"
        case 3: return "пасмурно"
        case 45, 48: return "туман"
        case 51, 53, 55: return "морось"
        case 56, 57: return "ледяная морось"
        case 61, 63, 65: return "дождь"
        case 66, 67: return "ледяной дождь"
        case 71: return "небольшой снег"
        case 73: return "снег"
        case 75: return "сильный снегопад"
        case 77: return "снежная крупа"
        case 80, 81, 82: return "ливень"
        case 85, 86: return "снегопад"
        case 95: return "гроза"
        case 96, 99: return "гроза с градом"
        default: return "код погоды \(code)"
        }
    }

    /// «С, СВ, В …» — откуда дует ветер.
    static func compass(_ deg: Double) -> String {
        let names = ["С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ"]
        let i = Int((deg.truncatingRemainder(dividingBy: 360) + 360 + 22.5) / 45) % 8
        return names[i]
    }

    static func number(_ v: Double, digits: Int = 0) -> String {
        let s = String(format: "%.\(digits)f", v)
        return s.hasPrefix("-") ? "−" + s.dropFirst() : s
    }

    /// «−8 °C, ощущается −13 °C».
    var temperatureText: String {
        var s = "\(Self.number(temperature)) °C"
        if let a = apparent, abs(a - temperature) >= 2 { s += ", ощущается \(Self.number(a)) °C" }
        return s
    }

    /// «пасмурно, снег 0.4 см/ч, ветер СЗ 4 м/с (порывы 9), влажность 85 %».
    var weatherText: String {
        var parts = [Self.describe(code)]
        if let sf = snowfall, sf >= 0.1 { parts.append("снег \(Self.number(sf, digits: 1)) см/ч") }
        if let w = wind {
            var s = "ветер"
            if let d = windDirection, w >= 1 { s += " " + Self.compass(d) }
            s += " \(Self.number(w)) м/с"
            if let g = gusts, g >= w + 3 { s += " (порывы \(Self.number(g)))" }
            parts.append(s)
        }
        if let h = humidity { parts.append("влажность \(Self.number(h)) %") }
        return parts.joined(separator: ", ")
    }

    /// Разбор ответа Open-Meteo (`current=…`).
    static func parse(_ data: Data) -> WeatherNow? {
        guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let cur = json["current"] as? [String: Any],
              let t = (cur["temperature_2m"] as? NSNumber)?.doubleValue else { return nil }
        func d(_ k: String) -> Double? { (cur[k] as? NSNumber)?.doubleValue }
        return WeatherNow(temperature: t, apparent: d("apparent_temperature"), humidity: d("relative_humidity_2m"),
                          code: (cur["weather_code"] as? NSNumber)?.intValue ?? -1, cloudCover: d("cloud_cover"),
                          wind: d("wind_speed_10m"), gusts: d("wind_gusts_10m"), windDirection: d("wind_direction_10m"),
                          snowfall: d("snowfall"), elevation: (json["elevation"] as? NSNumber)?.doubleValue)
    }

    static func url(latitude: Double, longitude: Double) -> URL {
        var c = URLComponents(string: "https://api.open-meteo.com/v1/forecast")!
        c.queryItems = [
            URLQueryItem(name: "latitude", value: String(format: "%.4f", latitude)),
            URLQueryItem(name: "longitude", value: String(format: "%.4f", longitude)),
            URLQueryItem(name: "current", value: "temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,cloud_cover,wind_speed_10m,wind_gusts_10m,wind_direction_10m,snowfall"),
            URLQueryItem(name: "wind_speed_unit", value: "ms"),
            URLQueryItem(name: "timezone", value: "auto"),
        ]
        return c.url!
    }
}

/// Геопозиция (один раз, по запросу) и запрос погоды.
@MainActor
final class WeatherService: NSObject, ObservableObject, CLLocationManagerDelegate {
    static let shared = WeatherService()

    enum WeatherError: LocalizedError {
        case denied, noLocation, network, badAnswer
        var errorDescription: String? {
            switch self {
            case .denied: return "Нет доступа к геопозиции: Настройки iPhone → «СплитТайм SBL» → Геопозиция → «При использовании»."
            case .noLocation: return "Не удалось определить место — попробуйте на улице или позже."
            case .network: return "Нет интернета — погоду можно вписать вручную."
            case .badAnswer: return "Сервис погоды ответил непонятно — попробуйте позже."
            }
        }
    }

    @Published private(set) var busy = false
    @Published private(set) var lastError: String?
    /// Последняя полученная погода и когда.
    @Published private(set) var last: WeatherNow?
    @Published private(set) var lastAt: Date?

    private let manager = CLLocationManager()
    private var waiters: [CheckedContinuation<CLLocation, Error>] = []
    private var cached: CLLocation?

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyKilometer
    }

    /// Погода сейчас. Повторный запрос в течение 10 минут — из кэша.
    func current(force: Bool = false) async throws -> WeatherNow {
        if !force, let last, let at = lastAt, Date().timeIntervalSince(at) < 600 { return last }
        busy = true
        lastError = nil
        defer { busy = false }
        do {
            let loc = try await location()
            var req = URLRequest(url: WeatherNow.url(latitude: loc.coordinate.latitude, longitude: loc.coordinate.longitude))
            req.timeoutInterval = 15
            let data: Data
            do { (data, _) = try await URLSession.shared.data(for: req) } catch { throw WeatherError.network }
            guard let w = WeatherNow.parse(data) else { throw WeatherError.badAnswer }
            last = w
            lastAt = Date()
            return w
        } catch {
            lastError = error.localizedDescription
            throw error
        }
    }

    /// Если на этот день погода и температура не вписаны — подставить сами (тихо, без ошибок на экране).
    func fillIfEmpty(_ results: ResultsStore, date: Date) {
        let c = results.conditions(for: date)
        guard c.weather.trimmingCharacters(in: .whitespaces).isEmpty,
              c.temperature.trimmingCharacters(in: .whitespaces).isEmpty,
              Calendar.current.isDateInToday(date) else { return }
        Task {
            guard let w = try? await current() else { return }
            var now = results.conditions(for: date)
            guard now.weather.isEmpty, now.temperature.isEmpty else { return }   // тренер успел вписать сам
            now.weather = w.weatherText
            now.temperature = w.temperatureText
            results.setConditions(now, for: date)
        }
    }

    private func location() async throws -> CLLocation {
        if let c = cached, Date().timeIntervalSince(c.timestamp) < 1800 { return c }
        switch manager.authorizationStatus {
        case .denied, .restricted: throw WeatherError.denied
        default: break
        }
        return try await withCheckedThrowingContinuation { cont in
            waiters.append(cont)
            if manager.authorizationStatus == .notDetermined {
                manager.requestWhenInUseAuthorization()   // дальше — в locationManagerDidChangeAuthorization
            } else {
                manager.requestLocation()
            }
        }
    }

    private func finish(_ result: Result<CLLocation, Error>) {
        let w = waiters
        waiters = []
        for c in w { c.resume(with: result) }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ m: CLLocationManager) {
        let status = m.authorizationStatus
        Task { @MainActor in
            guard !self.waiters.isEmpty else { return }
            switch status {
            case .authorizedWhenInUse, .authorizedAlways: self.manager.requestLocation()
            case .denied, .restricted: self.finish(.failure(WeatherError.denied))
            default: break
            }
        }
    }

    nonisolated func locationManager(_ m: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let l = locations.last else { return }
        Task { @MainActor in
            self.cached = l
            self.finish(.success(l))
        }
    }

    nonisolated func locationManager(_ m: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor in
            if let c = self.cached { self.finish(.success(c)) } else { self.finish(.failure(WeatherError.noLocation)) }
        }
    }
}
