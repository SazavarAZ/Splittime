import ActivityKit
import SwiftUI
import WidgetKit

struct FotoFinishLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: FotoFinishActivityAttributes.self) { ctx in
            LockScreenView(state: ctx.state)
                .padding(14)
                .activityBackgroundTint(Color.black.opacity(0.85))
                .activitySystemActionForegroundColor(.orange)
        } dynamicIsland: { ctx in
            let s = ctx.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    CourseView(state: s).padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    LastView(state: s).padding(.trailing, 4)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    Text(s.title).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                }
            } compactLeading: {
                if let b = s.courseBib ?? s.lastBib { Text(bib(b)).foregroundStyle(.orange).monospacedDigit() }
            } compactTrailing: {
                if let start = s.courseStart {
                    Text(timerInterval: start...Date.distantFuture, countsDown: false)
                        .monospacedDigit().frame(maxWidth: 56)
                } else if let t = s.lastTime {
                    Text(t).monospacedDigit()
                }
            } minimal: {
                Text(s.onCourse > 0 ? "\(s.onCourse)" : (s.lastPlace.map { "\($0)" } ?? "–"))
                    .foregroundStyle(.orange)
            }
        }
    }
}

private func bib(_ b: Int) -> String { String(format: "№%03d", b) }

private struct LockScreenView: View {
    let state: FotoFinishActivityAttributes.ContentState
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(state.title).font(.caption.weight(.semibold)).foregroundStyle(.orange).lineLimit(1)
            HStack(alignment: .top) {
                CourseView(state: state)
                Spacer()
                LastView(state: state)
            }
        }
        .foregroundStyle(.white)
    }
}

private struct CourseView: View {
    let state: FotoFinishActivityAttributes.ContentState
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(state.onCourse > 0 ? "НА ТРАССЕ · \(state.onCourse)" : "ТРАССА СВОБОДНА")
                .font(.caption2.weight(.bold)).foregroundStyle(.secondary)
            if let b = state.courseBib {
                Text(bib(b)).font(.headline).foregroundStyle(.orange)
            }
            if let start = state.courseStart {
                Text(timerInterval: start...Date.distantFuture, countsDown: false)
                    .font(.title2.weight(.heavy)).monospacedDigit()
            }
        }
    }
}

private struct LastView: View {
    let state: FotoFinishActivityAttributes.ContentState
    var body: some View {
        VStack(alignment: .trailing, spacing: 2) {
            Text("ПОСЛЕДНИЙ ФИНИШ").font(.caption2.weight(.bold)).foregroundStyle(.secondary)
            if let t = state.lastTime {
                Text(([state.lastBib.map(bib), state.lastName].compactMap { $0 }).joined(separator: " "))
                    .font(.caption).lineLimit(1)
                Text(t).font(.title2.weight(.heavy)).monospacedDigit()
                HStack(spacing: 6) {
                    if let p = state.lastPlace { Text("\(p)-е").foregroundStyle(p == 1 ? .green : .orange) }
                    if let g = state.lastGap { Text(g).foregroundStyle(.red) }
                }
                .font(.caption.weight(.bold)).monospacedDigit()
            } else {
                Text("—").font(.title2.weight(.heavy))
            }
        }
    }
}
