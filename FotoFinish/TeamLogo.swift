import SwiftUI
import PhotosUI

/// Логотип команды для PDF-протоколов и страницы результатов тренировки.
/// Свой логотип хранится файлом в папке приложения; если его нет — встроенный Ski&Board Liberty.
enum TeamLogo {
    static var fileURL: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("team-logo.png")
    }

    static var custom: UIImage? { UIImage(contentsOfFile: fileURL.path) }
    static var image: UIImage? { custom ?? UIImage(named: "Logo") }

    /// Сохранить выбранную картинку: уменьшаем до 600 точек по длинной стороне — этого хватает для печати в шапке.
    @discardableResult
    static func set(_ data: Data) -> Bool {
        guard let src = UIImage(data: data) else { return false }
        let side = max(src.size.width, src.size.height)
        let k = side > 600 ? 600 / side : 1
        let size = CGSize(width: max(1, src.size.width * k), height: max(1, src.size.height * k))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let small = UIGraphicsImageRenderer(size: size, format: format).image { _ in src.draw(in: CGRect(origin: .zero, size: size)) }
        guard let png = small.pngData() else { return false }
        return (try? png.write(to: fileURL, options: .atomic)) != nil
    }

    static func reset() { try? FileManager.default.removeItem(at: fileURL) }

    /// Картинка для вставки прямо в HTML-страницу (страница — один файл, без отдельных картинок).
    static var dataURI: String? {
        guard let png = image?.pngData() else { return nil }
        return "data:image/png;base64," + png.base64EncodedString()
    }
}

/// Строки настроек: выбрать свой логотип или вернуть встроенный.
struct TeamLogoSettings: View {
    @State private var picked: PhotosPickerItem?
    @State private var stamp = 0          // перерисовать после смены файла
    @State private var failed = false

    var body: some View {
        HStack(spacing: 12) {
            if let img = TeamLogo.image {
                Image(uiImage: img).resizable().scaledToFit().frame(width: 56, height: 56)
                    .padding(4).background(Color.white).clipShape(RoundedRectangle(cornerRadius: 8))
                    .id(stamp)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(TeamLogo.custom == nil ? "Логотип: встроенный" : "Логотип: свой").foregroundStyle(Theme.text)
                Text("В PDF-протоколах и на странице результатов тренировки").font(.caption).foregroundStyle(Theme.secondary)
            }
        }
        PhotosPicker(selection: $picked, matching: .images) {
            Label("Выбрать логотип из фото…", systemImage: "photo")
        }
        .onChange(of: picked) { item in
            guard let item else { return }
            Task {
                let data = try? await item.loadTransferable(type: Data.self)
                await MainActor.run {
                    failed = !(data.map { TeamLogo.set($0) } ?? false)
                    stamp += 1
                    picked = nil
                }
            }
        }
        if TeamLogo.custom != nil {
            Button(role: .destructive) { TeamLogo.reset(); stamp += 1 } label: {
                Label("Вернуть встроенный логотип", systemImage: "arrow.uturn.backward")
            }
            .id(stamp)
        }
        if failed {
            Text("Не удалось прочитать картинку — выберите другую.").font(.footnote).foregroundStyle(Theme.wait)
        }
    }
}
