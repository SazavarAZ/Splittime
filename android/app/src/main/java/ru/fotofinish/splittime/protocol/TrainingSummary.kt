package ru.fotofinish.splittime.protocol

import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Страница итога тренировки, как iOS `TrainingSummary.html`: карточка лучшего времени,
 * таблица и логотип клуба в шапке. Helvetica Neue на этой странице iPhone не использует.
 */
object TrainingSummaryPage {
    data class Row(val bib: Int, val label: String, val best: Double?, val attempts: Int) {
        val progressText: String
            get() {
                val tries = "попыток: $attempts"
                return if (best == null) "$tries · без результата" else tries
            }
    }

    data class Page(
        val date: Long,
        val mode: String,
        val rows: List<Row>,
        val html: String,
        val text: String,
        val fileDay: String,
        val shareText: String,
        val filePath: String = "",
    )

    /** Сотые с запятой, как `TrainingStats.ruSeconds`: 31.48 → «31,48». */
    fun ruSeconds(seconds: Double): String {
        val cs = kotlin.math.floor(kotlin.math.max(0.0, seconds) * 100.0 + 0.00001).toInt()
        return "%d,%02d".format(cs / 100, cs % 100)
    }

    fun dayText(ms: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = ms
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val month = MONTHS[cal.get(Calendar.MONTH)]
        val year = cal.get(Calendar.YEAR)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = "%02d".format(cal.get(Calendar.MINUTE))
        return "$day $month $year, $hour:$minute"
    }

    fun fileDay(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(ms))

    fun label(bib: Int, name: String?): String {
        val short = "№ %03d".format(bib)
        return if (name.isNullOrBlank()) short else "$short · $name"
    }

    fun dataUri(png: ByteArray?): String? {
        if (png == null || png.isEmpty()) return null
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
    }

    /** Ссылка на выложенную страницу, как `CloudLive.publishArchive`: `<папка>/t/<день>/index.html`. */
    fun archiveUrl(bucket: String, folder: String, fileDay: String): String {
        val root = folder.trim().ifBlank { "live" }
        return "https://${S3Signer.HOST}/$bucket/$root/t/$fileDay/index.html"
    }

    fun archiveKey(folder: String, fileDay: String): String {
        val root = folder.trim().ifBlank { "live" }
        return "$root/t/$fileDay/index.html"
    }

    /**
     * Итог последнего дня идущей тренировки. Демо не смешивается с настоящими.
     * Вид гонки — выбранный; если в нём пусто, вид последнего результата.
     */
    fun build(
        items: List<ProtocolEntry>,
        mode: String,
        trainingStart: Long?,
        name: (Int) -> String,
        logoPng: ByteArray?,
        shareLink: String? = null,
    ): Page? {
        val real = if (items.any { !it.demo }) items.filter { !it.demo } else items
        val pool = if (trainingStart == null) real else real.filter { it.at >= trainingStart }
        val lastAt = pool.maxOfOrNull { it.at } ?: return null
        val day = TrainingBounds.startOfDay(lastAt)
        val dayItems = pool.filter { TrainingBounds.startOfDay(it.at) == day }
        var chosen = dayItems.filter { it.mode == mode }
        val usedMode = if (chosen.isNotEmpty()) {
            mode
        } else {
            val lastMode = dayItems.maxByOrNull { it.at }?.mode
            chosen = if (lastMode == null) emptyList() else dayItems.filter { it.mode == lastMode }
            lastMode ?: mode
        }
        val byBib = LinkedHashMap<Int, MutableList<ProtocolEntry>>()
        chosen.sortedBy { it.at }.forEach { row ->
            val bib = row.bib ?: return@forEach
            byBib.getOrPut(bib) { ArrayList() }.add(row)
        }
        val rows = byBib.map { (bib, list) ->
            val attempts = list.count { !isDns(it) }
            val best = list.mapNotNull { it.seconds }.minOrNull()
            Row(bib, label(bib, name(bib)), best, attempts)
        }.filter { it.attempts > 0 }
            .sortedWith(compareBy<Row> { it.best ?: Double.POSITIVE_INFINITY }.thenBy { it.bib })
        if (rows.isEmpty()) return null
        val first = chosen.minOf { it.at }
        val date = if (trainingStart != null && TrainingBounds.sameDay(trainingStart, first)) trainingStart else first
        val dayLabel = dayText(date)
        val body = messenger(dayLabel, usedMode, rows)
        val share = if (shareLink.isNullOrBlank()) body else "$body\n\nРезультаты и протокол: $shareLink"
        return Page(date, usedMode, rows, html(dayLabel, usedMode, rows, logoPng), body, fileDay(date), share)
    }

    fun html(dayText: String, mode: String, rows: List<Row>, logoPng: ByteArray?): String {
        val top = rows.firstOrNull { it.best != null }
        val body = buildString {
            if (top != null) {
                append("<div class=best><div class=cap>Лучшее время</div><div class=big>")
                append(ruSeconds(top.best!!))
                append("</div><div>")
                append(esc(top.label))
                append("</div></div>")
            }
            append("<table><tr><th>#</th><th>Спортсмен</th><th class=r>Лучшее</th></tr>")
            rows.forEachIndexed { index, row ->
                val time = row.best?.let { ruSeconds(it) } ?: "—"
                append("<tr><td>${index + 1}</td><td>")
                append(esc(row.label))
                append("<div class=sub>")
                append(esc(row.progressText))
                append("</div></td><td class='r t'>")
                append(time)
                append("</td></tr>")
            }
            append("</table><p><a class=btn href='protocol.pdf'>Протокол (PDF)</a></p>")
        }
        val logo = dataUri(logoPng)?.let { "<img class=\"logo\" src=\"$it\" alt=\"\">" }.orEmpty()
        return """
        <!doctype html><html lang="ru"><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <meta name="robots" content="noindex,nofollow">
        <title>Тренировка ${esc(dayText)}</title>
        <style>
        body{margin:0;font-family:-apple-system,system-ui,sans-serif;background:#0d0d0f;color:#f2f2f5}
        header{background:#1c1c21;padding:14px 16px;border-bottom:1px solid #2a2a30}
        .logo{float:right;height:44px;max-width:120px;object-fit:contain;background:#fff;border-radius:8px;padding:3px;margin-left:10px}
        h1{font-size:20px;margin:0}.sub{color:#9a9aa5;font-size:13px;margin-top:2px}
        main{padding:12px;max-width:720px;margin:0 auto}
        .best{background:#1c1c21;border-radius:16px;padding:16px;text-align:center;margin-bottom:12px}
        .cap{color:#9a9aa5;font-size:12px;text-transform:uppercase;letter-spacing:1px}
        .big{font-size:44px;font-weight:800;color:#33d966;font-variant-numeric:tabular-nums}
        table{border-collapse:collapse;width:100%;font-size:15px}
        th{color:#9a9aa5;font-weight:600;text-align:left;padding:6px 8px;font-size:12px}
        td{padding:9px 8px;border-top:1px solid #26262c;vertical-align:top}
        .r{text-align:right}.t{font-weight:700;font-variant-numeric:tabular-nums;white-space:nowrap}
        .sub,.up,.down{font-size:12px;margin-top:2px}.up{color:#33d966}.down{color:#ff4d4d}
        .btn{display:block;text-align:center;background:#0a84ff;color:#fff;text-decoration:none;padding:14px;border-radius:14px;font-weight:600}
        footer{color:#5c5c66;font-size:11px;text-align:center;padding:20px}
        </style></head><body>
        <header>$logo<h1>Тренировка ${esc(dayText)}</h1><div class="sub">${esc(mode)}</div></header>
        <main>$body</main><footer>СплитТайм SBL · Ski&amp;Board Liberty</footer>
        </body></html>
        """.trimIndent()
    }

    private fun messenger(dayText: String, mode: String, rows: List<Row>): String {
        val lines = ArrayList<String>()
        lines += "Тренировка $dayText · $mode"
        lines += ""
        rows.forEachIndexed { index, row ->
            val time = row.best?.let { ruSeconds(it) } ?: "—"
            lines += "${index + 1}. ${row.label} — $time (${row.progressText})"
        }
        return lines.joinToString("\n")
    }

    private fun isDns(row: ProtocolEntry): Boolean =
        row.display.equals("DNS", ignoreCase = true) || row.raw.equals("DNS", ignoreCase = true)

    private fun esc(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private val MONTHS = arrayOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    )
}

/** Лицо плашки на кадре. iPhone ставит `HelveticaNeue-Bold`; в сборку входит свободный шрифт той же семьи. */
object StampFace {
    const val ASSET = "fonts/texgyreheros-bold.otf"
    const val FAMILY = "TeX Gyre Heros"
    const val IPHONE_FONT = "HelveticaNeue-Bold"
}
