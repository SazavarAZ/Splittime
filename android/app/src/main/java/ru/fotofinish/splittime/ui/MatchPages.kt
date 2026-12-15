package ru.fotofinish.splittime.ui

import android.widget.VideoView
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import ru.fotofinish.splittime.protocol.AthleteCompare
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.CommandHelp
import ru.fotofinish.splittime.protocol.ConnectWizard
import ru.fotofinish.splittime.protocol.GuideBook
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ResultsBoard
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
    InfoPage("Подключение по шагам", onBack, sheet = true) {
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
                            1 -> {
                                SmallAction("Подключиться", RaceColors.accent) { vm.connect() }
                                val wifi = androidx.compose.ui.platform.LocalContext.current
                                SmallAction("Настройки Wi-Fi", RaceColors.cardHi) {
                                    wifi.startActivity(
                                        android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                                SmallAction("Выбрать датчик", RaceColors.cardHi) { vm.connectBle() }
                            }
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
                SmallAction("Пробный заезд", RaceColors.accent, Modifier.fillMaxWidth(), onClick = onTrial)
            }
        }
    }
}

@Composable
fun ResultsBoardPage(vm: ConsoleViewModel, onBack: () -> Unit) {
    val items = vm.boardItems()
    var order by remember { mutableStateOf(ResultsBoard.Order.RANK) }
    var metric by remember { mutableStateOf(ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME) }
    val rows = ResultsBoard.ordered(items, order)
    InfoPage("Весь протокол", onBack, trailing = { BoardExportMenu(vm, items) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("По порядку", if (order == ResultsBoard.Order.NEWEST) RaceColors.accent else RaceColors.cardHi) {
                order = ResultsBoard.Order.NEWEST
            }
            SmallAction("Рейтинг", if (order == ResultsBoard.Order.RANK) RaceColors.accent else RaceColors.cardHi) {
                order = ResultsBoard.Order.RANK
            }
            SmallAction("Время", if (metric == ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME) RaceColors.accent else RaceColors.cardHi) {
                metric = ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME
            }
            SmallAction("Скорость", if (metric == ru.fotofinish.splittime.protocol.BoardPool.Metric.SPEED) RaceColors.accent else RaceColors.cardHi) {
                metric = ru.fotofinish.splittime.protocol.BoardPool.Metric.SPEED
            }
        }
        if (rows.isEmpty()) {
            Text("Ждём первый финиш: лучший — зелёным, худший — красным, справа — отставание.", color = RaceColors.secondary)
        }
        val ranked = ResultsBoard.ordered(items, ResultsBoard.Order.RANK)
        rows.forEachIndexed { index, row ->
            val gap = ResultsBoard.gap(row, ranked)
            val gapText = if (metric == ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME) {
                gap?.let { if (it > 0.0005) "  +${TimeFormat.format(it)}" else "" }.orEmpty()
            } else ""
            val shown = ru.fotofinish.splittime.protocol.BoardPool.shown(row, metric)
            val unit = if (metric == ru.fotofinish.splittime.protocol.BoardPool.Metric.SPEED && row.seconds != null) " км/ч" else ""
            val color = when {
                row.display == "DSQ" || row.display == "DNF" -> RaceColors.worst
                index == 0 && order == ResultsBoard.Order.RANK && row.countsOnBoard() -> RaceColors.best
                else -> RaceColors.text
            }
            Text(
                "${index + 1}. ${row.bib?.let { "№${Cmd.pad(it, 3)}" } ?: "—"}  $shown$unit$gapText",
                color = color,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

/** Выгрузка «Всего протокола»: файлы, протокол федерации и чековая лента — тот же список, что на iPhone. */
@Composable
private fun BoardExportMenu(vm: ConsoleViewModel, items: List<ProtocolEntry>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ids = items.map { it.id }.toSet()
    var open by remember { mutableStateOf(false) }
    val actions = listOf<Triple<String, String, () -> Unit>>(
        Triple("Excel (.xlsx) — статистика и графики", "tablecells") { vm.exportShare("xlsx", ids = ids) },
        Triple("CSV — только таблица", "doc.plaintext") { vm.exportShare("csv", ids = ids) },
        Triple("Протокол для федерации (.txt, колонки)", "doc.text") { vm.exportShare("txt", ids = ids) },
    ) + ru.fotofinish.splittime.protocol.ReceiptRibbon.Width.entries.map { width ->
        Triple("Печать лентой ${width.mm} мм", "printer") {
            printRibbon(context, vm.ribbonTitle(), vm.ribbonLines(ids), width)
        }
    }
    Box {
        BarCircleButton("square.and.arrow.up", { if (items.isNotEmpty()) open = true }, RaceColors.accent)
        androidx.compose.material3.DropdownMenu(open, onDismissRequest = { open = false }, shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp), containerColor = RaceColors.cardHi) {
            actions.forEach { (label, symbol, action) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(label, color = RaceColors.text, fontSize = 17.sp) },
                    leadingIcon = { SymbolMark(symbol, RaceColors.text, 18.dp) },
                    onClick = {
                        open = false
                        action()
                    },
                )
            }
        }
    }
}

@Composable
fun HelpPage(onBack: () -> Unit) {
    InfoPage("Справка", onBack) {
        Text("Установка системы", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("1. Установите датчик напротив отражателя.", color = RaceColors.text, fontSize = 15.sp)
        Text("2. Настройте ворота: удерживайте Sync 4 секунды (или «Лазер» / #l) и наведите лазер на отражатель до постоянного сигнала.", color = RaceColors.text, fontSize = 15.sp)
        Text("3. Готовность старта: короткое нажатие Sync или «Старт готов» (#T).", color = RaceColors.text, fontSize = 15.sp)
        Text("Лыжи / сноуборд", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Выберите номер в «Дальше по списку» или наберите его. «СТАРТ» отправляет номер и готовность. Новый старт, пока предыдущий на трассе, сбрасывает его время. Сошедшему — DNF.", color = RaceColors.text, fontSize = 15.sp)
        Text("Подключение", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Включите датчик клавишей 1/0. На телефоне откройте «?» → «Датчик» и выберите его. Когда статус станет «Подключено», параметры — в «?» → «Настройки» → «Датчик». Сеть моста: Настройки Android → Wi‑Fi → «SplitTimeSBL», пароль skiliberty.", color = RaceColors.text, fontSize = 15.sp)
        Text("Индикация при включении", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        listOf(
            "0012    b0" to "Номер группы датчиков и наличие табло",
            "id  1-2" to "Номер датчика — всего датчиков в группе",
            "2022 07 12" to "Текущая дата: год, месяц, число",
            "12-15-33" to "Текущее время: часы, минуты, секунды",
        ).forEach { (mark, text) ->
            Text(mark, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Text(text, color = RaceColors.secondary, fontSize = 13.sp)
        }
        Text("Индикатор заряда", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Красный — нужна зарядка. Синий — половина. Зелёный — заряжен.", color = RaceColors.text, fontSize = 15.sp)
        Text("Индикатор сигнала", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Не светится — нет сигнала. Красный — слабый. Синий — достаточный. Зелёный — высокий.", color = RaceColors.text, fontSize = 15.sp)
        Text("Индикатор Bluetooth", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Не светится — выключен. Синий часто мигает — нет подключения. Постоянно или две короткие вспышки — подключён.", color = RaceColors.text, fontSize = 15.sp)
        Text("Зарядка", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Красный — заряжается. Синий — заряжен.", color = RaceColors.text, fontSize = 15.sp)
        Text("Клавиши датчика", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        listOf(
            "F1" to "Переключение режимов (#f)",
            "Sync" to "Коротко — старт готов (#T), 4 с — лазер (#l)",
            "Esc" to "Сброс (#c)",
            "1/0" to "Питание",
        ).forEach { (mark, text) ->
            Text(mark, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Text(text, color = RaceColors.secondary, fontSize = 13.sp)
        }
        Text("Все команды", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        CommandHelp.sensor.forEach { item ->
            Text(item.cmd, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontSize = 16.sp)
            Text(item.text, color = RaceColors.secondary, fontSize = 15.sp)
        }
        Text("Команды моста", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        CommandHelp.bridge.forEach { item ->
            Text(item.cmd, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontSize = 16.sp)
            Text(item.text, color = RaceColors.secondary, fontSize = 15.sp)
        }
        Text("Вводятся в «Терминале» («?» → «Датчик»). Начинаются с @ и на датчик не пересылаются.", color = RaceColors.secondary, fontSize = 13.sp)
        Text("Результаты", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Ответы датчика, похожие на время, пишутся в протокол открытой гонки вместе с номером. Лучший выделен зелёным, худший — красным. Протокол выгружается в CSV. Ответы на #e, #v, #r и установка даты и времени в протокол не попадают.", color = RaceColors.text, fontSize = 15.sp)
    }
}

@Composable
fun SettingHint(step: String) {
    var open by remember { mutableStateOf(false) }
    var whole by remember { mutableStateOf(false) }
    // HelpHint на iPhone: оранжевый «?» в круге (questionmark.circle).
    Box(Modifier.size(44.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
        SymbolMark("questionmark.circle", RaceColors.accent, 22.dp)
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
                Text(
                    "Вся инструкция «${guide.title}»",
                    color = RaceColors.accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { whole = !whole },
                )
                if (whole) {
                    guide.steps.forEachIndexed { index, step ->
                        Text("${index + 1}. ${step.title}", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
                        Text(step.text, color = RaceColors.text, fontSize = 15.sp)
                    }
                }
            }
            TextButton(onClick = { open = false }) { Text("Закрыть", color = RaceColors.accent) }
        }
    }
}

@Composable
fun GapSparkline(values: List<Double>, modifier: Modifier = Modifier) {
    if (values.size < 2) return
    val lo = minOf(0.0, values.min())
    val hi = maxOf(0.0, values.max()).coerceAtLeast(lo + 0.01)
    Canvas(modifier) {
        val span = (hi - lo).toFloat()
        fun y(v: Double) = 4.dp.toPx() + ((v - lo) / span).toFloat() * (size.height - 8.dp.toPx())
        fun x(i: Int) = i * size.width / (values.size - 1).coerceAtLeast(1)
        val y0 = y(0.0)
        drawLine(
            RaceColors.secondary.copy(alpha = 0.6f),
            Offset(0f, y0),
            Offset(size.width, y0),
            strokeWidth = 1.dp.toPx(),
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
        )
        val pts = values.indices.map { Offset(x(it), y(values[it])) }
        for (i in 0 until pts.lastIndex) drawLine(RaceColors.accent, pts[i], pts[i + 1], strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
        pts.forEach { drawCircle(RaceColors.accent, 3.dp.toPx(), it) }
    }
}

private val chartPalette = listOf(
    Color(0xFF3DDC97),
    Color(0xFFFF7A18),
    Color(0xFF5B8DEF),
    Color(0xFFE35D6A),
    Color(0xFFC9A227),
    Color(0xFF9B7BFF),
)

/** Несколько линий «время по попыткам». Ниже на графике — быстрее. Подпись оси — «попытка». */
@Composable
fun MultiAttemptChart(series: List<Pair<String, List<Double>>>, modifier: Modifier = Modifier) {
    val drawn = AthleteCompare.chartSeries(series)
    if (drawn.isEmpty()) return
    val values = drawn.flatMap { it.second }
    val lo0 = values.min()
    val hi0 = values.max().coerceAtLeast(lo0 + 0.01)
    val padValue = maxOf(0.05, (hi0 - lo0) * 0.15)
    val lo = lo0 - padValue
    val hi = hi0 + padValue
    val maxN = drawn.maxOf { it.second.size }
    val yTicks = (0 until 4).map { index -> lo + (hi - lo) * index / 3.0 }
    val xTicks = AthleteCompare.attemptAxis(maxN)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        drawn.forEachIndexed { index, (label, _) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(10.dp).background(chartPalette[index % chartPalette.size], CircleShape))
                Text(label, color = RaceColors.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(240.dp)) {
            val left = 52.dp.toPx()
            val right = 8.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = 22.dp.toPx()
            val plotLeft = left
            val plotRight = size.width - right
            val plotTop = top
            val plotBottom = size.height - bottom
            val span = (hi - lo).toFloat().coerceAtLeast(0.01f)
            fun yOf(value: Double) = plotBottom - ((value - lo) / span).toFloat() * (plotBottom - plotTop)
            fun xOf(attempt: Int): Float {
                if (maxN <= 1) return (plotLeft + plotRight) / 2f
                val t = (attempt - 1).toFloat() / (maxN - 1).toFloat()
                return plotLeft + t * (plotRight - plotLeft)
            }
            val grid = RaceColors.secondary.copy(alpha = 0.28f)
            yTicks.forEach { tick ->
                val y = yOf(tick)
                drawLine(grid, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = 1f)
                axisLabel(TimeFormat.format(tick), plotLeft - 6.dp.toPx(), y + 4.dp.toPx(), alignRight = true)
            }
            xTicks.forEach { attempt ->
                val x = xOf(attempt)
                drawLine(grid, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 1f)
                axisLabel(attempt.toString(), x, plotBottom + 14.dp.toPx(), center = true)
            }
            drawn.forEachIndexed { seriesIndex, (_, times) ->
                val color = chartPalette[seriesIndex % chartPalette.size]
                val points = times.mapIndexed { index, value -> Offset(xOf(index + 1), yOf(value)) }
                for (i in 0 until points.lastIndex) {
                    drawLine(color, points[i], points[i + 1], strokeWidth = 4f, cap = StrokeCap.Round)
                }
                points.forEach { drawCircle(color, 6f, it) }
            }
        }
        Text(
            ProtocolMenu.CHART_AXIS,
            color = RaceColors.secondary,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.axisLabel(
    text: String,
    x: Float,
    y: Float,
    alignRight: Boolean = false,
    center: Boolean = false,
) {
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        color = android.graphics.Color.argb(210, 168, 174, 182)
        textSize = 11.sp.toPx()
        textAlign = when {
            center -> android.graphics.Paint.Align.CENTER
            alignRight -> android.graphics.Paint.Align.RIGHT
            else -> android.graphics.Paint.Align.LEFT
        }
    }
    drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
}

/** Таблица сравнения и график времени по попыткам — как `AthleteCompareView`. */
@Composable
fun AthleteComparePanel(rows: List<AthleteCompare.Row>, lines: List<Pair<String, List<Double>>>) {
    Column(
        Modifier.fillMaxWidth().background(groupedCard, RaceShape.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SectionLabel(ProtocolMenu.chosenTitle(rows.size), RaceColors.accent)
        Row {
            Text("Место", color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(44.dp))
            Text("Спортсмен", color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("Лучшее", color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
            Text("Отстав.", color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(64.dp), textAlign = TextAlign.End)
        }
        rows.forEachIndexed { index, row ->
            val label = lines.getOrNull(index)?.first ?: ProtocolMenu.athleteLabel(row.bib.takeIf { it >= 0 }, null)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.place?.toString() ?: "—",
                    color = if (row.place == 1) RaceColors.best else RaceColors.text,
                    fontFamily = RaceType.face,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = Modifier.width(44.dp),
                )
                Text(
                    label,
                    color = RaceColors.text,
                    fontFamily = RaceType.face,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    row.best?.let { TimeFormat.format(it) } ?: "DNF",
                    color = RaceColors.text,
                    fontFamily = RaceType.face,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = Modifier.width(70.dp),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
                Text(
                    row.gap?.let { if (it < 0.0005) "—" else TimeFormat.formatGap(it) }.orEmpty(),
                    color = RaceColors.secondary,
                    fontFamily = RaceType.face,
                    fontSize = 15.sp,
                    modifier = Modifier.width(64.dp),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
            }
            val average = row.average?.let { "среднее ${TimeFormat.format(it)}" }
            val spread = row.spread?.let { "разброс ±${TimeFormat.format(it)}" }
            val dnf = if (row.dnf > 0) "DNF ${row.dnf}" else null
            Text(
                listOfNotNull("попыток ${row.tries}", average, spread, dnf).joinToString(" · "),
                color = RaceColors.secondary,
                fontSize = 12.sp,
            )
            if (index < rows.lastIndex) GroupDivider()
        }
    }
    if (AthleteCompare.showsGraph(lines.map { it.second })) {
        Column(
            Modifier.fillMaxWidth().background(groupedCard, RaceShape.card).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel(ProtocolMenu.CHART)
            MultiAttemptChart(lines)
            Text(ProtocolMenu.CHART_NOTE, color = RaceColors.secondary, fontSize = 11.sp)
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
    SmallAction("Смотреть", RaceColors.accent, mark = "play.fill") { player?.start() }
}

@Composable
fun CourseClipPage(name: String, path: String?, onBack: () -> Unit) {
    InfoPage(name, onBack) {
        if (path == null) {
            Text("Файл ролика не найден.", color = RaceColors.secondary)
        } else {
            var play by remember { mutableStateOf(false) }
            SmallAction(if (play) "Ролик открыт" else "Смотреть", RaceColors.accent, Modifier.fillMaxWidth(), mark = if (play) "pause.fill" else "play.fill") { play = true }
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
fun CoachWatchPage(
    onBack: () -> Unit,
    fetch: (String, (String) -> Unit) -> Unit,
    edit: (String, ru.fotofinish.splittime.protocol.FinishEdit, (String) -> Unit) -> Unit = { _, _, done ->
        done("Правки уходят только по сети моста, рядом со стартом")
    },
) {
    var code by remember { mutableStateOf("") }
    var live by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var board by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var other by remember { mutableStateOf<ru.fotofinish.splittime.protocol.CoachLive.Finish?>(null) }
    var otherBib by remember { mutableStateOf("") }
    var dsq by remember { mutableStateOf<ru.fotofinish.splittime.protocol.CoachLive.Finish?>(null) }
    var dsqReason by remember { mutableStateOf("") }
    var dnfBib by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(live, code) {
        if (!live) return@LaunchedEffect
        while (true) {
            fetch(code) { text = it }
            delay(1_000)
        }
    }
    val session = if (text.isBlank()) null else ru.fotofinish.splittime.protocol.CoachLive.parse(text)
    val sessionUrl = ru.fotofinish.splittime.protocol.SessionCodes.urls(code).firstOrNull { it.startsWith("http://") }.orEmpty()
    fun send(action: String, id: String?, bib: Int?, reason: String? = null) {
        if (!sessionUrl.startsWith("http://")) {
            note = "Правки уходят только по сети моста, рядом со стартом"
            return
        }
        edit(
            sessionUrl,
            ru.fotofinish.splittime.protocol.FinishEdit(action = action, id = id, bib = bib, reason = reason),
        ) { reply -> note = reply }
    }
    if (board && session != null) {
        val entries = ru.fotofinish.splittime.protocol.CoachLive.entries(session)
        ScoreboardPage(
            UiState(
                rosterTitle = session.competition ?: session.title,
                course = session.course.map { ru.fotofinish.splittime.protocol.Starter(it.bib, it.startedAt, it.crossedAt) },
            ),
            entries,
        ) { board = false }
        return
    }
    other?.let { row ->
        RaceAlert(
            onDismissRequest = { other = null },
            containerColor = RaceColors.card,
            title = { Text("Другой номер", color = RaceColors.text) },
            text = {
                Column {
                    Text("Кто на самом деле финишировал со временем ${row.text}?", color = RaceColors.secondary)
                    Field("Номер", otherBib, number = true) { otherBib = it.filter { ch -> ch.isDigit() }.take(3) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val bib = otherBib.toIntOrNull()
                    if (bib != null && bib in 1..998) send("bib", row.id, bib)
                    other = null
                }) { Text("Поставить", color = RaceColors.accent) }
            },
            dismissButton = { TextButton(onClick = { other = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    dsq?.let { row ->
        RaceAlert(
            onDismissRequest = { dsq = null },
            containerColor = RaceColors.card,
            title = { Text("Дисквалификация", color = RaceColors.text) },
            text = {
                Column {
                    Text("${row.bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "—"} · ${row.text}", color = RaceColors.secondary)
                    Field("Причина: пропуск ворот 3, фальстарт…", dsqReason) { dsqReason = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    send("dsq", row.id, null, dsqReason)
                    dsq = null
                }) { Text("DSQ", color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { dsq = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    dnfBib?.let { bib ->
        RaceAlert(
            onDismissRequest = { dnfBib = null },
            containerColor = RaceColors.card,
            title = { Text("Не финишировал?", color = RaceColors.text) },
            confirmButton = {
                TextButton(onClick = {
                    send("dnf", null, bib)
                    dnfBib = null
                }) { Text("№ ${Cmd.pad(bib, 3)} — DNF (упал, сошёл)", color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { dnfBib = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    InfoPage(if (live && session != null) "Финиш · по сети" else "Сессия другого тренера", onBack) {
        if (!live || session == null) {
            Field("Код или ссылка", code) { code = it }
            Text("Код вида «бакет/abcd2345» или адрес «192.168.4.2». Проще всего — отсканировать QR камерой.", color = RaceColors.secondary, fontSize = 13.sp)
            SmallAction("Смотреть", RaceColors.accent, Modifier.fillMaxWidth()) { if (code.isNotBlank()) live = true }
            if (live && text.isNotBlank() && session == null) Text("Сессия ещё не открылась", color = RaceColors.secondary)
            if (live && text.isBlank()) Text("Подключаюсь…", color = RaceColors.secondary)
        } else {
            Text(session.competition ?: session.title, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            if (session.coach.isNotBlank()) Text(session.coach, color = RaceColors.secondary, fontSize = 13.sp)
            SmallAction("Табло на весь экран", RaceColors.accent, Modifier.fillMaxWidth()) { board = true }
            if (note.isNotEmpty()) Text(note, color = RaceColors.wait, fontSize = 13.sp)
            Text("На трассе", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (session.course.isEmpty()) {
                Text("На трассе никого", color = RaceColors.secondary)
            } else {
                session.course.forEach { rider ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("№ ${Cmd.pad(rider.bib, 3)}", color = RaceColors.accent, fontFamily = RaceType.face, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        SmallAction("DNF", RaceColors.worst) { dnfBib = rider.bib }
                    }
                }
            }
            Text("Результаты · ${session.results.size}", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (session.results.isEmpty()) Text("По этому коду результатов пока нет", color = RaceColors.secondary)
            session.results.forEach { row ->
                val place = ru.fotofinish.splittime.protocol.CoachLive.place(row, session.results)
                Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(place?.toString().orEmpty(), color = if (place == 1) RaceColors.best else RaceColors.secondary, modifier = Modifier.width(28.dp), fontFamily = RaceType.face)
                        Text(row.bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "—", color = RaceColors.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(row.text, color = RaceColors.text, fontFamily = RaceType.face, fontWeight = FontWeight.SemiBold)
                    }
                    if (row.seconds != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { send("ok", row.id, null) }) { Text("Номер верный", color = RaceColors.best, fontSize = 13.sp) }
                            TextButton(onClick = { otherBib = ""; other = row }) { Text("Другой номер", color = RaceColors.accent, fontSize = 13.sp) }
                            TextButton(onClick = { send("dnf", row.id, null) }) { Text("DNF", color = RaceColors.worst, fontSize = 13.sp) }
                            TextButton(onClick = { dsqReason = ""; dsq = row }) { Text("DSQ", color = RaceColors.worst, fontSize = 13.sp) }
                        }
                    }
                }
            }
            SmallAction("Другой код", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                live = false
                text = ""
                board = false
            }
        }
    }
}

