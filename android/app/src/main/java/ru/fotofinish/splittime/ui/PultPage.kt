package ru.fotofinish.splittime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.protocol.PultCommands
import ru.fotofinish.splittime.protocol.ScreenCopy

/** Кнопка `.bordered`: оранжевая подпись на полупрозрачной оранжевой капсуле. */
@Composable
internal fun BorderedButton(title: String, modifier: Modifier = Modifier, symbol: String? = null, enabled: Boolean = true, size: Int = 17, tight: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(RaceColors.accent.copy(alpha = 0.25f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (tight) 9.dp else 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(if (tight) 4.dp else 8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (symbol != null) SymbolMark(symbol, RaceColors.accent, if (tight) 16.dp else 20.dp)
        Text(title, color = RaceColors.accent, fontSize = size.sp, maxLines = 1, softWrap = false)
    }
}

/** Кнопки в ряд; если не помещаются — следующая уходит на новую строку, а не сжимается. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ButtonFlow(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** TextField «Номер» внутри строки формы. */
@Composable
private fun BibField(value: String, modifier: Modifier, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = { text -> onChange(text.filter(Char::isDigit).take(3)) },
        singleLine = true,
        textStyle = TextStyle(fontFamily = RaceFonts.text, color = RaceColors.text, fontSize = 17.sp),
        cursorBrush = SolidColor(RaceColors.accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text("Номер", color = RaceColors.text.copy(alpha = 0.3f), fontSize = 17.sp)
                inner()
            }
        },
    )
}

/** Строка «№7 … 12 с». Удаление смахиванием — на всю ширину карточки. */
@Composable
private fun BibRow(bib: Int, value: String, lead: String? = null, quiet: Boolean = false, onDelete: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        SwipeRow(listOf(deleteAction(onDelete)), surface = groupedCard) {
            Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                if (lead != null) Text(lead, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.width(32.dp))
                Text("№$bib", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(value, color = if (quiet) RaceColors.secondary else RaceColors.text, fontSize = 17.sp, style = TextStyle(fontFeatureSettings = RaceType.TABULAR))
            }
        }
    }
}

/** «Выносной пульт»: связь, интервалы старта, очередь, стартовый список, события. */
@Composable
fun PultPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) {
    val pult = ui.pult
    val touch = LocalHapticFeedback.current
    var all by remember { mutableIntStateOf(pult.interval) }
    var ownBib by remember { mutableStateOf("") }
    var ownSeconds by remember { mutableIntStateOf(pult.interval) }
    var queueBib by remember { mutableStateOf("") }
    var confirmReplace by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.pultRefresh() }

    if (confirmReplace) {
        RaceAlert(
            onDismissRequest = { confirmReplace = false },
            title = { Text("Заменить очередь пульта списком «${ui.rosterTitle.substringBeforeLast(" · ")}»?", color = RaceColors.text) },
            text = { Text(ScreenCopy.PULT_REPLACE_BODY, color = RaceColors.secondary) },
            confirmButton = {
                TextButton(onClick = {
                    sent = "Очередь заменена: номеров ${vm.pultLoadList(true)}."
                    confirmReplace = false
                }) { Text("Заменить (${pult.toReplace})", color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }

    FormScreen(bar = { InlineBar("Выносной пульт", onBack = onBack) }) {
        FormSection("Связь", "Пульт связывается с мостом по радио. Нужна новая прошивка моста (вкладка PultLink) и прошивка пульта FotoFinishPult.") {
            row {
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(12.dp).background(if (pult.online) RaceColors.best else RaceColors.worst, CircleShape))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (pult.online) "Пульт на связи" else if (pult.known) "Пульт не на связи" else "Пульт ещё не подключался",
                            color = RaceColors.text, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                        )
                        pult.battery?.let { Text("Аккумулятор $it", color = RaceColors.secondary, fontSize = 15.sp) }
                        Text(
                            "Прошивка пульта: " + (pult.firmware ?: "до 2.1 (обновите)"),
                            color = if (pult.firmware == null) RaceColors.wait else RaceColors.secondary, fontSize = 12.sp, lineHeight = 16.sp,
                        )
                        pult.waitingGate?.let { Text("№$it: сигнал СТАРТ, ждём калитку", color = RaceColors.wait, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                    }
                    BorderedButton("Обновить") { vm.pultRefresh() }
                }
            }
        }

        FormSection(
            "Интервал старта — всем",
            "Как работает старт: номер набран и стоит первым в очереди, от предыдущего старта прошло не меньше интервала → пульт даёт отсчёт зуммером 5-4-3-2-1 и длинный сигнал «СТАРТ» → спортсмен открывает калитку, датчик фиксирует старт. «Установить всем» сбрасывает свои интервалы номеров.",
        ) {
            row {
                Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Интервал", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text("$all с", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = RaceType.TABULAR), modifier = Modifier.padding(end = 10.dp))
                    StepCapsule(all, 1..600, 1) { all = it }
                }
            }
            button("Установить всем одинаково", "equal.circle", enabled = ui.linkReady) {
                vm.pultSetAll(all)
                touch.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            if (pult.interval != all || pult.own.isNotEmpty()) {
                note("Сейчас: всем ${pult.interval} с" + if (pult.own.isEmpty()) "" else ", у ${pult.own.size} номеров свой")
            }
        }

        FormSection("Свой интервал у номера", "Необязательно. Смахните строку влево, чтобы номер снова шёл с общим интервалом.") {
            pult.own.forEach { (bib, seconds) -> row { BibRow(bib, "$seconds с") { vm.pultClearBibInterval(bib) } } }
            row {
                val bib = ownBib.toIntOrNull()?.takeIf { it > 0 }
                Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BibField(ownBib, Modifier.width(72.dp)) { ownBib = it }
                    Text("$ownSeconds с", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    StepCapsule(ownSeconds, 1..600, 1) { ownSeconds = it }
                    LinkText("Задать", if (bib != null && ui.linkReady) RaceColors.accent else RaceColors.secondary, bib != null && ui.linkReady) {
                        bib?.let { vm.pultSetBibInterval(it, ownSeconds) }
                        ownBib = ""
                    }
                }
            }
        }

        FormSection("Очередь на пульте", "Номера обычно набирают на пульте; отсюда можно добавить или убрать номер.") {
            if (pult.queue.isEmpty()) plain("Очередь пуста", RaceColors.secondary)
            pult.queue.forEachIndexed { index, (bib, seconds) ->
                row { BibRow(bib, "+$seconds с", lead = if (index == 0) "▶︎" else "${index + 1}.", quiet = true) { vm.pultRemove(bib) } }
            }
            row {
                val bib = queueBib.toIntOrNull()?.takeIf { it > 0 }
                Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                    BibField(queueBib, Modifier.weight(1f)) { queueBib = it }
                    LinkText("В очередь", if (bib != null && pult.online) RaceColors.accent else RaceColors.secondary, bib != null && pult.online) {
                        bib?.let(vm::pultEnqueue)
                        queueBib = ""
                    }
                }
            }
            if (pult.onCourse.isNotEmpty()) plain("На трассе: " + pult.onCourse.joinToString(", ") { "№$it" }, RaceColors.text, 15)
        }

        FormSection(
            "Стартовый список в пульт",
            "Номера из текущего списка спортсменов («Ещё» → «Список спортсменов») — в очередь пульта в порядке списка, до ${PultCommands.QUEUE_MAX}. Кто на трассе, не попадёт; № 999 — пробный заезд, тоже. Заменить очередь во время отсчёта пульт не даст. Пульт до 2.2 получает номера по одному, раз в полсекунды.",
            hint = "Стартовый список в пульт",
        ) {
            plain("Список: ${ui.rosterTitle}", RaceColors.text, 15)
            val canAppend = pult.online && pult.toAppend > 0
            button("Добавить в конец очереди (${pult.toAppend})", enabled = canAppend, color = if (canAppend) null else RaceColors.secondary) {
                sent = "Отправлено номеров: ${vm.pultLoadList(false)}. Пульт пропустит тех, кто уже в очереди или на трассе."
            }
            val canReplace = pult.online && pult.toReplace > 0 && pult.waitingGate == null
            button("Заменить очередь списком (${pult.toReplace})", enabled = canReplace, color = if (canReplace) RaceColors.worst else RaceColors.secondary) { confirmReplace = true }
            sent?.let { note(it) }
        }

        FormSection(
            "Старт через калитку",
            "Команда уходит на подключённый стартовый датчик (№ 1). Калитка пружинит назад — «без фиксации» (#o3), как на пульте «D» → «7». Калитка остаётся открытой — «?» → «Настройки» → «Датчик» → «Внешний сенсор» → «Калитка с фиксацией».",
        ) {
            button("Датчик: калитка без фиксации (#o3)", "door.left.hand.open", enabled = ui.canSend) { vm.pultGateSensor() }
        }

        if (pult.results.isNotEmpty()) {
            FormSection("Результаты с пульта") {
                pult.results.take(20).forEach { (bib, result) ->
                    row {
                        Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                            Text("№$bib", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(result, color = RaceColors.text, fontSize = 17.sp, style = TextStyle(fontFeatureSettings = RaceType.TABULAR))
                        }
                    }
                }
            }
        }

        FormSection(
            "События пульта",
            headerTrailing = if (pult.events.isEmpty()) null else ({
                Text("Очистить", color = RaceColors.accent, fontSize = 12.sp, modifier = Modifier.clickable { vm.pultClearEvents() }.padding(8.dp))
            }),
        ) {
            if (pult.events.isEmpty()) plain("Событий пока нет", RaceColors.secondary)
            pult.events.forEach { event ->
                row { Text(event, color = RaceColors.text, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.fillMaxWidth().padding(vertical = 13.dp)) }
            }
        }
    }
}

/** Обычная строка текста формы. */
internal fun FormRows.plain(text: String, color: androidx.compose.ui.graphics.Color, size: Int = 17, weight: FontWeight = FontWeight.Normal) = row {
    Text(text, color = color, fontSize = size.sp, lineHeight = (size + 5).sp, fontWeight = weight, modifier = Modifier.fillMaxWidth().padding(vertical = if (size >= 17) 14.dp else 13.dp))
}
