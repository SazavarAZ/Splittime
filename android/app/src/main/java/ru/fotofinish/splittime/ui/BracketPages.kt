package ru.fotofinish.splittime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.protocol.Bracket
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.HeatEntry
import ru.fotofinish.splittime.protocol.HeatOutcome
import ru.fotofinish.splittime.protocol.KnockoutFormat
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.TimeFormat

/** Сетка на вылет: посев, дерево, список и итог заезда — BracketView и HeatEditor с iPhone. */

private val red = Color(0xFFFF4245)
private val blue = Color(0xFF0091FF)
private val jerseys = listOf("Красная" to red, "Зелёная" to Color(0xFF30D158), "Синяя" to blue, "Жёлтая" to Color(0xFFFFD600))
private val tabular = TextStyle(fontFeatureSettings = RaceType.TABULAR)

private fun jersey(bib: Int, heat: Bracket.Heat, grid: Bracket): Pair<String, Color> =
    jerseys[heat.bibs.sortedBy { grid.seed(it) ?: 999 }.indexOf(bib).coerceIn(0, jerseys.lastIndex)]

/** В параллели — трасса первого заезда (выше посев — красная), в кроссе — майки по посеву. */
private fun heatColor(bib: Int, heat: Bracket.Heat, grid: Bracket): Color =
    if (grid.format == KnockoutFormat.PARALLEL) if (heat.bibs.firstOrNull() == bib) red else blue else jersey(bib, heat, grid).second

private fun resultText(entry: HeatEntry, format: KnockoutFormat): String {
    if (format == KnockoutFormat.PARALLEL) {
        return listOfNotNull(
            entry.run1Status ?: entry.run1?.let(TimeFormat::format),
            entry.run2Status ?: entry.run2?.let(TimeFormat::format),
        ).joinToString(" / ")
    }
    return entry.status ?: entry.place?.let { "$it-е" }.orEmpty()
}

private fun canEnter(heat: Bracket.Heat) = heat.bibs.size >= 2 && Bracket.Slot.Pending !in heat.slots

@Composable
private fun Dot(color: Color, size: Dp) = Box(Modifier.size(size).background(color, CircleShape))

@Composable
internal fun BracketSheet(ui: UiState, vm: ConsoleViewModel, onClose: () -> Unit) {
    val grid = ui.bracket
    val watching = ui.role == PhoneRole.WATCH
    var tree by remember { mutableStateOf(vm.pref("bracket.tree", "1") == "1") }
    var confirmReset by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Bracket.Heat?>(null) }
    val edit: (Bracket.Heat) -> Unit = { if (!watching) editing = it }
    SheetPage(onClose) {
        CompositionLocalProvider(LocalElevated provides true) {
            if (grid == null) {
                FormScreen(bar = { IosBar("Сетка на вылет", trailing = { BarCapsuleButton("Готово", onClose) }) }) {
                    BracketSetup(vm, watching)
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!watching) BarCapsuleButton("Заново", { confirmReset = true }, tint = RaceColors.worst)
                        Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            Segmented(listOf("Дерево", "Список"), if (tree) "Дерево" else "Список") {
                                tree = it == "Дерево"
                                vm.setPref("bracket.tree", if (tree) "1" else "0")
                            }
                        }
                        BarCapsuleButton("Готово", onClose)
                    }
                    if (tree) TreeView(ui, grid, edit)
                    else FormColumn { BracketSections(ui, grid, edit) }
                }
            }
        }
    }
    if (confirmReset) {
        RaceAlert(
            onDismissRequest = { confirmReset = false },
            title = { Text("Удалить сетку и построить заново?", color = RaceColors.text) },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearBracket()
                    confirmReset = false
                }) { Text("Удалить сетку", color = RaceColors.worst, textAlign = TextAlign.Center) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    val heat = editing
    if (heat != null && grid != null) HeatEditor(ui, vm, grid, heat) { editing = null }
}

@Composable
private fun BracketSetup(vm: ConsoleViewModel, watching: Boolean) {
    var format by remember { mutableStateOf(KnockoutFormat.of(vm.activeCompetition()?.format) ?: KnockoutFormat.of(vm.pref("bracket.format")) ?: KnockoutFormat.PARALLEL) }
    var size by remember { mutableStateOf(vm.pref("bracket.size").toIntOrNull()?.takeIf { it in KnockoutFormat.sizes } ?: 8) }
    val seeds = remember { vm.qualification() }
    FormSection(
        "Новая сетка",
        "Посев — по итогу квалификации: идущего соревнования (по лучшей попытке или сумме — как выбрано при старте) или лучшего времени на табло. Если результатов нет — по номерам из списка спортсменов. Не хватает участников — у сильнейших проход без заезда.",
    ) {
        segmented(KnockoutFormat.entries.map { it.title }, format.title) { pick ->
            format = KnockoutFormat.entries.first { it.title == pick }
            vm.setPref("bracket.format", format.code)
        }
        note(format.subtitle)
        segmented(KnockoutFormat.sizes.map { "$it" }, "$size") {
            size = it.toInt()
            vm.setPref("bracket.size", it)
        }
        note("Посев: " + seeds.take(size).mapIndexed { index, bib -> "${index + 1}. ${Cmd.pad(bib, 3)}" }.joinToString("  "))
        button("Построить сетку", enabled = seeds.size >= 2 && !watching) { vm.makeBracket(format, size) }
    }
}

/** Дерево: круги колонками слева направо, заезды каждого круга — по высоте своих пар предыдущего. */
@Composable
private fun TreeView(ui: UiState, grid: Bracket, onEdit: (Bracket.Heat) -> Unit) {
    val rounds = grid.rounds()
    val box = (if (grid.format == KnockoutFormat.PARALLEL) 2 else 4) * 22 + 34
    val height = maxOf(1, rounds.firstOrNull()?.heats?.size ?: 1) * (box + 14)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            rounds.forEach { round ->
                Column(Modifier.width(190.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(round.title, color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Column(Modifier.height(height.dp), verticalArrangement = Arrangement.Center) {
                        round.heats.forEach { heat ->
                            val finals = heat.isBigFinal || heat.isSmallFinal
                            val share = if (round.heats.size > 1 && !finals) height / round.heats.size else maxOf(box + 14, height / 2)
                            Box(Modifier.height(share.dp), contentAlignment = Alignment.Center) { TreeBox(ui, grid, heat, onEdit) }
                        }
                    }
                }
            }
        }
        val places = grid.standings().filter { it.place != null }
        if (places.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Места", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                places.take(8).forEach { Text("${it.place}. ${title(ui, it.bib)}", color = RaceColors.text, fontSize = 15.sp, style = tabular) }
            }
        }
    }
}

private fun title(ui: UiState, bib: Int) = ru.fotofinish.splittime.protocol.ClipCard.title(bib, nameOf(ui, bib))

@Composable
private fun TreeBox(ui: UiState, grid: Bracket, heat: Bracket.Heat, onEdit: (Bracket.Heat) -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .width(180.dp)
            .clip(shape)
            .background(RaceColors.card)
            .border(1.dp, if (heat.isDecided) RaceColors.best.copy(alpha = 0.5f) else Color.Transparent, shape)
            .clickable(enabled = canEnter(heat)) { onEdit(heat) }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(heat.title.substringAfterLast(" · "), color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (heat.isDecided && !heat.walkover) SymbolMark("checkmark.circle.fill", RaceColors.best, 13.dp)
        }
        heat.slots.forEach { slot ->
            Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (slot is Bracket.Slot.Bib) {
                    val place = heat.ranking?.indexOf(slot.bib)
                    val through = place != null && place < grid.advance
                    Dot(heatColor(slot.bib, heat, grid), 8.dp)
                    Text(Cmd.pad(slot.bib, 3), color = RaceColors.text, fontSize = 12.sp, fontWeight = if (through) FontWeight.Bold else FontWeight.Normal, style = tabular)
                    Text(nameOf(ui, slot.bib)?.substringBefore(" ").orEmpty(), color = RaceColors.text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (place != null) Text("${place + 1}", color = if (through) RaceColors.best else RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                } else {
                    Text(if (slot == Bracket.Slot.Pending) "…" else "—", color = RaceColors.secondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.BracketSections(ui: UiState, grid: Bracket, onEdit: (Bracket.Heat) -> Unit) {
    val places = grid.standings().filter { it.place != null }
    FormSection("Места") {
        places.forEach { line ->
            row {
                Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${line.place}", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, style = tabular, modifier = Modifier.width(38.dp))
                    Text(title(ui, line.bib), color = RaceColors.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(line.stage, color = RaceColors.secondary, fontSize = 12.sp)
                }
            }
        }
    }
    grid.rounds().asReversed().forEach { round ->
        FormSection(round.title) { round.heats.forEach { heat -> row { HeatRow(ui, grid, heat, onEdit) } } }
    }
}

@Composable
private fun HeatRow(ui: UiState, grid: Bracket, heat: Bracket.Heat, onEdit: (Bracket.Heat) -> Unit) {
    val outcome = grid.outcomes[heat.id] ?: HeatOutcome()
    Column(Modifier.fillMaxWidth().clickable(enabled = canEnter(heat)) { onEdit(heat) }.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(heat.title, color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            when {
                heat.walkover -> Text("проход без заезда", color = RaceColors.secondary, fontSize = 11.sp)
                heat.isDecided -> SymbolMark("checkmark.circle.fill", RaceColors.best, 18.dp)
                canEnter(heat) -> Text("ввести итог", color = RaceColors.accent, fontSize = 11.sp)
            }
        }
        heat.slots.forEachIndexed { index, slot ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (slot) {
                    is Bracket.Slot.Bib -> {
                        val place = heat.ranking?.indexOf(slot.bib)
                        val through = place != null && place < grid.advance
                        val weight = if (through) FontWeight.Bold else FontWeight.Normal
                        Dot(heatColor(slot.bib, heat, grid), 10.dp)
                        Text("№ ${Cmd.pad(slot.bib, 3)}", color = RaceColors.text, fontSize = 17.sp, fontWeight = weight, style = tabular)
                        grid.seed(slot.bib)?.let { Text("($it)", color = RaceColors.secondary, fontSize = 11.sp) }
                        Text(nameOf(ui, slot.bib).orEmpty(), color = RaceColors.text, fontSize = 17.sp, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(resultText(outcome[slot.bib], grid.format), color = RaceColors.secondary, fontSize = 12.sp, style = tabular)
                        if (place != null) Text("${place + 1}", color = if (through) RaceColors.best else RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Bracket.Slot.Bye -> Text(if (index == 0) "—" else "свободно", color = RaceColors.secondary, fontSize = 12.sp)
                    Bracket.Slot.Pending -> Text("ждёт победителя", color = RaceColors.secondary, fontSize = 12.sp)
                }
            }
        }
    }
}

// Итог заезда

@Composable
private fun HeatEditor(ui: UiState, vm: ConsoleViewModel, grid: Bracket, heat: Bracket.Heat, onClose: () -> Unit) {
    val bibs = heat.bibs.sortedBy { grid.seed(it) ?: 999 }
    val entries = remember(heat.id) {
        mutableStateMapOf<Int, HeatEntry>().apply { grid.outcomes[heat.id]?.let { saved -> bibs.forEach { put(it, saved[it]) } } }
    }
    val texts = remember(heat.id) {
        mutableStateMapOf<String, String>().apply {
            entries.forEach { (bib, entry) ->
                entry.run1?.let { put("1-$bib", TimeFormat.format(it)) }
                entry.run2?.let { put("2-$bib", TimeFormat.format(it)) }
            }
        }
    }
    val outcome = HeatOutcome.of(entries.toMap())
    FormSheet(heat.title, onClose, action = "Сохранить", onAction = {
        vm.saveHeat(heat.id, outcome)
        onClose()
    }) {
        val set = { bib: Int, entry: HeatEntry -> entries[bib] = entry }
        if (grid.format == KnockoutFormat.PARALLEL) ParallelForm(ui, vm, grid, bibs, entries, texts, outcome, set)
        else CrossForm(ui, grid, heat, bibs, entries, outcome, set)
        FormSection {
            button("Очистить итог заезда", color = RaceColors.worst) {
                entries.clear()
                texts.clear()
            }
        }
    }
}

/** Трасса в заезде: в первом выше посев — на красной (дорожка 1), во втором — смена трасс. */
internal fun heatLane(run: Int, index: Int): Int = if ((index == 0) == (run == 1)) 1 else 2

@Composable
private fun ParallelForm(
    ui: UiState,
    vm: ConsoleViewModel,
    grid: Bracket,
    bibs: List<Int>,
    entries: Map<Int, HeatEntry>,
    texts: MutableMap<String, String>,
    outcome: HeatOutcome,
    onSet: (Int, HeatEntry) -> Unit,
) {
    val pair = if (bibs.size == 2) Bracket.parallel(bibs[0], bibs[1], outcome) { grid.seed(it) ?: 999 } else null
    fun write(run: Int, bib: Int, seconds: Double?, status: String?) {
        val entry = entries[bib] ?: HeatEntry()
        onSet(bib, if (run == 1) entry.copy(run1 = seconds, run1Status = status) else entry.copy(run2 = seconds, run2Status = status))
    }
    for (run in 1..2) {
        val late = pair?.penalties?.entries?.firstOrNull { it.value > 0 }
        val winner = pair?.ranking?.firstOrNull()
        val footer = when {
            run == 1 && late != null ->
                "Во втором заезде № ${Cmd.pad(late.key, 3)} стартует с отставанием ${"%.2f".format(java.util.Locale.ROOT, late.value)} с (не больше 0,5 с)."
            run == 2 && winner != null -> "Проходит дальше: ${title(ui, winner)}"
            else -> null
        }
        FormSection("$run-й заезд" + if (run == 2) " · смена трасс" else "", footer, footerColor = if (run == 2) RaceColors.best else null) {
            bibs.forEachIndexed { index, bib ->
                row {
                    val onRed = heatLane(run, index) == 1
                    val entry = entries[bib] ?: HeatEntry()
                    val status = if (run == 1) entry.run1Status else entry.run2Status
                    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeatName(ui, bib, if (onRed) red else blue, if (onRed) "красная (дор. 1)" else "синяя (дор. 2)")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val text = texts["$run-$bib"].orEmpty()
                            BasicTextField(
                                value = text,
                                onValueChange = {
                                    texts["$run-$bib"] = it
                                    write(run, bib, HeatEntry.fromText(it, "").run1?.takeIf { time -> time > 0 }, null)
                                },
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = RaceFonts.text, color = RaceColors.text, fontSize = 17.sp, fontFeatureSettings = RaceType.TABULAR),
                                cursorBrush = SolidColor(RaceColors.accent),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (text.isEmpty()) Text("Время, с", color = RaceColors.text.copy(alpha = 0.3f), fontSize = 17.sp)
                                    inner()
                                },
                            )
                            StatusMenu(status) {
                                if (it != null) texts["$run-$bib"] = ""
                                write(run, bib, null, it)
                            }
                        }
                    }
                }
            }
            if (bibs.size == 2) row {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    SmallAction("На дорожки", RaceColors.cardHi, labelSize = 12.sp) {
                        vm.putOnLanes(bibs.withIndex().associate { (index, bib) -> heatLane(run, index) to bib })
                    }
                    SmallAction("Время с дорожек", RaceColors.cardHi, labelSize = 12.sp) {
                        bibs.forEach { bib ->
                            val text = vm.laneText(bib) ?: return@forEach
                            val taken = HeatEntry.fromText(text, "")
                            if (taken.run1Status != null) {
                                texts["$run-$bib"] = ""
                                write(run, bib, null, taken.run1Status)
                            } else if (taken.run1 != null) {
                                texts["$run-$bib"] = TimeFormat.format(taken.run1)
                                write(run, bib, taken.run1, null)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatName(ui: UiState, bib: Int, color: Color, side: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Dot(color, 11.dp)
        Text(title(ui, bib), color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(side, color = RaceColors.secondary, fontSize = 12.sp)
    }
}

@Composable
private fun StatusMenu(current: String?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            current ?: "статус",
            color = if (current == null) RaceColors.secondary else RaceColors.accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { open = true }.padding(8.dp),
        )
        DropdownMenu(open, onDismissRequest = { open = false }, shape = RoundedCornerShape(26.dp), containerColor = RaceColors.cardHi) {
            listOf(null, "DNF", "DSQ", "DNS").forEach { status ->
                DropdownMenuItem(
                    text = { Text(status ?: "Время", color = RaceColors.text, fontSize = 17.sp) },
                    onClick = {
                        open = false
                        onPick(status)
                    },
                )
            }
        }
    }
}

@Composable
private fun CrossForm(
    ui: UiState,
    grid: Bracket,
    heat: Bracket.Heat,
    bibs: List<Int>,
    entries: Map<Int, HeatEntry>,
    outcome: HeatOutcome,
    onSet: (Int, HeatEntry) -> Unit,
) {
    val through = grid.preview(heat.id, outcome)?.ranking?.take(grid.advance)
    FormSection(
        "Порядок финиша",
        "Майки по посеву (ICR 5205): красная, зелёная, синяя, жёлтая — красная выбирает стартовые ворота первой. Места — по порядку финиша (спорный — по видео финиша). Дальше проходят двое. Сошедший (DNF) проходит, если мест хватает; DNS и DSQ — нет." +
            through?.let { list -> "\nДальше: " + list.joinToString(", ") { "№ ${Cmd.pad(it, 3)}" } }.orEmpty(),
    ) {
        bibs.forEachIndexed { index, bib ->
            row {
                val entry = entries[bib] ?: HeatEntry()
                val (name, color) = jersey(bib, heat, grid)
                Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeatName(ui, bib, color, "$name · выбор ${index + 1}")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            Segmented(listOf("—") + bibs.indices.map { "${it + 1}" }, entry.place?.toString() ?: "—") { pick ->
                                val place = pick.toIntOrNull()
                                onSet(bib, entry.copy(place = place, status = if (place != null && entry.status != "DSQ") null else entry.status))
                            }
                        }
                        StatusMenu(entry.status) { status ->
                            onSet(bib, entry.copy(status = status, place = if (status != null && status != "DSQ") null else entry.place))
                        }
                    }
                }
            }
        }
    }
}
