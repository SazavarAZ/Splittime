package ru.fotofinish.splittime.ui

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import ru.fotofinish.splittime.protocol.countsOnBoard
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.DsqReason
import ru.fotofinish.splittime.protocol.FirstRun
import ru.fotofinish.splittime.protocol.SessionCodes
import ru.fotofinish.splittime.protocol.TimeFormat
import kotlinx.coroutines.delay

@Composable
fun SplashGate(bridgeTitle: String, onDone: () -> Unit) {
    val started = remember { System.currentTimeMillis() }
    LaunchedEffect(bridgeTitle) {
        while (true) {
            if (FirstRun.hide(System.currentTimeMillis() - started, bridgeTitle)) {
                onDone()
                return@LaunchedEffect
            }
            delay(100)
        }
    }
    SplashCover()
}

@Composable
fun SplashCover() {
    Column(
        Modifier.fillMaxSize().background(Color.White),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = androidx.compose.ui.res.painterResource(ru.fotofinish.splittime.R.drawable.splash_logo),
            contentDescription = "Логотип",
            modifier = Modifier.widthIn(max = 220.dp).heightIn(max = 255.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            FirstRun.TITLE,
            color = Color(0.36f, 0.16f, 0.55f),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.sp,
            letterSpacing = 4.sp,
        )
        Spacer(Modifier.height(24.dp))
        CircularProgressIndicator(color = Color(0.36f, 0.16f, 0.55f))
    }
}

@Composable
fun OnboardingCover(onSkip: () -> Unit, onConnect: () -> Unit, onLater: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    val item = FirstRun.pages[page]
    Column(
        Modifier.fillMaxSize().background(RaceColors.background).systemBarsPadding().readable().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onSkip, modifier = Modifier.height(44.dp)) { Text("Пропустить", color = RaceColors.secondary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
        }
        Box(Modifier.size(108.dp).background(RaceColors.accent, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
            SymbolMark(listOf("stopwatch", "wifi", "iphone.and.arrow.forward")[page], Color.White, 54.dp)
        }
        Spacer(Modifier.height(8.dp))
        Text(item.first, color = RaceColors.text, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp)
        item.second.split('\n').forEachIndexed { index, line ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${index + 1}", color = RaceColors.accent, fontSize = 20.sp, fontFamily = RaceType.face, fontWeight = RaceType.weight, modifier = Modifier.width(24.dp))
                Text(line, color = RaceColors.text, fontSize = 20.sp, modifier = Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FirstRun.pages.indices.forEach { index ->
                Box(Modifier.size(8.dp).background(if (index == page) RaceColors.accent else RaceColors.cardHi, CircleShape))
            }
        }
        Spacer(Modifier.weight(1f))
        if (page < FirstRun.pages.lastIndex) {
            Button(
                onClick = { page += 1 },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RaceColors.accent, contentColor = Color.White),
            ) { Text("Дальше", fontWeight = FontWeight.SemiBold, fontSize = 20.sp) }
        }
        if (page == FirstRun.pages.lastIndex) {
            Button(
                onClick = onConnect,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RaceColors.accent, contentColor = Color.Black),
            ) { Text("Подключить по шагам", fontWeight = FontWeight.SemiBold, fontSize = 20.sp) }
            TextButton(onClick = onLater, modifier = Modifier.fillMaxWidth()) {
                Text("Позже — посмотреть приложение", color = RaceColors.secondary)
            }
        }
    }
}

@Composable
fun ScoreboardPage(ui: UiState, rows: List<ru.fotofinish.splittime.protocol.ProtocolEntry> = ui.results.filter { it.bib != Cmd.TRIAL_BIB }, metric: ru.fotofinish.splittime.protocol.BoardPool.Metric = ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME, meters: Double = ru.fotofinish.splittime.protocol.CourseRuns.METERS, onClose: () -> Unit) {
    val heroRow = ru.fotofinish.splittime.protocol.BoardFace.latest(rows)
    val ranked = ru.fotofinish.splittime.protocol.BoardFace.list(rows)
    val heroPlace = heroRow?.let { ru.fotofinish.splittime.protocol.BoardFace.place(it, rows) }
    val heroGap = heroRow?.let { ru.fotofinish.splittime.protocol.BoardFace.leadGap(it, rows) }
    val leader = heroRow?.let { ru.fotofinish.splittime.protocol.BoardFace.leaderLine(it, rows) }
    val personal = heroRow?.let { ru.fotofinish.splittime.protocol.BoardFace.personalLine(it, rows) }
    fun who(row: ru.fotofinish.splittime.protocol.ProtocolEntry, missing: String): String {
        val live = if (row.athleteName.isNullOrBlank()) ui.athletes.firstOrNull { it.bib == row.bib }?.name else null
        return ru.fotofinish.splittime.protocol.BoardFace.label(row, live, missing)
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val wide = maxWidth > maxHeight
        val heroSize = minOf(maxWidth, maxHeight) * 0.30f
        val hero: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Text(heroRow?.mode?.ifBlank { null } ?: "Все виды", color = RaceColors.accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (ui.course.isNotEmpty()) Text("На трассе: ${ui.course.size}", color = Color.White.copy(alpha = 0.7f))
                }
                if (heroRow == null) {
                    Text("Ждём первый результат", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                } else {
                    val bestTime = rows.filter { it.countsOnBoard() }.mapNotNull { it.seconds }.minOrNull()
                    val heroBest = heroRow.countsOnBoard() && heroRow.seconds != null && bestTime != null && heroRow.seconds - bestTime < 0.0005
                    DigitText(
                        ru.fotofinish.splittime.protocol.BoardPool.shown(heroRow, metric, meters) +
                            if (metric == ru.fotofinish.splittime.protocol.BoardPool.Metric.SPEED && heroRow.seconds != null) " км/ч" else "",
                        heroSize.value.sp,
                        if (heroBest) RaceColors.best else Color.White,
                    )
                    Text(who(heroRow, "Без номера"), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    if (heroPlace != null) {
                        Text(
                            ru.fotofinish.splittime.protocol.BoardFace.placeLine(heroPlace),
                            color = if (heroPlace.place == 1) RaceColors.best else RaceColors.accent,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (heroGap != null && heroGap > 0.0005) {
                            Text(
                                ru.fotofinish.splittime.protocol.BoardFace.gapLine(heroGap),
                                color = RaceColors.worst,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = RaceType.face,
                            )
                        }
                    }
                    personal?.let { Text(it, color = RaceColors.best, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = RaceType.face) }
                    leader?.let { Text(it, color = RaceColors.best, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = RaceType.face) }
                }
            }
        }
        val list: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                if (ranked.isEmpty()) {
                    Text("Ждём первый результат", color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp)
                }
                ranked.forEachIndexed { index, row ->
                    val gap = ru.fotofinish.splittime.protocol.BoardFace.leadGap(row, rows)
                    val bestTime = rows.filter { it.countsOnBoard() }.mapNotNull { it.seconds }.minOrNull()
                    val worstTime = rows.filter { it.countsOnBoard() }.mapNotNull { it.seconds }.maxOrNull()
                    val isBest = row.countsOnBoard() && row.seconds != null && bestTime != null && row.seconds - bestTime < 0.0005
                    val isWorst = row.countsOnBoard() && row.seconds != null && worstTime != null && bestTime != null &&
                        worstTime - bestTime > 0.0005 && kotlin.math.abs(row.seconds - worstTime) < 0.0005
                    val tone = when {
                        row.display == "DNF" || row.display == "DSQ" || isWorst -> RaceColors.worst
                        isBest -> RaceColors.best
                        else -> Color.White
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.width(28.dp))
                        Text(who(row, "—"), color = Color.White, modifier = Modifier.weight(1f))
                        if (metric == ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME && gap != null) {
                            Text(TimeFormat.formatGap(gap), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
                        }
                        DigitText(ru.fotofinish.splittime.protocol.BoardPool.shown(row, metric, meters), 26.sp, tone)
                        if (metric == ru.fotofinish.splittime.protocol.BoardPool.Metric.SPEED && row.seconds != null) {
                            Text(" км/ч", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize().padding(top = 48.dp)) {
                Box(Modifier.weight(1.2f)) { hero() }
                Box(Modifier.weight(1f)) { list() }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(top = 48.dp)) {
                hero()
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.15f)))
                Box(Modifier.weight(1f)) { list() }
            }
        }
        Text(
            "×",
            color = Color.White,
            fontSize = 34.sp,
            modifier = Modifier.align(Alignment.TopEnd).clickable(onClick = onClose).padding(16.dp),
        )
    }
}


@Composable
fun ParentsQrBody(ui: UiState, vm: ConsoleViewModel, onSetup: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (ui.publicUrl.isBlank() || !ui.cloudReady) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SymbolMark("qrcode", RaceColors.secondary, 64.dp)
            }
            Text(
                "Чтобы родители видели результаты по QR-коду через интернет, один раз подключите Яндекс Облако.",
                color = RaceColors.secondary,
            )
            SmallAction("Настроить", RaceColors.accent, Modifier.fillMaxWidth(), onClick = onSetup)
        } else {
            if (!ui.cloudOn) {
                Text(
                    "Публикация страницы сейчас выключена — по ссылке будут старые данные.",
                    color = RaceColors.wait,
                    fontSize = 13.sp,
                )
                SmallAction("Включить публикацию", RaceColors.accent, Modifier.fillMaxWidth()) { vm.enableCloudPublish() }
            }
            QrBlock(ui.publicUrl)
            Text(
                "Наведите камеру телефона — откроется страница результатов. Она обновляется сама.",
                color = RaceColors.secondary,
                fontSize = 13.sp,
            )
            Text(ui.publicUrl, color = RaceColors.text, fontSize = 13.sp)
            SmallAction("Отправить ссылку", RaceColors.accent, Modifier.fillMaxWidth(), mark = "square.and.arrow.up") {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, ui.publicUrl)
                }
            context.startActivity(Intent.createChooser(send, "Отправить ссылку"))
        }
    }
}

@Composable
fun ParentsQrPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onSetup: () -> Unit = {}, sheet: Boolean = false) {
    InfoPage("Для родителей", onBack, sheet = sheet) {
        ParentsQrBody(ui, vm, onSetup)
    }
}

@Composable
internal fun QrBlock(text: String, size: androidx.compose.ui.unit.Dp = 184.dp) {
    val image = remember(text) { qrBitmap(text) }
    if (image != null) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(image, contentDescription = "QR", modifier = Modifier.background(Color.White, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(8.dp).size(size))
        }
    }
}

private fun qrBitmap(text: String): androidx.compose.ui.graphics.ImageBitmap? {
    if (text.isBlank()) return null
    val matrix = runCatching { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512, mapOf(com.google.zxing.EncodeHintType.MARGIN to 1)) }.getOrNull() ?: return null
    val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    for (y in 0 until matrix.height) {
        for (x in 0 until matrix.width) {
            bitmap.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    return bitmap.asImageBitmap()
}
