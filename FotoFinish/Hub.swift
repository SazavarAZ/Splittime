import SwiftUI

/// Разделы меню «?» (кнопка вверху слева): инструкции, настройки, датчик.
enum HubPage: Hashable {
    case guides, settings, sensor, reports, live, modes
    /// Одна тема настроек — например «Гонка и спортсмены» по плашке «Спортсмены» на «Тренировке».
    case settingsTopic(SettingsTopic)
}

/// Открывает меню «?» с любого экрана.
@MainActor
final class HubController: ObservableObject {
    @Published var isOpen = false
    /// Выбранная вкладка внизу: 0 — «Тренировка», 1 — «Протокол», 2 — «Спортсмены», 3 — «Ещё» (07.12.2026).
    @Published var tab: Int = {
        #if DEBUG
        // Только для проверки в симуляторе: открыть сразу нужную вкладку (defaults write … debug.tab 1).
        return UserDefaults.standard.object(forKey: "debug.tab") as? Int ?? 0
        #else
        return 0
        #endif
    }()
    @Published var path: [HubPage] = []
    /// «Закончить тренировку» нажали не на «Тренировке»: заканчивает вкладка «Тренировка» — она же покажет итог.
    @Published var endTrainingRequested = false
    /// Открыть «Статистику» на этом дне (например, после сохранения результатов из сессии тренера).
    @Published var statsDay: Date?
    /// Открыть «Подключение по шагам» на «Тренировке» (например, с последнего экрана первого запуска).
    @Published var wizardRequested = false
    /// Окно «Тренировка и соревнование» (бывшая вкладка «Сегодня»): настройки тренировки, соревнование.
    @Published var todayOpen = false
    /// Вернуться на «Тренировку» и закрыть окно «Тренировка и соревнование».
    func goTraining() {
        todayOpen = false
        tab = 0
    }

    /// Открыть меню; если указан раздел — сразу в нём.
    func open(_ page: HubPage? = nil) {
        present(page.map { [$0] } ?? [])
    }

    /// Открыть меню сразу в одной теме настроек; «Назад» вернёт к списку тем.
    func openSettings(_ topic: SettingsTopic) {
        present([.settings, .settingsTopic(topic)])
    }

    /// Меню — лист поверх всего. Если открыто окно «Тренировка и соревнование» (тоже лист), второй лист
    /// поверх него не появится: сначала закрываем окно, меню — следом (07.12.2026).
    private func present(_ newPath: [HubPage]) {
        guard todayOpen else { path = newPath; isOpen = true; return }
        todayOpen = false
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 450_000_000)
            self.path = newPath
            self.isOpen = true
        }
    }

    /// Открыть меню после того, как закроется лист, из которого его вызвали (иначе меню не появится).
    func openAfterDismiss(_ page: HubPage) {
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 500_000_000)
            self.open(page)
        }
    }
}

/// Кнопка «?» в левом верхнем углу экранов.
struct GuidesButton: View {
    @EnvironmentObject var hub: HubController

    var body: some View {
        Button { hub.open() } label: {
            Image(systemName: "questionmark.circle.fill")
                .font(.system(size: 22, weight: .semibold))
                .foregroundStyle(Theme.accent)
        }
        .accessibilityLabel("Меню: инструкции, настройки, датчик")
    }
}

/// Меню «?»: крупные разделы «Инструкции», «Настройки», «Датчик».
struct HubView: View {
    @EnvironmentObject var hub: HubController
    @EnvironmentObject var ble: BLEManager

    var body: some View {
        NavigationStack(path: $hub.path) {
            ScrollView {
                VStack(spacing: 14) {
                    tile(.guides, icon: "book.fill", title: "Инструкции",
                         subtitle: "Как начать, мост, пульт, калитка, вопросы")
                    tile(.settings, icon: "slider.horizontal.3", title: "Настройки",
                         subtitle: "По темам: гонка, телефон, звук, данные, датчик, мост")
                    tile(.sensor, icon: "dot.radiowaves.left.and.right", title: "Датчик",
                         subtitle: sensorSubtitle)
                    tile(.reports, icon: "doc.text.fill", title: "Журнал отчетов",
                         subtitle: "Дни, когда приложение запускалось")
                    tile(.live, icon: "qrcode", title: "Страница для родителей",
                         subtitle: LiveServer.shared.running ? "Страница для родителей включена · QR-код" : "Страница для родителей по QR-коду")
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Меню")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Готово") { hub.isOpen = false }
                }
            }
            .navigationDestination(for: HubPage.self) { page in
                switch page {
                case .guides: GuidesView().navigationTitle("Инструкции")
                case .settings: SettingsView()
                case .settingsTopic(let topic): SettingsView(topic: topic)
                case .sensor: ConnectView()
                case .reports: SessionReportsView()
                case .live: LiveResultsView()
                case .modes: RaceModesView(embedded: true)
                }
            }
        }
    }

    private var sensorSubtitle: String {
        if ble.demoMode { return "Демо-режим · подключить мост и датчик" }
        return ble.status.isReady ? "Подключено · мост, журнал, терминал" : "Подключить мост и датчик, демо-режим"
    }

    private func tile(_ page: HubPage, icon: String, title: String, subtitle: String) -> some View {
        NavigationLink(value: page) {
            HStack(spacing: 16) {
                Image(systemName: icon)
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundStyle(Theme.accent)
                    .frame(width: 56, height: 56)
                    .background(RoundedRectangle(cornerRadius: 14).fill(Theme.accent.opacity(0.15)))
                VStack(alignment: .leading, spacing: 4) {
                    Text(title)
                        .font(.title2.weight(.bold))
                        .foregroundStyle(Theme.text)
                    Text(subtitle)
                        .font(.subheadline)
                        .foregroundStyle(Theme.secondary)
                        .multilineTextAlignment(.leading)
                }
                Spacer(minLength: 8)
                Image(systemName: "chevron.right")
                    .font(.headline)
                    .foregroundStyle(Theme.secondary)
            }
            .padding(18)
            .frame(maxWidth: .infinity, minHeight: 104)
            .background(RoundedRectangle(cornerRadius: 18).fill(Theme.card))
        }
        .buttonStyle(.plain)
    }
}

/// Крупная нижняя панель: «Тренировка», «Протокол», «Спортсмены», «Ещё».
struct BigTabBar: View {
    @Binding var tab: Int

    private let items: [(title: String, icon: String)] = [
        ("Тренировка", "figure.skiing.downhill"),
        ("Протокол", "list.number"),
        ("Спортсмены", "person.2.fill"),
        ("Ещё", "square.grid.2x2.fill"),
    ]

    var body: some View {
        HStack(spacing: 0) {
            ForEach(items.indices, id: \.self) { i in
                Button {
                    tab = i
                } label: {
                    VStack(spacing: 5) {
                        Image(systemName: items[i].icon)
                            .font(.system(size: 24, weight: .semibold))
                        Text(items[i].title)
                            .font(.system(size: 13, weight: .semibold))
                            .lineLimit(1).minimumScaleFactor(0.8)
                    }
                    .foregroundStyle(tab == i ? Theme.accent : Theme.secondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(tab == i ? .isSelected : [])
            }
        }
        .padding(.horizontal, 8)
        .background(
            Theme.card
                .overlay(alignment: .top) { Rectangle().fill(Theme.text.opacity(0.08)).frame(height: 1) }
                .ignoresSafeArea(edges: .bottom)
        )
    }
}
