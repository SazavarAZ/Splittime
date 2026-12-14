package ru.fotofinish.splittime.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import ru.fotofinish.splittime.protocol.ReceiptRibbon
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Системное окно печати с той же лентой, что `ReceiptPrint.pdf` на iPhone.
 * AirPrint — окно iPhone. Здесь содержимое то же, принтер выбирает Android.
 */
fun printRibbon(context: Context, title: String, lines: List<String>, width: ReceiptRibbon.Width) {
    val activity = context.findActivity() ?: return
    val pageWidth = width.points().toInt().coerceAtLeast(1)
    val font = width.fontSize().toFloat()
    val lineH = font * 1.45f
    val margin = 6f
    val date = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale("ru"))
        .format(Instant.now().atZone(ZoneId.systemDefault()))
    val rows = ArrayList<Pair<String, String?>>()
    rows += title to null
    rows += date to null
    rows += "-".repeat(width.dashes()) to null
    lines.forEach { line ->
        val parts = line.split('\t', limit = 2)
        rows += parts[0] to parts.getOrNull(1)
    }
    rows += "-".repeat(width.dashes()) to null
    rows += "СплитТайм SBL" to null
    val height = (margin * 2 + lineH * rows.size).toInt().coerceAtLeast(1)
    val document = PdfDocument()
    val page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, height, 1).create())
    val paint = Paint().apply {
        isAntiAlias = true
        textSize = font
        typeface = Typeface.MONOSPACE
        color = Color.BLACK
    }
    val bold = Paint(paint).apply {
        textSize = font + 2
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    var y = margin + font
    rows.forEachIndexed { index, (left, right) ->
        val ink = if (index == 0) bold else paint
        page.canvas.drawText(left, margin, y, ink)
        if (right != null) {
            page.canvas.drawText(right, pageWidth - margin - ink.measureText(right), y, ink)
        }
        y += lineH
    }
    document.finishPage(page)
    val adapter = object : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: android.os.CancellationSignal?,
            callback: LayoutResultCallback,
            extras: android.os.Bundle?,
        ) {
            callback.onLayoutFinished(
                PrintDocumentInfo.Builder("$title — лента ${width.title}")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build(),
                true,
            )
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: android.os.ParcelFileDescriptor?,
            cancellationSignal: android.os.CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            destination?.let { out -> FileOutputStream(out.fileDescriptor).use { document.writeTo(it) } }
            document.close()
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        }
    }
    val manager = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
    manager.print("$title — лента ${width.title}", adapter, PrintAttributes.Builder().build())
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
