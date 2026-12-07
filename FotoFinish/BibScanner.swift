import AVFoundation
import SwiftUI
import Vision

// Номер спортсмена по камере: телефон на старте смотрит на нагрудный номер, Vision читает цифры,
// номер из списка спортсменов подставляется в стартовый блок. Чтобы случайная цифра с фона
// не попала в старт, номер нужно увидеть несколько раз подряд, а поставить — кнопкой.

enum BibRecognition {
    /// Номера из распознанных строк: числа 1–999 отдельными «словами» («№ 17», «017», «17»).
    static func numbers(in strings: [String]) -> [Int] {
        var out: [Int] = []
        for s in strings {
            for token in s.split(whereSeparator: { !$0.isNumber }) where token.count <= 3 {
                if let n = Int(token), (1...999).contains(n) { out.append(n) }
            }
        }
        return out
    }

    /// Какой номер выбрать в кадре: номер из списка спортсменов важнее; среди равных — больший
    /// по площади текст (идёт первым — распознаватель отдаёт строки по убыванию размера).
    static func pick(_ numbers: [Int], known: Set<Int>) -> Int? {
        if !known.isEmpty, let k = numbers.first(where: { known.contains($0) }) { return k }
        return known.isEmpty ? numbers.first : nil
    }
}

/// Подтверждение «устойчивости»: номер засчитывается, когда виден в `need` кадрах подряд.
struct StableReading {
    var need = 3
    private(set) var value: Int?
    private(set) var count = 0

    mutating func feed(_ n: Int?) -> Int? {
        guard let n else { count = 0; value = nil; return nil }
        if n == value { count += 1 } else { value = n; count = 1 }
        return count >= need ? n : nil
    }
}

/// Камера и распознавание вне главного потока.
final class BibScannerModel: NSObject, ObservableObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    @Published var seen: Int?
    @Published var stable: Int?
    @Published var denied = false
    let session = AVCaptureSession()
    var known: Set<Int> = []
    private let queue = DispatchQueue(label: "bib.scanner")
    private var lastRun = Date.distantPast
    private var reading = StableReading()

    func start() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: configure()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { ok in
                DispatchQueue.main.async { ok ? self.configure() : (self.denied = true) }
            }
        default: denied = true
        }
    }

    func stop() { queue.async { if self.session.isRunning { self.session.stopRunning() } } }

    private func configure() {
        queue.async {
            guard self.session.inputs.isEmpty,
                  let cam = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back),
                  let input = try? AVCaptureDeviceInput(device: cam) else {
                if !self.session.isRunning { self.session.startRunning() }
                return
            }
            self.session.beginConfiguration()
            self.session.sessionPreset = .hd1280x720
            if self.session.canAddInput(input) { self.session.addInput(input) }
            let out = AVCaptureVideoDataOutput()
            out.alwaysDiscardsLateVideoFrames = true
            out.setSampleBufferDelegate(self, queue: self.queue)
            if self.session.canAddOutput(out) { self.session.addOutput(out) }
            self.session.commitConfiguration()
            self.session.startRunning()
        }
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        // Распознавание 3–4 раза в секунду: хватает и не греет телефон.
        guard Date().timeIntervalSince(lastRun) > 0.25, let pixels = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        lastRun = Date()
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = false
        request.minimumTextHeight = 0.05
        try? VNImageRequestHandler(cvPixelBuffer: pixels, orientation: .right).perform([request])
        let lines = (request.results ?? [])
            .sorted { $0.boundingBox.width * $0.boundingBox.height > $1.boundingBox.width * $1.boundingBox.height }
            .compactMap { $0.topCandidates(1).first?.string }
        let n = BibRecognition.pick(BibRecognition.numbers(in: lines), known: known)
        let ok = reading.feed(n)
        DispatchQueue.main.async {
            self.seen = n
            if let ok { self.stable = ok }
        }
    }
}

private struct BibCameraPreview: UIViewRepresentable {
    let session: AVCaptureSession
    func makeUIView(context: Context) -> PreviewView {
        let v = PreviewView()
        v.layer.session = session
        v.layer.videoGravity = .resizeAspectFill
        return v
    }
    func updateUIView(_ uiView: PreviewView, context: Context) {}
    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        override var layer: AVCaptureVideoPreviewLayer { super.layer as! AVCaptureVideoPreviewLayer }
    }
}

/// Экран «Номер по камере»: наведите на нагрудный номер, нажмите «Поставить».
struct BibScannerView: View {
    let known: Set<Int>
    let name: (Int) -> String?
    let onPick: (Int) -> Void
    @Environment(\.dismiss) private var dismiss
    @StateObject private var model = BibScannerModel()

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                BibCameraPreview(session: model.session).ignoresSafeArea()
                RoundedRectangle(cornerRadius: 18).stroke(.white.opacity(0.8), lineWidth: 3)
                    .frame(width: 260, height: 180)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .allowsHitTesting(false)
                VStack(spacing: 10) {
                    if model.denied {
                        Text("Нет доступа к камере. Разрешите: Настройки → СплитТайм SBL → Камера.")
                            .multilineTextAlignment(.center)
                    } else if let n = model.stable {
                        Text(String(format: "№ %03d", n)).font(Theme.digits(64))
                        if let nm = name(n) { Text(nm).font(.title3.weight(.semibold)) }
                        BigButton(title: "Поставить  № \(String(format: "%03d", n))", subtitle: "в стартовый блок",
                                  systemImage: "checkmark.circle.fill", color: Theme.accent) {
                            Haptics.tap(); onPick(n); dismiss()
                        }
                    } else {
                        Text(model.seen.map { "Вижу № \($0)…" } ?? "Наведите рамку на нагрудный номер")
                            .font(.headline)
                        if !known.isEmpty {
                            Text("Узнаются только номера из списка спортсменов").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
                .padding(18)
                .frame(maxWidth: .infinity)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
                .padding()
            }
            .navigationTitle("Номер по камере")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } } }
        }
        .onAppear { model.known = known; model.start() }
        .onDisappear { model.stop() }
    }
}
