import Foundation
import Network
import SwiftUI
import UIKit
import CoreImage.CIFilterBuiltins

/// Страница живых результатов для родителей и тренеров: телефон судьи раздаёт её в локальной сети
/// (Wi-Fi или режим модема), открывается по QR-коду, обновляется сама каждые 2 секунды. Интернет не нужен.
/// Через интернет — PDF-протокол на Яндекс Диске по постоянной ссылке.
struct LiveSnapshot: Codable, Equatable {
    struct Table: Codable, Equatable {
        var title: String
        var columns: [String]
        var rows: [[String]]
    }

    var title: String
    var subtitle: String
    var updated: String
    var tables: [Table]
    /// Карточки спортсменов для «Мой ребёнок»: лучшее, последнее, место, прогресс за сезон.
    var athletes: [LiveAthlete]? = nil

    static let empty = LiveSnapshot(title: "СплитТайм SBL", subtitle: "Результатов пока нет", updated: "", tables: [])

    private static func clock(_ d: Date) -> String {
        let f = DateFormatter()
        f.dateFormat = "HH:mm:ss"
        return f.string(from: d)
    }

    private static func bib(_ b: Int?) -> String { b.map { String(format: "%03d", $0) } ?? "—" }

    /// Что сейчас на странице: идущее соревнование (и сетка на вылет, если построена) или тренировка.
    /// Пометки под заголовком страницы родителей (аудит 08.12.2026): результаты на странице — предварительные,
    /// итог объявляет судья; время датчика с поправкой хода часов расходится с его экраном (30,00 → 29,91).
    static func notes(competition: Bool, ppm: Double) -> String {
        var parts = [competition ? "Результаты предварительные — итоги объявит судья" : "Результаты предварительные"]
        if let p = correctionPercent(ppm) { parts.append("время с поправкой хода часов датчика (\(p) %), на экране датчика — без неё") }
        return parts.joined(separator: " · ")
    }

    /// Поправка хода часов в процентах со знаком: 2680 ppm → «−0,27». nil — поправки нет.
    static func correctionPercent(_ ppm: Double) -> String? {
        guard ppm != 0 else { return nil }
        return String(format: "%+.2f", -ppm / 10_000).replacingOccurrences(of: ".", with: ",").replacingOccurrences(of: "-", with: "−")
    }

    static func make(items: [RaceResult], boardItems: [RaceResult], competition: Competition?, bracket: Bracket?,
                     onCourse: [Starter], name: (Int) -> String?, now: Date = Date(),
                     ppm: Double = ClockCorrection.ppm, bounds: TrainingBounds = .none) -> LiveSnapshot {
        var tables: [Table] = []
        if let b = bracket { tables += bracketTables(b, name: name) }
        if !onCourse.isEmpty {
            tables.append(Table(title: "На трассе · \(onCourse.count)", columns: ["№", "Спортсмен", "В пути"],
                                rows: onCourse.map { s in
                                    let started = s.crossedAt ?? s.startedAt
                                    return [bib(s.bib), name(s.bib) ?? "", s.crossedAt == nil ? "ждёт старта"
                                            : TimeParser.format(now.timeIntervalSince(started))]
                                }))
        }
        if let c = competition {
            let mine = items.filter { $0.competition == c.id }
            tables += competitionTables(c, results: mine, onCourse: onCourse.map(\.bib), name: name)
            let df = DateFormatter()
            df.locale = Locale(identifier: "ru_RU")
            df.dateFormat = "d MMMM yyyy"
            return LiveSnapshot(title: c.name,
                                subtitle: "\(df.string(from: c.date)) · попытка \(c.run) из \(c.attempts) · " + notes(competition: true, ppm: ppm),
                                updated: clock(now), tables: tables,
                                athletes: LiveAthlete.build(current: mine, all: items, onCourse: onCourse, name: name, bounds: bounds))
        }
        // Демо с настоящими не смешивается (09.12.2026): есть настоящие — родители видят только их.
        let board = RaceResult.withoutDemoIfReal(boardItems)
        tables += trainingTables(board, now: now)
        return LiveSnapshot(title: bracket != nil ? "Сетка на вылет" : "Тренировка",
                            subtitle: "Результатов: \(board.count) · " + notes(competition: false, ppm: ppm),
                            updated: clock(now), tables: tables,
                            athletes: LiveAthlete.build(current: board, all: items, onCourse: onCourse, name: name, bounds: bounds))
    }

    /// Тренировка: лучшее время каждого спортсмена и последние результаты.
    /// «Лучшее время» — своя таблица на каждый вид гонки (09.12.2026): лыжи, челнок и сноуборд не ранжируются вместе.
    static func trainingTables(_ items: [RaceResult], now: Date) -> [Table] {
        var modes: [String] = []
        for r in items where !modes.contains(r.mode) { modes.append(r.mode) }
        var tables: [Table] = []
        for mode in modes {
            let s = TrainingStats(items.filter { $0.mode == mode })
            let ranked = s.athletes.filter { TrainingStats.isRanked($0) }
            guard !ranked.isEmpty || modes.count == 1 else { continue }
            let leader = ranked.first?.best
            let rows = ranked.enumerated().map { i, a -> [String] in
                let best = a.best ?? 0
                return [String(i + 1), bib(a.athlete), a.name ?? "", TimeParser.format(best),
                        i == 0 ? "" : "+" + TimeParser.format(best - (leader ?? best)), String(a.attempts)]
            }
            tables.append(Table(title: modes.count > 1 ? "Лучшее время · \(mode)" : "Лучшее время",
                                columns: ["Место", "№", "Спортсмен", "Время", "Отставание", "Попыток"], rows: rows))
        }
        if tables.isEmpty {
            tables.append(Table(title: "Лучшее время", columns: ["Место", "№", "Спортсмен", "Время", "Отставание", "Попыток"], rows: []))
        }
        let recent = items.prefix(15).map { r in
            [clock(r.date), bib(r.athlete), r.name ?? "", r.seconds.map { TimeParser.format($0) } ?? (r.text + (r.dsqReason.map { " · \($0)" } ?? ""))]
        }
        return tables + [Table(title: "Последние результаты", columns: ["Время", "№", "Спортсмен", "Результат"], rows: recent)]
    }

    /// Соревнование: протокол по группам (места — по сумме двух лучших) и кто стартует следующим.
    static func competitionTables(_ c: Competition, results: [RaceResult], onCourse: [Int],
                                  name: (Int) -> String?) -> [Table] {
        var tables: [Table] = []
        let waiting = CompetitionRules.waiting(c, results: results, onCourse: onCourse)
        if !waiting.isEmpty {
            tables.append(Table(title: "Следующие на старт · попытка \(c.run)", columns: ["№", "Спортсмен"],
                                rows: waiting.prefix(10).map { [bib($0), name($0) ?? ""] }))
        }
        // Места — как в протоколе соревнования: по лучшей попытке или по сумме (а не всегда по сумме).
        let table = ProtocolTable(TrainingStats(results, fis: true), bySum: !c.ranksByBest, fis: true)
        let k = max(1, table.attemptColumns)
        var cols = ["Место", "№", "Спортсмен"] + (1...k).map { "\($0)-я" }
        cols += [table.bySum ? "Сумма 2 лучш." : "Лучшее", "Отставание"]
        for g in table.groups {
            let rows = g.rows.map { r -> [String] in
                var row = [r.place.map(String.init) ?? "", bib(r.bib), r.name]
                row += (0..<k).map { $0 < r.attempts.count ? r.attempts[$0] : "" }
                let total = table.bySum ? r.sum : r.best
                row.append(total.map { table.format($0) } ?? "")
                row.append(r.gap.map { $0 > 0.0005 ? "+" + table.format($0) : "" } ?? "")
                return row
            }
            tables.append(Table(title: g.title.isEmpty ? "Протокол" : "Протокол · \(g.title)", columns: cols, rows: rows))
        }
        return tables
    }

    /// Сетка на вылет: места и заезды по кругам (финалы — первыми).
    static func bracketTables(_ b: Bracket, name: (Int) -> String?) -> [Table] {
        var tables: [Table] = []
        let places = b.standings().filter { $0.place != nil }
        if !places.isEmpty {
            tables.append(Table(title: "\(b.format.title) · места", columns: ["Место", "№", "Спортсмен", "Этап"],
                                rows: places.map { [$0.place.map(String.init) ?? "", bib($0.bib), name($0.bib) ?? "", $0.stage] }))
        }
        for round in b.rounds().reversed() {
            var rows: [[String]] = []
            for h in round.heats where !h.bibs.isEmpty {
                let o = b.outcomes[h.id] ?? HeatOutcome()
                if !rows.isEmpty { rows.append(["", "", "", ""]) }
                for bibN in h.bibs {
                    let pos = h.ranking?.firstIndex(of: bibN)
                    let through = pos.map { $0 < b.advance } ?? false
                    rows.append([through ? "✓" : "", bib(bibN) + " " + (name(bibN) ?? ""),
                                 HeatText.result(o[bibN], format: b.format), pos.map { String($0 + 1) } ?? ""])
                }
            }
            guard !rows.isEmpty else { continue }
            tables.append(Table(title: round.title, columns: ["Прошёл", "Спортсмен", "Результат", "Место"], rows: rows))
        }
        return tables
    }
}

/// Спортсмен на странице для родителей: родитель отмечает своего — его карточка сверху и сигнал при финише.
struct LiveAthlete: Codable, Equatable {
    var bib: String
    var name: String
    var best: String?
    var last: String?
    var lastAt: String?
    var place: Int?
    var attempts: Int
    /// Сколько финишей на сегодня — страница видит, что прибавился новый, и даёт сигнал.
    var finishes: Int
    var onCourse: Bool
    /// Год рождения — чтобы родители выбирали ориентир среди ровесников.
    var year: Int? = nil
    /// Лучшая попытка по тренировкам сезона: ключи «ГГГГ-ММ-ДД ЧЧ:ММ:СС» (начало тренировки) и секунды (по возрастанию).
    /// Сравнивать секунды можно только в один день (одна трасса) — страница считает отставание от выбранного ориентира.
    var dayKeys: [String] = []
    var dayTimes: [Double] = []
    /// Ориентир по умолчанию: выбранный тренером, иначе ровесник с наибольшим числом общих дней.
    var ref: String? = nil
    /// Отставание от ориентира по общим дням, % (минус — быстрее), и подписи этих дней «12.11».
    var season: [Double]
    var seasonDays: [String]

    static func build(current: [RaceResult], all: [RaceResult], onCourse: [Starter], name: (Int) -> String?,
                      benchmarks: [Int: Int] = AthleteBenchmark.all(), bounds: TrainingBounds = .none) -> [LiveAthlete] {
        // Простыми шагами с явными типами — длинные цепочки компилятор Swift проверяет слишком долго.
        // Вид гонки спортсмена — его последнего заезда со временем; лучшее и место — в этом виде, среди тех, кто
        // ехал в нём же (09.12.2026: раньше места считались по всем видам сразу).
        var shownMode: [Int: String] = [:]
        for r in current.sorted(by: { $0.date < $1.date }) {
            guard let b = r.athlete else { continue }
            if r.seconds != nil || shownMode[b] == nil { shownMode[b] = r.mode }
        }
        var places: [Int: Int] = [:]
        for mode in Set(current.map(\.mode)) {
            let ranked = TrainingStats(current.filter { $0.mode == mode }).athletes.filter { TrainingStats.isRanked($0) }
            for (i, a) in ranked.enumerated() {
                if let b = a.athlete, shownMode[b] == mode, places[b] == nil { places[b] = i + 1 }
            }
        }
        let cal = Calendar.current
        let cf = DateFormatter(); cf.dateFormat = "HH:mm"
        let modes = Set(current.map(\.mode))
        let bibs = Array(Set(current.compactMap(\.athlete) + onCourse.map(\.bib))).sorted()
        // Лучшая попытка каждого спортсмена по дням (те же режимы, демо не в счёт).
        var perDay: [Int: [String: Double]] = [:]
        var years: [Int: Int] = [:]
        for r in all where modes.contains(r.mode) && r.demo != true {
            guard let b = r.athlete else { continue }
            if let y = r.info?.birthYear, y > 0 { years[b] = y }
            guard let s = r.seconds else { continue }
            // По тренировкам и виду гонки, а не по дням (09.12.2026): ключ начинается с «ГГГГ-ММ-ДД» — страница
            // берёт из него день; вид в ключе — время лыж не сравнивается с челноком (как в приложении).
            let k = bounds.seasonKey(r.date, calendar: cal) + "|" + r.mode
            let prev: Double = perDay[b]?[k] ?? Double.infinity
            perDay[b, default: [:]][k] = Swift.min(prev, s)
        }
        for r in current { if let b = r.athlete, let y = r.info?.birthYear, y > 0 { years[b] = y } }
        var candidates: [(bib: Int, year: Int?, days: Set<String>)] = []
        for b in bibs { candidates.append((bib: b, year: years[b], days: Set((perDay[b] ?? [:]).keys))) }
        var out: [LiveAthlete] = []
        for b in bibs {
            let mine: [RaceResult] = current.filter { $0.athlete == b }.sorted { $0.date < $1.date }
            let shownRuns: [RaceResult] = mine.filter { $0.mode == shownMode[b] }
            let shownCount: Int = shownRuns.count
            let times: [Double] = shownRuns.compactMap(\.seconds)
            let last: RaceResult? = mine.last
            let days: [String: Double] = perDay[b] ?? [:]
            let keys: [String] = Array(days.keys.sorted().suffix(12))
            let dayTimes: [Double] = keys.map { days[$0] ?? 0 }
            var ref: Int? = benchmarks[b]
            if ref == nil {
                ref = AthleteBenchmark.peer(for: b, year: years[b], candidates: candidates, myDays: Set(days.keys))
            }
            var gaps: [(day: String, gap: Double)] = []
            if let r = ref { gaps = AthleteBenchmark.gaps(mine: days, ref: perDay[r] ?? [:]) }
            let recent: [(day: String, gap: Double)] = Array(gaps.suffix(12))
            let season: [Double] = recent.map { ($0.gap * 10).rounded() / 10 }
            let seasonDays: [String] = recent.map { liveDayLabel($0.day) }
            var lastText: String? = nil
            var lastAt: String? = nil
            if let l = last {
                lastText = l.seconds.map(TimeParser.format) ?? l.text
                lastAt = cf.string(from: l.date)
            }
            let displayName: String = name(b) ?? last?.name ?? ""
            let best: String? = times.min().map(TimeParser.format)
            let running: Bool = onCourse.contains { $0.bib == b }
            let refText: String? = ref.map { String(format: "%03d", $0) }
            out.append(LiveAthlete(bib: String(format: "%03d", b), name: displayName, best: best,
                                   last: lastText, lastAt: lastAt,
                                   // Попытки — в том же виде, что лучшее и место (09.12.2026); финиши — все: по их
                                   // росту страница даёт сигнал «Финиш!», и при смене вида он не должен пропадать.
                                   place: places[b], attempts: shownCount, finishes: mine.count,
                                   onCourse: running,
                                   year: years[b], dayKeys: keys, dayTimes: dayTimes,
                                   ref: refText, season: season, seasonDays: seasonDays))
        }
        return out
    }
}


/// «12.11» из «2026-11-12».
private func liveDayLabel(_ day: String) -> String {
    let p = day.prefix(10).split(separator: "-")
    return p.count == 3 ? "\(p[2]).\(p[1])" : String(day)
}

// MARK: - Страница

enum LivePage {
    /// Страница в локальной сети: обновление раз в 2 секунды.
    static let html = page(refreshSeconds: 2, offline: "нет связи с телефоном судьи…")

    /// Та же страница для интернета (Яндекс Облако): обновление реже, другой текст при обрыве.
    static func page(refreshSeconds: Int, offline: String) -> String {
        template
            .replacingOccurrences(of: "__REFRESH_MS__", with: String(refreshSeconds * 1000))
            .replacingOccurrences(of: "__REFRESH_S__", with: String(refreshSeconds))
            .replacingOccurrences(of: "__OFFLINE__", with: offline)
            .replacingOccurrences(of: "__OK__", with: Theme.webReady)
            .replacingOccurrences(of: "__WAIT__", with: Theme.webWait)
            .replacingOccurrences(of: "__STOP__", with: Theme.webStop)
    }

    /// Страница в фирменном стиле Ski&Board Liberty. Крупные строки под телефон, карточки спортсменов,
    /// «Мой ребёнок» (★ — запоминается в браузере), сигнал и вибрация при его финише, график за сезон.
    /// Цвета состояния те же, что в приложении: зелёный — готово, жёлтый — ждём, красный — нет связи.
    private static let template = """
    <!doctype html><html lang="ru"><head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <meta name="robots" content="noindex,nofollow">
    <meta name="theme-color" content="#0d0d0f">
    <title>Живые результаты</title>
    <style>
    :root{--bg:#0d0d0f;--card:#1c1c21;--line:#2a2a30;--text:#fff;--sub:#c4c4cc;--accent:#ff7a00;--ok:__OK__;--wait:__WAIT__;--stop:__STOP__}
    @media (prefers-color-scheme: light){:root{--bg:#fff;--card:#f1f1f3;--line:#d8d8dd;--text:#000;--sub:#2b2b30;--accent:#b34700}}
    body{margin:0;font-family:-apple-system,system-ui,sans-serif;background:var(--bg);color:var(--text);font-size:17px}
    header{position:sticky;top:0;z-index:2;background:var(--card);padding:12px 16px;border-bottom:1px solid var(--line)}
    .brand{display:flex;align-items:center;gap:8px;color:var(--accent);font-weight:800;font-size:13px;letter-spacing:.08em}
    h1{font-size:24px;margin:4px 0 0}.sub{color:var(--sub);font-size:14px;margin-top:2px}
    .upd{font-size:13px;margin-top:4px;color:var(--ok);font-weight:600}.off{color:var(--stop)}
    h2{font-size:14px;margin:20px 16px 8px;color:var(--accent);text-transform:uppercase;letter-spacing:1px}
    .cards{display:grid;gap:10px;padding:0 12px}
    .card{background:var(--card);border-radius:18px;padding:12px;display:grid;grid-template-columns:48px 1fr auto;gap:12px;align-items:center}
    .card.mine{outline:3px solid var(--accent)}
    .ava{width:48px;height:48px;border-radius:24px;display:flex;align-items:center;justify-content:center;font-weight:800;font-size:18px;color:#fff}
    .nm{font-weight:700;font-size:18px}.meta{color:var(--sub);font-size:14px;margin-top:2px}
    .tm{font-variant-numeric:tabular-nums;font-weight:800;font-size:22px;text-align:right}
    .pl{color:var(--sub);font-size:13px;text-align:right}
    .wait{color:var(--wait);font-weight:700}
    .star{border:0;background:none;color:var(--sub);font-size:26px;width:44px;height:44px;cursor:pointer}
    .star.on{color:var(--accent)}
    .chart{grid-column:1/-1}.chart svg{width:100%;height:70px}
    .hint{color:var(--sub);font-size:14px;margin:0 16px 8px}
    .banner{position:fixed;left:12px;right:12px;bottom:16px;z-index:3;background:var(--ok);color:#000;border-radius:16px;padding:14px 16px;font-size:18px;font-weight:800;display:none}
    .wrap{overflow-x:auto;padding:0 8px}
    table{border-collapse:collapse;width:100%;font-size:17px}
    th{color:var(--sub);font-weight:600;text-align:left;padding:8px;font-size:13px;white-space:nowrap}
    td{padding:12px 8px;border-top:1px solid var(--line);white-space:nowrap;font-variant-numeric:tabular-nums}
    footer{color:var(--sub);font-size:12px;text-align:center;padding:24px 16px 80px}
    </style></head><body>
    <header><div class="brand"><svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" aria-hidden="true"><path d="M2 20l7-12 4 6 3-4 6 10z"/></svg>SKI&amp;BOARD LIBERTY</div>
    <h1 id="t">СплитТайм SBL</h1><div class="sub" id="s"></div><div class="upd" id="u">загрузка…</div></header>
    <div id="mine"></div><div id="ath"></div><main id="m"></main>
    <div class="banner" id="b" role="status"></div>
    <footer>СплитТайм SBL · Ski&amp;Board Liberty · страница обновляется сама каждые __REFRESH_S__ с.<br>★ — отметить своего спортсмена: его карточка будет сверху, при финише — сигнал.</footer>
    <script>
    function esc(x){return String(x).replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]))}
    function load(k){try{return JSON.parse(localStorage.getItem(k)||'null')}catch(e){return null}}
    function save(k,v){try{localStorage.setItem(k,JSON.stringify(v))}catch(e){}}
    let mine=load('sbl.mine')||[];let seen=load('sbl.seen')||{};let actx=null;let last=null;
    const colors=['#e8590c','#1971c2','#2f9e44','#ae3ec9','#c92a2a','#0c8599','#5f3dc4','#d6336c'];
    function ava(a){const ini=(a.name||a.bib).split(' ').map(w=>w[0]||'').join('').slice(0,2).toUpperCase();
      return '<div class="ava" style="background:'+colors[parseInt(a.bib,10)%colors.length]+'">'+esc(ini||a.bib)+'</div>'}
    function gapsTo(a,r){const out=[];if(!r)return out;const m={};r.dayKeys.forEach((k,i)=>m[k]=r.dayTimes[i]);
      a.dayKeys.forEach((k,i)=>{const t=m[k];if(t>0&&a.dayTimes[i]>0)out.push([k.slice(8,10)+'.'+k.slice(5,7),(a.dayTimes[i]/t-1)*100])});return out}
    function chart(a){
      const list=(last&&last.athletes)||[];const others=list.filter(x=>x.bib!==a.bib);
      const chosen=load('sbl.ref.'+a.bib)||a.ref||'';const r=list.find(x=>x.bib===chosen);
      others.sort((x,y)=>Math.abs((x.year||0)-(a.year||0))-Math.abs((y.year||0)-(a.year||0))||x.bib.localeCompare(y.bib));
      const sel='<label class="meta" style="display:flex;gap:8px;align-items:center;margin-top:6px">Сравнить с <select class="ref" data-bib="'+esc(a.bib)+'" style="flex:1;min-width:0;font-size:16px;padding:6px;border-radius:10px;background:var(--bg);color:var(--text);border:1px solid var(--line)">'+
        '<option value="">— выберите ровесника —</option>'+others.map(x=>'<option value="'+esc(x.bib)+'"'+(x.bib===chosen?' selected':'')+'>'+esc(x.bib+' '+x.name+(x.year?' · '+x.year:''))+'</option>').join('')+'</select></label>';
      const g=gapsTo(a,r);
      if(g.length<1)return '<div class="chart">'+sel+'<div class="meta">'+(r?'Общих тренировок с ним пока нет':'Выберите, с кем сравнивать: ровесника или чуть старше')+'</div></div>';
      const v=g.map(x=>x[1]),mn=Math.min(0,...v),mx=Math.max(0,...v),w=300,h=60,n=Math.max(1,v.length-1);
      const y=t=>mx===mn?h/2:6+(t-mn)/(mx-mn)*(h-12);
      const pts=v.map((t,i)=>[v.length===1?w/2:i*w/n,y(t)]);
      const d=pts.map((p,i)=>(i?'L':'M')+p[0].toFixed(1)+' '+p[1].toFixed(1)).join(' ');
      const now=v[v.length-1],txt=(now>0?'+':'')+now.toFixed(1)+'%';
      return '<div class="chart">'+sel+'<div class="meta">Отставание от '+esc(r.name)+' в тех же тренировках ('+g.length+' трен.): сейчас '+txt+'. Ниже линии — быстрее.</div>'+
        '<svg viewBox="0 0 300 60" preserveAspectRatio="none" role="img" aria-label="Отставание от ориентира по тренировкам"><line x1="0" x2="300" y1="'+y(0).toFixed(1)+'" y2="'+y(0).toFixed(1)+'" stroke="var(--sub)" stroke-dasharray="4 4"/><path d="'+d+'" fill="none" stroke="var(--accent)" stroke-width="3"/>'+
        pts.map(p=>'<circle cx="'+p[0].toFixed(1)+'" cy="'+p[1].toFixed(1)+'" r="3.5" fill="var(--accent)"/>').join('')+'</svg></div>'}
    function card(a,isMine){
      const right=a.onCourse?'<div class="tm wait">на трассе</div>':'<div class="tm">'+esc(a.best||'—')+'</div><div class="pl">'+(a.place?a.place+' место':'')+'</div>';
      return '<div class="card'+(isMine?' mine':'')+'">'+ava(a)+'<div><div class="nm">'+esc(a.bib)+' '+esc(a.name)+'</div>'+
        '<div class="meta">'+(a.last?'последний '+esc(a.last)+' в '+esc(a.lastAt)+' · ':'')+'попыток '+a.attempts+'</div></div>'+
        '<div style="display:flex;align-items:center;gap:4px"><div>'+right+'</div><button class="star'+(isMine?' on':'')+'" data-bib="'+esc(a.bib)+'" aria-label="Мой спортсмен">'+(isMine?'★':'☆')+'</button></div>'+
        (isMine?chart(a):'')+'</div>'}
    function beep(){try{if(!actx)return;const o=actx.createOscillator(),g=actx.createGain();o.connect(g);g.connect(actx.destination);o.frequency.value=880;g.gain.value=0.2;o.start();o.stop(actx.currentTime+0.35)}catch(e){}}
    function banner(t){const b=document.getElementById('b');b.textContent=t;b.style.display='block';setTimeout(()=>{b.style.display='none'},8000)}
    document.addEventListener('change',e=>{const s=e.target.closest('.ref');if(!s)return;save('sbl.ref.'+s.dataset.bib,s.value||null);if(last)render(last)});
    document.addEventListener('click',e=>{const s=e.target.closest('.star');if(!s)return;
      try{if(!actx)actx=new (window.AudioContext||window.webkitAudioContext)()}catch(x){}
      const b=s.dataset.bib;mine=mine.includes(b)?mine.filter(x=>x!==b):mine.concat([b]);save('sbl.mine',mine);if(last)render(last)});
    function render(d){
      const list=d.athletes||[];const my=list.filter(a=>mine.includes(a.bib)),rest=list.filter(a=>!mine.includes(a.bib));
      const busy=document.activeElement&&document.activeElement.classList&&document.activeElement.classList.contains('ref');
      if(!busy)document.getElementById('mine').innerHTML=my.length?'<h2>Мой спортсмен</h2><div class="cards">'+my.map(a=>card(a,true)).join('')+'</div>':'';
      document.getElementById('ath').innerHTML=list.length?'<h2>Спортсмены · '+list.length+'</h2>'+(my.length?'':'<p class="hint">Нажмите ☆ у своего — его карточка будет сверху, а при финише прозвучит сигнал.</p>')+'<div class="cards">'+rest.map(a=>card(a,false)).join('')+'</div>':'';
      for(const a of my){const n=seen[a.bib];if(n!==undefined&&a.finishes>n){banner('Финиш! '+a.bib+' '+a.name+': '+(a.last||'')+(a.place?' · '+a.place+' место':''));beep();try{navigator.vibrate&&navigator.vibrate([200,100,200])}catch(e){}}}
      for(const a of list)seen[a.bib]=a.finishes;save('sbl.seen',seen);
    }
    async function tick(){
      try{
        const r=await fetch('data.json'+location.search,{cache:'no-store'});const d=await r.json();last=d;
        document.getElementById('t').textContent=d.title;
        document.getElementById('s').textContent=d.subtitle;
        const u=document.getElementById('u');u.className='upd';u.textContent='обновлено '+d.updated;
        document.title=d.title;
        render(d);
        document.getElementById('m').innerHTML=d.tables.map(t=>'<h2>'+esc(t.title)+'</h2><div class="wrap"><table><tr>'+
          t.columns.map(c=>'<th>'+esc(c)+'</th>').join('')+'</tr>'+
          t.rows.map(row=>'<tr>'+row.map(c=>'<td'+(c==='ждёт старта'?' class="wait"':'')+'>'+esc(c)+'</td>').join('')+'</tr>').join('')+'</table></div>').join('');
      }catch(e){const u=document.getElementById('u');u.className='upd off';u.textContent='__OFFLINE__';}
    }
    tick();setInterval(tick,__REFRESH_MS__);
    </script></body></html>
    """
}

// MARK: - Сервер в локальной сети

/// HTTP-сервер на телефоне судьи (порт 8080). Работает, пока приложение открыто на экране.
@MainActor
final class LiveServer: ObservableObject {
    static let shared = LiveServer()

    @Published private(set) var running = false
    @Published private(set) var error: String?
    @Published private(set) var requests = 0
    let port: UInt16 = 8080

    var snapshot: (() -> LiveSnapshot)?
    private var listener: NWListener?
    private static let onKey = "live.on"

    func restoreIfNeeded() {
        if UserDefaults.standard.bool(forKey: Self.onKey) { start() }
    }

    func start() {
        guard listener == nil, let p = NWEndpoint.Port(rawValue: port) else { return }
        do {
            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true
            let l = try NWListener(using: params, on: p)
            l.newConnectionHandler = { [weak self] conn in
                Task { @MainActor in self?.handle(conn) }
            }
            l.stateUpdateHandler = { [weak self] state in
                Task { @MainActor in
                    switch state {
                    case .ready: self?.running = true; self?.error = nil
                    case .failed(let e):
                        self?.error = "Сервер остановлен: \(e.localizedDescription)"
                        self?.stop(remember: false)
                    case .cancelled: self?.running = false
                    default: break
                    }
                }
            }
            l.start(queue: .main)
            listener = l
            UserDefaults.standard.set(true, forKey: Self.onKey)
        } catch {
            self.error = "Не удалось открыть порт \(port): \(error.localizedDescription)"
        }
    }

    func stop(remember: Bool = true) {
        listener?.cancel()
        listener = nil
        running = false
        if remember { UserDefaults.standard.set(false, forKey: Self.onKey) }
    }

    private func handle(_ conn: NWConnection) {
        conn.start(queue: .main)
        // Соединение, которое ничего не прислало за 5 с, закрывается — иначе их копят «спящие» браузеры.
        DispatchQueue.main.asyncAfter(deadline: .now() + 5) {
            if conn.state != .cancelled { conn.cancel() }
        }
        receiveRequest(conn, have: Data())
    }

    /// Запрос целиком: заголовки и тело (POST /edit может прийти несколькими кусками).
    private func receiveRequest(_ conn: NWConnection, have: Data) {
        conn.receive(minimumIncompleteLength: 1, maximumLength: 16 * 1024) { [weak self] data, _, done, _ in
            Task { @MainActor in
                guard let self else { conn.cancel(); return }
                var all = have
                if let data { all.append(data) }
                if !done, all.count < 64 * 1024, !Self.isComplete(all) {
                    self.receiveRequest(conn, have: all)
                    return
                }
                let request = String(data: all, encoding: .utf8) ?? ""
                let reply: Data
                if Self.key(of: request) != Self.accessKey {
                    reply = Self.http(403, type: "text/plain; charset=utf-8",
                                      body: Data("Нет доступа: откройте ссылку или QR-код из приложения судьи.".utf8))
                } else if request.hasPrefix("POST "), Self.path(of: request) == "/edit" {
                    reply = self.applyEdit(Self.body(of: all))
                } else {
                    reply = self.response(for: Self.path(of: request))
                }
                conn.send(content: reply, completion: .contentProcessed { _ in conn.cancel() })
            }
        }
    }

    /// Пришли заголовки и всё тело (по Content-Length).
    nonisolated static func isComplete(_ d: Data) -> Bool {
        guard let r = d.range(of: Data("\r\n\r\n".utf8)) else { return false }
        let head = String(data: d[..<r.lowerBound], encoding: .utf8) ?? ""
        // «Content-Length:» без значения раньше роняло приложение (split отбрасывает пустое — индекс 1 вне массива):
        // любой телефон в сети моста мог одним запросом закрыть приложение судьи посреди забега (аудит 08.12).
        let len = head.split(separator: "\r\n").first { $0.lowercased().hasPrefix("content-length:") }
            .flatMap { Int($0.dropFirst("content-length:".count).trimmingCharacters(in: .whitespaces)) } ?? 0
        return d.count - r.upperBound >= max(0, len)
    }

    nonisolated static func body(of d: Data) -> Data {
        guard let r = d.range(of: Data("\r\n\r\n".utf8)) else { return Data() }
        return Data(d[r.upperBound...])
    }

    /// Правка с телефона на финише: применяет её стартовый телефон (его протокол — общий).
    var onEdit: ((FinishEdit) -> Bool)?

    private func applyEdit(_ body: Data) -> Data {
        func text(_ code: Int, _ s: String) -> Data { Self.http(code, type: "text/plain; charset=utf-8", body: Data(s.utf8)) }
        guard let e = try? JSONDecoder().decode(FinishEdit.self, from: body) else { return text(400, "bad edit") }
        // Ключ просмотра — в адресе тренировки, а его мост раздаёт всем телефонам в своей сети. Поэтому
        // правку принимаем только от телефона, которому судья на этом телефоне разрешил (EditorGate).
        switch EditorGate.shared.decide(key: e.editor, name: e.by) {
        case .allowed: break
        case .wait: return text(403, "wait")
        case .denied: return text(403, "denied")
        }
        // «Можно ли мне править?» — да; до протокола такой запрос не доходит.
        if e.action == .hello { return text(200, "ok") }
        guard let ok = onEdit?(e) else { return text(400, "bad edit") }
        cachedJSON = nil
        return ok ? text(200, "ok") : text(404, "not found")
    }

    /// Ключ доступа: без него страница, data.json и session.json не отдаются никому в сети
    /// (раньше их читал любой, кто подключился к той же Wi-Fi-сети). Ключ входит в ссылку и QR-код.
    static let keyStorage = "live.key"
    static var accessKey: String {
        if let k = UserDefaults.standard.string(forKey: keyStorage), !k.isEmpty { return k }
        let k = CoachSessionCode.newToken()
        UserDefaults.standard.set(k, forKey: keyStorage)
        return k
    }
    /// Новый ключ — прежние ссылки и QR-коды перестают открываться.
    static func resetKey() { UserDefaults.standard.set(CoachSessionCode.newToken(), forKey: keyStorage) }

    /// Значение «k=…» из первой строки запроса.
    nonisolated static func key(of request: String) -> String? {
        let first = request.split(separator: "\r\n", maxSplits: 1).first.map(String.init) ?? ""
        let parts = first.split(separator: " ")
        guard parts.count >= 2, let c = URLComponents(string: String(parts[1])) else { return nil }
        return c.queryItems?.first { $0.name == "k" }?.value
    }

    /// Путь из первой строки запроса «GET /data.json HTTP/1.1».
    nonisolated static func path(of request: String) -> String {
        let first = request.split(separator: "\r\n", maxSplits: 1).first.map(String.init) ?? ""
        let parts = first.split(separator: " ")
        guard parts.count >= 2 else { return "/" }
        return String(parts[1].split(separator: "?").first ?? "/")
    }

    /// Снимок пересчитывается не чаще раза в секунду: 30 родителей × запрос раз в 2 с
    /// иначе пересчитывали бы протокол 15 раз в секунду на главном потоке.
    private var cachedJSON: (data: Data, at: Date)?

    private func response(for path: String) -> Data {
        requests += 1
        switch path {
        case "/", "/index.html":
            return Self.http(200, type: "text/html; charset=utf-8", body: Data(LivePage.html.utf8))
        case "/data.json":
            if let c = cachedJSON, Date().timeIntervalSince(c.at) < 1 {
                return Self.http(200, type: "application/json; charset=utf-8", body: c.data)
            }
            let body = (try? JSONEncoder().encode(snapshot?() ?? .empty)) ?? Data("{}".utf8)
            cachedJSON = (body, Date())
            return Self.http(200, type: "application/json; charset=utf-8", body: body)
        case "/session.json":
            // Общая сессия для тренеров рядом (без интернета).
            return Self.http(200, type: "application/json; charset=utf-8", body: CoachSessionHost.shared.json())
        default:
            return Self.http(404, type: "text/plain; charset=utf-8", body: Data("Не найдено".utf8))
        }
    }

    nonisolated static func http(_ code: Int, type: String, body: Data) -> Data {
        let status = code == 200 ? "OK" : code == 403 ? "Forbidden" : code == 400 ? "Bad Request" : "Not Found"
        let head = "HTTP/1.1 \(code) \(status)\r\nContent-Type: \(type)\r\nContent-Length: \(body.count)\r\n"
            + "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
        return Data(head.utf8) + body
    }

    /// Адреса телефона в локальной сети: Wi-Fi (en0) и режим модема (bridge100).
    func addresses() -> [(title: String, url: String)] {
        var out: [(String, String)] = []
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let first = ifaddr else { return [] }
        defer { freeifaddrs(ifaddr) }
        for ptr in sequence(first: first, next: { $0.pointee.ifa_next }) {
            let ifa = ptr.pointee
            guard let addr = ifa.ifa_addr, addr.pointee.sa_family == UInt8(AF_INET) else { continue }
            let name = String(cString: ifa.ifa_name)
            let title: String
            if name == "en0" { title = "Wi-Fi" }
            else if name.hasPrefix("bridge") { title = "Режим модема" }
            else { continue }
            var host = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            guard getnameinfo(addr, socklen_t(addr.pointee.sa_len), &host, socklen_t(host.count), nil, 0, NI_NUMERICHOST) == 0 else { continue }
            out.append((title, "http://\(String(cString: host)):\(port)/?k=\(Self.accessKey)"))
        }
        return out
    }
}

// MARK: - Кто правит протокол с другого телефона

/// Разрешения на правки с других телефонов: хранит стартовый телефон, решает судья на нём.
/// Сама логика — в EditorAccess; здесь её состояние для экрана и сохранение между запусками.
@MainActor
final class EditorGate: ObservableObject {
    static let shared = EditorGate()
    static let storage = "live.editors"

    /// Телефон просит право править протокол — вопрос судье на этом телефоне.
    @Published private(set) var request: EditorAccess.Request?
    /// Подписи телефонов, которым правки разрешены.
    @Published private(set) var names: [String] = []

    private var access: EditorAccess
    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        access = EditorAccess(allowed: defaults.dictionary(forKey: Self.storage) as? [String: String] ?? [:])
        names = access.names
    }

    /// Принять ли правку с этим ключом; незнакомый телефон становится вопросом судье.
    func decide(key: String?, name: String) -> EditorAccess.Decision {
        let d = access.decide(key: key, name: name)
        sync(save: false)
        return d
    }

    func answer(allow: Bool) { access.answer(allow: allow); sync(save: true) }
    func allow(key: String, name: String) { access.allow(key: key, name: name); sync(save: true) }
    func forget(key: String) { access.forget(key: key); sync(save: true) }
    func revokeAll() { access.revokeAll(); sync(save: true) }

    private func sync(save: Bool) {
        // Присваиваем только при изменении: каждое присваивание перерисовывает экраны, которые на это смотрят.
        if request != access.pending { request = access.pending }
        let now = access.names
        if names != now { names = now }
        if save { defaults.set(access.allowed, forKey: Self.storage) }
    }
}

/// Вопрос судье на стартовом телефоне: другой телефон просит право править протокол.
struct EditorRequestAlert: ViewModifier {
    @ObservedObject private var gate = EditorGate.shared

    func body(content: Content) -> some View {
        // Отвечают только кнопки: закрытие окна само по себе ответом не считается.
        content.alert("Правки с финиша", isPresented: Binding(get: { gate.request != nil }, set: { _ in }),
                      presenting: gate.request) { _ in
            Button("Разрешить") { gate.answer(allow: true) }
            Button("Не разрешать", role: .cancel) { gate.answer(allow: false) }
        } message: { q in
            Text("Телефон «\(q.name)» просит право править протокол: менять номер, ставить DNF и DSQ. Разрешение запоминается; сбросить его можно в «Общей сессии для тренеров».")
        }
    }
}

// MARK: - PDF для ссылки через интернет

enum LivePDF {
    /// Таблицы снимка — на страницы A4 (публикуется на Яндекс Диске, открывается в любом браузере).
    static func make(_ s: LiveSnapshot) -> Data {
        let page = CGRect(x: 0, y: 0, width: 595, height: 842)
        let margin: CGFloat = 36
        return UIGraphicsPDFRenderer(bounds: page).pdfData { ctx in
            var y: CGFloat = 0
            func newPage() { ctx.beginPage(); y = margin }
            func text(_ t: String, _ size: CGFloat, _ weight: UIFont.Weight, x: CGFloat, width: CGFloat, color: UIColor = .black) {
                let p = NSMutableParagraphStyle()
                p.lineBreakMode = .byTruncatingTail
                (t as NSString).draw(in: CGRect(x: x, y: y, width: width, height: size + 6),
                                     withAttributes: [.font: UIFont.systemFont(ofSize: size, weight: weight),
                                                      .foregroundColor: color, .paragraphStyle: p])
            }
            newPage()
            if let logo = TeamLogo.image {
                let h: CGFloat = 40
                logo.draw(in: CGRect(x: page.width - margin - h * logo.size.width / max(1, logo.size.height), y: y, width: h * logo.size.width / max(1, logo.size.height), height: h))
            }
            text(s.title, 18, .bold, x: margin, width: page.width - 2 * margin - 60); y += 26
            text("\(s.subtitle) · обновлено \(s.updated)", 10, .regular, x: margin, width: page.width - 2 * margin - 60, color: .darkGray); y += 24
            for t in s.tables {
                if y > page.height - margin - 60 { newPage() }
                y += 8
                text(t.title, 13, .semibold, x: margin, width: page.width - 2 * margin); y += 20
                let n = max(1, t.columns.count)
                let nameCol = t.columns.firstIndex(of: "Спортсмен")
                let width = page.width - 2 * margin
                let unit = width / CGFloat(n + (nameCol == nil ? 0 : 2))
                func widths(_ i: Int) -> CGFloat { i == nameCol ? unit * 3 : unit }
                func row(_ cells: [String], bold: Bool) {
                    var x = margin
                    for (i, c) in cells.enumerated() where i < n {
                        text(c, 9, bold ? .semibold : .regular, x: x, width: widths(i) - 4, color: bold ? .darkGray : .black)
                        x += widths(i)
                    }
                    y += 14
                }
                row(t.columns, bold: true)
                for r in t.rows {
                    if y > page.height - margin { newPage(); row(t.columns, bold: true) }
                    row(r, bold: false)
                }
            }
        }
    }
}

enum QRCode {
    static func image(_ text: String) -> UIImage? {
        let f = CIFilter.qrCodeGenerator()
        f.message = Data(text.utf8)
        f.correctionLevel = "M"
        guard let out = f.outputImage?.transformed(by: CGAffineTransform(scaleX: 8, y: 8)),
              let cg = CIContext().createCGImage(out, from: out.extent) else { return nil }
        return UIImage(cgImage: cg)
    }
}

// MARK: - Экран «Страница для родителей» (меню «?» и «Ещё»)

struct LiveResultsView: View {
    @ObservedObject var live = LiveServer.shared
    @EnvironmentObject var ble: BLEManager
    @EnvironmentObject var disk: YandexDisk
    @AppStorage("live.autoPublish") private var autoPublish = false
    @State private var share: ShareItem?
    @State private var lastPublished: LiveSnapshot?

    private var snapshot: LiveSnapshot { live.snapshot?() ?? .empty }

    var body: some View {
        Form {
            Section {
                Toggle("Страница в локальной сети", isOn: Binding(get: { live.running }, set: { $0 ? live.start() : live.stop() }))
                if let e = live.error { Text(e).font(.footnote).foregroundStyle(Theme.worst) }
                if ble.isWiFiActive {
                    Label("Телефон в сети моста «SplitTimeSBL». Родители могут подключиться к ней же и открыть ссылку — но мост на одной плате пускает в свою сеть только этот телефон. Сеть моста нужна судьям — родителям лучше дать ссылку через интернет: Яндекс Облако или Telegram (ниже).",
                          systemImage: "exclamationmark.triangle.fill")
                        .font(.footnote).foregroundStyle(Theme.accent)
                }
                if live.running {
                    let list = live.addresses()
                    if list.isEmpty {
                        Text("Телефон не в Wi-Fi и режим модема выключен. Включите «Режим модема» — родители подключатся к нему и откроют ссылку.")
                            .font(.footnote).foregroundStyle(Theme.accent)
                    }
                    ForEach(list, id: \.url) { a in
                        VStack(spacing: 8) {
                            Text(a.title).font(.caption).foregroundStyle(Theme.secondary)
                            if let img = QRCode.image(a.url) {
                                Image(uiImage: img).interpolation(.none).resizable().scaledToFit()
                                    .frame(width: 190, height: 190)
                                    .padding(8).background(Color.white).clipShape(RoundedRectangle(cornerRadius: 10))
                            }
                            Text(a.url).font(.body.monospaced()).textSelection(.enabled)
                            HStack {
                                Button { UIPasteboard.general.string = a.url } label: { Label("Копировать", systemImage: "doc.on.doc") }
                                if let u = URL(string: a.url) {
                                    Button { share = ShareItem(items: [u]) } label: { Label("Отправить", systemImage: "square.and.arrow.up") }
                                }
                            }
                            .buttonStyle(.bordered)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    Text("Открытий страницы: \(live.requests)").font(.caption).foregroundStyle(Theme.secondary)
                }
            } header: {
                Text("У трассы, без интернета")
            } footer: {
                Text("Родители и тренеры подключаются к той же сети Wi-Fi или к режиму модема этого телефона и наводят камеру на QR-код — страница обновляется сама каждые 2 секунды. Показывается текущее соревнование или тренировка, «На трассе» и сетка на вылет. Работает, пока «СплитТайм SBL» открыт на экране. При первом включении iPhone спросит доступ к локальной сети — разрешите.")
            }

            CloudLiveSections()

            Section {
                if disk.isSignedIn {
                    Button {
                        Task { await publish() }
                    } label: { Label("Опубликовать сейчас", systemImage: "icloud.and.arrow.up") }
                    .disabled(disk.uploading)
                    Toggle("Обновлять ссылку каждую минуту", isOn: $autoPublish)
                    if let url = disk.publicURL {
                        Text(url.absoluteString).font(.footnote.monospaced()).textSelection(.enabled)
                        if let img = QRCode.image(url.absoluteString) {
                            Image(uiImage: img).interpolation(.none).resizable().scaledToFit().frame(width: 160, height: 160)
                                .padding(8).background(Color.white).clipShape(RoundedRectangle(cornerRadius: 10))
                                .frame(maxWidth: .infinity)
                        }
                        Button { share = ShareItem(items: [url]) } label: { Label("Отправить ссылку", systemImage: "square.and.arrow.up") }
                    }
                    if let m = disk.lastMessage { Text(m).font(.caption).foregroundStyle(Theme.secondary) }
                } else {
                    Text("Войдите в Яндекс Диск («?» → «Настройки» → «Результаты и данные») — и протокол можно будет открыть по ссылке из любого места.")
                        .font(.footnote).foregroundStyle(Theme.secondary)
                }
            } header: {
                Text("PDF на Яндекс Диске")
            } footer: {
                Text("Протокол публикуется на Яндекс Диске в PDF. Ссылка не меняется при обновлении — её можно один раз отправить в чат родителей. Нужен интернет на телефоне судьи.")
            }

            Section("Сейчас на странице") {
                let s = snapshot
                Text(s.title).font(.headline)
                Text(s.subtitle).font(.caption).foregroundStyle(Theme.secondary)
                ForEach(s.tables, id: \.title) { t in
                    Text("\(t.title): \(t.rows.count)").font(.footnote)
                }
            }
        }
        .navigationTitle("Страница для родителей")
        .sheet(item: $share) { ShareSheet(items: $0.items) }
        .task(id: autoPublish) {
            while autoPublish && !Task.isCancelled {
                if disk.isSignedIn, snapshot.tables != lastPublished?.tables { await publish() }
                try? await Task.sleep(nanoseconds: 60_000_000_000)
            }
        }
    }

    private func publish() async {
        let s = snapshot
        if await disk.publish(.init(name: "Живые результаты.pdf", data: LivePDF.make(s)), folder: "Живые результаты") != nil {
            lastPublished = s
        }
    }
}
