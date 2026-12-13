package ru.fotofinish.splittime.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.FinishClip
import ru.fotofinish.splittime.protocol.ResultIds
import ru.fotofinish.splittime.protocol.CheckState
import ru.fotofinish.splittime.protocol.AttemptSeries
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.ResultsBoard
import ru.fotofinish.splittime.protocol.WeatherNow
import ru.fotofinish.splittime.protocol.DataBackup
import androidx.activity.compose.BackHandler
import ru.fotofinish.splittime.protocol.AthleteSearch
import ru.fotofinish.splittime.protocol.CrashReports
import ru.fotofinish.splittime.protocol.GuideBook
import ru.fotofinish.splittime.protocol.ReceiptRibbon
import ru.fotofinish.splittime.protocol.YandexDiskApi
import ru.fotofinish.splittime.protocol.ModeInfo
import ru.fotofinish.splittime.protocol.MoreBack
import ru.fotofinish.splittime.protocol.HubMenu
import ru.fotofinish.splittime.protocol.MoreMenu
import ru.fotofinish.splittime.protocol.SettingsMenu
import ru.fotofinish.splittime.protocol.StartTools
import ru.fotofinish.splittime.protocol.LineEnding
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.countsOnBoard
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.ReadinessCheck
import ru.fotofinish.splittime.protocol.SensorSettings
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.TimeFormat

@Composable
fun SplitTimeApp(vm: ConsoleViewModel = viewModel()) {
    val ui = vm.state.value
    val systemDark = isSystemInDarkTheme()
    SideEffect { RaceColors.systemInDark = systemDark }
    val activity = androidx.compose.ui.platform.LocalContext.current as? ru.fotofinish.splittime.MainActivity
    DisposableEffect(activity) {
        activity?.onVolumeKey = { up -> vm.onVolume(up) }
        onDispose { activity?.onVolumeKey = null }
    }
    var tab by remember { mutableIntStateOf(0) }
    var openSetup by remember { mutableStateOf(false) }
    var morePending by remember { mutableStateOf<List<String>?>(null) }
    var athletePending by remember { mutableStateOf<String?>(null) }
    var splash by remember { mutableStateOf(true) }
    var onboard by remember { mutableStateOf(vm.onboardingPending()) }
    if (splash) {
        SplashGate(ui.bridgeTitle) { splash = false }
        return
    }
    if (onboard) {
        OnboardingCover(
            onSkip = {
                vm.finishOnboarding()
                onboard = false
            },
            onConnect = {
                vm.finishOnboarding()
                onboard = false
                tab = JudgeTab.MORE.ordinal
                morePending = listOf("wizard")
            },
            onLater = {
                vm.finishOnboarding()
                onboard = false
            },
        )
        return
    }
    val tabs = JudgeTab.entries
    Scaffold(
        containerColor = RaceColors.background,
        bottomBar = {
            Column {
                Box(Modifier.fillMaxWidth().height(1.dp).background(RaceColors.text.copy(alpha = 0.08f)))
                NavigationBar(containerColor = RaceColors.card) {
                    tabs.forEachIndexed { i, item ->
                        val selected = tab == i
                        NavigationBarItem(
                            selected = selected,
                            onClick = { tab = i },
                            label = {
                                Text(item.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            },
                            icon = {
                                Icon(
                                    item.icon(),
                                    contentDescription = item.title,
                                    modifier = Modifier.size(24.dp),
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = RaceColors.accent,
                                selectedTextColor = RaceColors.accent,
                                unselectedIconColor = RaceColors.secondary,
                                unselectedTextColor = RaceColors.secondary,
                                indicatorColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            when (tabs[tab]) {
                JudgeTab.TRAIN -> TrainingScreen(
                    ui,
                    vm,
                    openSetup,
                    onSetupConsumed = { openSetup = false },
                    onOpenParents = {
                        tab = JudgeTab.MORE.ordinal
                        morePending = listOf("parents-qr")
                    },
                    onOpenRoster = {
                        tab = JudgeTab.ATHLETES.ordinal
                        athletePending = "today"
                    },
                )
                JudgeTab.PROTOCOL -> ProtocolScreen(ui, vm)
                JudgeTab.ATHLETES -> AthletesScreen(ui, vm, athletePending) { athletePending = null }
                JudgeTab.MORE -> MoreTabScreen(
                    ui,
                    vm,
                    onAthletes = {
                        tab = JudgeTab.ATHLETES.ordinal
                        athletePending = "today"
                    },
                    onTraining = {
                        tab = JudgeTab.TRAIN.ordinal
                        openSetup = true
                    },
                    onShowTraining = { tab = JudgeTab.TRAIN.ordinal },
                    pending = morePending,
                    onPendingConsumed = { morePending = null },
                )
            }
        }
    }
    if (ui.overrideBib != null) {
        AlertDialog(
            onDismissRequest = vm::dismissOverride,
            containerColor = RaceColors.card,
            title = { Text("На трассе № ${Cmd.pad(ui.overrideBib, 3)}", color = RaceColors.text) },
            text = { Text("Новый старт сбросит его время на датчике. В лыжах датчик ведёт одного спортсмена.", color = RaceColors.secondary) },
            confirmButton = { TextButton(onClick = vm::confirmOverride) { Text("Стартовать всё равно", color = RaceColors.worst) } },
            dismissButton = { TextButton(onClick = vm::dismissOverride) { Text("Не надо", color = RaceColors.text) } },
        )
    }
    if (ui.editAsk != null) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = RaceColors.card,
            title = { Text("Правки с финиша", color = RaceColors.text) },
            text = {
                Text(
                    "Телефон «${ui.editAsk}» просит право править протокол: менять номер, ставить DNF и DSQ. Разрешение запоминается.",
                    color = RaceColors.secondary,
                )
            },
            confirmButton = { TextButton(onClick = { vm.answerEdit(true) }) { Text("Разрешить", color = RaceColors.best) } },
            dismissButton = { TextButton(onClick = { vm.answerEdit(false) }) { Text("Не разрешать", color = RaceColors.worst) } },
        )
    }
    if (ui.dnfBib != null) {
        AlertDialog(
            onDismissRequest = vm::dismissDnf,
            containerColor = RaceColors.card,
            title = { Text("№ ${Cmd.pad(ui.dnfBib, 3)} — сошёл или не стартовал?", color = RaceColors.text) },
            confirmButton = { TextButton(onClick = vm::confirmDnf) { Text("Записать DNF", color = RaceColors.worst) } },
            dismissButton = { TextButton(onClick = vm::didNotStart) { Text("Не стартовал — убрать без результата", color = RaceColors.text) } },
        )
    }
    if (ui.operatorAsk != null) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = RaceColors.card,
            title = { Text("Роль оператора", color = RaceColors.text) },
            text = { Text("Телефон ${ui.operatorAsk} просит право командовать датчиком.", color = RaceColors.secondary) },
            confirmButton = { TextButton(onClick = { vm.answerOperator(true) }) { Text("Отдать роль", color = RaceColors.wait) } },
            dismissButton = { TextButton(onClick = { vm.answerOperator(false) }) { Text("Оставить себе", color = RaceColors.text) } },
        )
    }
    if (ui.summary != null) {
        val summary = ui.summary
        val context = androidx.compose.ui.platform.LocalContext.current
        AlertDialog(
            onDismissRequest = vm::dismissSummary,
            containerColor = RaceColors.card,
            title = { Text("Итог тренировки", color = RaceColors.text) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    val best = summary.rows.firstOrNull { it.best != null }
                    if (best != null) {
                        Text("Лучшее время", color = RaceColors.secondary, fontSize = 12.sp)
                        Text(ru.fotofinish.splittime.protocol.TrainingSummaryPage.ruSeconds(best.best!!), color = RaceColors.best, fontSize = 36.sp, fontWeight = FontWeight.Black)
                        Text(best.label, color = RaceColors.text)
                    }
                    summary.rows.forEachIndexed { index, row ->
                        val time = row.best?.let { ru.fotofinish.splittime.protocol.TrainingSummaryPage.ruSeconds(it) } ?: "—"
                        Text("${index + 1}. ${row.label} — $time (${row.progressText})", color = RaceColors.text, fontSize = 14.sp)
                    }
                    if (summary.filePath.isNotEmpty()) {
                        Text(summary.filePath, color = RaceColors.secondary, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Column {
                    TextButton(onClick = {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, summary.shareText)
                        }
                        context.startActivity(android.content.Intent.createChooser(send, "Отправить родителям"))
                    }) { Text("Отправить родителям", color = RaceColors.accent) }
                    TextButton(onClick = {
                        val link = summary.shareText.lineSequence().lastOrNull { it.startsWith("http") }.orEmpty()
                            .ifBlank { ui.shareUrl }
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, link.ifBlank { "Ссылка появится после публикации страницы" })
                        }
                        context.startActivity(android.content.Intent.createChooser(send, "Ссылка на результаты"))
                    }) { Text("Ссылка", color = RaceColors.accent) }
                    TextButton(onClick = { vm.exportShare("pdf") }) { Text("PDF", color = RaceColors.accent) }
                    TextButton(onClick = {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, vm.protocolCsv())
                        }
                        context.startActivity(android.content.Intent.createChooser(send, "CSV"))
                    }) { Text("CSV", color = RaceColors.accent) }
                }
            },
            dismissButton = { TextButton(onClick = vm::dismissSummary) { Text("Готово", color = RaceColors.text) } },
        )
    }
    if (ui.federation != null) {
        AlertDialog(
            onDismissRequest = vm::hideFederation,
            containerColor = RaceColors.card,
            title = { Text("Протокол FIS", color = RaceColors.text) },
            text = { Text(ui.federation, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
            confirmButton = { TextButton(onClick = vm::hideFederation) { Text("Закрыть", color = RaceColors.text) } },
        )
    }
}

@Composable
private fun TrainingScreen(
    ui: UiState,
    vm: ConsoleViewModel,
    openSetup: Boolean = false,
    onSetupConsumed: () -> Unit = {},
    onOpenParents: () -> Unit = {},
    onOpenRoster: () -> Unit = {},
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var tool by remember { mutableStateOf("") }
    var pendingTool by remember { mutableStateOf("") }
    var showKeypad by remember { mutableStateOf(false) }
    var toolNote by remember { mutableStateOf("") }
    var sensorNote by remember { mutableStateOf("") }
    var gloveMore by remember { mutableStateOf(false) }
    val cameraContext = androidx.compose.ui.platform.LocalContext.current
    val cameraPermit = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok ->
        tool = if (ok) pendingTool else ""
        if (!ok) toolNote = "Камера не разрешена"
        pendingTool = ""
    }
    fun openTool(which: String) {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            cameraContext,
            android.Manifest.permission.CAMERA,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            tool = which
            toolNote = ""
        } else {
            pendingTool = which
            cameraPermit.launch(android.Manifest.permission.CAMERA)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(100)
            now = System.currentTimeMillis()
        }
    }
    val notesPermit = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(ui.liveBoard) {
        if (ui.liveBoard && android.os.Build.VERSION.SDK_INT >= 33) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                cameraContext,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) notesPermit.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    var trainStack by remember { mutableStateOf(listOf<String>()) }
    LaunchedEffect(openSetup) {
        if (openSetup) {
            trainStack = listOf("setup")
            onSetupConsumed()
        }
    }
    if (ui.readinessOpen) {
        ReadinessPage(ui, vm)
        return
    }
    val trainTop = trainStack.lastOrNull()
    BackHandler(enabled = trainTop != null) { trainStack = trainStack.dropLast(1) }
    if (trainTop == "modes" || RaceVariant.entries.any { it.storage == trainTop }) {
        ModeFlow(trainTop, ui, vm, onBack = { trainStack = trainStack.dropLast(1) }, onOpen = { trainStack = trainStack + it }) {
            trainStack = emptyList()
        }
        return
    }
    if (trainTop == "board") {
        ScoreboardPage(ui) { trainStack = trainStack.dropLast(1) }
        return
    }
    if (trainTop == "wizard") {
        WizardPage(ui, vm, onBack = { trainStack = trainStack.dropLast(1) }, onTrial = { trainStack = listOf("trial") })
        return
    }
    if (trainTop == "trial") {
        InfoPage("Пробный заезд", onBack = { trainStack = trainStack.dropLast(1) }) { TrialStep(ui, vm, showArm = true) }
        return
    }
    if (trainTop == "results") {
        ResultsBoardPage(ui) { trainStack = trainStack.dropLast(1) }
        return
    }
    if (trainTop == "setup") {
        NewSessionPage(
            ui,
            vm,
            onCancel = { trainStack = trainStack.dropLast(1) },
            onModes = { trainStack = trainStack + "modes" },
            onRoster = onOpenRoster,
            onStarted = { trainStack = emptyList() },
        )
        return
    }
    val sessionOpen = ui.trainingOpen || ui.competitionLine.isNotEmpty()
    if (!sessionOpen) {
        TrainingHome(
            ui,
            vm,
            onSetup = { trainStack = listOf("setup") },
            onParents = onOpenParents,
            onWizard = { trainStack = listOf("wizard") },
        )
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(8.dp))
        StatusRow(ui) { vm.openReadiness(true) }
        ui.editRight?.let { EditRight(it) }
        ui.pultLine?.let { Text(it, color = RaceColors.text, fontSize = 14.sp) }
        ui.banner?.let { Banner(it, vm) }
        if (!ui.canSend && !ui.demo) {
            Text(
                if (ui.observer) "Команды датчику шлёт другой телефон" else "Нет связи с датчиком — «СТАРТ» останется только на этом телефоне, пока мост не примет команду",
                color = RaceColors.wait,
                fontSize = 13.sp,
            )
            SmallAction("Подключить по шагам", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                trainStack = trainStack + "wizard"
            }
        }
        if (ui.role != PhoneRole.START || ui.variant == RaceVariant.PARALLEL) {
            ui.results.firstOrNull()?.let { LastResult(it) }
        }
        if (ui.observer) {
            SmallAction("Стать оператором", RaceColors.wait) { vm.becomeOperator() }
        }
        if (ui.trialText.isNotEmpty() || ui.trialCanCancel || ui.trialRunningAt != null) {
            TrialStep(ui, vm, showArm = true)
        }
        if (ui.variant == RaceVariant.PARALLEL && ui.lanes.isNotEmpty()) {
            Text("Дорожки", color = RaceColors.secondary, fontSize = 12.sp)
            Text("Наберите номер и нажмите «Номер» у дорожки.", color = RaceColors.secondary, fontSize = 13.sp)
            ui.lanes.forEachIndexed { index, label ->
                val lane = ui.laneIds.getOrNull(index) ?: (index + 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, color = RaceColors.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    SmallAction("Номер", RaceColors.accent) {
                        val bib = ui.entry.toIntOrNull() ?: return@SmallAction
                        vm.setLaneBib(lane, bib)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Старт готов", RaceColors.best) { vm.armParallel() }
                SmallAction("Следующий заезд", RaceColors.accent) { vm.nextHeat() }
            }
            Text("Параллель: уходит только #T. Номер дорожки на датчик не отправляется.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (ui.role == PhoneRole.WATCH) {
            Text(
                "Только просмотр: дать старт, закончить тренировку или изменить записи с этого телефона нельзя. Чтобы сделать это, смените роль ниже.",
                color = RaceColors.secondary,
                fontSize = 14.sp,
            )
        }
        if (ui.role == PhoneRole.START && ui.variant != RaceVariant.PARALLEL) {
            BibLine(ui.shownBib, ui.entry.isEmpty() && ui.queueNext != null, ui.shownName)
            if (!ui.gloves || gloveMore) GoalRow(ui, vm)
            val queueEmpty = ui.queue.isEmpty()
            if (!ui.gloves || gloveMore) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StartTools.aboveKeypad(queueEmpty).forEach { (symbol, label) ->
                    val selected = symbol == StartTools.KEYPAD && showKeypad
                    Button(
                        onClick = {
                            if (symbol == StartTools.CAMERA) openTool("bib")
                            else showKeypad = !showKeypad
                        },
                        modifier = Modifier.size(56.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) RaceColors.accent else RaceColors.cardHi,
                            contentColor = if (selected) Color.Black else RaceColors.text,
                        ),
                    ) {
                        Icon(startToolIcon(symbol), contentDescription = label, modifier = Modifier.size(28.dp))
                    }
                }
            }
            if (ui.finishVideo && (!ui.gloves || gloveMore)) {
                SmallAction("Видео финиша", RaceColors.cardHi, Modifier.fillMaxWidth()) { openTool("video") }
            }
            if (ui.gloves) {
                SmallAction(
                    if (gloveMore) "Скрыть" else "Ещё: список, закончить, табло",
                    RaceColors.cardHi,
                    Modifier.fillMaxWidth(),
                ) { gloveMore = !gloveMore }
            }
            if (toolNote.isNotEmpty()) Text(toolNote, color = RaceColors.wait, fontWeight = FontWeight.SemiBold)
            if (tool.isNotEmpty()) {
                Dialog(
                    onDismissRequest = { tool = "" },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    Column(
                        Modifier.fillMaxSize().background(RaceColors.background).padding(16.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            if (tool == "bib") StartTools.CAMERA_LABEL else "Видео финиша",
                            color = RaceColors.text,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                        )
                        if (tool == "bib") {
                            BibCamera(
                                (ui.queue + ui.athletes).map { it.bib }.toSet(),
                                { vm.pickBib(it); tool = "" },
                                { tool = "" },
                            )
                        } else {
                            val latest = ui.results.maxByOrNull { it.id }
                            FinishCamera(
                                latest?.id,
                                latest?.at,
                                latest?.seconds,
                                latest?.let { FinishClip.fileName(ResultIds.of(it)) },
                            ) { tool = "" }
                        }
                    }
                }
            }
            if ((!ui.gloves || gloveMore) && StartTools.keypadShown(showKeypad, queueEmpty)) Keypad(vm::press)
            if (ui.blockers.isNotEmpty()) BlockerCard(ui, vm)
            if (ui.pultBlocked) PultBlockCard(vm)
            Button(
                onClick = { vm.start(false) },
                enabled = ui.blockers.isEmpty() && !ui.pultBlocked && !ui.radioBusy && !ui.clockBusy && ui.shownBib != 0,
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RaceColors.accent, contentColor = Color.Black),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("СТАРТ  № ${Cmd.pad(ui.shownBib, 3)}", fontSize = 28.sp, fontWeight = FontWeight.Black)
                    Text(
                        when {
                            ui.radioBusy -> "идёт проверка радио — около 15 с"
                            ui.clockBusy -> "ставлю и сверяю часы датчиков — около 20 с"
                            else -> "${Cmd.athlete(ui.shownBib)}  →  #T"
                        },
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        } else if (ui.role == PhoneRole.FINISH && ui.course.isEmpty()) {
            Text(
                "На трассе никого. Когда дадут старт, здесь появится спортсмен и кнопка «ФИНИШ» на случай, если луч не сработает.",
                color = RaceColors.secondary,
            )
        }
        if (ui.course.isNotEmpty()) CourseCard(ui, now, vm)
        if (ui.role == PhoneRole.START && ui.variant != RaceVariant.PARALLEL) {
            ui.results.firstOrNull()?.let { LastResult(it) }
        }
        if (ui.role == PhoneRole.START && (!ui.gloves || gloveMore) && ui.queue.isNotEmpty() && ui.competitionLine.isEmpty()) {
            QueueRow(ui, vm)
        }
        if (ui.role != PhoneRole.WATCH && (!ui.gloves || gloveMore)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Список", RaceColors.cardHi, Modifier.weight(1f), onOpenRoster)
                if (ui.competitionLine.isEmpty()) {
                    SmallAction("Закончить", RaceColors.worst, Modifier.weight(1f)) { vm.endTraining() }
                }
            }
        }
        if (!ui.gloves && ui.role != PhoneRole.WATCH && ui.variant != RaceVariant.SKI && ui.variant != RaceVariant.TURN) {
            SmallAction("Настроить датчик на этот режим", RaceColors.accent, Modifier.fillMaxWidth()) { vm.applyMode() }
            Text(vm.modePreview(ui.variant), color = RaceColors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        if (!ui.gloves || gloveMore) {
            val board = ResultsBoard.ordered(ui.results, ResultsBoard.Order.RANK).take(if (ui.role == PhoneRole.START) 5 else 12)
            Text("Результаты · ${ui.results.count { it.bib != Cmd.TRIAL_BIB && !it.demo }}", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            if (board.isEmpty()) {
                Text("Ждём первый финиш.", color = RaceColors.secondary, fontSize = 13.sp)
            }
            board.forEachIndexed { index, row ->
                Text("${index + 1}. ${row.bib?.let { "№${Cmd.pad(it, 3)}" } ?: "—"}  ${row.display}", color = RaceColors.text, fontFamily = FontFamily.Monospace)
            }
            SmallAction("Табло на весь экран", RaceColors.cardHi, Modifier.fillMaxWidth()) { trainStack = trainStack + "board" }
        }
        if (ui.competitionLine.isNotEmpty()) {
            Text(ui.competitionLine, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            if (ui.intervalLine.isNotEmpty()) {
                val tone = when (ui.intervalTone) {
                    "urgent" -> RaceColors.worst
                    "go" -> RaceColors.best
                    else -> RaceColors.accent
                }
                Text(ui.intervalLine, color = tone, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
            if (ui.standings.isNotEmpty()) Text(ui.standings, color = RaceColors.secondary, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Следующая попытка", RaceColors.accent) { vm.nextAttempt() }
                SmallAction("Закончить", RaceColors.cardHi) { vm.endCompetition() }
            }
        }
        if (!ui.gloves) {
            RolePicker(ui, vm)
            TextButton(onClick = { trainStack = listOf("modes") }) {
                Text("Режим: ${ui.variant.title}", color = RaceColors.accent)
            }
        }
        ui.undoText?.let {
            Button(onClick = vm::undo, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = RaceColors.cardHi, contentColor = RaceColors.text)) {
                Text("Отменить: $it")
            }
        }
        if (ui.role != PhoneRole.WATCH && (!ui.gloves || gloveMore)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Сброс", RaceColors.worst, Modifier.weight(1f)) { vm.resetSensor() }
                SmallAction("Старт готов", RaceColors.best, Modifier.weight(1f)) { sensorNote = vm.sendCommand(Cmd.sync) }
                SmallAction("Лазер", Color(0.2f, 0.45f, 1f), Modifier.weight(1f)) { sensorNote = vm.sendCommand(Cmd.laser) }
            }
            if (sensorNote.isNotEmpty()) {
                Text(
                    sensorNote,
                    color = if (sensorNote.startsWith("Отправлено")) RaceColors.best else RaceColors.wait,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Text(
            if (ui.serviceLocked && ui.pultLine != null) {
                "Пульт ведёт старты: «Сброс», «Старт готов» и «Лазер» закрыты. Сбросить можно на пульте — «C», держать 2 с."
            } else {
                "«Сброс» отменяет результаты на датчике и очищает список «На трассе»."
            },
            color = RaceColors.secondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ProtocolScreen(ui: UiState, vm: ConsoleViewModel) {
    var dsqId by remember { mutableStateOf<Long?>(null) }
    if (dsqId != null) {
        DsqDialog(
            onCancel = { dsqId = null },
            onConfirm = { reason ->
                vm.setDsq(dsqId!!, true, reason)
                dsqId = null
            },
        )
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    var swapFrom by remember { mutableStateOf<Long?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var fullBoard by remember { mutableStateOf(false) }
    if (fullBoard) {
        ResultsBoardPage(ui) { fullBoard = false }
        return
    }
    var editId by remember { mutableStateOf<Long?>(null) }
    val rows = ui.results.filter { it.bib != Cmd.TRIAL_BIB }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = RaceColors.card,
            title = { Text("Удалить этот протокол", color = RaceColors.text) },
            text = { Text("Будет удалено результатов: ${rows.size}. Отменить нельзя.", color = RaceColors.secondary) },
            confirmButton = {
                TextButton(onClick = { vm.clearProtocol(); confirmClear = false }) { Text("Удалить", color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    editId?.let { id ->
        val row = ui.results.firstOrNull { it.id == id }
        if (row != null) {
            EditResultDialog(row, onCancel = { editId = null }, onSave = { bib, time -> vm.editResult(id, bib, time) })
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.height(8.dp))
                Text("Протокол", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Text("Результаты этой тренировки. Выгрузка — то же меню, что на iPhone.", color = RaceColors.secondary, fontSize = 13.sp)
                if (ui.role != PhoneRole.WATCH) {
                    ProtocolShare(ui, vm, context)
                    SmallAction("Удалить этот протокол", RaceColors.worst, Modifier.fillMaxWidth()) { confirmClear = true }
                    if (ui.results.any { it.demo }) {
                        SmallAction("Удалить демо-результаты", RaceColors.worst, Modifier.fillMaxWidth()) { vm.removeDemoResults() }
                    }
                }
                if (rows.isEmpty()) {
                    Text("Протокол пуст. Финиши появятся здесь, когда датчик пришлёт время.", color = RaceColors.secondary)
                }
                SmallAction("Табло результатов", RaceColors.cardHi, Modifier.fillMaxWidth()) { fullBoard = true }
                TextButton(onClick = { showStats = !showStats }) {
                    Text(if (showStats) "Скрыть статистику" else "Показать статистику", color = RaceColors.accent)
                }
                if (showStats) StatsBody(ui)
            }
        }
        items(rows, key = { it.id }) { row ->
            val place = placeOf(row, rows)
            val marked = swapFrom == row.id
            Column(
                Modifier.fillMaxWidth().background(if (marked) RaceColors.cardHi else RaceColors.card, RoundedCornerShape(14.dp)).padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "без номера", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.weight(1f))
                    Text(row.display, color = if (row.display == "DNF" || row.display == "DSQ") RaceColors.worst else RaceColors.text, fontWeight = FontWeight.Black, fontSize = 22.sp, fontFamily = FontFamily.Monospace)
                }
                val hand = if (row.manual && row.display != "DNF" && row.display != "DSQ") {
                    if (row.note == "ручной финиш с телефона") row.note else "ручное"
                } else null
                val meta = listOfNotNull(place?.let { "$it место" }, hand).joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, color = RaceColors.secondary, fontSize = 13.sp)
                if (row.note.isNotEmpty() && row.note != "ручное" && row.note != "ручной финиш с телефона") {
                    Text(row.note, color = if (row.note.contains("Проверить")) RaceColors.wait else RaceColors.secondary, fontSize = 13.sp)
                }
                if (ui.role != PhoneRole.WATCH) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            if (row.display == "DSQ") vm.setDsq(row.id, false) else dsqId = row.id
                        }) {
                            Text(if (row.display == "DSQ") "Снять DSQ" else "DSQ", color = RaceColors.secondary)
                        }
                        TextButton(onClick = {
                            val from = swapFrom
                            if (from == null) swapFrom = row.id
                            else {
                                vm.swapResults(from, row.id)
                                swapFrom = null
                            }
                        }) { Text(if (marked) "Обмен…" else "Обмен", color = RaceColors.secondary) }
                        TextButton(onClick = {
                            editId = row.id
                        }) { Text("Изменить", color = RaceColors.secondary) }
                        TextButton(onClick = { vm.deleteResult(row.id) }) { Text("Удалить", color = RaceColors.secondary) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AthletesScreen(ui: UiState, vm: ConsoleViewModel, pending: String? = null, onPendingConsumed: () -> Unit = {}) {
    var page by remember { mutableStateOf<String?>(null) }
    var cardBib by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pending) {
        if (pending != null) {
            page = pending
            cardBib = null
            onPendingConsumed()
        }
    }
    BackHandler(enabled = cardBib != null || page != null) {
        if (cardBib != null) cardBib = null else page = null
    }
    if (cardBib != null) {
        AthleteCardPage(ui, cardBib!!) { cardBib = null }
        return
    }
    if (page == "today") {
        InfoPage("На сегодня", onBack = { page = null }) { TodayRosterForm(ui, vm) }
        return
    }
    if (page == "lists") {
        InfoPage("Список спортсменов", onBack = { page = null }) { RosterListsBody(ui, vm) { page = it } }
        return
    }
    if (page == "master") {
        MasterRosterPage(ui, onBack = { page = "lists" }, onSave = vm::saveAthlete)
        return
    }
    if (page == "paste") {
        PasteRosterPage(vm) { page = "lists" }
        return
    }
    if (page == "compare") {
        ComparePage(ui) { page = null }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(8.dp))
        Text("Спортсмены", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        MenuCard("Кто сегодня участвует · новый спортсмен", "${ui.todayBibs.size} из ${ui.athletes.size}") { page = "today" }
        MenuCard("Списки спортсменов и данные", "эталон, импорт") { page = "lists" }
        var query by remember { mutableStateOf("") }
        Field("Фамилия или номер", query) { query = it }
        val today = ui.athletes.filter { it.bib in ui.todayBibs }.ifEmpty { ui.athletes }
        val shown = today.filter { AthleteSearch.matches(it.name, it.bib, query) }
        Text(if (ui.todayBibs.isEmpty()) "Весь список" else "На сегодня", color = RaceColors.secondary, fontSize = 12.sp)
        if (shown.isEmpty()) {
            Text(
                if (query.isEmpty()) "В списке на сегодня пока никого. «Кто сегодня участвует» — выше." else "Никого не нашлось.",
                color = RaceColors.secondary,
            )
        }
        shown.forEach { athlete ->
            TextButton(onClick = { cardBib = athlete.bib }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text("${Cmd.pad(athlete.bib, 3)}  ${athlete.name}", color = RaceColors.text, fontWeight = FontWeight.Bold)
                    Text(athlete.details, color = RaceColors.secondary, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun GuidesPage(onBack: () -> Unit, initial: String? = null) {
    var opened by remember { mutableStateOf(initial) }
    BackHandler(enabled = opened != null) { opened = null }
    val guide = opened?.let { GuideBook.find(it) }
    if (guide == null) {
        InfoPage("Инструкции", onBack = onBack) {
            Text("Те же разделы и те же шаги, что «?» → «Инструкции» на iPhone.", color = RaceColors.secondary, fontSize = 13.sp)
            GuideBook.groups.forEach { (name, guides) ->
                Text(name, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                guides.forEach { item ->
                    MenuCard(item.title, item.subtitle) { opened = item.id }
                }
            }
        }
    } else {
        InfoPage(guide.title, onBack = { opened = null }) {
            Text(guide.subtitle, color = RaceColors.secondary, fontSize = 14.sp)
            guide.steps.forEach { step ->
                Text(step.title, color = RaceColors.text, fontWeight = FontWeight.Bold)
                Text(step.text, color = RaceColors.text, fontSize = 15.sp)
            }
            if (guide.tips.isNotEmpty()) {
                Text("Заметки", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
                guide.tips.forEach { tip -> Text(tip, color = RaceColors.secondary, fontSize = 14.sp) }
            }
        }
    }
}

@Composable
private fun MoreTabScreen(
    ui: UiState,
    vm: ConsoleViewModel,
    onAthletes: () -> Unit,
    onTraining: () -> Unit,
    onShowTraining: () -> Unit,
    pending: List<String>?,
    onPendingConsumed: () -> Unit,
) {
    var stack by remember { mutableStateOf(listOf<String>()) }
    LaunchedEffect(pending) {
        if (pending != null) {
            stack = pending
            onPendingConsumed()
        }
    }
    fun goBack() { stack = MoreBack.popStack(stack) }
    fun push(id: String) { stack = stack + id }
    val page = stack.lastOrNull()
    BackHandler(enabled = page != null) { goBack() }
    when {
        page == null -> MoreHome(ui, ::push)
        page == "settings" -> SettingsHome(ui.pultSeen, onBack = { goBack() }, ::push)
        page == "guides" -> GuidesPage(onBack = { goBack() })
        page.startsWith("guide:") -> GuidesPage(onBack = { goBack() }, initial = page.removePrefix("guide:"))
        page == "hub" -> InfoPage("Меню", onBack = { goBack() }) {
            HubMenu.tiles.forEach { row ->
                MenuCard(row.title, row.subtitle) { push(if (row.id == "settings") "settings" else row.id) }
            }
        }
        page == "stats" -> InfoPage("Статистика", onBack = { goBack() }) {
            StatsBody(ui)
            MenuCard("Сравнение спортсменов", "лучшее, среднее, разброс") { push("compare") }
            MenuCard("Справка", "команды и коды ошибок") { push("help") }
            val context = androidx.compose.ui.platform.LocalContext.current
            ProtocolShare(ui, vm, context)
        }
        page == "roster" -> InfoPage("Список спортсменов", onBack = { goBack() }) {
            RosterListsBody(ui, vm, onOpen = ::push)
            SmallAction("Кто сегодня участвует · новый спортсмен", RaceColors.accent, Modifier.fillMaxWidth(), onAthletes)
        }
        page == "master" -> MasterRosterPage(ui, onBack = { goBack() }, onSave = vm::saveAthlete)
        page == "paste" -> PasteRosterPage(vm) { goBack() }
        page == "compare" -> ComparePage(ui) { goBack() }
        page == "terminal" -> TerminalPage(ui, vm) { goBack() }
        page == "parents-qr" -> ParentsQrPage(ui, vm) { goBack() }
        page == "coach-qr" -> CoachQrPage(ui) { goBack() }
        page == "start-list" -> StartListPage(vm) { goBack() }
        page == "two-courses" -> TwoCoursesPage(vm) { goBack() }
        page == "bracket" -> BracketPage(ui, vm, onBack = { goBack() }, onHeat = { push("heat") })
        page == "heat" -> InfoPage("Заезд сетки", onBack = { goBack() }) {
            val heat = ui.heat
            if (heat == null) Text("Открытого заезда нет. Соберите сетку и выберите заезд.", color = RaceColors.secondary)
            else HeatForm(heat, vm)
        }
        page == "wizard" -> WizardPage(ui, vm, onBack = { goBack() }, onTrial = { push("trial") })
        page == "help" -> HelpPage { goBack() }
        page == "results-board" -> ResultsBoardPage(ui) { goBack() }
        page == "coach-watch" -> CoachWatchPage(onBack = { goBack() }, fetch = vm::fetchCoachSession)
        page == "trial" -> InfoPage("Пробный заезд", onBack = { goBack() }) {
            Text("Номер 999. Финиш пробного заезда в протокол не пишется.", color = RaceColors.secondary, fontSize = 13.sp)
            ui.banner?.let { Text(it, color = RaceColors.wait, fontWeight = FontWeight.SemiBold) }
            TrialStep(ui, vm, showArm = true)
        }
        page == "readiness" -> InfoPage("Готовность", onBack = { goBack() }) {
            TextButton(onClick = vm::refreshReadiness) { Text("Проверить всё", color = RaceColors.accent) }
            ui.readiness.forEach { CheckRow(it, vm) }
        }
        page == "today" -> TodayPage(ui, vm, onBack = { goBack() }, onOpen = ::push, onTraining = onTraining)
        page == "modes" -> ModeFlow(page, ui, vm, onBack = { goBack() }, onOpen = ::push) {
            stack = emptyList()
            onShowTraining()
        }
        RaceVariant.entries.any { it.storage == page } -> ModeFlow(page, ui, vm, onBack = { goBack() }, onOpen = ::push) {
            stack = emptyList()
            onShowTraining()
        }
        page == "backup" -> BackupPage(vm, onBack = { goBack() })
        page == "conditions" -> ConditionsPage(vm, onBack = { goBack() })
        page == "video" -> CourseVideoPage(vm, onBack = { goBack() }, onCamera = onShowTraining)
        page == "coaches" -> InfoPage("Общая сессия для тренеров", onBack = { goBack() }) {
            Text(
                if (ui.shareUrl.isEmpty()) "Ссылка появится на телефоне «Я на старте». Адрес session.json — тот же, что у страницы, с ключом k."
                else ui.shareUrl,
                color = RaceColors.text,
                fontSize = 14.sp,
            )
            MenuCard("Покажите QR второму тренеру", "камера откроет сессию") { push("coach-qr") }
            MenuCard("Сессия другого тренера", "живая страница по коду") { push("coach-watch") }
            MenuCard("Две трассы", "оба кода сразу") { push("two-courses") }
        }
        else -> {
            Column(Modifier.fillMaxSize()) {
                TextButton(onClick = { goBack() }) { Text("Назад", color = RaceColors.accent) }
                Box(Modifier.weight(1f)) { SettingsScreen(ui, vm, page, ::push) }
            }
        }
    }
}

@Composable
private fun MoreHome(ui: UiState, onOpen: (String) -> Unit) {
    val tiles = MoreMenu.tiles(ui.pultSeen)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ещё", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 28.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { onOpen("hub") }) { Text("?", color = RaceColors.accent, fontSize = 22.sp) }
        }
        tiles.filter { it.wide }.forEach { row ->
            MenuCard(row.title, row.subtitle) { onOpen(row.id) }
        }
        val grid = tiles.filter { !it.wide }
        grid.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { row ->
                    Box(Modifier.weight(1f)) { MenuCard(row.title, row.subtitle) { onOpen(row.id) } }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SettingsHome(pultSeen: Boolean, onBack: () -> Unit, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack) { Text("Назад", color = RaceColors.accent) }
        Text("Настройки", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("До тренировки", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
        SettingsMenu.before().forEach { row -> MenuCard(row.title, row.subtitle) { onOpen(row.id) } }
        Text("Во время тренировки", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
        SettingsMenu.during(pultSeen).forEach { row -> MenuCard(row.title, row.subtitle) { onOpen(row.id) } }
        Text("После тренировки", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
        SettingsMenu.after().forEach { row -> MenuCard(row.title, row.subtitle) { onOpen(row.id) } }
    }
}

@Composable
internal fun InfoPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack) { Text("Назад", color = RaceColors.accent) }
        Text(title, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        content()
    }
}

@Composable
internal fun MenuCard(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = RaceColors.text, fontWeight = FontWeight.Bold)
        Text(subtitle, color = RaceColors.secondary, fontSize = 13.sp)
    }
}

@Composable
private fun StatsBody(ui: UiState) {
    val rows = ui.results.filter { it.bib != Cmd.TRIAL_BIB }
    if (rows.isEmpty()) {
        Text("Пока нет тренировок с результатами.", color = RaceColors.secondary)
        return
    }
    Text("Время по попыткам", color = RaceColors.text, fontWeight = FontWeight.Bold)
    AttemptChart(AttemptSeries.times(rows))
    val days = rows.groupBy { dayStamp(it.at) }
    days.forEach { (day, items) ->
        Text(day, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
        items.take(8).forEach { row ->
            Text("${row.bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "без номера"}  ${row.display}  ${row.mode}", color = RaceColors.secondary, fontSize = 13.sp)
        }
    }
}

private fun dayStamp(ms: Long): String {
    val fmt = java.text.SimpleDateFormat("d MMMM, EEEE", java.util.Locale("ru", "RU"))
    return fmt.format(java.util.Date(ms))
}

@Composable
private fun SettingsScreen(ui: UiState, vm: ConsoleViewModel, topic: String, onNavigate: (String) -> Unit = {}) {
    DisposableEffect(Unit) {
        vm.browseBridges()
        onDispose { vm.stopBrowse() }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.height(8.dp))
        if (topic == "data") Section("Логотип клуба") {
            val preview = remember(ui.logoStamp, ui.logoCustom) { vm.logoPreview() }
            if (preview != null) {
                Image(
                    preview.asImageBitmap(),
                    contentDescription = "Логотип клуба",
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Color.White),
                    contentScale = ContentScale.Fit,
                )
            }
            Text(if (ui.logoCustom) "Логотип: свой" else "Логотип: встроенный", color = RaceColors.text)
            Text("В PDF-протоколах и на странице итога тренировки. Длинная сторона своего файла — не больше 600 точек.", color = RaceColors.secondary, fontSize = 12.sp)
            val pickLogo = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.GetContent(),
            ) { uri -> if (uri != null) vm.setLogo(uri) }
            SmallAction("Выбрать логотип из фото…", RaceColors.accent) { pickLogo.launch("image/*") }
            if (ui.logoCustom) SmallAction("Вернуть встроенный логотип", RaceColors.worst) { vm.resetLogo() }
            if (ui.logoFailed) Text("Не удалось прочитать картинку — выберите другую.", color = RaceColors.wait, fontSize = 13.sp)
        }
        if (topic == "phone") Section("Этот телефон") {
            Text(ui.role.hint, color = RaceColors.secondary, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PhoneRole.entries.forEach { role ->
                    SmallAction(role.title, if (ui.role == role) RaceColors.accent else RaceColors.cardHi) { vm.setRole(role) }
                }
            }
            SmallAction(if (ui.gloves) "Перчатки: включены" else "Режим «В перчатках»", if (ui.gloves) RaceColors.accent else RaceColors.cardHi) {
                vm.setGloves(!ui.gloves)
            }
            Text("В перчатках на «Тренировке» остаются номер, СТАРТ, кто на трассе и последнее время. Остальное — под кнопкой «Ещё».", color = RaceColors.secondary, fontSize = 12.sp)
            SmallAction(if (ui.finishVideo) "Кнопка «Видео финиша»: включена" else "Кнопка «Видео финиша»", if (ui.finishVideo) RaceColors.accent else RaceColors.cardHi) {
                vm.setFinishVideo(!ui.finishVideo)
            }
            Text("Оформление", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ConsoleAppearance.entries.forEach { look ->
                    SmallAction(look.title, if (ui.appearance == look.storage) RaceColors.accent else RaceColors.cardHi, Modifier.weight(1f)) {
                        vm.setAppearance(look)
                    }
                }
            }
            Text("«Снег» — чёрное на белом, без серых подписей, для яркого солнца. Акцент кнопок остаётся оранжевым.", color = RaceColors.secondary, fontSize = 12.sp)
            SmallAction(
                if (ui.volumeKeys) "Громкость: «+» СТАРТ, «−» сошёл" else "Кнопки громкости: «+» СТАРТ, «−» сошёл",
                if (ui.volumeKeys) RaceColors.accent else RaceColors.cardHi,
            ) { vm.setVolumeKeys(!ui.volumeKeys) }
            Text("Работает на «Тренировке», пока этот телефон на старте и тренировка идёт. Громкость при этом не меняется.", color = RaceColors.secondary, fontSize = 12.sp)
            SmallAction(
                if (ui.liveBoard) "На экране блокировки: включено" else "На экране блокировки",
                if (ui.liveBoard) RaceColors.accent else RaceColors.cardHi,
            ) { vm.setLiveBoard(!ui.liveBoard) }
            Text("Кто на трассе с бегущим временем и последний финиш с местом — на экране блокировки. Исчезает через 20 минут без стартов и финишей. Остров Dynamic Island есть только на iPhone.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "link" || topic == "connect") Section("Связь") {
            Text(ui.linkTitle, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            Text(ui.bridgeTitle, color = RaceColors.secondary, fontSize = 13.sp)
            if (ui.sensorLine.isNotEmpty()) Text(ui.sensorLine, color = RaceColors.text, fontSize = 14.sp)
            ui.battery?.let { Text("Мост: $it", color = if (ui.batteryLow) RaceColors.worst else RaceColors.secondary, fontSize = 13.sp) }
            Field("Адрес моста", ui.hostText) { vm.setHost(it) }
            Text("Сеть моста по умолчанию — SplitTimeSBL, адрес 192.168.4.1, порт 8888.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Подключиться", RaceColors.accent) { vm.connect() }
                SmallAction("Отключиться", RaceColors.cardHi) { vm.disconnect() }
            }
            val blePermit = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
            ) { granted -> if (granted.values.all { it }) vm.connectBle() }
            SmallAction("Bluetooth к мосту или датчику", RaceColors.cardHi) {
                blePermit.launch(
                    arrayOf(
                        android.Manifest.permission.BLUETOOTH_SCAN,
                        android.Manifest.permission.BLUETOOTH_CONNECT,
                        android.Manifest.permission.ACCESS_FINE_LOCATION,
                    ),
                )
            }
            Text("Как на iPhone: UART (FFE1, Nordic, Microchip). Имя FotoFinish-Bridge — мост, иначе датчик напрямую. Если за 15 с никого нет, связь возвращается на Wi-Fi.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction(if (ui.demo) "Выключить демо" else "Демо-режим", RaceColors.wait) { vm.setDemo(!ui.demo) }
            }
            if (ui.foundBridges.isNotEmpty()) {
                Text("Мост в сети", color = RaceColors.secondary, fontSize = 12.sp)
                ui.foundBridges.forEach { name ->
                    TextButton(onClick = { vm.useFoundBridge(name) }) { Text(name, color = RaceColors.accent) }
                }
            }
            Text("Конец строки", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LineEnding.entries.forEach { ending ->
                    TextButton(onClick = { vm.setLineEnding(ending) }) {
                        Text(ending.title, color = if (ui.lineEnding == ending) RaceColors.accent else RaceColors.secondary)
                    }
                }
            }
        }
        if (topic == "link") Section("Пароль моста") {
            Field("Пароль", ui.password, password = true) { vm.setPassword(it) }
            Text("Не короче 6 символов. «Войти» запоминает пароль и шлёт @auth. «Сменить на мосту» — @setpass, запоминается после ответа моста. Снять пароль можно только по USB. Отвергнутый пароль сам больше не повторяется.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Войти", RaceColors.accent) { vm.login() }
                SmallAction("Сменить на мосту", RaceColors.cardHi) { vm.setBridgePassword() }
            }
            if (ui.authFailed) Text("Мост не принял пароль", color = RaceColors.worst, fontSize = 13.sp)
        }
        if (topic == "pult") Section("Выносной пульт") {
            Text(if (ui.pultOnline) "Пульт на связи" else "Пульт не на связи", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            if (ui.pultQueue.isNotEmpty()) Text("Очередь: ${ui.pultQueue}", color = RaceColors.secondary, fontSize = 13.sp)
            Text("Интервал и список уходят командами @pult Z, I, Q, X, L. Пока пульт ведёт старты, #c не отправляется.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Интервал 15 с всем", RaceColors.accent) { vm.pultSetAll(15) }
                SmallAction("Обновить", RaceColors.cardHi) { vm.refreshReadiness() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Список в конец", RaceColors.accent) { vm.pultLoadList(false) }
                SmallAction("Заменить очередь", RaceColors.wait) { vm.pultLoadList(true) }
            }
            PultIntervalBlock(ui, vm)
            if (ui.shownBib > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallAction("№ ${ui.shownBib} в очередь", RaceColors.accent) { vm.pultEnqueue(ui.shownBib) }
                    SmallAction("Убрать № ${ui.shownBib}", RaceColors.wait) { vm.pultRemove(ui.shownBib) }
                }
            }
            val was = ui.results.lastOrNull()?.bib
            if (was != null && ui.shownBib > 0 && was != ui.shownBib) {
                SmallAction("Финиш $was был № ${ui.shownBib}", RaceColors.cardHi) {
                    vm.pultCorrect(was, ui.shownBib)
                }
            }
        }
        if (topic == "today") Section("Соревнование") {
            Text(if (ui.competitionLine.isEmpty()) "Нет идущего соревнования" else ui.competitionLine, color = RaceColors.text)
            if (ui.intervalLine.isNotEmpty()) Text(ui.intervalLine, color = RaceColors.accent, fontWeight = FontWeight.Bold)
            if (ui.standings.isNotEmpty()) Text(ui.standings, color = RaceColors.secondary, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            var interval by remember { mutableIntStateOf(0) }
            Text(if (interval == 0) "Без интервала" else "Интервал старта $interval с", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("−5 с", RaceColors.cardHi) { interval = (interval - 5).coerceIn(0, 180) }
                SmallAction("+5 с", RaceColors.accent) { interval = (interval + 5).coerceIn(0, 180) }
            }
            Text("Отсчёт на этом телефоне: вызов следующего номера и сигналы последних 5 секунд. Пульт по-прежнему получает свой интервал командой @pult.", color = RaceColors.secondary, fontSize = 12.sp)
            CompetitionForm { name, attempts, reverse, best ->
                vm.startCompetition(name, attempts, reverse, best, interval)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("2 попытки, 5 лучших наоборот", RaceColors.accent) { vm.startCompetition("Слалом", 2, 5, false, interval) }
                SmallAction("Лучшая из 2", RaceColors.cardHi) { vm.startCompetition("Слалом", 2, 0, true, interval) }
            }
            SmallAction("Протокол FIS", RaceColors.accent) { vm.showFederation() }
            MenuCard("Сетка на вылет", "свой экран") { onNavigate("bracket") }
            MenuCard("Старт-лист", "порядок из файла или текста") { onNavigate("start-list") }
            SmallAction("Файлы: txt, xlsx, pdf", RaceColors.accent) { vm.exportReports() }
            val printContext = androidx.compose.ui.platform.LocalContext.current
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Лента 58 мм", RaceColors.cardHi) {
                    printRibbon(printContext, vm.ribbonTitle(), vm.ribbonLines(), ReceiptRibbon.Width.MM58)
                }
                SmallAction("Лента 80 мм", RaceColors.accent) {
                    printRibbon(printContext, vm.ribbonTitle(), vm.ribbonLines(), ReceiptRibbon.Width.MM80)
                }
            }
            Text("Та же лента, что AirPrint на iPhone: место, номер, имя и результат. Принтер выбирает окно печати Android.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "sound") Section("Звук и голос") {
            SmallAction(if (ui.voiceOn) "Голос выключить" else "Объявлять результат", RaceColors.accent) { vm.setVoice(!ui.voiceOn) }
            if (ui.voiceOn) {
                SmallAction(
                    if (ui.voiceCall) "Вызывать на старт (интервал): включено" else "Вызывать на старт (интервал)",
                    if (ui.voiceCall) RaceColors.accent else RaceColors.cardHi,
                ) { vm.setVoiceCall(!ui.voiceCall) }
            }
            SmallAction("Проверить голос", RaceColors.cardHi) { vm.checkVoice() }
            SmallAction(
                if (ui.intervalBeeps) "Сигналы последних 5 секунд: включены" else "Сигналы последних 5 секунд интервала",
                if (ui.intervalBeeps) RaceColors.accent else RaceColors.cardHi,
            ) { vm.setIntervalBeeps(!ui.intervalBeeps) }
            SmallAction(if (ui.finishSound) "Звук на финише: включён" else "Звук на финише", if (ui.finishSound) RaceColors.accent else RaceColors.cardHi) {
                vm.setFinishSound(!ui.finishSound)
            }
            SmallAction(if (ui.finishVibration) "Вибрация на финише: включена" else "Вибрация на финише", if (ui.finishVibration) RaceColors.accent else RaceColors.cardHi) {
                vm.setFinishVibration(!ui.finishVibration)
            }
            Text("На финише телефон говорит номер, время до сотых и место. В соревновании с интервалом старта — «На старт номер 7» и короткие сигналы 5…1, длинный на ноль.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "data") Section("Результаты и данные") {
            MenuCard("Страница, Яндекс Облако, Telegram", "QR-код, ссылка, канал") { onNavigate("parents") }
            MenuCard("Как это работает", "Результаты для родителей") { onNavigate("guide:parents") }
            Text("Яндекс Диск", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
                if (ui.diskSignedIn) {
                    Text("Вход выполнен", color = RaceColors.best, fontWeight = FontWeight.SemiBold)
                    SmallAction("Отправить на Яндекс Диск", RaceColors.accent) { vm.uploadToDisk() }
                    SmallAction("Выйти из Яндекс Диска", RaceColors.worst) { vm.signOutDisk() }
                } else {
                    var diskClient by remember { mutableStateOf(ui.diskClient) }
                    var diskToken by remember { mutableStateOf("") }
                    Field("ClientID приложения с oauth.yandex.ru", diskClient) {
                        diskClient = it
                        vm.setDiskClient(it)
                    }
                    val login = vm.diskAuthorizeUrl()
                    val web = androidx.compose.ui.platform.LocalContext.current
                    SmallAction("Войти в Яндекс Диск", if (login == null) RaceColors.cardHi else RaceColors.accent) {
                        if (login != null) {
                            web.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(login)))
                        }
                    }
                    Field("OAuth-токен", diskToken, password = true) { diskToken = it }
                    SmallAction("Сохранить токен", RaceColors.cardHi) {
                        val pasted = YandexDiskApi.token(diskToken) ?: diskToken
                        vm.signInDisk(pasted)
                        diskToken = ""
                    }
                }
                if (ui.diskMessage.isNotEmpty()) Text(ui.diskMessage, color = RaceColors.secondary, fontSize = 13.sp)
                Text(YandexDiskApi.FOOTER, color = RaceColors.secondary, fontSize = 12.sp)
                MenuCard(DataBackup.TITLE, "Сохранить копию и восстановить") { onNavigate("backup") }
        }
        if (topic == "parents") Section("Страница для родителей") {
            Text(
                if (ui.shareUrl.isEmpty()) "Ссылка для родителей появится на телефоне «Я на старте»." else ui.shareUrl,
                color = RaceColors.text,
                fontSize = 14.sp,
            )
            Text("Яндекс Облако и Telegram — те же ключи, что на iPhone. Пустые поля ничего не отправляют. session.json — тот же адрес, ключ k в ссылке.", color = RaceColors.secondary, fontSize = 12.sp)
            var bucket by remember { mutableStateOf("") }
            var key by remember { mutableStateOf("") }
            var secret by remember { mutableStateOf("") }
            var token by remember { mutableStateOf("") }
            var chat by remember { mutableStateOf("") }
            Field("Бакет", bucket) { bucket = it }
            Field("Ключ доступа", key) { key = it }
            Field("Секретный ключ", secret, password = true) { secret = it }
            SmallAction("Выложить снимок", RaceColors.accent) { vm.setCloud(true, bucket, key, secret) }
            Field("Токен бота", token, password = true) { token = it }
            Field("Канал", chat) { chat = it }
            SmallAction("Отправить в Telegram", RaceColors.cardHi) { vm.setTelegram(true, token, chat) }
            MenuCard("Для родителей", "QR страницы результатов") { onNavigate("parents-qr") }
        }
        if (topic == "race") Section("Гонка и спортсмены") {
            MenuCard("Режим гонки", ui.variant.title) { onNavigate("modes") }
            MenuCard("Списки спортсменов", "${ui.todayBibs.size} из ${ui.athletes.size} на сегодня") { onNavigate("roster") }
            if (ui.pultSeen) MenuCard("Выносной пульт", "очередь и интервалы") { onNavigate("pult") }
        }
        if (topic == "sensor" || topic == "service") Section("Датчик") {
            MenuCard("Терминал", "команды и ответы датчика") { onNavigate("terminal") }
            Text("Запрос ?z читает то, что сейчас в датчике. Кнопки ниже пишут в подключённый датчик.", color = RaceColors.secondary, fontSize = 12.sp)
            SmallAction("Запросить настройки", RaceColors.accent) { vm.sendCommand(Cmd.query) }
            IntField("Группа", ui.settings.group) { vm.updateSettings(ui.settings.copy(group = it)) }
            SmallAction("Группа ${Cmd.group(ui.settings.group)}", RaceColors.cardHi) { vm.sendCommand(Cmd.group(ui.settings.group)) }
            IntField("Номер датчика", ui.settings.sensorNum) { vm.updateSettings(ui.settings.copy(sensorNum = it)) }
            IntField("Всего датчиков", ui.settings.sensorTotal) { vm.updateSettings(ui.settings.copy(sensorTotal = it)) }
            SmallAction("Номер ${Cmd.sensorId(ui.settings.sensorNum, ui.settings.sensorTotal)}", RaceColors.cardHi) {
                vm.sendCommand(Cmd.sensorId(ui.settings.sensorNum, ui.settings.sensorTotal))
            }
            Text("Табло: 0 нет, 1 в конце, 2 в начале, 3 и там и там. «На оба датчика» пишет #b стартовому, переключает мост на финишный и возвращает.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Табло", color = RaceColors.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                SettingHint("Штатное табло системы")
            }
            IntField("Табло (0–3)", ui.settings.board) { vm.updateSettings(ui.settings.copy(board = it.coerceIn(0, 3))) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Табло ${Cmd.board(ui.settings.board)}", RaceColors.cardHi) { vm.sendCommand(Cmd.board(ui.settings.board)) }
                SmallAction("На оба датчика", RaceColors.accent) { vm.applyScoreboard() }
            }
            Text("Внешний сенсор", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            ru.fotofinish.splittime.protocol.ExternalSensor.options.forEach { (code, title) ->
                TextButton(onClick = { vm.updateSettings(ui.settings.copy(external = code)) }) {
                    Text("${if (ui.settings.external == code) "● " else ""}$code. $title", color = if (ui.settings.external == code) RaceColors.accent else RaceColors.secondary, fontSize = 13.sp)
                }
            }
            SmallAction("Сенсор ${Cmd.sensor(ui.settings.external)}", RaceColors.cardHi) { vm.sendCommand(Cmd.sensor(ui.settings.external)) }
            TextButton(onClick = { vm.updateSettings(ui.settings.copy(contactsOpen = !ui.settings.contactsOpen)) }) {
                Text(if (ui.settings.contactsOpen) "Контакты разомкнуты (#j1)" else "Контакты замкнуты (#j0)", color = RaceColors.text)
            }
            SmallAction(Cmd.contacts(ui.settings.contactsOpen), RaceColors.cardHi) { vm.sendCommand(Cmd.contacts(ui.settings.contactsOpen)) }
            var lidar by remember { mutableStateOf(false) }
            var width by remember { mutableStateOf(300) }
            TextButton(onClick = { lidar = !lidar }) {
                Text(if (lidar) "Лидар: включён" else "У меня версия с лидаром", color = RaceColors.text)
            }
            if (lidar) {
                IntField("Ширина ворот, см", width) { width = it.coerceIn(10, 999) }
                SmallAction("Ширина ${Cmd.width(width)}", RaceColors.cardHi) { vm.sendCommand(Cmd.width(width)) }
            }
            SmallAction("Отправить все настройки", RaceColors.accent, Modifier.fillMaxWidth()) {
                vm.sendAllSettings(if (lidar) width else null)
            }
            TextButton(onClick = { vm.updateSettings(ui.settings.copy(auto = !ui.settings.auto)) }) {
                Text(if (ui.settings.auto) "Подрежим: авто (#aa)" else "Подрежим: ручной (#ah)", color = RaceColors.text)
            }
            Text("Лыжи всегда включают ручной подрежим. Авто здесь — для «По времени», челнока и шорт-трека.", color = RaceColors.secondary, fontSize = 12.sp)
            IntField("Отрезков челнока", ui.settings.segments) { vm.updateSettings(ui.settings.copy(segments = it.coerceIn(1, 99))) }
            IntField("Показ результата, с", ui.settings.displayTime) { vm.updateSettings(ui.settings.copy(displayTime = it.coerceIn(1, 99))) }
            TextButton(onClick = { vm.updateSettings(ui.settings.copy(splits = !ui.settings.splits)) }) {
                Text(if (ui.settings.splits) "Промежуточные: время отрезков" else "Промежуточные: время от старта", color = RaceColors.text)
            }
            Text("Дата и время телефона уходят на стартовый датчик: #c, пауза, #d, на границе секунды #t. Если датчиков два — следом сверка #T и сброс.", color = RaceColors.secondary, fontSize = 12.sp)
            SmallAction("Поставить время", RaceColors.accent) { vm.sendClock() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Аккумулятор", RaceColors.cardHi) { vm.sendCommand(Cmd.battery) }
                SmallAction("Версия", RaceColors.cardHi) { vm.sendCommand(Cmd.version) }
                SmallAction("Радио", RaceColors.cardHi) { vm.sendCommand(Cmd.radio) }
            }
            ui.radio?.let { Text(it, color = RaceColors.text, fontSize = 13.sp) }
        }
        if (topic == "service") Section("Отчёты о сбоях") {
            SmallAction(
                if (ui.crashReports) "Отправлять отчёты о сбоях: включено" else "Отправлять отчёты о сбоях",
                if (ui.crashReports) RaceColors.accent else RaceColors.cardHi,
            ) { vm.setCrashReports(!ui.crashReports) }
            SmallAction(
                if (ui.crashTestSent) "Тестовый отчёт отправлен" else "Отправить тестовый отчёт",
                if (ui.crashReports) RaceColors.cardHi else RaceColors.card,
            ) { vm.sendCrashTest() }
            Text(CrashReports.FOOTER, color = RaceColors.secondary, fontSize = 12.sp)
            Text("Отчёт уходит в тот же проект, что на iPhone. Фамилии, номера, результаты и адреса запросов в него не попадают. Без интернета он лежит на телефоне.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "link" || topic == "connect") Section("Мост") {
            Text("Команды @scan, @connect, @status, @ver, @wifi, @diag, @bat — как в приложении на iPhone.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Найти датчики", RaceColors.accent) { vm.scanSensors() }
                SmallAction("Состояние", RaceColors.cardHi) { vm.sendCommand("@status") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Версия моста", RaceColors.cardHi) { vm.sendCommand("@ver") }
                SmallAction("Диагностика", RaceColors.cardHi) { vm.sendCommand("@diag") }
                SmallAction("Wi-Fi", RaceColors.cardHi) { vm.sendCommand("@wifi") }
            }
            ui.wifiInfo?.let { Text(it, color = RaceColors.text, fontSize = 13.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Один телефон: вкл", RaceColors.cardHi) { vm.sendCommand("@wifi single on") }
                SmallAction("выкл", RaceColors.cardHi) { vm.sendCommand("@wifi single off") }
            }
            SmallAction("Отключить датчик", RaceColors.worst) { vm.disconnectSensor() }
            if (ui.scanningSensors) Text("Мост ищет Bluetooth-устройства…", color = RaceColors.wait, fontSize = 13.sp)
            ui.devices.forEach { line ->
                val mac = line.split("  ").getOrNull(1)?.trim().orEmpty()
                TextButton(onClick = { if (mac.isNotEmpty()) vm.connectSensor(mac) }, modifier = Modifier.fillMaxWidth()) {
                    Text(line, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }
        }
        if (topic == "link" || topic == "connect") Section("Журнал связи") {
            if (ui.log.isEmpty()) Text("Пока пусто", color = RaceColors.secondary, fontSize = 13.sp)
            ui.log.take(40).forEach { line ->
                Text(line, color = RaceColors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun StatusRow(ui: UiState, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(14.dp)).padding(12.dp).clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val dot = when {
            ui.demo -> RaceColors.wait
            ui.authFailed -> RaceColors.worst
            ui.linkReady && ui.canSend -> RaceColors.best
            ui.linkReady -> RaceColors.worst
            else -> RaceColors.worst
        }
        Text("●", color = dot, fontSize = 14.sp)
        Column(Modifier.weight(1f)) {
            Text(ui.linkTitle, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(ui.bridgeTitle, color = RaceColors.secondary, fontSize = 12.sp)
            if (ui.sensorLine.isNotEmpty()) Text(ui.sensorLine, color = RaceColors.text, fontSize = 12.sp)
        }
        ui.battery?.let { Text(it.substringBefore(" ·"), color = if (ui.batteryLow) RaceColors.worst else RaceColors.text, fontFamily = FontFamily.Monospace) }
    }
}

@Composable
private fun Banner(text: String, vm: ConsoleViewModel) {
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(14.dp)).padding(12.dp)) {
        Text(text, color = RaceColors.wait, fontSize = 14.sp)
        TextButton(onClick = vm::dismissBanner) { Text("Скрыть", color = RaceColors.secondary) }
    }
}

@Composable
private fun BibLine(bib: Int, fromList: Boolean, name: String?) {
    Text(
        if (bib == 0) "№" else "№ ${Cmd.pad(bib, 3)}",
        color = if (fromList) RaceColors.text.copy(alpha = 0.75f) else RaceColors.text,
        fontSize = 56.sp,
        fontWeight = FontWeight.Black,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
    )
    if (!name.isNullOrBlank()) {
        Text(name, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

@Composable
private fun QueueRow(ui: UiState, vm: ConsoleViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("ДАЛЬШЕ ПО СПИСКУ", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ui.queue.forEach { athlete ->
                val running = ui.course.any { it.bib == athlete.bib }
                val chosen = ui.shownBib == athlete.bib
                Button(
                    onClick = { vm.pickBib(athlete.bib) },
                    enabled = !running,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (chosen) RaceColors.accent else RaceColors.cardHi,
                        contentColor = if (chosen) Color.Black else RaceColors.text,
                    ),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Cmd.pad(athlete.bib, 3), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                        Text(if (running) "на трассе" else athlete.lastName, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
        Text("Порядок номера в блоке: в начало или на место левее.", color = RaceColors.secondary, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("В начало", RaceColors.cardHi) { vm.moveQueue(ui.shownBib, "first") }
            SmallAction("Левее", RaceColors.cardHi) { vm.moveQueue(ui.shownBib, "left") }
            SmallAction("Правее", RaceColors.cardHi) { vm.moveQueue(ui.shownBib, "right") }
        }
    }
}

@Composable
private fun BlockerCard(ui: UiState, vm: ConsoleViewModel) {
    Column(
        Modifier.fillMaxWidth().background(RaceColors.worst.copy(alpha = 0.12f), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Нельзя стартовать — время потеряется", color = RaceColors.worst, fontWeight = FontWeight.Bold)
        ui.blockers.forEach { check ->
            Text(check.title, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            Text(check.detail, color = RaceColors.secondary, fontSize = 13.sp)
            if (check.action != null) {
                TextButton(onClick = { vm.readinessAction(check) }) { Text(check.action, color = RaceColors.accent) }
            }
        }
        TextButton(onClick = vm::overrideBlockers) { Text("Стартовать всё равно", color = RaceColors.worst) }
    }
}

@Composable
private fun PultBlockCard(vm: ConsoleViewModel) {
    Column(
        Modifier.fillMaxWidth().background(RaceColors.wait.copy(alpha = 0.12f), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Стартом управляет пульт", color = RaceColors.wait, fontWeight = FontWeight.Bold)
        Text(
            "Номер и «старт готов» с телефона сбили бы взвод пульта. Стартуйте с пульта или дождитесь, пока у него опустеют очередь и трасса.",
            color = RaceColors.secondary,
            fontSize = 13.sp,
        )
        TextButton(onClick = vm::overridePult) { Text("Стартовать всё равно", color = RaceColors.wait) }
    }
}

@Composable
private fun RolePicker(ui: UiState, vm: ConsoleViewModel) {
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(14.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Этот телефон", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PhoneRole.entries.forEach { role ->
                SmallAction(role.title, if (ui.role == role) RaceColors.accent else RaceColors.cardHi) { vm.setRole(role) }
            }
        }
        Text(ui.role.hint, color = RaceColors.secondary, fontSize = 12.sp)
    }
}

@Composable
private fun EditRight(right: String) {
    val (text, color) = when (right) {
        "waiting" -> "Правки ждут разрешения: на стартовом телефоне нажмите «Разрешить»" to RaceColors.wait
        "denied" -> "Стартовый телефон не разрешил правки с этого телефона" to RaceColors.worst
        "applied" -> "Правки с этого телефона разрешены" to RaceColors.best
        else -> return
    }
    Text(text, color = color, fontSize = 13.sp)
}

@Composable
private fun ReadinessPage(ui: UiState, vm: ConsoleViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Готовность", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.openReadiness(false) }) { Text("Закрыть", color = RaceColors.text) }
        }
        TextButton(onClick = vm::refreshReadiness) { Text("Проверить всё", color = RaceColors.accent) }
        Text("Пробный заезд", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
        TrialStep(ui, vm, showArm = true)
        ui.readiness.forEach { check -> CheckRow(check, vm) }
        Text(
            "Зелёное — работает, жёлтое — проверьте, красное — не будет результатов. Серое — данных нет.",
            color = RaceColors.secondary,
            fontSize = 12.sp,
        )
        ui.pultLine?.let { Text(it, color = RaceColors.text, fontSize = 14.sp) }
    }
}

@Composable
private fun CheckRow(check: ReadinessCheck, vm: ConsoleViewModel) {
    val color = when (check.state) {
        CheckState.OK -> RaceColors.best
        CheckState.WARN -> RaceColors.wait
        CheckState.BAD -> RaceColors.worst
        CheckState.UNKNOWN -> RaceColors.secondary
    }
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(14.dp)).padding(12.dp)) {
        Text(check.title, color = color, fontWeight = FontWeight.Bold)
        Text(check.detail, color = RaceColors.secondary, fontSize = 13.sp)
        if (check.action != null) {
            TextButton(onClick = { vm.readinessAction(check) }) { Text(check.action, color = RaceColors.accent) }
        }
    }
}

@Composable
private fun Keypad(onKey: (String) -> Unit) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("C", "0", "⌫"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    Button(
                        onClick = { onKey(key) },
                        modifier = Modifier.weight(1f).height(64.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RaceColors.cardHi,
                            contentColor = if (key == "C") RaceColors.worst else Color.White,
                        ),
                    ) {
                        Text(
                            key,
                            color = if (key == "C") RaceColors.worst else Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrialStep(ui: UiState, vm: ConsoleViewModel, showArm: Boolean) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ui.trialRunningAt) {
        if (ui.trialRunningAt == null) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(100)
        }
    }
    if (ui.trialBlock.isNotEmpty()) {
        Text(ui.trialBlock, color = RaceColors.wait, fontWeight = FontWeight.SemiBold)
    }
    if (ui.trialText.isNotEmpty()) Text(ui.trialText, color = RaceColors.text, fontSize = 16.sp)
    val started = ui.trialRunningAt
    if (started != null) {
        val seconds = (now - started).coerceAtLeast(0) / 1000.0
        Text(
            String.format(java.util.Locale.US, "%.1f с", seconds),
            color = RaceColors.text,
            fontSize = 44.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
        )
    }
    if (showArm && ui.trialArmTitle.isNotEmpty()) {
        Button(
            onClick = vm::armTrial,
            enabled = ui.trialCanArm,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = RaceColors.accent,
                contentColor = Color.Black,
                disabledContainerColor = RaceColors.cardHi,
                disabledContentColor = RaceColors.secondary,
            ),
        ) { Text(ui.trialArmTitle, fontWeight = FontWeight.Bold) }
    }
    if (ui.trialDemoFinish) {
        SmallAction("ФИНИШ (демо)", RaceColors.best, Modifier.fillMaxWidth()) { vm.finishDemoTrial() }
    }
    if (ui.trialCanCancel) {
        SmallAction("Отменить", RaceColors.cardHi, Modifier.fillMaxWidth()) { vm.cancelTrial() }
    }
}

@Composable
private fun CourseCard(ui: UiState, now: Long, vm: ConsoleViewModel) {
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("НА ТРАССЕ · ${ui.course.size}", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        val turn = ui.variant == RaceVariant.TURN && !ui.demo
        ui.course.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("№ ${Cmd.pad(s.bib, 3)}", color = if (s.bib == ui.nextFinisher) RaceColors.accent else RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp, fontFamily = FontFamily.Monospace)
                    val name = (ui.queue + ui.athletes).firstOrNull { it.bib == s.bib }?.name
                    if (!name.isNullOrBlank()) Text(name, color = RaceColors.text, fontSize = 14.sp)
                    Text(courseLabel(s, ui.course, now), color = RaceColors.secondary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                }
                val show = ui.role != PhoneRole.WATCH && (!turn || s.crossedAt == null || s.bib == ui.nextFinisher)
                if (show) {
                    TextButton(onClick = { vm.manualFinish(s.bib) }) { Text("ФИНИШ", color = RaceColors.best, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { vm.askDnf(s.bib) }) { Text("DNF", color = RaceColors.worst, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun LastResult(row: ProtocolEntry) {
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(16.dp)).padding(14.dp)) {
        Text("ПОСЛЕДНИЙ", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(row.display, color = RaceColors.text, fontSize = 40.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
        Text(row.bib?.let { "№ ${Cmd.pad(it, 3)}" } ?: "без номера", color = RaceColors.secondary)
        if (row.note.contains("Проверить")) Text(row.note, color = RaceColors.wait, fontSize = 13.sp)
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title.uppercase(), color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
internal fun SmallAction(title: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val light = RaceColors.appearance == ConsoleAppearance.LIGHT ||
        RaceColors.appearance == ConsoleAppearance.SNOW ||
        (RaceColors.appearance == ConsoleAppearance.SYSTEM && !RaceColors.systemInDark)
    val ink = if (color == RaceColors.accent || color == RaceColors.wait || light) Color.Black else Color.White
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = ink),
    ) {
        Text(title, color = ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
private fun GoalRow(ui: UiState, vm: ConsoleViewModel) {
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf("") }
    SmallAction("Цель и ориентир", RaceColors.accent, Modifier.fillMaxWidth()) { open = true }
    if (ui.goalLine.isNotEmpty()) Text(ui.goalLine, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = RaceColors.card,
            title = { Text("Цель и ориентир", color = RaceColors.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Цель — на эту тренировку. Пустое поле снимает цель. Ориентир сохраняется сразу.", color = RaceColors.secondary, fontSize = 12.sp)
                    Field("Например 1:01.50", text) { text = it }
                    if (ui.benchmarkLine.isNotEmpty()) Text(ui.benchmarkLine, color = RaceColors.secondary, fontSize = 13.sp)
                    ui.benchmarkChoices.forEach { choice ->
                        TextButton(onClick = { vm.setBenchmark(choice.bib) }) { Text(choice.label, color = RaceColors.accent) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { saved = vm.setGoal(text); open = false }) { Text("Сохранить", color = RaceColors.accent) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Отмена", color = RaceColors.secondary) } },
        )
    }
    if (saved.isNotEmpty()) {
        Text(
            saved,
            color = if (saved.startsWith("Цель №") && !saved.contains("снята") && !saved.startsWith("Сначала") && !saved.startsWith("Не разобрал")) RaceColors.best else RaceColors.wait,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (ui.benchmarkLine.isNotEmpty()) Text(ui.benchmarkLine, color = RaceColors.secondary, fontSize = 13.sp)
}

@Composable
private fun BracketPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onHeat: () -> Unit = {}) {
    InfoPage(if (ui.bracketText.isEmpty()) "Сетка на вылет" else "Сетка", onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Параллель на вылет", RaceColors.accent) { vm.makeBracket(false) }
            SmallAction("Сноуборд-кросс", RaceColors.cardHi) { vm.makeBracket(true) }
        }
        if (ui.bracketText.isEmpty()) {
            Text("Сетки ещё нет. Номера берутся из результатов или из списка на сегодня.", color = RaceColors.secondary)
        } else {
            Text(ui.bracketText, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
        ui.heat?.let {
            SmallAction("Заезд отдельно", RaceColors.accent, Modifier.fillMaxWidth(), onHeat)
        }
    }
}

@Composable
private fun HeatForm(heat: HeatDraft, vm: ConsoleViewModel) {
    val first = remember(heat.id) { mutableStateMapOf<Int, String>() }
    val second = remember(heat.id) { mutableStateMapOf<Int, String>() }
    Text(heat.title, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    heat.bibs.forEach { bib ->
        val label = "№ ${Cmd.pad(bib, 3)}"
        if (heat.parallel) {
            Field("$label заезд 1", first[bib].orEmpty()) { first[bib] = it }
            Field("$label заезд 2", second[bib].orEmpty()) { second[bib] = it }
        } else {
            Field("$label место", first[bib].orEmpty()) { first[bib] = it }
        }
    }
    Text("Пусто — заезда не было. dnf, dsq или dns — статус.", color = RaceColors.secondary, fontSize = 12.sp)
    SmallAction("Сохранить заезд", RaceColors.accent) {
        vm.saveHeat(heat.id, heat.bibs.associateWith { bib -> first[bib].orEmpty() to second[bib].orEmpty() })
    }
}

@Composable
internal fun Field(label: String, value: String, password: Boolean = false, number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors(),
    )
}

@Composable
private fun IntField(label: String, value: Int, onChange: (Int) -> Unit) {
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { raw -> raw.filter { it.isDigit() }.take(4).toIntOrNull()?.let(onChange) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
        colors = fieldColors(),
    )
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = RaceColors.text,
    unfocusedTextColor = RaceColors.text,
    focusedBorderColor = RaceColors.accent,
    unfocusedBorderColor = RaceColors.cardHi,
    focusedLabelColor = RaceColors.accent,
    unfocusedLabelColor = RaceColors.secondary,
    cursorColor = RaceColors.accent,
)

private fun finishRule(variant: RaceVariant): String = when (variant) {
    RaceVariant.TURN -> "финиш — первому стартовавшему"
    RaceVariant.PARALLEL -> "финиш — по дорожке"
    RaceVariant.SKI, RaceVariant.TIME_TRIAL -> "финиш — тому, кто ушёл со старта"
    RaceVariant.SHUTTLE, RaceVariant.SHORT_TRACK -> "финиш — по времени старта"
}

private fun courseLabel(s: Starter, course: List<Starter>, now: Long): String {
    val crossed = s.crossedAt
    if (crossed != null) return TimeFormat.format((now - crossed) / 1000.0)
    val last = course.indexOfLast { it.crossedAt != null }
    val i = course.indexOfFirst { it.bib == s.bib }
    return if (last >= 0 && i in 0 until last) "не ушёл со старта?" else "ждёт старта"
}

private fun placeOf(row: ProtocolEntry, all: List<ProtocolEntry>): Int? {
    if (!row.countsOnBoard()) return null
    val seconds = row.seconds ?: return null
    return all.filter { it.countsOnBoard() }.mapNotNull { it.seconds }.count { it < seconds - 0.005 } + 1
}

@Composable
private fun BackupPage(vm: ConsoleViewModel, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var message by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<DataBackup.Bundle?>(null) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        val name = uri.lastPathSegment ?: "файл"
        val bundle = text?.let { vm.readBackup(it, name) }
        if (bundle == null) message = "Файл «$name» не читается как копия «СплитТайм SBL»."
        else pending = bundle
    }
    pending?.let { bundle ->
        val fresh = vm.backupNewCount(bundle)
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = RaceColors.card,
            title = {
                Text(
                    "В файле «${bundle.name}» результатов: ${bundle.results.size}, новых для этого телефона: $fresh.",
                    color = RaceColors.text,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bundle.rosters != null) {
                        SmallAction("Результаты и списки спортсменов (заменить списки)", RaceColors.accent, Modifier.fillMaxWidth()) {
                            message = vm.applyBackup(bundle, true)
                            pending = null
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    message = vm.applyBackup(bundle, false)
                    pending = null
                }) { Text("Добавить результаты", color = RaceColors.accent) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("Отмена", color = RaceColors.text) }
            },
        )
    }
    InfoPage(DataBackup.TITLE, onBack) {
        Text(DataBackup.SAVE_HEADER, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        SmallAction(DataBackup.SAVE, RaceColors.accent, Modifier.fillMaxWidth()) {
            val file = vm.writeBackupShare()
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = android.content.ClipData.newRawUri("копия", uri)
            }
            context.startActivity(android.content.Intent.createChooser(send, DataBackup.SAVE))
        }
        Text(DataBackup.SAVE_FOOTER, color = RaceColors.secondary, fontSize = 13.sp)
        Text(DataBackup.RESTORE_HEADER, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        SmallAction(DataBackup.RESTORE, RaceColors.cardHi, Modifier.fillMaxWidth()) {
            pick.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
        }
        vm.dayCopies().forEach { (title, path) ->
            SmallAction(title, RaceColors.cardHi, Modifier.fillMaxWidth()) {
                val bundle = vm.readDayCopy(path)
                if (bundle == null) message = "Файл «$title» не читается как копия «СплитТайм SBL»."
                else pending = bundle.copy(name = title)
            }
        }
        Text(DataBackup.RESTORE_FOOTER, color = RaceColors.secondary, fontSize = 13.sp)
        if (message.isNotEmpty()) Text(message, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TrainingHome(
    ui: UiState,
    vm: ConsoleViewModel,
    onSetup: () -> Unit,
    onParents: () -> Unit,
    onWizard: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(8.dp))
        StatusRow(ui) { vm.openReadiness(true) }
        if (ui.demo) Text("Демо-режим: команды на мост не уходят.", color = RaceColors.accent, fontWeight = FontWeight.SemiBold)
        ui.banner?.let { Banner(it, vm) }
        SmallAction("Новая гонка или тренировка", RaceColors.accent, Modifier.fillMaxWidth(), onSetup)
        Text("Список участников, режим, старт", color = RaceColors.secondary, fontSize = 14.sp)
        Text(
            if (ui.results.isEmpty()) {
                "Здесь будет номеронабиратель и табло. Нажмите плашку, отметьте участников и начните тренировку или соревнование."
            } else {
                "Тренировка закончена. Результаты — на вкладке «Протокол» и в «Ещё» → «Статистика». Чтобы стартовать снова, нажмите плашку."
            },
            color = RaceColors.secondary,
            fontSize = 14.sp,
        )
        SmallAction("QR-код для родителей", RaceColors.cardHi, Modifier.fillMaxWidth(), onParents)
        SmallAction("Подключить по шагам", RaceColors.cardHi, Modifier.fillMaxWidth(), onWizard)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun NewSessionPage(
    ui: UiState,
    vm: ConsoleViewModel,
    onCancel: () -> Unit,
    onModes: () -> Unit,
    onRoster: () -> Unit,
    onStarted: () -> Unit,
) {
    var kind by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    var extra by remember { mutableStateOf<String?>(null) }
    if (extra == "bracket") {
        BracketPage(ui, vm, onBack = { extra = null })
        return
    }
    if (extra == "start-list") {
        StartListPage(vm) { extra = null }
        return
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = RaceColors.card,
            title = { Text("Удалить все прошлые результаты?", color = RaceColors.text) },
            text = { Text("Будет удалено результатов: ${ui.results.count { it.bib != Cmd.TRIAL_BIB }}. Отменить нельзя.", color = RaceColors.secondary) },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearProtocol()
                    vm.beginTraining()
                    confirmDelete = false
                    onStarted()
                }) { Text("Удалить и начать", color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    if (kind == 1) {
        Column(Modifier.fillMaxSize()) {
            TextButton(onClick = onCancel) { Text("Отмена", color = RaceColors.accent) }
            Text("Новая гонка или тренировка", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 4.dp))
            Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Тренировка", RaceColors.cardHi, Modifier.weight(1f)) { kind = 0 }
                SmallAction("Соревнование", RaceColors.accent, Modifier.weight(1f)) { kind = 1 }
            }
            Box(Modifier.weight(1f)) { SettingsScreen(ui, vm, "today", onNavigate = { extra = it }) }
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onCancel) { Text("Отмена", color = RaceColors.accent) }
        Text("Новая гонка или тренировка", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Тренировка", RaceColors.accent, Modifier.weight(1f)) { kind = 0 }
            SmallAction("Соревнование", RaceColors.cardHi, Modifier.weight(1f)) { kind = 1 }
        }
        RolePicker(ui, vm)
        SmallAction(if (ui.gloves) "Режим «В перчатках»: включён" else "Режим «В перчатках»", if (ui.gloves) RaceColors.accent else RaceColors.cardHi, Modifier.fillMaxWidth()) {
            vm.setGloves(!ui.gloves)
        }
        Text("Крупные кнопки; на экране только номер, СТАРТ, «На трассе» и последнее время.", color = RaceColors.secondary, fontSize = 12.sp)
        MenuCard("Режим", ui.variant.title, onModes)
        MenuCard("Список на тренировку", "${ui.todayBibs.size} из ${ui.athletes.size}", onRoster)
        Text(
            if (ui.role == PhoneRole.WATCH) {
                "Вы только смотрите: табло начнётся заново, на датчик ничего не отправится. Закончить тренировку и менять записи в этой роли нельзя."
            } else if (ui.pultBlocked) {
                "Табло и номера стартующих начнутся заново; датчик не сбрасывается — стартами управляет пульт. Прошлые результаты останутся в «Статистике»."
            } else {
                "Табло и номера стартующих начнутся заново. Прошлые результаты останутся в «Статистике»."
            },
            color = RaceColors.secondary,
            fontSize = 13.sp,
        )
        SmallAction("Начать тренировку", RaceColors.accent, Modifier.fillMaxWidth()) {
            vm.beginTraining()
            onStarted()
        }
        if (ui.results.any { it.bib != Cmd.TRIAL_BIB } && ui.role != PhoneRole.WATCH) {
            TextButton(onClick = { confirmDelete = true }) {
                Text("Начать и удалить все прошлые результаты…", color = RaceColors.worst)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ModeFlow(
    page: String?,
    ui: UiState,
    vm: ConsoleViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onChosen: () -> Unit,
) {
    val variant = RaceVariant.entries.firstOrNull { it.storage == page }
    if (variant == null) {
        InfoPage("Режим гонки", onBack) {
            RaceVariant.entries.forEach { item ->
                val mark = if (ui.variant == item) " · ВЫБРАН" else ""
                MenuCard(item.title, item.subtitle + mark) { onOpen(item.storage) }
            }
        }
        return
    }
    val blocked = ui.pultBlocked && ui.variant != variant
    InfoPage(variant.title, onBack) {
        Text(variant.subtitle, color = RaceColors.secondary)
        Text("Как работает", color = RaceColors.accent, fontWeight = FontWeight.Bold)
        ModeInfo.details(variant).forEachIndexed { index, line ->
            Text("${index + 1}. $line", color = RaceColors.text, fontSize = 14.sp)
        }
        Text("Что нужно", color = RaceColors.text, fontWeight = FontWeight.Bold)
        Text(ModeInfo.equipment(variant), color = RaceColors.text, fontSize = 14.sp)
        Text("Команда датчику: ${vm.modePreview(variant)}", color = RaceColors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        if (!ui.canSend && !ui.demo) {
            Text("Датчик не подключён: режим выберется в приложении, а команды датчику уйдут, когда нажмёте «Настроить датчик» на вкладке «Тренировка».", color = RaceColors.accent, fontSize = 13.sp)
        }
        if (blocked) {
            Text("Пульт ведёт старты — режим можно сменить, когда у пульта опустеют очередь и трасса.", color = RaceColors.wait, fontSize = 13.sp)
        }
        SmallAction(ModeInfo.chooseTitle(ui.variant == variant), if (blocked) RaceColors.cardHi else RaceColors.accent, Modifier.fillMaxWidth()) {
            if (!blocked) {
                vm.chooseVariant(variant)
                onChosen()
            }
        }
    }
}

@Composable
private fun TodayPage(
    ui: UiState,
    vm: ConsoleViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onTraining: () -> Unit,
) {
    var kind by remember { mutableStateOf(if (ui.competitionLine.isNotEmpty()) "competition" else "training") }
    LaunchedEffect(ui.competitionLine) {
        if (ui.competitionLine.isNotEmpty()) kind = "competition"
    }
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack) { Text("Назад", color = RaceColors.accent) }
        Text("Тренировка и соревнование", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.padding(horizontal = 12.dp))
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Тренировка", if (kind == "training") RaceColors.accent else RaceColors.cardHi, Modifier.weight(1f)) {
                if (ui.competitionLine.isEmpty()) kind = "training"
            }
            SmallAction("Соревнование", if (kind == "competition") RaceColors.accent else RaceColors.cardHi, Modifier.weight(1f)) { kind = "competition" }
        }
        if (ui.competitionLine.isNotEmpty()) {
            Text("Идёт соревнование — тренировку можно начать, когда оно закончится.", color = RaceColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
        }
        if (kind == "training") {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (ui.trainingOpen) "Тренировка идёт" else "Тренировка не начата", color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                if (ui.role == PhoneRole.WATCH && ui.trainingOpen) {
                    Text("Роль «Я смотрю»: закончить можно с телефона на старте.", color = RaceColors.secondary, fontSize = 13.sp)
                } else if (ui.trainingOpen) {
                    SmallAction("Закончить тренировку", RaceColors.worst, Modifier.fillMaxWidth()) { vm.endTraining() }
                } else {
                    SmallAction("Начать тренировку", RaceColors.accent, Modifier.fillMaxWidth(), onTraining)
                }
                Text("Подготовка", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
                MenuCard("Спортсмены", "${ui.todayBibs.size} из ${ui.athletes.size}") { onOpen("roster") }
                MenuCard("Режим", ui.variant.title) { onOpen("modes") }
                MenuCard("Условия", "трасса, погода, мазь") { onOpen("conditions") }
                Text("Инструменты", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
                SmallAction(if (ui.voiceOn) "Голос: включён" else "Голос: выключен", if (ui.voiceOn) RaceColors.accent else RaceColors.cardHi, Modifier.fillMaxWidth()) {
                    vm.setVoice(!ui.voiceOn)
                }
                if (ui.pultSeen) MenuCard("Пульт", "очередь и интервалы") { onOpen("pult") }
                MenuCard("Видео", "трассы") { onOpen("video") }
                MenuCard("Родителям", "результаты") { onOpen("parents") }
                MenuCard("Тренерам", "общая сессия") { onOpen("coaches") }
                Spacer(Modifier.height(12.dp))
            }
        } else {
            Box(Modifier.weight(1f)) { SettingsScreen(ui, vm, "today", onNavigate = onOpen) }
        }
    }
}

@Composable
private fun ConditionsPage(vm: ConsoleViewModel, onBack: () -> Unit) {
    val saved = remember { vm.conditions() }
    var track by remember { mutableStateOf(saved.getOrElse(0) { "" }) }
    var weather by remember { mutableStateOf(saved.getOrElse(1) { "" }) }
    var temperature by remember { mutableStateOf(saved.getOrElse(2) { "" }) }
    var wax by remember { mutableStateOf(saved.getOrElse(3) { "" }) }
    var note by remember { mutableStateOf("") }
    InfoPage("Условия", onBack) {
        Text("Трасса, погода и мазь этой тренировки. Текст сохраняется на телефоне.", color = RaceColors.secondary, fontSize = 13.sp)
        Field("Трасса", track) { track = it }
        Field("Погода и снег", weather) { weather = it }
        Field("Температура", temperature) { temperature = it }
        Field("Мазь", wax) { wax = it }
        var weatherNote by remember { mutableStateOf("") }
        SmallAction("Подставить погоду", RaceColors.cardHi, Modifier.fillMaxWidth()) {
            weatherNote = "Запрос погоды…"
            vm.fetchWeather { now ->
                if (now == null) {
                    weatherNote = "Место телефона ещё не известно или сервис погоды не ответил"
                } else {
                    weather = WeatherNow.weatherText(now)
                    temperature = WeatherNow.temperatureText(now)
                    weatherNote = "Погода подставлена, её можно поправить"
                }
            }
        }
        SmallAction("Сохранить", RaceColors.accent, Modifier.fillMaxWidth()) {
            vm.saveConditions(track, weather, temperature, wax)
            note = "Условия записаны"
        }
        if (weatherNote.isNotEmpty()) Text(weatherNote, color = RaceColors.secondary, fontSize = 13.sp)
        if (note.isNotEmpty()) Text(note, color = RaceColors.best, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ProtocolShare(ui: UiState, vm: ConsoleViewModel, context: android.content.Context) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallAction("Excel (.xlsx) — статистика и графики", RaceColors.cardHi, Modifier.fillMaxWidth()) { vm.exportShare("xlsx") }
        SmallAction("PDF — протокол с логотипом", RaceColors.cardHi, Modifier.fillMaxWidth()) { vm.exportShare("pdf") }
        SmallAction("CSV — протокол (номера и попытки)", RaceColors.cardHi, Modifier.fillMaxWidth()) {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_TEXT, vm.protocolCsv())
            }
            context.startActivity(android.content.Intent.createChooser(send, "CSV — протокол (номера и попытки)"))
        }
        SmallAction("FIS XML — для программ соревнований", RaceColors.cardHi, Modifier.fillMaxWidth()) { vm.exportShare("fis") }
        SmallAction("Отправить на Яндекс Диск", RaceColors.accent, Modifier.fillMaxWidth()) { vm.uploadToDisk() }
        SmallAction("Опубликовать протокол (ссылка)", RaceColors.accent, Modifier.fillMaxWidth()) { vm.uploadToDisk(true) }
        if (ui.diskMessage.isNotEmpty()) Text(ui.diskMessage, color = RaceColors.secondary, fontSize = 13.sp)
    }
}

@Composable
private fun TodayRosterForm(ui: UiState, vm: ConsoleViewModel) {
    var bib by remember { mutableStateOf(ui.draftBib) }
    var last by remember { mutableStateOf(ui.draftLast) }
    var first by remember { mutableStateOf(ui.draftFirst) }
    var year by remember { mutableStateOf(ui.draftYear) }
    var gender by remember { mutableStateOf(if (ui.draftGender == "Ж") "Ж" else "М") }
    var formNote by remember { mutableStateOf("") }
    Text("${ui.todayBibs.size} из ${ui.athletes.size} на сегодня", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    Text("Отмеченный первым, кого нет на трассе, встаёт в блок «СТАРТ».", color = RaceColors.secondary, fontSize = 12.sp)
    Field("Номер", bib, number = true) { bib = it.filter { ch -> ch.isDigit() }.take(3) }
    Field("Фамилия", last) { last = it }
    Field("Имя", first) { first = it }
    Field("Год рождения", year, number = true) { year = it.filter { ch -> ch.isDigit() }.take(4) }
    Text("Пол", color = RaceColors.secondary, fontSize = 12.sp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallAction("М", if (gender == "М") RaceColors.accent else RaceColors.cardHi, Modifier.weight(1f)) {
            gender = "М"
            vm.setDraft(gender = "М")
        }
        SmallAction("Ж", if (gender == "Ж") RaceColors.accent else RaceColors.cardHi, Modifier.weight(1f)) {
            gender = "Ж"
            vm.setDraft(gender = "Ж")
        }
    }
    Text(if (gender == "Ж") "Женский" else "Мужской", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    SmallAction("В список на сегодня", RaceColors.accent, Modifier.fillMaxWidth()) {
        val problem = vm.addAthlete(bib, last, first, year, gender)
        if (problem == null) {
            formNote = "В списке на сегодня: № ${Cmd.pad(bib.toIntOrNull() ?: 0, 3)} $last $first"
            bib = ""
            last = ""
            first = ""
            year = ""
        } else {
            formNote = problem
        }
    }
    if (formNote.isNotEmpty()) {
        Text(formNote, color = if (formNote.startsWith("В списке")) RaceColors.best else RaceColors.wait, fontWeight = FontWeight.SemiBold)
    }
    ui.athletes.forEach { athlete ->
        val on = athlete.bib in ui.todayBibs
        TextButton(onClick = { vm.setToday(athlete.bib, !on) }, modifier = Modifier.fillMaxWidth()) {
            Text(
                (if (on) "✓ " else "○ ") + "${Cmd.pad(athlete.bib, 3)}  ${athlete.name}  ${athlete.gender.mark}",
                color = if (on) RaceColors.best else RaceColors.text,
            )
        }
    }
}

@Composable
private fun RosterListsBody(ui: UiState, vm: ConsoleViewModel, onOpen: (String) -> Unit = {}) {
    Text("${ui.athletes.size} в эталоне", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    MenuCard("Все спортсмены", "эталон") { onOpen("master") }
    MenuCard("Вставить списком", "из Excel или заметок") { onOpen("paste") }
    MenuCard("Сравнение спортсменов", "лучшее и разброс") { onOpen("compare") }
    var raw by remember { mutableStateOf("") }
    Field("номер; Фамилия; Имя; год; пол", raw) { raw = it }
    SmallAction("Загрузить список", RaceColors.cardHi, Modifier.fillMaxWidth()) { vm.importAthletes(raw) }
}

@Composable
private fun AthleteCardPage(ui: UiState, bib: Int, onBack: () -> Unit) {
    val athlete = ui.athletes.firstOrNull { it.bib == bib }
    val attempts = ui.results.filter { it.bib == bib && it.bib != Cmd.TRIAL_BIB }
    InfoPage(athlete?.name?.ifEmpty { null } ?: "№ $bib", onBack) {
        Text("${Cmd.pad(bib, 3)}  ${athlete?.name.orEmpty()}", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        athlete?.let { Text(it.details, color = RaceColors.secondary) }
        Text("Сегодня", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
        AttemptChart(AttemptSeries.times(attempts, bib))
        if (attempts.isEmpty()) Text("Сегодня ещё не ехал", color = RaceColors.secondary)
        attempts.forEachIndexed { index, row ->
            Text("Попытка ${index + 1}: ${row.display}", color = RaceColors.text)
        }
    }
}
