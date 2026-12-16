package ru.fotofinish.splittime.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import ru.fotofinish.splittime.R
import ru.fotofinish.splittime.protocol.ProtocolPdf
import ru.fotofinish.splittime.protocol.ReportTable
import ru.fotofinish.splittime.protocol.TimeFormat

/**
 * PDF-протокол с логотипом, как `PDFReport` на iPhone: те же размеры, столбцы и цвета.
 * Рисует система, шрифт кладётся в файл — иначе кириллица в других программах не читается.
 */
internal class PdfReport(private val context: Context) {
    private val width = (ProtocolPdf.PAGE_W - 2 * ProtocolPdf.MARGIN).toFloat()
    private val left = ProtocolPdf.MARGIN.toFloat()
    private val bottom = ProtocolPdf.PAGE_H - 40f

    private val orange = Color.rgb(255, 122, 0)
    private val green = Color.rgb(26, 158, 69)
    private val grey = Color.rgb(102, 102, 102)

    private fun face(id: Int): Typeface = ResourcesCompat.getFont(context, id) ?: Typeface.SANS_SERIF
    private val regular = face(R.font.inter_400)
    private val semibold = face(R.font.inter_600)
    private val bold = face(R.font.inter_700)

    private enum class Align { LEFT, CENTER, RIGHT }
    private class Column(val title: String, val width: Float, val align: Align)
    private class Cell(val text: String, val color: Int = Color.BLACK, val face: Typeface)

    fun make(
        table: ReportTable,
        title: String,
        period: String,
        discipline: String,
        conditions: String,
        logo: ByteArray?,
        correction: String? = null,
        now: Date = Date(),
    ): ByteArray {
        val document = PdfDocument()
        val created = SimpleDateFormat("d MMMM yyyy, HH:mm", Locale("ru", "RU")).format(now)
        var number = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun canvas(): Canvas = page!!.canvas

        fun finish() {
            val open = page ?: return
            text(open.canvas, ProtocolPdf.footer(created, number), left, ProtocolPdf.PAGE_H - 26f, width, 7.5f, grey, Align.CENTER)
            document.finishPage(open)
            page = null
        }
        fun newPage() {
            finish()
            number += 1
            page = document.startPage(PdfDocument.PageInfo.Builder(ProtocolPdf.PAGE_W, ProtocolPdf.PAGE_H, number).create())
            y = left
        }
        fun ensure(height: Float) { if (y + height > bottom) newPage() }

        newPage()
        logo?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let { image ->
            // Широкий логотип не должен заходить на заголовок.
            val scale = minOf(64f / image.height.coerceAtLeast(1), 74f / image.width.coerceAtLeast(1))
            canvas().drawBitmap(image, null, RectF(left, y, left + image.width * scale, y + image.height * scale), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        text(canvas(), title, left + 80, y + 4, width - 80, 20f, face = bold)
        text(canvas(), "$period · $discipline", left + 80, y + 32, width - 80, 11f, grey)
        text(canvas(), if (table.bySum) "Места — по сумме двух лучших попыток" else "Места — по лучшей попытке", left + 80, y + 48, width - 80, 9f, orange, face = semibold)
        y += 74
        if (conditions.isNotBlank()) {
            for (line in wrapped("Условия: $conditions", 9.5f)) {
                text(canvas(), line, left, y, width, 9.5f)
                y += 12
            }
            y += 6
        }
        val stats = table.stats
        text(canvas(), "Спортсменов: ${stats.athleteCount}   Попыток: ${stats.attempts}   Финишей: ${stats.times.size}   Сходов (DNF): ${stats.dnf}", left, y, width, 9.5f, grey)
        y += 20

        val columns = columns(table)
        val withSum = columns.any { it.title == SUM }
        fun header() {
            ensure(18f)
            fill(canvas(), Color.rgb(38, 38, 38), y, 16f)
            var x = left
            for (column in columns) {
                text(canvas(), column.title, x + 3, y + 3, column.width - 6, 7.5f, Color.WHITE, column.align, semibold)
                x += column.width
            }
            y += 16
        }

        val bestAll = stats.bestSeconds?.let { TimeFormat.format(it) }
        for (group in table.groups) {
            ensure(50f)
            val heading = table.heading(group)
            if (heading.isNotEmpty() && (table.groups.size > 1 || group.title.isNotEmpty())) {
                text(canvas(), heading, left, y, width, 12f, orange, face = bold)
                y += 18
            }
            header()
            group.rows.forEachIndexed { index, row ->
                if (y + 16 > bottom) {
                    newPage()
                    header()
                }
                if (index % 2 == 1) fill(canvas(), Color.rgb(245, 245, 245), y, 16f)
                val cells = ArrayList<Cell>()
                cells += Cell(row.place?.toString() ?: "—", face = bold)
                cells += Cell(row.bib?.let { "%03d".format(it) } ?: "—", face = semibold)
                cells += Cell(row.name, face = regular)
                repeat(table.attemptColumns) { i ->
                    val shown = row.attempts.getOrNull(i).orEmpty()
                    val top = bestAll != null && shown.removeSuffix("*") == bestAll
                    cells += Cell(shown, if (top) green else Color.BLACK, if (top) bold else regular)
                }
                cells += Cell(row.best?.let { TimeFormat.format(it) } ?: row.attempts.lastOrNull()?.removeSuffix("*") ?: "DNF", if (row.place == 1 && !table.bySum) green else Color.BLACK, bold)
                if (withSum) cells += Cell(row.sum?.let { TimeFormat.format(it) } ?: "—", if (row.place == 1 && table.bySum) green else Color.BLACK, bold)
                cells += Cell(row.gap?.let { TimeFormat.formatGap(abs(it)) }.orEmpty(), grey, regular)
                var x = left
                columns.zip(cells).forEach { (column, cell) ->
                    text(canvas(), cell.text, x + 3, y + 3, column.width - 6, 8.5f, cell.color, column.align, cell.face)
                    x += column.width
                }
                fill(canvas(), Color.rgb(217, 217, 217), y + 15.5f, 0.5f)
                y += 16
            }
            y += 12
        }

        val timed = table.results.filter { ru.fotofinish.splittime.protocol.TrainingBoard.countingSeconds(it) != null }
        fun label(bib: Int?): String {
            if (bib == null) return "без номера"
            val name = stats.people.firstOrNull { it.bib == bib }?.name.orEmpty()
            return "№ %03d".format(bib) + if (name.isBlank()) "" else " · $name"
        }
        fun note(value: String, size: Float, color: Int, face: Typeface = regular) {
            ensure(16f)
            text(canvas(), value, left, y, width, size, color, face = face)
            y += 16
        }
        ensure(50f)
        timed.minByOrNull { it.seconds!! }?.let { note("Лучшее по всем: ${TimeFormat.format(it.seconds!!)} — ${label(it.bib)}", 10f, green, bold) }
        timed.maxByOrNull { it.seconds!! }?.let { note("Худшее по всем: ${TimeFormat.format(it.seconds!!)} — ${label(it.bib)}", 10f, Color.BLACK) }
        stats.average?.let { note("Среднее по всем: ${TimeFormat.format(Math.round(it * 100) / 100.0)}", 10f, grey) }
        if (table.results.any { it.demo }) note("Есть результаты демо-режима.", 9f, orange)
        if (table.results.any { it.manual }) note("* — изменено судьёй вручную.", 9f, grey)
        if (correction != null && table.results.any { !it.manual && !it.demo }) {
            note("Время датчика — с поправкой хода часов ($correction %), на экране датчика — без неё.", 9f, grey)
        }
        finish()
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    /** Столбцы не выходят за лист: сначала уходит «Сумма», потом сужаются попытки. */
    private fun columns(table: ReportTable): List<Column> {
        val count = table.attemptColumns
        val place = 36f
        val bib = 30f
        val best = 50f
        val gap = 44f
        val nameMin = 80f
        var attempt = if (count > 5) 40f else 48f
        var sum = if (table.grouping != ReportTable.RUN && (table.bySum || table.stats.hasTwoRuns)) 60f else 0f
        fun fits() = nameMin + place + bib + count * attempt + best + sum + gap <= width
        if (!fits() && !table.bySum) sum = 0f
        while (!fits() && attempt > 26f) attempt -= 2f
        val name = maxOf(nameMin, width - place - bib - count * attempt - best - sum - gap)
        return buildList {
            add(Column("Место", place, Align.CENTER))
            add(Column("№", bib, Align.CENTER))
            add(Column("Спортсмен", name, Align.LEFT))
            repeat(count) { add(Column("${it + 1}-я", attempt, Align.RIGHT)) }
            add(Column("Лучшее", best, Align.RIGHT))
            if (sum > 0f) add(Column(SUM, sum, Align.RIGHT))
            add(Column("Отстав.", gap, Align.RIGHT))
        }
    }

    private fun paint(size: Float, color: Int, face: Typeface) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = size
        this.color = color
        typeface = face
        fontFeatureSettings = "tnum"
    }

    private fun text(canvas: Canvas, value: String, x: Float, top: Float, room: Float, size: Float, color: Int = Color.BLACK, align: Align = Align.LEFT, face: Typeface = regular) {
        if (value.isEmpty()) return
        val paint = paint(size, color, face)
        val shown = TextUtils.ellipsize(value, paint, room, TextUtils.TruncateAt.END).toString()
        val free = room - paint.measureText(shown)
        val shift = when (align) {
            Align.LEFT -> 0f
            Align.CENTER -> free / 2
            Align.RIGHT -> free
        }
        canvas.drawText(shown, x + shift, top + size, paint)
    }

    private fun wrapped(value: String, size: Float): List<String> {
        val paint = paint(size, Color.BLACK, regular)
        val lines = ArrayList<String>()
        var line = ""
        for (word in value.split(' ', '\n').filter { it.isNotEmpty() }) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (line.isNotEmpty() && paint.measureText(next) > width) {
                lines += line
                line = word
            } else {
                line = next
            }
        }
        if (line.isNotEmpty()) lines += line
        return lines
    }

    private fun fill(canvas: Canvas, color: Int, top: Float, height: Float) =
        canvas.drawRect(left, top, left + width, top + height, Paint().apply { this.color = color })

    private companion object {
        const val SUM = "Сумма 2 лучш."
    }
}
