package ru.fotofinish.splittime.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ScreenCopy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** «Тренировка и соревнование» и окно новой гонки — TodayView, TrainingSettingsView и setupSheet с iPhone. */

private const val KIND_TRAINING = "Тренировка"
private const val KIND_COMPETITION = "Соревнование"

/** Лист на фоне экрана: карточки строк «приподняты», как Form в листах iPhone. */
@Composable
private fun SessionSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    SheetPage(onDismiss) { CompositionLocalProvider(LocalElevated provides true, content = content) }
}

/** Страницы, которые на iPhone открываются внутри того же листа. Возвращает false, если адрес не свой. */
@Composable
private fun SessionRoute(route: String, ui: UiState, vm: ConsoleViewModel, draft: CompetitionDraft, onBack: () -> Unit, onOpen: (String) -> Unit) {
    when (route) {
        "roster" -> RosterListsPage(ui, vm, onBack, title = "Спортсмены", onOpen = onOpen)
        RosterRoute.TODAY -> TodayRosterPage(ui, vm, onBack)
        START_LIST -> {
            // Новичок, вписанный прямо в редакторе, порядок старта не сбрасывает.
            SideEffect { draft.loadedFor = rosterKey(ui) }
            StartListPage(ui, vm, draft.startList, { draft.startList = it }, group = draft.group.ifEmpty { null }, onBack = onBack)
        }
        else -> RosterEditPage(ui, vm, route, onBack)
    }
}

private fun inSheet(route: String) =
    route == "roster" || route == RosterRoute.TODAY || route == RosterRoute.MASTER || route == START_LIST || route.startsWith(RosterRoute.SAVED)

private const val START_LIST = "start-list"

@Composable
internal fun TodayPage(
    ui: UiState,
    vm: ConsoleViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onTraining: () -> Unit,
    onEnded: () -> Unit,
) {
    val draft = remember { CompetitionDraft(vm) }
    var kind by remember { mutableStateOf(vm.pref("today.kind", KIND_TRAINING)) }
    var stack by remember { mutableStateOf(listOf<String>()) }
    var conditions by remember { mutableStateOf(false) }
    val open = { route: String -> if (inSheet(route)) stack = stack + route else onOpen(route) }
    val active = ui.competitionLine.isNotEmpty()
    if (conditions) ConditionsPage(vm, onBack = { conditions = false })
    SessionSheet(onBack) {
        stack.lastOrNull()?.let { route ->
            BackHandler { stack = stack.dropLast(1) }
            SessionRoute(route, ui, vm, draft, onBack = { stack = stack.dropLast(1) }, onOpen = open)
            return@SessionSheet
        }
        Column(Modifier.fillMaxSize()) {
            InlineBar("Тренировка и соревнование", onBack = onBack, backLabel = "Закрыть") { StatusBadge(ui) }
            Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).alpha(if (active) 0.5f else 1f)) {
                Segmented(listOf(KIND_TRAINING, KIND_COMPETITION), if (active) KIND_COMPETITION else kind) {
                    if (!active) {
                        kind = it
                        vm.setPref("today.kind", it)
                    }
                }
            }
            if (active) {
                Text(
                    "Идёт соревнование — тренировку можно начать, когда оно закончится.",
                    color = RaceColors.secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                )
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CompetitionCard(ui, vm)
                    RosterChip(ui) { open("roster") }
                    SmallAction("Видео трассы", RaceColors.cardHi, Modifier.fillMaxWidth(), "video.fill", weight = FontWeight.Normal) { onOpen("video") }
                    SmallAction("Общая сессия для тренеров", RaceColors.cardHi, Modifier.fillMaxWidth(), "person.2.wave.2.fill", weight = FontWeight.Normal) { onOpen("coaches") }
                }
            } else if (kind == KIND_COMPETITION) {
                CompetitionSetup(ui, vm, draft, open, onStarted = onEnded)
            } else {
                FormColumn { TrainingSettings(ui, vm, open, { conditions = true }, onTraining, onEnded) }
            }
        }
    }
}

@Composable
internal fun ColumnScope.FormColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        content = content,
    )
}

@Composable
private fun TrainingSettings(
    ui: UiState,
    vm: ConsoleViewModel,
    onOpen: (String) -> Unit,
    onConditions: () -> Unit,
    onTraining: () -> Unit,
    onEnded: () -> Unit,
) {
    val watching = ui.role == PhoneRole.WATCH
    FormSection {
        row {
            Column(Modifier.padding(vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(trainingStatus(ui), color = RaceColors.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                if (ui.trainingStarted != null) {
                    val count = remember(ui) { vm.trainingCount() }
                    Text("$count ${ScreenCopy.resultsWord(count)}", color = RaceColors.secondary, fontSize = 15.sp)
                }
            }
        }
        when {
            ui.trainingOpen && watching -> note("Роль «Я смотрю»: закончить можно с телефона на старте.", symbol = "eye")
            ui.trainingOpen -> row {
                Box(Modifier.padding(vertical = 6.dp)) {
                    HoldToConfirm("Закончить тренировку") {
                        vm.endTraining()
                        onEnded()
                    }
                }
            }
            else -> row {
                Box(Modifier.padding(vertical = 6.dp)) {
                    SmallAction("Начать тренировку", RaceColors.accent, Modifier.fillMaxWidth(), "play.circle.fill", minHeight = 50.dp, onClick = onTraining)
                }
            }
        }
    }
    FormSection("Подготовка") {
        prepareRow("Спортсмены", rosterValue(ui), "person.3.fill") { onOpen("roster") }
        prepareRow("Режим", ui.variant.title, ui.variant.storage) { onOpen("modes") }
        prepareRow("Условия", conditionsValue(vm.conditions()), "cloud.sun.fill", enabled = !watching, onClick = onConditions)
    }
    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Инструменты", color = RaceColors.secondary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
        val tiles = buildList<@Composable (Modifier) -> Unit> {
            add { TodayTile("Голос", if (ui.voiceOn) "включён" else "выключен", if (ui.voiceOn) "speaker.wave.2.fill" else "speaker.slash.fill", it, ui.voiceOn) { vm.setVoice(!ui.voiceOn) } }
            if (ui.pultSeen) add { TodayTile("Пульт", if (ui.pultOnline) "на связи" else "нет связи", "keyboard", it, ui.pultOnline) { onOpen("pult") } }
            add { TodayTile("Видео", "трассы", "video.fill", it) { onOpen("video") } }
            add { TodayTile("Родителям", "результаты", "qrcode", it) { onOpen("parents") } }
            add { TodayTile("Тренерам", "общая сессия", "person.2.wave.2.fill", it) { onOpen("coaches") } }
        }
        tiles.chunked(3).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { tile -> tile(Modifier.weight(1f)) }
                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun trainingStatus(ui: UiState): String {
    val start = ui.trainingStarted ?: return "Тренировка не начата"
    val format = SimpleDateFormat("d MMMM, HH:mm", Locale("ru"))
    return ui.trainingEnded?.let { "Закончена · " + format.format(Date(it)) } ?: ("Идёт с " + format.format(Date(start)))
}

private fun rosterValue(ui: UiState): String {
    if (ui.rosterSource == "today") return "${ui.todayBibs.size} из ${ui.athletes.size}"
    return ui.savedLists.all.firstOrNull { it.id == ui.savedLists.selected }?.let { "${it.title} · ${it.athletes.size}" } ?: "не выбран"
}

/** Трасса, температура, погода — первые два заполненных. */
internal fun conditionsValue(values: List<String>): String =
    listOf(values.getOrNull(0), values.getOrNull(2), values.getOrNull(1))
        .mapNotNull { it?.trim()?.ifEmpty { null } }
        .take(2)
        .joinToString(", ")
        .ifEmpty { "добавить" }

/** Строка «значок · название ……… значение ›». */
private fun FormRows.prepareRow(title: String, value: String, symbol: String, enabled: Boolean = true, onClick: () -> Unit) = row(38.dp) {
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f).clickable(enabled = enabled, onClick = onClick).heightIn(min = 58.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(38.dp)) { SymbolMark(symbol, RaceColors.accent, 24.dp) }
        Text(title, color = RaceColors.text, fontSize = 17.sp)
        Text(
            value,
            color = RaceColors.secondary,
            fontSize = 17.sp,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Chevron()
    }
}

/** Плитка инструмента: крупная, удобная в перчатках. `on` — у переключателей. */
@Composable
private fun TodayTile(title: String, value: String, symbol: String, modifier: Modifier, on: Boolean? = null, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 92.dp).clip(RoundedCornerShape(14.dp)).background(RaceColors.card).clickable(onClick = onClick).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SymbolMark(symbol, if (on == false) RaceColors.secondary else RaceColors.accent, 24.dp)
        Text(title, color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        Text(value, color = if (on == true) RaceColors.best else RaceColors.secondary, fontSize = 12.sp, maxLines = 1, softWrap = false)
    }
}

/** «Спортсмены: На сегодня · 12 ›». */
@Composable
private fun RosterChip(ui: UiState, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RaceColors.card).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SymbolMark("person.2.fill", RaceColors.accent, 18.dp)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = RaceColors.secondary)) { append("Спортсмены: ") }
                withStyle(SpanStyle(color = RaceColors.text, fontWeight = FontWeight.Bold)) { append(ui.rosterTitle) }
            },
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        SymbolMark("chevron.right", RaceColors.accent, 14.dp)
    }
}

// Новая гонка или тренировка

@Composable
internal fun NewSessionPage(
    ui: UiState,
    vm: ConsoleViewModel,
    onCancel: () -> Unit,
    onModes: () -> Unit,
    onStarted: () -> Unit,
) {
    val draft = remember { CompetitionDraft(vm) }
    var kind by remember { mutableStateOf(KIND_TRAINING) }
    var confirmDelete by remember { mutableStateOf(false) }
    var stack by remember { mutableStateOf(listOf<String>()) }
    val open = { route: String -> stack = stack + route }
    fun start(deletePrevious: Boolean) {
        // Отмеченные галочками — рабочий список этой тренировки.
        if (ui.todayBibs.isNotEmpty() && ui.rosterSource != "today") vm.useRosterToday()
        if (deletePrevious) vm.clearProtocol()
        vm.beginTraining()
        onStarted()
    }
    SessionSheet(onCancel) {
        stack.lastOrNull()?.let { route ->
            BackHandler { stack = stack.dropLast(1) }
            SessionRoute(route, ui, vm, draft, onBack = { stack = stack.dropLast(1) }, onOpen = open)
            return@SessionSheet
        }
        Column(Modifier.fillMaxSize()) {
            IosBar("Новая гонка или тренировка", leading = { DismissButton("Отмена", onCancel) })
            Box(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 12.dp)) {
                Segmented(listOf(KIND_TRAINING, KIND_COMPETITION), kind) { kind = it }
            }
            if (kind == KIND_COMPETITION) {
                CompetitionSetup(ui, vm, draft, open, onStarted)
                return@Column
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RolePicker(ui, vm)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(RaceColors.card).clickable { vm.setGloves(!ui.gloves) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Режим «В перчатках»", color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Крупные кнопки; на экране только номер, СТАРТ, «На трассе» и последнее время. Остальное — под кнопкой «Ещё».",
                            color = RaceColors.secondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    }
                    IosSwitch(checked = ui.gloves, onCheckedChange = { vm.setGloves(it) })
                }
                SetupRow("Режим", ui.variant.title, ui.variant.storage, onModes)
                SetupRow("Список на тренировку", "${ui.todayBibs.size} из ${ui.todayChecklist.size}", "checklist") { open(RosterRoute.TODAY) }
                Text(
                    when {
                        ui.role == PhoneRole.WATCH ->
                            "Вы только смотрите: табло начнётся заново, на датчик ничего не отправится. Закончить тренировку и менять записи в этой роли нельзя."
                        ui.pultBlocked ->
                            "Табло и номера стартующих начнутся заново; датчик не сбрасывается — стартами управляет пульт. Прошлые результаты останутся в «Статистике»."
                        else ->
                            "Табло и номера стартующих начнутся заново, на датчик уйдёт сброс. Прошлые результаты останутся в «Статистике»."
                    },
                    color = RaceColors.secondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(RaceColors.accent).clickable { start(false) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    SymbolMark("play.fill", Color.White, 22.dp)
                    Text("Начать тренировку", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
                if (ui.results.any { it.bib != Cmd.TRIAL_BIB } && ui.role != PhoneRole.WATCH) {
                    Text(
                        "Начать и удалить все прошлые результаты…",
                        color = RaceColors.worst,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().clickable { confirmDelete = true }.padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
    if (confirmDelete) {
        RaceAlert(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить все прошлые результаты?", color = RaceColors.text) },
            text = { Text(ScreenCopy.deletePast(ui.results.size), color = RaceColors.secondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    start(true)
                }) { Text("Удалить и начать", color = RaceColors.worst, textAlign = TextAlign.Center) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
}

@Composable
private fun SetupRow(title: String, value: String, symbol: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RaceColors.card).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { SymbolMark(symbol, RaceColors.accent, 22.dp) }
        Text(title, color = RaceColors.text, fontSize = 17.sp)
        Text(
            value,
            color = RaceColors.secondary,
            fontSize = 17.sp,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        SymbolMark("chevron.right", RaceColors.secondary, 14.dp)
    }
}
