package ru.fotofinish.splittime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.protocol.AthleteCompare
import ru.fotofinish.splittime.protocol.ChartScale
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TrackTrend
import ru.fotofinish.splittime.protocol.TrainingBoard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Статистика протокола, страница спортсмена и графики — StatsView, AthleteStatsView и AttemptsChart с iPhone. */

@Composable
internal fun StatsCard(padding: androidx.compose.ui.unit.Dp = 16.dp, spacing: androidx.compose.ui.unit.Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Плитка: подпись заглавными и крупные цифры. Длинная подпись ужимается, как `minimumScaleFactor`. */
@Composable
private fun StatTile(label: String, value: String, color: Color, digits: TextUnit, padding: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    Column(modifier.background(RaceColors.card, RoundedCornerShape(16.dp)).padding(padding), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var scale by remember(label) { mutableStateOf(1f) }
        Text(
            label.uppercase(),
            color = RaceColors.secondary,
            fontSize = (11 * scale).sp,
            letterSpacing = (1.5f * scale).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            onTextLayout = { if (it.hasVisualOverflow && scale > 0.6f) scale -= 0.08f },
        )
        DigitText(value, digits, color)
    }
}

private val AthleteDigits = TextStyle(
    fontFamily = RaceType.face,
    fontWeight = FontWeight.Bold,
    fontFeatureSettings = RaceType.TABULAR,
)

@Composable
internal fun StatsBody(
    ui: UiState,
    rows: List<ProtocolEntry>,
    bySum: Boolean,
    onBySum: (Boolean) -> Unit,
    onAthlete: (Int) -> Unit,
) {
    val board = remember(rows, ui.athletes) {
        TrainingBoard.of(rows) { bib -> ui.athletes.firstOrNull { it.bib == bib }?.name }
    }
    fun nameOf(bib: Int?) = bib?.let { b -> ui.athletes.firstOrNull { it.bib == b }?.name }
    StatsCard(padding = 18.dp, spacing = 4.dp) {
        SectionLabel(ProtocolMenu.BEST, RaceColors.accent)
        DigitText(board.bestSeconds?.let { TimeFormat.format(it) } ?: "—", 56.sp, RaceColors.best)
        Text(
            when {
                board.bestSeconds == null -> " "
                board.bestBib == null -> "Без номера"
                else -> "Спортсмен ${ProtocolMenu.athleteLabel(board.bestBib, nameOf(board.bestBib))}"
            },
            color = RaceColors.text,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    val tiles = listOf(
        "Попыток" to board.attempts.toString(),
        "Спортсменов" to board.athleteCount.toString(),
        "DNF" to board.dnf.toString(),
        "Среднее" to (board.average?.let { TimeFormat.rounded(it) } ?: "—"),
        "Медиана" to (board.median?.let { TimeFormat.rounded(it) } ?: "—"),
        "Разброс" to (board.spread?.let { "±${"%.2f".format(Locale.US, it)}" } ?: "—"),
    )
    tiles.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { (label, value) ->
                StatTile(label, value, if (label == "DNF" && board.dnf > 0) RaceColors.worst else RaceColors.text, 22.sp, 12.dp, Modifier.weight(1f))
            }
        }
    }
    if (board.times.size > 1) {
        StatsCard(spacing = 8.dp) {
            SectionLabel(ProtocolMenu.TRACK)
            TrackTrendChart(rows) { nameOf(it) }
        }
    }
    AthletesTable(ui, rows, board, bySum, onBySum, onAthlete)
}

@Composable
private fun AthletesTable(
    ui: UiState,
    rows: List<ProtocolEntry>,
    board: TrainingBoard.Summary,
    bySum: Boolean,
    onBySum: (Boolean) -> Unit,
    onAthlete: (Int) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<Int>()) }
    var compare by remember { mutableStateOf(false) }
    val sumMode = bySum && board.hasTwoRuns
    if (compare) {
        RaceSheet(onDismiss = { compare = false }, title = ProtocolMenu.COMPARE_TITLE, dismissLabel = "Готово", expanded = true) {
            CompareChosen(ui, rows, picked)
        }
    }
    StatsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(end = 12.dp)) { SectionLabel(if (bySum) ProtocolMenu.ATHLETES_SUM else ProtocolMenu.ATHLETES_BEST) }
            Text(
                if (picking) "Отмена" else ProtocolMenu.COMPARE,
                color = RaceColors.accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { picking = !picking; picked = emptySet() }.padding(vertical = 8.dp),
            )
        }
        if (picking) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (picked.size < 2) ProtocolMenu.COMPARE_NEED else ProtocolMenu.chosenCount(picked.size),
                    color = RaceColors.secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                val on = picked.size >= 2
                SmallAction(ProtocolMenu.COMPARE_GO, if (on) RaceColors.accent else RaceColors.accent.copy(alpha = 0.35f), labelSize = 15.sp, weight = FontWeight.Normal) {
                    if (on) compare = true
                }
            }
        }
        if (board.hasTwoRuns) {
            Segmented(listOf(ProtocolMenu.BY_BEST, ProtocolMenu.BY_SUM), if (bySum) ProtocolMenu.BY_SUM else ProtocolMenu.BY_BEST) {
                onBySum(it == ProtocolMenu.BY_SUM)
            }
        }
        Row {
            TableHead("№", Modifier.width(56.dp), TextAlign.Start)
            TableHead("Попыт.", Modifier.width(50.dp))
            Spacer(Modifier.weight(1f))
            TableHead("Лучшее", Modifier.width(74.dp))
            TableHead(if (sumMode) "Сумма" else "Среднее", Modifier.width(74.dp))
            Spacer(Modifier.width(26.dp))
        }
        val ranked = board.ranked(sumMode)
        ranked.forEachIndexed { index, person ->
            val key = person.bib ?: -1
            val lead = index == 0 && person.bib != null && (if (sumMode) person.twoRunSum else person.best) != null
            val group = ui.athletes.firstOrNull { it.bib == person.bib }?.group?.takeIf { it.isNotBlank() }
            val caption = listOfNotNull(person.name?.takeIf { it.isNotBlank() }, group).joinToString(" · ")
            Row(
                Modifier.fillMaxWidth().clickable {
                    if (picking) picked = if (key in picked) picked - key else picked + key else onAthlete(key)
                }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (picking) {
                    val on = key in picked
                    SymbolMark(if (on) "checkmark.circle.fill" else "circle", if (on) RaceColors.accent else RaceColors.secondary, 20.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            person.bib?.let { Cmd.pad(it, 3) } ?: "—",
                            color = if (lead) RaceColors.best else RaceColors.text,
                            style = AthleteDigits,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                            modifier = Modifier.width(56.dp),
                        )
                        TableCell("${person.attempts}", RaceColors.secondary, 50)
                        Spacer(Modifier.weight(1f))
                        TableCell(person.best?.let { TimeFormat.format(it) } ?: "DNF", RaceColors.text, 74)
                        TableCell(
                            (if (sumMode) person.twoRunSum else person.average)?.let { TimeFormat.format(it) } ?: "—",
                            if (sumMode) RaceColors.text else RaceColors.secondary,
                            74,
                        )
                        Box(Modifier.width(26.dp), contentAlignment = Alignment.CenterEnd) { TrendMark(person.trend) }
                    }
                    if (caption.isNotEmpty()) {
                        Text(caption, color = RaceColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (index < ranked.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(RaceColors.text.copy(alpha = 0.08f)))
        }
        Text(ProtocolMenu.TREND_FOOTER, color = RaceColors.secondary, fontSize = 11.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun TableHead(text: String, modifier: Modifier, align: TextAlign = TextAlign.End) {
    Text(text, color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = align, maxLines = 1, softWrap = false, modifier = modifier)
}

@Composable
private fun TableCell(text: String, color: Color, width: Int) {
    Text(text, color = color, style = AthleteDigits, fontSize = 15.sp, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(width.dp))
}

/** TrendIcon: зелёная вниз — последняя попытка быстрее первой. */
@Composable
private fun TrendMark(trend: Double?) {
    if (trend == null || abs(trend) < 0.0005) {
        Text("·", color = RaceColors.secondary, fontSize = 15.sp)
    } else {
        SymbolMark(if (trend < 0) "arrow.down.right" else "arrow.up.right", if (trend < 0) RaceColors.best else RaceColors.worst, 14.dp)
    }
}

@Composable
private fun CompareChosen(ui: UiState, shown: List<ProtocolEntry>, picked: Set<Int>) {
    val selected = picked.associateWith { bib ->
        shown.filter { (it.bib ?: -1) == bib }.sortedBy { it.at }.map { row ->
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
        ProtocolMenu.athleteLabel(row.bib.takeIf { it >= 0 }, name) to selected[row.bib].orEmpty().mapNotNull { it.seconds }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { AthleteComparePanel(rows, lines) }
}

/** Все попытки одного спортсмена — следующий экран с «‹», как AthleteStatsView. */
@Composable
internal fun AthleteStatsPage(ui: UiState, results: List<ProtocolEntry>, bib: Int, onBack: () -> Unit) {
    val mine = results.filter { if (bib < 0) it.bib == null else it.bib == bib }.sortedBy { it.at }
    val person = TrainingBoard.of(mine).people.firstOrNull()
    val times = person?.times.orEmpty()
    val best = person?.best
    val trend = person?.trend
    val title = if (bib < 0) "Без номера" else ProtocolMenu.athleteLabel(bib, ui.athletes.firstOrNull { it.bib == bib }?.name)
    Column(Modifier.fillMaxSize()) {
        InlineBar(title, onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).readable().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Лучшее", best?.let { TimeFormat.format(it) } ?: "—", RaceColors.best, 26.sp, 14.dp, Modifier.weight(1f))
                    StatTile("Среднее", person?.average?.let { TimeFormat.rounded(it) } ?: "—", RaceColors.text, 26.sp, 14.dp, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Разброс", person?.spread?.let { "±${"%.2f".format(Locale.US, it)}" } ?: "—", RaceColors.text, 26.sp, 14.dp, Modifier.weight(1f))
                    StatTile(
                        "Прогресс",
                        trend?.let { "%+.2f".format(Locale.US, it) } ?: "—",
                        if ((trend ?: 0.0) < 0) RaceColors.best else if ((trend ?: 0.0) > 0) RaceColors.worst else RaceColors.text,
                        26.sp,
                        14.dp,
                        Modifier.weight(1f),
                    )
                }
            }
            if (times.size > 1) {
                StatsCard(spacing = 10.dp) {
                    SectionLabel("Попытки")
                    AttemptChart(times, average = person?.average)
                }
            }
            StatsCard {
                SectionLabel(ProtocolMenu.allAttemptsTitle(person?.attempts ?: 0))
                val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                mine.forEachIndexed { index, row ->
                    val seconds = TrainingBoard.countingSeconds(row)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}", color = RaceColors.secondary, style = AthleteDigits, fontSize = 16.sp, modifier = Modifier.width(36.dp))
                        Text(clock.format(Date(row.at)), color = RaceColors.secondary, style = AthleteDigits, fontSize = 16.sp)
                        Spacer(Modifier.weight(1f))
                        Text(
                            seconds?.let { TimeFormat.format(it) } ?: row.display,
                            color = if (seconds != null && seconds == best) RaceColors.best else RaceColors.text,
                            style = AthleteDigits,
                            fontSize = 16.sp,
                        )
                        if (seconds != null && best != null) {
                            Text(TimeFormat.formatGap(seconds - best), color = RaceColors.secondary, style = AthleteDigits, fontSize = 16.sp, textAlign = TextAlign.End, modifier = Modifier.width(78.dp))
                        }
                    }
                }
            }
        }
    }
}

// Графики

/** Поле графика: слева подписи оси, снизу — подписи времени или попыток. */
private class Plot(val left: Float, val top: Float, val right: Float, val bottom: Float, val lo: Double, val hi: Double, val x0: Double, val x1: Double) {
    fun x(v: Double) = left + ((v - x0) / (x1 - x0)).toFloat() * (right - left)
    fun y(v: Double) = bottom - ((v - lo) / (hi - lo)).toFloat() * (bottom - top)
}

private fun DrawScope.grid(plot: Plot, measurer: TextMeasurer, ys: List<Pair<Double, String>>, xs: List<Pair<Double, String>>, color: Color) {
    val style = TextStyle(color = color, fontSize = 11.sp, fontFamily = RaceFonts.text, fontFeatureSettings = RaceType.TABULAR)
    val line = RaceColors.text.copy(alpha = 0.22f)
    val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))
    ys.forEach { (v, label) ->
        val y = plot.y(v)
        drawLine(line, Offset(plot.left, y), Offset(plot.right, y), 1f)
        val text = measurer.measure(label, style)
        drawText(text, topLeft = Offset(plot.left - 6.dp.toPx() - text.size.width, y - text.size.height / 2f))
    }
    xs.forEach { (v, label) ->
        val x = plot.x(v)
        drawLine(line, Offset(x, plot.top), Offset(x, plot.bottom), 1f, pathEffect = dash)
        val text = measurer.measure(label, style)
        drawText(text, topLeft = Offset((x + 3.dp.toPx()).coerceAtMost(size.width - text.size.width), plot.bottom + 4.dp.toPx()))
    }
}

/** Кривая без выбросов за точки — `interpolationMethod(.monotone)`. */
private fun DrawScope.curve(points: List<Offset>, color: Color, width: Float) {
    if (points.size < 2) return
    val m = ChartScale.monotoneSlopes(points.map { it.x.toDouble() }, points.map { it.y.toDouble() })
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val d = (b.x - a.x) / 3f
            cubicTo(a.x + d, a.y + (m[i] * d).toFloat(), b.x - d, b.y - (m[i + 1] * d).toFloat(), b.x, b.y)
        }
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round))
}

/** Касание и ведение пальцем по горизонтали; вертикальная прокрутка страницы при этом работает. */
private fun Modifier.scrub(key: Any?, onTouch: (x: Float, width: Float, density: Float) -> Unit): Modifier = pointerInput(key) {
    val onX = { x: Float -> onTouch(x, size.width.toFloat(), density) }
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onX(down.position.x)
        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
        onX(drag.position.x)
        horizontalDrag(drag.id) { change ->
            onX(change.position.x)
            change.consume()
        }
    }
}

@Composable
fun AttemptChart(times: List<Double>, modifier: Modifier = Modifier, average: Double? = null) {
    if (times.size < 2) return
    var selected by remember(times) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val pad = maxOf(0.05, (times.max() - times.min()) * 0.15)
    val lo = times.min() - pad
    val hi = times.max() + pad
    val yTicks = ChartScale.ticks(lo, hi, 4)
    val widest = yTicks.maxOfOrNull { measurer.measure(TimeFormat.format(it), TextStyle(fontSize = 11.sp, fontFamily = RaceFonts.text)).size.width } ?: 0
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildAnnotatedString {
                    val i = selected
                    if (i == null) {
                        append("Коснитесь графика, чтобы увидеть время")
                    } else {
                        append("Попытка ${i + 1}: ")
                        pushStyle(SpanStyle(color = RaceColors.text, fontWeight = FontWeight.Bold))
                        append(TimeFormat.format(times[i]))
                        pop()
                    }
                },
                color = RaceColors.secondary,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            average?.let { Text("среднее ${TimeFormat.format(it)}", color = RaceColors.secondary, fontSize = 12.sp) }
        }
        fun plot(width: Float, height: Float, dp: Float) =
            Plot(widest + 8 * dp, 4 * dp, width, height - 22 * dp, lo, hi, 0.5, times.size + 0.5)
        Canvas(
            Modifier.fillMaxWidth().height(200.dp).then(modifier).scrub(times) { x, width, density ->
                val p = plot(width, 0f, density)
                val v = 0.5 + (x - p.left) / (p.right - p.left) * times.size
                selected = (Math.round(v).toInt() - 1).coerceIn(0, times.lastIndex)
            },
        ) {
            val p = plot(size.width, size.height, density)
            grid(p, measurer, yTicks.map { it to TimeFormat.format(it) }, ChartScale.attempts(times.size).map { it.toDouble() to "$it" }, RaceColors.secondary)
            average?.let {
                val y = p.y(it)
                drawLine(RaceColors.text.copy(alpha = 0.35f), Offset(p.left, y), Offset(p.right, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            }
            selected?.let { i ->
                val x = p.x(i + 1.0)
                drawLine(RaceColors.text.copy(alpha = 0.25f), Offset(x, p.top), Offset(x, p.bottom), 1.dp.toPx())
            }
            val points = times.mapIndexed { i, t -> Offset(p.x(i + 1.0), p.y(t)) }
            curve(points, RaceColors.accent, 2.dp.toPx())
            points.forEachIndexed { i, pt -> drawCircle(if (selected == i) RaceColors.text else RaceColors.accent, if (selected == i) 6.dp.toPx() else 4.dp.toPx(), pt) }
        }
    }
}

/** Ход трассы: проценты к личному лучшему, точки — финиши, линия — среднее по соседним. */
@Composable
fun TrackTrendChart(results: List<ProtocolEntry>, name: (Int) -> String? = { null }) {
    val points = remember(results) { TrackTrend.points(results) }
    val line = remember(points) { TrackTrend.smooth(points) }
    val verdict = remember(points) { TrackTrend.verdict(points) }
    var selected by remember(points) { mutableStateOf<TrackTrend.Point?>(null) }
    val measurer = rememberTextMeasurer()
    if (points.size < 4) {
        Text("Нужно хотя бы по две попытки у нескольких спортсменов — тогда будет виден ход трассы.", color = RaceColors.secondary, fontSize = 13.sp)
    } else {
        Text(
            selected?.let { ProtocolMenu.trackPoint(ProtocolMenu.athleteLabel(it.bib, name(it.bib)), TimeFormat.format(it.seconds), it.percent) } ?: ProtocolMenu.TRACK_TOUCH,
            color = RaceColors.secondary,
            fontSize = 12.sp,
        )
        val top = points.maxOf { it.percent }.coerceAtLeast(1.0)
        val yTicks = ChartScale.ticks(0.0, top, 4, cover = true)
        val hi = maxOf(top, yTicks.last())
        val t0 = points.first().at.toDouble()
        val t1 = points.last().at.toDouble().coerceAtLeast(t0 + 60_000)
        val margin = (t1 - t0) * 0.03
        val widest = yTicks.maxOf { measurer.measure(ChartScale.percent(it), TextStyle(fontSize = 11.sp, fontFamily = RaceFonts.text)).size.width }
        val clock = remember { SimpleDateFormat("HH:mm", Locale.US) }
        Canvas(
            Modifier.fillMaxWidth().height(200.dp).scrub(points) { x, width, density ->
                val left = widest + 8 * density
                val at = t0 - margin + (x - left) / (width - left) * (t1 - t0 + 2 * margin)
                selected = points.minByOrNull { abs(it.at - at) }
            },
        ) {
            val p = Plot(widest + 8.dp.toPx(), 6.dp.toPx(), size.width, size.height - 22.dp.toPx(), 0.0, hi, t0 - margin, t1 + margin)
            grid(p, measurer, yTicks.map { it to ChartScale.percent(it) }, ChartScale.times(t0.toLong(), t1.toLong(), 4).map { it.toDouble() to clock.format(Date(it)) }, RaceColors.secondary)
            drawLine(RaceColors.best.copy(alpha = 0.5f), Offset(p.left, p.y(0.0)), Offset(p.right, p.y(0.0)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            points.forEach { pt ->
                val on = selected == pt
                drawCircle(if (on) RaceColors.text else RaceColors.accent.copy(alpha = 0.55f), if (on) 6.dp.toPx() else 3.5.dp.toPx(), Offset(p.x(pt.at.toDouble()), p.y(pt.percent)))
            }
            curve(line.map { (at, percent) -> Offset(p.x(at.toDouble()), p.y(percent)) }, RaceColors.accent, 2.5.dp.toPx())
        }
        verdict?.let { Text(it, color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
    }
    Text(ProtocolMenu.TRACK_READ, color = RaceColors.secondary, fontSize = 11.sp, lineHeight = 14.sp)
}
