package ru.fotofinish.splittime.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.fotofinish.splittime.protocol.ClockCorrection
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.CrashReports
import ru.fotofinish.splittime.protocol.DataBackup
import ru.fotofinish.splittime.protocol.ExternalSensor
import ru.fotofinish.splittime.protocol.LineEnding
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ScoreboardPlace
import ru.fotofinish.splittime.protocol.SensorConfig
import ru.fotofinish.splittime.protocol.SettingsMenu
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TimerMode
import ru.fotofinish.splittime.protocol.YandexDiskApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Темы «Настроек» — те же разделы, порядок, подписи и пояснения, что SettingsView на iPhone.
 * Каждый раздел — Section из Form: заголовок, карточка со строками, пояснение под карточкой.
 */
object SettingsTopics {
    const val EXTERNAL = "sensor-external"
    private val rows = listOf(
        SettingsMenu.race, SettingsMenu.phone, SettingsMenu.sound, SettingsMenu.data,
        SettingsMenu.sensor, SettingsMenu.service, SettingsMenu.link,
    )

    fun title(id: String): String? = if (id == EXTERNAL) "Алгоритм" else rows.firstOrNull { it.id == id }?.title
}

@Composable
internal fun SettingsTopicPage(topic: String, ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        InlineBar(SettingsTopics.title(topic).orEmpty(), onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).readable().padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            when (topic) {
                "race" -> RaceTopic(ui, vm, onNavigate)
                "phone" -> PhoneTopic(ui, vm)
                "sound" -> SoundTopic(ui, vm)
                "data" -> DataTopic(ui, vm, onNavigate)
                "sensor" -> SensorTopic(ui, vm, onNavigate)
                "service" -> ServiceTopic(ui, vm)
                "link" -> LinkTopic(ui, vm)
                SettingsTopics.EXTERNAL -> ExternalTopic(ui, vm, onBack)
            }
        }
    }
}

// Части формы

/** Строки одной карточки: разделители между ними ставятся сами, как в Form. */
internal class FormRows {
    val items = ArrayList<@Composable () -> Unit>()

    /** Отступ разделителя под строкой: на iPhone он начинается от текста, а не от значка. */
    val indents = ArrayList<androidx.compose.ui.unit.Dp>()

    fun row(indent: androidx.compose.ui.unit.Dp = 0.dp, content: @Composable () -> Unit) {
        items += content
        indents += indent
    }

    fun toggle(title: String, on: Boolean, symbol: String? = null, onChange: (Boolean) -> Unit) = row(if (symbol != null) 34.dp else 0.dp) {
        Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.formRow(), verticalAlignment = Alignment.CenterVertically) {
            if (symbol != null) FormIcon(symbol)
            Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(end = 12.dp))
            IosSwitch(checked = on, onCheckedChange = onChange)
        }
    }

    /** NavigationLink: значок, подпись, значение справа и «›». */
    fun link(title: String, symbol: String? = null, value: String = "", valueColor: Color? = null, onClick: () -> Unit) = row(if (symbol != null) 34.dp else 0.dp) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).formRow(), verticalAlignment = Alignment.CenterVertically) {
            if (symbol != null) FormIcon(symbol)
            Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
            if (value.isNotEmpty()) {
                Text(value, color = valueColor ?: RaceColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
            }
            Chevron()
        }
    }

    /** Button в Form: вся строка — оранжевая подпись. */
    fun button(title: String, symbol: String? = null, enabled: Boolean = true, color: Color? = null, busy: Boolean = false, onClick: () -> Unit) = row(if (symbol != null) 34.dp else 0.dp) {
        val tint = color ?: RaceColors.accent
        Row(
            Modifier.fillMaxWidth().alpha(if (enabled || symbol != null) 1f else 0.4f).clickable(enabled = enabled, onClick = onClick).formRow(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Недоступная строка со значком на iPhone остаётся яркой, но текст — обычного цвета.
            if (symbol != null) FormIcon(symbol, tint)
            Text(title, color = if (enabled || symbol == null) tint else RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
            if (busy) Spinner()
        }
    }

    fun value(title: String, value: String, mono: Boolean = false) = row {
        Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text(value, color = RaceColors.secondary, fontSize = 13.sp, fontFamily = if (mono) FontFamily.Monospace else RaceFonts.text)
        }
    }

    fun note(text: String, color: Color? = null, symbol: String? = null) = row(if (symbol != null) 34.dp else 0.dp) {
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            if (symbol != null) FormIcon(symbol, color ?: RaceColors.secondary)
            Text(text, color = color ?: RaceColors.secondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }

    fun field(placeholder: String, value: String, password: Boolean = false, lines: Int = 1, minLines: Int = 1, type: KeyboardType = KeyboardType.Text, words: Boolean = false, size: Int = 17, digits: Boolean = false, onChange: (String) -> Unit) = row {
        val face = if (digits) RaceType.face else RaceFonts.text
        val weight = if (digits) RaceType.weight else FontWeight.Normal
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = lines == 1,
            maxLines = lines,
            minLines = minLines,
            textStyle = TextStyle(fontFamily = face, fontWeight = weight, color = RaceColors.text, fontSize = size.sp),
            cursorBrush = SolidColor(RaceColors.accent),
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else type, capitalization = if (words) androidx.compose.ui.text.input.KeyboardCapitalization.Words else androidx.compose.ui.text.input.KeyboardCapitalization.None),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().formRow(),
            decorationBox = { inner ->
                Box(contentAlignment = if (minLines > 1) Alignment.TopStart else Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, color = RaceColors.text.copy(alpha = 0.3f), fontSize = size.sp, fontFamily = face, fontWeight = weight, maxLines = if (lines > 1) 2 else 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
    }

    fun segmented(options: List<String>, selected: String, onSelect: (String) -> Unit) = row {
        Box(Modifier.padding(vertical = 10.dp)) { Segmented(options, selected, fontSize = if (options.size > 3) 12.sp else 14.sp, onSelect = onSelect) }
    }

    /** Picker в Form: подпись слева, выбранное справа, по нажатию — меню. */
    fun picker(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) = row {
        MenuPicker(title, options, selected, Modifier.formRow(), onSelect)
    }
}

internal fun Modifier.formRow(): Modifier = heightIn(min = 52.dp).padding(vertical = 10.dp)

@Composable
internal fun FormIcon(symbol: String, tint: Color = RaceColors.accent) {
    Box(Modifier.width(34.dp)) { SymbolMark(symbol, tint, 20.dp) }
}

/** ProgressView в строке. */
@Composable
internal fun Spinner() {
    androidx.compose.material3.CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), color = RaceColors.secondary, strokeWidth = 2.dp)
}

@Composable
internal fun FormSection(
    header: String? = null,
    footer: String? = null,
    hint: String? = null,
    headerTrailing: (@Composable () -> Unit)? = null,
    footerColor: Color? = null,
    footerMono: Boolean = false,
    footerFull: String? = null,
    build: FormRows.() -> Unit,
) {
    val form = FormRows().apply(build)
    val rows = form.items
    if (rows.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (header != null) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(header, color = RaceColors.secondary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (hint != null) SettingHint(hint)
                headerTrailing?.invoke()
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(IosList.cornerRadius)).background(groupedCard).padding(horizontal = IosList.rowPadding),
        ) {
            rows.forEachIndexed { index, row ->
                if (index > 0) GroupDivider(form.indents[index - 1])
                row()
            }
        }
        if (footer != null && footerFull != null) {
            // InfoFooter: коротко, а полностью — по значку «i».
            var show by remember { mutableStateOf(false) }
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (show) footerFull else footer, color = RaceColors.secondary, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f, fill = false))
                Box(Modifier.clickable { show = !show }) { SymbolMark(if (show) "chevron.up.circle" else "info.circle", RaceColors.accent, 18.dp) }
            }
        } else if (footer != null) {
            Text(
                footer,
                color = footerColor ?: RaceColors.secondary,
                fontSize = if (footerMono) 12.sp else 13.sp,
                lineHeight = 17.sp,
                fontFamily = if (footerMono) FontFamily.Monospace else RaceFonts.text,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
private fun MenuPicker(title: String, options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable { open = true }.then(modifier), verticalAlignment = Alignment.CenterVertically) {
            // Длинная подпись сама переносится, чтобы значению хватило места.
            val long = title.length > 14
            Text(title, color = RaceColors.text, fontSize = 17.sp, modifier = if (long) Modifier.weight(1f) else Modifier)
            Text(
                options.getOrNull(selected) ?: "—",
                color = RaceColors.accent,
                fontSize = 17.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
            )
            SymbolMark("chevron.up.chevron.down", RaceColors.accent, 14.dp)
        }
        DropdownMenu(open, onDismissRequest = { open = false }, shape = RoundedCornerShape(26.dp), containerColor = RaceColors.cardHi) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option, color = RaceColors.text, fontSize = 17.sp) },
                    leadingIcon = {
                        Box(Modifier.size(20.dp)) { if (index == selected) SymbolMark("checkmark", RaceColors.text, 17.dp) }
                    },
                    onClick = {
                        open = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}

private fun bold(label: String, value: String): AnnotatedString = buildAnnotatedString {
    append(label)
    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
    append(value)
    pop()
}

/** Stepper iPhone: подпись с жирным значением и капсула «− | +». */
@Composable
private fun FormStepper(label: String, value: Int, range: IntRange, step: Int = 1, suffix: String = "", onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(bold("$label: ", "$value$suffix"), color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
        StepCapsule(value, range, step, onChange)
    }
}

/** Капсула «− | +». */
@Composable
internal fun StepCapsule(value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    Row(Modifier.clip(CircleShape).background(RaceColors.text.copy(alpha = 0.12f)), verticalAlignment = Alignment.CenterVertically) {
        StepHalf("minus", value > range.first) { onChange((value - step).coerceIn(range)) }
        Box(Modifier.size(1.dp, 18.dp).background(RaceColors.text.copy(alpha = 0.2f)))
        StepHalf("plus", value < range.last) { onChange((value + step).coerceIn(range)) }
    }
}

@Composable
private fun StepHalf(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp, 32.dp).alpha(if (enabled) 1f else 0.35f).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { SymbolMark(symbol, RaceColors.text, 17.dp) }
}

/** SendRow: настройка, под ней команда, справа самолётик. После отправки датчик перечитывается. */
private fun FormRows.send(ui: UiState, vm: ConsoleViewModel, command: String, confirm: String? = null, content: @Composable () -> Unit) = row {
    var asking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val go = {
        vm.sendCommand(command)
        scope.launch {
            delay(1_200)
            vm.sendCommand(Cmd.query)
        }
        Unit
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            content()
            Text(command, color = RaceColors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Box(
            Modifier
                .size(52.dp, 44.dp)
                .alpha(if (ui.canSend) 1f else 0.4f)
                .clip(CircleShape)
                .background(RaceColors.accent.copy(alpha = 0.18f))
                .clickable(enabled = ui.canSend) { if (confirm != null) asking = true else go() },
            contentAlignment = Alignment.Center,
        ) { SymbolMark("paperplane.fill", RaceColors.accent, 18.dp) }
    }
    if (asking) {
        RaceAlert(
            onDismissRequest = { asking = false },
            title = { Text("Отправить $command?", color = RaceColors.text) },
            text = { Text(confirm.orEmpty(), color = RaceColors.secondary) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { asking = false; go() }) { Text("Отправить", color = RaceColors.worst) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { asking = false }) { Text("Отмена", color = RaceColors.text) }
            },
        )
    }
}

/** Состояние связи в шапке «Настроек», как StatusBadge: точки «Мост» и «Датчик» и заряд моста. */
@Composable
internal fun StatusBadge(ui: UiState) {
    // На узком экране или с крупным шрифтом остаются точки и заряд: иначе не помещается заголовок.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val narrow = config.screenWidthDp / config.fontScale < 400f
    val percent = ui.battery?.let { Regex("""(\d+)\s*%""").find(it)?.groupValues?.get(1) }
    Row(
        Modifier.clip(CircleShape).background(RaceColors.text.copy(alpha = 0.10f)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when {
            ui.demo -> BadgeDot(RaceColors.wait, "Демо")
            ui.linkReady && ui.authFailed -> BadgeDot(RaceColors.worst, "Мост: нужен пароль")
            ui.linkReady -> {
                BadgeDot(RaceColors.best, "Мост", !narrow)
                BadgeDot(if (ui.canSend || ui.observer) RaceColors.best else RaceColors.worst, "Датчик", !narrow)
            }
            ui.linkTitle.startsWith("Подключение") || ui.linkTitle.startsWith("Поиск") -> BadgeDot(RaceColors.wait, "Подключение…")
            else -> BadgeDot(RaceColors.worst, "Нет связи")
        }
        if (percent != null && ui.linkReady && !ui.demo) {
            Text("$percent%", color = if (ui.batteryLow) RaceColors.worst else RaceColors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun BadgeDot(color: Color, text: String, caption: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(9.dp).background(color, CircleShape).semantics { contentDescription = text })
        if (caption) Text(text, color = RaceColors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// Гонка и спортсмены

@Composable
private fun RaceTopic(ui: UiState, vm: ConsoleViewModel, onNavigate: (String) -> Unit) {
    FormSection(footer = "Лыжи / сноуборд, по времени, челночный бег, параллельный и последовательный старт, шорт-трек. Выбранный режим работает на вкладке «Тренировка».") {
        link("Режим гонки", "square.grid.2x2", ui.variant.title) { onNavigate("modes") }
    }
    RosterSection(ui, vm, onNavigate)
    if (ui.pultSeen) {
        FormSection(footer = "Интервалы старта (всем одинаково или по номерам), очередь и события пульта.") {
            link("Выносной пульт", "keyboard", if (ui.pultOnline) "на связи" else "нет связи", if (ui.pultOnline) RaceColors.best else null) { onNavigate("pult") }
        }
    }
}

// Этот телефон

@Composable
private fun PhoneTopic(ui: UiState, vm: ConsoleViewModel) {
    val finish = ui.role == PhoneRole.FINISH
    FormSection(
        "Телефон",
        if (finish) {
            "Камера включается кнопкой «Включить видео финиша» на «Тренировке», сама не включается. Смотрит на линию финиша и пишет ролик вокруг каждого финиша — для спорных случаев. Ролики — в протоколе у результата. Пока экран приложения открыт; телефон лучше на штатив и на зарядку."
        } else {
            "На старте — набор номеров и «СТАРТ». Если телефон стоит на финише, выберите «На финише»: появится кнопка видео финиша."
        },
    ) {
        segmented(listOf("На старте", "На финише"), if (finish) "На финише" else "На старте") {
            vm.setRole(if (it == "На финише") PhoneRole.FINISH else PhoneRole.START)
        }
        // Как на iPhone: переключатель виден только у телефона на финише.
        if (finish) toggle("Кнопка «Видео финиша»", ui.finishVideo) { vm.setFinishVideo(it) }
    }
    FormSection(
        "Оформление",
        "«Снег» — для яркого солнца: чёрное на белом, крупные цифры, без серых подписей. Светлая — мягче. Кнопки громкости работают на «Тренировке» во время тренировки: «+» — СТАРТ, «−» — окно «сошёл» для первого на трассе; громкость при этом не меняется. «В перчатках» — на «Тренировке» крупные клавиши и только номер, СТАРТ, кто на трассе и табло. Табло на весь экран всегда тёмное.",
    ) {
        segmented(
            ConsoleAppearance.entries.map { it.title },
            ConsoleAppearance.fromStored(ui.appearance).title,
        ) { title -> ConsoleAppearance.entries.firstOrNull { it.title == title }?.let(vm::setAppearance) }
        toggle("Режим «В перчатках»", ui.gloves) { vm.setGloves(it) }
        toggle("Кнопки громкости: «+» СТАРТ, «−» сошёл", ui.volumeKeys) { vm.setVolumeKeys(it) }
    }
    FormSection(
        // «Live Activity» — название функции iOS; на Android это уведомление на экране блокировки.
        "Экран блокировки",
        "Кто на трассе с бегущим временем и последний финиш с местом — на экране блокировки. Исчезает через 20 минут без стартов и финишей.",
    ) {
        toggle("На экране блокировки", ui.liveBoard) { vm.setLiveBoard(it) }
    }
}

// Звук и голос

@Composable
private fun SoundTopic(ui: UiState, vm: ConsoleViewModel) {
    FormSection(
        "Голос",
        "На финише телефон говорит номер, время до сотых и место: «Номер 12. 31 и 25. Второе место». В соревновании с интервалом старта — «На старт номер 7» за 10 секунд и короткие сигналы.",
    ) {
        toggle("Объявлять результат", ui.voiceOn) { vm.setVoice(it) }
        if (ui.voiceOn) {
            toggle("Вызывать на старт (интервал)", ui.voiceCall) { vm.setVoiceCall(it) }
            button("Проверить голос") { vm.checkVoice() }
        }
        toggle("Сигналы последних 5 секунд интервала", ui.intervalBeeps) { vm.setIntervalBeeps(it) }
    }
    FormSection("Сигнал на финише", "Короткий сигнал и вибрация, когда приходит результат.") {
        toggle("Звук на финише", ui.finishSound) { vm.setFinishSound(it) }
        toggle("Вибрация на финише", ui.finishVibration) { vm.setFinishVibration(it) }
    }
}

// Результаты и данные

@Composable
private fun DataTopic(ui: UiState, vm: ConsoleViewModel, onNavigate: (String) -> Unit) {
    FormSection(
        "Живые результаты для родителей",
        "Родители к мосту не подключаются: его сеть — для судей. Результаты — по ссылке в интернете (Яндекс Облако, до 100 человек и больше), в Telegram-канале или на странице в локальной сети с QR-кодом.",
        hint = "Главное",
    ) {
        link("Страница, Яндекс Облако, Telegram", "person.3.fill") { onNavigate("parents") }
        link("Как это работает", "questionmark.circle") { onNavigate("guide:parents") }
    }

    var client by remember { mutableStateOf(ui.diskClient) }
    var token by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf(false) }
    var loginPage by remember { mutableStateOf<String?>(null) }
    FormSection("Яндекс Диск", YandexDiskApi.FOOTER) {
        if (ui.diskSignedIn) {
            note("Вход выполнен", RaceColors.best, "checkmark.icloud")
            button("Отправить на Яндекс Диск") { vm.uploadToDisk() }
            button("Выйти из Яндекс Диска", color = RaceColors.worst) { vm.signOutDisk() }
        } else {
            field("ClientID приложения с oauth.yandex.ru", client) {
                client = it
                vm.setDiskClient(it)
            }
            button("Войти в Яндекс Диск", "person.badge.key", enabled = vm.diskAuthorizeUrl() != null) { loginPage = vm.diskAuthorizeUrl() }
            row {
                Row(Modifier.fillMaxWidth().clickable { manual = !manual }.formRow(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Вставить токен вручную", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    SymbolMark(if (manual) "chevron.down" else "chevron.right", RaceColors.accent, 15.dp)
                }
            }
            if (manual) {
                field("OAuth-токен", token, password = true) { token = it }
                button("Сохранить токен", enabled = token.isNotBlank()) {
                    vm.signInDisk(YandexDiskApi.token(token) ?: token)
                    token = ""
                }
            }
        }
        if (ui.diskMessage.isNotEmpty()) note(ui.diskMessage)
    }
    loginPage?.let { url ->
        RaceSheet(onDismiss = { loginPage = null }, title = "Вход в Яндекс", dismissLabel = "Отмена") {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    android.webkit.WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : android.webkit.WebViewClient() {
                            override fun onPageFinished(view: android.webkit.WebView?, page: String?) {
                                val found = YandexDiskApi.token(page.orEmpty()) ?: view?.url?.let { YandexDiskApi.token(it) }
                                if (found != null) {
                                    vm.signInDisk(found)
                                    loginPage = null
                                }
                            }
                        }
                        loadUrl(url)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(600.dp),
            )
        }
    }

    FormSection(footer = "Сохранить все результаты и списки одним файлом, восстановить удалённое или перенести данные на другой телефон.") {
        link(DataBackup.TITLE, "externaldrive.badge.checkmark") { onNavigate("backup") }
    }

    val logo = remember(ui.logoStamp, ui.logoCustom) { vm.logoPreview() }
    val pickLogo = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) vm.setLogo(uri) }
    FormSection("Логотип команды") {
        row {
            Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (logo != null) {
                    Image(
                        logo.asImageBitmap(),
                        contentDescription = "Логотип команды",
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(4.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (ui.logoCustom) "Логотип: свой" else "Логотип: встроенный", color = RaceColors.text, fontSize = 17.sp)
                    Text("В PDF-протоколах и на странице результатов тренировки", color = RaceColors.secondary, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
        }
        button("Выбрать логотип из фото…", "photo") { pickLogo.launch("image/*") }
        if (ui.logoCustom) button("Вернуть встроенный логотип", "arrow.uturn.backward", color = RaceColors.worst) { vm.resetLogo() }
        if (ui.logoFailed) note("Не удалось прочитать картинку — выберите другую.", RaceColors.wait)
    }
}

// Датчик

private val UiState.onStartSensor: Boolean get() = sensorConfig?.number?.let { it == 1 } ?: true
private val UiState.sensorRole: String
    get() = sensorConfig?.takeIf { it.number != null }?.let { "датчик «${it.roleTitle}»" } ?: "подключённый датчик"

@Composable
private fun SensorHeader(ui: UiState, vm: ConsoleViewModel, footer: String) {
    val reason = when {
        ui.demo || !ui.linkReady || ui.canSend -> null
        ui.authFailed -> "Мост защищён паролем. Введите его: Настройки → Мост и связь → Пароль моста."
        ui.observer -> "На мосту несколько телефонов, датчиком управляет другой (оператор). Чтобы стартовать отсюда, нажмите «Стать оператором» — управление перейдёт к этому телефону."
        else -> "Мост подключён, но датчик к нему ещё не подключился. Проверьте, что датчик включён и Bluetooth на нём мигает."
    }
    if (reason != null) FormSection { note(reason, RaceColors.wait, "exclamationmark.triangle.fill") }
    FormSection("Подключённый датчик", footer) {
        row { ConnectedSensorCard(ui) { vm.sendCommand(Cmd.query) } }
    }
}

@Composable
internal fun ConnectedSensorCard(ui: UiState, onRefresh: () -> Unit) {
    val c: SensorConfig? = ui.sensorConfig
    val known = c?.number != null
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FormIcon(
                if (!known) "questionmark.circle" else if (c!!.isStart) "flag.fill" else "flag.checkered",
                if (!known) RaceColors.secondary else if (c!!.isStart) RaceColors.best else RaceColors.wait,
            )
            Text(
                when {
                    known -> bold("Команды идут на датчик: ", c!!.roleTitle + c.idText?.let { " ($it)" }.orEmpty())
                    ui.canSend -> AnnotatedString("Датчик подключён, настройки ещё не прочитаны")
                    else -> AnnotatedString("Датчик не подключён")
                },
                color = RaceColors.text,
                fontSize = 17.sp,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.size(36.dp).alpha(if (ui.canSend) 1f else 0.4f).clickable(enabled = ui.canSend, onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) { SymbolMark("arrow.clockwise", RaceColors.accent, 20.dp) }
        }
        if (c != null) {
            val items = listOf(
                "Система" to c.group,
                "Табло" to c.boardTitle,
                "Аккумулятор" to c.battery?.let { "%.2f В".format(Locale.ROOT, it) },
                "Прошивка" to c.version,
                "Режим" to TimerMode.fromRaw(c.mode)?.title,
                "Подрежим" to c.isAuto?.let { if (it) "авто" else "ручной" },
            ).filter { it.second != null }
            items.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth()) {
                    pair.forEach { (name, value) ->
                        Text(
                            buildAnnotatedString {
                                pushStyle(SpanStyle(color = RaceColors.secondary))
                                append("$name: ")
                                pop()
                                append(value.orEmpty())
                            },
                            color = RaceColors.text,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (known && !c.isStart) {
                Text("Это не стартовый датчик. Режим, дату и время и «старт готов» (#T) принимает только СТАРТ (датчик № 1) — подключите мост к нему: «?» → «Датчик».", color = RaceColors.wait, fontSize = 12.sp, lineHeight = 16.sp)
            }
            if (c.board != null && c.board != 0) {
                Text("Табло включено. Если табло в системе нет, выключите его (#b0) на всех датчиках — иначе датчики ждут ответа табло и показывают «SYn».", color = RaceColors.wait, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

/** Ответы датчика на команды с этого экрана, как SensorAnswersList. */
private fun FormRows.answers(ui: UiState, limit: Int = 4, only: (String) -> Boolean) {
    val list = ui.sensorAnswers.filter { only(it.command) }.take(limit)
    if (list.isEmpty()) return
    row {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Ответы датчика", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            list.forEach { a ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SymbolMark(
                        if (a.isError) "exclamationmark.triangle.fill" else "checkmark.circle.fill",
                        if (a.isError) RaceColors.wait else RaceColors.best,
                        15.dp,
                    )
                    Column {
                        Text(a.text, color = RaceColors.text, fontSize = 16.sp)
                        Text(SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(a.at)), color = RaceColors.secondary, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

private fun clockCommand(c: String) = c.startsWith("#d") || c.startsWith("#t")

@Composable
private fun SensorTopic(ui: UiState, vm: ConsoleViewModel, onNavigate: (String) -> Unit) {
    val s = ui.settings
    var modeRaw by remember { mutableStateOf(ui.sensorMode ?: ui.variant.timerMode) }
    // Новый ответ датчика подставляет режим, как applySensorConfig на iPhone.
    LaunchedEffect(ui.sensorMode) { ui.sensorMode?.let { if (TimerMode.fromRaw(it) != null) modeRaw = it } }
    val mode = TimerMode.fromRaw(modeRaw) ?: TimerMode.CLASSIC
    var lidar by remember { mutableStateOf(vm.pref("lidar.on") == "1") }
    var width by remember { mutableStateOf(vm.pref("lidar.width").toIntOrNull()?.coerceIn(10, 999) ?: 300) }

    var boardAsked by remember { mutableStateOf(false) }

    SensorHeader(ui, vm, "Все команды на этом экране уходят только на этот датчик. Значения ниже прочитаны с него.")

    FormSection(
        "Система",
        "Номер системы одинаковый у всех датчиков и у табло, номера датчиков разные: 1 — старт, последний — финиш. Без нужды не меняйте: так настроил производитель. Табло — в разделе ниже, оно настраивается сразу на обоих датчиках.",
        hint = "Штатное табло системы",
    ) {
        send(ui, vm, Cmd.group(s.group), "Номер системы будет записан в ${ui.sensorRole}. У всех датчиков одной системы номер должен совпадать, иначе они перестанут слышать друг друга.") {
            FormStepper("Группа датчиков", s.group, 0..9999) { vm.updateSettings(s.copy(group = it)) }
        }
        val place = if (s.sensorNum == 1) " (старт)" else if (s.sensorNum == s.sensorTotal) " (финиш)" else ""
        send(ui, vm, Cmd.sensorId(s.sensorNum, s.sensorTotal), "Команда уйдёт в ${ui.sensorRole} и сделает его датчиком № ${s.sensorNum} из ${s.sensorTotal}$place. Два датчика с одним номером не работают.") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FormStepper("Номер датчика", s.sensorNum, 1..maxOf(1, s.sensorTotal)) { vm.updateSettings(s.copy(sensorNum = it)) }
                FormStepper("Всего датчиков", s.sensorTotal, 1..99) { vm.updateSettings(s.copy(sensorTotal = it, sensorNum = minOf(s.sensorNum, it))) }
            }
        }
    }

    FormSection(
        "Табло системы",
        "Штатное беспроводное табло. Все датчики должны знать, есть ли табло и где оно: если табло нет, а датчики его ждут, финиш теряется; если датчики «без табло», оно пустое. Приложение само запишет табло в стартовый датчик, ненадолго переключит мост на финишный, запишет и вернёт мост на старт — около минуты, только в покое и с телефона оператора. Пока финишный не известен, датчики не меняются. Включайте табло раньше датчиков.",
        hint = "Штатное табло системы",
    ) {
        picker("Табло", ScoreboardPlace.entries.map { it.title }, ScoreboardPlace.entries.indexOf(ScoreboardPlace.from(s.board))) {
            vm.updateSettings(s.copy(board = ScoreboardPlace.entries[it].code))
            boardAsked = true
            vm.applyScoreboard()
        }
        val onSensor = ui.sensorConfig?.board
        if (onSensor != null && onSensor != s.board) {
            note("На подключённом датчике: «${ui.sensorConfig.boardTitle ?: "b$onSensor"}», в настройке — «${ScoreboardPlace.from(s.board).title}»", RaceColors.wait, "exclamationmark.triangle.fill")
        }
        if (boardAsked) ui.banner?.let { note(it) }
        button("Настроить оба датчика") { boardAsked = true; vm.applyScoreboard() }
        button(if (ui.scanningSensors) "Ищу датчики… около 10 с" else "Найти датчики", enabled = !ui.scanningSensors && ui.linkReady && !ui.demo) { vm.scanSensors() }
        button("Поменять датчики местами", enabled = ui.startMac.isNotEmpty() || ui.finishMac.isNotEmpty()) { boardAsked = true; vm.swapSensors() }
        value("Стартовый датчик", ui.startMac.ifEmpty { "ещё не известен" }, mono = ui.startMac.isNotEmpty())
        value("Финишный датчик", ui.finishMac.ifEmpty { "ещё не известен" }, mono = ui.finishMac.isNotEmpty())
    }

    FormSection(
        "Режим работы",
        if (ui.onStartSensor) {
            "Режим задаётся на стартовом датчике, остальные переключатся сами. Ручной подрежим: каждый старт взводится командой #T. Авто: взводится сам через время показа результата."
        } else {
            "Режим меняет только СТАРТ (датчик № 1). Сейчас мост подключён к ${ui.sensorRole} — датчик ответит «Invalid action»."
        },
        footerColor = if (ui.onStartSensor) null else RaceColors.wait,
    ) {
        send(ui, vm, Cmd.mode(modeRaw)) {
            MenuPicker("Режим", TimerMode.entries.map { "${it.title} — ${it.subtitle}" }, TimerMode.entries.indexOf(mode)) { modeRaw = TimerMode.entries[it].raw }
        }
        if (mode == TimerMode.SHORT_TRACK) {
            note("Для шорт-трека датчик должен быть один: отправьте #i1-1 и задайте время показа результата (#p).", RaceColors.wait)
            button("Сделать датчик единственным (#i1-1)", enabled = ui.canSend) {
                vm.updateSettings(s.copy(sensorNum = 1, sensorTotal = 1))
                vm.sendCommand(Cmd.sensorId(1, 1))
            }
        }
        if (mode == TimerMode.SHUTTLE) {
            send(ui, vm, Cmd.segments(s.segments)) { FormStepper("Отрезков", s.segments, 1..99) { vm.updateSettings(s.copy(segments = it)) } }
        }
        send(ui, vm, Cmd.auto(s.auto)) {
            Segmented(listOf("Ручной (hand)", "Авто (auto)"), if (s.auto) "Авто (auto)" else "Ручной (hand)", fontSize = 13.sp) {
                vm.updateSettings(s.copy(auto = it == "Авто (auto)"))
            }
        }
        if (s.auto || mode == TimerMode.SHORT_TRACK) {
            send(ui, vm, Cmd.displayTime(s.displayTime)) {
                FormStepper("Показ результата", s.displayTime, 1..99, suffix = " с") { vm.updateSettings(s.copy(displayTime = it)) }
            }
        }
        if (mode == TimerMode.CLASSIC) {
            send(ui, vm, Cmd.splits(s.splits)) {
                MenuPicker("Промежуточные датчики", listOf("Время от старта", "Время отрезков"), if (s.splits) 1 else 0) { vm.updateSettings(s.copy(splits = it == 1)) }
            }
        }
    }

    FormSection(
        "Внешний сенсор (калитка, пистолет)",
        "Выберите алгоритм и нажмите самолётик — новое значение прочитается с датчика. Калитку подключают к стартовому датчику. «Контакты» — какими они бывают, пока калитка закрыта: у большинства калиток разомкнуты (#j1).",
        hint = "Стартовая калитка",
    ) {
        send(ui, vm, Cmd.sensor(s.external)) {
            Row(Modifier.fillMaxWidth().clickable { onNavigate(SettingsTopics.EXTERNAL) }, verticalAlignment = Alignment.CenterVertically) {
                Text("Алгоритм", color = RaceColors.text, fontSize = 17.sp)
                Text(
                    "${s.external}. ${ExternalSensor.options.firstOrNull { it.first == s.external }?.second.orEmpty()}",
                    color = RaceColors.secondary,
                    fontSize = 17.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f).padding(start = 12.dp, end = 6.dp),
                )
                Chevron()
            }
        }
        send(ui, vm, Cmd.contacts(s.contactsOpen)) {
            Segmented(listOf("Разомкнуты (#j1)", "Замкнуты (#j0)"), if (s.contactsOpen) "Разомкнуты (#j1)" else "Замкнуты (#j0)", fontSize = 12.sp) {
                vm.updateSettings(s.copy(contactsOpen = it.startsWith("Разомкнуты")))
            }
        }
    }

    FormSection("Лидар", "Только для версии с лидаром. Ширину ворот задавайте с запасом 40 см, максимум 999 см.") {
        toggle("У меня версия с лидаром", lidar) {
            lidar = it
            vm.saveLidar(it, width)
        }
        if (lidar) {
            send(ui, vm, Cmd.width(width)) {
                FormStepper("Ширина ворот", width, 10..999, step = 10, suffix = " см") {
                    width = it
                    vm.saveLidar(true, it)
                }
            }
        }
    }

    FormSection(footer = vm.allSettingsCommands(if (lidar) width else null).joinToString("  "), footerMono = true) {
        button("Отправить все настройки", "square.and.arrow.up.on.square", enabled = ui.canSend) { vm.sendAllSettings(if (lidar) width else null) }
        answers(ui) { !clockCommand(it) }
    }
}

/** Выбор алгоритма следующим экраном, как Picker(.navigationLink). */
@Composable
private fun ExternalTopic(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) {
    FormSection {
        ExternalSensor.options.forEach { (code, title) ->
            row {
                Row(
                    Modifier.fillMaxWidth().clickable {
                        vm.updateSettings(ui.settings.copy(external = code))
                        onBack()
                    }.formRow(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("$code. $title", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    if (ui.settings.external == code) SymbolMark("checkmark", RaceColors.accent, 18.dp)
                }
            }
        }
    }
}

// Часы и диагностика

@Composable
private fun ServiceTopic(ui: UiState, vm: ConsoleViewModel) {
    SensorHeader(ui, vm, "Команды на этом экране уходят только на этот датчик.")

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000 - now % 1_000)
        }
    }
    FormSection(
        "Дата и время",
        if (ui.onStartSensor) {
            "Время ставится на стартовом датчике. Сразу после этого приложение само запускает сверку (#T), чтобы время получил и финиш, и через несколько секунд делает сброс (#c). На экране датчика при включении видно дату и время."
        } else {
            "Дату и время принимает только СТАРТ (датчик № 1). Сейчас мост подключён к ${ui.sensorRole} — подключите его к старту."
        },
        footerColor = if (ui.onStartSensor) null else RaceColors.wait,
    ) {
        row {
            Box(Modifier.formRow(), contentAlignment = Alignment.CenterStart) { Text(
                SimpleDateFormat("d MMMM yyyy 'г.', HH:mm:ss", Locale("ru")).format(Date(now)),
                color = RaceColors.text,
                fontSize = 17.sp,
                style = TextStyle(fontFeatureSettings = RaceType.TABULAR),
            ) }
        }
        button("Установить дату и время телефона", "clock.arrow.circlepath", enabled = ui.canSend && ui.onStartSensor && !ui.clockBusy) { vm.sendClock() }
        answers(ui, 2) { clockCommand(it) }
    }

    var ppm by remember { mutableStateOf(vm.pref("clock.ppm").toDoubleOrNull() ?: 0.0) }
    fun plain(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else v.toString()
    var text by remember { mutableStateOf(plain(ppm)) }
    FormSection(
        "Точность времени",
        "Замер 26.11: датчик считает на 0,27 % длиннее (2680 млн⁻¹) — на 30–40 с это 0,08–0,11 с, у всех одинаково. Места почти не меняются: лишь примерно одна пара из 370, различавшаяся на 0,01 с, после поправки совпадает по сотым и делит место. Поправка меняет только показ и протоколы; строка датчика хранится как есть, выключить можно в любой момент. Резервное время телефона пишется всегда: если оно расходится с датчиком больше чем на 1,5 с, у результата появляется отметка «Проверить».",
    ) {
        toggle("Поправка хода часов датчика", ppm != 0.0) {
            ppm = if (it) 2680.0 else 0.0
            text = plain(ppm)
            vm.setClockPpm(ppm.toString())
        }
        if (ppm != 0.0) {
            row {
                Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Датчик спешит на", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    BasicTextField(
                        value = text,
                        onValueChange = { raw ->
                            text = raw
                            // Не больше ±2 %, как ClockCorrection.clamped на iPhone; ноль и пустое поле не выключают поправку при наборе.
                            raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it != 0.0 }?.coerceIn(-20_000.0, 20_000.0)?.let {
                                ppm = it
                                vm.setClockPpm(it.toString())
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = TextStyle(fontFamily = RaceFonts.text, color = RaceColors.text, fontSize = 17.sp, textAlign = TextAlign.End),
                        cursorBrush = SolidColor(RaceColors.accent),
                        modifier = Modifier.width(90.dp),
                    )
                    Text(" млн⁻¹", color = RaceColors.secondary, fontSize = 17.sp)
                }
            }
            note("30,00 с датчика → ${TimeFormat.format(ClockCorrection.apply(30.0, ppm))} с")
        }
    }

    FormSection(
        "Диагностика",
        "Ответ датчика появляется здесь же. Аккумулятор: ≥3,6 В — заряжен, ≤3,3 В — зарядить. Радио между датчиками программа проверяет сама — результат в «Проверке готовности».",
    ) {
        button("Напряжение аккумулятора (#e)", "battery.75", enabled = ui.canSend) { vm.sendCommand(Cmd.battery) }
        button("Версия прошивки (#v)", "info.circle", enabled = ui.canSend) { vm.sendCommand(Cmd.version) }
        button("Все настройки датчика (?z)", "list.bullet.rectangle", enabled = ui.canSend) { vm.sendCommand(Cmd.query) }
        answers(ui) { !clockCommand(it) }
    }

    FormSection("Отчёты о сбоях", CrashReports.FOOTER) {
        toggle("Отправлять отчёты о сбоях", ui.crashReports, "ladybug") { vm.setCrashReports(it) }
        button(if (ui.crashTestSent) "Тестовый отчёт отправлен" else "Отправить тестовый отчёт", "paperplane", enabled = ui.crashReports) { vm.sendCrashTest() }
    }
}

// Мост и связь

@Composable
private fun LinkTopic(ui: UiState, vm: ConsoleViewModel) {
    FormSection {
        row {
            Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                Text("Связь сейчас", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                StatusBadge(ui)
            }
        }
    }

    var owner by remember { mutableStateOf(vm.ownerPassword()) }
    var rememberOwner by remember { mutableStateOf(owner.isNotEmpty()) }
    FormSection(
        "Пароль моста ESP32",
        "Без пароля к мосту может подключиться любой телефон рядом и, например, сбросить результаты. Установите пароль на мосту (не короче 6 символов), он сохранится и в приложении. Если пароль на мосту уже есть, введите его и нажмите «Запомнить». Снять пароль с моста можно только с компьютера по USB-кабелю. Системный пароль приложение запоминает, только если включить переключатель.",
        hint = "Установите пароль",
    ) {
        field("Пароль моста", ui.password, password = true) { vm.setPassword(it) }
        button("Запомнить пароль в приложении") { vm.login() }
        if (ui.linkReady && !ui.demo && ui.password.isNotEmpty()) {
            field("Системный пароль владельца", owner, password = true) { owner = it }
            toggle("Запомнить системный пароль на этом телефоне", rememberOwner) {
                rememberOwner = it
                if (!it) vm.setOwnerPassword("")
            }
            button("Установить этот пароль на мосту", enabled = !ui.authFailed && ui.password.trim().length >= 6 && ui.passwordChange != ru.fotofinish.splittime.protocol.PasswordChange.Sending) {
                vm.setOwnerPassword(if (rememberOwner) owner.trim() else "")
                vm.setBridgePassword(owner)
            }
            when (val change = ui.passwordChange) {
                ru.fotofinish.splittime.protocol.PasswordChange.Sending -> note("Мост меняет пароль…")
                ru.fotofinish.splittime.protocol.PasswordChange.Done -> note("Пароль на мосту изменён и запомнен в приложении.", RaceColors.best)
                ru.fotofinish.splittime.protocol.PasswordChange.LinkLost -> note("Связь прервалась, мост мог успеть сменить пароль. Если он не примет старый, введите новый и нажмите «Запомнить пароль в приложении».", RaceColors.wait)
                is ru.fotofinish.splittime.protocol.PasswordChange.Refused -> note("Мост отказал: ${change.why}", RaceColors.wait)
                null -> Unit
            }
        }
        if (ui.authFailed) note("Мост не принял пароль", RaceColors.worst)
    }

    FormSection("Связь", "Serial Bluetooth Terminal по умолчанию отправляет CR+LF. Если датчик не реагирует на команды, попробуйте другой вариант.") {
        picker("Конец строки", LineEnding.entries.map { it.title }, LineEnding.entries.indexOf(ui.lineEnding)) { vm.setLineEnding(LineEnding.entries[it]) }
        toggle("Автоподключение к последнему датчику", ui.autoReconnect) { vm.setAutoReconnect(it) }
    }
}
