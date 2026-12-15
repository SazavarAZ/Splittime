package ru.fotofinish.splittime.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import ru.fotofinish.splittime.protocol.BoardPool
import ru.fotofinish.splittime.protocol.ProtocolWindow
import ru.fotofinish.splittime.protocol.ResultsBoard
import ru.fotofinish.splittime.protocol.ScreenCopy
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
import ru.fotofinish.splittime.protocol.AthleteCompare
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TrainingBoard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetPage(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = Color.Transparent,
        contentColor = RaceColors.text,
        dragHandle = null,
        shape = androidx.compose.ui.graphics.RectangleShape,
        tonalElevation = 0.dp,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(top = 10.dp)
                .background(RaceColors.background, androidx.compose.foundation.shape.RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                .padding(top = 6.dp),
        ) { content() }
    }
}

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
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(life) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) vm.refreshWifiLink("возврат в приложение")
        }
        life.lifecycle.addObserver(observer)
        onDispose { life.lifecycle.removeObserver(observer) }
    }
    var tab by remember { mutableIntStateOf(0) }
    var openSetup by remember { mutableStateOf(false) }
    var morePending by remember { mutableStateOf<List<String>?>(null) }
    var athletePending by remember { mutableStateOf<String?>(null) }
    var joinOpen by remember { mutableStateOf(false) }
    var joinSeen by remember { mutableStateOf(false) }
    var remoteWatch by remember { mutableStateOf<String?>(null) }
    var remoteBoard by remember { mutableStateOf(false) }
    DisposableEffect(activity) {
        activity?.onCoachLink = { link -> remoteWatch = link }
        onDispose { activity?.onCoachLink = null }
    }
    LaunchedEffect(ui.observer) {
        if (ui.observer && !joinSeen) joinOpen = true
        if (!ui.observer) joinSeen = false
    }
    var hubOpen by remember { mutableStateOf(false) }
    val openGuides = { hubOpen = true }
    var splash by remember { mutableStateOf(true) }
    var onboard by remember { mutableStateOf(vm.onboardingPending()) }
    if (splash) {
        SplashGate(ui.bridgeTitle) { splash = false }
        return
    }
    var wizardPending by remember { mutableStateOf(false) }
    var trainCover by remember { mutableStateOf(false) }
    var protocolCover by remember { mutableStateOf(false) }
    if (onboard) {
        BackHandler {
            vm.finishOnboarding()
            onboard = false
        }
        OnboardingCover(
            onSkip = {
                vm.finishOnboarding()
                onboard = false
                if (!ui.linkReady && !ui.demo) wizardPending = true
            },
            onConnect = {
                vm.finishOnboarding()
                onboard = false
                tab = JudgeTab.TRAIN.ordinal
                wizardPending = true
            },
            onLater = {
                vm.finishOnboarding()
                onboard = false
                if (!ui.linkReady && !ui.demo) wizardPending = true
            },
        )
        return
    }
    if (remoteWatch != null) {
        RemoteSessionPage(
            ui = ui,
            title = if (remoteBoard) "Табло" else "Сессия на мосту",
            link = remoteWatch.orEmpty(),
            onLink = { remoteWatch = it },
            onBack = {
                remoteWatch = null
                remoteBoard = false
            },
            fetch = vm::watchSession,
        )
        return
    }
    val tabs = JudgeTab.entries
    val hideBar = (tab == JudgeTab.TRAIN.ordinal && trainCover) || (tab == JudgeTab.PROTOCOL.ordinal && protocolCover)
    Scaffold(
        containerColor = RaceColors.background,
        bottomBar = {
            if (!hideBar) Column(Modifier.background(RaceColors.card).navigationBarsPadding().imePadding()) {
                if (ui.undoText != null) UndoBar(ui, vm)
                if (!ui.observer && ui.bridgePhones > 1) {
                    Text(
                        "На вас смотрят ещё ${ui.bridgePhones - 1} устр. — не сворачивайте приложение",
                        color = Color.Black,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().background(Color(0xFFFFCC00)).padding(vertical = 6.dp),
                    )
                }
                if (ui.course.isNotEmpty()) {
                    OnCourseBar(ui) { tab = JudgeTab.TRAIN.ordinal }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(RaceColors.text.copy(alpha = 0.08f)))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    tabs.forEachIndexed { i, item ->
                        val selected = tab == i
                        val tint = if (selected) RaceColors.accent else RaceColors.secondary
                        Column(
                            Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .semantics { this.selected = selected }
                                .clickable { tab = i }
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            SymbolMark(item.symbol, tint, 24.dp)
                            Text(
                                item.title,
                                color = tint,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).clipToBounds()) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(if (tab == JudgeTab.TRAIN.ordinal) Modifier else Modifier.offset(x = 4000.dp))) {
                TrainingScreen(
                    ui,
                    vm,
                    openSetup,
                    wizardPending,
                    onSetupConsumed = { openSetup = false },
                    onWizardConsumed = { wizardPending = false },
                    onCover = { trainCover = it },
                    onGuides = openGuides,
                )
            }
            Box(Modifier.fillMaxSize().then(if (tab == JudgeTab.PROTOCOL.ordinal) Modifier else Modifier.offset(x = 4000.dp))) {
                ProtocolScreen(ui, vm, onGuides = openGuides, onCover = { protocolCover = it })
            }
            Box(Modifier.fillMaxSize().then(if (tab == JudgeTab.ATHLETES.ordinal) Modifier else Modifier.offset(x = 4000.dp))) {
                AthletesScreen(ui, vm, athletePending, { athletePending = null }, onGuides = openGuides)
            }
            Box(Modifier.fillMaxSize().then(if (tab == JudgeTab.MORE.ordinal) Modifier else Modifier.offset(x = 4000.dp))) {
                MoreTabScreen(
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
        if (hubOpen) {
            SheetPage(onDismiss = { hubOpen = false }) {
                MoreTabScreen(
                    ui,
                    vm,
                    onAthletes = {
                        hubOpen = false
                        tab = JudgeTab.ATHLETES.ordinal
                        athletePending = "today"
                    },
                    onTraining = {
                        hubOpen = false
                        tab = JudgeTab.TRAIN.ordinal
                        openSetup = true
                    },
                    onShowTraining = {
                        hubOpen = false
                        tab = JudgeTab.TRAIN.ordinal
                    },
                    pending = listOf("hub"),
                    onPendingConsumed = {},
                    onHubDone = { hubOpen = false },
                )
            }
        }
        }
    }
    if (ui.overrideBib != null) {
        RaceAlert(
            onDismissRequest = vm::dismissOverride,
            containerColor = RaceColors.card,
            title = { Text("На трассе № ${Cmd.pad(ui.overrideBib, 3)}", color = RaceColors.text) },
            text = { Text(ScreenCopy.OVERRIDE_BODY, color = RaceColors.secondary) },
            confirmButton = { TextButton(onClick = vm::confirmOverride) { Text(ScreenCopy.OVERRIDE_CONFIRM, color = RaceColors.worst) } },
            dismissButton = { TextButton(onClick = vm::dismissOverride) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    if (ui.editAsk != null) {
        RaceAlert(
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
        val dnfName = ui.athletes.firstOrNull { it.bib == ui.dnfBib }?.name
        RaceAlert(
            onDismissRequest = vm::dismissDnf,
            containerColor = RaceColors.card,
            title = { Text(ScreenCopy.dnfTitle(ui.dnfBib, dnfName), color = RaceColors.text) },
            confirmButton = { TextButton(onClick = vm::confirmDnf) { Text("Записать DNF", color = RaceColors.worst) } },
            dismissButton = { TextButton(onClick = vm::didNotStart) { Text("Не стартовал — убрать без результата", color = RaceColors.text) } },
        )
    }
    if (ui.operatorAsk != null) {
        RaceAlert(
            onDismissRequest = {},
            containerColor = RaceColors.card,
            title = { Text("Смена оператора", color = RaceColors.text) },
            text = {
                Text(
                    "Телефон ${ui.operatorAsk} просит право командовать датчиком. Если не ответить 30 секунд, роль останется у этого телефона.",
                    color = RaceColors.secondary,
                )
            },
            confirmButton = { TextButton(onClick = { vm.answerOperator(true) }) { Text("Отдать роль", color = RaceColors.wait) } },
            dismissButton = { TextButton(onClick = { vm.answerOperator(false) }) { Text("Оставить себе", color = RaceColors.text) } },
        )
    }
    if (joinOpen) {
        JoinTrainingSheet(
            onDismiss = {
                joinOpen = false
                joinSeen = true
            },
            shared = ui.sharedSession,
            onRole = { role -> vm.setRole(role) },
            onWatch = { _, link ->
                joinOpen = false
                joinSeen = true
                remoteBoard = false
                remoteWatch = link
            },
            onBoard = { link ->
                vm.setRole(PhoneRole.WATCH)
                joinOpen = false
                joinSeen = true
                remoteBoard = true
                remoteWatch = link
            },
            onNew = {
                vm.becomeOperator()
                joinOpen = false
                joinSeen = true
            },
        )
    }
    if (ui.summary != null) {
        val summary = ui.summary
        val context = androidx.compose.ui.platform.LocalContext.current
        var grouping by remember { mutableStateOf("По группам") }
        RaceSheet(onDismiss = vm::dismissSummary, title = "Итог тренировки") {
            val best = summary.rows.firstOrNull { it.best != null }
            if (best != null) {
                Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp)) {
                    Text("Лучшее время", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    DigitText(ru.fotofinish.splittime.protocol.TrainingSummaryPage.ruSeconds(best.best!!), 48.sp, RaceColors.best)
                    Text(best.label, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                }
            }
            Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(horizontal = 16.dp, vertical = 8.dp)) {
                summary.rows.forEachIndexed { index, row ->
                    val time = row.best?.let { ru.fotofinish.splittime.protocol.TrainingSummaryPage.ruSeconds(it) } ?: "—"
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 9.dp)) {
                        Text("${index + 1}", color = RaceColors.secondary, fontFamily = FontFamily.Monospace, fontSize = 15.sp, modifier = Modifier.width(24.dp))
                        Text(row.label, color = RaceColors.text, modifier = Modifier.weight(1f))
                        DigitText(time, 17.sp, RaceColors.text)
                    }
                    Text(row.progressText, color = when {
                        row.progressText.contains("быстр") || row.progressText.trimStart().startsWith("-") || row.progressText.trimStart().startsWith("−") -> RaceColors.best
                        row.progressText.contains("медлен") || row.progressText.trimStart().startsWith("+") -> RaceColors.worst
                        else -> RaceColors.secondary
                    }, fontSize = 12.sp)
                    if (index < summary.rows.lastIndex) GroupDivider()
                }
            }
            SmallAction("Отправить родителям", RaceColors.accent, Modifier.fillMaxWidth()) {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, summary.shareText)
                }
                context.startActivity(android.content.Intent.createChooser(send, "Отправить родителям"))
            }
            ParentsQrBody(ui, vm, onSetup = {})
            Text("Группировка PDF", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Segmented(listOf("По группам", "По возрасту", "По номерам", "По попыткам"), grouping) { grouping = it }
            if (summary.filePath.isNotEmpty()) {
                Text(summary.filePath, color = RaceColors.secondary, fontSize = 11.sp)
            }
            SmallAction("Ссылка", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                val link = summary.shareText.lineSequence().lastOrNull { it.startsWith("http") }.orEmpty()
                    .ifBlank { ui.shareUrl }
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, link.ifBlank { "Ссылка появится после публикации страницы" })
                }
                context.startActivity(android.content.Intent.createChooser(send, "Ссылка на результаты"))
            }
            SmallAction("PDF · $grouping", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                vm.exportShare("pdf", grouping, vm.summaryResultIds())
            }
            SmallAction("CSV", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, vm.protocolCsv(vm.summaryResultIds()))
                }
                context.startActivity(android.content.Intent.createChooser(send, "CSV"))
            }
            SmallAction("Готово", RaceColors.card, Modifier.fillMaxWidth(), onClick = vm::dismissSummary)
        }
    }
    if (ui.federation != null) {
        RaceAlert(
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
    wizardPending: Boolean = false,
    onSetupConsumed: () -> Unit = {},
    onWizardConsumed: () -> Unit = {},
    onCover: (Boolean) -> Unit = {},
    onGuides: () -> Unit = {},
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var tool by remember { mutableStateOf("") }
    var pendingTool by remember { mutableStateOf("") }
    var showKeypad by remember { mutableStateOf(false) }
    var toolNote by remember { mutableStateOf("") }
    var sensorNote by remember { mutableStateOf("") }
    var gloveMore by remember { mutableStateOf(false) }
    var laneAsk by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var askNext by remember { mutableStateOf(false) }
    var askEnd by remember { mutableStateOf(false) }
    val cameraContext = androidx.compose.ui.platform.LocalContext.current
    val cameraPermit = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { ok ->
        tool = if (ok) pendingTool else ""
        if (!ok) toolNote = ScreenCopy.CAMERA_DENIED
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
    var boardOrder by remember { mutableStateOf(ResultsBoard.Order.RANK) }
    var boardMetric by remember { mutableStateOf(BoardPool.Metric.TIME) }
    var confirmBoardDelete by remember { mutableStateOf(false) }
    LaunchedEffect(openSetup) {
        if (openSetup) {
            trainStack = listOf("setup")
            onSetupConsumed()
        }
    }
    LaunchedEffect(wizardPending) {
        if (wizardPending) {
            trainStack = listOf("wizard")
            onWizardConsumed()
        }
    }
    LaunchedEffect(ui.trainingOpen) {
        if (!ui.trainingOpen) return@LaunchedEffect
        while (true) {
            delay(60_000)
            vm.considerIdleEnd()
        }
    }
    val trainTop = trainStack.lastOrNull()
    val cover = ui.readinessOpen || trainTop in setOf("board", "wizard", "setup")
    SideEffect { onCover(cover) }
    if (ui.readinessOpen) {
        ReadinessPage(ui, vm)
        return
    }
    BackHandler(enabled = trainTop != null) { trainStack = trainStack.dropLast(1) }
    if (trainTop == "modes" || RaceVariant.entries.any { it.storage == trainTop }) {
        ModeFlow(trainTop, ui, vm, onBack = { trainStack = trainStack.dropLast(1) }, onOpen = { trainStack = trainStack + it }) {
            trainStack = emptyList()
        }
        return
    }
    if (trainTop == "board") {
        ScoreboardPage(ui, ResultsBoard.ordered(vm.boardItems(), boardOrder), boardMetric) { trainStack = trainStack.dropLast(1) }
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
        ResultsBoardPage(vm.boardItems()) { trainStack = trainStack.dropLast(1) }
        return
    }
    if (trainTop == "comp-protocol") {
        CompetitionProtocolPage(ui, vm.competitionStandings()) { trainStack = trainStack.dropLast(1) }
        return
    }
    if (trainTop == "start-list") {
        StartListPage(vm, onBack = { trainStack = trainStack.dropLast(1) }, group = ui.competitionGroup.ifBlank { null })
        return
    }
    if (trainTop == "bracket") {
        BracketPage(ui, vm, onBack = { trainStack = trainStack.dropLast(1) })
        return
    }
    if (trainTop == "parents") {
        Column(Modifier.fillMaxSize()) {
            InlineBar("Страница для родителей", onBack = { trainStack = trainStack.dropLast(1) })
            Box(Modifier.weight(1f)) { SettingsScreen(ui, vm, "parents") }
        }
        return
    }
    if (trainTop == "parents-qr") {
        ParentsQrPage(ui, vm, onBack = { trainStack = trainStack.dropLast(1) }, onSetup = { trainStack = trainStack + "parents" })
        return
    }
    if (trainTop == "today") {
        InfoPage("На сегодня", onBack = { trainStack = trainStack.dropLast(1) }) { TodayRosterForm(ui, vm) }
        return
    }
    if (trainTop == "setup") {
        NewSessionPage(
            ui,
            vm,
            onCancel = { trainStack = trainStack.dropLast(1) },
            onModes = { trainStack = trainStack + "modes" },
            onRoster = { trainStack = trainStack + "today" },
            onStarted = { trainStack = emptyList() },
        )
        return
    }
    val sessionOpen = ui.trainingOpen || ui.competitionLine.isNotEmpty()
    var nameEditor by remember { mutableStateOf<Int?>(null) }
    nameEditor?.let { bib ->
        val athlete = ui.athletes.firstOrNull { it.bib == bib }
        if (athlete != null) {
            AthleteEditor(athlete, onCancel = { nameEditor = null }, onSave = {
                vm.saveAthlete(it)
                nameEditor = null
            })
        } else {
            nameEditor = null
        }
    }
    if (!sessionOpen) {
        TrainingHome(
            ui,
            vm,
            onSetup = { trainStack = listOf("setup") },
            onParents = { trainStack = listOf("parents-qr") },
            onWizard = { trainStack = listOf("wizard") },
            onGuides = onGuides,
        )
        return
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GuidesBar(onGuides)
        val startNotice = ui.banner?.takeIf { it.contains("999") || it.contains("уже использовал") }
        if (startNotice != null) {
            RaceAlert(
                onDismissRequest = vm::dismissBanner,
                containerColor = RaceColors.card,
                title = {
                    Text(
                        when {
                            startNotice.contains("999") -> "№ 999 — номер пробного заезда"
                            startNotice.contains("уже использовал") -> "№ ${Cmd.pad(ui.shownBib, 3)} уже использовал все попытки"
                            else -> "Старт"
                        },
                        color = RaceColors.text,
                    )
                },
                text = {
                    Text(
                        when {
                            startNotice.contains("999") -> ScreenCopy.TRIAL_BIB_BODY
                            startNotice.contains("уже использовал") -> ScreenCopy.attemptsUsed(ui.competitionAttempts)
                            else -> startNotice
                        },
                        color = RaceColors.secondary,
                    )
                },
                confirmButton = { TextButton(onClick = vm::dismissBanner) { Text("Понятно", color = RaceColors.accent) } },
            )
        }
        laneAsk?.let { (lane, bib) ->
            val name = ui.athletes.firstOrNull { it.bib == bib }?.name?.takeIf { it.isNotBlank() }
            RaceAlert(
                onDismissRequest = { laneAsk = null },
                containerColor = RaceColors.card,
                title = { Text("Номер: ${name ?: Cmd.pad(bib, 3)}", color = RaceColors.text) },
                confirmButton = {
                    TextButton(onClick = { vm.setLaneBib(lane, bib); laneAsk = null }) { Text("Записать", color = RaceColors.accent) }
                },
                dismissButton = { TextButton(onClick = { laneAsk = null }) { Text("Отмена", color = RaceColors.text) } },
            )
        }
        if (askNext && ui.nextAttemptBody.isNotEmpty()) {
            RaceAlert(
                onDismissRequest = { askNext = false },
                containerColor = RaceColors.card,
                title = { Text(ScreenCopy.attemptAsk(ui.nextAttemptBody).first, color = RaceColors.text) },
                text = { Text(ui.nextAttemptBody, color = RaceColors.secondary) },
                confirmButton = {
                    TextButton(onClick = { vm.nextAttempt(); askNext = false }) {
                        Text(ScreenCopy.attemptAsk(ui.nextAttemptBody).second, color = RaceColors.accent)
                    }
                },
                dismissButton = { TextButton(onClick = { askNext = false }) { Text("Отмена", color = RaceColors.text) } },
            )
        }
        if (askEnd) {
            RaceAlert(
                onDismissRequest = { askEnd = false },
                containerColor = RaceColors.card,
                title = { Text("Закончить «${ui.competitionName.ifBlank { "соревнование" }}»?", color = RaceColors.text) },
                confirmButton = {
                    TextButton(onClick = {
                        val ids = ui.results.mapNotNull { row -> row.competitionId?.let { row.id } }.toSet()
                        vm.exportShare("pdf", "По группам", ids)
                        vm.endCompetition()
                        askEnd = false
                    }) { Text("Выгрузить протокол и закончить", color = RaceColors.accent) }
                },
                dismissButton = {
                    TextButton(onClick = { vm.endCompetition(); askEnd = false }) { Text("Закончить", color = RaceColors.text) }
                },
            )
        }
        Spacer(Modifier.height(4.dp))
        StatusRow(
            ui,
            onDetails = { vm.openReadiness(true) },
            onWizard = { trainStack = trainStack + "wizard" },
            onTrial = { trainStack = trainStack + "trial" },
            onDismissBanner = vm::dismissBanner,
            onBecomeOperator = vm::becomeOperator,
            onCheck = vm::readinessAction,
            onJournal = { vm.loadJournal(true) },
        )
        if (!ui.canSend && !ui.demo) StartVerdictCard(ui, vm) { trainStack = trainStack + "wizard" }
        ui.editRight?.let { EditRight(it) }
        if (ui.role != PhoneRole.START || ui.variant == RaceVariant.PARALLEL) {
            val pool = finishPool(ui)
            LastResult(pool.maxByOrNull { it.at }, pool.maxByOrNull { it.at }?.let { row -> ui.athletes.firstOrNull { it.bib == row.bib }?.name }, pool) {
                trainStack = trainStack + "board"
            }
        }
        if (ui.observer) {
            SmallAction("Стать оператором", RaceColors.wait) { vm.becomeOperator() }
        }
        if (ui.trialText.isNotEmpty() || ui.trialCanCancel || ui.trialRunningAt != null) {
            TrialStep(ui, vm, showArm = true)
        }
        if (ui.variant == RaceVariant.PARALLEL) {
            Text("Дорожки", color = RaceColors.secondary, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Дорожек: ${ui.laneIds.size.coerceAtLeast(1)}", color = RaceColors.text, modifier = Modifier.weight(1f))
                SmallAction("−", RaceColors.cardHi) { vm.setLaneCount(ui.laneIds.size - 1) }
                SmallAction("+", RaceColors.accent) { vm.setLaneCount(ui.laneIds.size + 1) }
            }
            SwitchRow("Все датчики на финише", ui.allOnFinish) { vm.setAllOnFinish(!ui.allOnFinish) }
            Text("Номер — у своей дорожки. Место и отставание — после финиша.", color = RaceColors.secondary, fontSize = 13.sp)
            var moveFrom by remember { mutableStateOf<Int?>(null) }
            ui.lanes.forEachIndexed { index, label ->
                val lane = ui.laneIds.getOrNull(index) ?: (index + 1)
                val time = ui.laneTimes.getOrNull(index).orEmpty()
                var bibText by remember(lane) { mutableStateOf(ui.laneBibs.getOrNull(index)?.takeIf { it > 0 }?.toString().orEmpty()) }
                val bib = bibText.toIntOrNull()
                val name = bib?.let { number -> ui.athletes.firstOrNull { it.bib == number }?.name }.orEmpty()
                val place = vm.lanePlace(lane)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label.substringBefore(" №"), color = RaceColors.secondary, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            Field("Номер", bibText, number = true) { raw ->
                                bibText = raw.filter { it.isDigit() }.take(3)
                                val next = bibText.toIntOrNull()
                                if (next != null && next in 1..998) vm.setLaneBib(lane, next)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (time.isNotBlank()) {
                                DigitText(
                                    time,
                                    22.sp,
                                    if (place?.first == 1) RaceColors.best else RaceColors.text,
                                    Modifier.clickable { moveFrom = lane },
                                )
                            }
                            if (place != null) {
                                val gap = if (place.second > 0.0005) " · +${"%.2f".format(java.util.Locale.ROOT, place.second)}" else ""
                                Text(if (place.first == 1) "1-й" else "${place.first}-й$gap", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (name.isNotBlank()) Text(name, color = RaceColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            moveFrom?.let { from ->
                RaceAlert(
                    onDismissRequest = { moveFrom = null },
                    containerColor = RaceColors.card,
                    title = { Text("Перенести результат", color = RaceColors.text) },
                    text = {
                        Column {
                            ui.laneIds.filter { it != from }.forEach { dest ->
                                TextButton(onClick = {
                                    vm.moveLane(from, dest)
                                    moveFrom = null
                                }) { Text("Дорожка $dest", color = RaceColors.accent) }
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = { TextButton(onClick = { moveFrom = null }) { Text("Отмена", color = RaceColors.text) } },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Старт готов", if (ui.sensorSwitching) RaceColors.cardHi else RaceColors.best) {
                    if (!ui.sensorSwitching) vm.armParallel()
                }
                SmallAction("Следующий заезд", RaceColors.accent) { vm.nextHeat() }
                SmallAction("Очистить", RaceColors.cardHi) { vm.clearHeatTimes() }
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
            Column(
                Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
            val queueEmpty = ui.queue.isEmpty()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "СТАРТОВЫЙ БЛОК",
                    color = RaceColors.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                run {
                    StartTools.aboveKeypad(queueEmpty).forEach { (symbol, label) ->
                        val selected = symbol == StartTools.KEYPAD && showKeypad
                        val camera = symbol == StartTools.CAMERA
                        val side = when {
                            camera -> if (ui.gloves) 48.dp else 44.dp
                            ui.gloves -> 56.dp
                            else -> 48.dp
                        }
                        val mark = when {
                            camera && ui.gloves -> 30.dp
                            camera -> 24.dp
                            ui.gloves -> 28.dp
                            else -> 22.dp
                        }
                        Button(
                            onClick = {
                                if (camera) openTool("bib")
                                else showKeypad = !showKeypad
                            },
                            modifier = Modifier.size(side),
                            shape = if (camera) RoundedCornerShape(0.dp) else RaceShape.chip,
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (camera) Color.Transparent else if (selected) RaceColors.accent else RaceColors.cardHi,
                                contentColor = if (selected) Color.White else RaceColors.text,
                            ),
                        ) {
                            if (camera) SymbolMark("camera.viewfinder", RaceColors.accent, mark)
                            else SymbolMark("circle.grid.3x3.fill", if (selected) Color.White else RaceColors.text, mark)
                        }
                    }
                }
            }
            val shown = (ui.queue + ui.athletes).firstOrNull { it.bib == ui.shownBib }
            BibLine(ui.shownBib, ui.entry.isEmpty() && ui.queueNext != null, shown?.name ?: ui.shownName, shown?.details, ui.gloves) {
                if (ui.shownBib != 0) nameEditor = ui.shownBib
            }
            if (ui.entry.isNotEmpty() && ui.shownBib !in ui.athletes.map { it.bib } && ui.shownBib != Cmd.TRIAL_BIB && ui.shownBib != 0) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    SmallAction("Добавить в список спортсменов", RaceColors.cardHi, mark = "person.crop.circle.badge.plus", labelSize = 15.sp) {
                        vm.setDraft(bib = ui.shownBib.toString())
                        trainStack = listOf("today")
                    }
                }
            }
            if (ui.entry.isNotEmpty() && ui.queueNext != null) {
                Text(
                    "следующий по списку: ${Cmd.pad(ui.queueNext, 3)}",
                    color = RaceColors.secondary,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            if (ui.sensorSwitching) {
                Text(
                    "датчик меняет режим — около 4 с",
                    color = RaceColors.secondary,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            GoalRow(ui, vm)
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
            if (StartTools.keypadShown(showKeypad, queueEmpty)) Keypad(ui.gloves, vm::press)
            StartWarnings(ui, vm)
            if (ui.blockers.isNotEmpty()) BlockerCard(ui, vm)
            if (ui.pultBlocked) PultBlockCard(vm)
            val canStart = ui.blockers.isEmpty() && !ui.pultBlocked && !ui.radioBusy && !ui.clockBusy &&
                ui.shownBib != 0 && (ui.linkReady || ui.demo) && !ui.sensorSwitching
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (ui.gloves) 96.dp else 70.dp)
                    .alpha(if (canStart) 1f else 0.45f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(accentGradient())
                    .clickable(enabled = canStart) { vm.start(false) }
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SymbolMark("flag.checkered", Color.White, if (ui.gloves) 34.dp else 22.dp)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                        Text(
                            "СТАРТ  № ${Cmd.pad(ui.shownBib, 3)}",
                            color = Color.White,
                            fontSize = if (ui.gloves) 28.sp else 20.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            when {
                                ui.radioBusy -> "идёт проверка радио — около 15 с"
                                ui.clockBusy -> "ставлю и сверяю часы датчиков — около 20 с"
                                else -> "${Cmd.athlete(ui.shownBib)}  →  #T"
                            },
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            }
        } else if (ui.role == PhoneRole.FINISH && ui.course.isEmpty()) {
            Text(
                "На трассе никого. Когда дадут старт, здесь появится спортсмен и кнопка «ФИНИШ» на случай, если луч не сработает.",
                color = RaceColors.secondary,
                fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp),
            )
        } else if (ui.role == PhoneRole.WATCH && ui.course.isEmpty()) {
            Text(
                ScreenCopy.WATCH_EMPTY_COURSE,
                color = RaceColors.secondary,
                fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp),
            )
        }
        if (ui.course.isNotEmpty()) CourseCard(ui, now, vm)
        if (ui.role == PhoneRole.START && ui.variant != RaceVariant.PARALLEL) {
            val pool = finishPool(ui)
            LastResult(pool.maxByOrNull { it.at }, pool.maxByOrNull { it.at }?.let { row -> ui.athletes.firstOrNull { it.bib == row.bib }?.name }, pool) {
                trainStack = trainStack + "board"
            }
        }
        if (ui.role == PhoneRole.START && ui.queue.isNotEmpty() && ui.competitionLine.isEmpty()) {
            QueueRow(ui, vm)
        }
        if (ui.gloves && ui.role == PhoneRole.START) {
            SmallAction(
                if (gloveMore) "Скрыть" else "Ещё: список, закончить, табло",
                RaceColors.cardHi,
                Modifier.fillMaxWidth(),
            ) { gloveMore = !gloveMore }
            if (gloveMore) {
                SmallAction("Выключить «В перчатках»", RaceColors.wait, Modifier.fillMaxWidth()) { vm.setGloves(false) }
            }
        }
        if (ui.role != PhoneRole.WATCH && (!ui.gloves || gloveMore)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(RaceShape.chip)
                        .background(RaceColors.card)
                        .clickable { trainStack = listOf("today") }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SymbolMark("checklist", RaceColors.accent, 17.dp)
                        Text("Список", color = RaceColors.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("${ui.todayBibs.size} из ${ui.athletes.size}", color = RaceColors.secondary, fontSize = 12.sp)
                }
                if (ui.competitionLine.isEmpty()) {
                    HoldToConfirm("Закончить", modifier = Modifier.weight(1f)) { vm.endTraining() }
                }
            }
        }
        if (ui.role == PhoneRole.FINISH && ui.finishVideo && (!ui.gloves || gloveMore)) {
            Column(
                Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Видео финиша", color = RaceColors.accent, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                if (tool != "video") {
                    SmallAction("Включить видео финиша", RaceColors.accent, Modifier.fillMaxWidth()) { openTool("video") }
                } else {
                    val latest = ui.results.maxByOrNull { it.id }
                    Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp))) {
                        FinishCamera(
                            latest?.id,
                            latest?.at,
                            latest?.seconds,
                            latest?.let { FinishClip.fileName(ResultIds.of(it)) },
                            previewHeight = 260.dp,
                        ) { tool = "" }
                    }
                    Text(
                        "Наведите камеру на линию финиша. Вокруг каждого финиша сохраняется ролик.",
                        color = RaceColors.secondary,
                        fontSize = 12.sp,
                    )
                    SmallAction("Выключить видео", RaceColors.worst, Modifier.fillMaxWidth()) { tool = "" }
                }
            }
        }
        if (true) {
            val pool = vm.boardItems()
            val ranked = ResultsBoard.ordered(pool, ResultsBoard.Order.RANK)
            val ordered = ResultsBoard.ordered(pool, boardOrder)
            val counted = ranked.mapNotNull { it.seconds }
            val bestTime = counted.minOrNull()
            val worstTime = counted.maxOrNull()
            val board = ordered.take(if (ui.role == PhoneRole.START) 5 else 12)
            if (confirmBoardDelete) {
                val dropped = pool.size
                RaceAlert(
                    onDismissRequest = { confirmBoardDelete = false },
                    containerColor = RaceColors.card,
                    title = { Text("Удалить результаты текущей тренировки?", color = RaceColors.text) },
                    text = {
                        Text(
                            (if (ui.trainingStarted == null) "Тренировку не начинали — удалятся результаты за сегодня. " else "") +
                                "Они пропадут с табло и не останутся в «Статистике». Чтобы сохранить тренировку в истории, нажмите «Закончить тренировку».",
                            color = RaceColors.secondary,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            vm.clearProtocol(pool.map { it.id })
                            confirmBoardDelete = false
                        }) { Text("Удалить $dropped — насовсем", color = RaceColors.worst) }
                    },
                    dismissButton = { TextButton(onClick = { confirmBoardDelete = false }) { Text("Отмена", color = RaceColors.text) } },
                )
            }
            Column(
                Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionLabel("Результаты · ${pool.size}") }
                if (ui.role != PhoneRole.WATCH) {
                    Box(
                        Modifier.size(36.dp).alpha(if (pool.isNotEmpty()) 1f else 0.6f).clickable(enabled = pool.isNotEmpty()) { confirmBoardDelete = true },
                        contentAlignment = Alignment.Center,
                    ) { SymbolMark("trash", if (pool.isNotEmpty()) RaceColors.worst else RaceColors.secondary, 18.dp) }
                    Spacer(Modifier.width(10.dp))
                }
                Box(Modifier.size(36.dp).clickable { trainStack = trainStack + "board" }, contentAlignment = Alignment.Center) {
                    SymbolMark("arrow.up.left.and.arrow.down.right", RaceColors.accent, 18.dp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    Segmented(listOf("По порядку", "Рейтинг"), if (boardOrder == ResultsBoard.Order.NEWEST) "По порядку" else "Рейтинг", fontSize = 13.sp) {
                        boardOrder = if (it == "По порядку") ResultsBoard.Order.NEWEST else ResultsBoard.Order.RANK
                    }
                }
                Box(Modifier.weight(1f)) {
                    Segmented(listOf("Время", "Скорость"), if (boardMetric == BoardPool.Metric.TIME) "Время" else "Скорость", fontSize = 13.sp) {
                        boardMetric = if (it == "Время") BoardPool.Metric.TIME else BoardPool.Metric.SPEED
                    }
                }
            }
            if (board.isEmpty()) {
                Text(ScreenCopy.BOARD_WAITING, color = RaceColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
            }
            Column(Modifier.fillMaxWidth()) {
            board.forEachIndexed { index, row ->
                if (index > 0) GroupDivider()
                val gap = ru.fotofinish.splittime.protocol.BoardFace.leadGap(row, ranked)
                val isBest = row.countsOnBoard() && row.seconds != null && bestTime != null && row.seconds - bestTime < 0.0005
                val isWorst = row.countsOnBoard() && row.seconds != null && worstTime != null && bestTime != null &&
                    worstTime - bestTime > 0.0005 && kotlin.math.abs(row.seconds - worstTime) < 0.0005
                val tone = when {
                    row.display == "DSQ" || row.display == "DNF" -> RaceColors.worst
                    isBest -> RaceColors.best
                    isWorst -> RaceColors.worst
                    else -> RaceColors.text
                }
                val who = ru.fotofinish.splittime.protocol.BoardFace.label(
                    row,
                    if (row.athleteName.isNullOrBlank()) ui.athletes.firstOrNull { it.bib == row.bib }?.name else null,
                )
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    DigitText("${index + 1}", 15.sp, RaceColors.secondary, Modifier.width(28.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            who,
                            color = RaceColors.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isBest) Text("Лучший", color = RaceColors.best, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        if (isWorst) Text("Худший", color = RaceColors.worst, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        DigitText(BoardPool.shown(row, boardMetric), 26.sp, tone)
                        if (boardMetric == BoardPool.Metric.SPEED && row.seconds != null) {
                            Text("км/ч", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (boardMetric == BoardPool.Metric.TIME && gap != null) {
                        Text("  " + TimeFormat.formatGap(gap), color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = RaceType.face)
                    }
                }
            }
            }
            Row(
                Modifier.fillMaxWidth().clickable { trainStack = trainStack + "results" }.padding(top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Весь протокол", color = RaceColors.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                SymbolMark("chevron.right", RaceColors.accent, 15.dp)
            }
            }
        }
        RolePicker(ui, vm)
        if (!ui.gloves && ui.role != PhoneRole.WATCH) {
            val locked = ui.serviceLocked && ui.pultLine != null
            Column(
                Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionLabel("Датчик")
                Row(Modifier.fillMaxWidth().alpha(if (locked) 0.45f else 1f)) {
                    RoundAction("Сброс", Cmd.reset, "arrow.uturn.backward", RaceColors.worst, Modifier.weight(1f)) { vm.resetSensor() }
                    RoundAction("Старт готов", Cmd.sync, "checkmark", if (ui.sensorSwitching) RaceColors.cardHi else RaceColors.best, Modifier.weight(1f)) {
                        if (!ui.sensorSwitching) sensorNote = vm.sendCommand(Cmd.sync)
                    }
                    RoundAction("Лазер", Cmd.laser, "scope", Color(0f, 0.48f, 1f), Modifier.weight(1f)) { sensorNote = vm.sendCommand(Cmd.laser) }
                }
                if (sensorNote.isNotEmpty()) {
                    Text(
                        sensorNote,
                        color = if (sensorNote.startsWith("Отправлено")) RaceColors.best else RaceColors.wait,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                }
                Text(
                    if (locked) {
                        "Пульт ведёт старты: «Сброс», «Старт готов» и «Лазер» закрыты. Сбросить можно на пульте — «C», держать 2 с."
                    } else {
                        "«Сброс» отменяет результаты на датчике и очищает список «На трассе»."
                    },
                    color = RaceColors.secondary,
                    fontSize = 11.sp,
                )
            }
        }
        if (ui.demo && !ui.gloves) DemoBanner { vm.setDemo(false) }
        if (!ui.gloves) {
            if (ui.role != PhoneRole.WATCH) {
                // Как modeChip на iPhone: значок режима, «Режим: …», «Сменить ›».
                Row(
                    Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.chip).clickable { trainStack = listOf("modes") }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SymbolMark(ui.variant.storage, RaceColors.accent, 17.dp)
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = RaceColors.secondary)); append("Режим: "); pop()
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = RaceColors.text, fontWeight = FontWeight.Bold)); append(ui.variant.title); pop()
                        },
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text("Сменить", color = RaceColors.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    SymbolMark("chevron.right", RaceColors.accent, 12.dp)
                }
            }
            if (ui.variant == RaceVariant.SHUTTLE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Отрезков: ${ui.settings.segments}", color = RaceColors.text, modifier = Modifier.weight(1f))
                    SmallAction("−", RaceColors.cardHi) { vm.setSegments(ui.settings.segments - 1) }
                    SmallAction("+", RaceColors.accent) { vm.setSegments(ui.settings.segments + 1) }
                }
            }
            if (ui.settings.auto || ui.variant == RaceVariant.SHORT_TRACK) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Показ результата: ${ui.settings.displayTime} с", color = RaceColors.text, modifier = Modifier.weight(1f))
                    SmallAction("−", RaceColors.cardHi) { vm.setDisplayTime(ui.settings.displayTime - 1) }
                    SmallAction("+", RaceColors.accent) { vm.setDisplayTime(ui.settings.displayTime + 1) }
                }
            }
            if (ui.role != PhoneRole.WATCH && ui.variant != RaceVariant.SKI && ui.variant != RaceVariant.TURN) {
                SmallAction("Настроить датчик на этот режим", RaceColors.accent, Modifier.fillMaxWidth()) { vm.applyMode() }
                Text(vm.modePreview(ui.variant), color = RaceColors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
        if (ui.competitionLine.isNotEmpty()) {
            val knockout = when (ui.competitionFormat) {
                "parallel" -> "Параллель на вылет"
                "cross" -> "Сноуборд-кросс"
                else -> null
            }
            val attemptLine = if (ui.competitionAttempts == 1) {
                "Квалификация, одна попытка"
            } else {
                val word = if (knockout == null) "Попытка" else "Квалификация, попытка"
                "$word ${ui.competitionRun} из ${ui.competitionAttempts}"
            }
            Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Соревнование", color = RaceColors.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(ui.competitionName, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                if (ui.competitionGroup.isNotBlank()) {
                    Text("Группа: ${ui.competitionGroup}", color = RaceColors.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "$attemptLine · стартовали ${ui.competitionStartedCount} из ${ui.competitionField}",
                    color = RaceColors.secondary,
                    fontSize = 13.sp,
                )
                if (ui.intervalLine.isNotEmpty()) {
                    val tone = when (ui.intervalTone) {
                        "urgent" -> RaceColors.worst
                        "go" -> RaceColors.best
                        else -> RaceColors.accent
                    }
                    Text(ui.intervalLine, color = tone, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
                val waiting = ui.competitionWaiting
                if (waiting.isNotEmpty()) {
                    val next = waiting.first()
                    val who = ui.athletes.firstOrNull { it.bib == next }?.name?.takeIf { it.isNotBlank() }
                    Text("Следующий по старт-листу", color = RaceColors.secondary, fontSize = 12.sp)
                    Text(ru.fotofinish.splittime.protocol.ClipCard.title(next, who), color = RaceColors.text, fontWeight = FontWeight.Bold)
                    if (ui.role != PhoneRole.WATCH) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallAction("В блок", RaceColors.accent, Modifier.weight(1f), onClick = vm::armCompetitionBib)
                            SmallAction("DNS", RaceColors.worst, Modifier.weight(1f), onClick = vm::markCompetitionDns)
                        }
                    }
                    if (waiting.size > 1) {
                        Text(
                            "Дальше: " + waiting.drop(1).take(6).joinToString(" · ") { Cmd.pad(it, 3) },
                            color = RaceColors.secondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        )
                    }
                } else {
                    Text(
                        if (ui.course.isEmpty()) "Все стартовали в этой попытке." else "Все стартовали, на трассе ещё ${ui.course.size}.",
                        color = RaceColors.best,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (ui.role != PhoneRole.WATCH) {
                    SmallAction("Старт-лист · ${ui.competitionStartCount}", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                        trainStack = trainStack + "start-list"
                    }
                }
                if (knockout != null) {
                    SmallAction("Сетка: ${knockout.lowercase()}", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                        trainStack = trainStack + "bracket"
                    }
                }
                if (ui.competitionRun < ui.competitionAttempts && ui.role != PhoneRole.WATCH) {
                    SmallAction("Попытка ${ui.competitionRun + 1}", RaceColors.cardHi, Modifier.fillMaxWidth()) { askNext = true }
                }
                SmallAction("Протокол соревнования", RaceColors.cardHi, Modifier.fillMaxWidth()) {
                    trainStack = trainStack + "comp-protocol"
                }
                if (ui.role == PhoneRole.WATCH) {
                    Text(
                        "Роль «Я смотрю»: только просмотр. Начать попытку, отметить DNS, поправить протокол или закончить соревнование можно, сменив роль на вкладке «Тренировка».",
                        color = RaceColors.secondary,
                        fontSize = 12.sp,
                    )
                } else {
                    HoldToConfirm("Закончить соревнование", mark = "flag.checkered") { askEnd = true }
                    Text(
                        "Протокол (PDF) — в «Протоколе соревнования». Результаты останутся в «Статистике».",
                        color = RaceColors.secondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DemoBanner(onOff: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(accentGradient(), RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SymbolMark("play.circle.fill", Color.White, 22.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ScreenCopy.DEMO_TITLE.uppercase(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
            Text(ScreenCopy.DEMO_BODY, color = Color.White, fontSize = 11.sp, lineHeight = 13.sp)
        }
        Box(
            Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.22f)).clickable(onClick = onOff).padding(horizontal = 12.dp, vertical = 6.dp),
        ) { Text("Выключить", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun ProtocolExportMenu(enabled: Boolean, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { if (enabled) open = true },
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = ProtocolMenu.EXPORT_ACCESS },
        ) {
            SymbolMark("square.and.arrow.up", if (enabled) RaceColors.accent else RaceColors.secondary, 22.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = RaceColors.card) {
            ProtocolMenu.export.forEachIndexed { index, label ->
                DropdownMenuItem(
                    text = { Text(label, color = RaceColors.text) },
                    leadingIcon = { SymbolMark(ProtocolMenu.exportIcon[index], RaceColors.text, 18.dp) },
                    onClick = { open = false; onPick(label) },
                )
            }
            HorizontalDivider(color = RaceColors.text.copy(alpha = 0.12f))
            ProtocolMenu.exportCloud.forEachIndexed { index, label ->
                DropdownMenuItem(
                    text = { Text(label, color = RaceColors.text) },
                    leadingIcon = { SymbolMark(ProtocolMenu.exportCloudIcon[index], RaceColors.text, 18.dp) },
                    onClick = { open = false; onPick(label) },
                )
            }
        }
    }
}

@Composable
private fun ProtocolFilterCard(
    ui: UiState,
    vm: ConsoleViewModel,
    current: Boolean,
    day: Long?,
    part: String?,
    disciplineTitle: String,
    partMode: String,
    chips: List<String>,
    onCurrent: () -> Unit,
    onDay: (Long) -> Unit,
    onPart: (String) -> Unit,
    onDiscipline: (String) -> Unit,
) {
    var dayOpen by remember { mutableStateOf(false) }
    var partOpen by remember { mutableStateOf(false) }
    var kindOpen by remember { mutableStateOf(false) }
    val bounds = vm.sessionBounds()
    val days = ui.results.map { ru.fotofinish.splittime.protocol.TrainingBounds.startOfDay(it.at) }.distinct().sortedDescending()
    val dayFormat = java.text.SimpleDateFormat("d MMMM, EEEE", java.util.Locale("ru", "RU"))
    val open = vm.currentTrainingEnd() == null
    val currentLabel = if (open) "Текущая тренировка" else "Последняя тренировка"
    val dayLabel = day?.let { dayFormat.format(java.util.Date(it)) } ?: "Выберите день"
    val parts = if (!current && day != null) bounds.parts(day, ru.fotofinish.splittime.protocol.ProtocolWindow.partTimes(ui.results, partMode)) else emptyList()
    val service = chips.filter { it in ru.fotofinish.splittime.protocol.ShownProtocol.SERVICE }
    val head = chips.filter { it !in ru.fotofinish.splittime.protocol.ShownProtocol.SERVICE }
    Column(
        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) {
                ProtocolFilterLabel(if (current) "stopwatch" else "calendar", if (current) currentLabel else dayLabel) { dayOpen = true }
                DropdownMenu(expanded = dayOpen, onDismissRequest = { dayOpen = false }, containerColor = RaceColors.card) {
                    DropdownMenuItem(
                        text = { Text(currentLabel, color = RaceColors.text) },
                        onClick = { dayOpen = false; onCurrent() },
                    )
                    if (days.isNotEmpty()) HorizontalDivider(color = RaceColors.text.copy(alpha = 0.12f))
                    days.forEach { stamp ->
                        DropdownMenuItem(
                            text = { Text(dayFormat.format(java.util.Date(stamp)), color = RaceColors.text) },
                            onClick = { dayOpen = false; onDay(stamp) },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                ProtocolFilterLabel("flag.checkered", disciplineTitle) { kindOpen = true }
                DropdownMenu(expanded = kindOpen, onDismissRequest = { kindOpen = false }, containerColor = RaceColors.card) {
                    head.forEach { label ->
                        DropdownMenuItem(
                            text = { Text(label, color = RaceColors.text) },
                            onClick = { kindOpen = false; onDiscipline(label) },
                        )
                    }
                    if (service.isNotEmpty()) HorizontalDivider(color = RaceColors.text.copy(alpha = 0.12f))
                    service.forEach { label ->
                        DropdownMenuItem(
                            text = { Text(label, color = RaceColors.text) },
                            onClick = { kindOpen = false; onDiscipline(label) },
                        )
                    }
                }
            }
        }
        if (parts.size > 1) {
            val active = parts.firstOrNull { sessionId(it) == part }
                ?: parts.lastOrNull { it.trainingStart != null }
                ?: parts.last()
            Box {
                ProtocolFilterLabel("clock", bounds.title(active)) { partOpen = true }
                DropdownMenu(expanded = partOpen, onDismissRequest = { partOpen = false }, containerColor = RaceColors.card) {
                    parts.forEach { key ->
                        DropdownMenuItem(
                            text = { Text(bounds.title(key), color = RaceColors.text) },
                            onClick = { partOpen = false; onPart(sessionId(key)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProtocolFilterLabel(icon: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(RaceColors.cardHi).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SymbolMark(icon, RaceColors.text, 16.dp)
        Text(text, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("▾", color = RaceColors.text, fontSize = 12.sp)
    }
}

private fun protocolPeriod(current: Boolean, day: Long?, start: Long?, end: Long?, partTitle: String?): String {
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale("ru", "RU"))
    val dated = java.text.SimpleDateFormat("d MMMM, HH:mm", java.util.Locale("ru", "RU"))
    val dayFormat = java.text.SimpleDateFormat("d MMMM, EEEE", java.util.Locale("ru", "RU"))
    if (current) {
        if (start == null) return if (end == null) "Текущая тренировка" else "Последняя тренировка"
        if (end != null) return "Последняя тренировка (${dated.format(java.util.Date(start))} – ${clock.format(java.util.Date(end))})"
        return "Текущая тренировка (с ${dated.format(java.util.Date(start))})"
    }
    if (day == null) return "Выберите день"
    val base = dayFormat.format(java.util.Date(day))
    return if (partTitle.isNullOrBlank()) base else "$base · $partTitle"
}

@Composable
private fun ProtocolScreen(
    ui: UiState,
    vm: ConsoleViewModel,
    onGuides: () -> Unit = {},
    onCover: (Boolean) -> Unit = {},
    title: String = "Протокол",
    onBack: (() -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var awaitingDisk by remember { mutableStateOf(false) }
    var diskAlert by remember { mutableStateOf<String?>(null) }
    var bySum by remember { mutableStateOf(false) }
    var editConditions by remember { mutableStateOf(false) }
    var deleteId by remember { mutableStateOf<Long?>(null) }
    var attemptMenu by remember { mutableStateOf<Long?>(null) }
    var discipline by remember { mutableStateOf("Все") }
    SideEffect { onCover(false) }
    val startStamp = vm.currentTrainingStart()
    val endStamp = vm.currentTrainingEnd()
    val trainingLive = ui.trainingOpen && endStamp == null && startStamp != null
    val hasCurrentItems = startStamp != null && ui.results.any { row ->
        row.bib != Cmd.TRIAL_BIB && (if (endStamp == null) row.at >= startStamp else row.at in startStamp..endStamp)
    }
    val boardNotEmpty = vm.boardItems().isNotEmpty()
    val latestDay = ui.results.maxOfOrNull { it.at }?.let { ru.fotofinish.splittime.protocol.TrainingBounds.startOfDay(it) }
    var sessionCurrent by remember { mutableStateOf(false) }
    var sessionDay by remember { mutableStateOf<Long?>(null) }
    var autoDay by remember { mutableStateOf<Long?>(null) }
    var userMoved by remember { mutableStateOf(false) }
    var sessionPart by remember { mutableStateOf<String?>(null) }
    val fresh = ProtocolWindow.opening(startStamp, hasCurrentItems, boardNotEmpty, latestDay)
    val stored = ProtocolWindow.Opening(sessionCurrent, sessionDay, autoDay)
    val base = when {
        userMoved || sessionCurrent || autoDay != null -> stored
        else -> fresh
    }
    val followed = ProtocolWindow.follow(
        base,
        userMoved,
        startStamp,
        trainingLive,
        hasCurrentItems,
        boardNotEmpty,
    )
    SideEffect {
        if (followed.current != sessionCurrent || followed.day != sessionDay || followed.autoDay != autoDay) {
            if (followed.current && !sessionCurrent) sessionPart = null
            sessionCurrent = followed.current
            sessionDay = followed.day
            autoDay = followed.autoDay
        }
    }
    val period = sessionResults(ui, vm, sessionCurrent, sessionDay, sessionPart, "Все", discipline)
    val dayRows = if (sessionCurrent) ru.fotofinish.splittime.protocol.ShownProtocol.lastDay(period) else period
    val chips = ru.fotofinish.splittime.protocol.ShownProtocol.chips(dayRows)
    val chosen = ru.fotofinish.splittime.protocol.ShownProtocol.discipline(dayRows, discipline)
    val rows = ru.fotofinish.splittime.protocol.ShownProtocol.ranked(dayRows, chosen)
    val deleteMode = if (chosen == "Все" || chosen == "Все виды") null else chosen
    val deleteRows = ru.fotofinish.splittime.protocol.ProtocolCut.rows(
        sessionCurrent, startStamp, endStamp, rows, ui.results, deleteMode,
    )
    val deleteNote = ru.fotofinish.splittime.protocol.ProtocolCut.note(
        sessionCurrent, endStamp == null, deleteRows, rows,
    )
    val conditionKey = vm.conditionKey(sessionCurrent, sessionDay, sessionPart)
    if (editConditions) {
        ConditionsPage(vm, onBack = { editConditions = false }, key = conditionKey)
        return
    }
    LaunchedEffect(chosen) {
        if (discipline != chosen) discipline = chosen
    }
    val watching = ui.role == PhoneRole.WATCH
    val attemptCount = rows.count { it.display.uppercase() != "DNS" }
    val chrono = rows.sortedBy { it.at }
    val windowAt = rows.maxOfOrNull { it.at } ?: sessionDay ?: System.currentTimeMillis()
    val exportIds = rows.map { it.id }.toSet()
    val partTitle = run {
        val bounds = vm.sessionBounds()
        val day = sessionDay
        val parts = if (!sessionCurrent && day != null) {
            bounds.parts(day, ru.fotofinish.splittime.protocol.ProtocolWindow.partTimes(ui.results, discipline))
        } else {
            emptyList()
        }
        val active = parts.firstOrNull { sessionId(it) == sessionPart }
            ?: parts.lastOrNull { it.trainingStart != null }
            ?: parts.lastOrNull()
        if (parts.size > 1 && active != null) bounds.title(active) else null
    }
    val periodText = protocolPeriod(sessionCurrent, sessionDay, startStamp, endStamp, partTitle)
    val deleteTitle = "Удалить протокол «$periodText" +
        (if (chosen == "Все" || chosen == "Все виды") "" else " · $chosen") + "»?"
    if (confirmClear) {
        RaceAlert(
            onDismissRequest = { confirmClear = false },
            containerColor = RaceColors.card,
            title = {
                Text(deleteTitle, color = RaceColors.text)
            },
            text = {
                Text(deleteNote + ScreenCopy.DELETE_PROTOCOL_BODY, color = RaceColors.secondary)
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearProtocol(deleteRows.map { it.id })
                    confirmClear = false
                }) { Text(ScreenCopy.deleteProtocolButton(deleteRows.size), color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    deleteId?.let { id ->
        val row = ui.results.firstOrNull { it.id == id }
        val name = row?.bib?.let { bib -> ui.athletes.firstOrNull { it.bib == bib }?.name }
        val who = ProtocolMenu.athleteLabel(row?.bib, name)
        val time = row?.seconds?.let { TimeFormat.format(it) } ?: row?.display
        RaceAlert(
            onDismissRequest = { deleteId = null },
            containerColor = RaceColors.card,
            title = { Text(ScreenCopy.deleteAttemptTitle(who, time), color = RaceColors.text) },
            text = { Text(ScreenCopy.DELETE_ATTEMPT_BODY, color = RaceColors.secondary) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteResult(id)
                    deleteId = null
                }) { Text(ScreenCopy.DELETE_ATTEMPT_BUTTON, color = RaceColors.worst) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Отмена", color = RaceColors.text) } },
        )
    }
    val conditions = vm.conditionsFor(conditionKey)
    val conditionsLine = ProtocolMenu.conditionsSummary(conditions)
    LaunchedEffect(ui.diskMessage, awaitingDisk) {
        if (awaitingDisk && ui.diskMessage.isNotEmpty()) {
            diskAlert = ui.diskMessage
            awaitingDisk = false
        }
    }
    diskAlert?.let { message ->
        val link = Regex("https?://\\S+").find(message)?.value?.trimEnd('.', ',')
        val published = message.startsWith("Ссылка на протокол:")
        RaceAlert(
            onDismissRequest = { diskAlert = null },
            containerColor = RaceColors.card,
            title = { Text(if (published) ProtocolMenu.PUBLISH_TITLE else ProtocolMenu.DISK_ALERT, color = RaceColors.text) },
            text = { Text(message, color = RaceColors.secondary) },
            confirmButton = {
                Row {
                    if (published && link != null) {
                        TextButton(onClick = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("протокол", link))
                        }) { Text(ProtocolMenu.COPY_LINK, color = RaceColors.accent) }
                        TextButton(onClick = {
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, link)
                            }
                            context.startActivity(android.content.Intent.createChooser(send, ProtocolMenu.SHARE_LINK))
                        }) { Text(ProtocolMenu.SHARE_LINK, color = RaceColors.accent) }
                    }
                    TextButton(onClick = { diskAlert = null }) { Text("OK", color = RaceColors.accent) }
                }
            },
        )
    }
    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InlineBar(title, onGuides = if (onBack == null) onGuides else null, onBack = onBack, backLabel = "Готово") {
                    ProtocolExportMenu(enabled = attemptCount > 0) { label ->
                        when (label) {
                            ProtocolMenu.export[0] -> vm.exportShare("xlsx", ids = exportIds, discipline = chosen, bySum = bySum, at = windowAt)
                            ProtocolMenu.export[1] -> vm.exportShare("pdf", ids = exportIds, discipline = chosen, bySum = bySum, at = windowAt)
                            ProtocolMenu.export[2] -> {
                                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(android.content.Intent.EXTRA_TEXT, vm.protocolCsv(exportIds))
                                }
                                context.startActivity(android.content.Intent.createChooser(send, label))
                            }
                            ProtocolMenu.export[3] -> vm.exportShare("fis", ids = exportIds, discipline = chosen, bySum = bySum, at = windowAt)
                            ProtocolMenu.exportCloud[0] -> {
                                awaitingDisk = true
                                vm.clearDiskMessage()
                                vm.uploadToDisk(ids = exportIds)
                            }
                            ProtocolMenu.exportCloud[1] -> {
                                awaitingDisk = true
                                vm.clearDiskMessage()
                                vm.uploadToDisk(true, exportIds)
                            }
                        }
                    }
                }
                ProtocolFilterCard(
                    ui, vm, sessionCurrent, sessionDay, sessionPart,
                    disciplineTitle = if (chosen == "Все" || chosen == "Все виды") ProtocolMenu.ALL_KINDS else chosen,
                    partMode = if (chosen == "Все" || chosen == "Все виды") "Все" else chosen,
                    chips = chips,
                    onCurrent = {
                        userMoved = true
                        sessionCurrent = true
                        sessionDay = null
                        sessionPart = null
                    },
                    onDay = {
                        userMoved = true
                        sessionCurrent = false
                        sessionDay = it
                        sessionPart = null
                    },
                    onPart = { sessionPart = it },
                    onDiscipline = { discipline = if (it == ProtocolMenu.ALL_KINDS) "Все" else it },
                )
                Row(
                    Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionLabel(ProtocolMenu.CONDITIONS)
                        Text(
                            conditionsLine.ifEmpty { ProtocolMenu.CONDITIONS_EMPTY },
                            color = if (conditionsLine.isEmpty()) RaceColors.secondary else RaceColors.text,
                            fontSize = 12.sp,
                        )
                    }
                    if (!watching) {
                        TextButton(onClick = { editConditions = true }) {
                            Text(
                                if (conditionsLine.isEmpty()) ProtocolMenu.ADD_CONDITIONS else ProtocolMenu.EDIT_CONDITIONS,
                                color = RaceColors.accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
                if (attemptCount == 0) {
                    Column(
                        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(ScreenCopy.PROTOCOL_EMPTY, color = RaceColors.secondary)
                        val live = endStamp == null && startStamp != null
                        val endedRecently = endStamp != null && System.currentTimeMillis() - endStamp < 50 * 60_000
                        val recentReal = ui.results.any { !it.demo && it.bib != Cmd.TRIAL_BIB && System.currentTimeMillis() - it.at < 50 * 60_000 }
                        if (ScreenCopy.canShowSample(live, recentReal, endedRecently)) {
                            SmallAction(ProtocolMenu.DEMO, RaceColors.accent, Modifier.fillMaxWidth(), mark = "wand.and.stars", minHeight = 44.dp, onClick = vm::addSampleTraining)
                        }
                    }
                } else {
                    SmallAction(
                        if (showStats) ProtocolMenu.HIDE_STATS else ProtocolMenu.SHOW_STATS,
                        RaceColors.accent,
                        Modifier.fillMaxWidth(),
                        mark = if (showStats) "chart.bar.xaxis" else "chart.bar.fill",
                        minHeight = 44.dp,
                    ) { showStats = !showStats }
                }
            }
        }
        if (attemptCount > 0 && showStats) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatsBody(ui, rows, bySum = bySum, onBySum = { bySum = it })
                }
            }
            if (!watching && ui.results.any { it.demo }) {
                item {
                    SmallAction(ProtocolMenu.DELETE_DEMO, RaceColors.worst, Modifier.fillMaxWidth()) { vm.removeDemoResults() }
                }
            }
        }
        if (attemptCount > 0 && !showStats) {
            item {
                Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SectionLabel(ProtocolMenu.attemptsTitle(chrono.size))
                    chrono.forEachIndexed { index, row ->
                        val name = row.bib?.let { bib -> ui.athletes.firstOrNull { it.bib == bib }?.name }
                        Box {
                            Row(
                                Modifier.fillMaxWidth().pointerInput(row.id, watching) {
                                    detectTapGestures(onLongPress = { if (!watching) attemptMenu = row.id })
                                }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(row.at)),
                                    color = RaceColors.secondary,
                                    fontSize = 16.sp,
                                    fontFamily = RaceType.face,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.width(52.dp),
                                )
                                Text(
                                    ProtocolMenu.athleteLabel(row.bib, name),
                                    color = RaceColors.text,
                                    fontSize = 16.sp,
                                    fontFamily = RaceType.face,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    row.seconds?.let { TimeFormat.format(it) } ?: row.display,
                                    color = RaceColors.text,
                                    fontSize = 16.sp,
                                    fontFamily = RaceType.face,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            DropdownMenu(
                                expanded = !watching && attemptMenu == row.id,
                                onDismissRequest = { attemptMenu = null },
                                containerColor = RaceColors.card,
                            ) {
                                DropdownMenuItem(
                                    text = { Text(ScreenCopy.DELETE_ATTEMPT_BUTTON, color = RaceColors.worst) },
                                    onClick = {
                                        attemptMenu = null
                                        deleteId = row.id
                                    },
                                )
                            }
                        }
                        if (index < chrono.lastIndex) GroupDivider()
                    }
                }
            }
        }
        if (attemptCount > 0 && !watching) {
            item {
                SmallAction(ProtocolMenu.DELETE_PROTOCOL, RaceColors.worst, Modifier.fillMaxWidth(), mark = "trash", minHeight = 44.dp) {
                    confirmClear = true
                }
            }
        }
    }
}

private fun shareRosterTemplate(context: android.content.Context, file: java.io.File) {
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = android.content.ClipData.newRawUri("шаблон", uri)
    }
    context.startActivity(android.content.Intent.createChooser(send, "Скачать пустой шаблон CSV"))
}

@Composable
private fun AthletesScreen(ui: UiState, vm: ConsoleViewModel, pending: String? = null, onPendingConsumed: () -> Unit = {}, onGuides: () -> Unit = {}) {
    val templateContext = androidx.compose.ui.platform.LocalContext.current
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
        AthleteCardPage(ui, vm, cardBib!!) { cardBib = null }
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
        MasterRosterPage(
            ui,
            onBack = { page = "lists" },
            onSave = { athlete, previous -> vm.saveMaster(athlete, previous) },
            onDelete = vm::deleteAthlete,
            onPaste = { page = "paste-master" },
            onClear = vm::clearAllAthletes,
            onTemplate = { shareRosterTemplate(templateContext, vm.writeEmptyRosterCsv()) },
        )
        return
    }
    val openPage = page
    if (openPage == "paste" || openPage == "paste-master" || openPage?.startsWith("paste-saved:") == true) {
        val into = when {
            openPage == "paste-master" -> "master"
            openPage.startsWith("paste-saved:") -> openPage.removePrefix("paste-saved:")
            else -> vm.openPasteTarget()
        }
        PasteRosterPage(vm, into) {
            page = when {
                into == "master" -> "master"
                into == "today" -> "lists"
                else -> "saved:$into"
            }
        }
        return
    }
    if (openPage?.startsWith("saved:") == true) {
        val id = openPage.removePrefix("saved:")
        SavedListEditor(ui, vm, onBack = { page = "lists" }, onPaste = { page = "paste-saved:$id" })
        return
    }
    if (page == "compare") {
        ComparePage(ui) { page = null }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InlineBar("Спортсмены", onGuides = onGuides)
        if (ui.rosterSource == "today") {
            MenuCard("Кто сегодня участвует · новый спортсмен", "${ui.todayBibs.size} из ${ui.athletes.size}") { page = "today" }
        }
        MenuCard("Списки спортсменов и данные", "эталон, импорт") { page = "lists" }
        var query by remember { mutableStateOf("") }
        Field("Фамилия или номер", query) { query = it }
        val shown = ui.activeAthletes.filter { AthleteSearch.matches(it.name, it.bib, query) }
        val marks = ru.fotofinish.splittime.protocol.TodayCaption.marks(
            shown.map { it.bib },
            ui.results,
            System.currentTimeMillis(),
            vm.sessionBounds(),
        )
        Text(ui.rosterTitle.substringBefore(" · "), color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (shown.isEmpty()) {
            Text(
                if (query.isNotEmpty()) {
                    "Никого не нашлось."
                } else {
                    "В списке на сегодня пока никого. «Кто сегодня участвует» — выше."
                },
                color = RaceColors.secondary,
            )
        }
        Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card)) {
        shown.forEachIndexed { index, athlete ->
            if (index > 0) GroupDivider()
            Row(
                Modifier.fillMaxWidth().clickable { cardBib = athlete.bib }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${Cmd.pad(athlete.bib, 3)} ${athlete.name}".trim(),
                        color = RaceColors.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val mark = marks[athlete.bib]
                    Text(
                        ru.fotofinish.splittime.protocol.TodayCaption.line(athlete.birthYear, mark?.best, mark?.place, vm.goalSeconds(athlete.bib)),
                        color = RaceColors.secondary,
                        fontSize = 12.sp,
                        fontFamily = RaceType.face,
                        fontWeight = RaceType.weight,
                    )
                }
                val mine = ui.results.filter { it.bib == athlete.bib && it.seconds != null && !it.demo }.sortedBy { it.at }
                val bestTime = mine.minOfOrNull { it.seconds!! }
                val gaps = if (bestTime != null && bestTime > 0 && mine.size >= 2) {
                    mine.takeLast(8).map { (it.seconds!! / bestTime - 1.0) * 100.0 }
                } else emptyList()
                if (gaps.size >= 2) GapSparkline(gaps, Modifier.width(64.dp).height(26.dp))
            }
        }
        }
        Text("График — отставание от своего лучшего, в процентах. Выше — медленнее.", color = RaceColors.secondary, fontSize = 12.sp)
        Text("Нажмите строку, чтобы открыть карточку.", color = RaceColors.secondary, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun GuidesPage(onBack: () -> Unit, initial: String? = null, onHelp: (() -> Unit)? = null) {
    var opened by remember { mutableStateOf(initial) }
    BackHandler(enabled = opened != null) { opened = null }
    val guide = opened?.let { GuideBook.find(it) }
    if (guide == null) {
        InfoPage("Инструкции", onBack = onBack) {
            Text("Разделы и шаги для этого телефона.", color = RaceColors.secondary, fontSize = 13.sp)
            GuideBook.groups.forEach { (name, guides) ->
                Text(name, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card)) {
                    guides.forEachIndexed { index, item ->
                        if (index > 0) GroupDivider()
                        Row(
                            Modifier.fillMaxWidth().clickable { opened = item.id }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SymbolMark(GuideBook.mark(item.id), box = 17.dp)
                            Column(Modifier.weight(1f)) {
                                Text(item.title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Text(item.subtitle, color = RaceColors.secondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            if (onHelp != null) MenuCard("Команды, индикаторы и коды ошибок", "установка, клавиши, команды", "book", 12.sp) { onHelp() }
        }
    } else {
        InfoPage(guide.title, onBack = { opened = null }) {
            Text(guide.subtitle, color = RaceColors.secondary, fontSize = 15.sp)
            guide.steps.forEachIndexed { index, step ->
                Row(
                    Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(16.dp)).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(Modifier.size(32.dp).background(RaceColors.accent, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(step.title, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(step.text, color = RaceColors.text, fontSize = 16.sp)
                    }
                }
            }
            if (guide.tips.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().background(RaceColors.cardHi, RoundedCornerShape(16.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SectionLabel("Полезно знать")
                    guide.tips.forEach { tip ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SymbolMark("lightbulb.fill", RaceColors.wait, 16.dp)
                            Text(tip, color = RaceColors.secondary, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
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
    onHubDone: (() -> Unit)? = null,
) {
    val templateContext = androidx.compose.ui.platform.LocalContext.current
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
    val hubRoot = page == "hub" && stack.size == 1 && onHubDone != null
    BackHandler(enabled = page != null) { if (hubRoot) onHubDone?.invoke() else goBack() }
    when {
        page == null -> MoreHome(ui, ::push)
        page == "settings" -> SettingsHome(ui.pultSeen, onBack = { goBack() }, ::push, sheet = true)
        page == "guides" -> GuidesPage(onBack = { goBack() }, onHelp = { push("help") })
        page.startsWith("guide:") -> GuidesPage(onBack = { goBack() }, initial = page.removePrefix("guide:"), onHelp = { push("help") })
        page == "hub" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            InlineBar("Меню", onBack = if (hubRoot) null else ({ goBack() })) {
                TextButton(onClick = { if (hubRoot) onHubDone?.invoke() else goBack() }) { Text("Готово", color = RaceColors.accent) }
            }
            HubMenu.tiles.forEach { row ->
                val live = when (row.id) {
                    "sensor", "connect" -> ui.sensorLine.ifBlank { row.subtitle }
                    "parents" -> if (ui.shareUrl.isNotBlank()) "включена" else row.subtitle
                    else -> row.subtitle
                }
                HubTile(row.title, live, row.symbol) { push(if (row.id == "settings") "settings" else row.id) }
            }
        }
        page == "stats" -> ProtocolScreen(ui, vm, title = "Статистика", onBack = { goBack() })
        page == "roster" -> InfoPage("Список спортсменов", onBack = { goBack() }) {
            RosterListsBody(ui, vm, onOpen = ::push)
            SmallAction("Кто сегодня участвует · новый спортсмен", RaceColors.accent, Modifier.fillMaxWidth(), onClick = onAthletes)
        }
        page == "master" -> MasterRosterPage(
            ui,
            onBack = { goBack() },
            onSave = { athlete, previous -> vm.saveMaster(athlete, previous) },
            onDelete = vm::deleteAthlete,
            onPaste = { push("paste-master") },
            onClear = vm::clearAllAthletes,
            onTemplate = { shareRosterTemplate(templateContext, vm.writeEmptyRosterCsv()) },
        )
        page == "paste" || page == "paste-master" || page.startsWith("paste-saved:") -> {
            val into = when {
                page == "paste-master" -> "master"
                page.startsWith("paste-saved:") -> page.removePrefix("paste-saved:")
                else -> vm.openPasteTarget()
            }
            PasteRosterPage(vm, into) { goBack() }
        }
        page.startsWith("saved:") -> SavedListEditor(
            ui,
            vm,
            onBack = { goBack() },
            onPaste = { push("paste-saved:" + page.removePrefix("saved:")) },
        )
        page == "compare" -> ComparePage(ui) { goBack() }
        page == "terminal" -> TerminalPage(ui, vm) { goBack() }
        page == "parents-qr" -> ParentsQrPage(ui, vm, onBack = { goBack() }, onSetup = { push("parents") }, sheet = true)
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
        page == "results-board" -> ResultsBoardPage(vm.boardItems()) { goBack() }
        page == "coach-watch" -> CoachWatchPage(onBack = { goBack() }, fetch = vm::fetchCoachSession, edit = vm::sendWatchedEdit)
        page == "trial" -> InfoPage("Пробный заезд", onBack = { goBack() }) {
            Text("Номер 999. Финиш пробного заезда в протокол не пишется.", color = RaceColors.secondary, fontSize = 13.sp)
            ui.banner?.let { Text(it, color = RaceColors.wait, fontWeight = FontWeight.SemiBold) }
            TrialStep(ui, vm, showArm = true)
        }
        page == "readiness" -> InfoPage("Готовность", onBack = { goBack() }, sheet = true) {
            TextButton(onClick = vm::refreshReadiness) { Text("Проверить всё", color = RaceColors.accent) }
            ui.readiness.forEach { CheckRow(it, vm) }
        }
        page == "today" -> SheetPage(onDismiss = { goBack() }) {
            TodayPage(ui, vm, onBack = { goBack() }, onOpen = ::push, onTraining = onTraining, onEnded = onShowTraining, backLabel = "Закрыть")
        }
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
            var coach by remember { mutableStateOf(vm.pref("coach.name")) }
            Field("Подпись тренера", coach) { coach = it }
            SmallAction("Запомнить подпись", RaceColors.cardHi) { vm.saveCoachName(coach) }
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
        InlineBar("Ещё", onGuides = { onOpen("hub") })
        tiles.filter { it.wide }.forEach { row ->
            WideTile(row.title, moreSubtitle(ui, row.id, row.subtitle), row.symbol) { onOpen(row.id) }
        }
        val grid = tiles.filter { !it.wide }
        grid.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { row ->
                    GridTile(row.title, moreSubtitle(ui, row.id, row.subtitle), row.symbol, { onOpen(row.id) }, Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun moreSubtitle(ui: UiState, id: String, fallback: String): String = when (id) {
    "roster" -> "${ui.athletes.size} в эталоне · добавить, изменить данные, импорт"
    "parents" -> if (ui.lanOn || ui.shareUrl.isNotBlank()) "Включена · QR-код, ссылка, Telegram" else fallback
    else -> fallback
}

@Composable
private fun SettingsHome(pultSeen: Boolean, onBack: () -> Unit, onOpen: (String) -> Unit, sheet: Boolean = false) {
    val body: @Composable ColumnScope.() -> Unit = {
        GroupedSection(
            "До тренировки",
            "Связь с мостом, датчики, табло, часы, режим гонки и списки. Команды из «Мост», «Датчик» и «Часы» уходят на подключённое оборудование.",
            inset = !sheet,
        ) {
            SettingsMenu.before().forEachIndexed { index, row ->
                if (index > 0) GroupDivider(58.dp)
                SettingsRow(row.title, row.subtitle, row.symbol) { onOpen(row.id) }
            }
        }
        GroupedSection("Во время тренировки", inset = !sheet) {
            SettingsMenu.during(pultSeen).forEachIndexed { index, row ->
                if (index > 0) GroupDivider(58.dp)
                SettingsRow(row.title, row.subtitle, row.symbol) { onOpen(row.id) }
            }
        }
        GroupedSection("После тренировки", "Протокол, Яндекс Диск, страница для родителей, копия данных.", inset = !sheet) {
            SettingsMenu.after().forEachIndexed { index, row ->
                if (index > 0) GroupDivider(58.dp)
                SettingsRow(row.title, row.subtitle, row.symbol) { onOpen(row.id) }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (sheet) {
        RaceSheet(onDismiss = onBack, title = "Настройки", dismissLabel = "Закрыть", expanded = true, content = body)
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InlineBar("Настройки", onBack = onBack)
            body()
        }
    }
}

@Composable
internal fun InfoPage(
    title: String,
    onBack: () -> Unit,
    sheet: Boolean = false,
    dismiss: String = "Закрыть",
    content: @Composable ColumnScope.() -> Unit,
) {
    if (sheet) {
        RaceSheet(onDismiss = onBack, title = title, dismissLabel = dismiss, expanded = true, content = content)
        return
    }
    Column(Modifier.fillMaxSize()) {
        InlineBar(title, onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}

@Composable
internal fun MenuCard(title: String, subtitle: String, symbol: String? = null, valueSize: androidx.compose.ui.unit.TextUnit = 17.sp, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.chip).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (symbol != null) {
            Box(Modifier.size(34.dp).background(RaceColors.cardHi, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                SymbolMark(symbol, box = 18.dp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(subtitle, color = RaceColors.secondary, fontSize = valueSize)
        }
    }
}

@Composable
private fun StatsBody(
    ui: UiState,
    rows: List<ProtocolEntry>,
    bySum: Boolean,
    onBySum: (Boolean) -> Unit,
) {
    var athleteBib by remember { mutableStateOf<Int?>(null) }
    val board = remember(rows, ui.athletes) {
        TrainingBoard.of(rows) { bib -> ui.athletes.firstOrNull { it.bib == bib }?.name }
    }
    athleteBib?.let { bib ->
        val person = board.people.firstOrNull { (it.bib ?: -1) == bib }
        val sheetTitle = person?.bib?.let { ProtocolMenu.athleteLabel(it, person.name) } ?: "Без номера"
        RaceSheet(
            onDismiss = { athleteBib = null },
            title = sheetTitle,
            dismissLabel = "Назад",
            expanded = true,
        ) {
            AthleteAttemptPage(ui, rows, bib)
        }
    }
    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(setOf<Int>()) }
    var compare by remember { mutableStateOf(false) }
    val ranked = board.ranked(bySum && board.hasTwoRuns)
    if (compare) {
        RaceSheet(onDismiss = { compare = false }, title = ProtocolMenu.COMPARE_TITLE, dismissLabel = "Готово", expanded = true) {
            CompareChosen(ui, rows, picked)
        }
    }
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(ProtocolMenu.BEST, RaceColors.accent)
        DigitText(board.bestSeconds?.let { TimeFormat.format(it) } ?: "—", 56.sp, RaceColors.best)
        val bestName = board.bestBib?.let { bib -> ui.athletes.firstOrNull { it.bib == bib }?.name }
        Text(
            when {
                board.bestSeconds == null -> " "
                board.bestBib == null -> "Без номера"
                else -> "Спортсмен ${ProtocolMenu.athleteLabel(board.bestBib, bestName)}"
            },
            color = RaceColors.text,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val tiles = listOf(
        "Попыток" to board.attempts.toString(),
        "Спортсменов" to board.athleteCount.toString(),
        "DNF" to board.dnf.toString(),
        "Среднее" to (board.average?.let { TimeFormat.rounded(it) } ?: "—"),
        "Медиана" to (board.median?.let { TimeFormat.rounded(it) } ?: "—"),
        "Разброс" to (board.spread?.let { "±${"%.2f".format(java.util.Locale.US, it)}" } ?: "—"),
    )
    tiles.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (label, value) ->
                Column(
                    Modifier.weight(1f).background(RaceColors.card, RaceShape.card).padding(10.dp),
                ) {
                    Text(label, color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    Text(value, color = if (label == "DNF" && board.dnf > 0) RaceColors.worst else RaceColors.text, fontFamily = RaceType.face, fontWeight = RaceType.weight, fontSize = 18.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
    if (board.times.size > 1) {
        Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(ProtocolMenu.TRACK)
            TrackTrendChart(rows) { bib -> ui.athletes.firstOrNull { it.bib == bib }?.name }
        }
    }
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (bySum && board.hasTwoRuns) ProtocolMenu.ATHLETES_SUM else ProtocolMenu.ATHLETES_BEST,
                color = RaceColors.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { picking = !picking; if (!picking) picked = emptySet() }) {
                Text(if (picking) "Отмена" else ProtocolMenu.COMPARE, color = RaceColors.accent, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        if (picking) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (picked.size < 2) ProtocolMenu.COMPARE_NEED else ProtocolMenu.chosenCount(picked.size),
                    color = RaceColors.secondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { if (picked.size >= 2) compare = true }, enabled = picked.size >= 2) {
                    Text(ProtocolMenu.COMPARE_GO, color = RaceColors.accent, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
        }
        if (board.hasTwoRuns) {
            Segmented(listOf(ProtocolMenu.BY_BEST, ProtocolMenu.BY_SUM), if (bySum) ProtocolMenu.BY_SUM else ProtocolMenu.BY_BEST) {
                onBySum(it == ProtocolMenu.BY_SUM)
            }
        }
        Row {
            Text("№", color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(52.dp))
            Text("Попыт.", color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(48.dp))
            Spacer(Modifier.weight(1f))
            Text("Лучшее", color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
            Text(if (bySum && board.hasTwoRuns) "Сумма" else "Среднее", color = RaceColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
        }
        ranked.forEachIndexed { index, person ->
            val sumMode = bySum && board.hasTwoRuns
            val key = person.bib ?: -1
            val lead = index == 0 && person.bib != null && (if (sumMode) person.twoRunSum else person.best) != null
            Row(
                Modifier.fillMaxWidth().clickable {
                    if (picking) picked = if (key in picked) picked - key else picked + key
                    else athleteBib = key
                }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (picking) {
                    val on = key in picked
                    Text(if (on) "✓" else "○", color = if (on) RaceColors.accent else RaceColors.secondary, modifier = Modifier.width(22.dp))
                }
                Text(
                    person.bib?.let { Cmd.pad(it, 3) } ?: "—",
                    color = if (lead) RaceColors.best else RaceColors.text,
                    fontFamily = RaceType.face,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    modifier = Modifier.width(52.dp),
                )
                Text("${person.attempts}", color = RaceColors.secondary, fontFamily = RaceType.face, modifier = Modifier.width(48.dp), maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text(person.best?.let { TimeFormat.format(it) } ?: "DNF", color = RaceColors.text, fontFamily = RaceType.face, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(72.dp), textAlign = TextAlign.End, maxLines = 1, softWrap = false)
                Text(
                    (if (sumMode) person.twoRunSum else person.average)?.let { TimeFormat.format(it) } ?: "—",
                    color = if (sumMode) RaceColors.text else RaceColors.secondary,
                    fontFamily = RaceType.face,
                    modifier = Modifier.width(64.dp),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                )
                val trend = person.trend
                Text(
                    when {
                        trend == null || kotlin.math.abs(trend) < 0.0005 -> "·"
                        trend < 0 -> "↓"
                        else -> "↑"
                    },
                    color = when {
                        trend == null || kotlin.math.abs(trend) < 0.0005 -> RaceColors.secondary
                        trend < 0 -> RaceColors.best
                        else -> RaceColors.worst
                    },
                    modifier = Modifier.width(18.dp),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
            }
            val group = ui.athletes.firstOrNull { it.bib == person.bib }?.group?.takeIf { it.isNotBlank() }
            val caption = listOfNotNull(person.name?.takeIf { it.isNotBlank() }, group).joinToString(" · ")
            if (caption.isNotEmpty()) {
                Text(caption, color = RaceColors.secondary, fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(
            ProtocolMenu.TREND_FOOTER,
            color = RaceColors.secondary,
            fontSize = 11.sp,
        )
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AthleteComparePanel(rows, lines)
    }
}

private fun sessionId(key: ru.fotofinish.splittime.protocol.TrainingBounds.Key): String =
    "${key.trainingStart ?: 0}-${key.day}-${key.after ?: 0}"

/** Одна тренировка, не утро/день/вечер. «Текущая» — идущая или последняя. День с двумя тренировками делится по их границам. */
private fun sessionResults(
    ui: UiState,
    vm: ConsoleViewModel,
    current: Boolean,
    day: Long?,
    part: String?,
    discipline: String,
    partMode: String = discipline,
): List<ProtocolEntry> {
    val bounds = vm.sessionBounds()
    val start = vm.currentTrainingStart()
    val end = vm.currentTrainingEnd()
    val times = ProtocolWindow.partTimes(ui.results, partMode)
    val chosenDay = day ?: times.maxOrNull()?.let { ru.fotofinish.splittime.protocol.TrainingBounds.startOfDay(it) }
    val parts = if (!current && chosenDay != null) bounds.parts(chosenDay, times) else emptyList()
    val active = parts.firstOrNull { sessionId(it) == part }
        ?: parts.lastOrNull { it.trainingStart != null }
        ?: parts.lastOrNull()
    val today = ru.fotofinish.splittime.protocol.TrainingBounds.startOfDay(System.currentTimeMillis())
    val todayParts = bounds.parts(today, times)
    val todayKey = todayParts.lastOrNull { it.trainingStart != null } ?: todayParts.lastOrNull()
    return ui.results.filter { row ->
        if (row.bib == Cmd.TRIAL_BIB) return@filter false
        if (discipline != "Все" && row.mode != discipline) return@filter false
        if (current) {
            if (start != null && end == null) row.at >= start
            else if (start != null && end != null) row.at in start..end
            else ru.fotofinish.splittime.protocol.TrainingBounds.sameDay(row.at, today) &&
                (todayKey == null || bounds.key(row.at) == todayKey)
        } else {
            chosenDay != null && ru.fotofinish.splittime.protocol.TrainingBounds.sameDay(row.at, chosenDay) &&
                (parts.size <= 1 || active == null || bounds.key(row.at) == active)
        }
    }.let { rows -> if (rows.any { !it.demo }) rows.filter { !it.demo } else rows }
}

private fun sameLocalDay(a: Long, b: Long): Boolean {
    val left = java.util.Calendar.getInstance().apply { timeInMillis = a }
    val right = java.util.Calendar.getInstance().apply { timeInMillis = b }
    return left.get(java.util.Calendar.YEAR) == right.get(java.util.Calendar.YEAR) &&
        left.get(java.util.Calendar.DAY_OF_YEAR) == right.get(java.util.Calendar.DAY_OF_YEAR)
}

@Composable
private fun AthleteAttemptPage(ui: UiState, results: List<ProtocolEntry>, bib: Int) {
    val mine = results.filter { if (bib < 0) it.bib == null else it.bib == bib }.sortedBy { it.at }
    val times = mine.mapNotNull { it.seconds }
    val best = times.minOrNull()
    val average = if (times.isEmpty()) null else times.average()
    val spread = if (times.size >= 2) {
        val mean = times.average()
        kotlin.math.sqrt(times.sumOf { (it - mean) * (it - mean) } / (times.size - 1))
    } else null
    val trend = if (times.size >= 2) times.last() - times.first() else null
    val tiles = listOf(
        "Лучшее" to (best?.let { TimeFormat.format(it) } ?: "—"),
        "Среднее" to (average?.let { TimeFormat.rounded(it) } ?: "—"),
        "Разброс" to (spread?.let { "±${"%.2f".format(java.util.Locale.US, it)}" } ?: "—"),
        "Прогресс" to (trend?.let { "%+.2f".format(java.util.Locale.US, it) } ?: "—"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (label, value) ->
                    val tone = when {
                        label == "Лучшее" -> RaceColors.best
                        label == "Прогресс" && (trend ?: 0.0) < -0.0005 -> RaceColors.best
                        label == "Прогресс" && (trend ?: 0.0) > 0.0005 -> RaceColors.worst
                        else -> RaceColors.text
                    }
                    Column(Modifier.weight(1f).background(RaceColors.card, RoundedCornerShape(16.dp)).padding(14.dp)) {
                        SectionLabel(label)
                        DigitText(value, 26.sp, tone)
                    }
                }
            }
        }
        if (times.size > 1) {
            Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Попытки")
                AttemptChart(times, average = average)
            }
        }
        Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(ProtocolMenu.allAttemptsTitle(mine.count { it.display.uppercase() != "DNS" }))
            mine.forEachIndexed { index, row ->
                val gap = if (row.seconds != null && best != null) TimeFormat.formatGap(row.seconds - best) else null
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${index + 1}", color = RaceColors.secondary, fontFamily = RaceType.face, modifier = Modifier.width(28.dp))
                    Text(
                        java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(row.at)),
                        color = RaceColors.secondary,
                        fontFamily = RaceType.face,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        row.seconds?.let { TimeFormat.format(it) } ?: row.display,
                        color = if (row.seconds != null && row.seconds == best) RaceColors.best else RaceColors.text,
                        fontFamily = RaceType.face,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (gap != null) {
                        Text(gap, color = RaceColors.secondary, fontFamily = RaceType.face, modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
                    }
                }
            }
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
        if (topic == "data-logo") Section("Логотип команды") {
            val preview = remember(ui.logoStamp, ui.logoCustom) { vm.logoPreview() }
            if (preview != null) {
                Image(
                    preview.asImageBitmap(),
                    contentDescription = "Логотип команды",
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
        if (topic == "phone") Section("Телефон") {
            Text("Где стоит этот телефон. Роли «Я на старте», «Я на финише» и «Я смотрю» выбираются на вкладке «Тренировка».", color = RaceColors.secondary, fontSize = 13.sp)
            Segmented(
                listOf("На старте", "На финише"),
                if (ui.role == PhoneRole.FINISH) "На финише" else "На старте",
            ) { pick -> vm.setRole(if (pick == "На финише") PhoneRole.FINISH else PhoneRole.START) }
            SwitchRow("Кнопка «Видео финиша»", ui.finishVideo) { vm.setFinishVideo(!ui.finishVideo) }
        }
        if (topic == "phone") Section("Оформление") {
            Segmented(
                ConsoleAppearance.entries.map { it.title },
                ConsoleAppearance.entries.firstOrNull { it.storage == ui.appearance }?.title ?: ConsoleAppearance.entries.first().title,
            ) { title ->
                ConsoleAppearance.entries.firstOrNull { it.title == title }?.let(vm::setAppearance)
            }
            SwitchRow("Режим «В перчатках»", ui.gloves) { vm.setGloves(!ui.gloves) }
            SwitchRow("Кнопки громкости: «+» СТАРТ, «−» сошёл", ui.volumeKeys) { vm.setVolumeKeys(!ui.volumeKeys) }
            Text("«Снег» — для яркого солнца: чёрное на белом, крупные цифры, без серых подписей. Кнопки громкости работают на «Тренировке» во время тренировки: «+» — СТАРТ, «−» — окно «сошёл» для первого на трассе; громкость при этом не меняется. «В перчатках» — на «Тренировке» крупные клавиши и только номер, СТАРТ, кто на трассе и табло.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "phone") Section("Экран блокировки") {
            SwitchRow("На экране блокировки", ui.liveBoard) { vm.setLiveBoard(!ui.liveBoard) }
            Text("Кто на трассе с бегущим временем и последний финиш с местом — на экране блокировки. Исчезает через 20 минут без стартов и финишей.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "connect") Section("Связь") {
            MenuCard("Терминал", "команды и ответы датчика") { onNavigate("terminal") }
            Text(ui.linkTitle, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            Text(ui.bridgeTitle, color = RaceColors.secondary, fontSize = 13.sp)
            if (ui.sensorLine.isNotEmpty()) Text(ui.sensorLine, color = RaceColors.text, fontSize = 14.sp)
            ui.battery?.let { Text("Мост: $it", color = if (ui.batteryLow) RaceColors.worst else RaceColors.secondary, fontSize = 13.sp) }
            Field("Адрес моста", ui.hostText, decimal = true) { vm.setHost(it) }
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
            Text("UART (FFE1, Nordic, Microchip). Имя FotoFinish-Bridge — мост, иначе датчик напрямую. Если за 15 с никого нет, связь возвращается на Wi-Fi.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction(if (ui.demo) "Выключить демо" else "Демо-режим", RaceColors.wait) { vm.setDemo(!ui.demo) }
            }
            if (ui.foundBridges.isNotEmpty()) {
                Text("Мост в сети", color = RaceColors.secondary, fontSize = 12.sp)
                ui.foundBridges.forEach { name ->
                    TextButton(onClick = { vm.useFoundBridge(name) }) { Text(name, color = RaceColors.accent) }
                }
            }
        }
        if (topic == "link") Section("Связь сейчас") {
            Text(ui.linkTitle, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            Text(ui.bridgeTitle, color = RaceColors.secondary, fontSize = 13.sp)
        }
        if (topic == "link") Section("Пароль моста") {
            SettingHint("Установите пароль")
            Field("Пароль моста", ui.password, password = true) { vm.setPassword(it) }
            var owner by remember { mutableStateOf(vm.ownerPassword()) }
            Field("Системный пароль владельца", owner, password = true) { owner = it }
            SmallAction("Запомнить пароль в приложении", RaceColors.cardHi) { vm.setPassword(ui.password) }
            SmallAction("Запомнить системный пароль", RaceColors.cardHi) { vm.setOwnerPassword(owner) }
            Text("Не короче 6 символов. «Войти» запоминает пароль и шлёт @auth. «Сменить на мосту» — @setpass, запоминается после ответа моста. Снять пароль можно только по USB. Отвергнутый пароль сам больше не повторяется.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Войти", RaceColors.accent) { vm.login() }
                SmallAction("Сменить на мосту", RaceColors.cardHi) { vm.setBridgePassword() }
            }
            if (ui.authFailed) Text("Мост не принял пароль", color = RaceColors.worst, fontSize = 13.sp)
        }
        if (topic == "link") Section("Связь") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LineEnding.entries.forEach { ending ->
                    TextButton(onClick = { vm.setLineEnding(ending) }) {
                        Text(ending.title, color = if (ui.lineEnding == ending) RaceColors.accent else RaceColors.secondary)
                    }
                }
            }
            SwitchRow("Автоподключение к последнему датчику", ui.autoReconnect) { vm.setAutoReconnect(!ui.autoReconnect) }
            Text("Serial Bluetooth Terminal по умолчанию отправляет CR+LF. Если датчик не реагирует на команды, попробуйте другой вариант.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "pult") Section("Связь") {
            Text(if (ui.pultOnline) "Пульт на связи" else "Пульт не на связи", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            ui.pultBattery?.let { Text("Заряд пульта: $it", color = RaceColors.text, fontSize = 14.sp) }
            Text(
                ui.pultFirmware?.let { "Прошивка пульта: $it" } ?: "Прошивка пульта: до 2.1 (обновите)",
                color = RaceColors.secondary,
                fontSize = 13.sp,
            )
            SmallAction("Обновить", RaceColors.cardHi) { vm.refreshReadiness() }
        }
        if (topic == "pult") Section("Интервал старта — всем") {
            var allSeconds by remember { mutableIntStateOf(ui.pultInterval.coerceIn(1, 600)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Интервал", color = RaceColors.text, modifier = Modifier.weight(1f))
                Text("$allSeconds с", color = RaceColors.text, fontWeight = FontWeight.Bold, fontFamily = RaceType.face)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("−1 с", RaceColors.cardHi) { allSeconds = (allSeconds - 1).coerceIn(1, 600) }
                SmallAction("+1 с", RaceColors.accent) { allSeconds = (allSeconds + 1).coerceIn(1, 600) }
            }
            SmallAction("Установить всем одинаково", if (ui.pultOnline) RaceColors.accent else RaceColors.cardHi, Modifier.fillMaxWidth()) {
                if (ui.pultOnline) vm.pultSetAll(allSeconds)
            }
            if (ui.pultInterval != allSeconds || ui.bibIntervals.isNotEmpty()) {
                Text(
                    "Сейчас: всем ${ui.pultInterval} с" + if (ui.bibIntervals.isEmpty()) "" else ", у ${ui.bibIntervals.size} номеров свой",
                    color = RaceColors.secondary,
                    fontSize = 12.sp,
                )
            }
        }
        if (topic == "pult") PultIntervalBlock(ui, vm)
        if (topic == "pult") Section("Очередь на пульте") {
            if (ui.pultQueue.isEmpty()) {
                Text("Очередь пуста", color = RaceColors.secondary, fontSize = 13.sp)
            } else {
                ui.pultQueue.split(", ").filter { it.isNotBlank() }.forEach { row ->
                    val bib = row.filter { it.isDigit() }.toIntOrNull()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(row, color = RaceColors.text, modifier = Modifier.weight(1f))
                        if (bib != null) {
                            TextButton(onClick = { vm.pultRemove(bib) }) { Text("Убрать", color = RaceColors.wait) }
                        }
                    }
                }
            }
            if (ui.pultOnCourse.isNotEmpty()) Text("На трассе: ${ui.pultOnCourse}", color = RaceColors.text, fontSize = 14.sp)
            Text("Номера обычно набирают на пульте; отсюда можно добавить или убрать номер.", color = RaceColors.secondary, fontSize = 12.sp)
            var queueBib by remember { mutableStateOf("") }
            Field("Номер", queueBib, number = true) { queueBib = it.filter { ch -> ch.isDigit() }.take(3) }
            SmallAction("В очередь", if (ui.pultOnline && queueBib.toIntOrNull()?.let { it > 0 } == true) RaceColors.accent else RaceColors.cardHi, Modifier.fillMaxWidth()) {
                val number = queueBib.toIntOrNull() ?: return@SmallAction
                if (number > 0 && ui.pultOnline) {
                    vm.pultEnqueue(number)
                    queueBib = ""
                }
            }
        }
        if (topic == "pult") Section("Стартовый список в пульт") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Список в конец", RaceColors.accent) { vm.pultLoadList(false) }
                var replaceQueue by remember { mutableStateOf(false) }
                if (replaceQueue) {
                    RaceAlert(
                        onDismissRequest = { replaceQueue = false },
                        containerColor = RaceColors.card,
                        title = { Text("Заменить очередь пульта?", color = RaceColors.text) },
                        text = { Text(ScreenCopy.PULT_REPLACE_BODY, color = RaceColors.secondary) },
                        confirmButton = {
                            TextButton(onClick = { vm.pultLoadList(true); replaceQueue = false }) {
                                Text("Заменить (${ui.todayBibs.size})", color = RaceColors.worst)
                            }
                        },
                        dismissButton = { TextButton(onClick = { replaceQueue = false }) { Text("Отмена", color = RaceColors.text) } },
                    )
                }
                SmallAction("Заменить очередь", RaceColors.wait) { replaceQueue = true }
            }
        }
        if (topic == "pult") Section("Старт через калитку") {
            SmallAction("Датчик: калитка без фиксации (#o3)", RaceColors.accent, Modifier.fillMaxWidth()) {
                vm.sendCommand(Cmd.sensor(3))
            }
            Text("Команда уходит на подключённый стартовый датчик. Калитка пружинит назад — «без фиксации» (#o3).", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "pult") Section("Результаты с пульта") {
            if (ui.pultResults.isEmpty()) {
                Text("Результатов с пульта пока нет", color = RaceColors.secondary, fontSize = 13.sp)
            }
            ui.pultResults.take(20).forEach { line ->
                val bib = line.substringBefore("|")
                val result = line.substringAfter("|")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("№$bib", color = RaceColors.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(result, color = RaceColors.text, fontFamily = RaceType.face)
                }
            }
        }
        if (topic == "pult") Section("События пульта") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Журнал", color = RaceColors.secondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (ui.pultEvents.isNotEmpty()) {
                    TextButton(onClick = vm::pultClearEvents) { Text("Очистить", color = RaceColors.accent) }
                }
            }
            if (ui.pultEvents.isEmpty()) {
                Text("Событий пока нет", color = RaceColors.secondary, fontSize = 13.sp)
            }
            ui.pultEvents.take(30).forEach { line ->
                Text(line, color = RaceColors.text, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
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
            CompetitionForm(
                athletes = ui.athletes,
                startList = vm.draftStartBibs(),
                watching = ui.role == PhoneRole.WATCH,
                onEditList = { list ->
                    vm.saveStartList(list)
                    onNavigate("start-list")
                },
            ) { name, attempts, reverse, best, group, dnfContinue, interval, format, queue ->
                vm.startCompetition(
                    name,
                    attempts,
                    reverse,
                    best,
                    interval,
                    group.ifBlank { null },
                    dnfContinue,
                    startList = queue,
                    format = format,
                )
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
            Text("Лента 58 или 80 мм: место, номер, имя и результат. Принтер выбирает окно печати Android.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "sound") Section("Голос") {
            SwitchRow("Объявлять результат", ui.voiceOn) { vm.setVoice(!ui.voiceOn) }
            if (ui.voiceOn) {
                SwitchRow("Вызывать на старт (интервал)", ui.voiceCall) { vm.setVoiceCall(!ui.voiceCall) }
                SmallAction("Проверить голос", RaceColors.cardHi) { vm.checkVoice() }
            }
            SwitchRow("Сигналы последних 5 секунд интервала", ui.intervalBeeps) { vm.setIntervalBeeps(!ui.intervalBeeps) }
            Text("На финише телефон говорит номер, время до сотых и место. В соревновании с интервалом старта — «На старт номер 7» за 10 секунд и короткие сигналы.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "sound") Section("Сигнал на финише") {
            SwitchRow("Звук на финише", ui.finishSound) { vm.setFinishSound(!ui.finishSound) }
            SwitchRow("Вибрация на финише", ui.finishVibration) { vm.setFinishVibration(!ui.finishVibration) }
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
                    var diskPage by remember { mutableStateOf(false) }
                    SmallAction("Войти в Яндекс Диск", if (login == null) RaceColors.cardHi else RaceColors.accent) {
                        diskPage = login != null
                    }
                    if (diskPage && login != null) {
                        Text("Вход открыт здесь. Токен с oauth.yandex.ru подставится сам, когда страница его покажет.", color = RaceColors.secondary, fontSize = 12.sp)
                        androidx.compose.ui.viewinterop.AndroidView(
                            factory = { ctx ->
                                android.webkit.WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webViewClient = object : android.webkit.WebViewClient() {
                                        override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                                            val found = YandexDiskApi.token(url.orEmpty())
                                                ?: view?.url?.let { YandexDiskApi.token(it) }
                                            if (found != null) {
                                                vm.signInDisk(found)
                                                diskPage = false
                                            }
                                        }
                                    }
                                    loadUrl(login)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(420.dp),
                        )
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
        if (topic == "data") Section("Логотип команды") {
            val preview = remember(ui.logoStamp, ui.logoCustom) { vm.logoPreview() }
            if (preview != null) {
                Image(
                    preview.asImageBitmap(),
                    contentDescription = "Логотип команды",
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
        if (topic == "parents") Section("У трассы, без интернета") {
            SwitchRow("Страница в локальной сети", ui.lanOn) { vm.setLanPage(!ui.lanOn) }
            if (ui.localUrl.isNotBlank()) {
                QrBlock(ui.localUrl)
                Text(ui.localUrl, color = RaceColors.accent, fontSize = 13.sp)
                Text("Открытий страницы: ${ui.pageOpens}", color = RaceColors.secondary, fontSize = 12.sp)
                val context = androidx.compose.ui.platform.LocalContext.current
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallAction("Копировать", RaceColors.cardHi, Modifier.weight(1f)) {
                        val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clip.setPrimaryClip(android.content.ClipData.newPlainText("parents", ui.localUrl))
                    }
                    SmallAction("Отправить", RaceColors.accent, Modifier.weight(1f)) {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, ui.localUrl)
                        }
                        context.startActivity(android.content.Intent.createChooser(send, "Страница для родителей"))
                    }
                }
            }
            Text(
                if (ui.shareUrl.isEmpty()) "Ссылка для родителей появится на телефоне «Я на старте»." else ui.shareUrl,
                color = RaceColors.text,
                fontSize = 14.sp,
            )
            Text("Пустые поля не затирают уже сохранённые ключи.", color = RaceColors.secondary, fontSize = 12.sp)
            var bucket by remember { mutableStateOf(vm.pref("cloud.bucket")) }
            var key by remember { mutableStateOf("") }
            var secret by remember { mutableStateOf("") }
            var folder by remember { mutableStateOf(vm.pref("cloud.folder", "live")) }
            var token by remember { mutableStateOf("") }
            var chat by remember { mutableStateOf(vm.pref("tg.chat")) }
            var minute by remember { mutableStateOf(vm.pref("cloud.minute") == "1") }
            Field("Бакет (имя хранилища)", bucket) { bucket = it }
            if (vm.pref("cloud.key").isNotEmpty()) Text("Ключ доступа сохранён", color = RaceColors.best, fontSize = 12.sp)
            Field("Идентификатор ключа", key) { key = it }
            Field("Секретный ключ", secret, password = true) { secret = it }
            Field("Папка (латиница, цифры, «-»)", folder) { folder = it }
            SmallAction("Опубликовать сейчас", RaceColors.accent) { vm.setCloud(true, bucket, key, secret, folder) }
            SwitchRow("Обновлять ссылку каждую минуту", minute) {
                minute = !minute
                vm.setCloudMinute(minute)
            }
            if (vm.pref("tg.token").isNotEmpty()) Text("Токен бота сохранён", color = RaceColors.best, fontSize = 12.sp)
            Field("Токен бота от @BotFather", token, password = true) { token = it }
            Field("Канал: @имя или числовой id", chat) { chat = it }
            SmallAction("Отправить в Telegram", RaceColors.cardHi) { vm.setTelegram(true, token, chat) }
            MenuCard("Для родителей", "QR страницы результатов") { onNavigate("parents-qr") }
            Text("PDF на Яндекс Диске", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            if (ui.diskSignedIn) {
                SmallAction("Опубликовать сейчас", RaceColors.accent, Modifier.fillMaxWidth()) { vm.uploadToDisk(true) }
                if (ui.publicUrl.isNotBlank()) {
                    QrBlock(ui.publicUrl)
                    Text(ui.publicUrl, color = RaceColors.accent, fontSize = 12.sp)
                }
                if (ui.diskMessage.isNotEmpty()) Text(ui.diskMessage, color = RaceColors.secondary, fontSize = 12.sp)
            } else {
                Text("Войдите в Яндекс Диск («Настройки» → «Результаты и данные») — и протокол можно будет открыть по ссылке из любого места.", color = RaceColors.secondary, fontSize = 12.sp)
            }
            Text("Сейчас на странице", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
            Text(ui.competitionName.ifBlank { ui.variant.title }, color = RaceColors.text, fontWeight = FontWeight.Bold)
            Text("Результатов: ${ui.results.size}", color = RaceColors.secondary, fontSize = 13.sp)
        }
        if (topic == "race") Section("Гонка и спортсмены") {
            MenuCard("Режим гонки", ui.variant.title) { onNavigate("modes") }
            MenuCard("Списки спортсменов", "${ui.athletes.size} в эталоне") { onNavigate("roster") }
        }
        if (topic == "sensor") Section("Подключённый датчик") {
            Text(ui.sensorLine.ifBlank { "Датчик ещё не ответил" }, color = RaceColors.text)
            Text("Запрос ?z читает то, что сейчас в датчике. Кнопки ниже пишут в подключённый датчик.", color = RaceColors.secondary, fontSize = 12.sp)
            SmallAction("Запросить настройки", RaceColors.accent) { vm.sendCommand(Cmd.query) }
        }
        if (topic == "sensor") Section("Система") {
            IntField("Группа", ui.settings.group) { vm.updateSettings(ui.settings.copy(group = it)) }
            SmallAction("Группа ${Cmd.group(ui.settings.group)}", RaceColors.cardHi) { vm.sendCommand(Cmd.group(ui.settings.group)) }
            IntField("Номер датчика", ui.settings.sensorNum) { vm.updateSettings(ui.settings.copy(sensorNum = it)) }
            IntField("Всего датчиков", ui.settings.sensorTotal) { vm.updateSettings(ui.settings.copy(sensorTotal = it)) }
            SmallAction("Номер ${Cmd.sensorId(ui.settings.sensorNum, ui.settings.sensorTotal)}", RaceColors.cardHi) {
                vm.sendCommand(Cmd.sensorId(ui.settings.sensorNum, ui.settings.sensorTotal))
            }
        }
        if (topic == "sensor") Section("Табло") {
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
        }
        if (topic == "sensor") Section("Режим работы") {
            if (ui.variant == RaceVariant.SHORT_TRACK || ui.sensorMode == 2) {
                Text("Для шорт-трека датчик должен быть один: отправьте #i1-1 и задайте время показа результата (#p).", color = RaceColors.wait, fontSize = 12.sp)
                SmallAction("Сделать датчик единственным (#i1-1)", RaceColors.cardHi) { vm.sendCommand(Cmd.sensorId(1, 1)) }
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
        }
        if (topic == "sensor") Section("Внешний сенсор") {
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
        }
        if (topic == "sensor") Section("Лидар") {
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
        }
        if (topic == "service") Section("Подключённый датчик") {
            Text(ui.sensorLine.ifBlank { "Датчик ещё не ответил" }, color = RaceColors.text)
        }
        if (topic == "service") Section("Дата и время") {
            Text("Дата и время телефона уходят на стартовый датчик: #c, пауза, #d, на границе секунды #t. Если датчиков два — следом сверка #T и сброс.", color = RaceColors.secondary, fontSize = 12.sp)
            SmallAction("Установить дату и время телефона", RaceColors.accent) { vm.sendClock() }
        }
        if (topic == "service") Section("Точность времени") {
            var ppm by remember { mutableStateOf(vm.pref("clock.ppm")) }
            Field("Поправка часов, ppm", ppm, decimal = true) { ppm = it }
            SmallAction("Запомнить поправку", RaceColors.cardHi) { vm.setClockPpm(ppm) }
        }
        if (topic == "service") Section("Диагностика") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Напряжение аккумулятора (#e)", RaceColors.cardHi) { vm.sendCommand(Cmd.battery) }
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
            Text("Отчёт уходит разработчику. Фамилии, номера, результаты и адреса запросов в него не попадают. Без интернета он лежит на телефоне.", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (topic == "connect") Section("Мост") {
            Text("Команды @scan, @connect, @status, @ver, @wifi, @diag, @bat вводятся в терминале и на датчик не пересылаются.", color = RaceColors.secondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Искать", RaceColors.accent) { vm.scanSensors() }
                SmallAction("Загрузить пропущенные результаты", RaceColors.cardHi) { vm.loadJournal(false) }
            }
            SmallAction("Загрузить всю историю с моста", RaceColors.cardHi, Modifier.fillMaxWidth()) { vm.loadJournal(true) }
            Text("Не светится — Bluetooth выключен. Часто мигает — включен, нет подключения. Светится красным — заряжается.", color = RaceColors.secondary, fontSize = 12.sp)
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
        if (topic == "connect") Section("Журнал связи") {
            if (ui.log.isEmpty()) Text(ScreenCopy.LINK_LOG_EMPTY, color = RaceColors.secondary, fontSize = 13.sp)
            ui.log.take(40).forEach { line ->
                Text(line, color = RaceColors.secondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun StatusRow(
    ui: UiState,
    onDetails: () -> Unit,
    onWizard: () -> Unit = {},
    onTrial: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    onBecomeOperator: () -> Unit = {},
    onCheck: (ReadinessCheck) -> Unit = {},
    onJournal: () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    val bad = ui.readiness.count { it.state == CheckState.BAD }
    val warn = ui.readiness.count { it.state == CheckState.WARN }
    val tone = when {
        bad > 0 -> RaceColors.worst
        ui.demo || warn > 0 -> RaceColors.wait
        else -> RaceColors.best
    }
    val word = when {
        ui.demo -> "Демо"
        bad > 0 -> "Не готово: $bad"
        warn > 0 -> "Проверить: $warn"
        else -> "Готово"
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (ui.batteryLow && !ui.battery.isNullOrBlank()) {
            Text(
                "Мост: ${ui.battery} — пора заряжать",
                color = RaceColors.worst,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().background(RaceColors.worst.copy(alpha = 0.14f), RaceShape.chip).padding(12.dp),
            )
        }
        if (ui.sensorBatteryLine.isNotBlank()) {
            Text(
                ui.sensorBatteryLine,
                color = RaceColors.worst,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().background(RaceColors.worst.copy(alpha = 0.14f), RaceShape.chip).padding(12.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.control).clickable { expanded = !expanded }.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StatusDot("Связь", "wifi", when {
                ui.demo -> RaceColors.wait
                ui.authFailed || !ui.linkReady -> RaceColors.worst
                else -> RaceColors.best
            })
            StatusDot(
                ui.chargeCaption,
                "battery",
                run {
                    val pct = ui.battery?.substringBefore("%")?.filter { it.isDigit() }?.toIntOrNull()
                    when {
                        ui.battery == null || ui.demo || !ui.linkReady -> RaceColors.secondary
                        ui.batteryLow -> RaceColors.worst
                        pct != null && pct < 35 -> RaceColors.wait
                        else -> RaceColors.best
                    }
                },
            )
            StatusDot(ui.sensorCaption, "antenna", run {
                val volts = ui.sensorVolts
                when {
                    ui.demo -> RaceColors.wait
                    !ui.linkReady -> RaceColors.secondary
                    volts != null && volts < 3.45 -> RaceColors.worst
                    volts != null && volts < 3.6 -> RaceColors.wait
                    ui.canSend -> RaceColors.best
                    else -> RaceColors.worst
                }
            })
            StatusDot(ui.radioCaption, "dot.radiowaves.left.and.right", when {
                ui.demo || !ui.linkReady -> RaceColors.secondary
                ui.radioCaption == "сбой" || ui.radioCaption == "нет" -> RaceColors.worst
                ui.radioCaption == "слабо" || ui.radioCaption == "…" -> RaceColors.wait
                ui.radio.isNullOrBlank() -> RaceColors.secondary
                else -> RaceColors.best
            })
            if (ui.pultLine != null || ui.pultSeen) {
                StatusDot("Пульт", "keyboard", if (ui.pultOnline) RaceColors.best else RaceColors.secondary)
            }
            Text(
                word,
                color = if (ui.demo) RaceColors.wait else tone,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
            Text(if (expanded) "▴" else "▾", color = RaceColors.secondary, fontSize = 12.sp)
        }
        if (expanded) {
            Column(
                Modifier.fillMaxWidth().background(tone.copy(alpha = 0.14f), RaceShape.control).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    when {
                        bad > 0 -> "НЕЛЬЗЯ СТАРТОВАТЬ"
                        warn > 0 -> "ПРОВЕРЬТЕ"
                        else -> "МОЖНО СТАРТОВАТЬ"
                    },
                    color = tone,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
                if (!ui.demo && !ui.canSend) {
                    Text(
                        when {
                            ui.observer -> "Пока нельзя: стартует другой телефон"
                            ui.linkReady -> "Пока нельзя: мост не видит датчик"
                            else -> "Пока нельзя: нет связи с мостом"
                        },
                        color = RaceColors.wait,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 2,
                    )
                    Text(ui.linkTitle, color = RaceColors.text, fontSize = 13.sp, maxLines = 2)
                    if (ui.sensorLine.isNotEmpty()) Text(ui.sensorLine, color = RaceColors.secondary, fontSize = 13.sp, maxLines = 2)
                }
                ui.banner?.let { text ->
                    Text(text, color = RaceColors.wait, fontSize = 13.sp)
                    TextButton(onClick = onDismissBanner) { Text("Скрыть", color = RaceColors.secondary) }
                }
                ui.readiness.forEach { check ->
                    val color = when (check.state) {
                        CheckState.OK -> RaceColors.best
                        CheckState.WARN -> RaceColors.wait
                        CheckState.BAD -> RaceColors.worst
                        CheckState.UNKNOWN -> RaceColors.secondary
                    }
                    Text(check.title, color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(check.detail, color = RaceColors.secondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (check.action != null) {
                        TextButton(onClick = { onCheck(check) }) {
                            Text(check.action, color = RaceColors.accent, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!ui.canSend && !ui.demo) {
                        TextButton(onClick = onWizard) { Text("По шагам", color = RaceColors.accent, fontWeight = FontWeight.SemiBold) }
                    }
                    if (ui.observer) {
                        TextButton(onClick = onBecomeOperator) { Text("Стать оператором", color = RaceColors.accent, fontWeight = FontWeight.SemiBold) }
                    }
                    TextButton(onClick = onTrial) { Text("Пробный заезд", color = RaceColors.accent, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                    TextButton(onClick = onDetails) { Text("Все подробности", color = RaceColors.accent, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                }
            }
        }
        if (ui.journalSyncing || ui.journalPending > 0) {
            Row(
                Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.chip).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (ui.journalSyncing) "Журнал моста загружается" else "В журнале моста не загружено: ${ui.journalPending}",
                    color = RaceColors.text,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onJournal, enabled = !ui.journalSyncing) {
                    Text("Догрузить", color = RaceColors.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StatusDot(caption: String, symbol: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(44.dp)) {
        SymbolMark(symbol, color, 17.dp)
        Text(caption, color = if (color == RaceColors.worst) RaceColors.worst else RaceColors.secondary, fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BibLine(bib: Int, fromList: Boolean, name: String?, details: String?, gloves: Boolean, onName: () -> Unit) {
    val ink = if (fromList) RaceColors.text.copy(alpha = 0.75f) else RaceColors.text
    Row(
        Modifier.fillMaxWidth().background(RaceColors.background, RoundedCornerShape(16.dp)).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("№", color = RaceColors.secondary, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = RaceType.face, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(8.dp))
        DigitText(if (bib == 0) "—" else Cmd.pad(bib, 3), if (gloves) 104.sp else 86.sp, ink)
    }
    if (!name.isNullOrBlank()) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onName), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp, textAlign = TextAlign.Center)
            if (!details.isNullOrBlank()) {
                Text(details, color = RaceColors.secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun QueueRow(ui: UiState, vm: ConsoleViewModel) {
    val chipW = if (ui.gloves) 88.dp else 72.dp
    val chipH = if (ui.gloves) 78.dp else 64.dp
    val chipShape = RoundedCornerShape(14.dp)
    var menuBib by remember { mutableStateOf<Int?>(null) }
    val listState = rememberLazyListState()
    var settled by remember { mutableIntStateOf(ui.shownBib) }
    menuBib?.let { bib ->
        RaceAlert(
            onDismissRequest = { menuBib = null },
            containerColor = RaceColors.card,
            title = { Text("№ ${Cmd.pad(bib, 3)}", color = RaceColors.text) },
            text = {
                Column {
                    TextButton(onClick = { vm.moveQueue(bib, "first"); menuBib = null }) { Text("В начало очереди", color = RaceColors.accent) }
                    TextButton(onClick = { vm.moveQueue(bib, "left"); menuBib = null }) { Text("На место левее", color = RaceColors.accent) }
                    TextButton(onClick = { vm.moveQueue(bib, "right"); menuBib = null }) { Text("На место правее", color = RaceColors.accent) }
                    TextButton(onClick = { vm.moveQueue(bib, "last"); menuBib = null }) { Text("В конец очереди", color = RaceColors.accent) }
                }
            },
            confirmButton = { TextButton(onClick = { menuBib = null }) { Text("Закрыть", color = RaceColors.secondary) } },
        )
    }
    Column(
        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("ДАЛЬШЕ ПО СПИСКУ", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("удержите — переставить", color = RaceColors.secondary, fontSize = 11.sp)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val side = ((maxWidth - chipW) / 2).coerceAtLeast(0.dp)
            LazyRow(
                state = listState,
                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(listState),
                contentPadding = PaddingValues(horizontal = side),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                items(ui.queue, key = { it.bib }) { athlete ->
                    val running = ui.course.any { it.bib == athlete.bib }
                    val next = ui.queueNext == athlete.bib
                    val chosen = ui.shownBib == athlete.bib
                    Column(
                        Modifier
                            .size(chipW, chipH)
                            .background(if (chosen) RaceColors.accent else RaceColors.cardHi, chipShape)
                            .border(if (next) 2.5.dp else 0.dp, if (next) RaceColors.accent else Color.Transparent, chipShape)
                            .pointerInput(athlete.bib, running) {
                                detectTapGestures(
                                    onTap = { if (!running) vm.pickBib(athlete.bib) },
                                    onLongPress = { menuBib = athlete.bib },
                                )
                            }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        DigitText(Cmd.pad(athlete.bib, 3), if (ui.gloves) 28.sp else 22.sp, if (chosen) Color.White else RaceColors.text)
                        Text(
                            if (running) "на трассе" else athlete.lastName,
                            fontSize = 11.sp,
                            maxLines = 1,
                            color = if (chosen) Color.White else RaceColors.secondary,
                        )
                    }
                }
            }
            Text("▼", color = RaceColors.accent, fontSize = 9.sp, modifier = Modifier.align(Alignment.TopCenter))
        }
    }
    LaunchedEffect(ui.shownBib, ui.queue.map { it.bib }) {
        val index = ui.queue.indexOfFirst { it.bib == ui.shownBib }
        if (index >= 0 && !listState.isScrollInProgress) listState.animateScrollToItem(index)
    }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) return@LaunchedEffect
        val info = listState.layoutInfo
        if (info.visibleItemsInfo.isEmpty()) return@LaunchedEffect
        val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
        val item = info.visibleItemsInfo.minBy { kotlin.math.abs((it.offset + it.size / 2) - center) }
        val bib = ui.queue.getOrNull(item.index)?.bib ?: return@LaunchedEffect
        if (bib == ui.shownBib || ui.course.any { it.bib == bib }) {
            settled = bib
            return@LaunchedEffect
        }
        delay(350)
        if (!listState.isScrollInProgress && settled != bib) {
            settled = bib
            vm.pickBib(bib)
        }
    }
}

@Composable
private fun BlockerCard(ui: UiState, vm: ConsoleViewModel) {
    Column(
        Modifier.fillMaxWidth().background(RaceColors.worst.copy(alpha = 0.12f), RaceShape.chip).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Нельзя стартовать — время потеряется", color = RaceColors.worst, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        ui.blockers.forEach { check ->
            Text(check.title, color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(check.detail, color = RaceColors.secondary, fontSize = 12.sp)
            if (check.action != null) {
                TextButton(onClick = { vm.readinessAction(check) }) { Text(check.action, color = RaceColors.accent) }
            }
        }
        HoldToConfirm("Стартовать всё равно", mark = "exclamationmark.triangle.fill") { vm.overrideBlockers() }
    }
}

@Composable
private fun PultBlockCard(vm: ConsoleViewModel) {
    Column(
        Modifier.fillMaxWidth().background(RaceColors.wait.copy(alpha = 0.12f), RaceShape.chip).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Стартом управляет пульт", color = RaceColors.wait, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(
            "Номер и «старт готов» с телефона сбили бы взвод пульта. Стартуйте с пульта или дождитесь, пока у него опустеют очередь и трасса.",
            color = RaceColors.secondary,
            fontSize = 12.sp,
        )
        HoldToConfirm("Стартовать всё равно", mark = "exclamationmark.triangle.fill", color = RaceColors.wait) { vm.overridePult() }
    }
}

@Composable
private fun RolePicker(ui: UiState, vm: ConsoleViewModel) {
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.chip).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Этот телефон", color = RaceColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) { SettingHint("Роль телефона") }
        }
        Segmented(PhoneRole.entries.map { it.title }, ui.role.title) { title ->
            PhoneRole.entries.firstOrNull { it.title == title }?.let(vm::setRole)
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
    var trial by remember { mutableStateOf(false) }
    if (trial) {
        InfoPage("Пробный заезд", onBack = { trial = false }) { TrialStep(ui, vm, showArm = true) }
        return
    }
    RaceSheet(onDismiss = { vm.openReadiness(false) }, title = "Готовность") {
        TextButton(onClick = vm::refreshReadiness) { Text("Проверить всё", color = RaceColors.accent) }
        GroupedSection {
            TextButton(onClick = { trial = true }) { Text("Пробный заезд", color = RaceColors.accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            ui.readiness.forEach { check -> CheckRow(check, vm) }
        }
        Text(
            "Зелёное — работает, жёлтое — проверьте, красное — не будет результатов. Серое — данных нет.",
            color = RaceColors.secondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp),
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
    val mark = when (check.state) {
        CheckState.OK -> "checkmark.circle.fill"
        CheckState.WARN -> "exclamationmark.triangle.fill"
        CheckState.BAD -> "xmark.octagon.fill"
        CheckState.UNKNOWN -> "questionmark.circle"
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SymbolMark(mark, color, 22.dp)
        Column(Modifier.weight(1f)) {
        Text(check.title, color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text(check.detail, color = RaceColors.secondary, fontSize = 13.sp)
        if (check.action != null) {
            TextButton(onClick = { vm.readinessAction(check) }) { Text(check.action, color = RaceColors.accent) }
        }
        }
    }
}

@Composable
private fun Keypad(gloves: Boolean, onKey: (String) -> Unit) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("C", "0", "⌫"),
    )
    val gap = if (gloves) 12.dp else 10.dp
    val keyHeight = if (gloves) 80.dp else 60.dp
    val keySize = if (gloves) 40.sp else 30.sp
    Column(verticalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.fillMaxWidth()) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { key ->
                    Button(
                        onClick = { onKey(key) },
                        modifier = Modifier.weight(1f).height(keyHeight),
                        shape = RaceShape.control,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RaceColors.cardHi,
                            contentColor = if (key == "C") RaceColors.worst else RaceColors.text,
                        ),
                    ) {
                        if (key == "⌫") {
                            SymbolMark("delete.left", RaceColors.text, 24.dp)
                        } else {
                            Text(
                                key,
                                color = if (key == "C") RaceColors.worst else RaceColors.text,
                                fontSize = keySize,
                                fontWeight = FontWeight.Bold,
                                fontFamily = RaceType.face,
                            )
                        }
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
    Text("Звенья", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    if (ui.readiness.isEmpty()) {
        Text("Звенья готовности — на экране «Готовность»: зелёное работает, жёлтое проверьте, красное не даст результата.", color = RaceColors.secondary, fontSize = 13.sp)
    }
    ui.readiness.forEach { check ->
        val color = when (check.state) {
            ru.fotofinish.splittime.protocol.CheckState.OK -> RaceColors.best
            ru.fotofinish.splittime.protocol.CheckState.WARN -> RaceColors.wait
            ru.fotofinish.splittime.protocol.CheckState.BAD -> RaceColors.worst
            else -> RaceColors.secondary
        }
        Text("${check.title}: ${check.detail}", color = color, fontSize = 13.sp)
    }
    if (ui.trialBlock.isNotEmpty()) {
        Text(ui.trialBlock, color = RaceColors.wait, fontWeight = FontWeight.SemiBold)
    }
    if (ui.trialText.isNotEmpty()) Text(ui.trialText, color = RaceColors.text, fontSize = 16.sp)
    val started = ui.trialRunningAt
    if (started != null) {
        val seconds = (now - started).coerceAtLeast(0) / 1000.0
        DigitText(String.format(java.util.Locale.US, "%.1f с", seconds), 44.sp, RaceColors.text)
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
private fun OnCourseBar(ui: UiState, onOpen: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ui.course.size) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SymbolMark("figure.skiing.downhill", RaceColors.accent, 17.dp)
        Text("На трассе", color = RaceColors.secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ui.course.forEach { starter ->
                val waiting = starter.crossedAt == null
                Text(
                    Cmd.pad(starter.bib, 3),
                    color = RaceColors.text,
                    fontWeight = FontWeight.Black,
                    fontSize = 15.sp,
                    fontFamily = RaceType.face,
                )
                Text(
                    barStatus(starter.crossedAt, now),
                    color = RaceColors.accent,
                    fontSize = 15.sp,
                    fontFamily = RaceType.face,
                    fontWeight = if (waiting) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

private fun barStatus(crossedAt: Long?, now: Long): String {
    val crossed = crossedAt ?: return "ждёт"
    val seconds = ((now - crossed) / 1000).toInt().coerceAtLeast(0)
    return if (seconds >= 60) "%d:%02d".format(seconds / 60, seconds % 60) else "$seconds с"
}

@Composable
private fun UndoBar(ui: UiState, vm: ConsoleViewModel) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ui.undoUntil) {
        while (ui.undoText != null) {
            now = System.currentTimeMillis()
            delay(100)
        }
    }
    val left = (ui.undoUntil - now).coerceAtLeast(0)
    val fraction = if (ui.undoUntil == 0L) 0f else (left / 5000f).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).background(Color(0xFF2A2A2E), RaceShape.card)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (ui.gloves) 64.dp else 52.dp).clickable { vm.undo() }.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(ui.undoText.orEmpty(), color = Color.White, fontSize = 17.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Text(
                "Отменить",
                color = Color.Black,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.heightIn(min = if (ui.gloves) 64.dp else 52.dp).background(Color.White, RaceShape.chip).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
        Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(RaceColors.accent))
    }
}

@Composable
private fun StartWarnings(ui: UiState, vm: ConsoleViewModel) {
    val bridgeNote = ui.banner
    if (bridgeNote != null && bridgeNote.startsWith("Мост предупреждает")) {
        WarningCard(bridgeNote, "Прочитайте и закройте. Через 10 минут карточка скроется сама.", RaceColors.wait) {
            SmallAction("Понятно", RaceColors.wait) { vm.dismissBanner() }
        }
    }
    if (ru.fotofinish.splittime.protocol.PultRefusal.visible(ui.pultRefusedAt, System.currentTimeMillis())) {
        WarningCard(
            "Датчик не принял старт с пульта",
            "Задержите спортсмена: калитка не взведена, время не пойдёт. Пульт 2.2 сам даст новый отсчёт, когда датчик освободится; на старом пульте повторите «Старт готов» («D» → «3») или нажмите «Сброс» и стартуйте заново.",
            RaceColors.worst,
        ) {
            SmallAction("Понятно", RaceColors.worst) { vm.dismissPultRefusal() }
        }
    }
    ui.startRefused?.let { bib ->
        WarningCard("Датчик не принял старт", "№ ${Cmd.pad(bib, 3)} остаётся на трассе без времени. Уберите его или сбросьте датчик.", RaceColors.worst) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Убрать с трассы", RaceColors.worst, Modifier.weight(1f)) { vm.pullOffCourse(bib) }
                SmallAction("Сброс датчика", RaceColors.cardHi, Modifier.weight(1f)) { vm.resetSensor() }
                SmallAction("Понятно", RaceColors.cardHi, Modifier.weight(1f)) { vm.dismissBanner() }
            }
        }
    }
    if (ui.gateArmed || ui.strayBibs.isNotEmpty()) {
        val title = if (ui.strayBibs.isNotEmpty()) "Калитка сработала без спортсмена" else "Калитка взведена без спортсмена"
        val body = if (ui.strayBibs.isNotEmpty()) {
            "На трассе лишний: ${ui.strayBibs.joinToString { "№ ${Cmd.pad(it, 3)}" }}"
        } else "Не пропускайте никого через старт до следующего «СТАРТ»."
        WarningCard(title, body, RaceColors.wait) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Сброс датчика", RaceColors.wait, Modifier.weight(1f)) { vm.resetSensor(); vm.dismissGate() }
                SmallAction("Скрыть", RaceColors.cardHi, Modifier.weight(1f)) { vm.dismissGate() }
            }
        }
    }
    if (ui.protocolSaveFailed) {
        WarningCard("Протокол не сохраняется", "Результаты есть только в приложении, пока телефон не запишет файл. Освободите место.", RaceColors.worst) {}
    }
    if (ui.sensorIdMissing) {
        WarningCard("Номер датчика не подтверждён", "После короткой трассы датчик мог остаться «№ 1 из 1». Верните номер, когда на трассе никого нет.", RaceColors.worst) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("Вернуть номер датчика", RaceColors.worst, Modifier.weight(1f)) { vm.restoreSensorNumber() }
                SmallAction("Номер в порядке — скрыть", RaceColors.cardHi, Modifier.weight(1f)) { vm.hideSensorId() }
            }
        }
    }
}

@Composable
private fun WarningCard(title: String, body: String, tone: Color, actions: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(tone.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, color = tone, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(body, color = RaceColors.text, fontSize = 13.sp)
        actions()
    }
}

@Composable
private fun CourseCard(ui: UiState, now: Long, vm: ConsoleViewModel) {
    Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("На трассе · ${ui.course.size}")
        Text(finishRule(ui.variant), color = RaceColors.secondary, fontSize = 12.sp)
        val turn = ui.variant == RaceVariant.TURN && !ui.demo
        ui.course.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    DigitText("№ ${Cmd.pad(s.bib, 3)}", 20.sp, if (s.bib == ui.nextFinisher) RaceColors.accent else RaceColors.text)
                    val name = (ui.queue + ui.athletes).firstOrNull { it.bib == s.bib }
                    if (!name?.name.isNullOrBlank()) Text(name!!.name, color = RaceColors.text, fontSize = 12.sp)
                    if (name != null) Text(name.group, color = RaceColors.secondary, fontSize = 12.sp)
                    val label = courseLabel(s, ui.course, now)
                    val waiting = s.crossedAt == null
                    val late = label == "не ушёл со старта?"
                    if (!waiting) DigitText(label, 20.sp, RaceColors.secondary)
                    else Text(label, color = if (late) RaceColors.worst else RaceColors.accent, fontSize = 13.sp)
                }
                val show = ui.role != PhoneRole.WATCH && (!turn || s.crossedAt == null || s.bib == ui.nextFinisher)
                if (show) {
                    SmallAction("ФИНИШ", RaceColors.best, Modifier.width(88.dp), labelSize = 12.sp, minHeight = 36.dp) { vm.manualFinish(s.bib) }
                    SmallAction("DNF", RaceColors.worst, Modifier.width(72.dp), labelSize = 12.sp, minHeight = 36.dp) { vm.askDnf(s.bib) }
                }
            }
        }
    }
}

@Composable
private fun LastResult(row: ProtocolEntry?, name: String? = null, pool: List<ProtocolEntry> = listOfNotNull(row), onBoard: () -> Unit = {}) {
    val counted = pool.mapNotNull { it.seconds }
    val best = counted.minOrNull()
    val worst = counted.maxOrNull()
    val isBest = row?.seconds != null && row.seconds == best && best != worst
    val gap = if (row?.seconds != null && best != null && row.countsOnBoard()) row.seconds - best else null
    val tone = when {
        row == null -> RaceColors.secondary
        row.display == "DSQ" || row.display == "DNF" -> RaceColors.worst
        isBest -> RaceColors.best
        else -> RaceColors.text
    }
    Column(
        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionLabel("Последний результат", RaceColors.accent) }
            if (isBest) {
                SectionLabel("Лучший", RaceColors.best)
                Spacer(Modifier.width(8.dp))
            }
            // «Табло» — .bordered, .controlSize(.small)
            Row(
                Modifier.clip(CircleShape).background(RaceColors.accent.copy(alpha = 0.18f)).clickable(onClick = onBoard)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                SymbolMark("rectangle.inset.filled", RaceColors.accent, 13.dp)
                Text("Табло", color = RaceColors.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        DigitText(row?.display ?: "--.---", 64.sp, tone, Modifier.fillMaxWidth(), TextAlign.Center)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row?.let { ru.fotofinish.splittime.protocol.BoardFace.label(it, name, missingBib = "без номера") } ?: "Ждём результат",
                color = RaceColors.text,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (gap != null && gap > 0.0005) {
                Text(TimeFormat.formatGap(gap) + " к лучшему", color = RaceColors.worst, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = RaceType.face)
            }
        }
        if (row != null && row.note.isNotEmpty()) Text(row.note, color = if (row.note.contains("Проверить")) RaceColors.wait else RaceColors.secondary, fontSize = 12.sp)
    }
}

private fun finishPool(ui: UiState): List<ProtocolEntry> {
    var rows = ui.results.filter { it.bib != Cmd.TRIAL_BIB && !it.demo && it.mode == ui.variant.title && it.mode !in ru.fotofinish.splittime.protocol.ShownProtocol.SERVICE }
    val start = ui.trainingStarted
    if (ui.trainingOpen && start != null) {
        rows = ru.fotofinish.splittime.protocol.ShownProtocol.lastDay(rows.filter { it.at >= start })
    }
    return rows
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(title)
        Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
internal fun RoundAction(title: String, code: String, symbol: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(62.dp).background(colorGradient(color), CircleShape),
            contentAlignment = Alignment.Center,
        ) { SymbolMark(symbol, Color.White, 22.dp) }
        Text(title, color = RaceColors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2)
        Text(code, color = RaceColors.secondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
internal fun HoldText(title: String, color: Color, onHold: () -> Unit) {
    Text(
        title,
        color = color,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.pointerInput(onHold) {
            detectTapGestures(onLongPress = { onHold() })
        }.padding(vertical = 8.dp),
    )
}

@Composable
private fun RemoteSessionPage(
    ui: UiState,
    title: String,
    link: String,
    onLink: (String) -> Unit,
    onBack: () -> Unit,
    fetch: (String, (String) -> Unit) -> Unit,
) {
    var text by remember(link) { mutableStateOf(if (link.isBlank()) "Жду ведущий телефон…" else "Сессия ещё не открылась") }
    LaunchedEffect(ui.sharedSession) {
        val shared = ui.sharedSession
        if (link.isBlank() && !shared.isNullOrBlank()) onLink(shared)
    }
    val source = link.ifBlank { ui.sharedSession.orEmpty() }
    LaunchedEffect(source) {
        if (source.isBlank()) {
            text = "Жду ведущий телефон…"
            return@LaunchedEffect
        }
        while (true) {
            fetch(source) { text = it }
            delay(3_000)
        }
    }
    InfoPage(title, onBack) {
        Text(text, color = RaceColors.text, fontSize = 16.sp)
    }
}

@Composable
private fun JoinTrainingSheet(
    shared: String?,
    onDismiss: () -> Unit,
    onRole: (PhoneRole) -> Unit,
    onWatch: (PhoneRole, String) -> Unit,
    onBoard: (String) -> Unit,
    onNew: () -> Unit,
) {
    var waiting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<PhoneRole?>(null) }
    val link = shared?.takeIf { it.isNotBlank() }
    LaunchedEffect(link, waiting, picked) {
        val role = picked
        if (waiting && link != null && role != null) onWatch(role, link)
    }
    if (waiting && link == null) {
        RaceSheet(onDismiss = onDismiss, title = "Идёт тренировка") {
            Text("Жду ведущий телефон…", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(
                "Как только он сообщит адрес тренировки, здесь откроется, кто на трассе и результаты. Ведущий телефон должен быть в сети моста «SplitTimeSBL», приложение на нём — открыто.",
                color = RaceColors.secondary,
                fontSize = 13.sp,
            )
        }
        return
    }
    val offer = if (link == null) {
        "Кто на трассе и результаты появятся, когда телефон оператора обновит приложение. Выберите, где вы:"
    } else {
        "Сразу откроется, что происходит: кто на трассе и результаты. Выберите, где вы:"
    }
    RaceSheet(onDismiss = onDismiss, title = "Идёт тренировка") {
        Text("На мосту уже идёт тренировка — ею управляет другой телефон.", color = RaceColors.secondary, fontSize = 15.sp)
        Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Смотреть текущую тренировку", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(offer, color = RaceColors.secondary, fontSize = 13.sp)
            PhoneRole.entries.forEach { role ->
                Column(
                    Modifier.fillMaxWidth().background(RaceColors.cardHi, RaceShape.control).clickable {
                        onRole(role)
                        picked = role
                        if (link != null) onWatch(role, link) else waiting = true
                    }.padding(12.dp),
                ) {
                    Text(if (role == PhoneRole.WATCH) "Наблюдатель" else role.title, color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(role.hint, color = RaceColors.secondary, fontSize = 13.sp)
                }
            }
        }
        if (link != null) {
            Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).clickable { onBoard(link) }.padding(14.dp)) {
                Text("Табло", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Крупно на весь экран: последний финиш, место и время, ниже — лучшие результаты.",
                    color = RaceColors.secondary,
                    fontSize = 13.sp,
                )
            }
        }
        Column(Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).clickable(onClick = onNew).padding(14.dp)) {
            Text("Новая тренировка", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Запросить роль оператора: нынешний оператор должен подтвердить на своём телефоне (до 30 секунд).",
                color = RaceColors.secondary,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
internal fun SmallAction(
    title: String,
    color: Color,
    modifier: Modifier = Modifier,
    mark: String? = null,
    minHeight: androidx.compose.ui.unit.Dp = 34.dp,
    labelSize: androidx.compose.ui.unit.TextUnit = 17.sp,
    onClick: () -> Unit,
) {
    // Кнопки iOS 26: капсула. Акцент — .borderedProminent (белый текст на оранжевом);
    // серая — .bordered с оттенком акцента; красная и жёлтая — .bordered своего цвета.
    val bordered = color == RaceColors.cardHi || color == RaceColors.worst || color == RaceColors.wait
    val tint = when (color) {
        RaceColors.cardHi -> RaceColors.accent
        else -> color
    }
    val fill = if (bordered) tint.copy(alpha = 0.18f) else color
    val ink = if (bordered) tint else if (color.luminance() > 0.6f) Color.Black else Color.White
    Row(
        modifier
            .heightIn(min = minHeight)
            .clip(CircleShape)
            .background(fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mark != null) {
            SymbolMark(mark, ink, 17.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(title, color = ink, fontWeight = FontWeight.SemiBold, fontSize = labelSize, textAlign = TextAlign.Center)
    }
}

@Composable
private fun GoalRow(ui: UiState, vm: ConsoleViewModel) {
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf("") }
    TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 28.dp).fillMaxWidth()) {
        Text(
            if (ui.goalLine.isEmpty()) "Цель и ориентир" else ui.goalLine,
            color = RaceColors.accent,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = RaceType.face,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (open) {
        RaceSheet(onDismiss = { open = false }, title = "Цель и ориентир") {
            Text("Цель — на эту тренировку. Пустое поле снимает цель. Ориентир сохраняется сразу.", color = RaceColors.secondary, fontSize = 15.sp)
            Field("Например 1:01.50", text, digits = true, decimal = true) { text = it }
            Text("Ориентир по сезону", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (ui.benchmarkLine.isNotEmpty()) Text(ui.benchmarkLine, color = RaceColors.text, fontSize = 15.sp)
            ui.benchmarkChoices.forEach { choice ->
                TextButton(onClick = { vm.setBenchmark(choice.bib) }, modifier = Modifier.fillMaxWidth()) {
                    Text(choice.label, color = RaceColors.accent, fontSize = 17.sp, fontFamily = RaceType.face, modifier = Modifier.fillMaxWidth())
                }
            }
            Row {
                TextButton(onClick = { open = false }) { Text("Отмена", color = RaceColors.secondary, fontSize = 17.sp) }
                TextButton(onClick = { saved = vm.setGoal(text); open = false }) { Text("Сохранить", color = RaceColors.accent, fontSize = 17.sp) }
            }
        }
    }
    if (saved.isNotEmpty()) {
        Text(
            saved,
            color = if (saved.startsWith("Цель №") && !saved.contains("снята") && !saved.startsWith("Сначала") && !saved.startsWith("Не разобрал")) RaceColors.best else RaceColors.wait,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BracketPage(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onHeat: () -> Unit = {}) {
    InfoPage(if (ui.bracketHeats.isEmpty()) "Сетка на вылет" else "Сетка", onBack) {
        var rebuild by remember { mutableStateOf<Boolean?>(null) }
        var tree by remember { mutableStateOf(true) }
        rebuild?.let { cross ->
            RaceAlert(
                onDismissRequest = { rebuild = null },
                containerColor = RaceColors.card,
                title = { Text("Удалить сетку и построить заново?", color = RaceColors.text) },
                confirmButton = {
                    TextButton(onClick = { vm.makeBracket(cross); rebuild = null }) { Text("Построить", color = RaceColors.worst) }
                },
                dismissButton = { TextButton(onClick = { rebuild = null }) { Text("Отмена", color = RaceColors.text) } },
            )
        }
        Text("Новая сетка", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text("Участников", color = RaceColors.secondary, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(4, 8, 16, 32).forEach { size ->
                SmallAction("$size", if (ui.bracketSize == size) RaceColors.accent else RaceColors.cardHi) { vm.setBracketSize(size) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Параллель на вылет", RaceColors.accent) { rebuild = false }
            SmallAction("Сноуборд-кросс", RaceColors.cardHi) { rebuild = true }
        }
        if (ui.bracketHeats.isEmpty()) {
            Text("Сетки ещё нет. Номера берутся из результатов или из списка на сегодня.", color = RaceColors.secondary)
        } else {
            Segmented(listOf("Дерево", "Список"), if (tree) "Дерево" else "Список") { tree = it == "Дерево" }
            val rounds = ui.bracketHeats.groupBy { it.substringBefore("|") }
            if (tree) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rounds.forEach { (round, heats) ->
                        Column(Modifier.width(190.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(round, color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            heats.forEach { raw ->
                                val parts = raw.split("|")
                                val title = parts.getOrNull(2).orEmpty()
                                val bibs = parts.getOrNull(3).orEmpty()
                                val decided = parts.getOrNull(4).orEmpty()
                                Column(
                                    Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).clickable(onClick = onHeat).padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(title.substringAfterLast(" · ").ifBlank { title }, color = RaceColors.secondary, fontSize = 12.sp)
                                    Text(bibs, color = RaceColors.text, fontFamily = RaceType.face)
                                    if (decided.isNotEmpty()) Text(decided, color = RaceColors.best, fontFamily = RaceType.face, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
            if (!tree) rounds.forEach { (round, heats) ->
                Text(round, color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                heats.forEach { raw ->
                    val parts = raw.split("|")
                    val title = parts.getOrNull(2).orEmpty()
                    val bibs = parts.getOrNull(3).orEmpty()
                    val decided = parts.getOrNull(4).orEmpty()
                    Column(
                        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).clickable(onClick = onHeat).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(title, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
                        Text(bibs, color = RaceColors.text, fontFamily = RaceType.face)
                        if (decided.isNotEmpty()) Text(decided, color = RaceColors.best, fontFamily = RaceType.face, fontSize = 13.sp)
                    }
                }
            }
        }
        ui.heat?.let {
            SmallAction("Заезд отдельно", RaceColors.accent, Modifier.fillMaxWidth(), onClick = onHeat)
        }
    }
}

@Composable
private fun HeatForm(heat: HeatDraft, vm: ConsoleViewModel) {
    val first = remember(heat.id) { mutableStateMapOf<Int, String>() }
    val second = remember(heat.id) { mutableStateMapOf<Int, String>() }
    Text(heat.title, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    if (heat.parallel) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("На дорожки", RaceColors.accent, Modifier.weight(1f)) { vm.putOnLanes(heat.bibs) }
            SmallAction("Время с дорожек", RaceColors.cardHi, Modifier.weight(1f)) {
                heat.bibs.forEach { bib -> vm.laneText(bib)?.let { first[bib] = it } }
            }
        }
    }
    heat.bibs.forEach { bib ->
        val label = "№ ${Cmd.pad(bib, 3)}"
        if (heat.parallel) {
            Field("$label заезд 1", first[bib].orEmpty(), decimal = true) { first[bib] = it }
            Field("$label заезд 2", second[bib].orEmpty(), decimal = true) { second[bib] = it }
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
internal fun Field(
    label: String,
    value: String,
    password: Boolean = false,
    number: Boolean = false,
    digits: Boolean = false,
    decimal: Boolean = false,
    lines: Int = 1,
    hint: String = "",
    onChange: (String) -> Unit,
) {
    IosTextField(
        value = value,
        onChange = onChange,
        placeholder = label.ifEmpty { hint },
        lines = lines,
        style = if (digits) {
            androidx.compose.ui.text.TextStyle(
                fontFamily = RaceType.face,
                fontWeight = RaceType.weight,
                fontFeatureSettings = RaceType.TABULAR,
                fontSize = 28.sp,
                color = RaceColors.text,
            )
        } else {
            androidx.compose.ui.text.TextStyle(fontFamily = RaceFonts.text, color = RaceColors.text, fontSize = 17.sp)
        },
        keyboard = KeyboardOptions(
            keyboardType = when {
                number -> KeyboardType.Number
                decimal -> KeyboardType.Decimal
                password -> KeyboardType.Password
                else -> KeyboardType.Text
            },
        ),
        visual = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}

@Composable
private fun IntField(label: String, value: Int, onChange: (Int) -> Unit) {
    // Как строка Form на iPhone: подпись слева, число справа.
    Row(
        Modifier.fillMaxWidth().background(groupedCard, RoundedCornerShape(IosList.cornerRadius)).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = RaceColors.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
        androidx.compose.foundation.text.BasicTextField(
            value = value.toString(),
            onValueChange = { raw -> raw.filter { it.isDigit() }.take(4).toIntOrNull()?.let(onChange) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = RaceFonts.text,
                color = RaceColors.secondary,
                fontSize = 17.sp,
                textAlign = TextAlign.End,
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(RaceColors.accent),
            modifier = Modifier.width(96.dp),
        )
    }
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
        RaceAlert(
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
    InfoPage(DataBackup.TITLE, onBack, sheet = true) {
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
    onGuides: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GuidesBar(onGuides)
        StatusRow(
            ui,
            onDetails = { vm.openReadiness(true) },
            onWizard = onWizard,
            onDismissBanner = vm::dismissBanner,
            onBecomeOperator = vm::becomeOperator,
            onCheck = vm::readinessAction,
            onJournal = { vm.loadJournal(true) },
        )
        if (!ui.demo) StartVerdictCard(ui, vm, onWizard)
        if (ui.autoEndedAt > 0L) {
            val later = vm.laterAfterAutoEnd()
            Column(Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Тренировка закончена автоматически", color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("2 часа не было ни стартов, ни финишей. Конец тренировки — последний заезд перед перерывом.", color = RaceColors.secondary, fontSize = 13.sp)
                SmallAction("Итог тренировки", RaceColors.accent, Modifier.fillMaxWidth()) { vm.openAutoSummary() }
                if (ui.role != PhoneRole.WATCH && later.start != null) {
                    val riders = if (later.riders > 0) {
                        if (later.resultIds.isEmpty()) "На трассе ${later.riders}" else ", на трассе ${later.riders}"
                    } else ""
                    val came = if (later.resultIds.isEmpty()) "" else "Пришли заезды: ${later.resultIds.size}"
                    Text("$came$riders после окончания — начать с них новую тренировку?", color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    SmallAction("Начать новую тренировку", RaceColors.accent, Modifier.fillMaxWidth()) { vm.startAfterAutoEnd() }
                    SmallAction("Не надо", RaceColors.cardHi, Modifier.fillMaxWidth()) { vm.dismissAutoEnd() }
                    Text("«Не надо» — заезды останутся вне тренировки, их видно в «Протоколе».", color = RaceColors.secondary, fontSize = 12.sp)
                }
            }
        }
        if (ui.demo) DemoBanner { vm.setDemo(false) }
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        listOf(Color(0.18f, 0.35f, 0.74f), Color(0.33f, 0.58f, 0.92f)),
                    ),
                    RoundedCornerShape(22.dp),
                )
                .clickable(onClick = onSetup)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(58.dp).background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) { SymbolMark(ui.variant.storage, Color.White, 30.dp) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Новая гонка или тренировка", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Список участников, режим, старт", color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
            }
            Box(Modifier.size(34.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Text("+", color = Color(0.20f, 0.42f, 0.82f), fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
        }
        Text(
            if (ui.results.isEmpty()) {
                "Здесь будет номеронабиратель и табло. Нажмите плашку, отметьте участников и начните тренировку или соревнование."
            } else {
                "Тренировка закончена. Результаты — на вкладке «Протокол» и в «Ещё» → «Статистика». Чтобы стартовать снова, нажмите плашку."
            },
            color = RaceColors.secondary,
            fontSize = 15.sp,
            modifier = Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(16.dp),
        )
        if (ui.backupDue) {
            Column(Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Полная копия данных ещё не сохранялась", color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("Все результаты и списки хранятся только в этом телефоне. Сохраните файл копии.", color = RaceColors.secondary, fontSize = 13.sp)
                SmallAction("Сохранить копию", RaceColors.accent, Modifier.fillMaxWidth()) { vm.writeBackupShare() }
                SmallAction("Напомнить через неделю", RaceColors.cardHi, Modifier.fillMaxWidth()) { vm.snoozeBackup() }
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).background(RaceColors.card, RaceShape.card).clickable(onClick = onParents).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SymbolMark("qrcode", box = 22.dp)
            Text("QR-код для родителей", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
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
    if (extra == "conditions") {
        ConditionsPage(vm, onBack = { extra = null })
        return
    }
    if (extra == "video") {
        CourseVideoPage(vm, onBack = { extra = null }, onCamera = {})
        return
    }
    if (extra == "parents") {
        Column(Modifier.fillMaxSize()) {
            InlineBar("Страница для родителей", onBack = { extra = null })
            Box(Modifier.weight(1f)) { SettingsScreen(ui, vm, "parents") }
        }
        return
    }
    if (extra == "coaches" || extra == "coach-qr" || extra == "coach-watch" || extra == "two-courses") {
        when (extra) {
            "coach-qr" -> CoachQrPage(ui) { extra = "coaches" }
            "coach-watch" -> CoachWatchPage(onBack = { extra = "coaches" }, fetch = vm::fetchCoachSession, edit = vm::sendWatchedEdit)
            "two-courses" -> TwoCoursesPage(vm) { extra = "coaches" }
            else -> InfoPage("Общая сессия для тренеров", onBack = { extra = null }) {
                Text(
                    if (ui.shareUrl.isEmpty()) "Ссылка появится на телефоне «Я на старте». Адрес session.json — тот же, что у страницы, с ключом k."
                    else ui.shareUrl,
                    color = RaceColors.text,
                    fontSize = 14.sp,
                )
                var coach by remember { mutableStateOf(vm.pref("coach.name")) }
                Field("Подпись тренера", coach) { coach = it }
                SmallAction("Запомнить подпись", RaceColors.cardHi) { vm.saveCoachName(coach) }
                MenuCard("Покажите QR второму тренеру", "камера откроет сессию") { extra = "coach-qr" }
                MenuCard("Сессия другого тренера", "живая страница по коду") { extra = "coach-watch" }
                MenuCard("Две трассы", "оба кода сразу") { extra = "two-courses" }
            }
        }
        return
    }
    if (confirmDelete) {
        RaceAlert(
            onDismissRequest = { confirmDelete = false },
            containerColor = RaceColors.card,
            title = { Text("Удалить все прошлые результаты?", color = RaceColors.text) },
            text = { Text(ScreenCopy.deletePast(ui.results.size), color = RaceColors.secondary) },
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
        RaceSheet(onDismiss = onCancel, title = "Новая гонка или тренировка") {
            Segmented(listOf("Тренировка", "Соревнование"), "Соревнование") { pick -> if (pick == "Тренировка") kind = 0 }
            SettingsScreen(ui, vm, "today", onNavigate = { extra = it })
        }
        return
    }
    RaceSheet(onDismiss = onCancel, title = "Новая гонка или тренировка") {
        Segmented(listOf("Тренировка", "Соревнование"), "Тренировка") { pick -> if (pick == "Соревнование") kind = 1 }
        RolePicker(ui, vm)
        SmallAction(if (ui.gloves) "Режим «В перчатках»: включён" else "Режим «В перчатках»", if (ui.gloves) RaceColors.accent else RaceColors.cardHi, Modifier.fillMaxWidth()) {
            vm.setGloves(!ui.gloves)
        }
        Text("Крупные кнопки; на экране только номер, СТАРТ, «На трассе» и последнее время. Остальное — под кнопкой «Ещё».", color = RaceColors.secondary, fontSize = 12.sp)
        MenuCard("Режим", ui.variant.title, ui.variant.storage, onClick = onModes)
        MenuCard("Список на тренировку", "${ui.todayBibs.size} из ${ui.athletes.size}", "checklist", onClick = onRoster)
        Text(
            when {
                ui.role == PhoneRole.WATCH ->
                    "Вы только смотрите: табло начнётся заново, на датчик ничего не отправится. Закончить тренировку и менять записи в этой роли нельзя."
                ui.pultBlocked ->
                    "Табло и номера стартующих начнутся заново; датчик не сбрасывается — стартами управляет пульт. Прошлые результаты останутся в «Статистике»."
                else ->
                    "Табло и номера стартующих начнутся заново. На датчик уйдёт сброс. Прошлые результаты останутся в «Статистике»."
            },
            color = RaceColors.secondary,
            fontSize = 13.sp,
        )
        Button(
            onClick = {
                vm.beginTraining()
                onStarted()
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = RaceColors.accent, contentColor = Color.Black),
        ) {
            SymbolMark("play.fill", Color.Black, 22.dp)
            Spacer(Modifier.width(8.dp))
            Text("Начать тренировку", fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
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
        InfoPage("Режимы гонки", onBack) {
            RaceVariant.entries.forEach { item ->
                ModeTile(item.title, item.subtitle, ui.variant == item, item.storage) { onOpen(item.storage) }
            }
        }
        return
    }
    val blocked = ui.pultBlocked && ui.variant != variant
    InfoPage(variant.title, onBack, sheet = true) {
        Text(variant.subtitle, color = RaceColors.secondary)
        SectionLabel("Как работает")
        ModeInfo.details(variant).forEachIndexed { index, line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(24.dp).background(RaceColors.accent, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${index + 1}", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(line, color = RaceColors.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            }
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
        Button(
            onClick = {
                if (!blocked) {
                    vm.chooseVariant(variant)
                    onChosen()
                }
            },
            enabled = !blocked && !ui.sensorSwitching,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RaceShape.control,
            colors = ButtonDefaults.buttonColors(containerColor = RaceColors.accent, contentColor = Color.Black),
        ) { Text(ModeInfo.chooseTitle(ui.variant == variant), fontWeight = FontWeight.SemiBold, fontSize = 20.sp) }
    }
}

@Composable
internal fun HoldToConfirm(
    title: String,
    mark: String = "stop.circle.fill",
    color: Color = RaceColors.worst,
    modifier: Modifier = Modifier,
    onHold: () -> Unit,
) {
    var progress by remember { mutableStateOf(0f) }
    var holding by remember { mutableStateOf(false) }
    LaunchedEffect(holding) {
        if (!holding) {
            progress = 0f
            return@LaunchedEffect
        }
        val started = System.currentTimeMillis()
        while (holding) {
            progress = ((System.currentTimeMillis() - started) / 1000f).coerceIn(0f, 1f)
            if (progress >= 1f) {
                holding = false
                onHold()
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(16)
        }
    }
    val ink = if (progress > 0.5f) Color.White else color
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RaceShape.control).background(color.copy(alpha = 0.22f)).pointerInput(onHold) {
            detectTapGestures(onPress = {
                holding = true
                tryAwaitRelease()
                holding = false
            })
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(color))
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SymbolMark(mark, ink, 20.dp)
            Column {
                Text(if (holding) "Держите…" else title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("удерживайте 1 секунду", color = ink.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp)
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
    onEnded: () -> Unit = {},
    backLabel: String = "Назад",
) {
    var kind by remember { mutableStateOf(if (ui.competitionLine.isNotEmpty()) "competition" else "training") }
    LaunchedEffect(ui.competitionLine) {
        if (ui.competitionLine.isNotEmpty()) kind = "competition"
    }
    Column(Modifier.fillMaxSize()) {
        InlineBar("Тренировка и соревнование", onBack = onBack, backLabel = backLabel)
        Segmented(
            listOf("Тренировка", "Соревнование"),
            if (kind == "competition") "Соревнование" else "Тренировка",
        ) { pick ->
            if (pick == "Тренировка" && ui.competitionLine.isEmpty()) kind = "training"
            if (pick == "Соревнование") kind = "competition"
        }
        if (ui.competitionLine.isNotEmpty()) {
            Text("Идёт соревнование — тренировку можно начать, когда оно закончится.", color = RaceColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
        }
        if (kind == "training") {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (ui.trainingOpen) "Тренировка идёт" else "Тренировка не начата", color = RaceColors.text, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                if (ui.role == PhoneRole.WATCH && ui.trainingOpen) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SymbolMark("eye", RaceColors.secondary, 18.dp)
                        Text("Роль «Я смотрю»: закончить можно с телефона на старте.", color = RaceColors.secondary, fontSize = 13.sp)
                    }
                } else if (ui.trainingOpen) {
                    HoldToConfirm("Закончить тренировку") {
                        vm.endTraining()
                        onEnded()
                    }
                } else {
                    SmallAction("Начать тренировку", RaceColors.accent, Modifier.fillMaxWidth(), mark = "play.fill", minHeight = 44.dp, onClick = onTraining)
                }
                Text("Подготовка", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
                MenuCard("Спортсмены", "${ui.todayBibs.size} из ${ui.athletes.size}", "person.3.fill") { onOpen("roster") }
                MenuCard("Режим", ui.variant.title, ui.variant.storage) { onOpen("modes") }
                val conditions = vm.conditions()
                val conditionsValue = listOf(conditions.getOrNull(0), conditions.getOrNull(2), conditions.getOrNull(1))
                    .map { it?.trim().orEmpty() }
                    .filter { it.isNotEmpty() }
                    .joinToString(", ")
                    .ifBlank { "добавить" }
                if (ui.role == PhoneRole.WATCH) {
                    Text("Условия · $conditionsValue", color = RaceColors.secondary, fontSize = 15.sp)
                } else {
                    MenuCard("Условия", conditionsValue, "cloud.sun.fill") { onOpen("conditions") }
                }
                Text("Инструменты", color = RaceColors.secondary, fontWeight = FontWeight.Bold)
                val tools = buildList {
                    add(Triple("Голос", if (ui.voiceOn) "speaker.wave.2.fill" else "speaker.slash.fill") { vm.setVoice(!ui.voiceOn) })
                    if (ui.pultSeen) add(Triple("Пульт", "keyboard") { onOpen("pult") })
                    add(Triple("Видео", "video.fill") { onOpen("video") })
                    add(Triple("Родителям", "qrcode") { onOpen("parents") })
                    add(Triple("Тренерам", "person.2.wave.2.fill") { onOpen("coaches") })
                }
                tools.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (title, symbol, action) ->
                            Column(
                                Modifier.weight(1f).heightIn(min = 72.dp).background(RaceColors.card, RoundedCornerShape(14.dp)).clickable { action() }.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                SymbolMark(symbol, box = 22.dp)
                                Text(title, color = RaceColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                Text(
                                    when (title) {
                                        "Голос" -> if (ui.voiceOn) "включён" else "выключен"
                                        "Пульт" -> if (ui.pultOnline) "на связи" else "нет связи"
                                        "Родителям" -> if (ui.shareUrl.isNotBlank()) "Включена" else "результаты"
                                        "Видео" -> "трассы"
                                        else -> "общая сессия"
                                    },
                                    color = RaceColors.secondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        } else {
            Column(Modifier.weight(1f)) {
                if (ui.competitionLine.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().background(RaceColors.card, RaceShape.card).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(ui.competitionLine, color = RaceColors.text, fontWeight = FontWeight.SemiBold)
                        ui.competitionNext?.let { next ->
                            Text("Следующий по старт-листу № ${Cmd.pad(next, 3)}", color = RaceColors.secondary, fontSize = 13.sp)
                        }
                        if (ui.role != PhoneRole.WATCH) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SmallAction("В блок", RaceColors.accent, Modifier.weight(1f), onClick = vm::armCompetitionBib)
                                SmallAction("DNS", RaceColors.worst, Modifier.weight(1f), onClick = vm::markCompetitionDns)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SmallAction("Следующая попытка", RaceColors.cardHi, Modifier.weight(1f), onClick = vm::nextAttempt)
                            }
                            HoldToConfirm("Закончить соревнование", mark = "flag.checkered") { vm.endCompetition() }
                        }
                    }
                    MenuCard("Спортсмены", "${ui.todayBibs.size} из ${ui.athletes.size}", "person.3.fill") { onOpen("roster") }
                    MenuCard("Видео трассы", "ролик заезда", "video.fill") { onOpen("video") }
                    MenuCard("Тренерам", "общая сессия", "person.2.wave.2.fill") { onOpen("coaches") }
                } else {
                    Box(Modifier.weight(1f)) { SettingsScreen(ui, vm, "today", onNavigate = onOpen) }
                }
            }
        }
    }
}

@Composable
private fun ConditionsPage(vm: ConsoleViewModel, onBack: () -> Unit, key: String? = null) {
    val saved = remember(key) { if (key == null) vm.conditions() + vm.conditionsNote() else vm.conditionsFor(key) }
    var track by remember { mutableStateOf(saved.getOrElse(0) { "" }) }
    var weather by remember { mutableStateOf(saved.getOrElse(1) { "" }) }
    var temperature by remember { mutableStateOf(saved.getOrElse(2) { "" }) }
    var wax by remember { mutableStateOf(saved.getOrElse(3) { "" }) }
    var memo by remember(key) { mutableStateOf(saved.getOrElse(4) { "" }) }
    var weatherNote by remember { mutableStateOf("") }
    var weatherBusy by remember { mutableStateOf(false) }
    var autoFilled by remember { mutableStateOf(false) }
    val stamp = key?.substringBefore("|")?.toLongOrNull()?.takeIf { it > 0L } ?: System.currentTimeMillis()
    val day = remember(stamp) {
        java.text.SimpleDateFormat("d MMMM", java.util.Locale("ru")).format(java.util.Date(stamp))
    }
    val partLine = remember(stamp) { vm.sessionBounds().title(vm.sessionBounds().key(stamp)) }
    fun keepSnow(nextWeather: String): String {
        val snow = listOf("жёсткий", "лёд", "свежий", "мягкий", "мокрый").filter { weather.contains(it) && !nextWeather.contains(it) }
        return (listOf(nextWeather) + snow).filter { it.isNotBlank() }.joinToString(", ")
    }
    fun applyWeather(now: ru.fotofinish.splittime.protocol.WeatherNow.Now?, error: String?, fromButton: Boolean) {
        weatherBusy = false
        if (now == null) {
            if (fromButton) weatherNote = error ?: ProtocolMenu.WEATHER_NO_PLACE
            return
        }
        if (!fromButton && weather.isNotBlank()) return
        weather = keepSnow(ru.fotofinish.splittime.protocol.WeatherNow.weatherText(now))
        temperature = ru.fotofinish.splittime.protocol.WeatherNow.temperatureText(now)
        autoFilled = true
        weatherNote = ""
    }
    LaunchedEffect(Unit) {
        if (weather.isBlank() && temperature.isBlank()) {
            weatherBusy = true
            vm.fetchWeather { now, error -> applyWeather(now, error, fromButton = false) }
        }
    }
    Column(Modifier.fillMaxSize()) {
        InlineBar("Условия · $day", onBack = onBack, backLabel = "Отмена") {
            TextButton(onClick = {
                if (key == null) vm.saveConditions(track, weather, temperature, wax, memo)
                else vm.saveConditionsFor(key, track, weather, temperature, wax, memo)
                onBack()
            }) { Text("Сохранить", color = RaceColors.accent, fontSize = 17.sp) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(partLine, color = RaceColors.secondary, fontSize = 13.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text("Трасса", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Field("", track, hint = ProtocolMenu.TRACK_HINT) { track = it }
            Text("Погода", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Field("", weather, hint = ProtocolMenu.WEATHER_HINT, lines = 2) { weather = it }
            Field("", temperature, hint = ProtocolMenu.TEMP_HINT) { temperature = it }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("солнце", "облачно", "снегопад", "туман", "ветер").forEach { chip ->
                    TextButton(onClick = { weather = appendChip(weather, chip) }) {
                        Text(chip, color = if (weather.contains(chip)) RaceColors.accent else RaceColors.text)
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("жёсткий", "лёд", "свежий", "мягкий", "мокрый").forEach { chip ->
                    TextButton(onClick = { weather = appendChip(weather, chip) }) {
                        Text(chip, color = if (weather.contains(chip)) RaceColors.accent else RaceColors.text)
                    }
                }
            }
            SmallAction(
                if (weatherBusy) ProtocolMenu.WEATHER_BUSY else ProtocolMenu.WEATHER_BUTTON,
                RaceColors.cardHi,
                Modifier.fillMaxWidth(),
                mark = "location.circle",
            ) {
                if (weatherBusy) return@SmallAction
                weatherBusy = true
                weatherNote = ""
                vm.fetchWeather { now, error -> applyWeather(now, error, fromButton = true) }
            }
            if (weatherNote.isNotEmpty()) Text(weatherNote, color = RaceColors.wait, fontSize = 13.sp)
            Text(
                if (autoFilled) ProtocolMenu.WEATHER_FILLED else ProtocolMenu.WEATHER_FOOTER,
                color = RaceColors.secondary,
                fontSize = 12.sp,
            )
            Text("Мазь / подготовка", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Field("", wax, hint = ProtocolMenu.WAX_HINT, lines = 2) { wax = it }
            Text("Заметка", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Field("", memo, hint = "Заметка", lines = 4) { memo = it }
        }
    }
}

private fun appendChip(current: String, chip: String): String {
    if (current.isBlank()) return chip
    if (current.split(',').any { it.trim() == chip }) return current
    return "$current, $chip"
}

@Composable
private fun TodayRosterForm(ui: UiState, vm: ConsoleViewModel) {
    val templateContext = androidx.compose.ui.platform.LocalContext.current
    var bib by remember { mutableStateOf(ui.draftBib) }
    var last by remember { mutableStateOf(ui.draftLast) }
    var first by remember { mutableStateOf(ui.draftFirst) }
    var year by remember { mutableStateOf(ui.draftYear) }
    var gender by remember { mutableStateOf(if (ui.draftGender == "Ж") "Ж" else "М") }
    var rank by remember { mutableStateOf("") }
    var club by remember { mutableStateOf("") }
    var formNote by remember { mutableStateOf("") }
    var rosterQuery by remember { mutableStateOf("") }
    var filePreview by remember { mutableStateOf<Pair<String, ru.fotofinish.splittime.protocol.StartListBook.Preview>?>(null) }
    Text("${ui.todayBibs.size} из ${ui.todayChecklist.size} на сегодня", color = RaceColors.text, fontWeight = FontWeight.SemiBold)
    Text("Новый спортсмен", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Field("Номер", bib, number = true) { bib = it.filter { ch -> ch.isDigit() }.take(3) }
    Field("Фамилия", last) { last = it }
    Field("Имя", first) { first = it }
    Field("Год рождения", year, number = true) { year = it.filter { ch -> ch.isDigit() }.take(4) }
    Text("Пол", color = RaceColors.secondary, fontSize = 12.sp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallAction("Мужской", if (gender == "М") RaceColors.accent else RaceColors.cardHi, Modifier.weight(1f)) {
            gender = "М"
            vm.setDraft(gender = "М")
        }
        SmallAction("Женский", if (gender == "Ж") RaceColors.accent else RaceColors.cardHi, Modifier.weight(1f)) {
            gender = "Ж"
            vm.setDraft(gender = "Ж")
        }
    }
    Field("Разряд", rank) { rank = it }
    Field("Клуб", club) { club = it }
    SmallAction("В список на сегодня", RaceColors.accent, Modifier.fillMaxWidth()) {
        val problem = vm.addAthlete(bib, last, first, year, gender, rank, club)
        if (problem == null) {
            formNote = "В списке на сегодня: № ${Cmd.pad(bib.toIntOrNull() ?: 0, 3)} $last $first"
            bib = ""
            last = ""
            first = ""
            year = ""
            rank = ""
            club = ""
        } else {
            formNote = problem
        }
    }
    if (formNote.isNotEmpty()) {
        Text(formNote, color = if (formNote.startsWith("В списке")) RaceColors.best else RaceColors.wait, fontWeight = FontWeight.SemiBold)
    }
    SmallAction("Скачать пустой шаблон CSV", RaceColors.cardHi, Modifier.fillMaxWidth()) {
        shareRosterTemplate(templateContext, vm.writeEmptyRosterCsv())
    }
    StartListFileButton { name, preview -> filePreview = name to preview }
    filePreview?.let { (name, preview) ->
        Text(name, color = RaceColors.secondary, fontSize = 12.sp)
        Text("Найдено спортсменов: ${preview.athletes.size}", color = RaceColors.text, fontWeight = FontWeight.Bold)
        SmallAction("Добавить и отметить на сегодня", RaceColors.accent, Modifier.fillMaxWidth()) {
            vm.importOntoToday(preview.athletes)
            filePreview = null
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { vm.markEveryoneToday(true) }) { Text("Отметить всех", color = RaceColors.accent) }
        TextButton(onClick = { vm.markEveryoneToday(false) }) { Text("Снять все", color = RaceColors.secondary) }
    }
    Field("Фамилия или номер", rosterQuery) { rosterQuery = it }
        var card by remember { mutableStateOf<ru.fotofinish.splittime.protocol.Athlete?>(null) }
        card?.let { athlete ->
            val taken = ui.athletes.map { it.bib }.toSet() - athlete.bib
            AthleteEditor(athlete, onCancel = { card = null }, title = "Спортсмен", taken = taken, onSave = {
                vm.saveAthlete(it, athlete.bib)
                card = null
            })
        }
        val rosterFound = ui.todayChecklist.filter { AthleteSearch.matches(it.name, it.bib, rosterQuery) }
        if (ui.todayChecklist.isEmpty()) {
            Text(ScreenCopy.ROSTER_EMPTY, color = RaceColors.secondary)
        } else if (rosterFound.isEmpty()) {
            Text(ScreenCopy.ROSTER_SEARCH_EMPTY, color = RaceColors.secondary)
        }
        rosterFound.forEach { athlete ->
        val on = athlete.bib in ui.todayBibs
        SwipeRow("Карточка", onSwipe = { card = athlete }) {
        Row(
            Modifier.fillMaxWidth().background(RaceColors.card).clickable { vm.setToday(athlete.bib, !on) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (on) "✓" else "○", color = if (on) RaceColors.best else RaceColors.secondary, fontSize = 20.sp, modifier = Modifier.width(28.dp))
            Text(Cmd.pad(athlete.bib, 3), color = RaceColors.accent, fontFamily = RaceType.face, fontWeight = RaceType.weight, fontSize = 17.sp, modifier = Modifier.width(48.dp))
            Column(Modifier.weight(1f)) {
                Text(athlete.name, color = RaceColors.text, fontSize = 17.sp)
                if (athlete.details.isNotBlank()) Text(athlete.details, color = RaceColors.secondary, fontSize = 12.sp)
            }
        }
        }
    }
}

@Composable
private fun RosterListsBody(ui: UiState, vm: ConsoleViewModel, onOpen: (String) -> Unit = {}) {
    val mode = if (ui.rosterSource == "today") "На сегодня" else "Группа целиком"
    Text("Список", color = RaceColors.secondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Segmented(listOf("На сегодня", "Группа целиком"), mode) { choice ->
        if (choice == "На сегодня") vm.useRosterToday() else vm.useRosterSaved()
    }
    if (ui.rosterSource == "today") {
        MenuCard("На сегодня · ${ui.todayBibs.size} из ${ui.athletes.size}", "галочки") { onOpen("today") }
        MenuCard("Все спортсмены (эталон) · ${ui.athletes.size}", "эталон") { onOpen("master") }
        Text("Отметьте галочками, кто сегодня на тренировке.", color = RaceColors.secondary, fontSize = 13.sp)
    } else {
        if (ui.savedLists.isEmpty()) {
            Text(ScreenCopy.SAVED_LISTS_EMPTY, color = RaceColors.secondary, fontSize = 13.sp)
        }
        ui.savedLists.forEach { raw ->
            val parts = raw.split("|")
            val id = parts.getOrNull(0).orEmpty()
            val title = parts.getOrNull(1).orEmpty()
            val count = parts.getOrNull(2).orEmpty()
            val selected = parts.getOrNull(3) == "1"
            MenuCard(if (selected) "✓ $title" else title, "$count · открыть") {
                vm.useSavedList(id)
                onOpen("saved:$id")
            }
            TextButton(onClick = { vm.removeSavedList(id) }, modifier = Modifier.fillMaxWidth()) {
                Text("Удалить", color = RaceColors.worst)
            }
        }
        var askNew by remember { mutableStateOf(false) }
        var newTitle by remember { mutableStateOf("") }
        SmallAction("Новый предварительный список", RaceColors.accent, Modifier.fillMaxWidth()) {
            newTitle = ""
            askNew = true
        }
        if (askNew) {
            Field("Название, например «Группа 2014»", newTitle) { newTitle = it }
            SmallAction("Создать", RaceColors.accent, Modifier.fillMaxWidth()) {
                vm.addSavedList(newTitle)
                askNew = false
            }
        }
        Text("Заготовленные списки групп и команд.", color = RaceColors.secondary, fontSize = 13.sp)
    }
    MenuCard("Вставить списком", "из Excel или заметок") { onOpen("paste") }
    MenuCard("Сравнение спортсменов", "лучшее и разброс") { onOpen("compare") }
}

@Composable
private fun SavedListEditor(ui: UiState, vm: ConsoleViewModel, onBack: () -> Unit, onPaste: () -> Unit) {
    var edit by remember { mutableStateOf<ru.fotofinish.splittime.protocol.Athlete?>(null) }
    var adding by remember { mutableStateOf(false) }
    val listTitle = ui.rosterTitle.substringBefore(" · ").ifBlank { "Список" }
    edit?.let { athlete ->
        val taken = ui.activeAthletes.map { it.bib }.toSet() - athlete.bib
        AthleteEditor(athlete, onCancel = { edit = null }, title = "Спортсмен", taken = taken, onSave = {
            vm.saveSavedAthlete(it, athlete.bib)
            edit = null
        })
    }
    if (adding) {
        val next = (0..998).firstOrNull { bib -> ui.activeAthletes.none { it.bib == bib } } ?: 0
        AthleteEditor(
            ru.fotofinish.splittime.protocol.Athlete(next, "", "", 2014, ru.fotofinish.splittime.protocol.Gender.MALE),
            onCancel = { adding = false },
            title = "Новый спортсмен",
            taken = ui.activeAthletes.map { it.bib }.toSet(),
            onSave = {
                vm.saveSavedAthlete(it, null)
                adding = false
            },
        )
    }
    InfoPage(listTitle, onBack) {
        Text("${ui.activeAthletes.size} в этом списке. Правка не ставит номер на сегодня.", color = RaceColors.secondary, fontSize = 13.sp)
        SmallAction("Добавить спортсмена", RaceColors.accent, Modifier.fillMaxWidth()) { adding = true }
        SmallAction("Вставить списком (из Excel или заметок)", RaceColors.cardHi, Modifier.fillMaxWidth(), onClick = onPaste)
        if (ui.activeAthletes.isEmpty()) {
            Text("В этом списке пока никого.", color = RaceColors.secondary)
        }
        ui.activeAthletes.forEach { athlete ->
            SwipeRow("Удалить", onSwipe = { vm.deleteSavedAthlete(athlete.bib) }) {
                TextButton(onClick = { edit = athlete }, modifier = Modifier.fillMaxWidth()) {
                    Text("${Cmd.pad(athlete.bib, 3)}  ${athlete.name}  ${athlete.details}", color = RaceColors.text)
                }
            }
        }
    }
}

@Composable
private fun AthleteCardPage(ui: UiState, vm: ConsoleViewModel, bib: Int, onBack: () -> Unit) {
    val athlete = (ui.activeAthletes + ui.todayChecklist + ui.athletes).firstOrNull { it.bib == bib }
    val mark = ru.fotofinish.splittime.protocol.TodayCaption.marks(
        listOf(bib),
        ui.results,
        System.currentTimeMillis(),
        vm.sessionBounds(),
    )[bib]
    val attempts = mark?.attempts.orEmpty()
    val place = mark?.place
    var goalOpen by remember { mutableStateOf(false) }
    var goalText by remember { mutableStateOf("") }
    InfoPage(athlete?.name?.ifEmpty { null } ?: "№ $bib", onBack) {
        Text(athlete?.name?.ifBlank { null } ?: "№ ${Cmd.pad(bib, 3)}", color = RaceColors.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        athlete?.let { Text(it.details, color = RaceColors.secondary, fontSize = 13.sp) }
        GroupedSection("Сегодня", inset = false) {
            Text("Место", color = RaceColors.secondary, fontSize = 13.sp)
            Text(place?.toString() ?: "—", color = RaceColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Цель", color = RaceColors.secondary, fontSize = 13.sp)
            Text(vm.goalLineFor(bib).ifBlank { "не задана" }, color = RaceColors.text, fontSize = 17.sp, fontFamily = RaceType.face)
            TextButton(onClick = { goalOpen = true }) { Text("Поставить цель на заезд", color = RaceColors.accent) }
            Text("Ориентир по сезону", color = RaceColors.secondary, fontSize = 13.sp)
            Text(vm.benchmarkLineFor(bib).ifBlank { "не выбран" }, color = RaceColors.text, fontSize = 15.sp)
            vm.choicesFor(bib).forEach { choice ->
                TextButton(onClick = { vm.setBenchmarkFor(bib, choice.bib) }) {
                    Text(choice.label, color = RaceColors.accent, fontFamily = RaceType.face)
                }
            }
            AttemptChart(AttemptSeries.times(attempts, bib), Modifier.height(70.dp))
            if (attempts.isEmpty()) Text("Сегодня ещё не ехал", color = RaceColors.secondary)
            attempts.forEachIndexed { index, row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Попытка ${index + 1}", color = RaceColors.text, modifier = Modifier.weight(1f))
                    DigitText(row.display, 18.sp, RaceColors.text)
                }
            }
        }
        GroupedSection("Прогресс по сезону", inset = false) {
            val season = ui.results.filter { it.bib == bib && it.bib != Cmd.TRIAL_BIB }.mapNotNull { it.seconds }
            val benchmark = vm.benchmarkLineFor(bib)
            if (season.isEmpty()) {
                Text(if (benchmark.isBlank()) ScreenCopy.SEASON_PICK else ScreenCopy.SEASON_NONE, color = RaceColors.secondary)
            }
            else Text("Лучшее ${TimeFormat.format(season.min())} · попыток ${season.size}", color = RaceColors.text, fontFamily = RaceType.face)
        }
    }
    if (goalOpen) {
        RaceSheet(onDismiss = { goalOpen = false }, title = "Цель") {
            Field("Например 1:01.50", goalText, digits = true, decimal = true) { goalText = it }
            TextButton(onClick = {
                vm.setGoalFor(bib, goalText)
                goalOpen = false
            }) { Text("Сохранить", color = RaceColors.accent) }
        }
    }
}

/** Шапка вкладки без заголовка: только «?» слева, как на iPhone. */
@Composable
private fun GuidesBar(onGuides: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
        GuidesMark(onGuides)
    }
}

/** `color.gradient` из SwiftUI: сверху светлее, снизу сам цвет. */
internal fun colorGradient(color: Color): androidx.compose.ui.graphics.Brush =
    androidx.compose.ui.graphics.Brush.verticalGradient(
        listOf(androidx.compose.ui.graphics.lerp(color, Color.White, 0.18f), color),
    )

internal fun accentGradient(): androidx.compose.ui.graphics.Brush = colorGradient(RaceColors.accent)

/**
 * «Можно ли стартовать?», как StartVerdictCard на iPhone: зелёная строка, если датчик на связи,
 * иначе — что не так, шаги и кнопки «Повторить» / «По шагам» / «Демо».
 */
@Composable
private fun StartVerdictCard(ui: UiState, vm: ConsoleViewModel, onWizard: () -> Unit) {
    if (ui.demo) return
    if (ui.canSend) {
        Row(
            Modifier.fillMaxWidth().background(RaceColors.card, RoundedCornerShape(16.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SymbolMark("checkmark.circle.fill", RaceColors.best, 17.dp)
            Text(ScreenCopy.CAN_START, color = RaceColors.best, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        return
    }
    val linked = ui.linkReady
    Column(
        Modifier
            .fillMaxWidth()
            .background(RaceColors.card, RoundedCornerShape(16.dp))
            .border(1.dp, RaceColors.wait.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SymbolMark("exclamationmark.triangle.fill", RaceColors.wait, 17.dp)
            Text(
                when {
                    ui.observer -> ScreenCopy.CANNOT_OTHER_PHONE
                    linked -> ScreenCopy.CANNOT_NO_SENSOR
                    else -> ScreenCopy.CANNOT_NO_BRIDGE
                },
                color = RaceColors.wait,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (linked) {
            Text(
                ui.sensorLine.ifBlank { "Проверьте, что стартовый датчик включён и стоит в 1–3 метрах от моста." },
                color = RaceColors.secondary,
                fontSize = 13.sp,
            )
            if (!ui.observer) {
                Text(
                    "Мост ищет датчик сам, но через 3 минуты — уже редко, раз в 2 минуты. Включили датчик позже — нажмите «Переподключить датчик»: найдёт сразу.",
                    color = RaceColors.secondary,
                    fontSize = 13.sp,
                )
            }
        } else {
            VerdictStep("1", "Мост включён: на плате горит индикатор.")
            VerdictStep("2", "Телефон в сети Wi-Fi моста «SplitTimeSBL».")
            VerdictStep("3", "Под названием сети написано «Нет подключения к интернету» — так и должно быть: у моста нет интернета, это не поломка.")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ui.observer) {
                SmallAction("Стать оператором", RaceColors.accent, labelSize = 15.sp) { vm.becomeOperator() }
            } else {
                SmallAction(if (linked) "Переподключить датчик" else "Повторить", RaceColors.accent, labelSize = 15.sp) {
                    if (linked) vm.reconnectSensor() else vm.connect()
                }
            }
            SmallAction("По шагам", RaceColors.cardHi, labelSize = 15.sp, onClick = onWizard)
            if (!linked) {
                Text(
                    "Демо",
                    color = RaceColors.secondary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { vm.setDemo(true) }.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun VerdictStep(n: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(n, color = RaceColors.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(text, color = RaceColors.secondary, fontSize = 13.sp)
    }
}
