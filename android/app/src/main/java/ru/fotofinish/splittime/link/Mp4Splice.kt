package ru.fotofinish.splittime.link

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import ru.fotofinish.splittime.protocol.FinishVideo
import java.io.File
import java.nio.ByteBuffer

/**
 * Склейка кусков ролика финиша: те же отрезки, что посчитал `FinishVideo.splice`.
 * На устройстве это `MediaMuxer`; решение, какие куски и с какого кадра, проверяется без камеры.
 */
object Mp4Splice {
    fun join(files: List<File>, slices: List<FinishVideo.Slice>, out: File): Boolean {
        if (slices.isEmpty()) return false
        out.parentFile?.mkdirs()
        if (out.exists()) out.delete()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var started = false
        try {
            for (slice in slices) {
                val file = files.getOrNull(slice.index) ?: continue
                if (!file.exists() || file.length() == 0L) continue
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file.absolutePath)
                    val video = (0 until extractor.trackCount).firstOrNull { index ->
                        extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                    } ?: continue
                    extractor.selectTrack(video)
                    if (track < 0) {
                        track = muxer.addTrack(extractor.getTrackFormat(video))
                        muxer.start()
                        started = true
                    }
                    extractor.seekTo(slice.fromMs * 1_000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    val buffer = ByteBuffer.allocate(1 shl 20)
                    val info = MediaCodec.BufferInfo()
                    while (true) {
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        val time = extractor.sampleTime
                        if (time >= slice.toMs * 1_000) break
                        if (time >= slice.fromMs * 1_000) {
                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = time - slice.fromMs * 1_000 + slice.timelineMs * 1_000
                            info.flags = extractor.sampleFlags
                            muxer.writeSampleData(track, buffer, info)
                        }
                        if (!extractor.advance()) break
                    }
                } finally {
                    extractor.release()
                }
            }
        } catch (_: RuntimeException) {
            started = false
        } finally {
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
        return started && out.exists() && out.length() > 0L
    }
}
