package ru.fotofinish.splittime.protocol

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Страница для родителей, как iOS `LivePage`: тот же HTML, обновление раз в 2 с с `data.json`.
 * Картинка логотипа клуба в этой странице на iPhone — встроенный знак, не файл `Logo`.
 */
object LivePage {
    const val REFRESH_MS = 2_000
    const val OK = "#1F9D4A"
    const val WAIT = "#E0A800"
    const val STOP = "#D93636"

    /** Страница на телефоне обновляется раз в 2 с, в облаке — раз в 5. */
    fun html(refreshMs: Int = REFRESH_MS, offline: String = "нет связи с телефоном судьи…"): String = TEMPLATE
        .replace("__REFRESH_MS__", refreshMs.toString())
        .replace("__REFRESH_S__", (refreshMs / 1000).toString())
        .replace("__OFFLINE__", offline)
        .replace("__OK__", OK)
        .replace("__WAIT__", WAIT)
        .replace("__STOP__", STOP)

    fun notes(competition: Boolean, ppm: Double = 0.0): String {
        val parts = ArrayList<String>()
        parts += if (competition) "Результаты предварительные — итоги объявит судья" else "Результаты предварительные"
        correctionPercent(ppm)?.let { parts += "время с поправкой хода часов датчика ($it %), на экране датчика — без неё" }
        return parts.joinToString(" · ")
    }

    /** 2680 ppm → «−0,27». Ноль — поправки нет. */
    fun correctionPercent(ppm: Double): String? {
        if (ppm == 0.0) return null
        return "%+.2f".format(java.util.Locale.ROOT, -ppm / 10_000.0).replace('.', ',').replace('-', '−')
    }

    fun snapshot(
        items: List<ProtocolEntry>,
        onCourse: List<Starter>,
        name: (Int) -> String,
        year: (Int) -> Int?,
        now: Long,
        benchmarks: Map<Int, Int> = emptyMap(),
        competition: Competition? = null,
        bracket: Bracket? = null,
        bounds: TrainingBounds = TrainingBounds.none,
        /** Результаты идущей тренировки: прошлые тренировки в таблицы не попадают. */
        boardItems: List<ProtocolEntry> = items,
        ppm: Double = 0.0,
    ): String {
        val board = withoutDemoIfReal(boardItems)
        val tables = ArrayList<String>()
        if (bracket != null) tables += bracketTables(bracket, name)
        if (onCourse.isNotEmpty()) {
            val rows = onCourse.joinToString(",") { starter ->
                val started = starter.crossedAt ?: starter.armedAt
                val moving = if (starter.crossedAt == null) "ждёт старта" else TimeFormat.format((now - started) / 1000.0)
                "[${q(pad(starter.bib))},${q(name(starter.bib))},${q(moving)}]"
            }
            tables += table("На трассе · ${onCourse.size}", listOf("№", "Спортсмен", "В пути"), rows)
        }
        val shown: List<ProtocolEntry>
        val title: String
        val subtitle: String
        if (competition != null) {
            val mine = items.filter { it.competitionId == competition.id }
            shown = mine
            CompetitionRules.waiting(competition, mine, onCourse.map { it.bib }).take(10).let { waiting ->
                if (waiting.isNotEmpty()) {
                    val rows = waiting.joinToString(",") { bib -> "[${q(pad(bib))},${q(name(bib))}]" }
                    tables += table("Следующие на старт · попытка ${competition.run}", listOf("№", "Спортсмен"), rows)
                }
            }
            tables += protocolTable(competition, mine, name)
            title = competition.name
            subtitle = "попытка ${competition.run} из ${competition.attempts} · ${notes(true, ppm)}"
        } else {
            shown = board
            tables += trainingTables(board, name)
            title = if (bracket != null) "Сетка на вылет" else "Тренировка"
            subtitle = "Результатов: ${board.size} · ${notes(false, ppm)}"
        }
        val athletes = athletes(shown, items, onCourse, name, year, benchmarks, bounds)
        return """{"title":${q(title)},"subtitle":${q(subtitle)},"updated":${q(clock(now))},"tables":[${tables.joinToString(",")}],"athletes":[${athletes.joinToString(",")}]}"""
    }

    private fun withoutDemoIfReal(items: List<ProtocolEntry>): List<ProtocolEntry> =
        if (items.any { !it.demo }) items.filter { !it.demo } else items

    private fun trainingTables(items: List<ProtocolEntry>, name: (Int) -> String): List<String> {
        val modes = items.map { it.mode }.distinct()
        val tables = ArrayList<String>()
        for (mode in modes) {
            val rows = ranked(items.filter { it.mode == mode }, name)
            if (rows.isEmpty() && modes.size != 1) continue
            val title = if (modes.size > 1) "Лучшее время · $mode" else "Лучшее время"
            tables += table(title, listOf("Место", "№", "Спортсмен", "Время", "Отставание", "Попыток"), rows.joinToString(","))
        }
        if (tables.isEmpty()) {
            tables += table("Лучшее время", listOf("Место", "№", "Спортсмен", "Время", "Отставание", "Попыток"), "")
        }
        val recent = items.sortedByDescending { it.at }.take(15).joinToString(",") { row ->
            val result = row.seconds?.let { TimeFormat.format(it) } ?: (row.display + row.dsqReason?.let { " · $it" }.orEmpty())
            "[${q(clock(row.at))},${q(pad(row.bib))},${q(row.bib?.let(name).orEmpty())},${q(result)}]"
        }
        tables += table("Последние результаты", listOf("Время", "№", "Спортсмен", "Результат"), recent)
        return tables
    }

    private fun ranked(items: List<ProtocolEntry>, name: (Int) -> String): List<String> {
        val people = items.filter { it.bib != null && it.countsOnBoard() }
            .groupBy { it.bib!! }
            .map { (bib, rows) -> bib to rows.minOf { it.seconds!! } to rows.size }
            .sortedBy { it.first.second }
        val leader = people.firstOrNull()?.first?.second
        return people.mapIndexed { index, (pair, attempts) ->
            val (bib, best) = pair
            val gap = if (index == 0 || leader == null) "" else "+" + TimeFormat.format(best - leader)
            "[${q((index + 1).toString())},${q(pad(bib))},${q(name(bib))},${q(TimeFormat.format(best))},${q(gap)},${q(attempts.toString())}]"
        }
    }

    private fun protocolTable(c: Competition, items: List<ProtocolEntry>, name: (Int) -> String): String {
        val standing = CompetitionRules.standings(c, items) { "" }
        val attempts = maxOf(1, c.attempts)
        val columns = listOf("Место", "№", "Спортсмен") + (1..attempts).map { "$it-я" } +
            listOf(if (c.ranksByBest) "Лучшее" else "Сумма 2 лучш.", "Отставание")
        val leader = standing.mapNotNull { it.total }.minOrNull()
        val rows = standing.joinToString(",") { row ->
            val cells = ArrayList<String>()
            cells += row.place?.toString() ?: ""
            cells += pad(row.bib)
            cells += name(row.bib)
            for (index in 0 until attempts) {
                val run = row.runs.getOrNull(index)
                cells += run?.seconds?.let { FisTime.format(it) } ?: run?.display.orEmpty()
            }
            cells += row.total?.let { FisTime.format(it) } ?: ""
            val gap = row.total
            cells += if (gap == null || leader == null || gap - leader < 0.0005) "" else "+" + FisTime.format(gap - leader)
            "[" + cells.joinToString(",") { q(it) } + "]"
        }
        return table(if (c.group.isNullOrEmpty()) "Протокол" else "Протокол · ${c.group}", columns, rows)
    }

    /** Сетка на вылет: места, затем заезды по кругам — финалы первыми. */
    private fun bracketTables(bracket: Bracket, name: (Int) -> String): List<String> {
        val tables = ArrayList<String>()
        val places = bracket.standings().filter { it.place != null }
        if (places.isNotEmpty()) {
            val rows = places.joinToString(",") { "[${q(it.place.toString())},${q(pad(it.bib))},${q(name(it.bib))},${q(it.stage)}]" }
            tables += table("${bracket.format.title} · места", listOf("Место", "№", "Спортсмен", "Этап"), rows)
        }
        for (round in bracket.rounds().asReversed()) {
            val rows = ArrayList<String>()
            for (heat in round.heats) {
                if (heat.bibs.isEmpty()) continue
                val outcome = bracket.outcomes[heat.id] ?: HeatOutcome()
                if (rows.isNotEmpty()) rows += """["","","",""]"""
                for (bib in heat.bibs) {
                    val at = heat.ranking?.indexOf(bib)?.takeIf { it >= 0 }
                    val through = at != null && at < bracket.advance
                    rows += "[${q(if (through) "✓" else "")},${q(pad(bib) + " " + name(bib))},${q(HeatText.result(outcome[bib], bracket.format))},${q(at?.let { (it + 1).toString() }.orEmpty())}]"
                }
            }
            if (rows.isNotEmpty()) tables += table(round.title, listOf("Прошёл", "Спортсмен", "Результат", "Место"), rows.joinToString(","))
        }
        return tables
    }

    private fun athletes(
        current: List<ProtocolEntry>,
        all: List<ProtocolEntry>,
        onCourse: List<Starter>,
        name: (Int) -> String,
        year: (Int) -> Int?,
        benchmarks: Map<Int, Int>,
        bounds: TrainingBounds,
    ): List<String> {
        val shownMode = HashMap<Int, String>()
        current.sortedBy { it.at }.forEach { row ->
            val bib = row.bib ?: return@forEach
            if (row.seconds != null || bib !in shownMode) shownMode[bib] = row.mode
        }
        val places = HashMap<Int, Int>()
        current.map { it.mode }.toSet().forEach { mode ->
            val people = current.filter { it.mode == mode && it.bib != null && it.countsOnBoard() }
                .groupBy { it.bib!! }
                .map { (bib, rows) -> bib to rows.minOf { it.seconds!! } }
                .sortedBy { it.second }
            people.forEach { (bib, best) ->
                // Равное время — одно место на всех.
                if (shownMode[bib] == mode && bib !in places) places[bib] = 1 + people.count { it.second + 0.0005 < best }
            }
        }
        val modes = current.map { it.mode }.toSet()
        val perDay = HashMap<Int, MutableMap<String, Double>>()
        val years = HashMap<Int, Int>()
        for (row in all) {
            if (row.mode !in modes || row.demo) continue
            val bib = row.bib ?: continue
            year(bib)?.let { years[bib] = it }
            if (!row.countsOnBoard()) continue
            val seconds = row.seconds ?: continue
            val key = bounds.seasonKey(row.at) + "|" + row.mode
            val prev = perDay[bib]?.get(key) ?: Double.POSITIVE_INFINITY
            perDay.getOrPut(bib) { HashMap() }[key] = minOf(prev, seconds)
        }
        current.forEach { row -> row.bib?.let { bib -> year(bib)?.let { years[bib] = it } } }
        val bibs = (current.mapNotNull { it.bib } + onCourse.map { it.bib }).toSet().sorted()
        val candidates = bibs.map { bib ->
            AthleteBenchmark.Candidate(bib, years[bib], perDay[bib]?.keys ?: emptySet())
        }
        return bibs.map { bib ->
            val mine = current.filter { it.bib == bib }.sortedBy { it.at }
            val shown = mine.filter { it.mode == shownMode[bib] }
            val times = shown.mapNotNull { it.seconds }
            val last = mine.lastOrNull()
            val days = perDay[bib].orEmpty()
            val keys = days.keys.sorted().takeLast(12)
            val ref = benchmarks[bib] ?: AthleteBenchmark.peer(bib, years[bib], candidates, days.keys)
            val gaps = if (ref == null) emptyList() else AthleteBenchmark.gaps(days, perDay[ref].orEmpty()).takeLast(12)
            val best = times.minOrNull()?.let { TimeFormat.format(it) }
            val lastText = last?.seconds?.let { TimeFormat.format(it) } ?: last?.display
            val lastAt = last?.let { hourMinute(it.at) }
            val running = onCourse.any { it.bib == bib }
            """{"bib":${q(pad(bib))},"name":${q(name(bib))},"best":${json(best)},"last":${json(lastText)},"lastAt":${json(lastAt)},"place":${places[bib]?.toString() ?: "null"},"attempts":${shown.size},"finishes":${mine.size},"onCourse":$running,"year":${years[bib]?.toString() ?: "null"},"dayKeys":[${keys.joinToString(",") { q(it) }}],"dayTimes":[${keys.joinToString(",") { days[it].toString() }}],"ref":${json(ref?.let { pad(it) })},"season":[${gaps.joinToString(",") { ((it.second * 10).let { n -> kotlin.math.round(n) / 10.0 }).toString() }}],"seasonDays":[${gaps.joinToString(",") { q(dayLabel(it.first)) }}]}"""
        }
    }

    fun dayKey(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(ms))

    private fun dayLabel(key: String): String {
        val day = key.take(10)
        if (day.length < 10) return key
        return day.substring(8, 10) + "." + day.substring(5, 7)
    }

    private fun clock(ms: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(ms))

    private fun hourMinute(ms: Long): String =
        SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(ms))

    private fun pad(bib: Int?) = bib?.let { "%03d".format(it) } ?: "—"

    private fun table(title: String, columns: List<String>, rows: String) =
        """{"title":${q(title)},"columns":[${columns.joinToString(",") { q(it) }}],"rows":[${rows}]}"""

    private fun q(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "").replace("\t", " ") + "\""
    private fun json(text: String?) = if (text == null) "null" else q(text)

    private val TEMPLATE = """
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
    """.trimIndent()
}
