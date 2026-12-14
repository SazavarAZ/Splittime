package ru.fotofinish.splittime.ui

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import ru.fotofinish.splittime.link.Mp4Splice
import ru.fotofinish.splittime.link.Mp4Stamp
import ru.fotofinish.splittime.protocol.BibRecognition
import ru.fotofinish.splittime.protocol.FinishClip
import ru.fotofinish.splittime.protocol.FinishVideo
import ru.fotofinish.splittime.protocol.StableReading
import java.io.File

/** Камера номера, как iOS `BibScannerView`: цифры 1–999, номер из списка важнее, три кадра подряд. */
@Composable
fun BibCamera(known: Set<Int>, onPick: (Int) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val reading = remember { StableReading() }
    var caption by remember { mutableStateOf("Наведите рамку на нагрудный номер") }
    val preview = remember { PreviewView(context) }
    DisposableEffect(Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        future.addListener({
            val provider = future.get()
            val previewUse = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
            val analysis = ImageAnalysis.Builder().build()
            analysis.setAnalyzer(executor) { image ->
                val media = image.image
                if (media == null) {
                    image.close()
                    return@setAnalyzer
                }
                val input = InputImage.fromMediaImage(media, image.imageInfo.rotationDegrees)
                recognizer.process(input).addOnCompleteListener {
                    val lines = if (it.isSuccessful) it.result.textBlocks.map { block -> block.text } else emptyList()
                    val stable = reading.feed(BibRecognition.pick(BibRecognition.numbers(lines), known))
                    caption = when {
                        stable != null -> "№ %03d".format(stable)
                        reading.value != null -> "Вижу № ${reading.value}…"
                        else -> "Наведите рамку на нагрудный номер"
                    }
                    image.close()
                }
            }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(owner, androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA, previewUse, analysis)
            }
        }, executor)
        onDispose { runCatching { future.get().unbindAll() } }
    }
    Column {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxWidth().height(220.dp))
        Text(caption, color = RaceColors.text, fontSize = 18.sp)
        val stable = caption.removePrefix("№ ").toIntOrNull()
        if (stable != null) SmallAction("Поставить № %03d".format(stable), RaceColors.accent) { onPick(stable) }
        SmallAction("Закрыть", RaceColors.cardHi, mark = "xmark") { onClose() }
    }
}

/**
 * Ролик финиша, как iOS: пока камера включена, пишутся куски по 2 с (хранятся 14 с).
 * Новый финиш ждёт 2 с и ещё 0,3 с, затем куски, попавшие в окно «3 с до — 2 с после»,
 * склеиваются в файл `<id>.mp4`, и в кадры впечатывается время заезда.
 */
@Composable
fun FinishCamera(latestId: Long?, latestAt: Long?, total: Double?, fileName: String?, previewHeight: androidx.compose.ui.unit.Dp = 180.dp, onClose: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf("Камера финиша") }
    var armed by remember { mutableStateOf(false) }
    val capture = remember { VideoCapture.withOutput(Recorder.Builder().build()) }
    val preview = remember { PreviewView(context) }
    val pieces = remember { mutableListOf<Piece>() }
    var pending by remember { mutableStateOf<ClipJob?>(null) }
    var spliced by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        val provider = ProcessCameraProvider.getInstance(context).get()
        val previewUse = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
        runCatching {
            provider.unbindAll()
            provider.bindToLifecycle(owner, androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA, previewUse, capture)
            status = "Камера готова"
        }.onFailure { status = "Камеры нет" }
    }
    LaunchedEffect(latestId, armed) {
        if (armed && latestId != null && latestAt != null && latestId != spliced) {
            pending = ClipJob(latestId, latestAt, fileName ?: FinishClip.fileName(latestId), total)
        }
    }
    LaunchedEffect(armed) {
        if (!armed) return@LaunchedEffect
        val dir = File(context.filesDir, "FinishVideos").apply { mkdirs() }
        while (isActive && armed) {
            val start = System.currentTimeMillis()
            val file = File(dir, "seg-$start.mp4")
            val done = CompletableDeferred<Unit>()
            val recording = capture.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
                .start(ContextCompat.getMainExecutor(context)) { event ->
                    if (event is VideoRecordEvent.Finalize) done.complete(Unit)
                }
            status = "Кусок ${pieces.size + 1}"
            delay(FinishVideo.SEGMENT_MS)
            recording.stop()
            withTimeoutOrNull(1_500) { done.await() }
            val end = System.currentTimeMillis()
            pieces += Piece(file, start, end)
            val kept = FinishClip.dropOlderThan(pieces.map { it.start to it.end }, end).toSet()
            pieces.removeAll { (it.start to it.end) !in kept }
            val job = pending
            if (job != null && end >= job.at + FinishVideo.SPLICE_WAIT_MS) {
                val plan = FinishVideo.splice(pieces.map { FinishVideo.Segment(it.start, it.end) }, job.at)
                val out = File(dir, job.name)
                val wrote = Mp4Splice.join(pieces.map { it.file }, plan, out)
                val origin = plan.firstOrNull()?.let { slice -> pieces.getOrNull(slice.index)?.start?.plus(slice.fromMs) }
                val stamped = if (wrote && origin != null) File(dir, "stamp-${job.name}") else null
                val burned = if (stamped != null) Mp4Stamp.burn(out, stamped, origin!!, job.at, job.total) else false
                if (burned && stamped != null && stamped.exists()) {
                    out.delete()
                    stamped.renameTo(out)
                } else {
                    stamped?.delete()
                }
                spliced = job.id
                pending = null
                status = if (wrote) "Ролик ${out.name}" else "В окне финиша нет кусков"
            }
        }
    }
    Column {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxWidth().height(previewHeight))
        Text(status, color = RaceColors.secondary, fontSize = 13.sp)
        SmallAction(if (armed) "Стоп" else "Писать кусками", RaceColors.accent) { armed = !armed }
        SmallAction("Закрыть", RaceColors.cardHi, mark = "xmark") {
            armed = false
            onClose()
        }
    }
}

/** Один ролик заезда целиком: старт записи, стоп, номер и границы времени. */
@Composable
fun CourseRunCamera(
    onSaved: (file: String, bib: Int?, start: Long, end: Long) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf("Камера трассы") }
    var bibText by remember { mutableStateOf("") }
    var active by remember { mutableStateOf<androidx.camera.video.Recording?>(null) }
    val capture = remember { VideoCapture.withOutput(Recorder.Builder().build()) }
    val preview = remember { PreviewView(context) }
    LaunchedEffect(Unit) {
        val provider = ProcessCameraProvider.getInstance(context).get()
        val previewUse = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
        runCatching {
            provider.unbindAll()
            provider.bindToLifecycle(owner, androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA, previewUse, capture)
            status = "Камера готова"
        }.onFailure { status = "Камеры нет" }
    }
    Column {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxWidth().height(220.dp))
        Text(status, color = RaceColors.secondary, fontSize = 13.sp)
        Field("Номер", bibText, number = true) { bibText = it.filter { ch -> ch.isDigit() }.take(3) }
        SmallAction(if (active == null) "Снять заезд" else "Стоп", RaceColors.accent) {
            if (active == null) {
                val dir = File(context.filesDir, "FinishVideos").apply { mkdirs() }
                val name = "course-${System.currentTimeMillis()}.mp4"
                val file = File(dir, name)
                val began = System.currentTimeMillis()
                active = capture.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
                    .start(ContextCompat.getMainExecutor(context)) { event ->
                        if (event is VideoRecordEvent.Finalize) {
                            val bib = bibText.toIntOrNull()?.takeIf { it in 1..998 }
                            onSaved(name, bib, began, System.currentTimeMillis())
                            status = "Ролик $name"
                        }
                    }
                status = "Запись"
            } else {
                active?.stop()
                active = null
            }
        }
        SmallAction("Закрыть", RaceColors.cardHi, mark = "xmark") {
            active?.stop()
            active = null
            onClose()
        }
    }
}

private data class Piece(val file: File, val start: Long, val end: Long)
private data class ClipJob(val id: Long, val at: Long, val name: String, val total: Double?)
