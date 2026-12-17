import SwiftUI

struct TerminalView: View {
    @EnvironmentObject var ble: BLEManager
    @State private var input = ""
    @FocusState private var focused: Bool
    @State private var share: ShareItem?

    private let quick = ["#T", "#c", "#l", "#e", "#v", "#u", "#f00", "#f01", "#f02", "#f03", "#f04", "#ah", "#aa", "@status", "@scan"]
    /// Табло — сразу на обоих датчиках (как «Настройки» → «Датчик» → «Табло системы»).
    private let boardButtons: [(title: String, place: ScoreboardPlace)] = [
        ("Нет табло", .none), ("Табло финиш", .finish), ("Табло старт", .start)
    ]

    private static let timeFormat: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f
    }()

    var body: some View {
        Group {
            VStack(spacing: 0) {
                ScrollViewReader { proxy in
                    List(ble.log) { line in
                        row(line)
                            .listRowSeparator(.hidden)
                            .listRowInsets(EdgeInsets(top: 2, leading: 12, bottom: 2, trailing: 12))
                            .id(line.id)
                    }
                    .listStyle(.plain)
                    // Следим за последней строкой, а не за количеством: после 1000 строк
                    // количество перестаёт меняться, и прокрутка бы остановилась.
                    .onChange(of: ble.log.last?.id) { _ in
                        if let last = ble.log.last {
                            withAnimation { proxy.scrollTo(last.id, anchor: .bottom) }
                        }
                    }
                    .overlay {
                        if ble.log.isEmpty {
                            Text("Здесь будут команды и ответы датчика")
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(boardButtons, id: \.title) { b in
                            Button(b.title) {
                                UserDefaults.standard.set(b.place.rawValue, forKey: ScoreboardPlace.storageKey)
                                ble.applyScoreboard(b.place)
                            }
                            .font(.callout)
                            .buttonStyle(.borderedProminent)
                            .disabled(!(ble.isBridge && ble.status.isReady))
                        }
                        ForEach(quick, id: \.self) { c in
                            Button(c) { ble.send(c) }
                                .font(.callout.monospaced())
                                .buttonStyle(.bordered)
                                .disabled(c.hasPrefix("@") ? !(ble.isBridge && ble.status.isReady) : !ble.canSendToSensor)
                        }
                    }
                    .padding(.horizontal)
                    .padding(.vertical, 8)
                }

                HStack(spacing: 8) {
                    TextField("Команда, например #n005", text: $input)
                        .font(.body.monospaced())
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .textFieldStyle(.roundedBorder)
                        .focused($focused)
                        .submitLabel(.send)
                        .onSubmit(sendInput)
                    Button(action: sendInput) {
                        Image(systemName: "arrow.up.circle.fill").font(.title)
                    }
                    .disabled(input.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                .padding(.horizontal)
                .padding(.bottom, 8)
            }
            .sheet(item: $share) { ShareSheet(items: $0.items) }
            .navigationTitle("Терминал")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Menu {
                        Button {
                            if let url = ble.exportLog() { share = ShareItem(items: [url]) }
                        } label: { Label("Поделиться журналом", systemImage: "square.and.arrow.up") }
                        .disabled(!ble.hasSavedLog())
                        Button(role: .destructive) { ble.clearLog() } label: { Label("Очистить", systemImage: "trash") }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                }
                ToolbarItem(placement: .navigationBarTrailing) { StatusBadge() }
            }
        }
    }

    private func sendInput() {
        var text = input.trimmingCharacters(in: .whitespaces)
        guard !text.isEmpty else { return }
        if !text.hasPrefix("#") && !text.hasPrefix("@") { text = "#" + text }
        ble.send(text)
        input = ""
        focused = true
    }

    @ViewBuilder
    private func row(_ line: LogLine) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text(Self.timeFormat.string(from: line.date))
                .font(.caption2.monospacedDigit())
                .foregroundStyle(.tertiary)
            Text(symbol(line.kind))
                .font(.caption.weight(.bold))
                .foregroundStyle(color(line.kind))
            Text(line.text)
                .font(.callout.monospaced())
                .foregroundStyle(line.kind == .info ? Color.secondary : color(line.kind))
                .textSelection(.enabled)
        }
    }

    private func symbol(_ k: LogLine.Kind) -> String {
        switch k {
        case .sent: return "→"
        case .received: return "←"
        case .info: return "•"
        case .error: return "!"
        }
    }

    private func color(_ k: LogLine.Kind) -> Color {
        switch k {
        case .sent: return .accentColor
        case .received: return .primary
        case .info: return .secondary
        case .error: return .red
        }
    }
}

/// «?» → «Журнал отчетов»: только дни, когда приложение запускалось.
struct SessionReportsView: View {
    @State private var days: [String] = []

    var body: some View {
        List {
            if days.isEmpty {
                Text("Журнал появится в день, когда приложение запускалось.")
                    .foregroundStyle(.secondary)
            } else {
                ForEach(days, id: \.self) { day in
                    NavigationLink(SessionLog.title(day)) {
                        SessionReportDayView(day: day)
                    }
                }
            }
        }
        .navigationTitle("Журнал отчетов")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { days = SessionLog.documents().days() }
    }
}

struct SessionReportDayView: View {
    let day: String
    @State private var share: ShareItem?

    var body: some View {
        ScrollView {
            Text(SessionLog.documents().text(day: day))
                .font(.caption.monospaced())
                .frame(maxWidth: .infinity, alignment: .leading)
                .textSelection(.enabled)
                .padding()
        }
        .background(Theme.background.ignoresSafeArea())
        .navigationTitle(SessionLog.title(day))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    if let url = SessionLog.documents().export(day: day) {
                        share = ShareItem(items: [url])
                    }
                } label: {
                    Label("Поделиться", systemImage: "square.and.arrow.up")
                }
            }
        }
        .sheet(item: $share) { ShareSheet(items: $0.items) }
    }
}
