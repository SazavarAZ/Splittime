package ru.fotofinish.splittime.ui

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.view.OrientationEventListener
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.fotofinish.splittime.link.FinishRecorder
import ru.fotofinish.splittime.link.VideoStamper
import ru.fotofinish.splittime.protocol.ClipCard
import ru.fotofinish.splittime.protocol.ClipPair
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.CourseClip
import ru.fotofinish.splittime.protocol.CourseClipMatch
import ru.fotofinish.splittime.protocol.CourseOverlay
import ru.fotofinish.splittime.protocol.FinishVideo
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.SharedSession
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TrainingBounds
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Видео финиша и трассы: съёмка, просмотр с временем поверх кадра, сравнение — FinishVideo.swift и CourseVideo.swift. */

private val glass = Color.Black.copy(alpha = 0.45f)
private val paneBlue = Color(0xFF0091FF)
private const val NO_CAMERA_ACCESS = "Нет доступа к камере: Настройки телефона → Приложения → «СплитТайм SBL» → Разрешения → Камера."

/** Спрашивает доступ к камере, если его ещё нет, и выполняет действие. */
@Composable
internal fun rememberCameraGate(onDenied: () -> Unit): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pending?.invoke() else onDenied()
        pending = null
    }
    return { action ->
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) action()
        else { pending = action; ask.launch(Manifest.permission.CAMERA) }
    }
}

/** Плашка поверх кадра: номер и имя, время, отсечки, итог. */
@Composable
internal fun OverlayLabel(text: CourseOverlay, modifier: Modifier = Modifier, compact: Boolean = false) = Column(
    modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    if (text.title.isNotEmpty()) Text(text.title, color = Color.White, fontSize = if (compact) 12.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    DigitText(text.clock, if (compact) 26.sp else 40.sp, if (text.finished) RaceColors.best else Color.White)
    text.detail?.let { Text(it, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    if (!compact) text.result?.let { Text(it, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}

// MARK: видео финиша

/** Камера финиша с текущим временем поверх кадра. */
@Composable
internal fun FinishPreview(ui: UiState, modifier: Modifier = Modifier) = Box(modifier.clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.BottomCenter) {
    AndroidView(
        factory = { PreviewView(it).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; FinishRecorder.attach(this) } },
        onRelease = { FinishRecorder.detach(it) },
        modifier = Modifier.fillMaxSize(),
    )
    val now = rememberNow(50)
    val last = ui.results.maxByOrNull { it.at }
    val riders = ui.course.sortedByDescending { it.bib == ui.nextFinisher }
    OverlayLabel(
        CourseOverlay.live(now, riders, last) { bib -> ui.athletes.firstOrNull { it.bib == bib }?.name } ?: CourseOverlay("На трассе никого", "0.00", false),
        Modifier.padding(8.dp),
    )
}

/** Карточка «Видео финиша» на вкладке «Тренировка» — телефон на финише. */
@Composable
internal fun FinishCameraCard(ui: UiState) = RaceCard(8) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val gate = rememberCameraGate { FinishRecorder.denied() }
    val state = FinishRecorder.state
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionLabel("Видео финиша", RaceColors.accent)
        Spacer(Modifier.weight(1f))
        Text(
            when (state) {
                FinishRecorder.State.RUNNING -> "● запись"
                FinishRecorder.State.OFF -> "выключено"
                FinishRecorder.State.NO_PERMISSION -> "нет доступа"
                FinishRecorder.State.NO_CAMERA -> "нет камеры"
            },
            color = if (state == FinishRecorder.State.RUNNING) RaceColors.best else RaceColors.worst, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        )
    }
    if (state == FinishRecorder.State.OFF || state == FinishRecorder.State.NO_PERMISSION) {
        ProminentButton("Включить видео финиша", Modifier.fillMaxWidth(), "video.fill", height = 50) { gate { FinishRecorder.start(context, owner) } }
    }
    if (state == FinishRecorder.State.RUNNING) {
        FinishPreview(ui, Modifier.fillMaxWidth().height(260.dp))
        Text(
            "Наведите камеру на линию финиша. Вокруг каждого финиша сохраняется ролик: 3 с до и 2 с после, внизу — время заезда. Смотреть — в протоколе, значок камеры у результата.",
            color = RaceColors.secondary, fontSize = 11.sp, lineHeight = 14.sp,
        )
        SmallAction("Выключить видео", RaceColors.worst, Modifier.fillMaxWidth(), "video.slash.fill", minHeight = 42.dp, weight = FontWeight.Normal) { FinishRecorder.stop() }
    }
    if (state == FinishRecorder.State.NO_PERMISSION) Text(NO_CAMERA_ACCESS, color = RaceColors.secondary, fontSize = 12.sp, lineHeight = 16.sp)
}

// MARK: плеер

/** Плеер и текущая позиция в секундах от начала ролика. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class ClipModel(context: Context, path: String) {
    val player: ExoPlayer = ExoPlayer.Builder(context).build()
    var time by mutableDoubleStateOf(0.0)
    var length by mutableDoubleStateOf(0.0)
    var aspect by mutableFloatStateOf(9f / 16f)
    var broken by mutableStateOf(false)

    init {
        player.setSeekParameters(SeekParameters.EXACT)
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) { if (size.width > 0 && size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height }
            override fun onPlayerError(error: PlaybackException) { broken = true }
        })
        player.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(File(path))))
        player.prepare()
    }

    fun refresh() {
        time = player.currentPosition / 1000.0
        if (player.duration > 0) length = player.duration / 1000.0
    }

    fun play(rate: Float) {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.setPlaybackSpeed(rate)
        player.play()
    }

    fun seek(seconds: Double) {
        player.seekTo((maxOf(0.0, seconds) * 1000).toLong())
        time = maxOf(0.0, seconds)
    }

    fun step(frames: Int) {
        player.pause()
        val rate = player.videoFormat?.frameRate?.takeIf { it > 1f } ?: 30f
        seek((time + frames / rate).coerceAtMost(maxOf(length, time)))
    }
}

@Composable
internal fun rememberClip(path: String): ClipModel {
    val context = LocalContext.current
    val model = remember(path) { ClipModel(context.applicationContext, path) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(model) {
        val watch = androidx.lifecycle.LifecycleEventObserver { _, event -> if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) model.player.pause() }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch); model.player.release() }
    }
    LaunchedEffect(model) { while (true) withFrameMillis { model.refresh() } }
    return model
}

/** Кадр ролика целиком, без системных кнопок. */
@Composable
internal fun ClipFrame(model: ClipModel, modifier: Modifier = Modifier) = Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
    AndroidView(
        factory = { TextureView(it).also(model.player::setVideoTextureView) },
        onRelease = { model.player.clearVideoTextureView(it) },
        modifier = Modifier.aspectRatio(model.aspect, matchHeightConstraintsFirst = model.aspect < 1f),
    )
    if (model.broken) Text("Ролик не открывается.", color = Color.White, fontSize = 15.sp)
}

@androidx.compose.runtime.Composable
@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun IosSlider(value: Float, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, onChange: (Float) -> Unit) = Slider(
    value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range, modifier = modifier.height(32.dp),
    thumb = { Box(Modifier.size(width = 38.dp, height = 24.dp).background(Color.White, CircleShape).border(0.5.dp, Color.Black.copy(alpha = 0.12f), CircleShape)) },
    track = {
        SliderDefaults.Track(
            it, Modifier.height(6.dp), drawStopIndicator = null, thumbTrackGapSize = 0.dp,
            colors = SliderDefaults.colors(activeTrackColor = RaceColors.accent, inactiveTrackColor = RaceColors.secondary.copy(alpha = 0.35f)),
        )
    },
)

/** Кнопка-капсула плеера: выбранная — цвета приложения, остальные серые. */
@Composable
private fun PlayerButton(title: String? = null, symbol: String? = null, on: Boolean = true, filled: Boolean = false, label: String = "", onClick: () -> Unit) {
    val tint = if (on) RaceColors.accent else Color.Gray
    Box(
        Modifier.clip(CircleShape).background(if (filled) tint else tint.copy(alpha = 0.22f)).clickable(onClickLabel = label.ifEmpty { null }, onClick = onClick)
            .heightIn(min = 36.dp).padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (filled) Color.White else if (on) tint else RaceColors.text
        if (symbol != null) SymbolMark(symbol, ink, 22.dp)
        if (title != null) Text(title, color = ink, fontSize = 17.sp)
    }
}

private fun rateTitle(rate: Float) = if (rate == 1f) "1×" else "${rate.toString().trimEnd('0')}×"

/** Общие кнопки: ползунок, пуск и пауза, скорость, кадр назад и вперёд. */
@Composable
private fun PlaybackControls(
    models: List<ClipModel>, rate: Float, onRate: (Float) -> Unit,
    value: Double = models.first().time, range: ClosedFloatingPointRange<Double> = 0.0..maxOf(models.first().length, 0.1),
    onScrub: (Double) -> Unit = { models.first().seek(it) },
) = Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var playing by remember { mutableStateOf(true) }
    IosSlider(value.toFloat(), range.start.toFloat()..range.endInclusive.toFloat(), Modifier.fillMaxWidth()) {
        models.forEach { m -> m.player.pause() }
        playing = false
        onScrub(it.toDouble())
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PlayerButton(symbol = if (playing) "pause.fill" else "play.fill", filled = true, label = if (playing) "Пауза" else "Пуск") {
            playing = !playing
            models.forEach { if (playing) it.play(rate) else it.player.pause() }
        }
        listOf(0.25f, 0.5f, 1f).forEach { r ->
            PlayerButton(rateTitle(r), on = rate == r) { onRate(r); playing = true; models.forEach { it.play(r) } }
        }
        Spacer(Modifier.weight(1f))
        PlayerButton(symbol = "backward.frame.fill", label = "Кадр назад") { playing = false; models.forEach { it.step(-1) } }
        PlayerButton(symbol = "forward.frame.fill", label = "Кадр вперёд") { playing = false; models.forEach { it.step(1) } }
    }
}

private fun shareVideo(context: Context, file: File) {
    // Отдаётся копия из папки, открытой для «Поделиться»: сами ролики другим программам не видны.
    val dir = File(context.cacheDir, "backups").apply { mkdirs() }
    val shared = if (file.parentFile == dir) file else File(dir, file.name).also { file.copyTo(it, overwrite = true) }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", shared)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newRawUri("ролик", uri)
    }
    context.startActivity(Intent.createChooser(send, "Отправить ролик"))
}

/** Ролик финиша: красная линия, кадры, время кадра от итога датчика. */
@Composable
internal fun FinishVideoPlayer(path: String, title: String, total: Double?, onClose: () -> Unit) {
    val context = LocalContext.current
    SheetPage(onDismiss = onClose) {
        val model = rememberClip(path)
        var rate by remember { mutableFloatStateOf(0.25f) }
        var line by remember { mutableFloatStateOf(0.5f) }
        var marked by remember { mutableStateOf<Double?>(null) }
        val race = total?.let { FinishVideo.raceTime(model.time, it) }
        LaunchedEffect(model) { model.play(rate) }
        Column(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            IosBar(title, leading = { BarCircleButton("square.and.arrow.up", { shareVideo(context, File(path)) }, RaceColors.accent) }, trailing = { BarCapsuleButton("Готово", onClose) })
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                    awaitEachGesture {
                        var touch = awaitFirstDown()
                        while (touch.pressed) {
                            line = (touch.position.x / size.width).coerceIn(0f, 1f)
                            touch.consume()
                            touch = awaitPointerEvent().changes.firstOrNull { it.id == touch.id } ?: break
                        }
                    }
                },
            ) {
                ClipFrame(model, Modifier.fillMaxSize())
                Box(Modifier.offset(x = maxWidth * line - 1.dp).width(2.dp).fillMaxHeight().background(Color.Red))
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DigitText(race?.let { "Кадр: " + TimeFormat.format(maxOf(0.0, it)) } ?: "Кадр: %.3f с ролика".format(Locale.ROOT, model.time), 30.sp, RaceColors.text)
                if (total != null && race != null) Text("до итога датчика " + TimeFormat.formatGap(race - total), color = RaceColors.secondary, fontSize = 12.sp)
                marked?.let { m ->
                    if (total != null) Text("Финиш по кадру: ${TimeFormat.format(m)} · датчик: ${TimeFormat.format(total)} · разница ${TimeFormat.formatGap(m - total)}", color = RaceColors.accent, fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
                }
            }
            IosSlider(model.time.toFloat(), 0f..maxOf(model.length, 0.1).toFloat(), Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { model.player.pause(); model.seek(it.toDouble()) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.1f, 0.25f, 1f).forEach { r -> PlayerButton(rateTitle(r), on = rate == r) { rate = r; model.play(r) } }
                PlayerButton(symbol = "pause.fill", label = "Пауза") { model.player.pause() }
                Spacer(Modifier.weight(1f))
                PlayerButton(symbol = "backward.frame.fill", label = "Кадр назад") { model.step(-1) }
                PlayerButton(symbol = "forward.frame.fill", label = "Кадр вперёд") { model.step(1) }
            }
            if (total != null) ProminentButton("Финиш на этом кадре", Modifier.fillMaxWidth().padding(horizontal = 16.dp), "flag.checkered", height = 40) { marked = race }
            Text(
                "Красную линию поставьте на линию финиша, кадрами подведите спортсмена к линии. Время кадра — от итога датчика (финиш на 3-й секунде ролика), точность — кадр (1/30 с) плюс задержка доставки строки.",
                color = RaceColors.secondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

/** Ролик трассы с данными поверх кадра: время от старта, отсечки, итог. */
@Composable
internal fun CourseClipPlayer(ui: UiState, vm: ConsoleViewModel, clip: CourseClip, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val path = vm.courseFile(clip).absolutePath
    val row = CourseClipMatch.result(clip, ui.results)
    val start = CourseClipMatch.runStart(clip, row)
    val name = clip.bib?.let { b -> ui.athletes.firstOrNull { it.bib == b }?.name }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    SheetPage(onDismiss = onClose) {
        val model = rememberClip(path)
        var rate by remember { mutableFloatStateOf(1f) }
        LaunchedEffect(model) { model.play(rate) }
        Column(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            IosBar(
                ProtocolMenu.athleteLabel(clip.bib ?: row?.bib, row?.athleteName ?: name),
                leading = {
                    if (busy) Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), color = RaceColors.accent, strokeWidth = 2.dp) }
                    else BarCircleButton("square.and.arrow.up", {
                        busy = true
                        scope.launch {
                            runCatching {
                                val dir = File(context.cacheDir, "backups").apply { mkdirs() }
                                val out = File(dir, "Заезд ${ClipCard.title(clip.bib, null)} ${clip.start / 1000}.mp4")
                                VideoStamper.burn(context, File(path), out) { ms -> CourseOverlay.make(clip, row, start, clip.start + ms, name) }
                                shareVideo(context, out)
                            }.onFailure { problem = "Не получилось впечатать время в ролик. Сам ролик цел — попробуйте ещё раз." }
                            busy = false
                        }
                    }, RaceColors.accent)
                },
                trailing = { BarCapsuleButton("Готово", onClose) },
            )
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                ClipFrame(model, Modifier.fillMaxSize())
                OverlayLabel(CourseOverlay.make(clip, row, start, clip.start + (model.time * 1000).toLong(), name), Modifier.padding(10.dp))
            }
            PlaybackControls(listOf(model), rate, { rate = it })
            if (row == null) Text(
                if (clip.runStart == null) "Результат для этого ролика не найден — время показано по часам. Укажите номер спортсмена в списке роликов."
                else "Результата ещё нет — время идёт от старта, итог появится после финиша.",
                color = RaceColors.secondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
    problem?.let { text ->
        RaceAlert(
            onDismissRequest = { problem = null }, title = { Text("Не удалось сохранить ролик", color = RaceColors.text) },
            text = { Text(text, color = RaceColors.secondary) }, confirmButton = { TextButton(onClick = { problem = null }) { Text("OK", color = RaceColors.accent) } },
        )
    }
}

// MARK: сравнение двух заездов

/** «A быстрее на 0.42 с» (разница = A − B). */
private fun gapText(d: Double) = if (kotlin.math.abs(d) < 0.005) "одинаково" else (if (d < 0) "A быстрее на " else "B быстрее на ") + "%.2f с".format(Locale.ROOT, kotlin.math.abs(d))

/** Два ролика, совмещённые по времени от старта: видно, кто где ближе к финишу. */
@Composable
internal fun CourseCompare(ui: UiState, vm: ConsoleViewModel, a: CourseClip, b: CourseClip, onClose: () -> Unit) = SheetPage(onDismiss = onClose) {
    val ma = rememberClip(vm.courseFile(a).absolutePath)
    val mb = rememberClip(vm.courseFile(b).absolutePath)
    val ra = CourseClipMatch.result(a, ui.results)
    val rb = CourseClipMatch.result(b, ui.results)
    val sa = CourseClipMatch.runStart(a, ra)
    val sb = CourseClipMatch.runStart(b, rb)
    // Сколько секунд от старта (или от начала ролика) на нулевой секунде каждого ролика.
    val zeroA = (a.start - (sa ?: a.start)) / 1000.0
    val zeroB = (b.start - (sb ?: b.start)) / 1000.0
    var rate by remember { mutableFloatStateOf(0.5f) }
    var shift by remember { mutableDoubleStateOf(0.0) }
    var free by remember { mutableStateOf(false) }
    var over by remember { mutableStateOf(false) }
    var clear by remember { mutableFloatStateOf(0.5f) }
    val ea = zeroA + ma.time
    val eb = zeroB + mb.time
    fun sync(e: Double) {
        ma.seek(e - zeroA)
        mb.seek(e - shift - zeroB)
    }
    LaunchedEffect(ma, mb) {
        sync(maxOf(zeroA, zeroB, 0.0))
        ma.play(rate)
        mb.play(rate)
    }

    @Composable
    fun pane(clip: CourseClip, first: Boolean, modifier: Modifier) = Box(modifier.padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.BottomStart) {
        val model = if (first) ma else mb
        ClipFrame(model, Modifier.fillMaxSize())
        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(28.dp).background(if (first) RaceColors.accent else paneBlue, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Text(if (first) "A" else "B", color = Color.White, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.Black)
            }
            val name = clip.bib?.let { n -> ui.athletes.firstOrNull { it.bib == n }?.name }
            OverlayLabel(CourseOverlay.make(clip, if (first) ra else rb, if (first) sa else sb, clip.start + (model.time * 1000).toLong(), name), compact = true)
        }
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        IosBar("Сравнение заездов", trailing = { BarCapsuleButton("Готово", onClose) })
        Box(Modifier.padding(horizontal = 16.dp)) {
            Segmented(listOf("Одно под другим", "Наложение"), if (over) "Наложение" else "Одно под другим") { over = it == "Наложение" }
        }
        if (over) {
            Box(Modifier.weight(1f)) {
                pane(a, true, Modifier.fillMaxSize())
                pane(b, false, Modifier.fillMaxSize().alpha(clear))
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("A", color = RaceColors.text, fontSize = 12.sp, fontWeight = FontWeight.Black)
                IosSlider(clear, 0f..1f, Modifier.weight(1f)) { clear = it }
                Text("B", color = RaceColors.text, fontSize = 12.sp, fontWeight = FontWeight.Black)
            }
            Text("Наложение понятно, когда оба заезда сняты с одного места без поворота камеры.", color = RaceColors.secondary, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), textAlign = TextAlign.Center)
        } else {
            pane(a, true, Modifier.weight(1f).fillMaxWidth())
            pane(b, false, Modifier.weight(1f).fillMaxWidth())
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (shift != 0.0) Text("В выбранной точке: " + gapText(shift), color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            val ta = ra?.seconds
            val tb = rb?.seconds
            if (ta != null && tb != null) Text("Итог: ${gapText(ta - tb)}   (A ${TimeFormat.format(ta)} · B ${TimeFormat.format(tb)})", color = RaceColors.secondary, fontSize = 12.sp)
            if (sa == null || sb == null) Text("Для одного из роликов старт неизвестен — совместите вручную кнопкой «Совместить здесь».", color = RaceColors.wait, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
        }
        if (free) {
            PlaybackControls(listOf(ma, mb), rate, { rate = it })
        } else {
            val low = minOf(zeroA, zeroB + shift)
            PlaybackControls(listOf(ma, mb), rate, { rate = it }, ea, low..maxOf(zeroA + a.duration, zeroB + b.duration + shift, low + 0.1), ::sync)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ProminentButton("Совместить здесь", symbol = "link", size = 13, height = 34, tight = true) { shift = ea - eb; free = false }
            BorderedButton("По старту", symbol = "flag", size = 13, tight = true) { shift = 0.0; free = false; sync(ea) }
            Spacer(Modifier.weight(1f))
            PlayerButton("Отдельно", on = free) { free = !free }
        }
    }
}

// MARK: съёмка заезда

/** Полноэкранная камера: выбор спортсмена, время от его старта поверх кадра, запись. `remote` — сессия стартового телефона. */
@Composable
internal fun CourseCamera(ui: UiState, vm: ConsoleViewModel, remote: SharedSession? = null, onClose: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val course = remote?.onCourse ?: ui.course
    val results = remote?.results ?: ui.results
    val next = if (remote == null) ui.shownBib.takeIf { it in 1..999 } else null
    fun nameOf(bib: Int?) = bib?.let { b -> remote?.nameOf(b) ?: ui.athletes.firstOrNull { it.bib == b }?.name }

    var bib by remember { mutableStateOf(course.lastOrNull()?.bib ?: next) }
    var bibText by remember { mutableStateOf("") }
    var autoStop by remember { mutableStateOf(true) }
    var saved by remember { mutableStateOf<CourseClip?>(null) }
    var message by remember { mutableStateOf<String?>("Камера включается…") }
    var capture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var began by remember { mutableStateOf<Long?>(null) }
    val preview = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val gate = rememberCameraGate { message = NO_CAMERA_ACCESS }
    val start = bib?.let { b -> course.lastOrNull { it.bib == b } }?.let { it.crossedAt ?: it.armedAt }

    DisposableEffect(Unit) {
        // Камера одна: видео финиша на время съёмки трассы выключаем и потом возвращаем.
        val finishWasOn = FinishRecorder.state == FinishRecorder.State.RUNNING
        if (finishWasOn) FinishRecorder.stop()
        var camera: ProcessCameraProvider? = null
        var gone = false
        gate {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (gone) return@addListener
                runCatching {
                    val provider = future.get()
                    val shown = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
                    val quality = QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD))
                    val video = VideoCapture.withOutput(Recorder.Builder().setQualitySelector(quality).build())
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, shown, video)
                    camera = provider
                    capture = video
                    message = null
                }.onFailure { message = "Камера недоступна." }
            }, ContextCompat.getMainExecutor(context))
        }
        // Кадр поворачивается по тому, как держат телефон в момент начала записи.
        val tilt = object : OrientationEventListener(context) {
            override fun onOrientationChanged(angle: Int) {
                if (angle == ORIENTATION_UNKNOWN || recording != null) return
                capture?.targetRotation = when (angle) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
        tilt.enable()
        onDispose {
            gone = true
            tilt.disable()
            recording?.stop()
            camera?.unbindAll()
            if (finishWasOn) FinishRecorder.start(context, owner)
        }
    }

    fun record() {
        val video = capture ?: return
        saved = null
        val who = bib
        val runStart = start
        val file = File(vm.courseDirectory(), "run-${System.currentTimeMillis()}.mp4")
        var first: Long? = null
        recording = video.output.prepareRecording(context, FileOutputOptions.Builder(file).build()).start(ContextCompat.getMainExecutor(context)) { event ->
            val length = event.recordingStats.recordedDurationNanos / 1e9
            // Первый кадр: сколько уже записано, столько назад он и был снят.
            if (first == null && length > 0) {
                first = System.currentTimeMillis() - (length * 1000).toLong()
                began = first
            }
            if (event is VideoRecordEvent.Finalize) {
                recording = null
                began = null
                val from = first
                if (from == null || length <= 0.3) file.delete()
                else {
                    val clip = CourseClip(file.name, from, length, who, runStart)
                    vm.addCourseClip(clip)
                    saved = clip
                }
            }
        }
    }

    // Финиш снимаемого спортсмена — через 2 секунды запись остановится сама.
    val seen = remember { mutableSetOf<Long>().apply { addAll(results.map { it.at }) } }
    LaunchedEffect(results) {
        val fresh = results.filter { seen.add(it.at) }
        if (autoStop && recording != null && bib != null && fresh.any { it.bib == bib }) {
            val mine = recording
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { delay(2_000) }
            if (recording === mine) mine?.stop()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        message?.let { Text(it, color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(24.dp)) }
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(glass, CircleShape).clip(CircleShape).clickable(onClickLabel = "Закрыть", onClick = onClose), contentAlignment = Alignment.Center) { SymbolMark("xmark", Color.White, 24.dp) }
                Spacer(Modifier.weight(1f))
                Box(Modifier.clip(CircleShape).background(if (autoStop) RaceColors.accent else glass).clickable { autoStop = !autoStop }.padding(horizontal = 14.dp, vertical = 9.dp)) {
                    Text("Стоп после финиша", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                @Composable
                fun chip(number: Int, sub: String) = Column(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(if (bib == number) RaceColors.accent else Color.White.copy(alpha = 0.2f))
                        .clickable { bib = number; bibText = "" }.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(Cmd.pad(number, 3), color = Color.White, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(sub, color = Color.White, fontSize = 11.sp, lineHeight = 13.sp)
                }
                course.reversed().forEach { chip(it.bib, "на трассе") }
                if (next != null && course.none { it.bib == next }) chip(next, "следующий")
                BasicTextField(
                    bibText,
                    { text -> bibText = text.filter(Char::isDigit).take(3); bibText.toIntOrNull()?.takeIf { it in 1..999 }?.let { bib = it } },
                    singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 17.sp), cursorBrush = SolidColor(RaceColors.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(76.dp).background(glass, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 11.dp),
                    decorationBox = { inner -> Box { if (bibText.isEmpty()) Text("№", color = Color.White.copy(alpha = 0.6f), fontSize = 17.sp); inner() } },
                )
            }
            Spacer(Modifier.weight(1f))
            saved?.let { clip ->
                Row(Modifier.background(glass, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SymbolMark("checkmark.circle.fill", RaceColors.best, 22.dp)
                    Text("Сохранено: ${ClipCard.title(clip.bib, null)}, ${"%.0f".format(Locale.ROOT, clip.duration)} с — в «Видео трассы»", color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            val now = rememberNow(50)
            val title = ProtocolMenu.athleteLabel(bib, nameOf(bib))
            OverlayLabel(if (start == null) CourseOverlay(title, "ещё не стартовал", false) else CourseOverlay(title, CourseOverlay.running((now - start) / 1000.0), false))
            Box(Modifier.fillMaxWidth()) {
                began?.let { from ->
                    val seconds = ((now - from) / 1000).coerceAtLeast(0)
                    Text("● %d:%02d".format(seconds / 60, seconds % 60), color = Color.Red, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterStart).background(glass, CircleShape).padding(horizontal = 12.dp, vertical = 8.dp))
                }
                Box(
                    Modifier.align(Alignment.Center).size(78.dp).alpha(if (capture != null) 1f else 0.4f).clip(CircleShape).border(4.dp, Color.White, CircleShape)
                        .clickable(enabled = capture != null, onClickLabel = if (recording != null) "Остановить запись" else "Начать запись") { recording?.stop() ?: record() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (recording != null) Box(Modifier.size(30.dp).background(Color.Red, RoundedCornerShape(6.dp)))
                    else Box(Modifier.size(64.dp).background(Color.Red, CircleShape))
                }
            }
        }
    }
}

// MARK: список роликов

@Composable
internal fun CourseVideosPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) =
    FormScreen(bar = { InlineBar("Видео трассы", onBack = onBack) }) { CourseVideosBody(ui, vm) }

@Composable
internal fun ColumnScope.CourseVideosBody(ui: UiState, vm: ConsoleViewModel) {
    val clips = vm.courseClips
    var camera by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<CourseClip?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<List<CourseClip>>(emptyList()) }
    var compare by remember { mutableStateOf<Pair<CourseClip, CourseClip>?>(null) }
    var editing by remember { mutableStateOf<CourseClip?>(null) }
    var bibText by remember { mutableStateOf("") }

    FormSection(
        footer = if (selecting) "Отметьте два ролика — откроется сравнение. Удобно: один спортсмен в разных попытках или двое на одной трассе."
        else "Снимайте с любой точки трассы: время на видео идёт от старта по хронометражу, на финише — итог. Ролик можно отправить с впечатанным временем.",
    ) {
        row(34.dp) {
            Row(Modifier.fillMaxWidth().clickable { camera = true }.formRow(), verticalAlignment = Alignment.CenterVertically) {
                FormIcon("video.fill", RaceColors.accent)
                Text("Снять заезд", color = RaceColors.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (clips.size >= 2) button(if (selecting) "Отменить выбор" else "Сравнить два заезда", "rectangle.split.1x2") { selecting = !selecting; picked = emptyList() }
    }
    if (clips.isEmpty()) FormSection { plain("Роликов пока нет.", RaceColors.secondary) }
    val pairs = remember(clips, ui.results) { ClipPair.of(clips, ui.results, vm.trainingBounds()) }
    if (!selecting && pairs.isNotEmpty()) {
        FormSection(
            "Попытки одного спортсмена",
            "Лучшая попытка рядом с последней — из одной тренировки (другой день или склон не сравниваются): ролики совмещены по времени от старта. Нужно, чтобы у роликов был указан номер спортсмена.",
        ) {
            pairs.forEach { pair -> row {
                Row(Modifier.fillMaxWidth().clickable { compare = pair.a to pair.b }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(ClipCard.title(pair.bib, null), color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(pair.detail, color = RaceColors.secondary, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    SymbolMark("rectangle.split.1x2", RaceColors.accent, 22.dp)
                }
            } }
        }
    }
    val dayFormat = remember { SimpleDateFormat("d MMMM, EEEE", Locale("ru", "RU")) }
    clips.groupBy { TrainingBounds.startOfDay(it.start) }.toSortedMap(compareByDescending { it }).forEach { (day, group) ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(dayFormat.format(Date(day)), color = RaceColors.secondary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(IosList.cornerRadius)).background(groupedCard)) {
                val sorted = group.sortedByDescending { it.start }
                sorted.forEachIndexed { index, clip -> androidx.compose.runtime.key(clip.file) {
                    SwipeRow(
                        trailing = listOf(deleteAction { vm.deleteCourseClip(clip.file) }),
                        leading = listOf(SwipeAction("Номер", "number", paneBlue) { bibText = clip.bib?.toString().orEmpty(); editing = clip }),
                        surface = groupedCard,
                    ) {
                        ClipRow(ui, vm, clip, if (selecting) clip in picked else null) {
                            if (!selecting) playing = clip
                            else {
                                picked = if (clip in picked) picked - clip else picked + clip
                                if (picked.size == 2) {
                                    compare = picked[0] to picked[1]
                                    selecting = false
                                    picked = emptyList()
                                }
                            }
                        }
                    }
                    if (index < sorted.lastIndex) Box(Modifier.padding(start = 96.dp)) { GroupDivider() }
                } }
            }
        }
    }

    if (camera) FullCover({ camera = false }) { CourseCamera(ui, vm) { camera = false } }
    playing?.let { CourseClipPlayer(ui, vm, it) { playing = null } }
    compare?.let { (a, b) -> CourseCompare(ui, vm, a, b) { compare = null } }
    editing?.let { clip ->
        RaceAlert(
            onDismissRequest = { editing = null },
            title = { Text("Номер спортсмена", color = RaceColors.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Ролик привяжется к результату этого номера, снятому в то же время.", color = RaceColors.secondary)
                    Field("Номер", bibText, number = true) { bibText = it.filter(Char::isDigit).take(3) }
                }
            },
            confirmButton = { TextButton(onClick = { vm.setCourseClipBib(clip.file, bibText.toIntOrNull()); editing = null }) { Text("Сохранить", color = RaceColors.accent) } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
}

@Composable
private fun ClipRow(ui: UiState, vm: ConsoleViewModel, clip: CourseClip, picked: Boolean?, onClick: () -> Unit) {
    val row = CourseClipMatch.result(clip, ui.results)
    val path = vm.courseFile(clip).absolutePath
    var thumb by remember(path) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(path) {
        thumb = withContext(Dispatchers.IO) {
            val reader = MediaMetadataRetriever()
            runCatching {
                reader.setDataSource(path)
                reader.getFrameAtTime((clip.duration * 500_000).toLong())?.let { Bitmap.createScaledBitmap(it, 200, maxOf(1, 200 * it.height / it.width), true) }
            }.getOrNull().also { runCatching { reader.release() } }
        }
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (picked != null) SymbolMark(if (picked) "checkmark.circle.fill" else "circle", RaceColors.accent, 22.dp)
        Box(Modifier.size(64.dp, 44.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
            thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: SymbolMark("video", Color.White.copy(alpha = 0.6f), 20.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val bib = clip.bib ?: row?.bib
            Text(ProtocolMenu.athleteLabel(bib, row?.athleteName ?: ui.athletes.firstOrNull { it.bib == bib }?.name), color = RaceColors.text, fontSize = 17.sp, lineHeight = 21.sp)
            Text(ClipCard.length(clip.start, clip.end), color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (row != null) Text(row.seconds?.let(TimeFormat::format) ?: row.display, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        else Text("без результата", color = RaceColors.wait, fontSize = 12.sp)
    }
}
