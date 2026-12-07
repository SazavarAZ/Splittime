import SwiftUI

struct HelpView: View {
    var body: some View {
            List {
                Section("Установка системы") {
                    step(1, "Установите датчик напротив отражателя.")
                    step(2, "Настройте ворота: нажмите клавишу Sync на 4 секунды (или кнопку «Лазер» / команду #l) и наведите лазер на отражатель до постоянного звукового сигнала.")
                    step(3, "Готовность старта: короткое нажатие Sync на старте или кнопка «Старт готов» (#T).")
                }

                Section("Лыжи / сноуборд (вкладка «Тренировка»)") {
                    step(1, "Выберите стартующего в «Дальше по списку» внизу или наберите номер — значок номеронабирателя в стартовом блоке. Если ничего не выбирать, будет следующий по очереди.")
                    step(2, "Нажмите «СТАРТ»: на датчик уйдут номер спортсмена (#n) и готовность старта (#T), спортсмен появится в списке «На трассе».")
                    step(3, "Результат с финиша записывается тому, кто ушёл со старта. Датчик ведёт одного спортсмена: новый «СТАРТ», пока предыдущий на трассе, сбросит его время. Сошедшему нажмите DNF.")
                }

                Section("Подключение") {
                    step(1, "Включите датчик клавишей 1/0.")
                    step(2, "Откройте «?» вверху слева → «Датчик» и выберите его в списке.")
                    step(3, "Когда статус станет «Подключено», задайте параметры в «?» → «Настройки» → «Датчик».")
                }

                Section("Индикация при включении") {
                    infoRow("0012    b0", "Номер группы датчиков и наличие табло")
                    infoRow("id  1-2", "Номер датчика — всего датчиков в группе")
                    infoRow("2022 07 12", "Текущая дата: год, месяц, число")
                    infoRow("12-15-33", "Текущее время: часы, минуты, секунды")
                }

                Section("Индикатор заряда аккумулятора") {
                    led(.red, "Требуется немедленная зарядка")
                    led(.blue, "Половина заряда")
                    led(.green, "Аккумулятор заряжен")
                }

                Section("Индикатор уровня сигнала") {
                    led(.gray, "Не светится — нет сигнала")
                    led(.red, "Слабый сигнал")
                    led(.blue, "Достаточный сигнал")
                    led(.green, "Высокий сигнал")
                }

                Section("Индикатор Bluetooth") {
                    led(.gray, "Не светится — Bluetooth выключен")
                    led(.blue, "Часто мигает — включён, нет подключения")
                    led(.blue, "Светится постоянно или две короткие вспышки — подключён")
                }

                Section("Зарядка") {
                    led(.red, "Светится красным — заряжается")
                    led(.blue, "Светится синим — заряжен")
                }

                Section("Клавиши датчика") {
                    infoRow("F1", "Переключение режимов работы (#f)")
                    infoRow("Sync", "Коротко — старт готов (#T), 4 с — настройка лазера (#l)")
                    infoRow("Esc", "Сброс, «к началу» (#c)")
                    infoRow("1/0", "Питание")
                }

                Section("Все команды") {
                    ForEach(CommandReference.items, id: \.cmd) { item in
                        infoRow(item.cmd, item.text)
                    }
                }

                Section {
                    ForEach(CommandReference.bridgeItems, id: \.cmd) { item in
                        infoRow(item.cmd, item.text)
                    }
                } header: {
                    Text("Команды моста ESP32")
                } footer: {
                    Text("Вводятся в «Терминале» («?» → «Датчик», кнопка справа вверху). Начинаются с @ и на датчик не пересылаются.")
                }

                Section("Результаты") {
                    Text("Ответы датчика, похожие на время, сохраняются в протокол той гонки, экран которой открыт, вместе с номером спортсмена. Лучший результат выделен зелёным, худший — красным, справа — отставание от лучшего. Кнопка со стрелками открывает табло на весь экран. Протокол можно выгрузить в CSV для Excel или Numbers. Ответы на #e, #v, #r и установку даты и времени в протокол не попадают.")
                }
            }
            .navigationTitle("Справка")
    }

    private func step(_ n: Int, _ text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text("\(n)")
                .font(.callout.weight(.bold))
                .foregroundStyle(.white)
                .frame(width: 24, height: 24)
                .background(Circle().fill(Color.accentColor))
            Text(text)
        }
    }

    private func infoRow(_ code: String, _ text: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(code).font(.body.monospaced().weight(.semibold))
            Text(text).font(.callout).foregroundStyle(.secondary)
        }
        .padding(.vertical, 2)
    }

    private func led(_ color: Color, _ text: String) -> some View {
        HStack(spacing: 12) {
            Circle()
                .fill(color)
                .frame(width: 14, height: 14)
                .overlay(Circle().stroke(Color.primary.opacity(0.15)))
            Text(text)
        }
    }
}
