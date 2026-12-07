import SwiftUI
import AVFoundation
import AVKit

/// Где стоит этот телефон: на старте (номера, «СТАРТ») или на финише (табло, видео финиша).
enum PhonePlace: String, CaseIterable, Identifiable {
    case start, finish
    var id: String { rawValue }
    var title: String { self == .start ? "На старте" : "На финише" }
}

/// Видео финиша (включается кнопкой): камера пишет без остановки короткими кусками по 2 с (хранятся последние ~12 с).
/// Когда приходит финиш, из кусков вокруг него собирается ролик «за 3 с до — 2 с после»
/// и привязывается к результату — для разбора спорных случаев. Время заезда впечатано внизу каждого кадра.
/// `@unchecked Sendable`: всё изменяемое состояние трогается только на своей очереди `queue`, а `@Published` — на главной;
/// так Swift не ругается на захват `self` в замыканиях очереди и `Task` (предупреждение Xcode 07.12.2026).
final class FinishVideoRecorder: NSObject, ObservableObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    static let shared = FinishVideoRecorder()

    static let preRoll: TimeInterval = 3
    static let postRoll: TimeInterval = 2
    private static let segmentLength: TimeInterval = 2
    private static let keepSegments: TimeInterval = 14

    enum State: Equatable { case off, noPermission, noCamera, running }
    @Published private(set) var state: State = .off
    @Published private(set) var lastSaved: Date?

    let session = AVCaptureSession()
    private let queue = DispatchQueue(label: "finish.video")
    private var configured = false

    // Куски видео: файл, начало и конец по часам телефона.
    private struct Segment { let url: URL; let start: Date; var end: Date; var done: Bool }
    private var segments: [Segment] = []          // только на queue
    private var writer: AVAssetWriter?
    private var input: AVAssetWriterInput?
    private var writerStart: Date?
    private var pinned = 0                         // идёт сборка ролика — старые куски не удалять

    static var directory: URL {
        let d = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("FinishVideos", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }
    private static var tempDirectory: URL {
        let d = FileManager.default.temporaryDirectory.appendingPathComponent("finish-segments", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    static func url(for file: String) -> URL { directory.appendingPathComponent(file) }

    // MARK: Включение

    func start() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: queue.async { self.startSession() }
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { ok in
                if ok { self.queue.async { self.startSession() } }
                else { DispatchQueue.main.async { self.state = .noPermission } }
            }
        default: state = .noPermission
        }
    }

    func stop() {
        queue.async {
            if self.session.isRunning { self.session.stopRunning() }
            self.closeWriter()
            DispatchQueue.main.async { self.state = .off }
        }
    }

    private func startSession() {
        if !configured {
            guard let camera = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back),
                  let camInput = try? AVCaptureDeviceInput(device: camera) else {
                DispatchQueue.main.async { self.state = .noCamera }
                return
            }
            session.beginConfiguration()
            session.sessionPreset = .hd1280x720
            if session.canAddInput(camInput) { session.addInput(camInput) }
            let output = AVCaptureVideoDataOutput()
            output.alwaysDiscardsLateVideoFrames = true
            output.setSampleBufferDelegate(self, queue: queue)
            if session.canAddOutput(output) { session.addOutput(output) }
            if let c = output.connection(with: .video) {                // телефон держат вертикально
                if #available(iOS 17.0, *) { if c.isVideoRotationAngleSupported(90) { c.videoRotationAngle = 90 } }
                else if c.isVideoOrientationSupported { c.videoOrientation = .portrait }
            }
            session.commitConfiguration()
            Self.setFrameRate(60, camera)                              // 60 кадров — точнее видно касание линии
            try? FileManager.default.removeItem(at: Self.tempDirectory)
            configured = true
        }
        if !session.isRunning { session.startRunning() }
        DispatchQueue.main.async { self.state = .running }
    }

    private static func setFrameRate(_ fps: Double, _ device: AVCaptureDevice) {
        guard let range = device.activeFormat.videoSupportedFrameRateRanges.first(where: { $0.maxFrameRate >= fps }),
              (try? device.lockForConfiguration()) != nil else { return }
        let d = CMTime(value: 1, timescale: CMTimeScale(min(fps, range.maxFrameRate)))
        device.activeVideoMinFrameDuration = d
        device.activeVideoMaxFrameDuration = d
        device.unlockForConfiguration()
    }

    // MARK: Запись кусками

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        // Момент съёмки кадра, а не его прихода сюда: иначе время на ролике отстаёт на задержку обработки.
        let age = session.synchronizationClockTime - CMSampleBufferGetPresentationTimeStamp(sampleBuffer)
        let now = Date().addingTimeInterval(-max(0, min(1, age.seconds.isFinite ? age.seconds : 0)))
        if writer == nil || now.timeIntervalSince(writerStart ?? now) >= Self.segmentLength {
            closeWriter()
            openWriter(sampleBuffer, at: now)
        }
        guard let input, input.isReadyForMoreMediaData else { return }
        input.append(sampleBuffer)
        if let i = segments.indices.last { segments[i].end = now }
    }

    private func openWriter(_ sample: CMSampleBuffer, at now: Date) {
        let url = Self.tempDirectory.appendingPathComponent("seg-\(Int(now.timeIntervalSince1970 * 1000)).mp4")
        guard let w = try? AVAssetWriter(outputURL: url, fileType: .mp4),
              let format = CMSampleBufferGetFormatDescription(sample) else { return }
        let dims = CMVideoFormatDescriptionGetDimensions(format)
        let settings: [String: Any] = [AVVideoCodecKey: AVVideoCodecType.h264,
                                       AVVideoWidthKey: Int(dims.width), AVVideoHeightKey: Int(dims.height)]
        let inp = AVAssetWriterInput(mediaType: .video, outputSettings: settings)
        inp.expectsMediaDataInRealTime = true
        guard w.canAdd(inp) else { return }
        w.add(inp)
        w.startWriting()
        w.startSession(atSourceTime: CMSampleBufferGetPresentationTimeStamp(sample))
        writer = w
        input = inp
        writerStart = now
        segments.append(Segment(url: url, start: now, end: now, done: false))
        pruneSegments(now: now)
    }

    private func closeWriter() {
        guard let w = writer else { return }
        input?.markAsFinished()
        let url = w.outputURL
        w.finishWriting { [weak self] in
            self?.queue.async {
                if let i = self?.segments.firstIndex(where: { $0.url == url }) { self?.segments[i].done = true }
            }
        }
        writer = nil
        input = nil
    }

    private func pruneSegments(now: Date) {
        guard pinned == 0 else { return }
        while let first = segments.first, first.done, now.timeIntervalSince(first.end) > Self.keepSegments {
            try? FileManager.default.removeItem(at: first.url)
            segments.removeFirst()
        }
    }

    // MARK: Ролик вокруг финиша

    /// Финиш в момент `date` со временем заезда `total`: через postRoll (+ время на закрытие куска) собрать ролик
    /// и вызвать `done` с именем файла.
    func captureFinish(at date: Date = Date(), total: Double?, name: String, done: @escaping (String) -> Void) {
        guard state == .running else { return }
        queue.async { self.pinned += 1 }
        queue.asyncAfter(deadline: .now() + Self.postRoll + 0.3) {
            self.closeWriter()   // текущий кусок с «после финиша» — дописать
            self.queue.asyncAfter(deadline: .now() + 1.0) { self.export(at: date, total: total, name: name, done: done) }
        }
    }

    private func export(at date: Date, total: Double?, name: String, done: @escaping (String) -> Void) {
        let from = date.addingTimeInterval(-Self.preRoll), to = date.addingTimeInterval(Self.postRoll)
        let parts = segments.filter { $0.done && $0.end > from && $0.start < to }
        guard !parts.isEmpty else { pinned -= 1; return }
        Task {
            let file = await Self.compose(parts.map { ($0.url, $0.start) }, from: from, to: to, name: name) {
                FinishVideoClock.overlay(total: total, finish: date, wall: $0)
            }
            queue.async {
                self.pinned -= 1
                if let file { DispatchQueue.main.async { self.lastSaved = Date(); done(file) } }
            }
        }
    }

    /// Склеить нужные отрезки кусков в один ролик и впечатать внизу время заезда.
    static func compose(_ parts: [(URL, Date)], from: Date, to: Date, name: String,
                        overlay: @escaping (Date) -> CourseOverlay) async -> String? {
        let composition = AVMutableComposition()
        guard let track = composition.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid) else { return nil }
        var cursor = CMTime.zero
        // Между кусками теряется кадр-другой: для каждого отрезка помним, какому моменту он соответствует.
        var pieces: [(at: Double, wall: Date)] = []
        for (url, start) in parts {
            let asset = AVURLAsset(url: url)
            guard let src = try? await asset.loadTracks(withMediaType: .video).first,
                  let full = try? await src.load(.timeRange) else { continue }
            let a = max(0, from.timeIntervalSince(start)), b = min(full.duration.seconds, to.timeIntervalSince(start))
            guard b > a else { continue }
            let range = CMTimeRange(start: CMTime(seconds: a, preferredTimescale: 600),
                                    end: CMTime(seconds: b, preferredTimescale: 600))
            if cursor == .zero, let t = try? await src.load(.preferredTransform) { track.preferredTransform = t }
            guard (try? track.insertTimeRange(range, of: src, at: cursor)) != nil else { continue }
            pieces.append((cursor.seconds, start.addingTimeInterval(a)))
            cursor = cursor + range.duration
        }
        let file = name + ".mp4"
        let out = url(for: file)
        try? FileManager.default.removeItem(at: out)
        guard cursor > .zero else { return nil }
        let timeline = pieces
        let video = try? await AVMutableVideoComposition.videoComposition(with: composition) { request in
            let t = request.compositionTime.seconds
            let piece = timeline.last { $0.at <= t + 0.0005 } ?? timeline[0]
            let image = CourseVideoExport.stamp(overlay(piece.wall.addingTimeInterval(t - piece.at)), on: request.sourceImage)
            request.finish(with: image, context: nil)
        }
        if let video, await run(composition, AVAssetExportPresetHighestQuality, video, to: out) { return file }
        // Впечатать не вышло (приложение свернули, не хватило памяти) — ролик без времени лучше, чем никакого.
        return await run(composition, AVAssetExportPresetPassthrough, nil, to: out) ? file : nil
    }

    private static func run(_ asset: AVAsset, _ preset: String, _ video: AVVideoComposition?, to out: URL) async -> Bool {
        try? FileManager.default.removeItem(at: out)
        guard let session = AVAssetExportSession(asset: asset, presetName: preset) else { return false }
        session.videoComposition = video
        session.outputURL = out
        session.outputFileType = .mp4
        await withCheckedContinuation { (c: CheckedContinuation<Void, Never>) in
            session.exportAsynchronously { c.resume() }
        }
        return session.status == .completed
    }
}

private extension AVCaptureSession {
    /// Сейчас по тем часам, которыми помечены кадры камеры.
    var synchronizationClockTime: CMTime { CMClockGetTime(synchronizationClock ?? CMClockGetHostTimeClock()) }
}

/// Время внизу ролика и предпросмотра.
enum FinishVideoClock {
    /// Ролик: до финиша идёт время заезда, с финиша стоит итог. Отсчёт — от прихода финиша: в этот момент на ролике ровно итог.
    static func overlay(total: Double?, finish: Date, wall: Date) -> CourseOverlay {
        guard let total, total > 0 else {
            return CourseOverlay(title: "", clock: CourseOverlay.clockTime(wall), finished: false)
        }
        let e = total + wall.timeIntervalSince(finish)
        if wall >= finish { return CourseOverlay(title: "", clock: TimeParser.format(total), finished: true) }
        return CourseOverlay(title: "", clock: e >= 60 ? TimeParser.format(e) : String(format: "%.2f", max(0, e)), finished: false)
    }

    /// Столько секунд после финиша на предпросмотре стоит итог.
    static let holdResult: TimeInterval = 4

    /// Предпросмотр: только что финишировавший — итог; иначе ближайший к финишу на трассе — его время от старта
    /// (те же часы, что в полосе «На трассе»).
    static func live(now: Date, onCourse: [Starter], nextFinisher: Int?, last: RaceResult?) -> CourseOverlay? {
        if let last, let s = last.seconds, case let dt = now.timeIntervalSince(last.date), dt >= 0, dt < holdResult {
            return CourseOverlay(title: BibLabel.full(last.athlete, last.name), clock: TimeParser.format(s), finished: true)
        }
        guard let starter = onCourse.first(where: { $0.bib == nextFinisher }) ?? onCourse.first else { return nil }
        let e = max(0, now.timeIntervalSince(starter.crossedAt ?? starter.startedAt))
        return CourseOverlay(title: BibLabel.full(starter.bib, RosterStore.shared.name(starter.bib)),
                             clock: e >= 60 ? TimeParser.format(e) : String(format: "%.2f", e), finished: false)
    }
}

// MARK: - Предпросмотр камеры

struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession

    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var preview: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }

    func makeUIView(context: Context) -> PreviewView {
        let v = PreviewView()
        v.preview.session = session
        v.preview.videoGravity = .resizeAspectFill
        return v
    }

    func updateUIView(_ v: PreviewView, context: Context) {}
}

/// Плашка «Видео финиша» на главном экране (телефон на финише). Камера включается только кнопкой.
struct FinishCameraCard: View {
    @EnvironmentObject var session: RaceSession
    @EnvironmentObject var results: ResultsStore
    @ObservedObject var recorder = FinishVideoRecorder.shared

    var body: some View {
        Card(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    SectionLabel("Видео финиша", color: Theme.accent)
                    Spacer()
                    Text(statusText).font(.caption.weight(.semibold))
                        .foregroundStyle(recorder.state == .running ? Theme.best : Theme.worst)
                }
                if recorder.state == .off || recorder.state == .noPermission {
                    Button { recorder.start() } label: {
                        Label("Включить видео финиша", systemImage: "video.fill")
                            .font(.headline).frame(maxWidth: .infinity, minHeight: 44)
                    }
                    .buttonStyle(.borderedProminent).tint(Theme.accent)
                    .accessibilityIdentifier("finishVideoOn")
                } else if recorder.state == .running {
                    CameraPreview(session: recorder.session)
                        .frame(height: 260)
                        .overlay(alignment: .bottom) { liveClock.padding(8) }
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    Text("Наведите камеру на линию финиша. Вокруг каждого финиша сохраняется ролик: \(Int(FinishVideoRecorder.preRoll)) с до и \(Int(FinishVideoRecorder.postRoll)) с после, внизу — время заезда. Смотреть — в протоколе, значок камеры у результата.")
                        .font(.caption2).foregroundStyle(Theme.secondary)
                    Button { recorder.stop() } label: {
                        Label("Выключить видео", systemImage: "video.slash.fill").frame(maxWidth: .infinity, minHeight: 36)
                    }
                    .buttonStyle(.bordered).tint(Theme.worst)
                }
                if recorder.state == .noPermission {
                    Text("Нет доступа к камере: Настройки iPhone → «СплитТайм SBL» → Камера.")
                        .font(.caption).foregroundStyle(Theme.secondary)
                }
            }
        }
    }

    /// Время заезда внизу кадра — всегда, пока камера включена.
    private var liveClock: some View {
        TimelineView(.periodic(from: .now, by: 0.05)) { ctx in
            if let o = FinishVideoClock.live(now: ctx.date, onCourse: session.onCourse,
                                             nextFinisher: session.nextFinisher, last: results.items.first) {
                CourseOverlayLabel(overlay: o)
            } else {
                CourseOverlayLabel(overlay: CourseOverlay(title: "На трассе никого", clock: "0.00", finished: false))
            }
        }
    }

    private var statusText: String {
        switch recorder.state {
        case .running: return "● запись"
        case .off: return "выключено"
        case .noPermission: return "нет доступа"
        case .noCamera: return "нет камеры"
        }
    }
}

// MARK: - Просмотр ролика

/// Время заезда на кадре ролика финиша: финиш (приход строки датчика) — на `preRoll`-й секунде ролика.
enum FinishFrameClock {
    static func raceTime(clipTime: Double, total: Double, preRoll: Double = FinishVideoRecorder.preRoll) -> Double {
        total + (clipTime - preRoll)
    }
}

/// Покадровый фото-финиш: прокрутка, шаг по кадрам, линия финиша и время заезда на кадре.
struct FinishVideoPlayer: View {
    let url: URL
    let title: String
    /// Итог датчика, секунды: по нему считается время заезда на каждом кадре.
    var total: Double? = nil
    @State private var player: AVPlayer?
    @State private var rate: Float = 0.25
    @State private var current: Double = 0
    @State private var duration: Double = 0
    @State private var lineX: CGFloat = 0.5
    @State private var marked: Double?
    @State private var observer: Any?
    @Environment(\.dismiss) private var dismiss

    private var frameRace: Double? { total.map { FinishFrameClock.raceTime(clipTime: current, total: $0) } }

    var body: some View {
        NavigationStack {
            VStack(spacing: 10) {
                if let player {
                    GeometryReader { geo in
                        ZStack(alignment: .topLeading) {
                            PlayerLayerView(player: player)
                            Rectangle().fill(Color.red).frame(width: 2)
                                .position(x: lineX * geo.size.width, y: geo.size.height / 2)
                                .frame(height: geo.size.height)
                            Color.clear.contentShape(Rectangle())
                                .gesture(DragGesture(minimumDistance: 0).onChanged { lineX = min(max($0.location.x / geo.size.width, 0), 1) })
                        }
                    }
                    .background(Color.black)
                }
                VStack(spacing: 4) {
                    Text(frameRace.map { "Кадр: \(TimeParser.format(max(0, $0)))" } ?? String(format: "Кадр: %.3f с ролика", current))
                        .font(Theme.digits(30))
                    if let total, let r = frameRace {
                        Text("до итога датчика \(TimeParser.formatGap(r - total))").font(.caption.monospacedDigit()).foregroundStyle(Theme.secondary)
                    }
                    if let marked, let total {
                        Text("Финиш по кадру: \(TimeParser.format(marked)) · датчик: \(TimeParser.format(total)) · разница \(TimeParser.formatGap(marked - total))")
                            .font(.footnote.monospacedDigit()).foregroundStyle(Theme.accent)
                    }
                }
                Slider(value: Binding(get: { current }, set: { seek($0) }), in: 0...max(duration, 0.1))
                    .padding(.horizontal)
                HStack(spacing: 8) {
                    ForEach([Float(0.1), 0.25, 1], id: \.self) { r in
                        Button(r == 1 ? "1×" : String(format: "%.2g×", r)) { rate = r; player?.playImmediately(atRate: r) }
                            .buttonStyle(.bordered).tint(rate == r ? Theme.accent : .gray)
                    }
                    Button { player?.pause() } label: { Image(systemName: "pause.fill") }.buttonStyle(.bordered)
                    Spacer()
                    Button { step(-1) } label: { Image(systemName: "backward.frame.fill") }.buttonStyle(.bordered)
                    Button { step(1) } label: { Image(systemName: "forward.frame.fill") }.buttonStyle(.bordered)
                }
                .padding(.horizontal)
                if total != nil {
                    Button { marked = frameRace } label: {
                        Label("Финиш на этом кадре", systemImage: "flag.checkered").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent).tint(Theme.accent).padding(.horizontal)
                }
                Text("Красную линию поставьте на линию финиша, кадрами подведите спортсмена к линии. Время кадра — от итога датчика (финиш на \(Int(FinishVideoRecorder.preRoll))-й секунде ролика), точность — кадр (1/60 с) плюс задержка доставки строки.")
                    .font(.caption).foregroundStyle(Theme.secondary).padding(.horizontal)
            }
            .padding(.bottom)
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } }
                ToolbarItem(placement: .navigationBarLeading) { ShareLink(item: url) }
            }
            .onAppear {
                let p = AVPlayer(url: url)
                player = p
                observer = p.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 60), queue: .main) { t in
                    current = t.seconds
                    if let d = p.currentItem?.duration.seconds, d.isFinite { duration = d }
                }
                p.playImmediately(atRate: rate)
            }
            .onDisappear {
                player?.pause()
                if let observer { player?.removeTimeObserver(observer) }
            }
        }
    }

    private func seek(_ t: Double) {
        player?.pause()
        current = t
        player?.seek(to: CMTime(seconds: t, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
    }

    private func step(_ frames: Int) {
        player?.pause()
        player?.currentItem?.step(byCount: frames)
    }
}
