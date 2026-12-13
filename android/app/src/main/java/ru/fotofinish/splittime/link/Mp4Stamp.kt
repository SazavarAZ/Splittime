package ru.fotofinish.splittime.link

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.view.Surface
import ru.fotofinish.splittime.protocol.StampFace
import ru.fotofinish.splittime.protocol.VideoStamp
import java.io.File

/**
 * Впечатывает время заезда в кадры ролика, как `CourseVideoExport.stamp`.
 * Что писать и где — `VideoStamp`. Шрифт — `StampFace`: TeX Gyre Heros Bold вместо HelveticaNeue-Bold.
 */
object Mp4Stamp {
    @Volatile
    var typeface: Typeface? = null

    fun load(assets: android.content.res.AssetManager) {
        typeface = Typeface.createFromAsset(assets, StampFace.ASSET)
    }
    fun burn(source: File, dest: File, originWall: Long, finishAt: Long, total: Double?): Boolean {
        if (!source.exists() || source.length() == 0L) return false
        dest.parentFile?.mkdirs()
        if (dest.exists()) dest.delete()
        val retriever = MediaMetadataRetriever()
        val extractor = MediaExtractor()
        try {
            retriever.setDataSource(source.absolutePath)
            extractor.setDataSource(source.absolutePath)
            val video = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return false
            val format = extractor.getTrackFormat(video)
            val width = format.getInteger(MediaFormat.KEY_WIDTH).let { it - it % 2 }
            val height = format.getInteger(MediaFormat.KEY_HEIGHT).let { it - it % 2 }
            if (width < 2 || height < 2) return false
            val fps = if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                format.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(1, 60)
            } else {
                30
            }
            val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val times = ArrayList<Long>()
            if (duration > 0L) {
                val step = 1_000_000L / fps
                var at = 0L
                while (at < duration) {
                    times += at
                    at += step
                }
            }
            if (times.isEmpty()) return false
            return encode(retriever, times, width, height, fps, dest, originWall, finishAt, total)
        } catch (_: RuntimeException) {
            dest.delete()
            return false
        } finally {
            runCatching { retriever.release() }
            runCatching { extractor.release() }
        }
    }

    fun paint(canvas: Canvas, width: Int, height: Int, wall: Long, finishAt: Long, total: Double?) {
        val stamp = VideoStamp.label(width, total, finishAt, wall)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = stamp.fontPx.toFloat()
            typeface = this@Mp4Stamp.typeface ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            color = Color.rgb((stamp.red * 255).toInt(), (stamp.green * 255).toInt(), (stamp.blue * 255).toInt())
        }
        val pad = stamp.padPx.toFloat()
        val textWidth = text.measureText(stamp.text)
        val metrics = text.fontMetrics
        val textHeight = metrics.descent - metrics.ascent
        val barWidth = textWidth + pad * 2
        val barHeight = textHeight + pad * 2
        val left = (width - barWidth) / 2f
        val bottom = height - stamp.bottomGapPx.toFloat()
        val top = bottom - barHeight
        val bar = Paint().apply { color = Color.argb((VideoStamp.BAR_ALPHA * 255).toInt(), 0, 0, 0) }
        canvas.drawRect(left, top, left + barWidth, bottom, bar)
        canvas.drawText(stamp.text, width / 2f, top + pad - metrics.ascent, text)
    }

    private fun encode(
        retriever: MediaMetadataRetriever,
        times: List<Long>,
        width: Int,
        height: Int,
        fps: Int,
        dest: File,
        originWall: Long,
        finishAt: Long,
        total: Double?,
    ): Boolean {
        val format = MediaFormat.createVideoFormat("video/avc", width, height)
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        format.setInteger(MediaFormat.KEY_BIT_RATE, 2_000_000)
        format.setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        val codec = MediaCodec.createEncoderByType("video/avc")
        val muxer = MediaMuxer(dest.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var started = false
        var wrote = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            val info = MediaCodec.BufferInfo()
            fun drain(end: Boolean) {
                if (end) codec.signalEndOfInputStream()
                while (true) {
                    val id = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                    when {
                        id == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return else continue
                        id == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!started) {
                                track = muxer.addTrack(codec.outputFormat)
                                muxer.start()
                                started = true
                            }
                        }
                        id >= 0 -> {
                            val buffer = codec.getOutputBuffer(id)
                            if (buffer != null && info.size > 0 && started) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                muxer.writeSampleData(track, buffer, info)
                                wrote = true
                            }
                            codec.releaseOutputBuffer(id, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                        }
                    }
                }
            }
            val frameUs = 1_000_000L / fps
            times.forEachIndexed { index, timeUs ->
                val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: return@forEachIndexed
                val canvas = surface.lockHardwareCanvas()
                canvas.drawColor(Color.BLACK)
                canvas.drawBitmap(frame, null, Rect(0, 0, width, height), null)
                paint(canvas, width, height, originWall + timeUs / 1000, finishAt, total)
                surface.unlockCanvasAndPost(canvas)
                frame.recycle()
                drain(false)
                info.presentationTimeUs = index * frameUs
            }
            drain(true)
        } catch (_: RuntimeException) {
            wrote = false
        } finally {
            runCatching { if (started) muxer.stop() }
            runCatching { muxer.release() }
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
        if (!wrote || !dest.exists() || dest.length() == 0L) {
            dest.delete()
            return false
        }
        return true
    }
}
