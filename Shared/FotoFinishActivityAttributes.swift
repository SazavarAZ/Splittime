import ActivityKit
import Foundation

/// Live Activity «СплитТайм SBL»: кто на трассе (с бегущим временем) и последний финиш с местом.
/// Файл общий для приложения и виджета.
@available(iOS 16.1, *)
struct FotoFinishActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        /// «Тренировка · Слалом» или название соревнования.
        var title: String
        var onCourse: Int
        /// Первый на трассе — для бегущего времени.
        var courseBib: Int?
        var courseStart: Date?
        var lastBib: Int?
        var lastName: String?
        /// Время или статус (DNF, DSQ).
        var lastTime: String?
        var lastPlace: Int?
        /// Отставание от лучшего: «+0.42».
        var lastGap: String?
    }
}
