import Charts
import SwiftUI

// Ход трассы за тренировку. Каждый финиш сравнивается с личным лучшим этого спортсмена за выборку:
// «+2 %» — на 2 % медленнее своего лучшего. Так сильные и слабые оказываются на одной шкале,
// а тот, кто проехал много раз, не тянет график своим уровнем. По горизонтали — время дня.
// Сглаженная линия показывает, как менялась трасса (или усталость) у всех вместе.

enum TrackTrend {
    struct Point: Identifiable, Equatable {
        let id: UUID
        let date: Date
        let athlete: Int
        let seconds: Double
        /// Насколько медленнее личного лучшего, %.
        let percent: Double
    }

    /// Финиши спортсменов, у которых в выборке не меньше двух финишей (у одного финиша сравнивать не с чем).
    static func points(_ results: [RaceResult]) -> [Point] {
        // Личный лучший — в своём виде гонки: лыжи и челнок сравнивать нельзя.
        struct Key: Hashable { let bib: Int; let mode: String }
        var byAthlete: [Key: [RaceResult]] = [:]
        for r in results where r.seconds != nil {
            if let bib = r.athlete { byAthlete[Key(bib: bib, mode: r.mode), default: []].append(r) }
        }
        var out: [Point] = []
        for (key, list) in byAthlete where list.count >= 2 {
            let bib = key.bib
            guard let best = list.compactMap(\.seconds).min(), best > 0 else { continue }
            for r in list {
                let s = r.seconds!
                out.append(Point(id: r.id, date: r.date, athlete: bib, seconds: s, percent: (s / best - 1) * 100))
            }
        }
        return out.sorted { $0.date < $1.date }
    }

    /// Скользящее среднее по `window` соседним по времени финишам (по центру окна).
    static func smooth(_ points: [Point], window: Int = 5) -> [(date: Date, percent: Double)] {
        guard points.count >= 3 else { return [] }
        let half = max(1, window / 2)
        return points.indices.map { i in
            let lo = max(0, i - half), hi = min(points.count - 1, i + half)
            let slice = points[lo...hi]
            return (points[i].date, slice.map(\.percent).reduce(0, +) / Double(slice.count))
        }
    }

    /// Вывод в одну строку: насколько последняя треть тренировки медленнее или быстрее первой.
    static func verdict(_ points: [Point]) -> String? {
        guard points.count >= 6 else { return nil }
        let third = points.count / 3
        let first = points.prefix(third).map(\.percent).reduce(0, +) / Double(third)
        let last = points.suffix(third).map(\.percent).reduce(0, +) / Double(third)
        let d = last - first
        if abs(d) < 0.5 { return "Трасса держалась ровно: к концу разница меньше 0,5 %." }
        let n = String(format: "%.1f", abs(d)).replacingOccurrences(of: ".", with: ",")
        return d > 0 ? "К концу тренировки медленнее на \(n) % — трасса разбилась или накопилась усталость."
                     : "К концу тренировки быстрее на \(n) % — раскатались или трасса подмёрзла."
    }
}

struct TrackTrendChart: View {
    let results: [RaceResult]
    var name: (Int) -> String? = { _ in nil }
    @State private var selected: TrackTrend.Point?

    var body: some View {
        let pts = TrackTrend.points(results)
        let line = TrackTrend.smooth(pts)
        VStack(alignment: .leading, spacing: 8) {
            if pts.count < 4 {
                Text("Нужно хотя бы по две попытки у нескольких спортсменов — тогда будет виден ход трассы.")
                    .font(.footnote).foregroundStyle(Theme.secondary)
            } else {
                Group {
                    if let p = selected {
                        Text(BibLabel.full(p.athlete, name(p.athlete)) + " · " + TimeParser.format(p.seconds)
                             + (p.percent < 0.005 ? " · личный лучший" : String(format: " · +%.1f %% к лучшему", p.percent)))
                    } else {
                        Text("Коснитесь точки, чтобы увидеть заезд")
                    }
                }
                .font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                Chart {
                    RuleMark(y: .value("Личный лучший", 0))
                        .foregroundStyle(Theme.best.opacity(0.5))
                        .lineStyle(StrokeStyle(lineWidth: 1, dash: [4, 4]))
                    ForEach(pts) { p in
                        PointMark(x: .value("Время", p.date), y: .value("% к лучшему", p.percent))
                            .foregroundStyle(selected?.id == p.id ? Theme.text : Theme.accent.opacity(0.55))
                            .symbolSize(selected?.id == p.id ? 110 : 40)
                    }
                    ForEach(Array(line.enumerated()), id: \.offset) { _, l in
                        LineMark(x: .value("Время", l.date), y: .value("Тренд", l.percent))
                            .foregroundStyle(Theme.accent)
                            .lineStyle(StrokeStyle(lineWidth: 2.5))
                            .interpolationMethod(.monotone)
                    }
                }
                .chartYAxis {
                    AxisMarks(position: .leading, values: .automatic(desiredCount: 4)) { v in
                        AxisGridLine()
                        AxisValueLabel { if let d = v.as(Double.self) { Text(String(format: "+%.0f%%", d)) } }
                    }
                }
                .chartXAxis {
                    AxisMarks(values: .automatic(desiredCount: 4)) { _ in
                        AxisGridLine()
                        AxisValueLabel(format: .dateTime.hour().minute())
                    }
                }
                .chartOverlay { proxy in
                    GeometryReader { geo in
                        Rectangle().fill(.clear).contentShape(Rectangle())
                            .gesture(DragGesture(minimumDistance: 0).onChanged { g in
                                let x = g.location.x - geo[proxy.plotAreaFrame].origin.x
                                if let d: Date = proxy.value(atX: x) {
                                    selected = pts.min { abs($0.date.timeIntervalSince(d)) < abs($1.date.timeIntervalSince(d)) }
                                }
                            })
                    }
                }
                .frame(height: 200)
                .accessibilityLabel("Ход трассы за тренировку, финишей: \(pts.count)")
                if let v = TrackTrend.verdict(pts) {
                    Text(v).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.text)
                }
            }
            Text("Как читать: каждая точка — финиш, высота — насколько он медленнее личного лучшего этого спортсмена за выбранный день (0 % — его лучший). Линия — среднее по соседним финишам: растёт — трасса к этому времени стала медленнее у всех, падает — быстрее. Спортсмены с одной попыткой не учитываются: им не с чем сравнить.")
                .font(.caption2).foregroundStyle(Theme.secondary)
        }
    }
}
