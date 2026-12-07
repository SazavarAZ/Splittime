import SwiftUI

// Две трассы: на каждой свой телефон со своим мостом и датчиками ведёт хронометраж и делится
// общей сессией. Третий телефон (или любой из двух) смотрит обе сразу: финиши обеих трасс
// по времени прихода, «На трассе» и связь по каждой. Мосты разные — это разные Wi-Fi-сети,
// поэтому смотреть обе сразу можно только через интернет (Яндекс Облако в «Живых результатах»).

struct TwoCoursesRow: Identifiable, Equatable {
    let course: Int
    let result: RaceResult
    var id: UUID { result.id }
}

enum TwoCoursesMerge {
    /// Финиши обеих трасс, свежие сверху. Демо-результаты не показываются.
    static func rows(_ a: [RaceResult], _ b: [RaceResult], limit: Int = 60) -> [TwoCoursesRow] {
        let all = a.filter { !$0.isDemo }.map { TwoCoursesRow(course: 1, result: $0) }
            + b.filter { !$0.isDemo }.map { TwoCoursesRow(course: 2, result: $0) }
        return Array(all.sorted { $0.result.date > $1.result.date }.prefix(limit))
    }
}

struct TwoCoursesView: View {
    @StateObject private var one: CoachSessionViewer
    @StateObject private var two: CoachSessionViewer
    @Environment(\.dismiss) private var dismiss

    init(first: [URL], second: [URL]) {
        _one = StateObject(wrappedValue: CoachSessionViewer(urls: first))
        _two = StateObject(wrappedValue: CoachSessionViewer(urls: second))
    }

    private static let colors: [Color] = [Theme.accent, .blue]

    var body: some View {
        NavigationStack {
            List {
                Section {
                    status(1, one)
                    status(2, two)
                }
                Section("Финиши обеих трасс") {
                    let rows = TwoCoursesMerge.rows(one.payload?.results ?? [], two.payload?.results ?? [])
                    if rows.isEmpty { Text("Пока нет результатов").foregroundStyle(.secondary) }
                    ForEach(rows) { row in
                        HStack(spacing: 10) {
                            Text("\(row.course)").font(.headline.weight(.heavy)).foregroundStyle(.white)
                                .frame(width: 26, height: 26)
                                .background(Self.colors[row.course - 1], in: RoundedRectangle(cornerRadius: 6))
                            VStack(alignment: .leading, spacing: 2) {
                                Text(row.result.athleteLabel).lineLimit(1)
                                Text(row.result.date, format: .dateTime.hour().minute().second())
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Text(row.result.seconds.map { TimeParser.format($0) } ?? row.result.text)
                                .font(Theme.digits(22))
                        }
                    }
                }
            }
            .navigationTitle("Две трассы")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } } }
            .onAppear { one.start(); two.start() }
            .onDisappear { one.stop(); two.stop() }
        }
    }

    private func status(_ n: Int, _ v: CoachSessionViewer) -> some View {
        HStack {
            Text("Трасса \(n)").font(.headline).foregroundStyle(Self.colors[n - 1])
            Text(v.payload.map { "\($0.title) · \($0.coach)" } ?? "").font(.caption).foregroundStyle(.secondary).lineLimit(1)
            Spacer()
            if let p = v.payload { Text("на трассе: \(p.onCourse.count)").font(.caption) }
            Image(systemName: v.error == nil && v.lastOK != nil ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                .foregroundStyle(v.error == nil && v.lastOK != nil ? Theme.best : Theme.wait)
        }
    }
}

/// Раздел в «Общей сессии»: два кода — две трассы.
struct TwoCoursesSection: View {
    @AppStorage("coach.two.first") private var first = ""
    @AppStorage("coach.two.second") private var second = ""
    @State private var show = false

    var body: some View {
        Section {
            TextField("Код трассы 1", text: $first).textInputAutocapitalization(.never).autocorrectionDisabled()
                .font(.body.monospaced())
            TextField("Код трассы 2", text: $second).textInputAutocapitalization(.never).autocorrectionDisabled()
                .font(.body.monospaced())
            Button { show = true } label: { Label("Смотреть обе трассы", systemImage: "rectangle.split.2x1") }
                .disabled(CoachSessionCode.urls(from: first).isEmpty || CoachSessionCode.urls(from: second).isEmpty)
        } header: {
            Text("Две трассы")
        } footer: {
            Text("На каждой трассе свой телефон со своим мостом включает «Делиться этой сессией». Сюда — их коды. У каждого моста своя Wi-Fi-сеть, поэтому обе трассы сразу видны только через интернет (Яндекс Облако).")
        }
        .fullScreenCover(isPresented: $show) {
            TwoCoursesView(first: CoachSessionCode.urls(from: first), second: CoachSessionCode.urls(from: second))
        }
    }
}
