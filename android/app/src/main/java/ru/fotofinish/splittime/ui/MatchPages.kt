package ru.fotofinish.splittime.ui

import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.input.pointer.pointerInput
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
import ru.fotofinish.splittime.protocol.AttemptSeries
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.AthleteCompare
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.CommandHelp
import ru.fotofinish.splittime.protocol.ConnectWizard
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.GuideBook
import ru.fotofinish.splittime.protocol.PhoneRole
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
fun ResultsBoardPage(items: List<ru.fotofinish.splittime.protocol.ProtocolEntry>, onBack: () -> Unit) {
    var order by remember { mutableStateOf(ResultsBoard.Order.RANK) }
    var metric by remember { mutableStateOf(ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME) }
    val rows = ResultsBoard.ordered(items, order)
    InfoPage("Весь протокол", onBack) {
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
        fun y(v: Double) = 4f + ((v - lo) / span).toFloat() * (size.height - 8f)
        fun x(i: Int) = i * size.width / (values.size - 1).coerceAtLeast(1)
        val y0 = y(0.0)
        drawLine(
            RaceColors.secondary.copy(alpha = 0.6f),
            Offset(0f, y0),
            Offset(size.width, y0),
            strokeWidth = 2f,
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
        )
        val pts = values.indices.map { Offset(x(it), y(values[it])) }
        for (i in 0 until pts.lastIndex) drawLine(RaceColors.accent, pts[i], pts[i + 1], strokeWidth = 4f, cap = StrokeCap.Round)
        pts.forEach { drawCircle(RaceColors.accent, 4f, it) }
    }
}

@Composable
fun AttemptChart(times: List<Double>, modifier: Modifier = Modifier, average: Double? = null) {
    if (times.size < 2) return
    var selected by remember { mutableStateOf<Int?>(null) }
    val lo = times.min()
    val hi = times.max().coerceAtLeast(lo + 0.01)
    val padValue = maxOf(0.05, (hi - lo) * 0.15)
    val low = lo - padValue
    val high = hi + padValue
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                selected?.let { index -> "Попытка ${index + 1}: ${TimeFormat.format(times[index])}" }
                    ?: "Коснитесь графика, чтобы увидеть время",
                color = RaceColors.secondary,
                fontSize = 12.sp,
                fontFamily = RaceType.face,
                modifier = Modifier.weight(1f),
            )
            average?.let { Text("среднее ${TimeFormat.format(it)}", color = RaceColors.secondary, fontSize = 12.sp) }
        }
        Canvas(
            Modifier.fillMaxWidth().height(200.dp).pointerInput(times) {
                detectTapGestures { offset ->
                    val span = size.width.toFloat().coerceAtLeast(1f)
                    val index = ((offset.x / span) * (times.size - 1)).toInt().coerceIn(0, times.lastIndex)
                    selected = index
                }
            },
        ) {
            val pad = 8.dp.toPx()
            val span = (high - low).toFloat()
            val step = if (times.size == 1) 0f else (size.width - pad * 2) / (times.size - 1)
            fun point(index: Int, value: Double) = Offset(
                pad + step * index,
                size.height - pad - ((value - low) / span).toFloat() * (size.height - pad * 2),
            )
            if (average != null) {
                val y = size.height - pad - ((average - low) / span).toFloat() * (size.height - pad * 2)
                drawLine(
                    Color.White.copy(alpha = 0.35f),
                    Offset(pad, y),
                    Offset(size.width - pad, y),
                    strokeWidth = 2f,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                )
            }
            val points = times.mapIndexed { index, value -> point(index, value) }
            for (i in 0 until points.lastIndex) {
                drawLine(RaceColors.accent, points[i], points[i + 1], strokeWidth = 4f, cap = StrokeCap.Round)
            }
            points.forEachIndexed { index, pt ->
                drawCircle(if (selected == index) Color.White else RaceColors.accent, if (selected == index) 8f else 5f, pt)
            }
        }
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
        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp),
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
                    row.gap?.let { TimeFormat.formatGap(it) }.orEmpty(),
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
            Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionLabel(ProtocolMenu.CHART)
            MultiAttemptChart(lines)
            Text(ProtocolMenu.CHART_NOTE, color = RaceColors.secondary, fontSize = 11.sp)
        }
    }
}

/** Сглаженный ход трассы: проценты к личному лучшему, не сырые секунды. */
@Composable
fun TrackTrendChart(
    results: List<ProtocolEntry>,
    modifier: Modifier = Modifier,
    name: (Int) -> String? = { null },
) {
    val points = remember(results) { ru.fotofinish.splittime.protocol.TrackTrend.points(results) }
    val line = remember(points) { ru.fotofinish.splittime.protocol.TrackTrend.smooth(points) }
    val verdict = remember(points) { ru.fotofinish.splittime.protocol.TrackTrend.verdict(points) }
    var selected by remember(points) { mutableStateOf<ru.fotofinish.splittime.protocol.TrackTrend.Point?>(null) }
    if (points.size < 4) {
        Text(
            "Нужно хотя бы по две попытки у нескольких спортсменов — тогда будет виден ход трассы.",
            color = RaceColors.secondary,
            fontSize = 13.sp,
        )
        Text(ProtocolMenu.TRACK_READ, color = RaceColors.secondary, fontSize = 11.sp)
        return
    }
    val picked = selected
    Text(
        if (picked == null) ProtocolMenu.TRACK_TOUCH
        else ProtocolMenu.trackPoint(
            ProtocolMenu.athleteLabel(picked.bib, name(picked.bib)),
            TimeFormat.format(picked.seconds),
            picked.percent,
        ),
        color = RaceColors.secondary,
        fontSize = 12.sp,
        fontFamily = RaceType.face,
    )
    val lo = line.minOf { it.second }
    val hi = line.maxOf { it.second }.coerceAtLeast(lo + 0.01)
    Canvas(
        modifier.fillMaxWidth().height(200.dp).pointerInput(points) {
            detectTapGestures { offset ->
                val pad = 8.dp.toPx()
                val t0 = line.first().first
                val t1 = line.last().first.coerceAtLeast(t0 + 1L)
                val at = t0 + ((offset.x - pad) / (size.width - pad * 2).coerceAtLeast(1f) * (t1 - t0)).toLong()
                selected = points.minByOrNull { kotlin.math.abs(it.at - at) }
            }
        },
    ) {
        val pad = 8.dp.toPx()
        val span = (hi - lo).toFloat()
        val t0 = line.first().first
        val t1 = line.last().first.coerceAtLeast(t0 + 1L)
        fun point(at: Long, percent: Double) = Offset(
            pad + ((at - t0).toFloat() / (t1 - t0).toFloat()) * (size.width - pad * 2),
            pad + ((hi - percent) / span).toFloat() * (size.height - pad * 2),
        )
        if (lo <= 0.0 && hi >= 0.0) {
            val y = pad + ((hi - 0.0) / span).toFloat() * (size.height - pad * 2)
            drawLine(
                Color.White.copy(alpha = 0.35f),
                Offset(pad, y),
                Offset(size.width - pad, y),
                strokeWidth = 2f,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
            )
        }
        val drawn = line.map { (at, percent) -> point(at, percent) }
        for (i in 0 until drawn.lastIndex) {
            drawLine(Color(0xFFFF7A18), drawn[i], drawn[i + 1], strokeWidth = 4f, cap = StrokeCap.Round)
        }
        points.forEach { drawCircle(Color(0xFFFF7A18), 5f, point(it.at, it.percent)) }
    }
    verdict?.let { Text(it, color = RaceColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
    Text(ProtocolMenu.TRACK_READ, color = RaceColors.secondary, fontSize = 11.sp)
}

@Composable
fun AthleteEditor(
    athlete: Athlete,
    onCancel: () -> Unit,
    onSave: (Athlete) -> Unit,
    title: String = "Спортсмен",
    taken: Set<Int> = emptySet(),
) {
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
    RaceSheet(onDismiss = onCancel, title = title) {
        Text("Обязательно", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Field("Номер", bib, number = true, digits = true) { bib = it.filter { ch -> ch.isDigit() }.take(3) }
        Field("Фамилия", last) { last = it }
        Field("Имя", first) { first = it }
        Field("Год", year, number = true) { year = it.filter { ch -> ch.isDigit() }.take(4) }
        Segmented(listOf("Мужской", "Женский"), if (gender == Gender.FEMALE) "Женский" else "Мужской") { pick ->
            gender = if (pick == "Женский") Gender.FEMALE else Gender.MALE
        }
        Text("Необязательно", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text("Разряд", color = RaceColors.secondary, fontSize = 13.sp)
        rankOptions.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { item ->
                    TextButton(onClick = { rank = item }) {
                        Text(item.ifBlank { "нет" }, color = if (rank == item) RaceColors.accent else RaceColors.text)
                    }
                }
            }
        }
        Field("Клуб", club) { club = it }
        if (problem.isNotEmpty()) Text(problem, color = RaceColors.wait, fontSize = 13.sp)
        Row {
            TextButton(onClick = onCancel) { Text("Отмена", color = RaceColors.secondary, fontSize = 17.sp) }
            TextButton(onClick = {
                problem = ru.fotofinish.splittime.protocol.AthleteForm.problem(bib, last, first, year, taken).orEmpty()
                val number = bib.toIntOrNull()
                val born = year.toIntOrNull()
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
    RaceSheet(onDismiss = onCancel, title = "Результат вручную") {
        Text("Было", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        DigitText("${row.bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "—"} · ${row.display}", 20.sp, RaceColors.text)
        if (row.raw.isNotBlank()) Text("Строка датчика: ${row.raw} (показано с поправкой хода часов)", color = RaceColors.secondary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        row.backup?.let { Text("Резервное время (часы телефона): ${TimeFormat.format(it)}", color = RaceColors.secondary, fontSize = 13.sp) }
        if (row.note.isNotBlank()) Text(row.note, color = RaceColors.secondary, fontSize = 13.sp)
        if (row.dsqFrom != null) Text("До DSQ: ${row.dsqFrom}", color = RaceColors.secondary, fontSize = 13.sp)
        if (row.backup != null && row.seconds != null && kotlin.math.abs(row.backup - row.seconds) > 0.05) {
            Text("Резервное время не сходится с показанием датчика.", color = RaceColors.wait, fontSize = 13.sp)
        }
        if (row.note.contains("сомнен", ignoreCase = true) || row.note.contains("Проверить номер")) {
            Text("Номер под сомнением", color = RaceColors.wait, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        Text("Номер", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Field("1–998", bib, number = true, digits = true) { bib = it.filter { ch -> ch.isDigit() }.take(3) }
        if (clash) Text("У этого номера уже есть результат в этой попытке — проверьте.", color = RaceColors.worst, fontSize = 13.sp)
        Text("Время или статус", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Segmented(listOf("Время", "DNF", "DNS", "DSQ"), status) { status = it }
        if (status == "Время") {
            Field("Время: 31.47 или 1:02.31", time, digits = true, decimal = true) { time = it }
        }
        Text("История правок", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            if (row.manual) "Пометка «изменено вручную». Отдельным списком правки не копятся: видны пометка, сырое время и резерв."
            else "Правок ещё не было. Если время поправить, останутся пометка, сырое время датчика и резерв.",
            color = RaceColors.secondary,
            fontSize = 12.sp,
        )
        if (onRerun != null) {
            TextButton(onClick = onRerun) { Text("Перезаезд — не засчитывать", color = RaceColors.wait, fontSize = 17.sp) }
        }
        if (problem.isNotEmpty()) Text(problem, color = RaceColors.wait, fontSize = 13.sp)
        Row {
            TextButton(onClick = onCancel) { Text("Отмена", color = RaceColors.secondary, fontSize = 17.sp) }
            TextButton(onClick = {
                val value = if (status == "Время") time else status
                if (onSave(bib, value)) onCancel() else problem = "Не похоже на время"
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
        AlertDialog(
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
        AlertDialog(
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
        AlertDialog(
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
    SmallAction("Добавить в конец старт-листа", RaceColors.accent, Modifier.fillMaxWidth(), onClick = onAdd)
    SmallAction("Заменить старт-лист", RaceColors.cardHi, Modifier.fillMaxWidth(), onClick = onReplace)
}

@Composable
fun CompetitionForm(
    athletes: List<ru.fotofinish.splittime.protocol.Athlete>,
    startList: List<Int>,
    watching: Boolean,
    onEditList: (List<Int>) -> Unit,
    onStart: (String, Int, Int, Boolean, String, Boolean, Int, String?, List<Int>) -> Unit,
) {
    var name by remember { mutableStateOf("Соревнование") }
    var attempts by remember { mutableIntStateOf(2) }
    var reverse by remember { mutableIntStateOf(16) }
    var best by remember { mutableStateOf(true) }
    var group by remember { mutableStateOf("") }
    var dnfContinue by remember { mutableStateOf(false) }
    var format by remember { mutableStateOf("") }
    var interval by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    var queue by remember {
        mutableStateOf(startList.ifEmpty { ru.fotofinish.splittime.protocol.StartQueue.fill(athletes, null) })
    }
    val groups = athletes.map { it.group }.filter { it.isNotBlank() }.distinct().sorted()
    val knockout = format == "parallel" || format == "cross"
    val canStart = !watching && queue.isNotEmpty() && name.isNotBlank()
    Text("Новое соревнование", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    Field("Название", name) { name = it }
    if (groups.size > 1) {
        Text("Группа", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallAction("Все группы", if (group.isEmpty()) RaceColors.accent else RaceColors.cardHi) {
                group = ""
                queue = ru.fotofinish.splittime.protocol.StartQueue.fill(athletes, null)
            }
            groups.forEach { item ->
                SmallAction(item, if (group == item) RaceColors.accent else RaceColors.cardHi) {
                    group = item
                    queue = ru.fotofinish.splittime.protocol.StartQueue.fill(athletes, item)
                }
            }
        }
        Text(
            if (group.isEmpty()) "Места — внутри каждой группы." else "Только эта группа в старт-листе и протоколе.",
            color = RaceColors.secondary,
            fontSize = 12.sp,
        )
    }
    Text("Формат", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallAction("Время", if (format.isEmpty()) RaceColors.accent else RaceColors.cardHi) {
            format = ""
            if (attempts < 2) attempts = 2
        }
        SmallAction("Параллель", if (format == "parallel") RaceColors.accent else RaceColors.cardHi) { format = "parallel" }
        SmallAction("Кросс", if (format == "cross") RaceColors.accent else RaceColors.cardHi) { format = "cross" }
    }
    Text(
        if (format == "parallel") "Параллель на вылет: квалификация, затем сетка."
        else if (format == "cross") "Сноуборд-кросс: квалификация, затем сетка."
        else "Слалом / гигант: места по сумме попыток.",
        color = RaceColors.secondary,
        fontSize = 12.sp,
    )
    Text(if (knockout) "Попытки квалификации" else "Попытки", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (knockout) SmallAction("1", if (attempts == 1) RaceColors.accent else RaceColors.cardHi) { attempts = 1 }
        SmallAction("2", if (attempts == 2) RaceColors.accent else RaceColors.cardHi) { attempts = 2 }
        SmallAction("3", if (attempts == 3) RaceColors.accent else RaceColors.cardHi) { attempts = 3 }
    }
    Text(
        if (attempts == 1) "Одна попытка." else if (best) "Места по лучшей попытке." else ru.fotofinish.splittime.protocol.ScreenCopy.FIS_SUM,
        color = RaceColors.secondary,
        fontSize = 12.sp,
    )
    if (knockout && attempts > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Лучшая попытка", if (best) RaceColors.accent else RaceColors.cardHi) { best = true }
            SmallAction("Сумма попыток", if (!best) RaceColors.accent else RaceColors.cardHi) { best = false }
        }
    }
    SmallAction(if (more) "Дополнительно ▴" else "Дополнительно ▾", RaceColors.cardHi, Modifier.fillMaxWidth()) { more = !more }
    if (!more) {
        val summary = listOf(
            if (interval == 0) "без интервала" else "интервал $interval с",
            if (attempts > 1 && reverse == 0) "без переворота" else if (attempts > 1) "обратный $reverse" else null,
            if (attempts > 1) if (dnfContinue) "сошедшие стартуют" else "сошедшие не стартуют" else null,
        ).filterNotNull().joinToString(" · ")
        Text(summary, color = RaceColors.secondary, fontSize = 12.sp)
    }
    if (more) {
        Text(if (interval == 0) "Без интервала" else "Интервал старта $interval с", color = RaceColors.text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("−5 с", RaceColors.cardHi) { interval = (interval - 5).coerceIn(0, 180) }
            SmallAction("+5 с", RaceColors.accent) { interval = (interval + 5).coerceIn(0, 180) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Нет", 30 to "30 с", 40 to "40 с", 60 to "60 с").forEach { (value, label) ->
                SmallAction(label, if (interval == value) RaceColors.accent else RaceColors.cardHi) { interval = value }
            }
        }
        Text("Отсчёт до следующего старта на карточке.", color = RaceColors.secondary, fontSize = 12.sp)
        if (attempts > 1) {
            Text(if (reverse == 0) "Без переворота" else "Первые $reverse — в обратном порядке", color = RaceColors.text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 8, 16, 32).forEach { value ->
                    SmallAction(if (value == 0) "Нет" else value.toString(), if (reverse == value) RaceColors.accent else RaceColors.cardHi) {
                        reverse = value
                    }
                }
            }
            SmallAction(
                if (dnfContinue) "Сошедшие стартуют в следующей попытке" else "Сошедшие не стартуют",
                if (dnfContinue) RaceColors.accent else RaceColors.cardHi,
                Modifier.fillMaxWidth(),
            ) { dnfContinue = !dnfContinue }
        }
    }
    Text("Старт-лист первой попытки · ${queue.size}", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    SmallAction(if (queue.isEmpty()) "Составить старт-лист" else "Изменить старт-лист", RaceColors.cardHi, Modifier.fillMaxWidth()) {
        onEditList(queue)
    }
    if (queue.isNotEmpty()) {
        Text(
            queue.take(20).joinToString("  ") { Cmd.pad(it, 3) } + if (queue.size > 20) " …" else "",
            color = RaceColors.secondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
        )
    }
    Text(
        if (group.isEmpty()) "Весь список «${ru.fotofinish.splittime.protocol.StartQueue.LIST_TITLE}» по номерам." else "Группа «$group» по номерам.",
        color = RaceColors.secondary,
        fontSize = 12.sp,
    )
    SmallAction("Начать соревнование", if (canStart) RaceColors.accent else RaceColors.cardHi, Modifier.fillMaxWidth()) {
        if (canStart) onStart(name, attempts, reverse, if (knockout) best else false, group, dnfContinue, interval, format.ifBlank { null }, queue)
    }
    Text(
        if (watching) {
            "Роль «Я смотрю»: начать соревнование нельзя. Смените роль на вкладке «Тренировка»."
        } else {
            "Табло и «На трассе» — заново, дальше — вкладка «Тренировка»."
        },
        color = RaceColors.secondary,
        fontSize = 12.sp,
    )
}

@Composable
fun CompetitionProtocolPage(ui: UiState, rows: List<ru.fotofinish.splittime.protocol.Standing>, onBack: () -> Unit) {
    InfoPage("Протокол соревнования", onBack) {
        Text(ui.competitionName, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("Места по группам. Время до сотых (FIS), равный итог — одно место.", color = RaceColors.secondary, fontSize = 12.sp)
        if (ui.role == PhoneRole.WATCH) {
            Text(
                "Роль «Я смотрю»: протокол только для просмотра. Чтобы исправить попытку, смените роль на вкладке «Тренировка».",
                color = RaceColors.secondary,
                fontSize = 12.sp,
            )
        }
        if (rows.isEmpty()) Text("В протоколе соревнования пока нет строк.", color = RaceColors.secondary)
        rows.forEach { row ->
            val who = ui.athletes.firstOrNull { it.bib == row.bib }?.name?.takeIf { it.isNotBlank() }
            Text(
                "${row.place?.toString() ?: "—"}  ${ru.fotofinish.splittime.protocol.ClipCard.title(row.bib, who)}  ${row.total?.let { ru.fotofinish.splittime.protocol.FisTime.format(it) }.orEmpty()}",
                color = if (row.place == 1) RaceColors.best else RaceColors.text,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                row.runs.mapIndexed { index, attempt ->
                    val mark = attempt?.seconds?.let { ru.fotofinish.splittime.protocol.FisTime.format(it) } ?: attempt?.display ?: "—"
                    "${index + 1}: $mark"
                }.joinToString("   "),
                color = RaceColors.secondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
            )
        }
    }
}
