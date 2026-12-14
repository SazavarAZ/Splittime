package ru.fotofinish.splittime.ui

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import ru.fotofinish.splittime.protocol.AthleteCompare
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.countsOnBoard
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.DsqReason
import ru.fotofinish.splittime.protocol.FirstRun
import ru.fotofinish.splittime.protocol.ScoreboardPlace
import ru.fotofinish.splittime.protocol.SessionCodes
import ru.fotofinish.splittime.protocol.StartList
import ru.fotofinish.splittime.protocol.TerminalBook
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
        Modifier.fillMaxSize().background(RaceColors.background).padding(24.dp),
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
fun ScoreboardPage(ui: UiState, rows: List<ru.fotofinish.splittime.protocol.ProtocolEntry> = ui.results.filter { it.bib != Cmd.TRIAL_BIB }, metric: ru.fotofinish.splittime.protocol.BoardPool.Metric = ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME, onClose: () -> Unit) {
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
                        ru.fotofinish.splittime.protocol.BoardPool.shown(heroRow, metric) +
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
                            Text(TimeFormat.formatGap(gap), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                        }
                        DigitText(ru.fotofinish.splittime.protocol.BoardPool.shown(row, metric), 26.sp, tone)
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
fun TerminalPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) {
    var command by remember { mutableStateOf("") }
    val context = LocalContext.current
    InfoPage("Терминал", onBack) {
        if (ui.log.isEmpty()) {
            Text(TerminalBook.EMPTY, color = RaceColors.secondary)
        } else {
            ui.log.take(80).forEach { line ->
                Text(line, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontSize = 16.sp)
            }
        }
        Text("Табло", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TerminalBook.boards.forEach { place ->
                val title = when (place) {
                    ScoreboardPlace.NONE -> "Нет табло"
                    ScoreboardPlace.FINISH -> "Табло финиш"
                    ScoreboardPlace.START -> "Табло старт"
                    else -> place.title
                }
                SmallAction(title, if (ui.canSend || ui.demo) RaceColors.accent else RaceColors.cardHi) {
                    if (ui.canSend || ui.demo) {
                        vm.updateSettings(ui.settings.copy(board = place.code))
                        vm.applyScoreboard()
                    }
                }
            }
        }
        Text("Команды", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
        TerminalBook.quick.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { cmd ->
                    SmallAction(cmd, RaceColors.cardHi) { vm.sendCommand(cmd) }
                }
            }
        }
        Field(TerminalBook.PLACEHOLDER, command) { command = it }
        SmallAction("Отправить", RaceColors.accent, Modifier.fillMaxWidth()) {
            val text = command.trim()
            if (text.isNotEmpty()) {
                vm.sendCommand(text)
                command = ""
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Поделиться", RaceColors.cardHi) {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, ui.log.joinToString("\n"))
                }
                context.startActivity(Intent.createChooser(send, "Терминал"))
            }
            SmallAction("Очистить", RaceColors.wait) { vm.clearLog() }
        }
    }
}

@Composable
fun MasterRosterPage(
    ui: UiState,
    onBack: () -> Unit,
    onSave: (ru.fotofinish.splittime.protocol.Athlete, Int?) -> Unit = { _, _ -> },
    onDelete: (Int) -> Unit = {},
    onPaste: () -> Unit = {},
    onClear: () -> Unit = {},
    onTemplate: () -> Unit = {},
) {
    var edit by remember { mutableStateOf<ru.fotofinish.splittime.protocol.Athlete?>(null) }
    var creating by remember { mutableStateOf(false) }
    val blank = ru.fotofinish.splittime.protocol.Athlete(0, "", "", 0, ru.fotofinish.splittime.protocol.Gender.MALE)
    val editor = if (creating) blank else edit
    editor?.let { athlete ->
        val taken = ui.athletes.map { it.bib }.toSet() - if (creating) emptySet() else setOf(athlete.bib)
        AthleteEditor(
            athlete,
            onCancel = { edit = null; creating = false },
            title = if (creating) "Новый спортсмен" else "Спортсмен",
            taken = taken,
            onSave = {
                onSave(it, if (creating) null else athlete.bib)
                edit = null
                creating = false
            },
        )
    }
    InfoPage("Все спортсмены", onBack) {
        Text("Эталон: ${ui.athletes.size}. Нажмите строку, чтобы поправить карточку.", color = RaceColors.secondary)
        SmallAction("Добавить спортсмена", RaceColors.accent, Modifier.fillMaxWidth()) { creating = true }
        SmallAction("Вставить списком (из Excel или заметок)", RaceColors.cardHi, Modifier.fillMaxWidth(), onClick = onPaste)
        SmallAction("Скачать пустой шаблон CSV", RaceColors.cardHi, Modifier.fillMaxWidth(), onClick = onTemplate)
        SmallAction("Удалить всех", RaceColors.worst, Modifier.fillMaxWidth(), onClick = onClear)
        ui.athletes.forEach { athlete ->
            val today = if (athlete.bib in ui.todayBibs) " · сегодня" else ""
            SwipeRow("Удалить", onSwipe = { onDelete(athlete.bib) }) {
                TextButton(onClick = { edit = athlete }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "${Cmd.pad(athlete.bib, 3)}  ${athlete.name}  ${athlete.birthYear}  ${athlete.gender.mark}$today",
                        color = RaceColors.text,
                    )
                }
            }
        }
    }
}

@Composable
fun PasteRosterPage(vm: ConsoleViewModel, into: String, onBack: () -> Unit) {
    var raw by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val parsed = remember(raw) { ru.fotofinish.splittime.protocol.TodayRoster.parse(raw) }
    val found = parsed.first.size
    val skipped = parsed.second
    InfoPage("Вставить списком", onBack) {
        Text("номер; Фамилия; Имя; год; пол; разряд; клуб", color = RaceColors.secondary, fontSize = 13.sp)
        Text("7; Иванов; Пётр; 2012; М; 1 юн; Лыжная свобода", color = RaceColors.secondary, fontSize = 13.sp)
        Text(
            if (found == 0) "Спортсмены не найдены" else "Найдено: $found" + if (skipped > 0) " · пропущено строк: $skipped" else "",
            color = RaceColors.text,
            fontWeight = FontWeight.SemiBold,
        )
        Field("Список", raw) { raw = it }
        SmallAction("Добавить", if (found == 0) RaceColors.cardHi else RaceColors.accent, Modifier.fillMaxWidth()) {
            if (found == 0) return@SmallAction
            val count = vm.importAthletes(raw, into)
            note = if (count == 0) "Разобрано строк: 0" else vm.state.value.banner.orEmpty()
        }
        if (note.isNotEmpty()) Text(note, color = if (note.startsWith("Разобрано")) RaceColors.secondary else RaceColors.best)
    }
}

@Composable
fun ComparePage(ui: UiState, onBack: () -> Unit) {
    val bibs = ui.results.mapNotNull { it.bib }.distinct().sorted()
    var picked by remember { mutableStateOf(setOf<Int>()) }
    InfoPage("Сравнение спортсменов", onBack) {
        bibs.forEach { bib ->
            val on = bib in picked
            TextButton(onClick = { picked = if (on) picked - bib else picked + bib }) {
                val name = ui.athletes.firstOrNull { it.bib == bib }?.name.orEmpty()
                Text((if (on) "✓ " else "○ ") + "${Cmd.pad(bib, 3)} $name", color = if (on) RaceColors.best else RaceColors.text)
            }
        }
        val selected = picked.associateWith { bib ->
            ui.results.filter { it.bib == bib && !it.demo }.map { row ->
                AthleteCompare.Attempt(
                    row.seconds,
                    row.display.equals("DNF", ignoreCase = true),
                    row.seconds == null && row.display.equals("DNS", ignoreCase = true),
                )
            }
        }
        val rows = AthleteCompare.rows(selected)
        val lines = rows.map { row ->
            val name = ui.athletes.firstOrNull { it.bib == row.bib }?.name
            ProtocolMenu.athleteLabel(row.bib.takeIf { it >= 0 }, name) to
                selected[row.bib].orEmpty().mapNotNull { it.seconds }
        }
        AthleteComparePanel(rows, lines)
    }
}

@Composable
fun CourseVideoPage(vm: ConsoleViewModel, onBack: () -> Unit, onCamera: () -> Unit) {
    val ui = vm.state.value
    val files = vm.courseVideos()
    val clips = vm.courseClips()
    var clip by remember { mutableStateOf<String?>(null) }
    var compare by remember { mutableStateOf(false) }
    var record by remember { mutableStateOf(false) }
    var editFile by remember { mutableStateOf<String?>(null) }
    var bibText by remember { mutableStateOf("") }
    if (record) {
        CourseRunCamera(
            onSaved = { file, bib, start, end -> vm.saveRun(file, bib, start, end) },
            onClose = { record = false },
        )
        return
    }
    if (compare) {
        CourseComparePage(files, { vm.courseVideoPath(it) }) { compare = false }
        return
    }
    clip?.let { name ->
        CourseClipPage(name, vm.courseVideoPath(name)) { clip = null }
        return
    }
    InfoPage("Видео трассы", onBack) {
        val named = clips.ifEmpty { files.map { ru.fotofinish.splittime.protocol.CourseRuns.Clip(it, null, 0L, 0L) } }
        SmallAction("Снять заезд", RaceColors.accent, Modifier.fillMaxWidth()) { record = true }
        if (named.size >= 2) {
            SmallAction("Сравнить ролики", RaceColors.cardHi, Modifier.fillMaxWidth()) { compare = true }
        }
        Text(
            "Снимайте с любой точки трассы: время на видео идёт от старта по хронометражу, на финише — итог. Ролик можно отправить с впечатанным временем.",
            color = RaceColors.secondary,
            fontSize = 13.sp,
        )
        if (named.isEmpty() || (clips.isEmpty() && files.isEmpty())) {
            Text(ru.fotofinish.splittime.protocol.ScreenCopy.CLIPS_EMPTY, color = RaceColors.secondary)
        }
        val pairs = named.filter { it.bib != null }.groupBy { it.bib }
        if (pairs.any { it.value.size >= 2 }) {
            Text("Попытки одного спортсмена", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            pairs.toSortedMap(compareBy { it ?: Int.MAX_VALUE }).forEach { (bib, group) ->
                if (group.size < 2 || bib == null) return@forEach
                val who = ui.athletes.firstOrNull { it.bib == bib }?.name
                TextButton(onClick = { compare = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        ru.fotofinish.splittime.protocol.ClipCard.title(bib, who) + " · роликов ${group.size}",
                        color = RaceColors.text,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text(
                "Лучшая попытка рядом с последней — из одной тренировки. Нужно, чтобы у роликов был указан номер спортсмена.",
                color = RaceColors.secondary,
                fontSize = 12.sp,
            )
        }
        val dayFormat = java.text.SimpleDateFormat("d MMMM, EEEE", java.util.Locale("ru"))
        val clock = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale("ru"))
        named.groupBy { ru.fotofinish.splittime.protocol.TrainingBounds.startOfDay(it.start) }
            .toSortedMap(compareByDescending { it })
            .forEach { (day, group) ->
                Text(dayFormat.format(java.util.Date(day)), color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                group.sortedByDescending { it.start }.forEach { saved ->
                    val row = ui.results.filter { ru.fotofinish.splittime.protocol.CourseRuns.overlaps(saved, it) }.maxByOrNull { it.at }
                    val bib = saved.bib ?: row?.bib
                    val who = bib?.let { number -> ui.athletes.firstOrNull { it.bib == number }?.name }
                    Column(
                        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).clickable { clip = saved.file }.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ru.fotofinish.splittime.protocol.ClipCard.title(bib, who),
                                    color = RaceColors.text,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                )
                                Text(
                                    clock.format(java.util.Date(saved.start)) + " · " + ru.fotofinish.splittime.protocol.ClipCard.length(saved.start, saved.end),
                                    color = RaceColors.secondary,
                                    fontSize = 13.sp,
                                )
                            }
                            Text(
                                row?.display ?: "без результата",
                                color = if (row == null) RaceColors.wait else RaceColors.text,
                                fontFamily = RaceType.face,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row {
                            TextButton(onClick = {
                                bibText = saved.bib?.toString().orEmpty()
                                editFile = saved.file
                            }) { Text("Номер", color = RaceColors.accent) }
                            TextButton(onClick = { vm.deleteRun(saved.file) }) { Text("Удалить", color = RaceColors.worst) }
                        }
                    }
                }
            }
        if (ui.course.isNotEmpty()) {
            TextButton(onClick = onCamera) { Text("К тренировке", color = RaceColors.secondary) }
        }
    }
    if (editFile != null) {
        AlertDialog(
            onDismissRequest = { editFile = null },
            containerColor = RaceColors.card,
            title = { Text("Номер спортсмена", color = RaceColors.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ролик привяжется к результату этого номера, снятому в то же время.", color = RaceColors.secondary, fontSize = 13.sp)
                    Field("Номер", bibText, number = true) { bibText = it.filter { ch -> ch.isDigit() }.take(3) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setRunBib(editFile!!, bibText.toIntOrNull())
                    editFile = null
                }) { Text("Сохранить", color = RaceColors.accent) }
            },
            dismissButton = { TextButton(onClick = { editFile = null }) { Text("Отмена", color = RaceColors.text) } },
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
fun CoachQrPage(ui: UiState, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val link = SessionCodes.coachLink(ui.shareUrl)
    InfoPage("Покажите QR второму тренеру", onBack) {
        if (link.isBlank()) {
            Text("Сначала опубликуйте страницу результатов: у ссылки ещё нет адреса.", color = RaceColors.secondary)
        } else {
            QrBlock(link)
            if (ui.coachCode.isNotBlank()) {
                Text(ui.coachCode, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
            Text("Камера второго телефона откроет fotofinish://coach и подключится к этой сессии.", color = RaceColors.secondary, fontSize = 13.sp)
            SmallAction("Отправить ссылку тренерам", RaceColors.accent, Modifier.fillMaxWidth(), mark = "square.and.arrow.up") {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, link)
                }
                context.startActivity(Intent.createChooser(send, "Отправить ссылку тренерам"))
            }
        }
    }
}

@Composable
fun StartListPage(vm: ConsoleViewModel, group: String? = null, onBack: () -> Unit) {
    val ui = vm.state.value
    val people = (ui.activeAthletes + ui.athletes).distinctBy { it.bib }
    val poolPeople = ui.activeAthletes
    val lockedGroup = group?.ifBlank { null } ?: ui.competitionGroup.ifBlank { null }
    var raw by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var addBib by remember { mutableStateOf("") }
    var confirmFill by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val templateContext = androidx.compose.ui.platform.LocalContext.current
    var filePreview by remember { mutableStateOf<Pair<String, ru.fotofinish.splittime.protocol.StartListBook.Preview>?>(null) }
    val order = remember {
        androidx.compose.runtime.mutableStateListOf<Int>().apply { addAll(vm.draftStartBibs()) }
    }
    val pool = ru.fotofinish.splittime.protocol.StartQueue.pool(poolPeople, lockedGroup, order)
    val laterAttempt = ui.competitionLine.isNotEmpty() && ui.competitionRun > 1
    val preview = StartList.athletes(raw)
    if (confirmFill) {
        AlertDialog(
            onDismissRequest = { confirmFill = false },
            containerColor = RaceColors.card,
            title = { Text("Заменить старт-лист всем списком по номерам?", color = RaceColors.text) },
            confirmButton = {
                TextButton(onClick = {
                    order.clear()
                    order.addAll(ru.fotofinish.splittime.protocol.StartQueue.fill(poolPeople, lockedGroup))
                    confirmFill = false
                }) { Text("Заменить", color = RaceColors.accent) }
            },
            dismissButton = { TextButton(onClick = { confirmFill = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    InfoPage("Старт-лист", onBack) {
        Text(
            if (ui.competitionLine.isEmpty()) {
                "Очередь старта соревнования. «Готово» записывает порядок и не даёт старт."
            } else {
                "Идёт попытка ${ui.competitionRun}: добавленные стартуют в конце этой попытки."
            },
            color = RaceColors.secondary,
            fontSize = 13.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Field("Номер", addBib, number = true) { addBib = it.filter { ch -> ch.isDigit() }.take(3) }
            }
        }
        SmallAction("Добавить номер", RaceColors.accent) {
            val bib = addBib.toIntOrNull()
            if (bib != null && bib in 0..998 && bib !in order) order.add(bib)
            addBib = ""
        }
        SmallAction("Новый спортсмен…", RaceColors.cardHi, Modifier.fillMaxWidth()) { creating = true }
        SmallAction("Скачать пустой шаблон CSV", RaceColors.cardHi, Modifier.fillMaxWidth()) {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                templateContext,
                "${templateContext.packageName}.files",
                vm.writeEmptyRosterCsv(),
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            templateContext.startActivity(Intent.createChooser(send, "Скачать пустой шаблон CSV"))
        }
        if (creating) {
            val taken = people.map { it.bib }.toSet()
            AthleteEditor(
                ru.fotofinish.splittime.protocol.Athlete(0, "", "", 0, ru.fotofinish.splittime.protocol.Gender.MALE),
                onCancel = { creating = false },
                title = "Новый спортсмен",
                taken = taken,
                onSave = { athlete ->
                    vm.saveIntoOpenRoster(athlete)
                    if (athlete.bib !in order && athlete.bib in 0..998) order.add(athlete.bib)
                    creating = false
                },
            )
        }
        if (pool.isNotEmpty()) {
            Text(
                "Из ${if (lockedGroup == null) "списка" else "группы"} «${lockedGroup ?: ui.rosterTitle.substringBefore(" · ")}», ещё не в старт-листе",
                color = RaceColors.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            pool.forEach { athlete ->
                TextButton(onClick = { if (athlete.bib !in order) order.add(athlete.bib) }, modifier = Modifier.fillMaxWidth()) {
                    Text("${Cmd.pad(athlete.bib, 3)}  ${athlete.name}", color = RaceColors.text, modifier = Modifier.weight(1f))
                    Text("+", color = RaceColors.accent, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("Порядок старта · ${order.size}", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text("Порядок — перетаскиванием, убрать — крестиком.", color = RaceColors.secondary, fontSize = 12.sp)
        if (order.isEmpty()) Text(ru.fotofinish.splittime.protocol.ScreenCopy.START_ORDER_EMPTY, color = RaceColors.secondary)
        order.forEachIndexed { index, bib ->
            val name = people.firstOrNull { it.bib == bib }?.name?.ifBlank { null } ?: "без карточки"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.pointerInput(bib, order.size) {
                    detectDragGesturesAfterLongPress(
                        onDrag = { change, drag ->
                            change.consume()
                            val from = order.indexOf(bib)
                            if (from < 0) return@detectDragGesturesAfterLongPress
                            val shift = if (drag.y > 28f) 1 else if (drag.y < -28f) -1 else 0
                            val to = (from + shift).coerceIn(0, order.lastIndex)
                            if (to != from) {
                                val moved = order.removeAt(from)
                                order.add(to, moved)
                            }
                        },
                    )
                },
            ) {
                Text("${index + 1}", color = RaceColors.secondary, fontFamily = FontFamily.Monospace, modifier = Modifier.width(26.dp))
                Text(Cmd.pad(bib, 3), color = RaceColors.accent, fontFamily = RaceType.face, fontWeight = FontWeight.Bold)
                Text(name, color = if (name == "без карточки") RaceColors.secondary else RaceColors.text, modifier = Modifier.weight(1f), maxLines = 1)
                SmallAction("×", RaceColors.worst) { order.remove(bib) }
            }
        }
        if (!laterAttempt) {
            SmallAction("По возрастанию номера", RaceColors.cardHi, Modifier.fillMaxWidth()) { order.sort() }
            SmallAction("Жеребьёвка (случайный порядок)", RaceColors.cardHi, Modifier.fillMaxWidth()) { order.shuffle() }
            SmallAction(ru.fotofinish.splittime.protocol.StartQueue.button(lockedGroup), RaceColors.accent, Modifier.fillMaxWidth()) {
                if (ru.fotofinish.splittime.protocol.StartQueue.fill(poolPeople, lockedGroup).isNotEmpty()) confirmFill = true
            }
        }
        SmallAction("Готово", RaceColors.accent, Modifier.fillMaxWidth()) {
            vm.saveStartList(order.toList())
            note = vm.state.value.banner.orEmpty()
            onBack()
        }
        Text(
            "CSV, текст или Excel (.xlsx): №, Фамилия, Имя, год, пол.",
            color = RaceColors.secondary,
            fontSize = 13.sp,
        )
        Field("Список", raw, lines = 4) { raw = it }
        StartListFileButton { name, loaded -> filePreview = name to loaded }
        filePreview?.let { (name, loaded) ->
            StartListPreview(
                name,
                loaded,
                onAdd = {
                    loaded.athletes.forEach { athlete -> if (athlete.bib !in order) order.add(athlete.bib) }
                    note = vm.applyImported(loaded.athletes, replace = false)
                },
                onReplace = {
                    order.clear()
                    order.addAll(loaded.athletes.map { it.bib })
                    note = vm.applyImported(loaded.athletes, replace = true)
                },
            )
        }
        preview.forEachIndexed { index, athlete ->
            Text("${index + 1}. ${Cmd.pad(athlete.bib, 3)}  ${athlete.name}", color = RaceColors.text)
        }
        SmallAction("Поставить этот порядок", RaceColors.cardHi, Modifier.fillMaxWidth()) {
            val parsed = preview.map { it.bib }
            if (parsed.isNotEmpty()) {
                order.clear()
                order.addAll(parsed)
            }
            note = vm.applyStartList(raw)
        }
        if (note.isNotEmpty()) Text(note, color = RaceColors.text)
    }
}

@Composable
fun TwoCoursesPage(vm: ConsoleViewModel, onBack: () -> Unit) {
    var first by remember { mutableStateOf(vm.courseCode(1)) }
    var second by remember { mutableStateOf(vm.courseCode(2)) }
    var view by remember { mutableStateOf<ru.fotofinish.splittime.protocol.TwoCoursesMerge.View?>(null) }
    var live by remember { mutableStateOf(false) }
    val ready = SessionCodes.urls(first).isNotEmpty() && SessionCodes.urls(second).isNotEmpty()
    LaunchedEffect(live, first, second) {
        if (!live) return@LaunchedEffect
        while (true) {
            vm.loadTwoCourses(first, second) { loaded -> view = loaded }
            delay(3_000)
        }
    }
    InfoPage("Две трассы", onBack) {
        Text(
            "У каждой трассы свой телефон и свой мост. Вместе они видны только через интернет.",
            color = RaceColors.secondary,
            fontSize = 13.sp,
        )
        if (!live) {
            Field("Код трассы 1", first) {
                first = it
                vm.saveCourseCode(1, it)
            }
            Field("Код трассы 2", second) {
                second = it
                vm.saveCourseCode(2, it)
            }
            SmallAction("Смотреть обе трассы", if (ready) RaceColors.accent else RaceColors.cardHi, Modifier.fillMaxWidth()) {
                if (ready) live = true
            }
        } else {
            view?.sides?.forEach { side ->
                Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp)) {
                    Text(side.title.ifBlank { "Трасса ${side.course}" }, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                    if (side.coach.isNotBlank()) Text(side.coach, color = RaceColors.secondary, fontSize = 13.sp)
                    Text(
                        if (side.onCourse == 0) "На трассе никого" else "На трассе: ${side.onCourse}",
                        color = if (side.onCourse == 0) RaceColors.secondary else RaceColors.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text("Финиши", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            val rows = view?.rows.orEmpty()
            if (rows.isEmpty()) Text(ru.fotofinish.splittime.protocol.ScreenCopy.TWO_COURSES_EMPTY, color = RaceColors.secondary)
            rows.forEach { row ->
                Row(
                    Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Трасса ${row.course}  " + (row.bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "—"),
                        color = RaceColors.text,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(row.text, color = RaceColors.text, fontFamily = RaceType.face, fontWeight = FontWeight.SemiBold)
                }
            }
            SmallAction("Другие коды", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                live = false
                view = null
            }
        }
    }
}

@Composable
fun PultIntervalBlock(ui: UiState, vm: ConsoleViewModel) {
    var bib by remember { mutableStateOf("") }
    var seconds by remember { mutableIntStateOf(15) }
    Text("Свой интервал у номера", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    if (ui.bibIntervals.isEmpty()) {
        Text("Все номера идут с общим интервалом.", color = RaceColors.secondary, fontSize = 13.sp)
    }
    ui.bibIntervals.forEach { line ->
        val parts = line.split(":")
        val number = parts.getOrNull(0)?.toIntOrNull() ?: return@forEach
        val sec = parts.getOrNull(1)?.toIntOrNull() ?: return@forEach
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("№$number", color = RaceColors.text, modifier = Modifier.weight(1f))
            Text("$sec с", color = RaceColors.secondary)
            TextButton(onClick = { vm.pultClearBibInterval(number) }) { Text("Общий", color = RaceColors.wait) }
        }
    }
    Field("Номер", bib, number = true) { bib = it.filter { ch -> ch.isDigit() }.take(3) }
    Text("$seconds с", color = RaceColors.text)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallAction("−1 с", RaceColors.cardHi) { seconds = (seconds - 1).coerceIn(1, 600) }
        SmallAction("+1 с", RaceColors.accent) { seconds = (seconds + 1).coerceIn(1, 600) }
        SmallAction("Задать", RaceColors.accent) {
            val number = bib.toIntOrNull() ?: return@SmallAction
            vm.pultSetBibInterval(number, seconds)
        }
    }
    Text(
        "Необязательно. «Общий» возвращает номер к интервалу для всех.",
        color = RaceColors.secondary,
        fontSize = 12.sp,
    )
}

@Composable
fun DsqDialog(onCancel: () -> Unit, onConfirm: (String) -> Unit, headline: String = "") {
    var reason by remember { mutableStateOf(DsqReason.presets.first()) }
    var gate by remember { mutableIntStateOf(0) }
    var custom by remember { mutableStateOf("") }
    val ready = DsqReason.text(reason, gate, custom)
    RaceSheet(onDismiss = onCancel, title = "Дисквалификация", dismissLabel = "Отмена") {
        if (headline.isNotBlank()) Text(headline, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
        DsqReason.presets.forEach { item ->
            TextButton(onClick = { reason = item }, modifier = Modifier.fillMaxWidth()) {
                Text(if (item == reason) "● $item" else item, color = if (item == reason) RaceColors.accent else RaceColors.text)
            }
        }
        if (reason.contains("ворот")) {
            Text(if (gate == 0) "Номер ворот: не указан" else "Ворота № $gate", color = RaceColors.text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("−", RaceColors.cardHi) { gate = (gate - 1).coerceIn(0, 99) }
                SmallAction("+", RaceColors.accent) { gate = (gate + 1).coerceIn(0, 99) }
            }
        }
        if (reason == "Другое") Field("Причина", custom) { custom = it }
        Text(ru.fotofinish.splittime.protocol.ScreenCopy.DSQ_FOOTER, color = RaceColors.secondary, fontSize = 12.sp)
        TextButton(onClick = { ready?.let(onConfirm) }, enabled = ready != null, modifier = Modifier.fillMaxWidth()) {
            Text("DSQ", color = if (ready == null) RaceColors.secondary else RaceColors.worst)
        }
    }
}

@Composable
internal fun QrBlock(text: String) {
    val image = remember(text) { qrBitmap(text) }
    if (image != null) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(image, contentDescription = "QR", modifier = Modifier.size(200.dp).background(Color.White, RaceShape.control).padding(8.dp))
        }
    }
}

private fun qrBitmap(text: String): androidx.compose.ui.graphics.ImageBitmap? {
    if (text.isBlank()) return null
    val matrix = runCatching { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 256, 256) }.getOrNull() ?: return null
    val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    for (y in 0 until matrix.height) {
        for (x in 0 until matrix.width) {
            bitmap.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    return bitmap.asImageBitmap()
}
