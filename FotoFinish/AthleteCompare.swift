import Charts
import SwiftUI

// Сравнение выбранных спортсменов: только их результаты — лучшее, среднее, стабильность,
// отставание от лучшего из выбранных и график времени по попыткам.

enum AthleteCompare {
    struct Row: Identifiable, Equatable {
        let stats: AthleteStats
        /// Место среди выбранных (по лучшему времени), nil — без времени.
        let place: Int?
        /// Отставание лучшего времени от лучшего среди выбранных.
        let gap: Double?
        var id: Int { stats.id }
    }

    /// Выбранные спортсмены по лучшему времени; без времени — в конце.
    static func rows(_ all: [AthleteStats], selected: Set<Int>) -> [Row] {
        let picked = all.filter { selected.contains($0.id) }
        let timed = picked.filter { $0.best != nil }.sorted { ($0.best!, $0.id) < ($1.best!, $1.id) }
        let lead = timed.first?.best
        var out: [Row] = []
        var place = 0
        var prev: Double?
        for (i, a) in timed.enumerated() {
            if prev.map({ abs($0 - a.best!) > 0.0005 }) ?? true { place = i + 1 }
            prev = a.best
            out.append(Row(stats: a, place: place, gap: lead.map { a.best! - $0 }))
        }
        out += picked.filter { $0.best == nil }.map { Row(stats: $0, place: nil, gap: nil) }
        return out
    }
}

struct AthleteCompareView: View {
    let rows: [AthleteCompare.Row]
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 12) {
                    Card {
                        VStack(alignment: .leading, spacing: 8) {
                            SectionLabel("Только выбранные · \(rows.count)", color: Theme.accent)
                            HStack {
                                Text("Место").frame(width: 44, alignment: .leading)
                                Text("Спортсмен")
                                Spacer()
                                Text("Лучшее").frame(width: 70, alignment: .trailing)
                                Text("Отстав.").frame(width: 64, alignment: .trailing)
                            }
                            .font(.caption2.weight(.semibold)).foregroundStyle(Theme.secondary)
                            ForEach(rows) { r in
                                VStack(alignment: .leading, spacing: 2) {
                                    HStack {
                                        Text(r.place.map(String.init) ?? "—").frame(width: 44, alignment: .leading)
                                            .foregroundStyle(r.place == 1 ? Theme.best : Theme.text)
                                        Text(r.stats.label).lineLimit(1)
                                        Spacer()
                                        Text(r.stats.best.map { TimeParser.format($0) } ?? "DNF").frame(width: 70, alignment: .trailing)
                                        Text(r.gap.map { $0 < 0.0005 ? "—" : TimeParser.formatGap($0) } ?? "").frame(width: 64, alignment: .trailing)
                                            .foregroundStyle(Theme.secondary)
                                    }
                                    .font(.system(size: 15, weight: .semibold, design: .rounded).monospacedDigit())
                                    Text(details(r.stats)).font(.caption).foregroundStyle(Theme.secondary)
                                }
                                Divider().overlay(Theme.text.opacity(0.08))
                            }
                        }
                    }
                    if rows.contains(where: { $0.stats.times.count > 1 }) {
                        Card {
                            VStack(alignment: .leading, spacing: 8) {
                                SectionLabel("Время по попыткам")
                                Chart {
                                    ForEach(rows) { r in
                                        ForEach(Array(r.stats.times.enumerated()), id: \.offset) { i, t in
                                            LineMark(x: .value("Попытка", i + 1), y: .value("Время", t))
                                                .foregroundStyle(by: .value("Спортсмен", r.stats.label))
                                            PointMark(x: .value("Попытка", i + 1), y: .value("Время", t))
                                                .foregroundStyle(by: .value("Спортсмен", r.stats.label))
                                        }
                                    }
                                }
                                .chartYScale(domain: .automatic(includesZero: false))
                                .chartXAxisLabel("попытка")
                                .frame(height: 240)
                                Text("Ниже — быстрее.").font(.caption2).foregroundStyle(Theme.secondary)
                            }
                        }
                    }
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Сравнение спортсменов")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } } }
        }
    }

    private func details(_ a: AthleteStats) -> String {
        var p = ["попыток \(a.attempts)"]
        if let avg = a.average { p.append("среднее \(TimeParser.format(avg))") }
        if let s = a.spread { p.append("разброс ±\(TimeParser.format(s))") }
        if a.dnf > 0 { p.append("DNF \(a.dnf)") }
        return p.joined(separator: " · ")
    }
}
