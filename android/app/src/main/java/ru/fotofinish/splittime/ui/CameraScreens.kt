package ru.fotofinish.splittime.ui

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import ru.fotofinish.splittime.protocol.BibRecognition
import ru.fotofinish.splittime.protocol.StableReading

/** Камера номера, как iOS `BibScannerView`: цифры 1–999, номер из списка важнее, три кадра подряд. */
@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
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
                        stable != null -> "№ %03d".format(java.util.Locale.ROOT, stable)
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
        if (stable != null) SmallAction("Поставить № %03d".format(java.util.Locale.ROOT, stable), RaceColors.accent) { onPick(stable) }
        SmallAction("Закрыть", RaceColors.cardHi, mark = "xmark") { onClose() }
    }
}
