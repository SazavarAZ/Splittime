package ru.fotofinish.splittime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.ClipCard
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.Competition
import ru.fotofinish.splittime.protocol.FisTime
import ru.fotofinish.splittime.protocol.KnockoutFormat
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ScreenCopy
import ru.fotofinish.splittime.protocol.Standing
import ru.fotofinish.splittime.protocol.StartQueue
import ru.fotofinish.splittime.protocol.TimeFormat

/** Соревнование: настройка, старт-лист, карточка и протокол — Competition.swift и ResultEdit.swift с iPhone. */

internal fun nameOf(ui: UiState, bib: Int): String? =
    (ui.activeAthletes.firstOrNull { it.bib == bib } ?: ui.todayChecklist.firstOrNull { it.bib == bib })?.name?.ifBlank { null }

private fun listTitle(ui: UiState) = ui.rosterTitle.substringBefore(" · ")

/** Поля нового соревнования. Формат, попытки и порядок запоминаются, название и группа — нет. */
internal class CompetitionDraft(private val vm: ConsoleViewModel) {
    private fun number(key: String, fallback: Int) = vm.pref(key).toIntOrNull() ?: fallback
    var name by mutableStateOf("Соревнование")
    var group by mutableStateOf("")
    var startList by mutableStateOf(listOf<Int>())
    var loadedFor: List<Any?>? = null
    private var attemptsState by mutableStateOf(number("comp.attempts", 2))
    private var reverseState by mutableStateOf(number("comp.reverseTop", 16))
    private var dnfState by mutableStateOf(vm.pref("comp.dnfContinue") == "1")
    private var intervalState by mutableStateOf(number("comp.interval", 0))
    private var formatState by mutableStateOf(KnockoutFormat.of(vm.pref("comp.format")))
    private var bestState by mutableStateOf(vm.pref("comp.qualBest", "1") == "1")

    var attempts: Int
        get() = attemptsState
        set(value) { attemptsState = value; vm.setPref("comp.attempts", "$value") }
    var reverseTop: Int
        get() = reverseState
        set(value) { reverseState = value; vm.setPref("comp.reverseTop", "$value") }
    var dnfContinue: Boolean
        get() = dnfState
        set(value) { dnfState = value; vm.setPref("comp.dnfContinue", if (value) "1" else "0") }
    var interval: Int
        get() = intervalState
        set(value) { intervalState = value; vm.setPref("comp.interval", "$value") }
    var format: KnockoutFormat?
        get() = formatState
        set(value) {
            formatState = value
            vm.setPref("comp.format", value?.code.orEmpty())
            // Одна попытка — только для квалификации к сетке на вылет.
            if (value == null && attempts < 2) attempts = 2
        }
    var qualBest: Boolean
        get() = bestState
        set(value) { bestState = value; vm.setPref("comp.qualBest", if (value) "1" else "0") }

    val ranksByBest: Boolean get() = format != null && (attempts == 1 || qualBest)
    val rankingTitle: String get() = Competition("", "", attempts, 0, emptyList(), ranksByBest = ranksByBest).rankingTitle

    /** «интервал 30 с · обратный 16 · сошедшие не стартуют». */
    val moreSummary: String
        get() = listOfNotNull(
            if (interval == 0) "без интервала" else "интервал $interval с",
            if (attempts > 1) if (reverseTop == 0) "без переворота" else "обратный $reverseTop" else null,
            if (attempts > 1) if (dnfContinue) "сошедшие стартуют" else "сошедшие не стартуют" else null,
        ).joinToString(" · ")

    val attemptsFooter: String
        get() {
            if (attempts == 1) return "Одна попытка квалификации: посев в сетку — по её времени."
            val places = if (attempts == 2) "двух попыток" else "двух лучших попыток из трёх"
            if (format == null) return "У каждого не больше $attempts попыток. Места — по сумме $places."
            val count = if (attempts == 2) "двух" else "трёх"
            return if (qualBest) "Квалификация из $count попыток, посев в сетку — по лучшей из них (сноуборд-кросс, ICR 5501)."
            else "Квалификация из $count попыток, посев в сетку — по сумме $places."
        }
}

/** По какому списку составлен старт-лист: сменился — составляется заново. */
internal fun rosterKey(ui: UiState): List<Any?> = listOf(ui.rosterSource, ui.savedLists.selected, ui.activeAthletes.map { it.bib })

@Composable
internal fun ColumnScope.CompetitionSetup(ui: UiState, vm: ConsoleViewModel, draft: CompetitionDraft, onOpen: (String) -> Unit, onStarted: () -> Unit) {
    val watching = ui.role == PhoneRole.WATCH
    val canStart = !watching && draft.startList.isNotEmpty() && draft.name.isNotBlank()
    val groups = ui.activeAthletes.map { it.group }.distinct().sorted()
    var more by remember { mutableStateOf(false) }
    val format = draft.format
    val title = listTitle(ui)
    val source = rosterKey(ui)
    LaunchedEffect(source) {
        if (draft.loadedFor != source) {
            draft.loadedFor = source
            if (draft.group !in groups) draft.group = ""
            draft.startList = StartQueue.fill(ui.activeAthletes, draft.group)
        }
    }
    FormColumn {
        RosterSection(ui, vm, onOpen)
        FormSection("Название") { field("Например, Кубок школы — слалом", draft.name) { draft.name = it } }
        if (groups.size > 1) {
            FormSection("Группа", if (draft.group.isEmpty()) "Места — внутри каждой группы." else "Только эта группа в старт-листе и протоколе.") {
                picker("Группа", listOf("Все группы") + groups, groups.indexOf(draft.group) + 1) {
                    draft.group = if (it == 0) "" else groups[it - 1]
                    draft.startList = StartQueue.fill(ui.activeAthletes, draft.group)
                }
            }
        }
        FormSection(
            "Формат",
            format?.let { "${it.title}: квалификация, затем сетка." } ?: "Слалом / гигант: места по сумме попыток.",
            footerFull = format?.let { "Попытки ниже — квалификация на время. По её итогу строится сетка: ${it.subtitle.lowercase()}." }
                ?: "Слалом / гигант: места по сумме попыток. Время в протоколе — до сотых без округления (FIS), равное время — одно место.",
        ) {
            segmented(listOf("Время") + KnockoutFormat.entries.map { it.short }, format?.short ?: "Время") { pick ->
                draft.format = KnockoutFormat.entries.firstOrNull { it.short == pick }
            }
        }
        FormSection(
            if (format == null) "Попытки" else "Попытки квалификации",
            if (draft.attempts == 1) "Одна попытка." else "Места ${draft.rankingTitle}.",
            footerFull = draft.attemptsFooter,
        ) {
            segmented(if (format != null) listOf("1", "2", "3") else listOf("2", "3"), "${draft.attempts}") { draft.attempts = it.toInt() }
            if (format != null && draft.attempts > 1) {
                segmented(listOf("Лучшая попытка", "Сумма попыток"), if (draft.qualBest) "Лучшая попытка" else "Сумма попыток") { draft.qualBest = it == "Лучшая попытка" }
            }
        }
        FormSection {
            row {
                Row(Modifier.fillMaxWidth().clickable { more = !more }.formRow(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Дополнительно", color = RaceColors.text, fontSize = 17.sp)
                    Text(
                        draft.moreSummary,
                        color = RaceColors.secondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    SymbolMark(if (more) "chevron.up" else "chevron.down", RaceColors.accent, 14.dp)
                }
            }
        }
        if (more) {
            FormSection(
                "Интервал старта",
                "Отсчёт до следующего старта на карточке.",
                footerFull = "Обратный отсчёт до следующего старта на карточке соревнования. С голосом (Настройки → Звук и голос): вызов следующего на старт и сигналы за 5 секунд.",
            ) {
                stepper(if (draft.interval == 0) "Без интервала" else "Интервал старта ${draft.interval} с", draft.interval, 0..180, 5) { draft.interval = it }
                chips(listOf(0, 30, 40, 60), draft.interval, { if (it == 0) "Нет" else "$it с" }) { draft.interval = it }
            }
            if (draft.attempts > 1) {
                FormSection(
                    "Порядок следующей попытки",
                    if (draft.dnfContinue) "Сошедшие стартуют последними." else "Сошедшие не стартуют.",
                    footerFull = "После попытки первые по сумме времени стартуют в обратном порядке (лучший — последним из них), остальные — по результату. " +
                        if (draft.dnfContinue) "Сошедшие (DNF, DSQ) стартуют последними, по старт-листу; в протоколе они без места, если у них меньше двух финишей."
                        else "Сошедшие (DNF, DSQ) в следующую попытку не стартуют.",
                ) {
                    stepper(if (draft.reverseTop == 0) "Без переворота" else "Первые ${draft.reverseTop} — в обратном порядке", draft.reverseTop, 0..99, 1) { draft.reverseTop = it }
                    chips(listOf(0, 8, 16, 32), draft.reverseTop, { if (it == 0) "Нет" else "$it" }) { draft.reverseTop = it }
                    toggle("Сошедшие стартуют в следующей попытке", draft.dnfContinue) { draft.dnfContinue = it }
                }
            }
        }
        FormSection(
            "Старт-лист первой попытки · ${draft.startList.size}",
            if (draft.group.isEmpty()) "Весь список «$title» по номерам." else "Группа «${draft.group}» по номерам.",
            footerFull = "Сначала — ${if (draft.group.isEmpty()) "весь список «$title»" else "группа «${draft.group}» из списка «$title»"} по номерам. " +
                "Можно добавить спортсмена или номер прямо здесь, убрать, поменять порядок или провести жеребьёвку. Во время соревнования старт-лист тоже можно править.",
        ) {
            row {
                Row(Modifier.fillMaxWidth().clickable { onOpen("start-list") }.formRow(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (draft.startList.isEmpty()) "Составить старт-лист" else "Изменить старт-лист", color = RaceColors.text, fontSize = 17.sp)
                        if (draft.startList.isNotEmpty()) {
                            Text(
                                draft.startList.take(20).joinToString("  ") { Cmd.pad(it, 3) } + if (draft.startList.size > 20) " …" else "",
                                color = RaceColors.secondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                style = tabular,
                            )
                        }
                    }
                    Chevron()
                }
            }
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction(
                "Начать соревнование",
                RaceColors.accent,
                Modifier.fillMaxWidth().alpha(if (canStart) 1f else 0.4f),
                "flag.checkered",
                minHeight = 50.dp,
            ) {
                if (canStart) {
                    vm.startCompetition(
                        draft.name, draft.attempts, draft.reverseTop, draft.ranksByBest, draft.interval,
                        draft.group.ifEmpty { null }, draft.dnfContinue, draft.startList, format?.code,
                    )
                    onStarted()
                }
            }
            Text(
                if (watching) "Роль «Я смотрю»: начать соревнование нельзя. Смените роль на вкладке «Тренировка»."
                else "Табло и «На трассе» — заново, дальше — вкладка «Тренировка».",
                color = RaceColors.secondary,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

private val tabular = TextStyle(fontFeatureSettings = RaceType.TABULAR)

private fun FormRows.stepper(label: String, value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) = row {
    Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
        StepCapsule(value, range, step, onChange)
    }
}

/** Ряд быстрых значений: выбранное оранжевое, остальные серые. */
private fun FormRows.chips(values: List<Int>, selected: Int, title: (Int) -> String, onPick: (Int) -> Unit) = row {
    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { value ->
            val tint = if (value == selected) RaceColors.accent else RaceColors.secondary
            Box(Modifier.clip(CircleShape).background(tint.copy(alpha = 0.18f)).clickable { onPick(value) }.padding(horizontal = 14.dp, vertical = 7.dp)) {
                Text(title(value), color = tint, fontSize = 17.sp)
            }
        }
    }
}

// Старт-лист

/**
 * Редактор старт-листа: до соревнования правит черновик, во время — очередь идущего.
 * `lateRun` — идёт не первая попытка: новые номера едут в её конце, порядок уже не меняют.
 */
@Composable
internal fun StartListPage(
    ui: UiState,
    vm: ConsoleViewModel,
    list: List<Int>,
    onChange: (List<Int>) -> Unit,
    group: String? = null,
    lateRun: Int? = null,
    onBack: () -> Unit,
    onDone: (() -> Unit)? = null,
) {
    var bibText by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf<Athlete?>(null) }
    var confirmReplace by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val pool = StartQueue.pool(ui.activeAthletes, group, list)
    val poolTitle = "«${group ?: listTitle(ui)}»"
    val taken = (ui.activeAthletes.map { it.bib } + list).toSet()
    fun append(people: List<Athlete>, replace: Boolean) {
        people.forEach(vm::saveIntoOpenRoster)
        val bibs = people.map { it.bib }
        onChange(if (replace && lateRun == null) bibs.distinct() else list + bibs.filter { it !in list }.distinct())
    }
    val import = rememberStartListImport(
        taken,
        addTitle = "Добавить в конец старт-листа",
        replaceTitle = if (lateRun == null) "Заменить старт-лист" else "Добавить в конец старт-листа",
        onAdd = { append(it, replace = false) },
        onReplace = { append(it, replace = true) },
    )
    val typed = bibText.toIntOrNull()?.takeIf { it in 1..998 && it !in list }
    val addBib = {
        typed?.let {
            onChange(list + it)
            bibText = ""
        }
        Unit
    }
    val edit: @Composable () -> Unit = { BarCapsuleButton(if (editing) "Готово" else "Изменить", { editing = !editing }) }
    FormScreen(bar = {
        if (onDone == null) {
            InlineBar("Старт-лист", onBack = onBack) { edit() }
        } else {
            IosBar("Старт-лист", leading = { DismissButton("Отмена", onBack) }, trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (editing) BarCircleButton("checkmark", { editing = false }, RaceColors.accent)
                    else BarCircleButton("pencil", { editing = true }, RaceColors.accent)
                    BarCapsuleButton("Готово", onDone)
                }
            })
        }
    }) {
        FormSection(
            "Добавить",
            lateRun?.let { "Идёт попытка $it: добавленные стартуют в конце этой попытки." }
                ?: "Номер без карточки тоже можно — имя добавите потом в «Спортсменах».",
        ) {
            row {
                Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = bibText,
                        onValueChange = { bibText = it.filter(Char::isDigit).take(3) },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = RaceFonts.text, color = RaceColors.text, fontSize = 17.sp, fontFeatureSettings = RaceType.TABULAR),
                        cursorBrush = SolidColor(RaceColors.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        keyboardActions = KeyboardActions(onDone = { addBib() }),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (bibText.isEmpty()) Text("Номер", color = RaceColors.text.copy(alpha = 0.3f), fontSize = 17.sp)
                            inner()
                        },
                    )
                    Text(
                        "Добавить номер",
                        color = if (typed != null) RaceColors.accent else RaceColors.text.copy(alpha = 0.3f),
                        fontSize = 17.sp,
                        modifier = Modifier.clickable(enabled = typed != null, onClick = addBib),
                    )
                }
            }
            button("Новый спортсмен…", "person.badge.plus") { adding = blank((1..998).firstOrNull { it !in taken } ?: 1) }
            importRows(vm, import)
        }
        if (pool.isNotEmpty()) FormSection("Из ${if (group == null) "списка" else "группы"} $poolTitle, ещё не в старт-листе") {
            pool.forEach { athlete ->
                row {
                    Row(Modifier.fillMaxWidth().clickable { onChange(list + athlete.bib) }.formRow(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(Cmd.pad(athlete.bib, 3), color = RaceColors.accent, fontSize = 17.sp, style = tabular)
                        Text(athlete.name, color = RaceColors.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        SymbolMark("plus.circle.fill", RaceColors.accent, 22.dp)
                    }
                }
            }
        }
        FormSection("Порядок старта · ${list.size}", "Порядок — перетаскиванием («Изменить»), убрать — смахнуть влево.") {
            if (list.isEmpty()) note(ScreenCopy.START_ORDER_EMPTY) else row { OrderRows(ui, list, editing, onChange) }
        }
        if (lateRun == null) {
            FormSection {
                button("По возрастанию номера", "arrow.up.arrow.down") { onChange(list.sorted()) }
                button("Жеребьёвка (случайный порядок)", "shuffle") { onChange(list.shuffled()) }
                button("${if (group == null) "Весь список" else "Вся группа"} $poolTitle", "list.number", enabled = StartQueue.fill(ui.activeAthletes, group).isNotEmpty()) { confirmReplace = true }
            }
        }
    }
    adding?.let { athlete ->
        AthleteEditor(
            athlete,
            onCancel = { adding = null },
            title = "Новый спортсмен",
            taken = ui.activeAthletes.map { it.bib }.toSet(),
            onSave = {
                vm.saveIntoOpenRoster(it)
                if (it.bib !in list) onChange(list + it.bib)
                adding = null
            },
        )
    }
    if (confirmReplace) {
        RaceAlert(
            onDismissRequest = { confirmReplace = false },
            title = { Text("Заменить старт-лист всем списком по номерам?", color = RaceColors.text) },
            confirmButton = {
                TextButton(onClick = {
                    onChange(StartQueue.fill(ui.activeAthletes, group))
                    confirmReplace = false
                }) { Text("Заменить", color = RaceColors.accent) }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
}

/** Строки порядка: в правке слева «минус», справа ручка для перетаскивания. */
@Composable
private fun OrderRows(ui: UiState, list: List<Int>, editing: Boolean, onChange: (List<Int>) -> Unit) {
    val rowHeight = 52.dp
    var dragged by remember { mutableStateOf<Int?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val now by rememberUpdatedState(list)
    val change by rememberUpdatedState(onChange)
    Column {
        list.forEachIndexed { index, bib ->
            key(bib) {
                val moving = dragged == bib
                Column(Modifier.zIndex(if (moving) 1f else 0f).graphicsLayer { translationY = if (moving) shift else 0f }.background(groupedCard)) {
                    if (index > 0) GroupDivider(34.dp)
                    val line: @Composable (Modifier) -> Unit = { modifier ->
                        Row(modifier.height(rowHeight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val name = nameOf(ui, bib)
                            Text("${index + 1}", color = RaceColors.secondary, fontSize = 12.sp, textAlign = TextAlign.End, style = tabular, modifier = Modifier.width(26.dp))
                            Text(Cmd.pad(bib, 3), color = RaceColors.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, style = tabular)
                            Text(name ?: "без карточки", color = if (name == null) RaceColors.secondary else RaceColors.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (editing) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(32.dp, rowHeight).clickable { onChange(list - bib) }, contentAlignment = Alignment.CenterStart) {
                                SymbolMark("minus.circle.fill", RaceColors.worst, 24.dp)
                            }
                            line(Modifier.weight(1f))
                            Box(
                                Modifier.size(44.dp, rowHeight).pointerInput(bib) {
                                    val step = rowHeight.toPx()
                                    detectVerticalDragGestures(
                                        onDragStart = { dragged = bib; shift = 0f },
                                        onDragEnd = { dragged = null; shift = 0f },
                                        onDragCancel = { dragged = null; shift = 0f },
                                    ) { event, delta ->
                                        event.consume()
                                        shift += delta
                                        val from = now.indexOf(bib)
                                        val to = (from + if (shift > step / 2) 1 else if (shift < -step / 2) -1 else 0).coerceIn(0, now.lastIndex)
                                        if (from >= 0 && to != from) {
                                            change(now.toMutableList().apply { add(to, removeAt(from)) })
                                            shift -= (to - from) * step
                                        }
                                    }
                                },
                                contentAlignment = Alignment.CenterEnd,
                            ) { SymbolMark("line.3.horizontal", RaceColors.secondary, 22.dp) }
                        }
                    } else {
                        SwipeRow(listOf(deleteAction { onChange(list - bib) }), surface = groupedCard) { line(Modifier.fillMaxWidth()) }
                    }
                }
            }
        }
    }
}

/** Старт-лист идущего соревнования: правка копии, «Готово» записывает. */
@Composable
private fun LiveStartListSheet(ui: UiState, vm: ConsoleViewModel, meet: Competition, onClose: () -> Unit) {
    var list by remember { mutableStateOf(meet.startList) }
    SheetPage(onDismiss = onClose, locked = list != meet.startList) {
        FormPage(true) {
            StartListPage(ui, vm, list, { list = it }, group = meet.group, lateRun = meet.run.takeIf { it > 1 }, onBack = onClose, onDone = {
                vm.saveStartList(list)
                onClose()
            })
        }
    }
}

// Карточка соревнования

@Composable
internal fun CompetitionCard(ui: UiState, vm: ConsoleViewModel) {
    val meet = vm.activeCompetition() ?: return
    val watching = ui.role == PhoneRole.WATCH
    var sheet by remember { mutableStateOf("") }
    var askNext by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Соревнование", RaceColors.accent)
        Text(meet.name, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        meet.group?.let { Text("Группа: $it", color = RaceColors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        val attempt = when {
            meet.attempts == 1 -> "Квалификация, одна попытка"
            meet.knockout == null -> "Попытка ${meet.run} из ${meet.attempts}"
            else -> "Квалификация, попытка ${meet.run} из ${meet.attempts}"
        }
        Text("$attempt · стартовали ${ui.competitionStartedCount} из ${ui.competitionField}", color = RaceColors.secondary, fontSize = 12.sp)
        if (ui.intervalLine.isNotEmpty() && ui.competitionWaiting.isNotEmpty()) {
            val tone = when (ui.intervalTone) {
                "urgent" -> RaceColors.worst
                "go" -> RaceColors.best
                else -> RaceColors.accent
            }
            Row(
                Modifier.fillMaxWidth().background(RaceColors.background.copy(alpha = 0.5f), RoundedCornerShape(10.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SymbolMark("timer", tone, 18.dp)
                Text(ui.intervalLine, color = tone, fontSize = 15.sp, fontWeight = FontWeight.Bold, style = tabular)
            }
        }
        NextBlock(ui, vm, watching)
        if (!watching) WideButton("Старт-лист · ${meet.startList.size}", "list.number") { sheet = "start-list" }
        meet.knockout?.let { WideButton("Сетка: ${it.title.lowercase()}", "trophy") { sheet = "bracket" } }
        if (meet.run < meet.attempts && !watching) WideButton("Попытка ${meet.run + 1}", "arrow.uturn.forward") { askNext = true }
        WideButton("Протокол соревнования", "list.bullet.rectangle") { sheet = "protocol" }
        if (!watching) HoldToConfirm("Закончить соревнование", mark = "flag.checkered") { vm.endCompetition() }
        Text(
            if (watching) "Роль «Я смотрю»: только просмотр. Начать попытку, отметить DNS, поправить протокол или закончить соревнование можно, сменив роль на вкладке «Тренировка»."
            else "Протокол (PDF) — в «Протоколе соревнования». Результаты останутся в «Статистике».",
            color = RaceColors.secondary,
            fontSize = 11.sp,
            lineHeight = 14.sp,
        )
    }
    when (sheet) {
        "start-list" -> LiveStartListSheet(ui, vm, meet) { sheet = "" }
        "bracket" -> BracketSheet(ui, vm) { sheet = "" }
        "protocol" -> CompetitionProtocolSheet(ui, vm, meet) { sheet = "" }
    }
    if (askNext) {
        val (title, action) = ScreenCopy.attemptAsk(meet.run + 1)
        RaceAlert(
            onDismissRequest = { askNext = false },
            title = { Text(title, color = RaceColors.text) },
            text = { Text(ui.nextAttemptBody, color = RaceColors.secondary) },
            confirmButton = { TextButton(onClick = { vm.nextAttempt(); askNext = false }) { Text("Начать", color = RaceColors.accent) } },
            dismissButton = { TextButton(onClick = { askNext = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
}

@Composable
private fun WideButton(title: String, symbol: String, onClick: () -> Unit) =
    SmallAction(title, RaceColors.cardHi, Modifier.fillMaxWidth(), symbol, weight = FontWeight.Normal, onClick = onClick)

@Composable
private fun NextBlock(ui: UiState, vm: ConsoleViewModel, watching: Boolean) {
    val waiting = ui.competitionWaiting
    val next = waiting.firstOrNull()
    if (next == null) {
        Text(
            if (ui.course.isEmpty()) "Все стартовали в этой попытке." else "Все стартовали, на трассе ещё ${ui.course.size}.",
            color = RaceColors.best,
            fontSize = 15.sp,
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Следующий по старт-листу", color = RaceColors.secondary, fontSize = 11.sp)
            Text(ClipCard.title(next, nameOf(ui, next)), color = RaceColors.text, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
        }
        if (!watching) {
            SmallAction("В блок", RaceColors.cardHi, weight = FontWeight.Normal, onClick = vm::armCompetitionBib)
            SmallAction("DNS", RaceColors.worst, weight = FontWeight.Normal, onClick = vm::markCompetitionDns)
        }
    }
    if (waiting.size > 1) {
        Text("Дальше: " + waiting.drop(1).take(6).joinToString(" · ") { Cmd.pad(it, 3) }, color = RaceColors.secondary, fontSize = 12.sp, style = tabular)
    }
}

// Протокол соревнования

private data class EditTarget(val bib: Int, val run: Int, val result: ProtocolEntry?)

@Composable
private fun CompetitionProtocolSheet(ui: UiState, vm: ConsoleViewModel, meet: Competition, onClose: () -> Unit) {
    val watching = ui.role == PhoneRole.WATCH
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    val rows = remember(ui) { vm.competitionStandings() }
    val ids = ui.results.filter { it.competitionId == meet.id }.map { it.id }.toSet()
    SheetPage(onClose) {
        FormPage(true) {
            FormScreen(bar = {
                IosBar(
                    "Протокол",
                    leading = {
                        Box(Modifier.alpha(if (ids.isEmpty()) 0.4f else 1f)) {
                            BarCircleButton("square.and.arrow.up", { if (ids.isNotEmpty()) vm.exportShare("pdf", "По группам", ids, bySum = !meet.ranksByBest) }, RaceColors.accent)
                        }
                    },
                    trailing = { BarCapsuleButton("Готово", onClose) },
                )
            }) {
                FormSection(
                    footer = if (watching) "Роль «Я смотрю»: протокол только для просмотра. Чтобы исправить попытку, смените роль на вкладке «Тренировка»."
                    else "Коснитесь попытки — исправить время, статус или номер. Пустую попытку можно вписать вручную (луч не сработал). Исправленное помечено карандашом и попадает в протокол с пометкой «изменено вручную».",
                ) {
                    row {
                        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(meet.name, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                listOfNotNull(
                                    meet.formatTitle,
                                    meet.group?.let { "группа $it" },
                                    if (meet.attempts == 1) "одна попытка" else "попытка ${meet.run} из ${meet.attempts}",
                                ).joinToString(" · "),
                                color = RaceColors.secondary,
                                fontSize = 12.sp,
                            )
                            Text("Места ${meet.rankingTitle}. Время до сотых (FIS), равный итог — одно место.", color = RaceColors.secondary, fontSize = 11.sp, lineHeight = 14.sp)
                        }
                    }
                }
                rows.groupBy { it.group }.forEach { (group, members) ->
                    FormSection(group.ifEmpty { "Без группы" }) {
                        members.forEach { line -> row { ProtocolLine(ui, meet, line) { if (!watching) editing = it } } }
                    }
                }
            }
        }
    }
    editing?.let { target -> ResultEditSheet(ui, vm, target.result, target.bib, target.run, meet.id) { editing = null } }
}

@Composable
private fun ProtocolLine(ui: UiState, meet: Competition, line: Standing, onEdit: (EditTarget) -> Unit) {
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(line.place?.toString() ?: "—", color = if (line.place == 1) RaceColors.best else RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, style = tabular, modifier = Modifier.width(30.dp))
            Text(ClipCard.title(line.bib, nameOf(ui, line.bib)), color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(line.total?.let(FisTime::format).orEmpty(), color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, style = tabular)
        }
        Row(Modifier.padding(start = 38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            line.runs.forEachIndexed { index, result ->
                val run = index + 1
                val open = result != null || run <= meet.run
                Row(
                    Modifier
                        .alpha(if (open) 1f else 0.5f)
                        .clip(CircleShape)
                        .background(RaceColors.background.copy(alpha = 0.6f))
                        .clickable(enabled = open) { onEdit(EditTarget(line.bib, run, result)) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("$run:", color = RaceColors.secondary, fontSize = 12.sp, style = tabular)
                    Text(
                        result?.let { it.seconds?.let(FisTime::format) ?: it.display } ?: "—",
                        color = if (result?.seconds != null) RaceColors.text else if (result == null) RaceColors.secondary else RaceColors.worst,
                        fontSize = 12.sp,
                        style = tabular,
                    )
                    if (result?.manual == true) SymbolMark("pencil", Color(0xFFDB34F2), 13.dp)
                }
            }
        }
    }
}

/** Правка результата или новая попытка соревнования — ResultEditSheet. */
@Composable
internal fun ResultEditSheet(ui: UiState, vm: ConsoleViewModel, result: ProtocolEntry?, newBib: Int, run: Int?, competitionId: String?, onClose: () -> Unit) {
    val statuses = listOf("DNF", "DNS", "DSQ")
    var bibText by remember { mutableStateOf(result?.bib?.toString().orEmpty()) }
    var status by remember { mutableStateOf(result?.display?.uppercase()?.takeIf { it in statuses } ?: "Время") }
    var timeText by remember { mutableStateOf(result?.seconds?.let(TimeFormat::format).orEmpty()) }
    val bib = bibText.toIntOrNull()?.takeIf { it in 1..998 }
    val seconds = TimeFormat.seconds(timeText.trim())
    val clash = result != null && bib != null && competitionId != null && run != null &&
        ui.results.any { it.id != result.id && it.competitionId == competitionId && it.run == run && it.bib == bib }
    val valid = (status != "Время" || seconds != null) && (result == null || bibText.isEmpty() || bib != null) && !clash
    val text = if (status == "Время") timeText else status
    FormSheet(
        if (result == null) "Результат вручную" else "Изменить результат",
        onClose,
        action = "Сохранить",
        enabled = valid,
        onAction = {
            val saved = if (result != null) vm.editResult(result.id, bibText, text) else vm.addCompetitionResult(newBib, run ?: 1, text)
            if (saved) onClose()
        },
    ) {
        if (result != null) {
            FormSection("Было") {
                note("${ClipCard.title(result.bib, result.bib?.let { nameOf(ui, it) })} · ${result.seconds?.let(TimeFormat::format) ?: result.display}")
                if (result.note.isNotBlank()) note(result.note)
                if (result.dsqFrom != null) note("До DSQ: ${result.dsqFrom}")
                result.backup?.let { backup ->
                    val off = result.seconds != null && kotlin.math.abs(backup - result.seconds) > 0.05
                    note(
                        "Резервное время (часы телефона): ${TimeFormat.format(backup)}" + if (off) " — расходится с датчиком, проверьте номер и время" else "",
                        if (off) RaceColors.wait else null,
                        if (off) "exclamationmark.triangle.fill" else "clock",
                    )
                }
            }
            FormSection("Номер спортсмена") {
                field("Номер", bibText, type = KeyboardType.Number, size = 20) { bibText = it.filter(Char::isDigit).take(3) }
                if (bib != null) note(nameOf(ui, bib) ?: "без карточки")
                if (clash) note("У этого номера уже есть результат в этой попытке. Сначала исправьте тот результат — иначе попытка задвоится.", RaceColors.worst, "exclamationmark.triangle.fill")
            }
        } else {
            FormSection {
                row {
                    Text(
                        ClipCard.title(newBib, nameOf(ui, newBib)) + run?.let { " · попытка $it" }.orEmpty(),
                        color = RaceColors.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.formRow().wrapContentHeight(),
                    )
                }
            }
        }
        FormSection("Время или статус", "Изменение попадёт в протокол с пометкой «изменено вручную»; исходные номер и время сохраняются у результата.") {
            segmented(listOf("Время") + statuses, status) { status = it }
            if (status == "Время") {
                field("Время: 31.47 или 1:02.31", timeText, type = KeyboardType.Decimal, size = 20) { timeText = it }
                if (timeText.isNotBlank() && seconds == null) note("Не похоже на время", RaceColors.worst)
            }
        }
        if (result?.competitionId != null) {
            FormSection(footer = "Результат выйдет из протокола соревнования (в журнале останется с пометкой), спортсмен снова встанет в очередь этой попытки, и его новый результат займёт её место.") {
                button("Перезаезд — не засчитывать эту попытку", "arrow.counterclockwise", color = RaceColors.worst) {
                    vm.markRerun(result.id)
                    onClose()
                }
            }
        }
    }
}
