package ru.fotofinish.splittime.link

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import ru.fotofinish.splittime.protocol.CourseOverlay
import ru.fotofinish.splittime.protocol.StampFace
import ru.fotofinish.splittime.protocol.VideoStamp
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Впечатывает надпись в каждый кадр ролика, как `CourseVideoExport` на iPhone. */
@OptIn(UnstableApi::class)
object VideoStamper {
    /** Новый ролик `dest`; `skipMs` отрезает начало, `label(мс от начала нового ролика)` — что писать на кадре. */
    suspend fun burn(context: Context, source: File, dest: File, skipMs: Long = 0, label: (Long) -> CourseOverlay) = withContext(Dispatchers.Main) {
        val face = runCatching { Typeface.createFromAsset(context.assets, StampFace.ASSET) }.getOrDefault(Typeface.DEFAULT_BOLD)
        val item = MediaItem.Builder().setUri(Uri.fromFile(source)).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(skipMs).build(),
        ).build()
        val overlay = OverlayEffect(listOf<TextureOverlay>(Stamp(face, label)))
        val edited = EditedMediaItem.Builder(item).setRemoveAudio(true).setEffects(Effects(emptyList(), listOf<Effect>(overlay))).build()
        suspendCancellableCoroutine { wait ->
            val transformer = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) { if (wait.isActive) wait.resume(Unit) }
                    override fun onError(composition: Composition, result: ExportResult, error: ExportException) {
                        if (wait.isActive) wait.resumeWithException(error)
                    }
                }).build()
            dest.delete()
            transformer.start(edited, dest.absolutePath)
            wait.invokeOnCancellation { transformer.cancel() }
        }
    }

    private class Stamp(private val face: Typeface, private val label: (Long) -> CourseOverlay) : BitmapOverlay() {
        private var width = 1080
        private var height = 1920
        private var shown: CourseOverlay? = null
        private var image: Bitmap? = null

        override fun configure(videoSize: Size) {
            super.configure(videoSize)
            width = videoSize.width
            height = videoSize.height
        }

        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val now = label(presentationTimeUs / 1000)
            image?.takeIf { now == shown }?.let { return it }
            shown = now
            return draw(now, width, face).also { image = it }
        }

        /** Снизу по центру, отступ — 2,5 % ширины кадра. */
        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = StaticOverlaySettings.Builder()
            .setBackgroundFrameAnchor(0f, -1f + 2 * width * 0.025f / height).setOverlayFrameAnchor(0f, -1f).build()
    }

    /** Полупрозрачная плашка: номер и имя, крупно время, отсечки и итог. */
    private fun draw(text: CourseOverlay, width: Int, face: Typeface): Bitmap {
        val scale = VideoStamp.scale(width).toFloat()
        val green = Color.rgb((VideoStamp.GREEN_R * 255).toInt(), (VideoStamp.GREEN_G * 255).toInt(), (VideoStamp.GREEN_B * 255).toInt())
        val lines = listOfNotNull(
            text.title.takeIf { it.isNotEmpty() }?.let { Triple(it, 30f, Color.WHITE) },
            Triple(text.clock, 64f, if (text.finished) green else Color.WHITE),
            text.detail?.let { Triple(it, 24f, Color.WHITE) },
            text.result?.let { Triple(it, 26f, Color.WHITE) },
        ).map { (line, size, ink) ->
            line to Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * scale; typeface = face; color = ink }
        }
        val pad = 14 * scale
        val gap = 4 * scale
        fun tall(paint: Paint) = paint.fontMetrics.let { it.descent - it.ascent }
        val w = lines.maxOf { (line, paint) -> paint.measureText(line) } + pad * 2
        val h = lines.map { tall(it.second) }.sum() + gap * (lines.size - 1) + pad * 2
        val bitmap = Bitmap.createBitmap(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.argb((VideoStamp.BAR_ALPHA * 255).toInt(), 0, 0, 0))
        var y = pad
        lines.forEach { (line, paint) ->
            canvas.drawText(line, pad, y - paint.fontMetrics.ascent, paint)
            y += tall(paint) + gap
        }
        return bitmap
    }
}
