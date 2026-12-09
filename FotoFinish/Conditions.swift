import SwiftUI

/// Окно «Условия тренировки»: трасса, погода и снег, температура, мазь, заметка.
/// Сохраняется для тренировки (вне тренировок — на день) и попадает в статистику, Excel, PDF и опубликованный протокол.
struct ConditionsEditor: View {
    @EnvironmentObject var results: ResultsStore
    @Environment(\.dismiss) private var dismiss
    let date: Date
    /// Открыты «текущие» условия (с экрана тренировки): сохраняются туда, куда они относятся в момент «Сохранить».
    /// Пока окно было открыто, тренировка могла закончиться сама — запись иначе ушла бы мимо неё (проверка 09.12.2026).
    var followsCurrent = false
    @State private var c = TrainingConditions()
    @ObservedObject private var weather = WeatherService.shared
    @State private var autoFilled = false

    private static let titleFormat: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "d MMMM"
        return f
    }()

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Трасса, например «Склон 2, гигант, 18 ворот»", text: $c.track, axis: .vertical)
                } header: { Text("Трасса") }
                Section {
                    TextField("Погода и снег, например «солнце, жёсткий»", text: $c.weather, axis: .vertical)
                    TextField("Температура, например «−8 °C, снег −10 °C»", text: $c.temperature)
                    quick(["солнце", "облачно", "снегопад", "туман", "ветер"], into: \.weather)
                    quick(["жёсткий", "лёд", "свежий", "мягкий", "мокрый"], into: \.weather)
                    Button {
                        Task { await fillWeather(force: true) }
                    } label: {
                        HStack {
                            Label(weather.busy ? "Узнаю погоду…" : "Погода сейчас — подставить автоматически",
                                  systemImage: "location.circle")
                            if weather.busy { Spacer(); ProgressView() }
                        }
                    }
                    .disabled(weather.busy)
                    if let e = weather.lastError {
                        Text(e).font(.footnote).foregroundStyle(Theme.wait)
                    }
                } header: {
                    Text("Погода")
                } footer: {
                    Text(autoFilled
                         ? "Погода подставлена автоматически по месту телефона (Open-Meteo). Поправьте, если на склоне иначе — сохранится ваш текст."
                         : "Кнопка подставит погоду по месту телефона (нужен интернет). Состояние снега и мазь — вручную.")
                }
                Section {
                    TextField("Мазь, подготовка лыж", text: $c.wax, axis: .vertical)
                } header: { Text("Мазь / подготовка") }
                Section {
                    TextField("Заметка", text: $c.note, axis: .vertical)
                        .lineLimit(3...6)
                } header: { Text("Заметка") }
            }
            .navigationTitle("Условия · " + Self.titleFormat.string(from: date))
            // К какой тренировке дня относятся: утро и вечер — разные условия (проверка 09.12.2026).
            .safeAreaInset(edge: .top) {
                Text(results.bounds.title(results.bounds.key(date)))
                    .font(.footnote).foregroundStyle(Theme.secondary)
                    .frame(maxWidth: .infinity).padding(.vertical, 4)
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Сохранить") {
                        results.setConditions(c, for: followsCurrent ? results.currentDay : date)
                        dismiss()
                    }
                }
            }
            .onAppear {
                c = results.conditions(for: date)
                // Погода на сегодня ещё не вписана — подставим сами, тренеру останется поправить.
                if c.weather.isEmpty && c.temperature.isEmpty && Calendar.current.isDateInToday(date) {
                    Task { await fillWeather(force: false) }
                }
            }
        }
    }

    /// Подставить погоду: текст о снеге, который тренер уже дописал после погоды, не теряется.
    @MainActor private func fillWeather(force: Bool) async {
        guard let w = try? await weather.current(force: force) else { return }
        // Ручные слова (например «жёсткий») из быстрых кнопок сохраняем после автоматического текста.
        let manualWords = c.weather.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { Self.snowWords.contains($0) }
        c.weather = ([w.weatherText] + manualWords).joined(separator: ", ")
        c.temperature = w.temperatureText
        autoFilled = true
    }

    private static let snowWords: Set<String> = ["жёсткий", "лёд", "свежий", "мягкий", "мокрый"]

    /// Быстрые слова: касание дописывает слово в поле.
    private func quick(_ words: [String], into key: WritableKeyPath<TrainingConditions, String>) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(words, id: \.self) { w in
                    Button(w) {
                        let cur = c[keyPath: key].trimmingCharacters(in: .whitespaces)
                        c[keyPath: key] = cur.isEmpty ? w : cur + ", " + w
                    }
                    .buttonStyle(.bordered)
                    .font(.caption.weight(.semibold))
                }
            }
        }
    }
}

/// Строка условий тренировки для карточек: значок и короткая сводка.
struct ConditionsLine: View {
    let conditions: TrainingConditions

    var body: some View {
        if !conditions.isEmpty {
            Label(conditions.summary, systemImage: "cloud.sun")
                .font(.caption)
                .foregroundStyle(Theme.secondary)
                .lineLimit(2)
        }
    }
}
