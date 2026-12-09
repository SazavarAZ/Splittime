import AVFoundation
import AVKit
import CoreImage
import SwiftUI
import UIKit

// Видео трассы: тренер снимает заезд на телефон, ролик сам привязывается к спортсмену и его результату.
// При просмотре поверх кадра идёт время от старта (по хронометражу), отсечки и итог;
// ролик можно сохранить с впечатанным временем и сравнить два заезда рядом.

// MARK: - Ролик

struct CourseClip: Codable, Identifiable, Equatable {
    var id = UUID()
    /// Имя файла в Documents/CourseVideos.
    var file: String
    /// Время первого кадра по часам телефона.
    var start: Date
    var duration: Double
    var bib: Int?
    /// Старт спортсмена, известный в момент съёмки (если результат ещё не пришёл).
    var runStart: Date?
    var note: String = ""

    var end: Date { start.addingTimeInterval(duration) }
}

/// Привязка ролика к результату: тот же номер, заезд пересекается с роликом по времени.
enum CourseClipMatch {
    /// Заезд результата: [финиш − время, финиш].
    static func run(_ r: RaceResult) -> (start: Date, end: Date)? {
        guard let s = r.seconds, s > 0 else { return nil }
        return (r.date.addingTimeInterval(-s), r.date)
    }

    /// Насколько старт при съёмке может отличаться от старта по результату (часы телефона и датчика).
    static let startTolerance: TimeInterval = 1.5

    /// Один результат на ролик — по этому же правилу и значок «Трасса» у результата, и время в кадре.
    /// С номером на ролике — заезд этого номера с наибольшим пересечением. Без номера — только однозначно:
    /// старт, известный при съёмке, совпал (±1,5 с) ровно с одним заездом, а если он не известен — с роликом
    /// пересёкся ровно один заезд. Иначе ролик остаётся без результата: номер назначают вручную («Номер»).
    /// Раньше ролик без номера брал заезд с наибольшим пересечением и показывался у каждого подошедшего
    /// результата — в последовательном старте к заезду прилипало чужое видео и чужое время (аудит 09.12.2026).
    static func result(for clip: CourseClip, in items: [RaceResult]) -> RaceResult? {
        let slack: TimeInterval = 5
        var overlapping: [(r: RaceResult, overlap: Double, start: Date)] = []
        for r in items {
            if let b = clip.bib, r.athlete != b { continue }
            // Финиш раньше начала ролика — заезд с ним не пересекается; сравнение дат дешевле разбора времени,
            // а проверка идёт для каждой строки протокола (проверяющий 09.12.2026).
            if r.date < clip.start.addingTimeInterval(-slack) { continue }
            guard let run = run(r) else { continue }
            let overlap = min(run.end, clip.end.addingTimeInterval(slack)).timeIntervalSince(max(run.start, clip.start.addingTimeInterval(-slack)))
            guard overlap > 0 else { continue }
            overlapping.append((r, overlap, run.start))
        }
        if clip.bib != nil { return overlapping.max { $0.overlap < $1.overlap }?.r }
        if let rs = clip.runStart {
            let near = overlapping.filter { abs($0.start.timeIntervalSince(rs)) <= startTolerance }
            return near.count == 1 ? near[0].r : nil
        }
        return overlapping.count == 1 ? overlapping[0].r : nil
    }

    /// Момент старта для отсчёта времени на видео.
    static func runStart(_ clip: CourseClip, result: RaceResult?) -> Date? {
        result.flatMap { run($0)?.start } ?? clip.runStart
    }
}

/// Данные для надписи поверх кадра в момент `wall` (по часам телефона).
struct CourseOverlay: Equatable {
    var title: String           // «№ 012 · Иванов Пётр»
    var clock: String           // «12.34» / «старт через 1.2» / «31.47»
    var finished: Bool
    var detail: String?         // «t1 12.34 · t2 25.11» — пройденные отсечки
    var result: String?         // «31.47 · 2-е место»

    static func make(clip: CourseClip, result: RaceResult?, runStart: Date?, wall: Date, place: Int? = nil) -> CourseOverlay {
        let title = BibLabel.full(clip.bib ?? result?.athlete, result?.name ?? RosterStore.shared.name(clip.bib))
        guard let start = runStart else {
            return CourseOverlay(title: title, clock: clockTime(wall), finished: false, detail: "старт не известен — время суток", result: nil)
        }
        let e = wall.timeIntervalSince(start)
        if e < 0 { return CourseOverlay(title: title, clock: "старт через " + String(format: "%.1f", -e), finished: false) }
        let total = result?.seconds
        if let total, e >= total {
            let res = TimeParser.format(total) + (place.map { " · \($0)-е место" } ?? "")
            return CourseOverlay(title: title, clock: TimeParser.format(total), finished: true,
                                 detail: splitsText(result, upTo: total), result: res)
        }
        return CourseOverlay(title: title, clock: e >= 60 ? TimeParser.format(e) : String(format: "%.2f", e),
                             finished: false, detail: splitsText(result, upTo: e))
    }

    /// Отсечки, уже пройденные к моменту `e`.
    static func splitsText(_ r: RaceResult?, upTo e: Double) -> String? {
        guard let splits = r?.splits, !splits.isEmpty else { return nil }
        let passed = splits.enumerated().filter { $0.element <= e + 0.0001 }
        guard !passed.isEmpty else { return nil }
        return passed.map { "t\($0.offset + 1) " + TimeParser.format($0.element) }.joined(separator: " · ")
    }

    static func clockTime(_ d: Date) -> String {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss.SS"
        return f.string(from: d)
    }
}

// MARK: - Хранилище роликов

final class CourseClipStore: ObservableObject {
    static let shared = CourseClipStore()
    @Published private(set) var clips: [CourseClip] = []

    static var directory: URL {
        let d = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("CourseVideos", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }
    private var indexURL: URL { Self.directory.appendingPathComponent("clips.json") }
    static func url(_ clip: CourseClip) -> URL { directory.appendingPathComponent(clip.file) }

    init() {
        if let d = try? Data(contentsOf: indexURL), let list = try? JSONDecoder().decode([CourseClip].self, from: d) {
            clips = list.filter { FileManager.default.fileExists(atPath: Self.url($0).path) }
        }
    }

    private func save() {
        if let d = try? JSONEncoder().encode(clips) { try? d.write(to: indexURL, options: .atomic) }
    }

    func add(_ c: CourseClip) {
        clips.insert(c, at: 0)
        save()
    }

    func delete(_ id: UUID) {
        guard let c = clips.first(where: { $0.id == id }) else { return }
        try? FileManager.default.removeItem(at: Self.url(c))
        clips.removeAll { $0.id == id }
        save()
    }

    func setBib(_ id: UUID, _ bib: Int?) {
        guard let i = clips.firstIndex(where: { $0.id == id }) else { return }
        clips[i].bib = bib
        save()
    }

    /// Ролики этого результата (для значка у результата) — те, для которых именно он и есть результат ролика
    /// (`CourseClipMatch.result`), чтобы значок и время в кадре не расходились.
    func clips(for r: RaceResult, in items: [RaceResult]) -> [CourseClip] {
        guard let run = CourseClipMatch.run(r) else { return [] }
        return clips.filter { c in
            guard (c.bib == nil || c.bib == r.athlete) && c.end > run.start.addingTimeInterval(-5)
                    && c.start < run.end.addingTimeInterval(5) else { return false }
            return CourseClipMatch.result(for: c, in: items)?.id == r.id
        }
    }
}

// MARK: - Запись

final class CourseRecorder: NSObject, ObservableObject, AVCaptureFileOutputRecordingDelegate {
    static let shared = CourseRecorder()

    enum State: Equatable { case off, noPermission, noCamera, ready, recording }
    @Published private(set) var state: State = .off
    @Published private(set) var recordingStart: Date?

    let session = AVCaptureSession()
    private let output = AVCaptureMovieFileOutput()
    private let queue = DispatchQueue(label: "course.video")
    private var configured = false
    private var pending: (bib: Int?, runStart: Date?)?
    private var startedAt: Date?
    var onSaved: ((CourseClip) -> Void)?

    func start() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: queue.async { self.configure() }
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { ok in
                if ok { self.queue.async { self.configure() } } else { DispatchQueue.main.async { self.state = .noPermission } }
            }
        default: state = .noPermission
        }
    }

    func stop() {
        queue.async {
            if self.output.isRecording { self.output.stopRecording() }
            if self.session.isRunning { self.session.stopRunning() }
            DispatchQueue.main.async { if self.state != .recording { self.state = .off } }
        }
    }

    private func configure() {
        if !configured {
            guard let cam = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back),
                  let input = try? AVCaptureDeviceInput(device: cam) else {
                DispatchQueue.main.async { self.state = .noCamera }
                return
            }
            session.beginConfiguration()
            session.sessionPreset = .hd1920x1080
            if session.canAddInput(input) { session.addInput(input) }
            if session.canAddOutput(output) { session.addOutput(output) }
            session.commitConfiguration()
            // 60 кадров — плавнее при замедленном просмотре.
            if let range = cam.activeFormat.videoSupportedFrameRateRanges.first(where: { $0.maxFrameRate >= 60 }),
               (try? cam.lockForConfiguration()) != nil {
                let d = CMTime(value: 1, timescale: CMTimeScale(min(60, range.maxFrameRate)))
                cam.activeVideoMinFrameDuration = d
                cam.activeVideoMaxFrameDuration = d
                cam.unlockForConfiguration()
            }
            configured = true
        }
        if !session.isRunning { session.startRunning() }
        DispatchQueue.main.async { self.state = .ready }
    }

    /// Поворот кадра по тому, как держат телефон в момент начала записи.
    private static func rotation(_ o: UIDeviceOrientation) -> (angle: CGFloat, legacy: AVCaptureVideoOrientation) {
        switch o {
        case .landscapeLeft: return (0, .landscapeRight)
        case .landscapeRight: return (180, .landscapeLeft)
        case .portraitUpsideDown: return (270, .portraitUpsideDown)
        default: return (90, .portrait)
        }
    }

    func record(bib: Int?, runStart: Date?) {
        let orientation = UIDevice.current.orientation
        queue.async {
            guard self.session.isRunning, !self.output.isRecording else { return }
            if let c = self.output.connection(with: .video) {
                let r = Self.rotation(orientation)
                if #available(iOS 17.0, *) { if c.isVideoRotationAngleSupported(r.angle) { c.videoRotationAngle = r.angle } }
                else if c.isVideoOrientationSupported { c.videoOrientation = r.legacy }
            }
            self.pending = (bib, runStart)
            self.startedAt = nil
            let file = "run-\(Int(Date().timeIntervalSince1970 * 1000)).mov"
            self.output.startRecording(to: CourseClipStore.directory.appendingPathComponent(file), recordingDelegate: self)
        }
    }

    func finishRecording() {
        queue.async { if self.output.isRecording { self.output.stopRecording() } }
    }

    // Первый кадр записан — это момент начала ролика по часам телефона.
    func fileOutput(_ output: AVCaptureFileOutput, didStartRecordingTo fileURL: URL, from connections: [AVCaptureConnection]) {
        let now = Date()
        startedAt = now
        DispatchQueue.main.async {
            self.recordingStart = now
            self.state = .recording
        }
    }

    func fileOutput(_ output: AVCaptureFileOutput, didFinishRecordingTo url: URL, from connections: [AVCaptureConnection], error: Error?) {
        let start = startedAt ?? Date()
        let info = pending
        Task {
            let duration = (try? await AVURLAsset(url: url).load(.duration).seconds) ?? 0
            await MainActor.run {
                self.recordingStart = nil
                self.state = self.session.isRunning ? .ready : .off
                guard duration > 0.3 else { try? FileManager.default.removeItem(at: url); return }
                let clip = CourseClip(file: url.lastPathComponent, start: start, duration: duration,
                                      bib: info?.bib, runStart: info?.runStart)
                CourseClipStore.shared.add(clip)
                self.onSaved?(clip)
            }
        }
    }
}

// MARK: - Экран съёмки

/// Полноэкранная камера: выбор спортсмена, время от его старта поверх кадра, запись.
struct CourseCameraView: View {
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var results: ResultsStore
    @EnvironmentObject var roster: RosterStore
    @ObservedObject private var rec = CourseRecorder.shared
    @Environment(\.dismiss) private var dismiss

    @State private var bib: Int?
    @State private var bibText = ""
    @State private var autoStop = true
    @State private var saved: CourseClip?
    @State private var finishWasRunning = false
    @State private var resultCount = 0
    /// Финиш по сети: кто на трассе и результаты — со стартового телефона (свой «На трассе» пуст).
    var remoteCourse: [Starter]? = nil
    var remoteResults: [RaceResult]? = nil

    private var course: [Starter] { remoteCourse ?? session.onCourse }
    private var nextBib: Int? { remoteCourse == nil ? session.nextBib : nil }
    private var resultItems: [RaceResult] { remoteResults.map { $0.sorted { $0.date > $1.date } } ?? results.items }

    private var starter: Starter? { bib.flatMap { b in course.last { $0.bib == b } } }
    private var runStart: Date? { starter.map { $0.crossedAt ?? $0.startedAt } }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if rec.state == .ready || rec.state == .recording {
                CameraPreview(session: rec.session).ignoresSafeArea()
            } else {
                Text(stateText).foregroundStyle(.white).multilineTextAlignment(.center).padding()
            }
            VStack(spacing: 10) {
                topBar
                Spacer()
                if let saved { savedBanner(saved) }
                liveOverlay
                bottomBar
            }
            .padding()
        }
        .statusBarHidden()
        .onAppear {
            // Камера одна: видео финиша на время съёмки трассы выключаем.
            finishWasRunning = FinishVideoRecorder.shared.state == .running
            if finishWasRunning { FinishVideoRecorder.shared.stop() }
            UIDevice.current.beginGeneratingDeviceOrientationNotifications()
            rec.onSaved = { clip in saved = clip }
            rec.start()
            bib = course.last?.bib ?? nextBib
            resultCount = resultItems.count
        }
        .onDisappear {
            rec.finishRecording()
            rec.stop()
            rec.onSaved = nil
            if finishWasRunning { FinishVideoRecorder.shared.start() }
        }
        // Финиш снимаемого спортсмена — через 2 с запись остановится сама.
        .onChange(of: resultItems.count) { n in
            defer { resultCount = n }
            guard autoStop, rec.state == .recording, n > resultCount, let b = bib,
                  resultItems.prefix(n - resultCount).contains(where: { $0.athlete == b }) else { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { rec.finishRecording() }
        }
    }

    private var stateText: String {
        switch rec.state {
        case .noPermission: return "Нет доступа к камере: Настройки iPhone → «СплитТайм SBL» → Камера."
        case .noCamera: return "Камера недоступна."
        default: return "Камера включается…"
        }
    }

    private var topBar: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Button { dismiss() } label: {
                    Image(systemName: "xmark").font(.title3.weight(.bold)).padding(10).background(.ultraThinMaterial, in: Circle())
                }
                Spacer()
                Toggle("Стоп после финиша", isOn: $autoStop)
                    .toggleStyle(.button).font(.caption.weight(.semibold))
                    .tint(autoStop ? Theme.accent : .gray)
            }
            // Кого снимаем: на трассе, следующий, или номер вручную.
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(course.reversed()) { s in chip(s.bib, sub: "на трассе") }
                    if let n = nextBib, !course.contains(where: { $0.bib == n }) { chip(n, sub: "следующий") }
                    TextField("№", text: $bibText)
                        .keyboardType(.numberPad)
                        .frame(width: 60)
                        .padding(8)
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 10))
                        .onChange(of: bibText) { t in if let n = Int(t), (1...999).contains(n) { bib = n } }
                }
            }
        }
        .foregroundStyle(.white)
    }

    private func chip(_ b: Int, sub: String) -> some View {
        Button { bib = b; bibText = "" } label: {
            VStack(spacing: 0) {
                Text(String(format: "%03d", b)).font(.headline.monospacedDigit())
                Text(sub).font(.caption2)
            }
            .padding(.horizontal, 10).padding(.vertical, 6)
            .background(bib == b ? Theme.accent : Color.white.opacity(0.2), in: RoundedRectangle(cornerRadius: 10))
        }
        .foregroundStyle(.white)
    }

    /// То же, что будет поверх ролика: номер, имя, время от старта.
    private var liveOverlay: some View {
        TimelineView(.periodic(from: .now, by: 0.05)) { ctx in
            let fake = CourseClip(file: "", start: ctx.date, duration: 0, bib: bib, runStart: runStart)
            let o = CourseOverlay.make(clip: fake, result: nil, runStart: runStart, wall: ctx.date)
            CourseOverlayLabel(overlay: runStart == nil ? CourseOverlay(title: o.title, clock: "ещё не стартовал", finished: false) : o)
        }
    }

    private var bottomBar: some View {
        HStack {
            Spacer()
            Button {
                if rec.state == .recording { rec.finishRecording() }
                else { saved = nil; rec.record(bib: bib, runStart: runStart) }
            } label: {
                ZStack {
                    Circle().stroke(.white, lineWidth: 4).frame(width: 78, height: 78)
                    if rec.state == .recording {
                        RoundedRectangle(cornerRadius: 6).fill(.red).frame(width: 30, height: 30)
                    } else {
                        Circle().fill(.red).frame(width: 64, height: 64)
                    }
                }
            }
            .disabled(!(rec.state == .ready || rec.state == .recording))
            .accessibilityLabel(rec.state == .recording ? "Остановить запись" : "Начать запись")
            Spacer()
        }
        .overlay(alignment: .leading) {
            if let s = rec.recordingStart {
                TimelineView(.periodic(from: .now, by: 0.5)) { ctx in
                    Text("● " + OnCourseBar.elapsed(ctx.date.timeIntervalSince(s)))
                        .font(.headline.monospacedDigit()).foregroundStyle(.red)
                        .padding(8).background(.ultraThinMaterial, in: Capsule())
                }
            }
        }
    }

    private func savedBanner(_ c: CourseClip) -> some View {
        HStack {
            Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.best)
            Text("Сохранено: \(BibLabel.short(c.bib)), \(String(format: "%.0f", c.duration)) с — в «Видео трассы»")
                .font(.subheadline.weight(.semibold))
        }
        .foregroundStyle(.white)
        .padding(10)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12))
    }
}

/// Плашка поверх кадра.
struct CourseOverlayLabel: View {
    let overlay: CourseOverlay
    var compact = false

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            if !overlay.title.isEmpty {
                Text(overlay.title).font(compact ? .caption.weight(.semibold) : .subheadline.weight(.semibold)).lineLimit(1)
            }
            Text(overlay.clock)
                .font(.system(size: compact ? 26 : 40, weight: .heavy, design: .rounded).monospacedDigit())
                .foregroundStyle(overlay.finished ? Theme.best : .white)
            if let d = overlay.detail { Text(d).font(.caption.monospacedDigit()).lineLimit(1) }
            if let r = overlay.result, !compact { Text(r).font(.caption.weight(.bold)) }
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 10).padding(.vertical, 6)
        .background(Color.black.opacity(0.55), in: RoundedRectangle(cornerRadius: 10))
    }
}

// MARK: - Плеер с надписью поверх кадра

/// AVPlayer + текущая позиция (секунды от начала ролика).
final class ClipPlayerModel: ObservableObject {
    let player: AVPlayer
    @Published var time: Double = 0
    private var observer: Any?

    init(url: URL) {
        player = AVPlayer(url: url)
        player.actionAtItemEnd = .pause
        observer = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 30), queue: .main) { [weak self] t in
            self?.time = t.seconds
        }
    }

    deinit { if let observer { player.removeTimeObserver(observer) } }

    func seek(_ t: Double) {
        let ct = CMTime(seconds: max(0, t), preferredTimescale: 600)
        player.seek(to: ct, toleranceBefore: .zero, toleranceAfter: .zero)
        time = max(0, t)
    }

    func step(_ frames: Int) {
        player.pause()
        player.currentItem?.step(byCount: frames)
    }
}

/// Видеослой без системных кнопок (кнопки свои).
struct PlayerLayerView: UIViewRepresentable {
    let player: AVPlayer
    final class V: UIView {
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        var pl: AVPlayerLayer { layer as! AVPlayerLayer }
    }
    func makeUIView(context: Context) -> V {
        let v = V()
        v.pl.player = player
        v.pl.videoGravity = .resizeAspect
        v.backgroundColor = .black
        return v
    }
    func updateUIView(_ v: V, context: Context) {}
}

/// Ролик с данными поверх кадра: время от старта, отсечки, итог.
struct CourseClipPlayer: View {
    let clip: CourseClip
    @EnvironmentObject var results: ResultsStore
    @StateObject private var model: ClipPlayerModel
    @State private var rate: Float = 1
    @State private var exporting = false
    @State private var exported: ShareItem?
    @State private var exportError: String?
    @Environment(\.dismiss) private var dismiss

    init(clip: CourseClip) {
        self.clip = clip
        _model = StateObject(wrappedValue: ClipPlayerModel(url: CourseClipStore.url(clip)))
    }

    private var result: RaceResult? { CourseClipMatch.result(for: clip, in: results.items) }
    private var runStart: Date? { CourseClipMatch.runStart(clip, result: result) }

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                ZStack(alignment: .bottom) {
                    PlayerLayerView(player: model.player)
                    CourseOverlayLabel(overlay: CourseOverlay.make(clip: clip, result: result, runStart: runStart,
                                                                   wall: clip.start.addingTimeInterval(model.time)))
                        .padding(10)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                PlaybackControls(models: [model], rate: $rate, duration: clip.duration)
                if result == nil {
                    Text(clip.runStart == nil
                         ? "Результат для этого ролика не найден — время показано по часам. Укажите номер спортсмена в списке роликов."
                         : "Результата ещё нет — время идёт от старта, итог появится после финиша.")
                        .font(.caption).foregroundStyle(Theme.secondary).padding(.horizontal)
                }
            }
            .padding(.bottom)
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle(BibLabel.full(clip.bib ?? result?.athlete, result?.name ?? RosterStore.shared.name(clip.bib)))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } }
                ToolbarItem(placement: .navigationBarLeading) {
                    if exporting { ProgressView() } else {
                        Button { Task { await export() } } label: { Label("С временем", systemImage: "square.and.arrow.up") }
                    }
                }
            }
            .sheet(item: $exported) { s in ShareSheet(items: s.items) }
            .alert("Не удалось сохранить ролик", isPresented: Binding(get: { exportError != nil }, set: { if !$0 { exportError = nil } })) {
                Button("OK", role: .cancel) {}
            } message: { Text(exportError ?? "") }
            .onAppear { model.player.playImmediately(atRate: rate) }
            .onDisappear { model.player.pause() }
        }
    }

    private func export() async {
        exporting = true
        defer { exporting = false }
        let r = result, s = runStart, c = clip
        do {
            let url = try await CourseVideoExport.burnIn(clip: c) { wall in
                CourseOverlay.make(clip: c, result: r, runStart: s, wall: wall)
            }
            exported = ShareItem(items: [url])
        } catch {
            exportError = error.localizedDescription
        }
    }
}

/// Общие кнопки: пуск/пауза, скорость, кадр назад/вперёд, ползунок.
struct PlaybackControls: View {
    let models: [ClipPlayerModel]
    @Binding var rate: Float
    let duration: Double
    /// Ползунок двигает все плееры по своему правилу (для сравнения); nil — первый плеер по времени ролика.
    var scrub: ((Double) -> Void)? = nil
    var scrubValue: Double? = nil
    var scrubRange: ClosedRange<Double>? = nil

    @State private var playing = true

    var body: some View {
        VStack(spacing: 8) {
            let range = scrubRange ?? 0...max(duration, 0.1)
            Slider(value: Binding(get: { min(max(scrubValue ?? models.first?.time ?? 0, range.lowerBound), range.upperBound) },
                                  set: { v in
                                      models.forEach { $0.player.pause() }
                                      playing = false
                                      if let scrub { scrub(v) } else { models.first?.seek(v) }
                                  }),
                   in: range)
                .padding(.horizontal)
            HStack(spacing: 8) {
                Button {
                    playing.toggle()
                    models.forEach { playing ? $0.player.playImmediately(atRate: rate) : $0.player.pause() }
                } label: { Image(systemName: playing ? "pause.fill" : "play.fill").frame(width: 28) }
                    .buttonStyle(.borderedProminent).tint(Theme.accent)
                ForEach([Float(0.25), 0.5, 1], id: \.self) { r in
                    Button(r == 1 ? "1×" : String(format: "%.2g×", r)) {
                        rate = r
                        playing = true
                        models.forEach { $0.player.playImmediately(atRate: r) }
                    }
                    .buttonStyle(.bordered)
                    .tint(rate == r ? Theme.accent : .gray)
                }
                Spacer()
                Button { playing = false; models.forEach { $0.step(-1) } } label: { Image(systemName: "backward.frame.fill") }.buttonStyle(.bordered)
                Button { playing = false; models.forEach { $0.step(1) } } label: { Image(systemName: "forward.frame.fill") }.buttonStyle(.bordered)
            }
            .padding(.horizontal)
        }
    }
}

// MARK: - Сохранение ролика с впечатанным временем

enum CourseVideoExport {
    enum ExportError: LocalizedError {
        case noVideo, failed(String)
        var errorDescription: String? {
            switch self {
            case .noVideo: return "В ролике нет видео."
            case .failed(let s): return s
            }
        }
    }

    /// Новый ролик (во временной папке), где поверх каждого кадра впечатана надпись `overlay(момент кадра)`.
    static func burnIn(clip: CourseClip, overlay: @escaping (Date) -> CourseOverlay) async throws -> URL {
        let asset = AVURLAsset(url: CourseClipStore.url(clip))
        guard try await !asset.loadTracks(withMediaType: .video).isEmpty else { throw ExportError.noVideo }
        let start = clip.start
        let composition = try await AVMutableVideoComposition.videoComposition(with: asset) { request in
            let o = overlay(start.addingTimeInterval(request.compositionTime.seconds))
            request.finish(with: stamp(o, on: request.sourceImage), context: nil)
        }
        let out = FileManager.default.temporaryDirectory
            .appendingPathComponent("Заезд \(BibLabel.short(clip.bib)) \(Int(clip.start.timeIntervalSince1970)).mp4")
        try? FileManager.default.removeItem(at: out)
        guard let session = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality) else {
            throw ExportError.failed("Экспорт видео недоступен")
        }
        session.videoComposition = composition
        session.outputURL = out
        session.outputFileType = .mp4
        await withCheckedContinuation { (c: CheckedContinuation<Void, Never>) in session.exportAsynchronously { c.resume() } }
        guard session.status == .completed else {
            throw ExportError.failed(session.error?.localizedDescription ?? "Экспорт прерван")
        }
        return out
    }

    /// Кадр с надписью внизу по центру.
    static func stamp(_ o: CourseOverlay, on frame: CIImage) -> CIImage {
        let extent = frame.extent
        let image = label(o, width: extent.width)
        let x = extent.midX - image.extent.width / 2
        let y = extent.minY + extent.width * 0.025        // у CIImage начало координат внизу
        return image.transformed(by: CGAffineTransform(translationX: x, y: y))
            .composited(over: frame).cropped(to: extent)
    }

    /// Картинка надписи: полупрозрачная плашка и текст (Core Image, без UIKit — работает в фоне).
    static func label(_ o: CourseOverlay, width: CGFloat) -> CIImage {
        let scale = max(1, width / 1080)
        func text(_ s: String, size: CGFloat) -> CIImage? {
            let f = CIFilter(name: "CITextImageGenerator")
            f?.setValue(s, forKey: "inputText")
            f?.setValue("HelveticaNeue-Bold", forKey: "inputFontName")
            f?.setValue(size * scale, forKey: "inputFontSize")
            f?.setValue(1.0, forKey: "inputScaleFactor")
            return f?.outputImage
        }
        let green = CIColor(red: 0.3, green: 0.9, blue: 0.4)
        var lines: [(String, CGFloat, CIColor)] = [(o.clock, 64, o.finished ? green : CIColor.white)]
        if !o.title.isEmpty { lines.insert((o.title, 30, CIColor.white), at: 0) }
        if let d = o.detail { lines.append((d, 24, CIColor.white)) }
        if let r = o.result { lines.append((r, 26, CIColor.white)) }
        var images: [CIImage] = []
        for (s, size, color) in lines {
            guard let t = text(s, size: size) else { continue }
            // Текст генерируется чёрным — красим через матрицу цвета.
            let colored = t.applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputGVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: 0, z: 0, w: 0), "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1),
                "inputBiasVector": CIVector(x: color.red, y: color.green, z: color.blue, w: 0),
            ])
            images.append(colored)
        }
        let pad = 14 * scale, gap = 4 * scale
        let w = (images.map(\.extent.width).max() ?? 0) + pad * 2
        let h = images.map(\.extent.height).reduce(0, +) + gap * CGFloat(max(0, images.count - 1)) + pad * 2
        var canvas = CIImage(color: CIColor(red: 0, green: 0, blue: 0, alpha: 0.55)).cropped(to: CGRect(x: 0, y: 0, width: w, height: h))
        var y = h - pad
        for img in images {
            y -= img.extent.height
            canvas = img.transformed(by: CGAffineTransform(translationX: pad - img.extent.minX, y: y - img.extent.minY))
                .composited(over: canvas)
            y -= gap
        }
        return canvas
    }
}

// MARK: - Сравнение двух заездов

/// Два ролика один под другим. По умолчанию совмещены по времени от старта: в каждый момент оба
/// спортсмена показаны на одной и той же секунде своего заезда — видно, кто где ближе к финишу.
/// «Совместить здесь» — поставить оба ролика на одни ворота и зафиксировать: разница на этих воротах.
struct CourseCompareView: View {
    let a: CourseClip
    let b: CourseClip
    @EnvironmentObject var results: ResultsStore
    @StateObject private var ma: ClipPlayerModel
    @StateObject private var mb: ClipPlayerModel
    @State private var rate: Float = 0.5
    /// Сдвиг: заезд B показан на (время A − offset). 0 — совмещено по старту.
    @State private var offset: Double = 0
    @State private var free = false
    /// Наложение: B поверх A с прозрачностью (камера должна стоять на одном месте).
    @State private var overlayMode = false
    @State private var opacityB: Double = 0.5
    @Environment(\.dismiss) private var dismiss

    init(a: CourseClip, b: CourseClip) {
        self.a = a
        self.b = b
        _ma = StateObject(wrappedValue: ClipPlayerModel(url: CourseClipStore.url(a)))
        _mb = StateObject(wrappedValue: ClipPlayerModel(url: CourseClipStore.url(b)))
    }

    private var ra: RaceResult? { CourseClipMatch.result(for: a, in: results.items) }
    private var rb: RaceResult? { CourseClipMatch.result(for: b, in: results.items) }
    private var sa: Date? { CourseClipMatch.runStart(a, result: ra) }
    private var sb: Date? { CourseClipMatch.runStart(b, result: rb) }

    /// Время от старта в текущем кадре (или от начала ролика, если старт неизвестен).
    private func elapsed(_ clip: CourseClip, _ start: Date?, _ t: Double) -> Double {
        clip.start.addingTimeInterval(t).timeIntervalSince(start ?? clip.start)
    }
    private func clipTime(_ clip: CourseClip, _ start: Date?, elapsed e: Double) -> Double {
        (start ?? clip.start).addingTimeInterval(e).timeIntervalSince(clip.start)
    }

    private var ea: Double { elapsed(a, sa, ma.time) }
    private var eb: Double { elapsed(b, sb, mb.time) }

    var body: some View {
        NavigationStack {
            VStack(spacing: 8) {
                Picker("Вид", selection: $overlayMode) {
                    Text("Одно под другим").tag(false)
                    Text("Наложение").tag(true)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)
                if overlayMode {
                    ZStack {
                        pane(a, ra, sa, ma, color: Theme.accent, tag: "A")
                        pane(b, rb, sb, mb, color: .blue, tag: "B").opacity(opacityB)
                    }
                    HStack {
                        Text("A").font(.caption.weight(.heavy))
                        Slider(value: $opacityB, in: 0...1)
                        Text("B").font(.caption.weight(.heavy))
                    }
                    .padding(.horizontal)
                    Text("Наложение понятно, когда оба заезда сняты с одного места без поворота камеры.")
                        .font(.caption2).foregroundStyle(Theme.secondary)
                } else {
                    pane(a, ra, sa, ma, color: Theme.accent, tag: "A")
                    pane(b, rb, sb, mb, color: .blue, tag: "B")
                }
                gapLine
                PlaybackControls(models: [ma, mb], rate: $rate, duration: max(a.duration, b.duration),
                                 scrub: free ? nil : { e in syncTo(e) },
                                 scrubValue: free ? nil : ea,
                                 scrubRange: free ? nil : scrubRange)
                HStack {
                    Button {
                        offset = ea - eb
                        free = false
                    } label: { Label("Совместить здесь", systemImage: "link") }
                        .buttonStyle(.borderedProminent).tint(Theme.accent)
                    Button {
                        offset = 0
                        free = false
                        syncTo(ea)
                    } label: { Label("По старту", systemImage: "flag") }
                        .buttonStyle(.bordered)
                    Spacer()
                    Toggle("Отдельно", isOn: $free).toggleStyle(.button).buttonStyle(.bordered)
                }
                .font(.subheadline)
                .padding(.horizontal)
            }
            .padding(.bottom, 8)
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Сравнение заездов")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } } }
            .onAppear { syncTo(0); [ma, mb].forEach { $0.player.playImmediately(atRate: rate) } }
            .onDisappear { [ma, mb].forEach { $0.player.pause() } }
        }
    }

    private var scrubRange: ClosedRange<Double> {
        let lo = min(elapsed(a, sa, 0), elapsed(b, sb, 0) + offset)
        let hi = max(elapsed(a, sa, a.duration), elapsed(b, sb, b.duration) + offset)
        return lo...max(hi, lo + 0.1)
    }

    /// Поставить A на `e` секунд от старта, B — на `e − offset`.
    private func syncTo(_ e: Double) {
        ma.seek(clipTime(a, sa, elapsed: e))
        mb.seek(clipTime(b, sb, elapsed: e - offset))
    }

    private func pane(_ c: CourseClip, _ r: RaceResult?, _ s: Date?, _ m: ClipPlayerModel, color: Color, tag: String) -> some View {
        ZStack(alignment: .bottomLeading) {
            PlayerLayerView(player: m.player)
            HStack(alignment: .top, spacing: 6) {
                Text(tag).font(.headline.weight(.heavy)).foregroundStyle(.white)
                    .frame(width: 28, height: 28).background(color, in: RoundedRectangle(cornerRadius: 6))
                CourseOverlayLabel(overlay: CourseOverlay.make(clip: c, result: r, runStart: s, wall: c.start.addingTimeInterval(m.time)),
                                   compact: true)
            }
            .padding(8)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .padding(.horizontal, 8)
    }

    /// Разница: по итогу и в выбранной точке.
    private var gapLine: some View {
        let ta = ra?.seconds, tb = rb?.seconds
        return VStack(spacing: 2) {
            if offset != 0 {
                Text("В выбранной точке: " + gapText(offset))
                    .font(.subheadline.weight(.bold).monospacedDigit())
            }
            if let ta, let tb {
                Text("Итог: " + gapText(ta - tb) + "   (A \(TimeParser.format(ta)) · B \(TimeParser.format(tb)))")
                    .font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
            }
            if sa == nil || sb == nil {
                Text("Для одного из роликов старт неизвестен — совместите вручную кнопкой «Совместить здесь».")
                    .font(.caption).foregroundStyle(Theme.wait)
            }
        }
        .padding(.horizontal)
    }

    /// «A быстрее на 0.42 с» / «B быстрее на …» (разница = A − B).
    private func gapText(_ d: Double) -> String {
        if abs(d) < 0.005 { return "одинаково" }
        return (d < 0 ? "A быстрее на " : "B быстрее на ") + String(format: "%.2f с", abs(d))
    }
}

// MARK: - Список роликов

struct CourseVideosView: View {
    @ObservedObject private var store = CourseClipStore.shared
    @EnvironmentObject var results: ResultsStore
    @State private var playing: CourseClip?
    @State private var selecting = false
    @State private var picked: [UUID] = []
    @State private var compare: ComparePair?
    @State private var camera = false
    @State private var editBib: CourseClip?
    @State private var bibText = ""

    struct ComparePair: Identifiable { let a: CourseClip; let b: CourseClip; var id: String { a.id.uuidString + b.id.uuidString } }

    private static let dayFormat: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "d MMMM, EEEE"
        return f
    }()
    private static let timeFormat: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f
    }()

    struct Day: Identifiable { let id: Date; let clips: [CourseClip] }

    /// Пара роликов одного спортсмена: лучшая попытка и самая свежая из остальных.
    struct AthletePair: Identifiable {
        let bib: Int
        let pair: ComparePair
        let detail: String
        var id: Int { bib }
    }

    private var athletePairs: [AthletePair] {
        let byBib = Dictionary(grouping: store.clips.filter { $0.bib != nil }) { $0.bib! }
        let bounds = results.bounds
        var out: [AthletePair] = []
        for (bib, all) in byBib {
            // Только ролики одной тренировки (09.12.2026): вчерашний склон и сегодняшний не сравниваются.
            // Берётся последняя тренировка спортсмена, где роликов хотя бы два.
            // И один вид гонки: лучшая лыжная попытка не встаёт рядом с челноком.
            struct G: Hashable { let k: TrainingBounds.Key; let mode: String }
            let groups = Dictionary(grouping: all) { G(k: bounds.key($0.start), mode: CourseClipMatch.result(for: $0, in: results.items)?.mode ?? "") }.values
                .filter { $0.count >= 2 }
                .sorted { ($0.map(\.start).max() ?? .distantPast) < ($1.map(\.start).max() ?? .distantPast) }
            guard let clips = groups.last else { continue }
            let sorted = clips.sorted { $0.start < $1.start }
            func time(_ c: CourseClip) -> Double? { CourseClipMatch.result(for: c, in: results.items)?.seconds }
            // Лучшая по времени; если времени нет ни у одной — предпоследняя и последняя.
            let timed = sorted.filter { time($0) != nil }
            let best = timed.min { (time($0) ?? .infinity) < (time($1) ?? .infinity) } ?? sorted[sorted.count - 2]
            guard let other = sorted.last(where: { $0.id != best.id }) else { continue }
            func label(_ c: CourseClip) -> String { time(c).map { TrainingStats.ruSeconds($0) } ?? Self.timeFormat.string(from: c.start) }
            out.append(AthletePair(bib: bib, pair: ComparePair(a: best, b: other),
                                   detail: "A — лучшая \(label(best)) · B — \(label(other)) · роликов \(clips.count)"))
        }
        return out.sorted { $0.bib < $1.bib }
    }

    private var days: [Day] {
        let groups = Dictionary(grouping: store.clips) { Calendar.current.startOfDay(for: $0.start) }
        return groups.keys.sorted(by: >).map { d in Day(id: d, clips: groups[d]!.sorted { $0.start > $1.start }) }
    }

    var body: some View {
        List {
            Section {
                Button { camera = true } label: {
                    Label("Снять заезд", systemImage: "video.fill").font(.headline)
                }
                if store.clips.count >= 2 {
                    Button {
                        selecting.toggle()
                        picked = []
                    } label: {
                        Label(selecting ? "Отменить выбор" : "Сравнить два заезда", systemImage: "rectangle.split.1x2")
                    }
                }
            } footer: {
                Text(selecting
                     ? "Отметьте два ролика — откроется сравнение. Удобно: один спортсмен в разных попытках или двое на одной трассе."
                     : "Снимайте с любой точки трассы: время на видео идёт от старта по хронометражу, на финише — итог. Ролик можно отправить с впечатанным временем.")
            }
            if store.clips.isEmpty {
                Text("Роликов пока нет.").foregroundStyle(Theme.secondary)
            }
            if !selecting, !athletePairs.isEmpty {
                Section {
                    ForEach(athletePairs) { p in
                        Button { compare = p.pair } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(BibLabel.short(p.bib)).font(.headline).foregroundStyle(Theme.text)
                                    Text(p.detail).font(.caption).foregroundStyle(Theme.secondary)
                                }
                                Spacer()
                                Image(systemName: "rectangle.split.1x2").foregroundStyle(Theme.accent)
                            }
                        }
                    }
                } header: {
                    Text("Попытки одного спортсмена")
                } footer: {
                    Text("Лучшая попытка рядом с последней — из одной тренировки (другой день или склон не сравниваются): ролики совмещены по времени от старта. Нужно, чтобы у роликов был указан номер спортсмена.")
                }
            }
            ForEach(days) { day in
                Section(Self.dayFormat.string(from: day.id)) {
                    ForEach(day.clips) { c in row(c) }
                        .onDelete { idx in idx.map { day.clips[$0].id }.forEach(store.delete) }
                }
            }
        }
        .navigationTitle("Видео трассы")
        .navigationBarTitleDisplayMode(.inline)
        .fullScreenCover(isPresented: $camera) { CourseCameraView() }
        .sheet(item: $playing) { CourseClipPlayer(clip: $0) }
        .sheet(item: $compare) { CourseCompareView(a: $0.a, b: $0.b) }
        .alert("Номер спортсмена", isPresented: Binding(get: { editBib != nil }, set: { if !$0 { editBib = nil } })) {
            TextField("Номер", text: $bibText).keyboardType(.numberPad)
            Button("Сохранить") {
                if let c = editBib { store.setBib(c.id, Int(bibText).flatMap { (1...999).contains($0) ? $0 : nil }) }
                editBib = nil
            }
            Button("Отмена", role: .cancel) { editBib = nil }
        } message: { Text("Ролик привяжется к результату этого номера, снятому в то же время.") }
    }

    private func row(_ c: CourseClip) -> some View {
        let r = CourseClipMatch.result(for: c, in: results.items)
        let isPicked = picked.contains(c.id)
        return Button {
            if selecting {
                if isPicked { picked.removeAll { $0 == c.id } } else { picked.append(c.id) }
                if picked.count == 2, let x = store.clips.first(where: { $0.id == picked[0] }),
                   let y = store.clips.first(where: { $0.id == picked[1] }) {
                    compare = ComparePair(a: x, b: y)
                    selecting = false
                    picked = []
                }
            } else {
                playing = c
            }
        } label: {
            HStack(spacing: 12) {
                if selecting {
                    Image(systemName: isPicked ? "checkmark.circle.fill" : "circle").foregroundStyle(Theme.accent)
                }
                ClipThumbnail(clip: c).frame(width: 64, height: 44).clipShape(RoundedRectangle(cornerRadius: 6))
                VStack(alignment: .leading, spacing: 2) {
                    Text(BibLabel.full(c.bib ?? r?.athlete, r?.name ?? RosterStore.shared.name(c.bib))).foregroundStyle(Theme.text)
                    Text(Self.timeFormat.string(from: c.start) + " · \(String(format: "%.0f", c.duration)) с")
                        .font(.caption).foregroundStyle(Theme.secondary)
                }
                Spacer()
                if let r {
                    Text(r.seconds.map { TimeParser.format($0) } ?? r.text).font(.body.monospacedDigit().weight(.semibold))
                        .foregroundStyle(Theme.text)
                } else {
                    Text("без результата").font(.caption).foregroundStyle(Theme.wait)
                }
            }
        }
        .swipeActions(edge: .leading) {
            Button {
                bibText = c.bib.map(String.init) ?? ""
                editBib = c
            } label: { Label("Номер", systemImage: "number") }
            .tint(.blue)
        }
    }
}

/// Кадр из середины ролика для списка.
struct ClipThumbnail: View {
    let clip: CourseClip
    @State private var image: UIImage?

    var body: some View {
        ZStack {
            Color.black
            if let image { Image(uiImage: image).resizable().scaledToFill() }
            else { Image(systemName: "video").foregroundStyle(.white.opacity(0.6)) }
        }
        .task(id: clip.id) {
            let gen = AVAssetImageGenerator(asset: AVURLAsset(url: CourseClipStore.url(clip)))
            gen.appliesPreferredTrackTransform = true
            gen.maximumSize = CGSize(width: 200, height: 200)
            let t = CMTime(seconds: clip.duration / 2, preferredTimescale: 600)
            if let cg = try? await gen.image(at: t).image { image = UIImage(cgImage: cg) }
        }
    }
}
