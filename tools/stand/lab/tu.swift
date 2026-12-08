import Foundation
// Аудит: имена с эмодзи, 200 знаков, пустые; «nan», «inf», отрицательное время — протокол, места и выгрузка не падают.
struct SM: RandomNumberGenerator { var x: UInt64; mutating func next() -> UInt64 { x &+= 0x9E3779B97F4A7C15; var z = x; z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9; z = (z ^ (z >> 27)) &* 0x94D049BB133111EB; return z ^ (z >> 31) } }
var g = SM(x: 5); func r(_ n: Int) -> Int { Int.random(in: 0..<n, using: &g) }
let names = ["", " ", "Ёлкин-Щукин Ъ", "🎿🏂👍", String(repeating: "Я", count: 200), "O'Brien; =SUM(A1)", "\"кавычки\"", "<b>&amp;</b>", "\u{0}\t\n"]
let texts = ["31.48", "nan", "inf", "-5", "0", "86399.99", "86400", "DNF", "DSQ", "1:02,50", "", "99999999999999999999:00.50"]
var bad = 0
for k in 0..<3000 {
    var items: [RaceResult] = []
    for i in 0..<(1 + r(30)) {
        var x = RaceResult(date: Date().addingTimeInterval(Double(i)), athlete: r(4) == 0 ? nil : 1 + r(20), mode: "Лыжи", text: texts[r(texts.count)])
        x.info = Athlete(bib: x.athlete ?? 0, lastName: names[r(names.count)], firstName: names[r(names.count)], birthYear: 1990 + r(30), gender: r(2) == 0 ? .male : .female)
        items.append(x)
    }
    for fis in [true, false] {
        let s = TrainingStats(items, fis: fis)
        for a in s.athletes { for t in a.times where !t.isFinite || t < 0 { bad += 1; if bad < 4 { print("НАРУШЕНИЕ: время \(t) в статистике") } } }
        for gr in [ProtocolGrouping.group, .age, .bib] { let t = ProtocolTable(s, bySum: r(2) == 0, fis: fis, grouping: gr)
            for row in t.groups.flatMap(\.rows) { if let b = row.best, !b.isFinite { bad += 1 } } }
    }
    _ = k
}
print("имена и мусорные времена в протоколе: 3000 протоколов, нарушений \(bad)")
