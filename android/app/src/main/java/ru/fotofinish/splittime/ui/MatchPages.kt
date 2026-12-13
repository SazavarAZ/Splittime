package ru.fotofinish.splittime.ui

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import ru.fotofinish.splittime.protocol.AttemptSeries
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.CommandHelp
import ru.fotofinish.splittime.protocol.ConnectWizard
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.GuideBook
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ResultsBoard
import ru.fotofinish.splittime.protocol.StartListBook
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.countsOnBoard

@Composable
fun WizardPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onTrial: () -> Unit) {
    var passed by remember { mutableStateOf(setOf<Int>()) }
    val radioGood = ui.radio?.contains("хорош", ignoreCase = true) == true
    val steps = ConnectWizard.steps(
        linked = ui.linkReady && !ui.demo,
        sensor = ui.canSend && !ui.demo,
        clockSet = ui.clockPhase == "set",
        radioGood = radioGood,
        passed = passed,
        authFailed = ui.authFailed,
        bridgeTitle = ui.bridgeTitle,
        radioNote = if (ui.radioBusy) "Проверяю…" else ui.radio,
    )
    val current = ConnectWizard.current(steps, passed)
    InfoPage("Подключение по шагам", onBack) {
        steps.forEachIndexed { index, step ->
            val active = current == index
            Text(
                "${index + 1}. ${step.title}" + if (step.done) "  ✓" else "",
                color = if (active || step.done) RaceColors.text else RaceColors.secondary,
                fontWeight = FontWeight.Bold,
            )
            if (active) {
                Text(step.text, color = RaceColors.secondary, fontSize = 13.sp)
                step.warning?.let { Text(it, color = RaceColors.wait, fontSize = 13.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (index) {
                        0 -> SmallAction("Включил, дальше", RaceColors.accent) { passed = passed + 0 }
                        1 -> SmallAction("Подключиться", RaceColors.accent) { vm.connect() }
                        2 -> SmallAction("Переподключить", RaceColors.accent) { vm.connect() }
                        3 -> SmallAction("Поставить время", RaceColors.accent) { vm.sendClock() }
                        else -> SmallAction("Проверить радио", RaceColors.accent) { vm.runRadioCheck() }
                    }
                    if (index > 0) {
                        SmallAction("Пропустить", RaceColors.cardHi) { passed = passed + index }
                    }
                }
            }
        }
        if (current == null) {
            Text("Всё готово к старту", color = RaceColors.best, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            SmallAction("Пробный заезд", RaceColors.accent, Modifier.fillMaxWidth(), onTrial)
        }
    }
}

@Composable
fun ResultsBoardPage(ui: UiState, onBack: () -> Unit) {
    var order by remember { mutableStateOf(ResultsBoard.Order.RANK) }
    val rows = ResultsBoard.ordered(ui.results, order)
    InfoPage("Результаты", onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Рейтинг", if (order == ResultsBoard.Order.RANK) RaceColors.accent else RaceColors.cardHi) {
                order = ResultsBoard.Order.RANK
            }
            SmallAction("По порядку", if (order == ResultsBoard.Order.NEWEST) RaceColors.accent else RaceColors.cardHi) {
                order = ResultsBoard.Order.NEWEST
            }
        }
        if (rows.isEmpty()) {
            Text("Ждём первый финиш: лучший — зелёным, худший — красным, справа — отставание.", color = RaceColors.secondary)
        }
        val ranked = ResultsBoard.ordered(ui.results, ResultsBoard.Order.RANK)
        rows.forEachIndexed { index, row ->
            val gap = ResultsBoard.gap(row, ranked)
            val gapText = gap?.let { if (it > 0.0005) "  +${TimeFormat.format(it)}" else "" }.orEmpty()
            val color = when {
                row.display == "DSQ" || row.display == "DNF" -> RaceColors.worst
                index == 0 && order == ResultsBoard.Order.RANK && row.countsOnBoard() -> RaceColors.best
                else -> RaceColors.text
            }
            Text(
                "${index + 1}. ${row.bib?.let { "№${Cmd.pad(it, 3)}" } ?: "—"}  ${row.display}$gapText",
                color = color,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
fun HelpPage(onBack: () -> Unit) {
    InfoPage("Справка", onBack) {
        Text("Команды датчика", color = RaceColors.text, fontWeight = FontWeight.Bold)
        CommandHelp.sensor.forEach { item ->
            Text(item.cmd, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Text(item.text, color = RaceColors.secondary, fontSize = 13.sp)
        }
        Text("Коды ошибок", color = RaceColors.text, fontWeight = FontWeight.Bold)
        Text("Err1 — недопустимый символ. Err2 — неверное количество символов. Invalid action — команду принимает только стартовый датчик.", color = RaceColors.secondary, fontSize = 13.sp)
        Text("Индикаторы", color = RaceColors.text, fontWeight = FontWeight.Bold)
        CommandHelp.leds.forEach { item ->
            Text("${item.cmd}: ${item.text}", color = RaceColors.secondary, fontSize = 13.sp)
        }
        Text("Команды моста", color = RaceColors.text, fontWeight = FontWeight.Bold)
        CommandHelp.bridge.forEach { item ->
            Text(item.cmd, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Text(item.text, color = RaceColors.secondary, fontSize = 13.sp)
        }
    }
}

@Composable
fun SettingHint(step: String) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("?", color = RaceColors.accent, fontWeight = FontWeight.Bold) }
    if (open) {
        val found = GuideBook.hint(step)
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = RaceColors.card,
            title = { Text(found?.second?.title ?: "Подсказка", color = RaceColors.text) },
            text = {
                Text(
                    found?.second?.text ?: "Подсказка не найдена — откройте «Инструкции».",
                    color = RaceColors.text,
                )
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Закрыть", color = RaceColors.accent) } },
        )
    }
}

@Composable
fun AttemptChart(times: List<Double>, modifier: Modifier = Modifier) {
    if (times.size < 2) return
    val lo = times.min()
    val hi = times.max().coerceAtLeast(lo + 0.01)
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        val pad = 8.dp.toPx()
        val span = (hi - lo).toFloat()
        val step = if (times.size == 1) 0f else (size.width - pad * 2) / (times.size - 1)
        val points = times.mapIndexed { index, value ->
            val x = pad + step * index
            val y = size.height - pad - ((value - lo) / span).toFloat() * (size.height - pad * 2)
            Offset(x, y)
        }
        for (i in 0 until points.lastIndex) {
            drawLine(Color(0xFF3DDC97), points[i], points[i + 1], strokeWidth = 4f, cap = StrokeCap.Round)
        }
        points.forEach { drawCircle(Color(0xFF3DDC97), 6f, it) }
    }
}

@Composable
fun AthleteEditor(athlete: Athlete, onCancel: () -> Unit, onSave: (Athlete) -> Unit) {
    var last by remember { mutableStateOf(athlete.lastName) }
    var first by remember { mutableStateOf(athlete.firstName) }
    var year by remember { mutableStateOf(athlete.birthYear.toString()) }
    var gender by remember { mutableStateOf(athlete.gender) }
    var rank by remember { mutableStateOf(athlete.rank) }
    var club by remember { mutableStateOf(athlete.club) }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = RaceColors.card,
        title = { Text("№ ${Cmd.pad(athlete.bib, 3)}", color = RaceColors.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Field("Фамилия", last) { last = it }
                Field("Имя", first) { first = it }
                Field("Год", year, number = true) { year = it.filter { ch -> ch.isDigit() }.take(4) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallAction("М", if (gender == Gender.MALE) RaceColors.accent else RaceColors.cardHi) { gender = Gender.MALE }
                    SmallAction("Ж", if (gender == Gender.FEMALE) RaceColors.accent else RaceColors.cardHi) { gender = Gender.FEMALE }
                }
                Field("Разряд", rank) { rank = it }
                Field("Клуб", club) { club = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val born = year.toIntOrNull() ?: return@TextButton
                onSave(athlete.copy(lastName = last.trim(), firstName = first.trim(), birthYear = born, gender = gender, rank = rank.trim(), club = club.trim()))
            }) { Text("Сохранить", color = RaceColors.accent) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена", color = RaceColors.secondary) } },
    )
}

@Composable
fun EditResultDialog(row: ProtocolEntry, onCancel: () -> Unit, onSave: (String, String) -> Boolean) {
    var bib by remember { mutableStateOf(row.bib?.toString().orEmpty()) }
    var time by remember { mutableStateOf(if (row.display in setOf("DNF", "DNS", "DSQ")) row.display else row.display) }
    var problem by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = RaceColors.card,
        title = { Text("Изменить результат", color = RaceColors.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Было: ${row.bib?.let { "№${Cmd.pad(it, 3)}" } ?: "—"} · ${row.display}", color = RaceColors.secondary)
                row.backup?.let { Text("Резервное время: ${TimeFormat.format(it)}", color = RaceColors.secondary, fontSize = 12.sp) }
                if (row.note.isNotBlank()) Text(row.note, color = RaceColors.secondary, fontSize = 12.sp)
                Field("Номер", bib, number = true) { bib = it.filter { ch -> ch.isDigit() }.take(3) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Время", "DNF", "DNS", "DSQ").forEach { mark ->
                        SmallAction(mark, if (time == mark || (mark == "Время" && time !in setOf("DNF", "DNS", "DSQ"))) RaceColors.accent else RaceColors.cardHi) {
                            time = if (mark == "Время") "" else mark
                        }
                    }
                }
                if (time !in setOf("DNF", "DNS", "DSQ")) {
                    Field("31.47 или 1:02.31", time) { time = it }
                }
                Text("Изменение попадёт в протокол с пометкой «изменено вручную».", color = RaceColors.secondary, fontSize = 12.sp)
                if (problem.isNotEmpty()) Text(problem, color = RaceColors.wait, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (onSave(bib, time)) onCancel() else problem = "Нужны номер 1–998 и время, DNF, DNS или DSQ."
            }) { Text("Сохранить", color = RaceColors.accent) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена", color = RaceColors.secondary) } },
    )
}

@Composable
fun ClipPlayer(path: String) {
    var player by remember { mutableStateOf<VideoView?>(null) }
    AndroidView(
        factory = { context ->
            VideoView(context).apply {
                tag = path
                setVideoPath(path)
                setOnPreparedListener { it.isLooping = false }
                player = this
            }
        },
        modifier = Modifier.fillMaxWidth().height(180.dp),
        update = { view ->
            if (view.tag != path) {
                view.tag = path
                view.setVideoPath(path)
            }
            player = view
        },
    )
    SmallAction("Смотреть", RaceColors.accent) { player?.start() }
}

@Composable
fun CourseClipPage(name: String, path: String?, onBack: () -> Unit) {
    InfoPage(name, onBack) {
        if (path == null) {
            Text("Файл ролика не найден.", color = RaceColors.secondary)
        } else {
            var play by remember { mutableStateOf(false) }
            SmallAction(if (play) "Ролик открыт" else "Смотреть", RaceColors.accent, Modifier.fillMaxWidth()) { play = true }
            if (play) ClipPlayer(path)
        }
    }
}

@Composable
fun CourseComparePage(names: List<String>, pathOf: (String) -> String?, onBack: () -> Unit) {
    var left by remember { mutableStateOf(names.firstOrNull().orEmpty()) }
    var right by remember { mutableStateOf(names.getOrNull(1).orEmpty()) }
    var play by remember { mutableStateOf(false) }
    InfoPage("Сравнить ролики", onBack) {
        if (names.isEmpty()) {
            Text("Сначала нужен хотя бы один ролик финиша.", color = RaceColors.secondary)
        }
        names.forEach { name ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(if (left == name) "1 $name" else "Слева", RaceColors.cardHi) { left = name }
                SmallAction(if (right == name) "2 $name" else "Справа", RaceColors.cardHi) { right = name }
            }
        }
        SmallAction("Смотреть оба", RaceColors.accent, Modifier.fillMaxWidth()) { play = true }
        if (play) {
            pathOf(left)?.let { ClipPlayer(it) }
            pathOf(right)?.let { ClipPlayer(it) }
        }
    }
}

@Composable
fun CoachWatchPage(onBack: () -> Unit, fetch: (String, (String) -> Unit) -> Unit) {
    var code by remember { mutableStateOf("") }
    var live by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(live, code) {
        if (!live) return@LaunchedEffect
        while (true) {
            fetch(code) { text = it }
            delay(3_000)
        }
    }
    InfoPage("Сессия другого тренера", onBack) {
        Field("Код или ссылка", code) { code = it }
        SmallAction(if (live) "Обновляется" else "Смотреть", RaceColors.accent, Modifier.fillMaxWidth()) { live = true }
        if (text.isNotEmpty()) Text(text, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }
}

@Composable
fun StartListFileButton(onTable: (String, StartListBook.Preview) -> Unit) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@rememberLauncherForActivityResult
        val name = uri.lastPathSegment ?: "start-list"
        val table = if (name.endsWith(".xlsx", true) || bytes.size > 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            StartListBook.rows(bytes)
        } else {
            bytes.toString(Charsets.UTF_8).lineSequence().map { line ->
                when {
                    line.contains(';') -> line.split(';')
                    line.contains('\t') -> line.split('\t')
                    line.contains(',') -> line.split(',')
                    else -> line.split(' ')
                }.map { it.trim() }
            }.toList()
        }
        onTable(name, StartListBook.preview(table))
    }
    SmallAction("Импорт из Excel или CSV…", RaceColors.cardHi, Modifier.fillMaxWidth()) { pick.launch("*/*") }
}

@Composable
fun StartListPreview(name: String, preview: StartListBook.Preview, onUse: () -> Unit) {
    Text(name, color = RaceColors.secondary, fontSize = 12.sp)
    Text("Найдено спортсменов: ${preview.athletes.size}", color = RaceColors.text, fontWeight = FontWeight.Bold)
    if (preview.columns.isNotEmpty()) Text("Столбцы: ${preview.columns.joinToString(", ")}", color = RaceColors.secondary, fontSize = 12.sp)
    if (preview.assignedBibs.isNotEmpty()) Text("Номера выданы автоматически: ${preview.assignedBibs.size}", color = RaceColors.wait, fontSize = 12.sp)
    if (preview.guessedGender.isNotEmpty()) Text("Пол определён по фамилии: ${preview.guessedGender.size}", color = RaceColors.wait, fontSize = 12.sp)
    preview.skipped.take(8).forEach { Text(it, color = RaceColors.wait, fontSize = 12.sp) }
    preview.athletes.forEachIndexed { index, athlete ->
        Text("${index + 1}. ${Cmd.pad(athlete.bib, 3)}  ${athlete.name}", color = RaceColors.text)
    }
    SmallAction("Поставить этот порядок", RaceColors.accent, Modifier.fillMaxWidth(), onUse)
}

@Composable
fun CompetitionForm(onStart: (String, Int, Int, Boolean) -> Unit) {
    var name by remember { mutableStateOf("Слалом") }
    var attempts by remember { mutableIntStateOf(2) }
    var reverse by remember { mutableIntStateOf(0) }
    var best by remember { mutableStateOf(false) }
    Text("Новое соревнование", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    Field("Название", name) { name = it }
    Text("Попыток: $attempts", color = RaceColors.text)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallAction("1", if (attempts == 1) RaceColors.accent else RaceColors.cardHi) { attempts = 1 }
        SmallAction("2", if (attempts == 2) RaceColors.accent else RaceColors.cardHi) { attempts = 2 }
        SmallAction("3", if (attempts == 3) RaceColors.accent else RaceColors.cardHi) { attempts = 3 }
    }
    Text(if (reverse == 0) "Без переворота" else "Лучших наоборот: $reverse", color = RaceColors.text)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallAction("0", RaceColors.cardHi) { reverse = 0 }
        SmallAction("5", RaceColors.accent) { reverse = 5 }
        SmallAction(if (best) "По лучшему" else "По сумме", if (best) RaceColors.accent else RaceColors.cardHi) { best = !best }
    }
    SmallAction("Начать соревнование", RaceColors.accent, Modifier.fillMaxWidth()) {
        onStart(name, attempts, reverse, best)
    }
}
