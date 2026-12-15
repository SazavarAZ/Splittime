package ru.fotofinish.splittime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.ModeInfo
import ru.fotofinish.splittime.protocol.ParallelHeat
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.RaceVariant

/** Режимы гонки: список, описание, параметры режима и дорожки — RaceModesView и ParallelLanesCard с iPhone. */

internal val laneColors = listOf(Color(0xFFFF4245), Color(0xFF0091FF), Color(0xFFFFD600), Color(0xFF30D158))

/** Карточка экрана гонки (`Card` на iPhone). */
@Composable
internal fun RaceCard(spacing: Int = 12, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(spacing.dp),
    content = content,
)

/** `.borderedProminent`: сплошная оранжевая капсула. */
@Composable
internal fun ProminentButton(title: String, modifier: Modifier = Modifier, symbol: String? = null, enabled: Boolean = true, size: Int = 17, height: Int = 50, tight: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier.alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(RaceColors.accent).clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = height.dp).padding(horizontal = if (tight) 9.dp else 14.dp, vertical = if (tight) 0.dp else 7.dp),
        horizontalArrangement = Arrangement.spacedBy(if (tight) 4.dp else 8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (symbol != null) SymbolMark(symbol, Color.White, (size + 3).dp)
        Text(title, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** Большая кнопка на всю ширину: значок, заголовок, команда. */
@Composable
internal fun BigButton(title: String, subtitle: String, symbol: String, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).clip(RaceShape.card).background(colorGradient(color))
            .clickable(enabled = enabled, onClick = onClick).heightIn(min = 70.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SymbolMark(symbol, Color.White, 24.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
internal fun ModesPage(page: String?, ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onOpen: (String) -> Unit, onChosen: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        InlineBar("Режим гонки", onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RaceVariant.entries.forEach { item ->
                ModeTile(item.title, item.subtitle, ui.variant == item, item.storage) { onOpen(item.storage) }
            }
        }
    }
    RaceVariant.entries.firstOrNull { it.storage == page }?.let { ModeSheet(it, ui, vm, onBack, onChosen) }
}

@Composable
private fun ModeSheet(variant: RaceVariant, ui: UiState, vm: ConsoleViewModel, onClose: () -> Unit, onChosen: () -> Unit) {
    // Смена режима сбрасывает датчик: пока пульт ведёт старты или датчик ещё меняет прошлый режим — нельзя.
    val blocked = (ui.pultBlocked || ui.sensorSwitching) && ui.variant != variant
    SheetPage(onDismiss = onClose) {
        Column(Modifier.fillMaxSize()) {
            IosBar("", leading = { DismissButton("Закрыть", onClose) })
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(64.dp).background(RaceColors.cardHi, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                        SymbolMark(variant.storage, RaceColors.accent, 30.dp)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(variant.title, color = RaceColors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(variant.subtitle, color = RaceColors.secondary, fontSize = 15.sp, lineHeight = 20.sp)
                    }
                }
                RaceCard(10) {
                    SectionLabel("Как работает", RaceColors.accent)
                    ModeInfo.details(variant).forEachIndexed { index, line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(22.dp).background(RaceColors.accent, CircleShape), contentAlignment = Alignment.Center) {
                                Text("${index + 1}", color = Color.Black, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Black)
                            }
                            Text(line, color = RaceColors.text, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
                RaceCard(8) {
                    SectionLabel("Что нужно")
                    Text(ModeInfo.equipment(variant), color = RaceColors.text, fontSize = 15.sp, lineHeight = 20.sp)
                    Text("Команда датчику: ${vm.modePreview(variant)}", color = RaceColors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                if (!ui.canSend && !ui.demo) {
                    Text(
                        "Датчик не подключён: режим выберется в приложении, а команды датчику уйдут, когда нажмёте «Настроить датчик» на вкладке «Тренировка».",
                        color = RaceColors.accent, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                }
            }
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (blocked) {
                    Text(
                        if (ui.sensorSwitching) "Датчик ещё меняет режим — несколько секунд."
                        else "Пульт ведёт старты — режим можно сменить, когда у пульта опустеют очередь и трасса.",
                        color = RaceColors.wait, fontSize = 12.sp, textAlign = TextAlign.Center,
                    )
                }
                ProminentButton(ModeInfo.chooseTitle(ui.variant == variant), Modifier.fillMaxWidth(), "checkmark.circle.fill", !blocked, 20, 60) {
                    vm.chooseVariant(variant)
                    onChosen()
                }
            }
        }
    }
}

@Composable
private fun StepRow(title: String, value: String, number: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            buildAnnotatedString {
                append("$title: ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(value) }
            },
            color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f),
        )
        StepCapsule(number, range, 1, onChange)
    }
}

/** Параметры режима и «Настроить датчик». Значения запоминаются здесь, на датчик уходят по кнопке. */
@Composable
internal fun ModeSetupCard(ui: UiState, vm: ConsoleViewModel) {
    val variant = ui.variant
    val set = ui.settings
    val active = vm.sensorInMode()
    RaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SymbolMark(variant.storage, RaceColors.accent, 26.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(variant.subtitle, color = RaceColors.text, fontSize = 15.sp, lineHeight = 20.sp)
                Text(
                    if (active) "Датчик в этом режиме (последняя отправка)" else "Датчик ещё не переведён в этот режим",
                    color = if (active) RaceColors.best else RaceColors.accent, fontSize = 12.sp,
                )
            }
        }
        if (variant == RaceVariant.SHUTTLE) {
            StepRow("Отрезков", "${set.segments}", set.segments, 1..99) { vm.updateSettings(set.copy(segments = it)) }
        }
        if (variant == RaceVariant.TIME_TRIAL) {
            Segmented(listOf("Время от старта", "Время отрезков"), if (set.splits) "Время отрезков" else "Время от старта") {
                vm.updateSettings(set.copy(splits = it == "Время отрезков"))
            }
        }
        if (variant != RaceVariant.SHORT_TRACK) {
            Segmented(listOf("Ручной (hand)", "Авто (auto)"), if (set.auto) "Авто (auto)" else "Ручной (hand)") {
                vm.updateSettings(set.copy(auto = it == "Авто (auto)"))
            }
        }
        if (set.auto || variant == RaceVariant.SHORT_TRACK) {
            StepRow("Показ результата", "${set.displayTime} с", set.displayTime, 1..99) { vm.updateSettings(set.copy(displayTime = it)) }
        }
        if (variant == RaceVariant.SHORT_TRACK) {
            Text(
                "Для шорт-трека датчик в системе один: будет отправлено #i1-1. При переходе на другой режим приложение само вернёт прежний номер датчика (по умолчанию № 1 из 2).",
                color = RaceColors.accent, fontSize = 12.sp, lineHeight = 16.sp,
            )
        } else {
            vm.restoringSensor()?.let { (num, total) ->
                Text("После шорт-трека в системе один датчик — при настройке вернётся «№ $num из $total».", color = RaceColors.accent, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        val ready = (ui.canSend || ui.demo) && ui.course.isEmpty() && !ui.pultBlocked && !ui.sensorSwitching
        ProminentButton("Настроить датчик на этот режим", Modifier.fillMaxWidth(), "slider.horizontal.3", ready) { vm.applyMode() }
        if (ui.course.isNotEmpty() || ui.pultBlocked) {
            Text(
                if (ui.pultBlocked) "Пульт ведёт старты — настройте, когда у пульта опустеют очередь и трасса."
                else "На трассе спортсмены — настройте датчик, когда трасса пуста.",
                color = RaceColors.wait, fontSize = 12.sp,
            )
        }
        Text(vm.modePreview(variant), color = RaceColors.secondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
    }
}

/** Кнопки датчика у параллельного старта: «Старт готов», сброс, лазер. */
@Composable
internal fun ModeControls(ui: UiState, vm: ConsoleViewModel) {
    val locked = ui.pultBlocked
    Column(
        Modifier.alpha(if (ui.canSend || ui.demo) 1f else 0.45f),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val live = ui.canSend || ui.demo
        BigButton(
            "Старт готов", if (locked) "стартом управляет пульт" else "Sync · #T", "flag.checkered", RaceColors.best,
            live && !locked && !ui.sensorSwitching,
        ) { vm.armParallel() }
        if (ui.demo) {
            val riding = vm.demoRunning()
            BigButton(
                if (riding > 0) "ФИНИШ (демо) · на трассе $riding" else "ФИНИШ (демо)",
                if (riding > 0) "или дождитесь — финиш придёт сам" else "сначала нажмите «Старт готов»",
                "flag.2.crossed", RaceColors.accent, riding > 0,
            ) { vm.demoFinishNext() }
        }
        Row(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(vertical = 8.dp).alpha(if (locked) 0.45f else 1f)) {
            RoundAction("Сброс", Cmd.reset, "arrow.uturn.backward", RaceColors.worst, Modifier.weight(1f)) { if (live) vm.resetSensor() }
            RoundAction("Лазер", Cmd.laser, "scope", Color(0f, 0.48f, 1f), Modifier.weight(1f)) { if (live) vm.sendCommand(Cmd.laser) }
        }
    }
}

/** Сетка на вылет рядом с дорожками: состояние и вход. */
@Composable
internal fun BracketCard(ui: UiState, vm: ConsoleViewModel) {
    var open by remember { mutableStateOf(false) }
    RaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("Сетка на вылет", RaceColors.accent)
                Text(
                    ui.bracket?.let { "${it.format.title} · ${it.size} · ${it.statusText}" } ?: "Квалификация → параллель парами или сноуборд-кросс по четыре",
                    color = RaceColors.text, fontSize = 15.sp, lineHeight = 20.sp,
                )
            }
            ProminentButton(if (ui.bracket == null) "Создать" else "Открыть", height = 34) { open = true }
        }
    }
    if (open) BracketSheet(ui, vm) { open = false }
}

@Composable
internal fun LanesCard(ui: UiState, vm: ConsoleViewModel) {
    val watch = ui.role == PhoneRole.WATCH
    val heat = vm.laneHeat()
    val colored = heat.style == ParallelHeat.Style.COLOR
    var editing by remember { mutableStateOf<Int?>(null) }
    var bibText by remember { mutableStateOf("") }
    var moving by remember { mutableStateOf<Int?>(null) }
    fun nameOf(bib: Int) = ui.athletes.firstOrNull { it.bib == bib }?.name?.takeIf { it.isNotBlank() }
    RaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { SectionLabel("Дорожки · заезд ${heat.heat}", RaceColors.accent) }
            Text("${heat.laneCount}", color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (!watch) StepCapsule(heat.laneCount, 1..heat.maxLanes, 1) { vm.setLaneCount(it) }
        }
        if (!watch) {
            Segmented(listOf("Номера", "Цвета"), if (colored) "Цвета" else "Номера") { vm.setLaneStyle(it == "Цвета") }
        }
        heat.lanes.forEach { lane ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (colored) {
                    var menu by remember(lane.id) { mutableStateOf(false) }
                    val color = laneColors[heat.colorIndex(lane.id) ?: 0]
                    Box {
                        Column(
                            Modifier.width(60.dp).clickable(enabled = !watch) { menu = true },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(Modifier.size(30.dp).background(color, CircleShape).border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape))
                            Text(heat.name(lane.id), color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(26.dp), containerColor = RaceColors.cardHi) {
                            ParallelHeat.COLOR_NAMES.forEachIndexed { index, name ->
                                DropdownMenuItem(
                                    text = { Text(name, color = RaceColors.text, fontSize = 17.sp) },
                                    leadingIcon = { SymbolMark(if (heat.colorIndex(lane.id) == index) "checkmark.circle.fill" else "circle.fill", laneColors[index], 20.dp) },
                                    onClick = { vm.setLaneColor(lane.id, index); menu = false },
                                )
                            }
                        }
                    }
                } else {
                    Box(Modifier.size(32.dp).background(RaceColors.cardHi, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${lane.id}", color = RaceColors.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Column(Modifier.weight(1f).clickable(enabled = !watch) { bibText = lane.bib.toString(); editing = lane.id }) {
                    DigitText("№ ${Cmd.pad(lane.bib, 3)}", 24.sp, RaceColors.text)
                    nameOf(lane.bib)?.let { Text(it, color = RaceColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                val place = heat.place(lane.id)
                when {
                    lane.seconds != null -> Column(Modifier.clickable(enabled = !watch) { moving = lane.id }, horizontalAlignment = Alignment.End) {
                        DigitText(lane.text.orEmpty(), 22.sp, if (place?.first == 1) RaceColors.best else RaceColors.text)
                        if (place != null) {
                            Text(
                                if (place.first == 1) "1-й" else "${place.first}-й · +" + "%.2f".format(java.util.Locale.ROOT, place.second),
                                color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    lane.text != null -> Text(lane.text.orEmpty(), color = RaceColors.secondary, fontSize = 15.sp)
                    else -> Text("ждём финиш", color = RaceColors.secondary, fontSize = 13.sp)
                }
            }
        }
        if (!watch) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Все датчики на финише", color = RaceColors.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                IosSwitch(heat.allOnFinish, { vm.setAllOnFinish(it) })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProminentButton("Следующий заезд", Modifier.weight(1f), "forward.fill", size = 15, height = 34) { vm.nextHeat() }
                BorderedButton("Очистить", symbol = "eraser", size = 15) { vm.clearHeatTimes() }
            }
        }
        Text(
            "Номер — касанием. Результат пришёл не на ту дорожку — коснитесь времени и выберите дорожку. Цветами — до 4 дорожек. Цвет дорожки меняется касанием по кружку; если цвет занят другой дорожкой, они меняются цветами. «Старт готов» начинает новый заезд с теми же номерами, «Следующий заезд» — со следующими. Финиш, стартовавший до «Старт готов» (строка опоздала), уходит прошлому заезду с пометкой.",
            color = RaceColors.secondary, fontSize = 11.sp, lineHeight = 14.sp,
        )
    }
    editing?.let { lane ->
        RaceAlert(
            onDismissRequest = { editing = null },
            title = { Text("Номер: ${heat.name(lane)}", color = RaceColors.text) },
            text = { Field("Номер", bibText, number = true) { bibText = it.filter(Char::isDigit).take(3) } },
            confirmButton = {
                TextButton(onClick = {
                    bibText.toIntOrNull()?.takeIf { it in 1..998 }?.let { vm.setLaneBib(lane, it) }
                    editing = null
                }) { Text("Готово", color = RaceColors.accent) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    moving?.let { from ->
        RaceAlert(
            onDismissRequest = { moving = null },
            title = { Text("Перенести результат: ${heat.name(from)}", color = RaceColors.text) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    heat.lanes.filter { it.id != from }.forEach { dest ->
                        TextButton(onClick = { vm.moveLane(from, dest.id); moving = null }) {
                            Text("${heat.name(dest.id)} · № ${Cmd.pad(dest.bib, 3)}${nameOf(dest.bib)?.let { " $it" }.orEmpty()}", color = RaceColors.accent)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { moving = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
}
