import SwiftUI

/// Карточка «к какому датчику идут команды»: старт или финиш, система, табло, аккумулятор.
/// Данные — из ответа датчика на «?z» (приложение спрашивает его само после подключения).
struct ConnectedSensorCard: View {
    @EnvironmentObject var ble: BLEManager

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Image(systemName: icon).foregroundStyle(color)
                if let c = ble.sensorConfig, c.number != nil {
                    Text("Команды идут на датчик: **\(c.roleTitle)**\(c.idText.map { " (\($0))" } ?? "")")
                } else if ble.canSendToSensor {
                    Text("Датчик подключён, настройки ещё не прочитаны")
                } else {
                    Text("Датчик не подключён")
                }
                Spacer()
                Button {
                    ble.requestSensorConfig()
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .buttonStyle(.borderless)
                .disabled(!ble.canSendToSensor)
                .accessibilityLabel("Прочитать настройки датчика")
            }
            if let c = ble.sensorConfig {
                let items: [(String, String?)] = [
                    ("Система", c.group),
                    ("Табло", c.boardTitle),
                    ("Аккумулятор", c.battery.map { String(format: "%.2f В", $0) }),
                    ("Прошивка", c.version),
                    ("Режим", c.mode.flatMap { TimerMode(rawValue: $0)?.title }),
                    ("Подрежим", c.isAuto.map { $0 ? "авто" : "ручной" })
                ]
                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], alignment: .leading, spacing: 4) {
                    ForEach(items.filter { $0.1 != nil }, id: \.0) { item in
                        Text("\(item.0): ").foregroundColor(.secondary) + Text(item.1 ?? "")
                    }
                }
                .font(.caption)
                if c.number != nil && !c.isStart {
                    Text("Это не стартовый датчик. Режим, дату и время и «старт готов» (#T) принимает только СТАРТ (датчик № 1) — подключите мост к нему: «?» → «Датчик» → «Найти датчики рядом».")
                        .font(.caption)
                        .foregroundStyle(Theme.wait)
                }
                if c.board != nil && c.board != 0 {
                    Text("Табло включено. Если табло в системе нет, выключите его (#b0) на всех датчиках — иначе датчики ждут ответа табло и показывают «SYn».")
                        .font(.caption)
                        .foregroundStyle(Theme.wait)
                }
            }
        }
        .padding(.vertical, 2)
    }

    private var icon: String {
        guard let c = ble.sensorConfig, c.number != nil else { return "questionmark.circle" }
        return c.isStart ? "flag.fill" : "flag.checkered"
    }

    private var color: Color {
        guard let c = ble.sensorConfig, c.number != nil else { return .secondary }
        return c.isStart ? Theme.best : Theme.wait
    }
}

/// Последние ответы датчика на служебные команды — прямо под кнопками, без терминала.
struct SensorAnswersList: View {
    @EnvironmentObject var ble: BLEManager
    var limit = 4
    /// Какие команды показывать (по началу команды); nil — все.
    var only: ((String) -> Bool)? = nil

    private var answers: [BLEManager.SensorAnswer] {
        Array(ble.sensorAnswers.filter { a in only.map { f in a.command.map(f) ?? false } ?? true }.prefix(limit))
    }

    var body: some View {
        if !answers.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text("Ответы датчика").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                ForEach(answers) { a in
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Image(systemName: a.isError ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                            .foregroundStyle(a.isError ? Theme.wait : Theme.best)
                            .font(.caption)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(a.text).font(.callout)
                            Text(a.date, format: .dateTime.hour().minute().second())
                                .font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                }
            }
            .padding(.vertical, 2)
        }
    }
}
