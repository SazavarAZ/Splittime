import UIKit

// Печать результатов узкой лентой (58 или 80 мм) — бумажная копия, как у судейских хронометров.
// Печать идёт через AirPrint: подходит любой принтер, который видит iPhone (в том числе обычный —
// тогда лента печатается полосой на листе). Bluetooth-принтеры чеков с собственным протоколом
// (ESC/POS) не поддерживаются: без проверки на конкретной модели печать была бы ненадёжной.

enum ReceiptPrint {
    enum Width: Int, CaseIterable, Identifiable {
        case mm58 = 58, mm80 = 80
        var id: Int { rawValue }
        /// Ширина ленты в пунктах (1 мм = 72 / 25.4 пт).
        var points: CGFloat { CGFloat(rawValue) * 72 / 25.4 }
        var title: String { "\(rawValue) мм" }
    }

    /// Строки чека: «1  №017 Тестов П.   30.50».
    static func lines(_ items: [RaceResult]) -> [String] {
        FederationProtocol.lines(items).map { l in
            let place = l.place.map { "\($0)." } ?? "—"
            let bib = l.bib.map { String(format: "№%03d", $0) } ?? ""
            return "\(place) \(bib) \(l.name)".trimmingCharacters(in: .whitespaces) + "\t" + l.result
        }
    }

    /// PDF ленты нужной ширины; высота — по числу строк.
    static func pdf(_ items: [RaceResult], title: String, width: Width, date: Date = Date()) -> Data {
        let w = width.points, margin: CGFloat = 6
        let body = lines(items)
        let f = DateFormatter()
        f.locale = Locale(identifier: "ru_RU")
        f.dateFormat = "d MMMM yyyy, HH:mm"
        let fontSize: CGFloat = width == .mm58 ? 8 : 10
        let font = UIFont.monospacedDigitSystemFont(ofSize: fontSize, weight: .regular)
        let bold = UIFont.systemFont(ofSize: fontSize + 2, weight: .bold)
        let lineH = fontSize * 1.45
        let height = margin * 2 + lineH * CGFloat(body.count + 5)
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: w, height: height))
        return renderer.pdfData { ctx in
            ctx.beginPage()
            var y = margin
            func draw(_ s: String, _ font: UIFont, right: String? = nil) {
                (s as NSString).draw(in: CGRect(x: margin, y: y, width: w - margin * 2 - (right == nil ? 0 : 40), height: lineH),
                                     withAttributes: [.font: font])
                if let right {
                    let style = NSMutableParagraphStyle(); style.alignment = .right
                    (right as NSString).draw(in: CGRect(x: margin, y: y, width: w - margin * 2, height: lineH),
                                             withAttributes: [.font: font, .paragraphStyle: style])
                }
                y += lineH
            }
            draw(title, bold)
            draw(f.string(from: date), font)
            draw(String(repeating: "-", count: width == .mm58 ? 32 : 44), font)
            for l in body {
                let parts = l.components(separatedBy: "\t")
                draw(parts[0], font, right: parts.count > 1 ? parts[1] : nil)
            }
            draw(String(repeating: "-", count: width == .mm58 ? 32 : 44), font)
            draw("СплитТайм SBL", font)
        }
    }

    /// Открыть системное окно печати.
    static func print(_ items: [RaceResult], title: String, width: Width) {
        let controller = UIPrintInteractionController.shared
        let info = UIPrintInfo.printInfo()
        info.outputType = .grayscale
        info.jobName = "\(title) — лента \(width.title)"
        controller.printInfo = info
        controller.printingItem = pdf(items, title: title, width: width)
        controller.present(animated: true)
    }
}
