package ru.fotofinish.splittime.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.AthleteBenchmark
import ru.fotofinish.splittime.protocol.AthleteForm
import ru.fotofinish.splittime.protocol.AthleteGoals
import ru.fotofinish.splittime.protocol.AthleteSearch
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.ScreenCopy
import ru.fotofinish.splittime.protocol.Season
import ru.fotofinish.splittime.protocol.StartListBook
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TodayCaption
import ru.fotofinish.splittime.protocol.TodayRoster

/** Вкладка «Спортсмены», карточка, «На сегодня» и списки — AthletesTab, AthleteCardView, TodayRosterView и RosterEditView с iPhone. */

/** Адреса страниц списков: «roster-today», «master» и «saved:…». */
internal object RosterRoute {
    const val TODAY = "roster-today"
    const val MASTER = "master"
    const val LISTS = "lists"
    const val SAVED = "saved:"
}

/** Экран-форма: шапка и секции, прокрутка под шапкой. */
@Composable
private fun FormScreen(bar: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        bar()
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = content,
        )
    }
}

/** Лист-форма: «Отмена» слева, действие справа. */
@Composable
private fun FormSheet(
    title: String,
    onCancel: () -> Unit,
    action: String? = null,
    enabled: Boolean = true,
    locked: Boolean = false,
    onAction: () -> Unit = {},
    bottom: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    SheetPage(onDismiss = onCancel, locked = locked) {
        FormPage(true) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    FormScreen(
                        bar = {
                            IosBar(
                                title,
                                leading = { DismissButton("Отмена", onCancel) },
                                trailing = action?.let {
                                    {
                                        Box(Modifier.alpha(if (enabled) 1f else 0.4f)) {
                                            BarCapsuleButton(it, { if (enabled) onAction() }, prominent = true)
                                        }
                                    }
                                },
                            )
                        },
                        content = content,
                    )
                }
                bottom?.invoke()
            }
        }
    }
}

/** `.searchable`: капсула с лупой и крестиком. */
@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit, placeholder: String = "Фамилия или номер") {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(44.dp).background(groupedCard, CircleShape).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SymbolMark("magnifyingglass", RaceColors.text, 18.dp)
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontFamily = RaceFonts.text, color = RaceColors.text, fontSize = 17.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(RaceColors.accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(placeholder, color = RaceColors.secondary, fontSize = 17.sp, maxLines = 1)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            Box(Modifier.size(32.dp).clickable { onChange("") }, contentAlignment = Alignment.Center) {
                SymbolMark("xmark.circle.fill", RaceColors.secondary, 18.dp)
            }
        }
    }
}

private val avatarColors = listOf(
    Color(0xFF0091FF), Color(0xFF00D2E0), Color(0xFF6D7CFF), Color(0xFFDB34F2),
    Color(0xFFFF375F), Color(0xFFB78A66), Color(0xFF3CD3FE), Color(0xFF00DAC3),
)

/** Кружок с инициалами; цвет — по номеру. */
@Composable
internal fun AthleteAvatar(athlete: Athlete, size: Dp = 44.dp) {
    val initials = (athlete.lastName.take(1) + athlete.firstName.take(1)).uppercase().ifEmpty { athlete.bib.toString() }
    Box(Modifier.size(size).background(avatarColors[athlete.bib % avatarColors.size], CircleShape), contentAlignment = Alignment.Center) {
        Text(initials, color = Color.White, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

// Вкладка

@Composable
internal fun AthletesTab(ui: UiState, vm: ConsoleViewModel, pending: String?, onPendingConsumed: () -> Unit, onGuides: () -> Unit) {
    var stack by remember { mutableStateOf(listOf<String>()) }
    var card by remember { mutableStateOf<Int?>(null) }
    val back = { stack = stack.dropLast(1) }
    LaunchedEffect(pending) {
        if (pending != null) {
            stack = listOf(pending)
            card = null
            onPendingConsumed()
        }
    }
    BackHandler(enabled = card != null || stack.isNotEmpty()) { if (card != null) card = null else back() }
    val page = stack.lastOrNull()
    val open = card
    when {
        open != null -> AthleteCardPage(ui, vm, open) { card = null }
        page == RosterRoute.TODAY -> TodayRosterPage(ui, vm, back)
        page == RosterRoute.LISTS -> RosterListsPage(ui, vm, back) { stack = stack + it }
        page != null -> RosterEditPage(ui, vm, page, back)
        else -> AthletesList(ui, vm, onGuides, onOpen = { stack = stack + it }) { card = it }
    }
}

@Composable
private fun AthletesList(ui: UiState, vm: ConsoleViewModel, onGuides: () -> Unit, onOpen: (String) -> Unit, onCard: (Int) -> Unit) {
    var query by remember { mutableStateOf("") }
    val season = remember(ui) { SeasonData(ui, vm) }
    val shown = ui.activeAthletes.filter { AthleteSearch.matches(it.name, it.bib, query) }.sortedBy { it.bib }
    val marks = remember(ui, query) { TodayCaption.marks(shown.map { it.bib }, ui.results, System.currentTimeMillis(), vm.sessionBounds()) }
    FormScreen(bar = { InlineBar("Спортсмены", onGuides = onGuides) }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SearchField(query, { query = it })
            FormSection {
                if (ui.rosterSource == "today") link("Кто сегодня участвует · новый спортсмен", "checklist") { onOpen(RosterRoute.TODAY) }
                link("Списки спортсменов и данные", "person.3") { onOpen(RosterRoute.LISTS) }
            }
        }
        FormSection(
            ui.rosterTitle,
            "График — отставание от ориентира в тех же тренировках, %: ниже — ближе. Ориентира выбирает тренер в карточке (ровесник или чуть старше); без выбора — ровесник с наибольшим числом общих тренировок. Время разных тренировок не сравнивается.",
        ) {
            if (shown.isEmpty()) {
                row {
                    Text(
                        if (query.isBlank()) "В списке на сегодня пока никого. «Кто сегодня участвует» — выше." else "Никого не нашлось.",
                        color = RaceColors.secondary,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
            shown.forEach { athlete ->
                row {
                    val mark = marks[athlete.bib]
                    val gaps = season.of(athlete.bib).gaps
                    Row(
                        Modifier.fillMaxWidth().clickable { onCard(athlete.bib) }.padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AthleteAvatar(athlete)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${Cmd.pad(athlete.bib, 3)} ${athlete.name}", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                TodayCaption.line(athlete.birthYear, mark?.best, mark?.place, vm.goalSeconds(athlete.bib)),
                                color = RaceColors.secondary,
                                fontSize = 12.sp,
                            )
                        }
                        if (gaps.size >= 2) GapSparkline(gaps.takeLast(8).map { it.second }, Modifier.width(64.dp).height(26.dp))
                        Chevron()
                    }
                }
            }
        }
    }
}

/** Дни сезона считаются один раз на весь список, а не на каждой строке. */
private class SeasonData(ui: UiState, vm: ConsoleViewModel) {
    private val real = Season.perDay(ui.results, vm.sessionBounds())
    private val demo = Season.perDay(ui.results, vm.sessionBounds(), demo = true)
    private val years = (ui.athletes + ui.activeAthletes).filter { it.birthYear > 0 }.associate { it.bib to it.birthYear }
    private val refs = vm.benchmarkRefs()

    fun of(bib: Int) = Season.compute(bib, Season.days(bib, real, demo).first, years, refs[bib])
    fun isDemo(bib: Int) = Season.days(bib, real, demo).second
}

// Карточка

@Composable
internal fun AthleteCardPage(ui: UiState, vm: ConsoleViewModel, bib: Int, onBack: () -> Unit) {
    val athlete = (ui.activeAthletes + ui.todayChecklist + ui.athletes).firstOrNull { it.bib == bib } ?: Athlete(bib, "", "", 0, Gender.MALE)
    val mark = TodayCaption.marks(listOf(bib), ui.results, System.currentTimeMillis(), vm.sessionBounds())[bib]
    val attempts = mark?.attempts.orEmpty()
    // Цель и ориентир лежат вне состояния экрана: после правки карточка пересчитывается.
    var revision by remember { mutableIntStateOf(0) }
    var editGoal by remember { mutableStateOf(false) }
    val season = remember(ui, revision) { SeasonData(ui, vm) }
    val goal = remember(ui, revision) { vm.goalSeconds(bib) }
    val series = season.of(bib)
    val refName = series.ref?.let { ref -> (ui.activeAthletes + ui.athletes).firstOrNull { it.bib == ref }?.name?.ifBlank { null } ?: "№ $ref" }
    if (editGoal) {
        GoalSheet(ui, vm, athlete) {
            editGoal = false
            revision += 1
        }
    }
    FormScreen(bar = { InlineBar(athlete.name.ifEmpty { "№ $bib" }, onBack = onBack) }) {
        FormSection {
            row {
                Row(Modifier.fillMaxWidth().padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    AthleteAvatar(athlete, 56.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${Cmd.pad(bib, 3)} ${athlete.name}", color = RaceColors.text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
                        Text(
                            listOfNotNull(athlete.birthYear.takeIf { it > 0 }?.toString(), athlete.gender.mark, athlete.club.ifBlank { null }).joinToString(" · "),
                            color = RaceColors.secondary,
                            fontSize = 15.sp,
                        )
                    }
                }
            }
        }
        FormSection("Сегодня") {
            if (attempts.isEmpty()) row { Text("Сегодня ещё не ехал", color = RaceColors.secondary, fontSize = 17.sp, modifier = Modifier.padding(vertical = 15.dp)) }
            attempts.forEachIndexed { index, run ->
                row {
                    Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Попытка ${index + 1}", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        DigitText(
                            run.seconds?.let { TimeFormat.format(it) } ?: run.display,
                            18.sp,
                            if (run.seconds != null && run.seconds == mark?.best) RaceColors.best else RaceColors.text,
                        )
                    }
                }
            }
            mark?.place?.let { place -> row { LabeledRow("Место сегодня", "$place", RaceColors.text) } }
            row { LabeledRow("Цель на тренировку", goal?.let { TimeFormat.format(it) } ?: "не задана", RaceColors.accent) { editGoal = true } }
        }
        FormSection("Прогресс по сезону") {
            row { LabeledRow("Сравнивать с", refName ?: "выбрать", RaceColors.accent) { editGoal = true } }
            if (series.gaps.size >= 2) {
                row { GapSparkline(series.gaps.takeLast(12).map { it.second }, Modifier.fillMaxWidth().padding(vertical = 17.dp).height(70.dp)) }
            }
            val last = series.gaps.lastOrNull()
            note(
                when {
                    last != null && refName != null -> Season.summary(refName, series.gaps.size, last.second, season.isDemo(bib))
                    refName == null -> ScreenCopy.SEASON_PICK
                    else -> ScreenCopy.SEASON_NONE
                },
            )
        }
    }
}

/** LabeledContent: подпись слева, значение серым справа. */
@Composable
private fun LabeledRow(title: String, value: String, color: Color, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).formRow(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = color, fontSize = 17.sp)
        Text(value, color = RaceColors.secondary, fontSize = 17.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(start = 12.dp))
    }
}

/** Окно «Цель и ориентир». Ориентир сохраняется сразу, цель — по «Сохранить». */
@Composable
private fun GoalSheet(ui: UiState, vm: ConsoleViewModel, athlete: Athlete, onClose: () -> Unit) {
    val saved = remember { vm.goalSeconds(athlete.bib)?.let { TimeFormat.format(it) }.orEmpty() }
    var text by remember { mutableStateOf(saved) }
    var ref by remember { mutableIntStateOf(vm.benchmarkRefs()[athlete.bib] ?: 0) }
    val unclear = text.isNotBlank() && (AthleteGoals.parse(text) ?: 0.0) <= 0.0
    val others = remember(ui.athletes) { AthleteBenchmark.sortedOthers(athlete.birthYear, ui.athletes.ifEmpty { ui.activeAthletes }, athlete.bib) }
    FormSheet(
        "Цель и ориентир",
        onCancel = onClose,
        action = "Сохранить",
        enabled = !unclear,
        locked = text.trim() != saved,
        onAction = {
            vm.setGoalFor(athlete.bib, text)
            onClose()
        },
    ) {
        FormSection(
            "№ ${athlete.bib} ${athlete.name}",
            if (unclear) "Не разобрал время. Например 1:01.50"
            else "Цель — на эту тренировку: с новой тренировкой сбросится сама; заданная до начала тренировки перейдёт в неё. На финише рядом со временем: «цель выполнена» или сколько не хватило, и разница с лучшей попыткой этой тренировки. Пусто — без цели.",
            footerColor = if (unclear) RaceColors.wait else null,
        ) {
            field("Например 1:01.50", text, size = 28, digits = true) { text = it }
        }
        if (others.isNotEmpty()) {
            FormSection(
                "Ориентир по сезону",
                "Ориентир сохраняется сразу, как только выбран. Прогресс считается не по секундам (трассы разные), а по отставанию от ориентира в тех же тренировках, в процентах. Выберите ровесника или чуть старше — сравнивать 2014 год с 2011-м нечестно. Родители на своей странице могут выбрать другого.",
            ) {
                picker(
                    "Сравнивать с",
                    listOf("Ровесник (выберет приложение)") + others.map { "${Cmd.pad(it.bib, 3)} ${it.name} · ${it.birthYear}" },
                    others.indexOfFirst { it.bib == ref } + 1,
                ) { index ->
                    ref = if (index == 0) 0 else others[index - 1].bib
                    vm.setBenchmarkFor(athlete.bib, ref)
                }
            }
        }
    }
}

// Форма спортсмена

private val ranks = listOf("", "МСМК", "МС", "КМС", "I", "II", "III", "I юн.", "II юн.", "III юн.")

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
    var year by remember { mutableStateOf(if (athlete.birthYear > 0) athlete.birthYear.toString() else "") }
    var gender by remember { mutableStateOf(athlete.gender) }
    var rank by remember { mutableStateOf(athlete.rank) }
    var club by remember { mutableStateOf(athlete.club) }
    val options = if (rank in ranks) ranks else ranks + rank
    val problem = AthleteForm.problem(bib, last, first, year, taken)
    FormSheet(
        title,
        onCancel,
        action = "Сохранить",
        enabled = problem == null,
        onAction = {
            onSave(athlete.copy(bib = bib.toInt(), lastName = last, firstName = first, birthYear = year.toInt(), gender = gender, rank = rank, club = club).trimmed())
        },
    ) {
        FormSection("Обязательно", problem, footerColor = RaceColors.wait) {
            field("Номер", bib, type = KeyboardType.Number) { bib = it.filter(Char::isDigit).take(3) }
            field("Фамилия", last, words = true) { last = it }
            field("Имя", first, words = true) { first = it }
            field("Год рождения", year, type = KeyboardType.Number) { year = it.filter(Char::isDigit).take(4) }
            segmented(Gender.entries.map { it.title }, gender.title) { pick -> gender = Gender.entries.first { it.title == pick } }
        }
        FormSection("Необязательно") {
            picker("Разряд", options.map { it.ifEmpty { "нет" } }, options.indexOf(rank)) { rank = options[it] }
            field("Клуб, спортшкола", club, words = true) { club = it }
        }
    }
}

/** Открытая форма: кого правим и под каким номером он был (пусто — новый). */
private data class EditAsk(val athlete: Athlete, val previous: Int?)

private fun blank(bib: Int) = Athlete(bib, "", "", 0, Gender.MALE)

// На сегодня

@Composable
internal fun TodayRosterPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf<EditAsk?>(null) }
    val everyone = ui.todayChecklist
    val taken = everyone.map { it.bib }.toSet()
    val import = rememberStartListImport(
        taken,
        addTitle = "Добавить и отметить на сегодня",
        replaceTitle = "На сегодня — только они",
        onAdd = { vm.importOntoToday(it) },
        onReplace = {
            vm.markEveryoneToday(false)
            vm.importOntoToday(it)
        },
    )
    ask?.let { (athlete, previous) ->
        AthleteEditor(
            athlete,
            onCancel = { ask = null },
            title = if (previous == null) "Новый спортсмен" else "Спортсмен",
            taken = taken - setOfNotNull(previous),
            onSave = {
                // Правка карточки неотмеченного — только в общем списке, галочку не ставим.
                if (previous == null || previous in ui.todayBibs) vm.saveAthlete(it, previous) else vm.saveMaster(it, previous)
                ask = null
            },
        )
    }
    val rows = everyone.filter { AthleteSearch.matches(it.name, it.bib, query) }
    FormScreen(bar = { InlineBar("На сегодня", onBack = onBack) }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SearchField(query, { query = it })
            FormSection(
                footer = "Отмечено на сегодня: ${ui.todayBibs.size} из ${everyone.size}. Новый спортсмен и список из файла попадают и в общий список, и на сегодня.",
            ) {
                button("Новый спортсмен", "person.badge.plus") { ask = EditAsk(blank((1..998).firstOrNull { it !in taken } ?: 1), null) }
                importRows(vm, import)
                row {
                    Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        LinkText("Отметить всех", RaceColors.accent, ui.athletes.isNotEmpty()) { vm.markEveryoneToday(true) }
                        LinkText("Снять все", RaceColors.worst, ui.todayBibs.isNotEmpty()) { vm.markEveryoneToday(false) }
                    }
                }
            }
        }
        FormSection {
            if (rows.isEmpty()) note(if (everyone.isEmpty()) ScreenCopy.ROSTER_EMPTY else ScreenCopy.ROSTER_SEARCH_EMPTY)
            rows.forEach { athlete ->
                val on = athlete.bib in ui.todayBibs
                row(34.dp) {
                    androidx.compose.runtime.key(athlete.bib) {
                        SwipeRow("Карточка", onSwipe = { ask = EditAsk(athlete, athlete.bib) }, tint = Color(0xFF0091FF), surface = groupedCard) {
                            Row(Modifier.fillMaxWidth().clickable { vm.setToday(athlete.bib, !on) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(34.dp)) {
                                    SymbolMark(if (on) "checkmark.circle.fill" else "circle", if (on) RaceColors.best else RaceColors.secondary, 22.dp)
                                }
                                AthleteLine(athlete)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** «001», имя и подробности — строка любого списка. */
@Composable
private fun AthleteLine(athlete: Athlete, details: String = athlete.details) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(Cmd.pad(athlete.bib, 3), color = RaceColors.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = RaceType.TABULAR))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(athlete.name.ifEmpty { "Без имени" }, color = RaceColors.text, fontSize = 17.sp)
            Text(details, color = RaceColors.secondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun LinkText(text: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    Text(text, color = color, fontSize = 17.sp, modifier = Modifier.alpha(if (enabled) 1f else 0.4f).clickable(enabled = enabled, onClick = onClick).padding(vertical = 4.dp))
}

// Списки

@Composable
internal fun RosterListsPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    FormScreen(bar = { InlineBar("Список спортсменов", onBack = onBack) }) { RosterSection(ui, vm, onOpen) }
}

/** Раздел «Спортсмены»: общий для «Списков спортсменов» и настроек гонки, как RosterSettingsSection. */
@Composable
internal fun RosterSection(ui: UiState, vm: ConsoleViewModel, onOpen: (String) -> Unit) {
    var askNew by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    val today = ui.rosterSource == "today"
    val lists = ui.savedLists
    FormSection(
        "Спортсмены",
        if (today) "Отметьте галочками, кто сегодня на тренировке." else "Заготовленные списки групп и команд.",
        footerFull = if (today) {
            "«Все спортсмены» — эталон: в него один раз заносятся все. Список на сегодня набирается галочками из эталона. Новичка можно вписать прямо в списке с галочками или в стартовом блоке — он попадёт и в эталон."
        } else {
            "Предварительные — заготовленные списки (группы, команды) со своими названиями. Фамилия, имя, год рождения и пол попадают в протокол, статистику, Excel и PDF."
        },
    ) {
        segmented(listOf("На сегодня", "Группа целиком"), if (today) "На сегодня" else "Группа целиком") {
            if (it == "На сегодня") vm.useRosterToday() else vm.useRosterSaved()
        }
        if (today) {
            link("На сегодня · ${ui.todayBibs.size} из ${ui.athletes.size}", "checklist") { onOpen(RosterRoute.TODAY) }
            link("Все спортсмены (эталон) · ${ui.athletes.size}", "person.3") { onOpen(RosterRoute.MASTER) }
        } else {
            if (lists.all.isEmpty()) {
                note(ScreenCopy.SAVED_LISTS_EMPTY)
            } else {
                picker(
                    "Используется",
                    listOf("Не выбран") + lists.all.map { "${it.title} · ${it.athletes.size}" },
                    lists.all.indexOfFirst { it.id == lists.selected } + 1,
                ) { index -> vm.useSavedList(if (index == 0) null else lists.all[index - 1].id) }
            }
            lists.all.forEach { list ->
                row(34.dp) {
                    androidx.compose.runtime.key(list.id) {
                        SwipeRow("Удалить", onSwipe = { vm.removeSavedList(list.id) }, surface = groupedCard) {
                            Row(Modifier.fillMaxWidth().clickable { onOpen(RosterRoute.SAVED + list.id) }.formRow(), verticalAlignment = Alignment.CenterVertically) {
                                val used = list.id == lists.selected
                                FormIcon(if (used) "checkmark.circle.fill" else "list.bullet", if (used) RaceColors.best else RaceColors.accent)
                                Text(list.title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                                Text("${list.athletes.size}", color = RaceColors.secondary, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 8.dp))
                                Chevron()
                            }
                        }
                    }
                }
            }
            button("Новый предварительный список", "plus.circle") {
                newTitle = ""
                askNew = true
            }
            if (ui.demo && lists.all.none { it.title == TodayRoster.SAMPLE_TITLE }) button("Пример списка (демо)", "wand.and.stars") { vm.addSampleList() }
        }
    }
    if (askNew) {
        RaceAlert(
            onDismissRequest = { askNew = false },
            title = { Text("Новый список", color = RaceColors.text) },
            text = { Field("Название, например «Группа 2014»", newTitle) { newTitle = it } },
            confirmButton = { TextButton(onClick = { vm.addSavedList(newTitle); askNew = false }) { Text("Создать", color = RaceColors.text) } },
            dismissButton = { TextButton(onClick = { askNew = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
}

/** Правка списка: «Все спортсмены» или предварительный. */
@Composable
internal fun RosterEditPage(ui: UiState, vm: ConsoleViewModel, route: String, onBack: () -> Unit) {
    val id = route.removePrefix(RosterRoute.SAVED).takeIf { route.startsWith(RosterRoute.SAVED) }
    val saved = id?.let { wanted -> ui.savedLists.all.firstOrNull { it.id == wanted } }
    if (id != null && saved == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val people = saved?.athletes ?: ui.athletes
    val taken = people.map { it.bib }.toSet()
    var ask by remember { mutableStateOf<EditAsk?>(null) }
    var paste by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val import = rememberStartListImport(
        taken,
        addTitle = "Добавить к списку",
        replaceTitle = "Заменить список",
        onAdd = { vm.writeList(id, it, replace = false) },
        onReplace = { vm.writeList(id, it, replace = true) },
    )
    ask?.let { (athlete, previous) ->
        AthleteEditor(
            athlete,
            onCancel = { ask = null },
            title = if (previous == null) "Новый спортсмен" else "Спортсмен",
            taken = taken - setOfNotNull(previous),
            onSave = {
                if (id == null) vm.saveMaster(it, previous) else vm.saveSavedAthlete(id, it, previous)
                ask = null
            },
        )
    }
    if (paste) PasteSheet(onCancel = { paste = false }) {
        vm.writeList(id, it, replace = false)
        paste = false
    }
    if (confirmClear) {
        RaceAlert(
            onDismissRequest = { confirmClear = false },
            title = { Text("Убрать всех спортсменов из списка?", color = RaceColors.text) },
            confirmButton = {
                TextButton(onClick = {
                    if (id == null) vm.clearAllAthletes() else vm.writeList(id, emptyList(), replace = true)
                    confirmClear = false
                }) { Text("Очистить", color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    FormScreen(bar = { InlineBar(saved?.title ?: "Все спортсмены", onBack = onBack) }) {
        if (saved != null) {
            var title by remember(saved.id) { mutableStateOf(saved.title) }
            FormSection("Название") {
                field("Название списка", title) {
                    title = it
                    vm.renameSavedList(saved.id, it)
                }
                if (ui.rosterSource == "saved" && ui.savedLists.selected == saved.id) {
                    row {
                        Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                            FormIcon("checkmark.circle.fill", RaceColors.best)
                            Text("Этот список используется сейчас", color = RaceColors.best, fontSize = 17.sp)
                        }
                    }
                } else {
                    button("Использовать этот список", "checkmark.circle") { vm.useSavedList(saved.id) }
                }
            }
        }
        FormSection {
            button("Добавить спортсмена", "person.badge.plus") {
                val next = ((people.maxOfOrNull { it.bib } ?: 0) + 1).takeIf { it <= 998 } ?: (1..998).firstOrNull { it !in taken } ?: 1
                ask = EditAsk(blank(next), null)
            }
            button("Вставить списком (из Excel или заметок)", "doc.on.clipboard") { paste = true }
            importRows(vm, import)
        }
        if (people.isNotEmpty()) {
            FormSection(
                "Спортсмены · ${people.size}",
                "Изменить — касанием по строке, удалить — смахнуть влево. Группы в протоколе — по полу и году рождения.",
            ) {
                people.forEach { athlete ->
                    row {
                        androidx.compose.runtime.key(athlete.bib) {
                            SwipeRow("Удалить", onSwipe = { if (id == null) vm.deleteAthlete(athlete.bib) else vm.deleteSavedAthlete(id, athlete.bib) }, surface = groupedCard) {
                                Box(Modifier.fillMaxWidth().clickable { ask = EditAsk(athlete, athlete.bib) }.padding(vertical = 10.dp)) { AthleteLine(athlete) }
                            }
                        }
                    }
                }
            }
        } else {
            FormSection("Спортсмены · 0") { note("В этом списке пока никого.") }
        }
        FormSection {
            button("Удалить всех из списка", "trash", enabled = people.isNotEmpty(), color = RaceColors.worst) { confirmClear = true }
        }
    }
}

@Composable
private fun PasteSheet(onCancel: () -> Unit, onAdd: (List<Athlete>) -> Unit) {
    var raw by remember { mutableStateOf("") }
    val (found, skipped) = remember(raw) { TodayRoster.parse(raw) }
    FormSheet("Вставить списком", onCancel, action = "Добавить", enabled = found.isNotEmpty(), locked = raw.isNotBlank(), onAction = { onAdd(found) }) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "По строке на спортсмена: номер; фамилия; имя; год рождения; пол; разряд; клуб. Разряд и клуб можно не писать. Из Excel скопируйте столбцы в этом порядке. Пример:\n7; Иванов; Пётр; 2014; М; II; СШОР",
                color = RaceColors.secondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            androidx.compose.foundation.text.BasicTextField(
                value = raw,
                onValueChange = { raw = it },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = RaceColors.text, fontSize = 17.sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(RaceColors.accent),
                modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp).background(groupedCard, RoundedCornerShape(12.dp)).padding(12.dp),
            )
            Text(
                (if (found.isEmpty()) "Спортсмены не найдены" else "Найдено: ${found.size}") +
                    if (skipped > 0) " · пропущено строк без обязательных полей: $skipped" else "",
                color = if (found.isEmpty()) RaceColors.secondary else RaceColors.accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

// Импорт из файла

private class StartListImport(val pick: () -> Unit, val template: (ConsoleViewModel) -> Unit)

private fun FormRows.importRows(vm: ConsoleViewModel, import: StartListImport) {
    button("Скачать пустой шаблон CSV", "arrow.down.doc") { import.template(vm) }
    button("Импорт из Excel или CSV…", "tablecells.badge.ellipsis") { import.pick() }
}

private fun fileName(context: Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment ?: "Файл"

/** Выбор файла, окно проверки «Импорт старт-листа» и предупреждение, если в файле никого нет. */
@Composable
private fun rememberStartListImport(
    taken: Set<Int>,
    addTitle: String,
    replaceTitle: String,
    onAdd: (List<Athlete>) -> Unit,
    onReplace: (List<Athlete>) -> Unit,
): StartListImport {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf<Pair<String, StartListBook.Preview>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val preview = runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            StartListBook.preview(StartListBook.table(bytes), taken)
        }.getOrNull()
        when {
            preview == null -> error = "Не удалось прочитать файл."
            preview.athletes.isEmpty() -> error = "В файле не найдено ни одного спортсмена с фамилией, именем и годом рождения." +
                if (preview.skipped.isEmpty()) "" else "\n\n" + preview.skipped.take(5).joinToString("\n")
            else -> loaded = fileName(context, uri) to preview
        }
    }
    loaded?.let { (name, preview) ->
        ImportSheet(
            name, preview, taken, addTitle, replaceTitle,
            onCancel = { loaded = null },
            onAdd = { onAdd(preview.athletes); loaded = null },
            onReplace = { onReplace(preview.athletes); loaded = null },
        )
    }
    error?.let { message ->
        RaceAlert(
            onDismissRequest = { error = null },
            title = { Text("Импорт не удался", color = RaceColors.text) },
            text = {
                Text(
                    "$message\n\nНужны столбцы: № (необязательно), Фамилия и Имя (или ФИО), Год или Дата рождения, Пол (необязательно), Разряд, Клуб.",
                    color = RaceColors.secondary,
                )
            },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK", color = RaceColors.text) } },
        )
    }
    return StartListImport(pick = { launcher.launch("*/*") }, template = { vm -> shareRosterTemplate(context, vm.writeEmptyRosterCsv()) })
}

@Composable
private fun ImportSheet(
    name: String,
    preview: StartListBook.Preview,
    existing: Set<Int>,
    addTitle: String,
    replaceTitle: String,
    onCancel: () -> Unit,
    onAdd: () -> Unit,
    onReplace: () -> Unit,
) {
    val updated = preview.athletes.count { it.bib in existing }
    FormSheet(
        "Импорт старт-листа",
        onCancel,
        bottom = {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction(replaceTitle, RaceColors.accent, Modifier.fillMaxWidth(), minHeight = 50.dp, onClick = onReplace)
                SmallAction(addTitle, RaceColors.cardHi, Modifier.fillMaxWidth(), minHeight = 44.dp, weight = FontWeight.Normal, onClick = onAdd)
            }
        },
    ) {
        FormSection(name) {
            row {
                Row(Modifier.formRow(), verticalAlignment = Alignment.CenterVertically) {
                    FormIcon("person.3.fill")
                    Text("Найдено спортсменов: ${preview.athletes.size}", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (preview.columns.isNotEmpty()) note("Столбцы: " + preview.columns.joinToString(", "))
            if (updated > 0) note("С такими же номерами уже есть: $updated — при «$addTitle» их карточки обновятся.", RaceColors.wait)
        }
        FormSection("Проверьте") {
            if (preview.assignedBibs.isNotEmpty()) note("Номера выданы автоматически: ${preview.assignedBibs.size} (в файле не было или повторялись)", RaceColors.text, "number")
            if (preview.guessedGender.isNotEmpty()) note("Пол определён по фамилии: ${preview.guessedGender.size}", RaceColors.text, "person.fill.questionmark")
            preview.skipped.take(20).forEach { note(it, RaceColors.wait, "exclamationmark.triangle") }
            if (preview.skipped.size > 20) note("… и ещё ${preview.skipped.size - 20}")
        }
        FormSection("Порядок старта как в файле") {
            preview.athletes.forEachIndexed { index, athlete ->
                row {
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("${index + 1}.", color = RaceColors.secondary, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(28.dp))
                        AthleteLine(athlete, athlete.details + if (athlete.bib in preview.guessedGender) " · пол?" else "")
                    }
                }
            }
        }
    }
}

internal fun shareRosterTemplate(context: Context, file: java.io.File) {
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = android.content.ClipData.newRawUri("шаблон", uri)
    }
    context.startActivity(android.content.Intent.createChooser(send, "Скачать пустой шаблон CSV"))
}
