package ru.fotofinish.splittime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.protocol.BoardFace
import ru.fotofinish.splittime.protocol.BoardPool
import ru.fotofinish.splittime.protocol.DsqReason
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ResultMarks
import ru.fotofinish.splittime.protocol.ResultsBoard
import ru.fotofinish.splittime.protocol.ScreenCopy
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.countsOnBoard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Лучшее и худшее время списка, как `ResultStats`. */
class BoardStats(val pool: List<ProtocolEntry>) {
    private val times = pool.filter { it.countsOnBoard() }.mapNotNull { it.seconds }
    private val best = times.minOrNull()
    private val worst = times.maxOrNull()

    private fun counted(row: ProtocolEntry) = row.seconds?.takeIf { row.countsOnBoard() }
    fun isBest(row: ProtocolEntry) = counted(row)?.let { best != null && it - best < 0.0005 } == true
    fun isWorst(row: ProtocolEntry) = counted(row)?.let { best != null && worst != null && worst - best > 0.0005 && worst - it < 0.0005 } == true
}

private val markBlue = Color(0xFF6BA6FF)
private val markPurple = Color(0xFFDA34F2)

@Composable
internal fun BoardOrderPicker(board: BoardSettings, size: TextUnit = 14.sp) {
    Segmented(listOf("По порядку", "Рейтинг"), if (board.order == ResultsBoard.Order.NEWEST) "По порядку" else "Рейтинг", fontSize = size) {
        board.order = if (it == "По порядку") ResultsBoard.Order.NEWEST else ResultsBoard.Order.RANK
    }
}

@Composable
internal fun BoardMetricPicker(board: BoardSettings, size: TextUnit = 14.sp) {
    Segmented(listOf("Время", "Скорость"), if (board.metric == BoardPool.Metric.TIME) "Время" else "Скорость", fontSize = size) {
        board.metric = if (it == "Время") BoardPool.Metric.TIME else BoardPool.Metric.SPEED
    }
}

private fun whoOf(ui: UiState, row: ProtocolEntry) =
    BoardFace.label(row, if (row.athleteName.isNullOrBlank()) row.bib?.let { nameOf(ui, it) } else null)

/** Строка результата: место, номер с именем и метками, время и отставание под ним. */
@Composable
internal fun ResultRow(ui: UiState, row: ProtocolEntry, rank: Int, stats: BoardStats, board: BoardSettings) {
    val best = stats.isBest(row)
    val worst = stats.isWorst(row)
    val speed = board.metric == BoardPool.Metric.SPEED
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        DigitText("$rank", 15.sp, RaceColors.secondary, Modifier.width(40.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(whoOf(ui, row), color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val marks = ResultMarks.of(row, best, worst)
            if (marks.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    marks.forEach { mark ->
                        SectionLabel(
                            mark.text,
                            when (mark.tone) {
                                ResultMarks.Tone.BEST -> RaceColors.best
                                ResultMarks.Tone.WORST -> RaceColors.worst
                                ResultMarks.Tone.ACCENT -> RaceColors.accent
                                ResultMarks.Tone.BLUE -> markBlue
                                ResultMarks.Tone.PURPLE -> markPurple
                                ResultMarks.Tone.WAIT -> RaceColors.wait
                            },
                        )
                    }
                }
            }
            row.splits?.takeIf { it.isNotEmpty() }?.let { splits ->
                Text(
                    splits.mapIndexed { index, value -> "t${index + 1} ${TimeFormat.format(value)}" }.joinToString(" · "),
                    color = RaceColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DigitText(
                    BoardPool.shown(row, board.metric, board.meters.toDouble()), 26.sp,
                    if (best) RaceColors.best else if (worst) RaceColors.worst else RaceColors.text,
                )
                if (speed && row.seconds != null) Text("км/ч", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            val gap = if (speed) null else BoardFace.leadGap(row, stats.pool)
            if (gap != null) DigitText(if (gap < 0.0005) "—" else TimeFormat.formatGap(gap), 13.sp, if (gap < 0.0005) RaceColors.best else RaceColors.secondary)
        }
    }
}

/** Несколько значков на одной капсуле шапки, как группа кнопок панели iOS 26. */
@Composable
internal fun BarGroup(content: @Composable () -> Unit) {
    Row(Modifier.height(44.dp).clip(CircleShape).background(barButtonFill()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
internal fun BarGroupIcon(symbol: String, enabled: Boolean, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.width(44.dp).height(44.dp).alpha(if (enabled) 1f else 0.4f).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { SymbolMark(symbol, if (enabled) tint else RaceColors.secondary, 22.dp) }
}

/** «Весь протокол»: табло этой тренировки целиком, с правкой по смахиванию. */
@Composable
fun ResultsBoardPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) {
    val watching = ui.role == PhoneRole.WATCH
    val items = vm.boardItems()
    val board = vm.board
    val stats = BoardStats(items)
    val ordered = ResultsBoard.ordered(items, board.order)
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    var swapFrom by remember { mutableStateOf<ProtocolEntry?>(null) }
    var dsq by remember { mutableStateOf<ProtocolEntry?>(null) }
    var edit by remember { mutableStateOf<ProtocolEntry?>(null) }
    var clip by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showBoard by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(vm.autoIncrement()) }

    if (showBoard) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showBoard = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) { ScoreboardPage(ui, items, board.metric, board.meters.toDouble()) { showBoard = false } }
    }
    clip?.let { (name, title) ->
        FormSheet(title, onCancel = { clip = null }) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                val path = vm.courseVideoPath(name)
                if (path == null) Text("Файл ролика не найден.", color = RaceColors.secondary, fontSize = 15.sp) else Column { ClipPlayer(path) }
            }
        }
    }
    dsq?.let { row -> DsqSheet(ui, row, onCancel = { dsq = null }) { reason -> vm.setDsq(row.id, true, reason); dsq = null } }
    edit?.let { row -> ResultEditSheet(ui, vm, row, row.bib ?: 0, row.run, row.competitionId) { edit = null } }
    if (confirmClear) {
        RaceAlert(
            onDismissRequest = { confirmClear = false },
            title = { Text("Удалить результаты «${ui.variant.title}» этой тренировки?", color = RaceColors.text) },
            text = {
                Text(
                    (if (ui.trainingStarted == null) "Тренировку не начинали — удалятся результаты за сегодня. " else "") +
                        "Прошлые тренировки в «Статистике» не затрагиваются. Восстановить удалённое нельзя.",
                    color = RaceColors.secondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.clearProtocol(items.map { it.id }); confirmClear = false }) {
                    Text("Удалить ${items.size} — насовсем", color = RaceColors.worst)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        InlineBar(ui.variant.title, onBack = onBack) {
            BarGroup {
                BarGroupIcon("arrow.up.left.and.arrow.down.right", true, RaceColors.accent) { showBoard = true }
                BoardExportMenu(vm, items)
                if (!watching) BarGroupIcon("trash", items.isNotEmpty(), RaceColors.worst) { confirmClear = true }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 24.dp)) {
            item {
                FormSection(
                    footer = "Номер спортсмена для результата берётся из стартового блока (кто стартовал первым, тот и финишировал), а если стартового блока нет — текущий номер на экране.",
                ) {
                    row { Box(Modifier.padding(vertical = 14.dp)) { BoardOrderPicker(board) } }
                    row { Box(Modifier.padding(vertical = 14.dp)) { BoardMetricPicker(board) } }
                    if (board.metric == BoardPool.Metric.SPEED) {
                        row {
                            Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                                Text(boldTail("Дистанция: ", "${board.meters} м"), color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                                StepCapsule(board.meters, 5..1000, 5) { board.meters = it }
                            }
                        }
                    }
                    toggle("Увеличивать номер спортсмена после результата", auto) {
                        auto = it
                        vm.setAutoIncrement(it)
                    }
                    if (!watching && ui.results.any { it.demo }) button("Удалить демо-результаты", color = RaceColors.worst) { vm.removeDemoResults() }
                }
            }
            item {
                Text(
                    "Протокол (${items.size})", color = RaceColors.secondary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 36.dp, top = 20.dp, bottom = 8.dp),
                )
            }
            val notes = buildList<@Composable () -> Unit> {
                if (watching) add { NoteRow("eye", "Роль «Я смотрю»: протокол только для просмотра. Чтобы исправить или удалить запись, смените роль на вкладке «Тренировка».") }
                if (items.isEmpty()) {
                    add {
                        Text("Результатов пока нет. Сюда попадают ответы датчика, похожие на время.", color = RaceColors.secondary, fontSize = 17.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp))
                    }
                }
                swapFrom?.let { first ->
                    add {
                        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SymbolMark("arrow.left.arrow.right", RaceColors.accent, 20.dp)
                            Text("Обмен номерами: ${whoOf(ui, first)} — коснитесь второго результата", color = RaceColors.accent, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            LinkText("Отмена", RaceColors.accent, true) { swapFrom = null }
                        }
                    }
                }
            }
            val total = notes.size + ordered.size
            itemsIndexed(notes) { index, note -> ListCard(index, total) { Box(Modifier.padding(horizontal = 20.dp)) { note() } } }
            itemsIndexed(ordered, key = { _, row -> row.id }) { at, row ->
                val surface = if (swapFrom?.id == row.id) RaceColors.accent.copy(alpha = 0.25f).compositeOver(groupedCard) else groupedCard
                ListCard(notes.size + at, total) {
                    SwipeRow(
                        trailing = if (watching) emptyList() else listOfNotNull(
                            if (row.dsqFrom != null) SwipeAction("Снять DSQ", "nosign", RaceColors.wait) { vm.setDsq(row.id, false) }
                            else if (row.seconds != null) SwipeAction("DSQ", "nosign", RaceColors.wait) { dsq = row }
                            else null,
                            deleteAction { vm.deleteResult(row.id) },
                        ),
                        leading = if (watching) emptyList() else listOf(
                            SwipeAction("Обмен", "arrow.left.arrow.right", Color(0xFF0091FF)) { swapFrom = row },
                            SwipeAction("Изменить", "pencil", markPurple) { edit = row },
                        ),
                        surface = surface,
                    ) {
                        Column(
                            Modifier.fillMaxWidth().then(
                                if (swapFrom == null) Modifier else Modifier.clickable {
                                    swapFrom?.let { first -> if (first.id != row.id) vm.swapResults(first.id, row.id) }
                                    swapFrom = null
                                },
                            ).padding(horizontal = 20.dp, vertical = 11.dp),
                        ) {
                            ResultRow(ui, row, at + 1, stats, board)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(ResultMarks.caption(row, clock.format(Date(row.at))), color = RaceColors.secondary, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f))
                                vm.clipFor(row)?.let { found -> ClipLink("Трасса", "film") { clip = found.file to whoOf(ui, row) } }
                                vm.finishVideoOf(row)?.let { name -> ClipLink("Видео финиша", "video.fill") { clip = name to "${whoOf(ui, row)} · ${row.seconds?.let(TimeFormat::format) ?: row.display}" } }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Строка длинного списка: вместе они рисуют одну карточку со скруглением сверху и снизу. */
@Composable
private fun ListCard(index: Int, total: Int, content: @Composable () -> Unit) {
    val r = IosList.cornerRadius
    val shape = RoundedCornerShape(
        topStart = if (index == 0) r else 0.dp, topEnd = if (index == 0) r else 0.dp,
        bottomStart = if (index == total - 1) r else 0.dp, bottomEnd = if (index == total - 1) r else 0.dp,
    )
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape).background(groupedCard)) {
        content()
        if (index > 0) Box(Modifier.padding(horizontal = 20.dp)) { GroupDivider() }
    }
}

@Composable
private fun NoteRow(symbol: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        FormIcon(symbol, RaceColors.secondary)
        Text(text, color = RaceColors.secondary, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun ClipLink(title: String, symbol: String, onClick: () -> Unit) {
    Row(Modifier.clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SymbolMark(symbol, RaceColors.accent, 14.dp)
        Text(title, color = RaceColors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

internal fun boldTail(label: String, value: String): AnnotatedString = buildAnnotatedString {
    append(label)
    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
    append(value)
    pop()
}

/** «Дисквалификация»: причина списком, номер ворот, свой текст для «Другое». */
@Composable
private fun DsqSheet(ui: UiState, row: ProtocolEntry, onCancel: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf(DsqReason.presets.first()) }
    var gate by remember { mutableIntStateOf(0) }
    var custom by remember { mutableStateOf("") }
    val ready = DsqReason.text(reason, gate, custom)
    FormSheet("Дисквалификация", onCancel, action = "DSQ", enabled = ready != null, onAction = { ready?.let(onConfirm) }) {
        FormSection("${whoOf(ui, row)} · ${row.seconds?.let(TimeFormat::format) ?: row.display}") {
            DsqReason.presets.forEach { item ->
                row {
                    Row(Modifier.fillMaxWidth().clickable { reason = item }.formRow(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        if (item == reason) SymbolMark("checkmark", RaceColors.accent, 18.dp)
                    }
                }
            }
            if (reason.contains("ворот")) {
                row {
                    Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (gate == 0) "Номер ворот: не указан" else "Ворота № $gate", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        StepCapsule(gate, 0..99, 1) { gate = it }
                    }
                }
            }
            if (reason == "Другое") field("Причина", custom) { custom = it }
        }
        FormSection { note(ScreenCopy.DSQ_FOOTER) }
    }
}
