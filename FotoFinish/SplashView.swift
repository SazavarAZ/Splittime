import SwiftUI
import CoreBluetooth

/// Заставка Ski&Board Liberty при запуске приложения.
struct SplashView: View {
    @State private var appear = false

    var body: some View {
        ZStack {
            Color.white.ignoresSafeArea()
            VStack(spacing: 28) {
                Image("Logo")
                    .resizable()
                    .interpolation(.high)
                    .scaledToFit()
                    .frame(maxWidth: 220, maxHeight: 255)
                    .scaleEffect(appear ? 1 : 0.85)
                    .opacity(appear ? 1 : 0)
                    .accessibilityLabel("Ski&Board Liberty")
                VStack(spacing: 10) {
                    Text("СПЛИТТАЙМ SBL")
                        .font(.system(size: 15, weight: .heavy))
                        .tracking(4)
                        .foregroundStyle(Color(red: 0.36, green: 0.16, blue: 0.55))
                    ProgressView()
                        .tint(Color(red: 0.36, green: 0.16, blue: 0.55))
                }
                .opacity(appear ? 1 : 0)
            }
        }
        .onAppear {
            withAnimation(.spring(response: 0.6, dampingFraction: 0.75)) { appear = true }
        }
    }
}

/// Показывает заставку, пока приложение загружается и подключается к последнему датчику.
struct RootView: View {
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var parallel: ParallelHeat
    @State private var showSplash = true

    var body: some View {
        ZStack {
            ContentView()
            if showSplash {
                SplashView()
                    .transition(.opacity)
                    .zIndex(1)
            }
        }
        .statusBarHidden(showSplash)
        .onReceive(session.$variant) { v in
            ble.demoTimeRange = v.demoTimeRange
            ble.demoFinishesPerStart = v == .parallel ? parallel.laneCount : 1
        }
        // Параллельный старт в демо: один старт — по финишу на каждую дорожку.
        .onReceive(parallel.$laneCount) { n in
            ble.demoFinishesPerStart = session.variant == .parallel ? n : 1
        }
        // Включили или выключили демо — прежний список «На трассе» уже не соответствует забегам.
        .onChange(of: ble.demoMode) { _ in session.clearCourse() }
        .onAppear {
            // Минимум 1,5 с, максимум 3 с: успеваем увидеть логотип и дождаться Bluetooth.
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { hideWhenReady(deadline: Date().addingTimeInterval(1.5)) }
        }
    }

    private func hideWhenReady(deadline: Date) {
        let waitingForSensor: Bool = {
            if case .connecting = ble.status { return true }
            return ble.bluetoothState == .unknown || ble.bluetoothState == .resetting
        }()
        if waitingForSensor && Date() < deadline {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) { hideWhenReady(deadline: deadline) }
        } else {
            withAnimation(.easeOut(duration: 0.45)) { showSplash = false }
        }
    }
}

// MARK: - Первый запуск: три экрана вместо пустого приложения

/// Что это, как подключить, как пригласить второй телефон. Показывается один раз; потом — «Инструкции».
struct OnboardingView: View {
    static let doneKey = "onboarding.done"
    /// Закрыть; `connect` — сразу открыть «Подключение по шагам».
    var finish: (_ connect: Bool) -> Void
    @State private var page = 0

    private struct Page { let icon: String; let title: String; let lines: [String] }
    private let pages: [Page] = [
        Page(icon: "stopwatch.fill", title: "Хронометраж тренировок",
             lines: ["Датчик на старте и датчик на финише засекают время.",
                     "Мост передаёт его на телефон: здесь номера, протокол, статистика и видео.",
                     "Родители видят результаты онлайн — по QR-коду или в Telegram."]),
        Page(icon: "wifi", title: "Как подключить",
             lines: ["Включите мост и датчики.",
                     "iPhone → Настройки → Wi-Fi → «SplitTimeSBL», пароль skiliberty. «Нет интернета» — это нормально.",
                     "Вернитесь в приложение и пройдите «Подключение по шагам», а перед стартом — «Пробный заезд»."]),
        Page(icon: "iphone.and.arrow.forward", title: "Второй телефон или iPad",
             lines: ["Подключите его к той же сети моста — второй мост не нужен.",
                     "Выберите роль: «На финише» или «Я смотрю». Старты даёт ведущий телефон — тот, что начал тренировку.",
                     "Править протокол с финиша можно с разрешения старта: телефон спросит один раз."]),
    ]

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Spacer()
                Button("Пропустить") { finish(false) }
                    .font(.headline).foregroundStyle(Theme.secondary)
                    .frame(minHeight: 44)
            }
            .padding(.horizontal)
            TabView(selection: $page) {
                ForEach(pages.indices, id: \.self) { i in
                    let p = pages[i]
                    VStack(alignment: .leading, spacing: 22) {
                        Image(systemName: p.icon)
                            .font(.system(size: 54, weight: .semibold))
                            .foregroundStyle(Theme.accent)
                            .frame(width: 96, height: 96)
                            .background(RoundedRectangle(cornerRadius: 24).fill(Theme.accent.opacity(0.15)))
                        Text(p.title).font(.largeTitle.weight(.heavy)).foregroundStyle(Theme.text)
                        VStack(alignment: .leading, spacing: 14) {
                            ForEach(p.lines.indices, id: \.self) { j in
                                HStack(alignment: .top, spacing: 12) {
                                    Text("\(j + 1)").font(Theme.digits(20)).foregroundStyle(Theme.accent).frame(width: 24)
                                    Text(p.lines[j]).font(.title3).foregroundStyle(Theme.text)
                                        .fixedSize(horizontal: false, vertical: true)
                                }
                            }
                        }
                        Spacer()
                    }
                    .padding(24)
                    .tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .always))
            .indexViewStyle(.page(backgroundDisplayMode: .always))
            VStack(spacing: 10) {
                if page < pages.count - 1 {
                    Button { withAnimation { page += 1 } } label: {
                        Text("Дальше").font(.title3.weight(.bold)).frame(maxWidth: .infinity, minHeight: 56)
                    }
                    .buttonStyle(.borderedProminent)
                } else {
                    Button { finish(true) } label: {
                        Text("Подключить по шагам").font(.title3.weight(.bold)).frame(maxWidth: .infinity, minHeight: 56)
                    }
                    .buttonStyle(.borderedProminent)
                    Button("Позже — посмотреть приложение") { finish(false) }
                        .font(.headline).frame(minHeight: 44)
                }
            }
            .padding(.horizontal, 24).padding(.bottom, 24)
        }
        .background(Theme.background.ignoresSafeArea())
        .tint(Theme.accent)
    }
}
