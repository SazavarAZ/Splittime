package ru.fotofinish.splittime.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.fotofinish.splittime.protocol.BridgeSensorState
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.DEFAULT_HOST
import ru.fotofinish.splittime.protocol.ScoreboardPlace
import ru.fotofinish.splittime.protocol.SensorAddresses
import ru.fotofinish.splittime.protocol.TerminalBook
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Разрешения поиска: с Android 12 — только Bluetooth, раньше система требовала геопозицию. */
private val blePermissions: Array<String> =
    if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

/** «Датчик» — экран ConnectView с iPhone: те же разделы, порядок и подписи. */
@Composable
internal fun ConnectPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val link = ui.link
    val context = LocalContext.current
    fun allowed() = blePermissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var permitted by remember { mutableStateOf(allowed()) }
    var bluetoothOn by remember { mutableStateOf(vm.bluetoothOn()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permitted = allowed() }

    // Как iOS bluetoothState: включили Bluetooth или дали разрешение — поиск начинается сам.
    LaunchedEffect(Unit) {
        while (true) {
            bluetoothOn = vm.bluetoothOn()
            permitted = allowed()
            delay(1_000)
        }
    }
    LaunchedEffect(link.wifi, bluetoothOn, permitted) {
        if (!link.wifi && bluetoothOn && permitted && !ui.demo) vm.discoverBle()
    }
    DisposableEffect(link.wifi) {
        if (link.wifi) vm.browseBridges()
        onDispose { if (link.wifi) vm.stopBrowse() else vm.stopDiscoverBle() }
    }

    Column(Modifier.fillMaxSize()) {
        InlineBar("Датчик", onBack = onBack) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BarCircleButton("terminal", { onNavigate("terminal") }, RaceColors.accent)
                StatusBadge(ui)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).readable().padding(top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            LinkStatus(ui, vm)
            FormSection(
                footer = if (link.wifi) {
                    "Wi-Fi — для большой дальности. В прошивке моста должно быть LINK_WIFI 1."
                } else {
                    "Bluetooth — проще всего, дальность 40–70 м. В прошивке моста должно быть LINK_WIFI 0."
                },
            ) {
                segmented(listOf("Bluetooth", "Wi-Fi"), if (link.wifi) "Wi-Fi" else "Bluetooth") {
                    vm.chooseLink(it == "Wi-Fi")
                    if (it == "Bluetooth" && !permitted) ask.launch(blePermissions)
                }
            }
            if (link.wifi && !link.ready) WifiBridge(ui, vm)
            if (!link.wifi) {
                val warning = when {
                    !vm.bluetoothSupported() -> "Это устройство не поддерживает Bluetooth LE. Включите демо-режим."
                    !permitted -> "Нет доступа к Bluetooth. Нажмите «Разрешить» или включите его: Настройки → Приложения → СплитТайм → Разрешения."
                    !bluetoothOn -> "Bluetooth выключен. Включите его в шторке или в Настройках."
                    else -> null
                }
                if (warning != null) {
                    FormSection {
                        note(warning, RaceColors.wait, "exclamationmark.triangle.fill")
                        if (!permitted && vm.bluetoothSupported()) button("Разрешить") { ask.launch(blePermissions) }
                    }
                }
            }
            if (link.isBridge && link.ready && !ui.demo) {
                BridgePart(ui, vm, onNavigate)
                BridgeJournal(ui, vm)
            }
            if (!link.wifi) BleDevices(ui, vm, canScan = bluetoothOn && permitted)
            FormSection(footer = "Позволяет посмотреть приложение без датчика: ответы имитируются.") {
                toggle("Демо-режим (без датчика)", ui.demo) { vm.setDemo(it) }
            }
            FormSection("Важно") {
                note("Штатный модуль датчика HC-06 (PIN 1234) — классический Bluetooth, напрямую приложение к нему не подключается. Поэтому телефон подключается к мосту ESP32, а мост — к датчику. С мостом телефон связывается по Bluetooth (до 40–70 м) или по Wi-Fi (дальше, особенно с внешней антенной или уличной точкой доступа).")
            }
        }
    }
}

@Composable
private fun LinkStatus(ui: UiState, vm: ConsoleViewModel) {
    val link = ui.link
    val connecting = !ui.demo && link.phase == "connecting"
    val ready = !ui.demo && link.ready
    val (symbol, tint) = when {
        ui.demo -> "play.circle.fill" to RaceColors.wait
        ready -> "checkmark.circle.fill" to RaceColors.best
        connecting -> "antenna.radiowaves.left.and.right" to RaceColors.wait
        else -> "xmark.circle" to RaceColors.secondary
    }
    FormSection {
        row {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { SymbolMark(symbol, tint, 28.dp) }
                Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        when {
                            ui.demo -> "Демо-режим"
                            ready -> "Подключено: ${link.name}"
                            connecting -> "Подключение к ${link.name}…"
                            else -> "Не подключено"
                        },
                        color = RaceColors.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (connecting) Text("Включите датчик и держите его рядом", color = RaceColors.secondary, fontSize = 12.sp)
                }
                if (connecting) Spinner()
            }
        }
        if (ready) {
            button("Отключиться", color = RaceColors.worst) { vm.disconnect() }
            button("Забыть датчик") { vm.forgetDevice() }
        } else if (connecting) {
            button("Отменить", color = RaceColors.worst) { vm.disconnect() }
        }
    }
}

@Composable
private fun WifiBridge(ui: UiState, vm: ConsoleViewModel) {
    var host by remember { mutableStateOf(ui.hostText) }
    FormSection(
        "Мост по Wi-Fi",
        "Если мост подключён к роутеру или уличной точке доступа, подключите телефон к той же сети: мост появится в списке «Найден в сети», или введите его адрес (команда @wifi в терминале покажет его).",
    ) {
        row {
            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WifiStep("wifi", "1. Подключите телефон к сети моста")
                Text(
                    "Настройки → Wi-Fi → «SplitTimeSBL», пароль «skiliberty» (если не меняли). Телефон предупредит, что в сети нет интернета, — это нормально.",
                    color = RaceColors.secondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                WifiStep("arrow.right.circle", "2. Вернитесь сюда и нажмите «Подключиться»")
            }
        }
        row {
            Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                Text("Адрес", color = RaceColors.text, fontSize = 17.sp)
                BasicTextField(
                    value = host,
                    onValueChange = { host = it.trim() },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = RaceColors.text, fontSize = 17.sp, textAlign = TextAlign.End),
                    cursorBrush = SolidColor(RaceColors.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterEnd) {
                            if (host.isEmpty()) Text(DEFAULT_HOST, color = RaceColors.text.copy(alpha = 0.3f), fontSize = 17.sp, fontFamily = FontFamily.Monospace)
                            inner()
                        }
                    },
                )
            }
        }
        button("Подключиться по Wi-Fi", "link", busy = !ui.demo && ui.link.phase == "connecting") {
            vm.setHost(host.ifEmpty { DEFAULT_HOST })
            vm.connectWifi()
        }
        ui.foundBridges.forEach { name ->
            button("Найден в сети: $name", "antenna.radiowaves.left.and.right") { vm.useFoundBridge(name) }
        }
    }
}

@Composable
private fun WifiStep(symbol: String, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FormIcon(symbol)
        Text(title, color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** BridgeSection: состояние моста и выбор датчика. */
@Composable
private fun BridgePart(ui: UiState, vm: ConsoleViewModel, onNavigate: (String) -> Unit) {
    val state = ui.link.bridge
    val searching = state is BridgeSensorState.Connecting || state is BridgeSensorState.Disconnected
    FormSection(
        "Мост ESP32",
        "Подключайте мост к СТАРТУ (датчик № 1): только он принимает «старт готов» (#T), режим и время, и по радио он получает время финиша. Если датчиков несколько, у всех модуль называется HC-06: найдите их и выберите по адресу — мост запомнит выбор. Какой датчик подключён, видно в карточке выше. Мост кладите в 1–3 м от датчика.",
    ) {
        row {
            Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                FormIcon(
                    if (state.isConnected) "link.circle.fill" else if (searching) "arrow.triangle.2.circlepath.circle" else "link.badge.plus",
                    if (state.isConnected) RaceColors.best else RaceColors.wait,
                )
                Text(state.title, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (searching) Spinner()
            }
        }
        if (state.isConnected) row { ConnectedSensorCard(ui) { vm.sendCommand(Cmd.query) } }
        row {
            Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                FormIcon("battery.75")
                Text("Заряд моста", color = RaceColors.text, fontSize = 17.sp)
                Text(
                    ui.battery ?: "нет данных (питание от USB)",
                    color = if (ui.batteryLow) RaceColors.worst else RaceColors.secondary,
                    fontSize = 15.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
            }
        }
        if (ui.bridgePhones > 1) {
            row {
                Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                    FormIcon(if (ui.observer) "eye" else "hand.point.up.left.fill")
                    Text(if (ui.observer) "Вы наблюдатель" else "Вы оператор", color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text("телефонов на мосту: ${ui.bridgePhones}", color = RaceColors.secondary, fontSize = 13.sp)
                }
            }
            if (ui.observer) {
                button("Стать оператором") { vm.becomeOperator() }
                note("Команды датчику (старт, сброс, режим) отправляет только оператор. Результаты видят все.")
            }
        }
        // Поиск занял бы Bluetooth моста и оборвал связь с датчиком: сначала «Отключить мост от датчика».
        button("Найти датчики рядом", "magnifyingglass", enabled = !ui.scanningSensors && !state.isConnected, busy = ui.scanningSensors) { vm.scanSensors() }
        if (state.isConnected) note("Поиск доступен, когда мост отключён от датчика: он прервал бы идущую гонку.")
        ui.link.devices.forEach { device ->
            row {
                val role = SensorAddresses.name(device.mac, ui.startMac, ui.finishMac)
                DeviceRow(if ("·" in role) role else device.name, device.mac, device.rssi) { vm.connectSensor(device.mac) }
            }
        }
        when {
            state.isConnected -> button("Отключить мост от датчика", color = RaceColors.worst) { vm.disconnectSensor() }
            searching -> button("Остановить поиск датчика") { vm.disconnectSensor() }
            state is BridgeSensorState.Paused -> button("Подключить снова") { vm.reconnectSensor() }
        }
        val target = state.targetOrNull
        if (target != null && target != "HC-06") button("Забыть выбранный датчик", color = RaceColors.secondary) { vm.sendCommand("@forget") }
        if (ui.authFailed) {
            row {
                Row(Modifier.fillMaxWidth().clickable { onNavigate("link") }.formRow(), verticalAlignment = Alignment.CenterVertically) {
                    FormIcon("lock.fill", RaceColors.worst)
                    Text(
                        "Мост защищён паролем. Введите его: «Настройки» → «Мост и связь».",
                        color = RaceColors.worst,
                        fontSize = 17.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Chevron()
                }
            }
        }
    }
}

/** BridgeLogSection: журнал во флеш-памяти моста. */
@Composable
private fun BridgeJournal(ui: UiState, vm: ConsoleViewModel) {
    val link = ui.link
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    FormSection(
        "Журнал результатов на мосту",
        "Мост записывает каждый ответ датчика во флеш-память, даже когда телефона нет рядом, и хранит его после выключения питания. При подключении приложение само забирает пропущенные результаты; уже полученные не повторяются. Результаты из журнала помечены «С моста».",
    ) {
        row {
            Row(Modifier.fillMaxWidth().formRow(), verticalAlignment = Alignment.CenterVertically) {
                FormIcon("externaldrive.fill")
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (link.logKnown) "Записей в журнале: ${link.logLast}" else "Журнал моста", color = RaceColors.text, fontSize = 17.sp)
                    Text(
                        if (link.logKnown) {
                            "Занято ${Formatter.formatShortFileSize(context, link.logUsed.toLong())} из ${Formatter.formatShortFileSize(context, link.logTotal.toLong())}"
                        } else {
                            "Нужна прошивка моста с журналом результатов"
                        },
                        color = RaceColors.secondary,
                        fontSize = 12.sp,
                    )
                }
                if (ui.journalSyncing) Spinner()
            }
        }
        if (link.logReceived > 0 && !ui.journalSyncing) {
            note("Последняя загрузка: записей ${link.logReceived}, новых результатов ${link.logImported}", symbol = "checkmark.circle")
        }
        button("Загрузить пропущенные результаты", "arrow.down.circle", enabled = !ui.journalSyncing) { vm.loadJournal(false) }
        button("Загрузить всю историю с моста", "clock.arrow.circlepath", enabled = !ui.journalSyncing) { vm.loadJournal(true) }
        button("Очистить журнал на мосту", color = RaceColors.worst, enabled = !ui.journalSyncing) { confirm = true }
    }
    if (confirm) {
        RaceAlert(
            onDismissRequest = { confirm = false },
            title = { Text("Очистить журнал на мосту?", color = RaceColors.text) },
            text = { Text("Записи на мосту будут удалены. Результаты, уже загруженные в приложение, останутся.", color = RaceColors.secondary) },
            confirmButton = { TextButton(onClick = { confirm = false; vm.clearBridgeJournal() }) { Text("Очистить", color = RaceColors.worst) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
}

@Composable
private fun BleDevices(ui: UiState, vm: ConsoleViewModel, canScan: Boolean) {
    val link = ui.link
    var unnamed by remember { mutableStateOf(false) }
    val shown = if (unnamed) link.bleDevices else link.bleDevices.filter { it.name != null }
    FormSection(
        "Найденные устройства",
        "Перед подключением включите датчик (клавиша 1/0). Индикатор Bluetooth часто мигает — ждёт подключения, светится постоянно — подключён.",
        headerTrailing = {
            if (link.bleScanning) {
                Spinner()
            } else {
                val on = canScan && link.phase == "off"
                Text(
                    "Искать",
                    color = RaceColors.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.alpha(if (on) 1f else 0.4f).clickable(enabled = on) { vm.discoverBle() }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        },
    ) {
        shown.forEach { device ->
            row {
                DeviceRow(device.name ?: "Без имени", device.address, device.rssi, star = device.address == link.bleLast) {
                    vm.connectBleDevice(device.address, device.name)
                }
            }
        }
        if (shown.isEmpty()) {
            row {
                Box(Modifier.fillMaxWidth().formRow(), contentAlignment = Alignment.CenterStart) {
                    Text(if (link.bleScanning) "Поиск устройств…" else "Устройства не найдены", color = RaceColors.secondary, fontSize = 17.sp)
                }
            }
        }
        toggle("Показывать устройства без имени", unnamed) { unnamed = it }
    }
}

@Composable
private fun DeviceRow(title: String, address: String, rssi: Int, star: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).formRow(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(address, color = RaceColors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        SignalBars(rssi)
        if (star) SymbolMark("star.fill", RaceColors.wait, 14.dp)
    }
}

/** Четыре столбика, пороги как на iPhone: −60, −70, −80. */
@Composable
private fun SignalBars(rssi: Int) {
    val level = when {
        rssi >= -60 -> 4
        rssi >= -70 -> 3
        rssi >= -80 -> 2
        else -> 1
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        (1..4).forEach { i ->
            Box(
                Modifier.size(4.dp, (4 + i * 3).dp)
                    .background(if (i <= level) RaceColors.accent else RaceColors.secondary.copy(alpha = 0.3f), RoundedCornerShape(1.dp)),
            )
        }
    }
}

// Терминал

/** «Терминал» — TerminalView с iPhone: журнал со временем, лента команд, поле ввода внизу. */
@Composable
internal fun TerminalPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.ROOT) }
    val bridgeReady = ui.link.isBridge && ui.link.ready && !ui.demo
    fun sendInput() {
        val text = input.trim()
        if (text.isEmpty()) return
        vm.sendCommand(if (text.startsWith("#") || text.startsWith("@")) text else "#$text")
        input = ""
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        InlineBar("Терминал", onBack = onBack) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box {
                    BarCircleButton("ellipsis", { menu = true }, RaceColors.accent)
                    DropdownMenu(menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(26.dp), containerColor = RaceColors.cardHi) {
                        DropdownMenuItem(
                            enabled = ui.log.isNotEmpty(),
                            text = { Text("Поделиться журналом", color = RaceColors.text, fontSize = 17.sp) },
                            leadingIcon = { SymbolMark("square.and.arrow.up", RaceColors.text, 20.dp) },
                            onClick = {
                                menu = false
                                val lines = ui.log.mapIndexed { i, line -> ui.link.logTimes.getOrNull(i)?.let { clock.format(Date(it)) + " " }.orEmpty() + line }
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, lines.asReversed().joinToString("\n"))
                                }
                                context.startActivity(Intent.createChooser(send, "Терминал"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Очистить", color = RaceColors.worst, fontSize = 17.sp) },
                            leadingIcon = { SymbolMark("trash", RaceColors.worst, 20.dp) },
                            onClick = {
                                menu = false
                                vm.clearLog()
                            },
                        )
                    }
                }
                StatusBadge(ui)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ui.log.isEmpty()) {
                Text(TerminalBook.EMPTY, color = RaceColors.secondary, fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(24.dp))
            } else {
                // Новая строка — внизу. Без ключей список сам держится за последнюю.
                LazyColumn(
                    Modifier.fillMaxSize(),
                    reverseLayout = true,
                    verticalArrangement = Arrangement.Top,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    itemsIndexed(ui.log) { index, line -> LogRow(line, ui.link.logTimes.getOrNull(index)?.let { clock.format(Date(it)) }.orEmpty()) }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TerminalBook.boards.forEach { place ->
                val title = when (place) {
                    ScoreboardPlace.NONE -> "Нет табло"
                    ScoreboardPlace.FINISH -> "Табло финиш"
                    else -> "Табло старт"
                }
                TerminalKey(title, enabled = bridgeReady, prominent = true) {
                    vm.updateSettings(ui.settings.copy(board = place.code))
                    vm.applyScoreboard()
                }
            }
            TerminalBook.quick.forEach { command ->
                TerminalKey(command, enabled = if (command.startsWith("@")) bridgeReady else ui.canSend) { vm.sendCommand(command) }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = RaceColors.text, fontSize = 17.sp),
                cursorBrush = SolidColor(RaceColors.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(onSend = { sendInput() }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box(
                        Modifier.background(RaceColors.text.copy(alpha = 0.08f), RoundedCornerShape(8.dp)).heightIn(min = 40.dp).padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (input.isEmpty()) Text(TerminalBook.PLACEHOLDER, color = RaceColors.text.copy(alpha = 0.3f), fontSize = 15.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                        inner()
                    }
                },
            )
            val on = input.isNotBlank()
            Box(
                Modifier.size(44.dp).alpha(if (on) 1f else 0.4f).clip(CircleShape).clickable(enabled = on, onClick = ::sendInput),
                contentAlignment = Alignment.Center,
            ) { SymbolMark("arrow.up.circle.fill", RaceColors.accent, 30.dp) }
        }
    }
}

@Composable
private fun TerminalKey(title: String, enabled: Boolean, prominent: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(if (prominent) RaceColors.accent else RaceColors.accent.copy(alpha = 0.18f))
            .clickable(enabled = enabled, onClick = onClick)
            .height(36.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title,
            color = if (prominent) Color.White else RaceColors.accent,
            fontSize = 16.sp,
            fontFamily = if (prominent) RaceFonts.text else FontFamily.Monospace,
        )
    }
}

@Composable
private fun LogRow(line: String, time: String) {
    val sent = line.startsWith("→ ")
    val received = line.startsWith("← ")
    val color = if (sent) RaceColors.accent else if (received) RaceColors.text else RaceColors.secondary
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(time, color = RaceColors.text.copy(alpha = 0.3f), fontSize = 11.sp, modifier = Modifier.alignByBaseline())
        Text(if (sent) "→" else if (received) "←" else "•", color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alignByBaseline())
        SelectionContainer(Modifier.weight(1f).alignByBaseline()) {
            Text(if (sent || received) line.drop(2) else line, color = color, fontSize = 16.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
