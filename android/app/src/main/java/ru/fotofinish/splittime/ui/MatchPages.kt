package ru.fotofinish.splittime.ui

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Alignment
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
            Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${index + 1}. ${step.title}" + if (step.done) "  ✓" else "",
                    color = if (active || step.done) RaceColors.text else RaceColors.secondary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (active) {
                    Text(step.text, color = RaceColors.secondary, fontSize = 15.sp)
                    step.warning?.let { Text(it, color = RaceColors.wait, fontSize = 15.sp) }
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
        }
        if (current == null) {
            Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Всё готово к старту", color = RaceColors.best, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                SmallAction("Пробный заезд", RaceColors.accent, Modifier.fillMaxWidth(), onTrial)
            }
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
    Box(Modifier.size(44.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(20.dp).background(RaceColors.accent, CircleShape), contentAlignment = Alignment.Center) {
            Text("?", color = RaceColors.background, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
    if (open) {
        val found = GuideBook.hint(step)
        RaceSheet(onDismiss = { open = false }, title = "Подсказка") {
            Text(found?.second?.title ?: step, color = RaceColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                found?.second?.text ?: "Подсказка не найдена — откройте «Инструкции».",
                color = RaceColors.text,
                fontSize = 17.sp,
            )
            found?.let { (guide, _) ->
                Text("Вся инструкция «${guide.title}»", color = RaceColors.accent, fontSize = 15.sp)
            }
            TextButton(onClick = { open = false }) { Text("Закрыть", color = RaceColors.accent) }
        }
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
    var bib by remember { mutableStateOf(athlete.bib.toString()) }
    var last by remember { mutableStateOf(athlete.lastName) }
    var first by remember { mutableStateOf(athlete.firstName) }
    var year by remember { mutableStateOf(if (athlete.birthYear == 0) "" else athlete.birthYear.toString()) }
    var gender by remember { mutableStateOf(athlete.gender) }
    var rank by remember { mutableStateOf(athlete.rank) }
    var club by remember { mutableStateOf(athlete.club) }
    var problem by remember { mutableStateOf("") }
    val ranks = listOf("", "МСМК", "МС", "КМС", "I", "II", "III", "I юн.", "II юн.", "III юн.")
    val rankOptions = if (rank.isNotBlank() && rank !in ranks) ranks + rank else ranks
    RaceSheet(onDismiss = onCancel, title = "Спортсмен") {
        Text("Обязательно", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Field("Номер", bib, number = true, digits = true) { bib = it.filter { ch -> ch.isDigit() }.take(3) }
        Field("Фамилия", last) { last = it }
        Field("Имя", first) { first = it }
        Field("Год", year, number = true) { year = it.filter { ch -> ch.isDigit() }.take(4) }
        Segmented(listOf("М", "Ж"), if (gender == Gender.FEMALE) "Ж" else "М") { pick ->
            gender = if (pick == "Ж") Gender.FEMALE else Gender.MALE
        }
        Text("Необязательно", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text("Разряд", color = RaceColors.secondary, fontSize = 13.sp)
        rankOptions.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { item ->
                    TextButton(onClick = { rank = item }) {
                        Text(item.ifBlank { "—" }, color = if (rank == item) RaceColors.accent else RaceColors.text)
                    }
                }
            }
        }
        Field("Клуб", club) { club = it }
        if (problem.isNotEmpty()) Text(problem, color = RaceColors.wait, fontSize = 13.sp)
        Row {
            TextButton(onClick = onCancel) { Text("Отмена", color = RaceColors.secondary, fontSize = 17.sp) }
            TextButton(onClick = {
                val number = bib.toIntOrNull()
                val born = year.toIntOrNull()
                val years = ru.fotofinish.splittime.protocol.Athlete.validYears()
                problem = when {
                    number == null || number !in 1..998 -> "Номер от 1 до 998"
                    last.isBlank() || first.isBlank() -> "Нужны фамилия и имя"
                    born == null || born !in years -> "Год рождения ${years.first}–${years.last}"
                    else -> ""
                }
                if (problem.isEmpty() && number != null && born != null) {
                    onSave(athlete.copy(bib = number, lastName = last.trim(), firstName = first.trim(), birthYear = born, gender = gender, rank = rank.trim(), club = club.trim()))
                }
            }) { Text("Сохранить", color = RaceColors.accent, fontSize = 17.sp) }
        }
    }
}

@Composable
fun EditResultDialog(
    row: ProtocolEntry,
    others: List<ProtocolEntry> = emptyList(),
    onCancel: () -> Unit,
    onSave: (String, String) -> Boolean,
    onRerun: (() -> Unit)? = null,
) {
    var bib by remember { mutableStateOf(row.bib?.toString().orEmpty()) }
    var status by remember { mutableStateOf(if (row.display in setOf("DNF", "DNS", "DSQ")) row.display else "Время") }
    var time by remember { mutableStateOf(if (row.display in setOf("DNF", "DNS", "DSQ")) "" else row.display) }
    var problem by remember { mutableStateOf("") }
    val number = bib.toIntOrNull()
    val clash = number != null && others.any {
        it.id != row.id && it.bib == number && it.run != null && it.run == row.run && it.competitionId != null && it.competitionId == row.competitionId
    }
    RaceSheet(onDismiss = onCancel, title = "Изменить результат") {
        Text("Было", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        DigitText("${row.bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "—"} · ${row.display}", 20.sp, RaceColors.text)
        if (row.raw.isNotBlank()) Text("Сырое время датчика: ${row.raw}", color = RaceColors.secondary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        row.backup?.let { DigitText("Резерв ${TimeFormat.format(it)}", 17.sp, RaceColors.secondary) }
        if (row.note.isNotBlank()) Text(row.note, color = RaceColors.secondary, fontSize = 13.sp)
        if (row.dsqFrom != null) Text("До DSQ: ${row.dsqFrom}", color = RaceColors.secondary, fontSize = 13.sp)
        Text("Номер", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Field("1–998", bib, number = true, digits = true) { bib = it.filter { ch -> ch.isDigit() }.take(3) }
        if (clash) Text("Такой номер уже есть в этой попытке.", color = RaceColors.wait, fontSize = 13.sp)
        Text("Время или статус", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Segmented(listOf("Время", "DNF", "DNS", "DSQ"), status) { status = it }
        if (status == "Время") {
            Field("31.47 или 1:02.31", time, digits = true) { time = it }
        }
        Text("Изменение попадёт в протокол с пометкой «изменено вручную». Отдельной истории правок на телефоне нет: видны пометка, сырое время и резерв.", color = RaceColors.secondary, fontSize = 12.sp)
        if (onRerun != null) {
            TextButton(onClick = onRerun) { Text("Перезаезд — не засчитывать", color = RaceColors.wait, fontSize = 17.sp) }
        }
        if (problem.isNotEmpty()) Text(problem, color = RaceColors.wait, fontSize = 13.sp)
        Row {
            TextButton(onClick = onCancel) { Text("Отмена", color = RaceColors.secondary, fontSize = 17.sp) }
            TextButton(onClick = {
                val value = if (status == "Время") time else status
                if (onSave(bib, value)) onCancel() else problem = "Нужны номер 1–998 и время, DNF, DNS или DSQ."
            }) { Text("Сохранить", color = RaceColors.accent, fontSize = 17.sp) }
        }
    }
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
fun StartListPreview(name: String, preview: StartListBook.Preview, onAdd: () -> Unit, onReplace: () -> Unit) {
    Text(name, color = RaceColors.secondary, fontSize = 12.sp)
    Text("Проверьте", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Text("Найдено спортсменов: ${preview.athletes.size}", color = RaceColors.text, fontWeight = FontWeight.Bold)
    if (preview.columns.isNotEmpty()) Text("Столбцы: ${preview.columns.joinToString(", ")}", color = RaceColors.secondary, fontSize = 12.sp)
    if (preview.assignedBibs.isNotEmpty()) Text("Номера выданы автоматически: ${preview.assignedBibs.size}", color = RaceColors.wait, fontSize = 12.sp)
    if (preview.guessedGender.isNotEmpty()) Text("Пол определён по фамилии: ${preview.guessedGender.size}", color = RaceColors.wait, fontSize = 12.sp)
    preview.skipped.take(20).forEach { Text(it, color = RaceColors.wait, fontSize = 12.sp) }
    Text("Порядок старта как в файле", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    preview.athletes.forEachIndexed { index, athlete ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
            Text("${index + 1}", color = RaceColors.secondary, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.width(28.dp))
            Text(Cmd.pad(athlete.bib, 3), color = RaceColors.accent, fontFamily = RaceType.face, fontWeight = RaceType.weight, fontSize = 17.sp, modifier = Modifier.width(52.dp))
            Text(athlete.name, color = RaceColors.text)
        }
    }
    SmallAction("Добавить к сегодняшним", RaceColors.accent, Modifier.fillMaxWidth(), onAdd)
    SmallAction("Заменить сегодняшний список", RaceColors.cardHi, Modifier.fillMaxWidth(), onReplace)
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
