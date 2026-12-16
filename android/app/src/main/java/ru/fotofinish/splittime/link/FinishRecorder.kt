package ru.fotofinish.splittime.link

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.hardware.display.DisplayManager
import android.media.MediaMuxer
import android.os.SystemClock
import android.util.Size
import android.view.Display
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.fotofinish.splittime.protocol.CourseOverlay
import ru.fotofinish.splittime.protocol.FinishVideo
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Видео финиша, как `FinishVideoRecorder` на iPhone: пока камера включена, последние 14 секунд держатся в памяти
 * без разрывов, а вокруг каждого финиша (3 с до и 2 с после) сохраняется ролик с впечатанным временем.
 */
object FinishRecorder {
    enum class State { OFF, NO_PERMISSION, NO_CAMERA, RUNNING }

    var state by mutableStateOf(State.OFF)
        private set

    private val frames = Executors.newSingleThreadScheduledExecutor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var displays: DisplayManager? = null
    private var turn = 0 // номер включения: камера, открывшаяся после «Выключить», не нужна
    private var view: PreviewView? = null
    private var tape: Tape? = null // только на frames

    fun directory(context: Context): File = File(context.filesDir, "FinishVideos").apply { mkdirs() }

    fun denied() { state = State.NO_PERMISSION }

    /** Разрешение на камеру уже должно быть. */
    fun start(context: Context, owner: LifecycleOwner) {
        if (state == State.RUNNING) return
        val app = context.applicationContext
        val mine = ++turn
        val future = ProcessCameraProvider.getInstance(app)
        future.addListener({
            if (mine != turn || owner.lifecycle.currentState == Lifecycle.State.DESTROYED) return@addListener
            state = runCatching {
                val camera = future.get()
                val size = ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()
                val shown = Preview.Builder().build()
                val analysis = ImageAnalysis.Builder().setResolutionSelector(size).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(frames) { image -> image.use { runCatching { record(it) } } }
                camera.unbindAll()
                camera.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, shown, analysis)
                shown.surfaceProvider = view?.surfaceProvider
                provider = camera
                preview = shown
                this.analysis = analysis
                displays = app.getSystemService(DisplayManager::class.java)?.also { it.registerDisplayListener(turns, null) }
                follow()
                State.RUNNING
            }.getOrElse { State.NO_CAMERA }
            // Экран уничтожен — камера отвязана вместе с ним: «● запись» больше не правда.
            if (state == State.RUNNING) owner.lifecycle.addObserver(LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_DESTROY && mine == turn) stop()
            })
        }, ContextCompat.getMainExecutor(app))
    }

    fun stop() {
        turn += 1
        if (state == State.RUNNING) provider?.unbindAll()
        displays?.unregisterDisplayListener(turns)
        displays = null
        preview = null
        analysis = null
        state = State.OFF
        frames.execute { tape?.close(); tape = null }
    }

    /** Телефон повернули: ролик и картинка на экране — по новому положению. */
    private val turns = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) = follow()
    }

    private fun follow() {
        val now = displays?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: return
        preview?.targetRotation = now
        analysis?.targetRotation = now
    }

    fun attach(target: PreviewView) {
        view = target
        preview?.surfaceProvider = target.surfaceProvider
    }

    fun detach(target: PreviewView) {
        if (view !== target) return
        view = null
        preview?.surfaceProvider = null
    }

    private fun record(image: ImageProxy) {
        val turn = image.imageInfo.rotationDegrees
        val old = tape
        val now = if (old == null || old.width != image.width || old.height != image.height || old.rotation != turn) {
            old?.close()
            Tape(image.width, image.height, turn).also { tape = it }
        } else old
        now.add(image)
    }

    /** Ролик вокруг финиша `at`: сохраняется через пару секунд, `done` — когда файл готов. */
    fun captureFinish(context: Context, at: Long, total: Double?, name: String, done: () -> Unit) {
        if (state != State.RUNNING) return
        val app = context.applicationContext
        val wait = (at + FinishVideo.SPLICE_WAIT_MS - System.currentTimeMillis()).coerceAtLeast(0)
        frames.schedule({
            val raw = File(app.cacheDir, "finish-$name")
            val origin = runCatching { tape?.save(raw, at - FinishVideo.PRE_ROLL_MS, at + FinishVideo.POST_ROLL_MS) }.getOrNull()
            if (origin == null) raw.delete() else scope.launch {
                val out = File(directory(app), name)
                val temp = File(app.cacheDir, "stamp-$name")
                val skip = (at - FinishVideo.PRE_ROLL_MS - origin).coerceAtLeast(0)
                val ok = runCatching { VideoStamper.burn(app, raw, temp, skip) { ms -> CourseOverlay.finish(total, at, origin + skip + ms) } }.isSuccess
                withContext(Dispatchers.IO) {
                    // Впечатать не вышло — ролик без времени лучше, чем никакого.
                    (if (ok) temp else raw).copyTo(out, overwrite = true)
                    raw.delete()
                    temp.delete()
                }
                done()
            }
        }, wait, TimeUnit.MILLISECONDS)
    }

    private class Sample(val data: ByteArray, val ptsUs: Long, val wall: Long, val key: Boolean)

    /** Кадры камеры, сжатые на ходу; в памяти — последние 14 секунд. */
    private class Tape(val width: Int, val height: Int, val rotation: Int) {
        private val ring = ArrayDeque<Sample>()
        private val walls = HashMap<Long, Long>()
        private val info = MediaCodec.BufferInfo()
        private var lastPts = 0L
        private val codec = MediaCodec.createEncoderByType("video/avc").apply {
            val format = MediaFormat.createVideoFormat("video/avc", this@Tape.width, this@Tape.height)
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            format.setInteger(MediaFormat.KEY_BIT_RATE, 10_000_000)
            format.setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0) // каждый кадр опорный: ролик режется точно по кадру
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            start()
        }

        fun add(image: ImageProxy) {
            // Момент съёмки кадра, а не его прихода сюда. Часы камеры — с учётом сна телефона или без него.
            val stamp = image.imageInfo.timestamp
            val age = listOf(SystemClock.elapsedRealtimeNanos() - stamp, System.nanoTime() - stamp)
                .filter { it in 0..1_000_000_000L }.minOrNull() ?: 0L
            val wall = System.currentTimeMillis() - age / 1_000_000
            val pts = maxOf(stamp / 1000, lastPts + 1)
            val slot = codec.dequeueInputBuffer(20_000)
            if (slot >= 0) {
                val target = codec.getInputImage(slot)
                if (target != null) for (i in 0..2) {
                    val from = image.planes[i]
                    val to = target.planes[i]
                    val w = if (i == 0) width else width / 2
                    val h = if (i == 0) height else height / 2
                    copy(from.buffer, from.rowStride, from.pixelStride, to.buffer, to.rowStride, to.pixelStride, w, h)
                }
                codec.queueInputBuffer(slot, 0, width * height * 3 / 2, pts, 0)
                walls[pts] = wall
                lastPts = pts
            }
            drain(0)
            while (ring.isNotEmpty() && wall - ring.first().wall > FinishVideo.KEEP_MS) ring.removeFirst()
        }

        private fun copy(src: ByteBuffer, srcRow: Int, srcStep: Int, dst: ByteBuffer, dstRow: Int, dstStep: Int, w: Int, h: Int) {
            val from = ByteArray((w - 1) * srcStep + 1)
            val to = ByteArray((w - 1) * dstStep + 1)
            for (y in 0 until h) {
                src.position(y * srcRow)
                src.get(from)
                if (srcStep == 1 && dstStep == 1) {
                    dst.position(y * dstRow)
                    dst.put(from)
                } else {
                    // Соседняя плоскость лежит вперемешку: её байты читаются и возвращаются на место.
                    if (dstStep > 1) { dst.position(y * dstRow); dst.get(to) }
                    for (x in 0 until w) to[x * dstStep] = from[x * srcStep]
                    dst.position(y * dstRow)
                    dst.put(to)
                }
            }
        }

        private fun drain(waitUs: Long) {
            while (true) {
                val id = codec.dequeueOutputBuffer(info, waitUs)
                if (id == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
                if (id < 0) return
                val wall = walls.remove(info.presentationTimeUs)
                if (wall != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val data = ByteArray(info.size)
                    codec.getOutputBuffer(id)?.apply { position(info.offset); get(data) }
                    ring.addLast(Sample(data, info.presentationTimeUs, wall, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0))
                }
                codec.releaseOutputBuffer(id, false)
            }
        }

        /** Пишет кусок в файл. Возвращает время первого кадра по часам телефона, null — кадров нет. */
        fun save(out: File, from: Long, to: Long): Long? {
            drain(50_000)
            val first = ring.indexOfLast { it.key && it.wall <= from }.takeIf { it >= 0 } ?: ring.indexOfFirst { it.key }
            if (first < 0) return null
            val part = ring.drop(first).filter { it.wall <= to }
            if (part.size < 2) return null
            val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                muxer.setOrientationHint(rotation)
                val track = muxer.addTrack(codec.outputFormat)
                muxer.start()
                val mark = MediaCodec.BufferInfo()
                part.forEach { sample ->
                    mark.set(0, sample.data.size, sample.ptsUs - part[0].ptsUs, if (sample.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(track, ByteBuffer.wrap(sample.data), mark)
                }
                muxer.stop()
            } finally {
                muxer.release()
            }
            return part[0].wall
        }

        fun close() {
            runCatching { codec.stop() }
            codec.release()
            ring.clear()
        }
    }
}
