package ru.fotofinish.splittime.ui

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import ru.fotofinish.splittime.protocol.LiveSnap
import java.io.ByteArrayOutputStream

/** Таблицы страницы для родителей — на листах A4. Публикуется на Яндекс Диске. */
object LivePdf {
    private const val WIDTH = 595
    private const val HEIGHT = 842
    private const val MARGIN = 36f

    fun make(snap: LiveSnap, logo: ByteArray?): ByteArray {
        val doc = PdfDocument()
        var number = 0
        var page: PdfDocument.Page? = null
        var canvas = Canvas()
        var y = MARGIN
        fun newPage() {
            page?.let(doc::finishPage)
            number += 1
            page = doc.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number).create()).also { canvas = it.canvas }
            y = MARGIN
        }
        fun text(value: String, size: Float, bold: Boolean, x: Float, width: Float, color: Int = Color.BLACK) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            canvas.drawText(TextUtils.ellipsize(value, paint, width, TextUtils.TruncateAt.END).toString(), x, y + size, paint)
        }
        newPage()
        val wide = WIDTH - 2 * MARGIN
        logo?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let { image ->
            val w = 40f * image.width / image.height.coerceAtLeast(1)
            canvas.drawBitmap(image, null, RectF(WIDTH - MARGIN - w, y, WIDTH - MARGIN, y + 40f), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        text(snap.title, 18f, true, MARGIN, wide - 60)
        y += 26
        text("${snap.subtitle} · обновлено ${snap.updated}", 10f, false, MARGIN, wide - 60, Color.DKGRAY)
        y += 24
        for (table in snap.tables) {
            if (y > HEIGHT - MARGIN - 60) newPage()
            y += 8
            text(table.title, 13f, true, MARGIN, wide)
            y += 20
            val count = table.columns.size.coerceAtLeast(1)
            val name = table.columns.indexOf("Спортсмен")
            val unit = wide / (count + if (name < 0) 0 else 2)
            fun row(cells: List<String>, bold: Boolean) {
                var x = MARGIN
                cells.take(count).forEachIndexed { i, cell ->
                    val w = if (i == name) unit * 3 else unit
                    text(cell, 9f, bold, x, w - 4, if (bold) Color.DKGRAY else Color.BLACK)
                    x += w
                }
                y += 14
            }
            row(table.columns, true)
            for (cells in table.rows) {
                if (y > HEIGHT - MARGIN) {
                    newPage()
                    row(table.columns, true)
                }
                row(cells, false)
            }
        }
        page?.let(doc::finishPage)
        return ByteArrayOutputStream().also { doc.writeTo(it) }.toByteArray().also { doc.close() }
    }
}
