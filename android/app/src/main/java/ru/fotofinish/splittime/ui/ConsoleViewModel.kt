package ru.fotofinish.splittime.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.fotofinish.splittime.link.BridgeFinder
import ru.fotofinish.splittime.link.BridgeLink
import ru.fotofinish.splittime.link.EditServer
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.BRIDGE_NAME
import ru.fotofinish.splittime.protocol.CheckState
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.DEFAULT_HOST
import ru.fotofinish.splittime.protocol.EditorAccess
import ru.fotofinish.splittime.protocol.ExternalSensor
import ru.fotofinish.splittime.protocol.FinishEdit
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LineEnding
import ru.fotofinish.splittime.protocol.LineSplitter
import ru.fotofinish.splittime.protocol.LiveEdit
import ru.fotofinish.splittime.protocol.PersistedRace
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.RadioCheck
import ru.fotofinish.splittime.protocol.Readiness
import ru.fotofinish.splittime.protocol.ReadinessCheck
import ru.fotofinish.splittime.protocol.ReadinessInput
import ru.fotofinish.splittime.protocol.SensorReply
import ru.fotofinish.splittime.protocol.SensorSettings
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.StartOutcome
import ru.fotofinish.splittime.protocol.StoredRoster
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TodayRoster
import ru.fotofinish.splittime.protocol.parseBridgeAddress
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.os.Handler
import android.os.Looper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

data class UiState(
    val linkTitle: String = "Не подключено",
    val bridgeTitle: String = "Состояние моста уточняется…",
    val sensorLine: String = "",
    val battery: String? = null,
    val batteryLow: Boolean = false,
    val course: List<Starter> = emptyList(),
    val results: List<ProtocolEntry> = emptyList(),
    val entry: String = "",
    val variant: RaceVariant = RaceVariant.SKI,
    val demo: Boolean = false,
    val canSend: Boolean = false,
    val linkReady: Boolean = false,
    val undoText: String? = null,
    val banner: String? = null,
    val warning: String? = null,
    val log: List<String> = emptyList(),
    val devices: List<String> = emptyList(),
    val foundBridges: List<String> = emptyList(),
    val scanningSensors: Boolean = false,
    val hostText: String = DEFAULT_HOST,
    val password: String = "",
    val settings: SensorSettings = SensorSettings(),
    val lineEnding: LineEnding = LineEnding.CRLF,
    val wifiInfo: String? = null,
    val radio: String? = null,
    val authFailed: Boolean = false,
    val observer: Boolean = false,
    val overrideBib: Int? = null,
    val dnfBib: Int? = null,
    val nextFinisher: Int? = null,
    val role: PhoneRole = PhoneRole.START,
    val queue: List<Athlete> = emptyList(),
    val queueNext: Int? = null,
    val shownBib: Int = 0,
    val shownName: String? = null,
    val readiness: List<ReadinessCheck> = emptyList(),
    val blockers: List<ReadinessCheck> = emptyList(),
    val readinessOpen: Boolean = false,
    val pultBlocked: Boolean = false,
    val pultLine: String? = null,
    val radioBusy: Boolean = false,
    val serviceLocked: Boolean = false,
    val editAsk: String? = null,
    val editRight: String? = null,
    val athletes: List<Athlete> = emptyList(),
    val todayBibs: Set<Int> = emptySet(),
    val draftBib: String = "",
    val draftLast: String = "",
    val draftFirst: String = "",
    val draftYear: String = "",
    val draftGender: String = "М",
)

class ConsoleViewModel(app: Application) : AndroidViewModel(app) {
    val console = JudgeConsole()
    private val link = BridgeLink(viewModelScope)
    private val splitter = LineSplitter()
    private val finder = BridgeFinder(app)
    private val prefs = app.getSharedPreferences("splittime", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val raceFile = File(app.filesDir, "race.json")
    private val rosterFile = File(app.filesDir, "roster.json")
    val roster = TodayRoster()
    private val editors = EditorAccess()
    private lateinit var accessKey: String
    private lateinit var editorKey: String
    private val editServer = EditServer { raw -> onEditRequest(raw) }

    var state = androidx.compose.runtime.mutableStateOf(UiState())
        private set

    private var entry = ""
    private var passwordDraft = ""
    private var pendingSetPass: String? = null
    private var userDisconnected = false
    private var phase = "off"
    private var lastRx = 0L
    private var pingJob: Job? = null
    private var retryJob: Job? = null
    private var tailJob: Job? = null
    private var resetJob: Job? = null
    private var handshakeJob: Job? = null
    private val demoRuns = ArrayList<DemoRun>()
    private var demoSerial = 0
    private val bridges = LinkedHashMap<String, BridgeFinder.Found>()
    private var radio: RadioCheck = RadioCheck.Idle
    private var radioBusy = false
    private var radioSamples = ArrayList<Int>()
    private var radioLines = 0
    private var radioJob: Job? = null
    private var radioAutoAt = 0L
    private var startOverride = HashSet<String>()
    private var pultOverride = false
    private var allowPultStart = false
    private var helloJob: Job? = null
    private var editRight: String? = null
    private var readinessOpen = false
    private var draftBib = ""
    private var draftLast = ""
    private var draftFirst = ""
    private var draftYear = ""
    private var draftGender = "М"

    private data class DemoRun(val id: Long, val job: Job)

    init {
        load()
        link.listener = { event ->
            viewModelScope.launch(Dispatchers.Main.immediate) { onLink(event) }
        }
        if (!userDisconnected && !console.demo) {
            viewModelScope.launch {
                delay(500)
                if (!userDisconnected && !console.demo) connect()
            }
        }
        if (console.role == PhoneRole.START) {
            runCatching { editServer.start() }
        }
        publish()
    }

    fun connect() {
        userDisconnected = false
        phase = "connecting"
        console.demo = false
        cancelDemo()
        val (host, port) = parseBridgeAddress(prefs.getString("host", DEFAULT_HOST).orEmpty())
        state.value = state.value.copy(linkTitle = "Подключение к $BRIDGE_NAME…", demo = false)
        retryJob?.cancel()
        link.connect(host, port)
        savePrefs()
    }

    fun disconnect() {
        userDisconnected = true
        phase = "off"
        retryJob?.cancel()
        pingJob?.cancel()
        handshakeJob?.cancel()
        link.disconnect()
        console.onLinkLost()
        publish()
        savePrefs()
    }

    fun setDemo(on: Boolean) {
        console.demo = on
        if (on) {
            userDisconnected = true
            phase = "off"
            link.disconnect()
            pingJob?.cancel()
            console.onLinkLost()
            console.sensorConfig = ru.fotofinish.splittime.protocol.SensorConfig(
                group = "0001", number = 1, total = 2, version = "3.3", board = 0,
                battery = 3.92, mode = 0, isAuto = false, external = 1,
            )
            console.banner = null
        } else {
            cancelDemo()
            console.sensorConfig = null
            connect()
        }
        publish()
        savePrefs()
    }

    fun press(key: String) {
        entry = when (key) {
            "C" -> ""
            "⌫" -> entry.dropLast(1)
            else -> {
                val base = if (entry.length >= 3) "" else entry
                base + key
            }
        }
        publish()
    }

    fun pickBib(bib: Int) {
        entry = bib.toString()
        publish()
    }

    fun start(force: Boolean = false) {
        if (console.role != PhoneRole.START) return
        if (!force && readinessBlocked()) return
        if (!force && console.pultOwnsStarts() && !pultOverride) return
        val bib = armedBib()
        console.acceptPultStart = pultOverride
        val outcome = console.planStart(bib, force)
        console.acceptPultStart = false
        when (outcome) {
            is StartOutcome.Rejected -> console.banner = outcome.reason
            is StartOutcome.NeedOverride -> {
                publish()
                state.value = state.value.copy(overrideBib = outcome.runningBib)
                return
            }
            is StartOutcome.Send -> {
                entry = ""
                val bypass = pultOverride
                pultOverride = false
                viewModelScope.launch {
                    if (bypass) allowPultStart = true
                    outcome.commands.forEachIndexed { i, cmd ->
                        if (i > 0) delay(400)
                        send(cmd)
                        publish()
                    }
                    allowPultStart = false
                }
            }
        }
        publish()
        saveRace()
    }

    fun confirmOverride() {
        val bib = state.value.overrideBib ?: return
        state.value = state.value.copy(overrideBib = null)
        entry = bib.toString()
        start(force = true)
    }

    fun dismissOverride() {
        state.value = state.value.copy(overrideBib = null)
    }

    fun askDnf(bib: Int) {
        state.value = state.value.copy(dnfBib = bib)
    }

    fun dismissDnf() {
        state.value = state.value.copy(dnfBib = null)
    }

    fun confirmDnf() {
        val bib = state.value.dnfBib ?: return
        state.value = state.value.copy(dnfBib = null)
        if (console.role == PhoneRole.WATCH) return
        if (finishEditsRemotely()) {
            postEdit(FinishEdit(action = "dnf", bib = bib, by = editorName()))
            return
        }
        if (console.demo) cancelDemoAt(bib)
        val cmds = console.recordDnf(bib)
        if (console.demo) cmds.forEach { demoRespond(it) } else sendSequence(cmds)
        scheduleIdleReset()
        publish()
        saveRace()
    }

    fun didNotStart() {
        val bib = state.value.dnfBib ?: return
        state.value = state.value.copy(dnfBib = null)
        if (console.role == PhoneRole.WATCH) return
        if (finishEditsRemotely()) {
            console.banner = "«Не стартовал» с финиша в протокол старта не уходит: такой правки в обмене телефонов нет."
            publish()
            return
        }
        if (console.demo) cancelDemoAt(bib)
        val cmds = console.didNotStart(bib)
        sendSequence(cmds)
        scheduleIdleReset()
        publish()
        saveRace()
    }

    fun manualFinish(bib: Int) {
        if (console.role == PhoneRole.WATCH) return
        if (finishEditsRemotely()) {
            console.banner = "Время финиша пишет стартовый телефон по лучу. С этого телефона после разрешения можно поставить DNF."
            publish()
            return
        }
        if (console.demo) cancelDemoAt(bib)
        val cmds = console.manualFinish(bib)
        if (console.demo) cmds.forEach { demoRespond(it) } else sendSequence(cmds)
        scheduleIdleReset()
        publish()
        saveRace()
    }

    fun undo() {
        resetJob?.cancel()
        val cmds = console.undo()
        sendSequence(cmds)
        publish()
        saveRace()
    }

    fun resetSensor() {
        if (!console.resetAllowed()) {
            console.banner = if (console.pultOwnsStarts()) {
                "Пульт ведёт старты: «Сброс», «Старт готов» и «Лазер» закрыты. Сбросить можно на пульте — «C», держать 2 с."
            } else {
                "С этого телефона сброс не уходит"
            }
            publish()
            return
        }
        resetJob?.cancel()
        val cmds = console.clearCourse()
        sendSequence(cmds)
        if (console.demo) cancelDemo()
        publish()
        saveRace()
    }

    fun sendCommand(command: String) {
        if (console.pultOwnsStarts() && disturbsPult(command)) {
            console.banner = "Пульт ведёт старты: «Сброс», «Старт готов» и «Лазер» закрыты. Сбросить можно на пульте — «C», держать 2 с."
            publish()
            return
        }
        send(command)
        publish()
    }

    fun sendSequencePublic(commands: List<String>) {
        sendSequence(commands)
        publish()
    }

    fun applyMode() {
        val cmds = console.applyMode()
        if (cmds.isEmpty()) {
            publish()
            return
        }
        sendSequence(cmds)
        viewModelScope.launch {
            delay(400L * cmds.size + 400)
            send(Cmd.query)
            publish()
        }
    }

    fun setVariant(variant: RaceVariant) {
        console.variant = variant
        publish()
        savePrefs()
    }

    fun updateSettings(settings: SensorSettings) {
        console.settings = settings
        publish()
        savePrefs()
    }

    fun setHost(text: String) {
        prefs.edit().putString("host", text.trim()).apply()
        publish()
    }

    fun setPassword(text: String) {
        passwordDraft = text
        publish()
    }

    fun login() {
        if (passwordDraft.isNotEmpty() && passwordDraft.length < 6) {
            console.banner = "Пароль моста — не короче 6 символов"
            publish()
            return
        }
        console.password = passwordDraft
        console.rejectedPassword = null
        savePrefs()
        send("@auth ${console.password}")
        publish()
    }

    fun setBridgePassword() {
        if (passwordDraft.length < 6) {
            console.banner = "Пароль моста — не короче 6 символов"
            publish()
            return
        }
        pendingSetPass = passwordDraft
        send("@setpass $passwordDraft")
        publish()
    }

    fun setLineEnding(ending: LineEnding) {
        prefs.edit().putString("ending", ending.name).apply()
        publish()
    }

    fun sendClock() {
        if (console.course.isNotEmpty() || console.pultOwnsStarts()) {
            console.banner = if (console.pultOwnsStarts()) {
                "Время на датчик не ставлю: пульт ведёт старты, сброс снял бы его взвод"
            } else {
                "Время на датчик не ставлю: идёт забег"
            }
            publish()
            return
        }
        viewModelScope.launch {
            send(Cmd.reset)
            delay(2_000)
            val now = System.currentTimeMillis()
            send(Cmd.date(now))
            val pause = Cmd.clockTimeDelay(System.currentTimeMillis())
            delay(pause)
            send(Cmd.time(System.currentTimeMillis()))
            val total = console.sensorConfig?.total ?: 2
            if (total >= 2) {
                delay(5_000)
                send(Cmd.sync)
                delay(1_000)
                send(Cmd.reset)
            }
            publish()
        }
    }

    fun deleteResult(id: Long) {
        console.deleteResult(id)
        publish()
        saveRace()
    }

    fun dismissBanner() {
        console.banner = null
        console.warning = null
        publish()
    }

    fun scanSensors() {
        console.devices.clear()
        send("@scan")
        publish()
    }

    fun connectSensor(mac: String) {
        send("@connect $mac")
    }

    fun disconnectSensor() {
        send("@disconnect")
    }

    fun browseBridges() {
        bridges.clear()
        finder.start(
            onFound = { found ->
                viewModelScope.launch(Dispatchers.Main.immediate) {
                    bridges[found.name] = found
                    publish()
                }
            },
            onLost = { name ->
                viewModelScope.launch(Dispatchers.Main.immediate) {
                    bridges.remove(name)
                    publish()
                }
            },
        )
    }

    fun useFoundBridge(name: String) {
        val found = bridges[name] ?: return
        val text = if (found.port == 8888) found.host else "${found.host}:${found.port}"
        prefs.edit().putString("host", text).apply()
        connect()
    }

    fun stopBrowse() {
        finder.stop()
    }

    private fun onLink(event: BridgeLink.Event) {
        when (event) {
            BridgeLink.Event.Ready -> {
                phase = "ready"
                lastRx = System.currentTimeMillis()
                console.onLinkReady()
                startPing()
                scheduleHandshake()
                publish()
            }
            is BridgeLink.Event.Bytes -> {
                lastRx = System.currentTimeMillis()
                tailJob?.cancel()
                val lines = splitter.append(event.data)
                val burst = lines.count { !it.startsWith("@") } >= 2
                lines.forEach { takeLine(it, burst) }
                if (splitter.hasPending) {
                    tailJob = viewModelScope.launch {
                        delay(3_000)
                        splitter.flush().forEach { takeLine(it, burst = false) }
                    }
                }
            }
            is BridgeLink.Event.Failed -> {
                phase = "connecting"
                console.banner = "Мост по Wi-Fi недоступен (${event.reason}). Подключите телефон к сети «SplitTimeSBL»: Настройки → Wi-Fi."
                console.onLinkLost()
                publish()
                scheduleRetry(3_000)
            }
            BridgeLink.Event.Closed -> {
                if (!userDisconnected && !console.demo) {
                    phase = "connecting"
                    console.banner = "Связь с мостом по Wi-Fi потеряна — переподключаюсь"
                    console.onLinkLost()
                    publish()
                    scheduleRetry(2_000)
                }
            }
        }
    }

    private fun takeLine(line: String, burst: Boolean) {
        if (pendingSetPass != null && line.startsWith("@err")) pendingSetPass = null
        if (pendingSetPass != null && line.startsWith("@ok")) {
            val body = line.removePrefix("@ok").trim()
            if (body != "time" && !body.startsWith("diag") && body != "operator" && body != "observer" && !body.startsWith("share")) {
                console.password = pendingSetPass!!
                console.rejectedPassword = null
                passwordDraft = console.password
                pendingSetPass = null
                savePrefs()
            }
        }
        if (radioBusy && Readiness.isRadioTestLine(line)) {
            radioLines += 1
            val reply = SensorReply.parse(line)
            if (reply is SensorReply.Radio) radioSamples += reply.rssi
        }
        val follow = console.ingest(line, burst)
        if (!console.pultOwnsStarts()) pultOverride = false
        maybeAutoRadio()
        maybeAskHello()
        follow.forEach { cmd ->
            if (cmd == "@time") send("@time ${System.currentTimeMillis()}")
            else send(cmd)
        }
        publish()
        saveRace()
    }

    private fun scheduleHandshake() {
        handshakeJob?.cancel()
        val plan = console.readyCommands()
        handshakeJob = viewModelScope.launch {
            val started = System.currentTimeMillis()
            for ((at, cmd) in plan.sortedBy { it.first }) {
                val wait = at - (System.currentTimeMillis() - started)
                if (wait > 0) delay(wait)
                if (!link.ready || console.demo) return@launch
                if (cmd == "@time") send("@time ${System.currentTimeMillis()}")
                else send(cmd)
            }
        }
    }

    private fun startPing() {
        pingJob?.cancel()
        pingJob = viewModelScope.launch {
            while (isActive) {
                delay(5_000)
                if (!link.ready) continue
                if (System.currentTimeMillis() - lastRx > 30_000) {
                    console.banner = "Мост не отвечает по Wi-Fi — переподключаюсь"
                    link.disconnect()
                    scheduleRetry(1_000)
                    return@launch
                }
                link.send("@ping\r\n".toByteArray())
            }
        }
    }

    private fun scheduleRetry(ms: Long) {
        if (userDisconnected || console.demo) return
        pingJob?.cancel()
        retryJob?.cancel()
        retryJob = viewModelScope.launch {
            delay(ms)
            if (!userDisconnected && !console.demo) connect()
        }
    }

    private fun send(command: String) {
        val text = command.trim()
        if (text.isEmpty()) return
        if (console.demo) {
            console.noteSent(text)
            demoRespond(text)
            return
        }
        val toBridge = text.startsWith("@")
        if (!link.ready) {
            console.banner = "Нет подключения — команда не отправлена"
            return
        }
        if (!toBridge && !console.canSendToSensor()) {
            console.banner = if (console.observer) "Команды датчику шлёт другой телефон"
            else "Мост не подключён к датчику — команда не отправлена"
            return
        }
        if (!toBridge && console.pultOwnsStarts() && !allowPultStart && disturbsPult(text)) {
            console.banner = "Пульт ведёт старты — команду не отправляю, она сняла бы его взвод"
            return
        }
        if (!toBridge && text.equals(Cmd.reset, ignoreCase = true) && console.pultOwnsStarts()) {
            console.banner = "Пульт ведёт старты — сброс не отправляю"
            return
        }
        val ending = lineEnding().let { if (toBridge && it == LineEnding.NONE) "\r\n" else it.suffix }
        link.send((text + ending).toByteArray())
        console.noteSent(text)
    }

    private fun sendSequence(commands: List<String>, interval: Long = 400) {
        if (commands.isEmpty()) return
        viewModelScope.launch {
            commands.forEachIndexed { i, cmd ->
                if (i > 0) delay(interval)
                send(cmd)
                publish()
            }
        }
    }

    private fun demoRespond(cmd: String) {
        viewModelScope.launch {
            delay(250)
            when (cmd) {
                Cmd.sync -> {
                    demoSerial += 1
                    val number = demoSerial
                    delay(750)
                    val stamp = SimpleDateFormat("yy/MM/dd  HH-mm-ss", Locale.US).format(Date())
                    console.ingest("Start $number: $stamp")
                    val runMs = Random.nextLong(25_000, 45_000)
                    val id = System.nanoTime()
                    val job = viewModelScope.launch {
                        delay(runMs)
                        demoRuns.removeAll { it.id == id }
                        console.ingest(TimeFormat.demoFin(runMs / 1000.0))
                        publish()
                        saveRace()
                    }
                    demoRuns += DemoRun(id, job)
                }
                Cmd.reset -> {
                    cancelDemo()
                    console.ingest("Ok")
                }
                Cmd.dnf -> {
                    demoRuns.removeFirstOrNull()?.job?.cancel()
                    console.ingest("DNF")
                }
                Cmd.battery -> console.ingest("Vbat= 3.92")
                Cmd.version -> console.ingest("ver=3.3")
                Cmd.query -> console.ingest("z: !=0001_i=1-2_ver=3.3_b=0_Vbat=3.92_n=0_p=6_o=1_h=2_f=0_a=h")
                else -> if (cmd.startsWith("@")) console.ingest("@err в демо-режиме моста нет") else console.ingest("Ok")
            }
            publish()
            saveRace()
        }
    }

    private fun cancelDemo() {
        demoRuns.forEach { it.job.cancel() }
        demoRuns.clear()
    }

    /** Демо-финиш сам приходит через 25–45 с. Кнопка судьи отменяет заезд с тем же местом в очереди. */
    private fun cancelDemoAt(bib: Int) {
        val index = console.course.indexOfFirst { it.bib == bib }
        if (index in demoRuns.indices) demoRuns.removeAt(index).job.cancel()
    }

    private fun scheduleIdleReset() {
        resetJob?.cancel()
        if (console.course.isNotEmpty() || console.variant == RaceVariant.TURN || console.demo) return
        if (!console.resetAllowed()) return
        resetJob = viewModelScope.launch {
            delay(5_500)
            if (console.course.isEmpty() && console.variant != RaceVariant.TURN && !console.demo) send(Cmd.reset)
        }
    }

    private fun lineEnding(): LineEnding = LineEnding.fromStored(prefs.getString("ending", LineEnding.CRLF.name))

    private fun publish() {
        console.refreshUndo()
        val cfg = console.sensorConfig
        val sensorLine = buildString {
            if (cfg != null) {
                append(cfg.roleTitle)
                cfg.idText?.let { append(" · ").append(it) }
                cfg.version?.let { append(" · v").append(it) }
                cfg.battery?.let { append(" · ").append("%.2f В".format(it)) }
                TimerModeTitle(cfg.mode)?.let { append(" · ").append(it) }
            }
        }
        val host = prefs.getString("host", DEFAULT_HOST).orEmpty().ifEmpty { DEFAULT_HOST }
        state.value = UiState(
            linkTitle = when {
                console.demo -> "Демо-режим"
                phase == "ready" && link.ready -> "Подключено: $BRIDGE_NAME"
                phase == "connecting" -> "Подключение к $BRIDGE_NAME…"
                else -> "Не подключено"
            },
            bridgeTitle = if (console.demo) "Демо: ответы датчика имитируются" else console.bridgeState.title,
            sensorLine = sensorLine,
            battery = console.bridgeBattery?.text,
            batteryLow = console.bridgeBattery?.isLow == true,
            course = console.course.toList(),
            results = console.results.toList(),
            entry = entry,
            variant = console.variant,
            demo = console.demo,
            canSend = console.canSendToSensor(),
            linkReady = link.ready || console.demo,
            undoText = console.undoText,
            banner = console.banner,
            warning = console.warning,
            log = console.log.toList().asReversed(),
            devices = console.devices.map { "${it.name}  ${it.mac}  ${it.rssi}" },
            foundBridges = bridges.keys.toList(),
            scanningSensors = console.scanning,
            hostText = host,
            password = passwordDraft,
            settings = console.settings,
            lineEnding = lineEnding(),
            wifiInfo = console.wifiInfo,
            radio = console.radioText,
            authFailed = console.authFailed,
            observer = console.observer,
            overrideBib = state.value.overrideBib,
            dnfBib = state.value.dnfBib,
            nextFinisher = console.nextFinisher(),
            role = console.role,
            queue = roster.queue(),
            queueNext = roster.nextBib(console.course.map { it.bib }.toSet()),
            shownBib = armedBib(),
            shownName = roster.athlete(armedBib())?.name?.ifBlank { null },
            readiness = readinessNow(),
            blockers = if (readinessBlocked()) currentBlockers() else emptyList(),
            readinessOpen = readinessOpen,
            pultBlocked = console.role == PhoneRole.START && console.pultOwnsStarts() && !pultOverride,
            pultLine = console.pult.courseLabel(),
            radioBusy = radioBusy,
            serviceLocked = console.pultOwnsStarts() || console.role == PhoneRole.WATCH,
            editAsk = editors.pendingName,
            editRight = editRight,
            athletes = roster.master.toList(),
            todayBibs = roster.today.map { it.bib }.toSet(),
            draftBib = draftBib,
            draftLast = draftLast,
            draftFirst = draftFirst,
            draftYear = draftYear,
            draftGender = draftGender,
        )
    }

    private fun armedBib(): Int {
        if (entry.isNotEmpty()) return entry.toIntOrNull() ?: 0
        return roster.nextBib(console.course.map { it.bib }.toSet()) ?: 0
    }

    private fun readinessNow(): List<ReadinessCheck> = Readiness.checks(
        ReadinessInput(
            phase = when {
                console.demo -> "demo"
                phase == "ready" && (link.ready || console.demo) -> "ready"
                phase == "connecting" -> "connecting"
                else -> "off"
            },
            linkName = BRIDGE_NAME,
            authFailed = console.authFailed,
            bridgeKnown = console.bridgeState !is ru.fotofinish.splittime.protocol.BridgeSensorState.Unknown,
            bridgeConnected = console.bridgeState.isConnected,
            bridgeTarget = console.bridgeState.targetOrNull,
            sensor = console.sensorConfig,
            variant = console.variant,
            courseEmpty = console.course.isEmpty(),
            canSend = console.canSendToSensor(),
            watching = console.role == PhoneRole.WATCH,
            pultOwns = console.pultOwnsStarts(),
            boardSetting = console.settings.board,
            radio = radio,
            startMac = console.startMac,
            finishMac = console.finishMac,
            sensorVolts = console.sensorBattery,
        ),
    )

    private fun currentBlockers(): List<ReadinessCheck> {
        if (console.demo || console.role != PhoneRole.START || !console.canSendToSensor()) return emptyList()
        return Readiness.startBlockers(readinessNow())
    }

    private fun readinessBlocked(): Boolean {
        val ids = currentBlockers().map { it.id }.toSet()
        return ids.isNotEmpty() && !startOverride.containsAll(ids)
    }

    private fun TimerModeTitle(raw: Int?): String? = when (raw) {
        0 -> "Classic"
        1 -> "Shuttle"
        2 -> "Short track"
        3 -> "Parallel"
        4 -> "Turn"
        else -> null
    }

    private fun load() {
        console.variant = RaceVariant.fromStored(prefs.getString("variant", null))
        console.password = prefs.getString("password", "").orEmpty()
        passwordDraft = console.password
        console.rejectedPassword = prefs.getString("rejected", null)
        console.settings = SensorSettings(
            group = prefs.getInt("group", 1),
            sensorNum = prefs.getInt("sensorNum", 1),
            sensorTotal = prefs.getInt("sensorTotal", 2),
            auto = prefs.getBoolean("auto", false),
            external = prefs.getInt("external", 1),
            contactsOpen = prefs.getBoolean("contacts", true),
            board = prefs.getInt("board", 0),
            segments = prefs.getInt("segments", 2),
            displayTime = prefs.getInt("display", 6),
            splits = prefs.getBoolean("splits", false),
        )
        userDisconnected = prefs.getBoolean("userOff", false)
        console.role = PhoneRole.fromStored(prefs.getString("s.role", null))
        console.startMac = prefs.getString("bridge.startMac", null)
        console.finishMac = prefs.getString("bridge.finishMac", null)
        accessKey = prefs.getString("live.key", null) ?: EditorAccess.makeAccess().also {
            prefs.edit().putString("live.key", it).apply()
        }
        editorKey = prefs.getString("editor.key", null)?.takeIf { EditorAccess.isValid(it) }
            ?: EditorAccess.makeKey().also { prefs.edit().putString("editor.key", it).apply() }
        prefs.getString("live.editors", null)?.let { raw ->
            runCatching { gson.fromJson(raw, EditorSave::class.java) }.getOrNull()?.allowed?.let { editors.allowed.putAll(it) }
        }
        if (rosterFile.exists()) {
            runCatching { gson.fromJson(rosterFile.readText(), StoredRoster::class.java) }.getOrNull()?.let { stored ->
                roster.master += stored.master
                roster.today += stored.today
                roster.order = stored.order
            }
        }
        console.announceShare = EditServer.shareUrl(accessKey)
        if (raceFile.exists()) {
            runCatching { gson.fromJson(raceFile.readText(), PersistedRace::class.java) }
                .getOrNull()
                ?.let { console.importRace(it) }
        }
    }

    private fun savePrefs() {
        prefs.edit()
            .putString("variant", console.variant.storage)
            .putString("password", console.password)
            .putString("rejected", console.rejectedPassword)
            .putBoolean("userOff", userDisconnected)
            .putInt("group", console.settings.group)
            .putInt("sensorNum", console.settings.sensorNum)
            .putInt("sensorTotal", console.settings.sensorTotal)
            .putBoolean("auto", console.settings.auto)
            .putInt("external", console.settings.external)
            .putBoolean("contacts", console.settings.contactsOpen)
            .putInt("board", console.settings.board)
            .putInt("segments", console.settings.segments)
            .putInt("display", console.settings.displayTime)
            .putBoolean("splits", console.settings.splits)
            .putString("s.role", console.role.storage)
            .putString("bridge.startMac", console.startMac)
            .putString("bridge.finishMac", console.finishMac)
            .putString("live.editors", gson.toJson(EditorSave(editors.allowed.toMap())))
            .apply()
    }

    private fun saveRoster() {
        runCatching {
            rosterFile.writeText(gson.toJson(StoredRoster(roster.master.toList(), roster.today.toList(), roster.order)))
        }
    }

    private fun saveRace() {
        runCatching { raceFile.writeText(gson.toJson(console.exportRace())) }
    }

    fun setRole(role: PhoneRole) {
        console.role = role
        if (role == PhoneRole.START) runCatching { editServer.start() }
        if (role == PhoneRole.FINISH) maybeAskHello()
        savePrefs()
        publish()
    }

    fun setToday(bib: Int, on: Boolean) {
        roster.setToday(bib, on)
        saveRoster()
        publish()
    }

    fun setDraft(bib: String? = null, last: String? = null, first: String? = null, year: String? = null, gender: String? = null) {
        if (bib != null) draftBib = bib.filter { it.isDigit() }.take(3)
        if (last != null) draftLast = last
        if (first != null) draftFirst = first
        if (year != null) draftYear = year.filter { it.isDigit() }.take(4)
        if (gender != null) draftGender = gender
        publish()
    }

    fun addAthlete() {
        val gender = Gender.parse(draftGender) ?: Gender.MALE
        val ok = roster.upsert(
            Athlete(
                bib = draftBib.toIntOrNull() ?: 0,
                lastName = draftLast,
                firstName = draftFirst,
                birthYear = draftYear.toIntOrNull() ?: 0,
                gender = gender,
            ),
        )
        if (!ok) {
            console.banner = "Нужны номер 1–998 (не 999), фамилия, имя и год рождения."
        } else {
            draftBib = ""
            draftLast = ""
            draftFirst = ""
            draftYear = ""
        }
        saveRoster()
        publish()
    }

    fun importAthletes(text: String) {
        val (list, skipped) = TodayRoster.parse(text)
        list.forEach { roster.upsert(it) }
        console.banner = "В список на сегодня: ${list.size}" + if (skipped > 0) ", строк без обязательных полей: $skipped" else ""
        saveRoster()
        publish()
    }

    fun openReadiness(open: Boolean) {
        readinessOpen = open
        if (open) refreshReadiness() else publish()
    }

    fun refreshReadiness() {
        if (!console.demo && (link.ready || console.demo)) {
            sendSequence(listOf("@status", "@bat", "@loginfo", "@pult", "@pult R", Cmd.query, Cmd.battery), 350)
        }
        publish()
    }

    fun readinessAction(check: ReadinessCheck) {
        when (check.id) {
            "link" -> if (console.demo) setDemo(false) else connect()
            "sensor-link" -> sendCommand("@connect ${console.bridgeState.targetOrNull ?: "HC-06"}")
            "sensor-roles" -> if (console.course.isEmpty() && console.resetAllowed()) {
                val total = maxOf(2, console.sensorConfig?.total ?: 2)
                sendSequence(listOf(Cmd.sensorId(1, total), Cmd.query), 1000)
            }
            "sensor" -> if (check.action?.startsWith("Включить") == true) applyMode() else sendSequence(listOf(Cmd.query, Cmd.battery))
            "scoreboard" -> if (console.course.isEmpty() && console.resetAllowed()) sendCommand(Cmd.board(console.settings.board))
            "radio" -> runRadioCheck()
        }
        publish()
    }

    fun runRadioCheck() {
        if (radio is RadioCheck.Running || console.course.isNotEmpty() || console.pultOwnsStarts() || !console.canSendToSensor()) return
        radioSamples.clear()
        radioLines = 0
        radio = RadioCheck.Running
        radioBusy = true
        publish()
        if (console.demo) {
            radioJob?.cancel()
            radioJob = viewModelScope.launch {
                delay(1_000)
                radio = RadioCheck.Done("Связь хорошая (-88 дБм)", ru.fotofinish.splittime.protocol.RadioLevel.GOOD)
                radioBusy = false
                publish()
            }
            return
        }
        send(Cmd.radio)
        radioJob?.cancel()
        radioJob = viewModelScope.launch {
            delay(13_000)
            if (radio !is RadioCheck.Running) return@launch
            val verdict = Readiness.radioVerdict(radioSamples, radioLines)
            radio = RadioCheck.Done(verdict.first, verdict.second)
            if (console.course.isEmpty() && console.resetAllowed()) send(Cmd.reset)
            delay(2_000)
            radioBusy = false
            publish()
        }
    }

    fun overrideBlockers() {
        startOverride = currentBlockers().map { it.id }.toHashSet()
        publish()
    }

    fun overridePult() {
        pultOverride = true
        publish()
    }

    fun answerEdit(allow: Boolean) {
        editors.answer(allow, System.currentTimeMillis())
        savePrefs()
        publish()
    }

    private fun maybeAutoRadio() {
        val cfg = console.sensorConfig ?: return
        if (radio !is RadioCheck.Idle && System.currentTimeMillis() - radioAutoAt < 1_800_000) return
        if (cfg.number != 1 || (cfg.total ?: 0) < 2) return
        if (console.course.isNotEmpty() || console.pultOwnsStarts() || !console.canSendToSensor() || console.demo) return
        radioAutoAt = System.currentTimeMillis()
        runRadioCheck()
    }

    private fun maybeAskHello() {
        if (console.role != PhoneRole.FINISH) return
        val session = console.sharedSession ?: return
        if (helloJob?.isActive == true) return
        helloJob = viewModelScope.launch {
            repeat(40) {
                val reply = deliver(FinishEdit(action = "hello", by = editorName(), editor = editorKey), session)
                editRight = when (reply) {
                    "ok" -> "applied"
                    "wait" -> "waiting"
                    "denied" -> "denied"
                    else -> null
                }
                publish()
                if (reply != "wait") return@launch
                delay(3_000)
            }
        }
    }

    private fun finishEditsRemotely(): Boolean =
        console.role == PhoneRole.FINISH && console.observer && console.sharedSession != null

    private fun postEdit(edit: FinishEdit) {
        val session = console.sharedSession
        if (session == null) {
            console.banner = "Правки уходят только по сети моста, рядом со стартом"
            publish()
            return
        }
        if (editRight != "applied") {
            console.banner = "Правка не принята: на стартовом телефоне ещё не нажали «Разрешить». После разрешения повторите правку."
            maybeAskHello()
            publish()
            return
        }
        viewModelScope.launch {
            val reply = deliver(edit.copy(editor = editorKey, by = editorName()), session)
            console.banner = when (reply) {
                "ok" -> null
                "wait" -> "Правка не принята: на стартовом телефоне ещё не нажали «Разрешить». После разрешения повторите правку."
                "denied" -> "Правка не принята: стартовый телефон не разрешил правки с этого телефона."
                else -> "Правка не дошла до стартового телефона — повторите"
            }
            if (reply == "denied") editRight = "denied"
            publish()
        }
    }

    private fun deliver(edit: FinishEdit, session: String): String {
        val url = LiveEdit.editUrl(session) ?: return "fail"
        return runCatching {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 4_000
            conn.readTimeout = 4_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            val body = gson.toJson(edit.copy(editor = edit.editor ?: editorKey))
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            val text = (if (code >= 400) conn.errorStream else conn.inputStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            when {
                code == 200 -> "ok"
                text == "wait" -> "wait"
                text == "denied" -> "denied"
                else -> "fail"
            }
        }.getOrDefault("fail")
    }

    private fun onEditRequest(raw: String): String = onMain {
        val reply = LiveEdit.respond(raw, accessKey, editors, System.currentTimeMillis()) { edit ->
            console.remoteCommands = emptyList()
            val ok = console.applyRemoteEdit(edit)
            if (ok) {
                sendSequence(console.remoteCommands)
                saveRace()
                publish()
            }
            ok
        }
        if (editors.pendingName != null) {
            savePrefs()
            publish()
        }
        reply
    }

    private fun onMain(block: () -> String): String {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = CountDownLatch(1)
        var reply = LiveEdit.http(400, "bad edit")
        Handler(Looper.getMainLooper()).post {
            reply = block()
            latch.countDown()
        }
        latch.await(4, TimeUnit.SECONDS)
        return reply
    }

    private fun editorName(): String {
        val place = when (console.role) {
            PhoneRole.START -> "Старт"
            PhoneRole.FINISH -> "Финиш"
            PhoneRole.WATCH -> "Наблюдатель"
        }
        return "$place · Android"
    }

    private fun disturbsPult(command: String): Boolean {
        val c = command.trim().lowercase()
        return c == "#c" || c == "#t" || c == "#l" || c.startsWith("#n")
    }

    override fun onCleared() {
        finder.stop()
        link.disconnect()
        editServer.stop()
        super.onCleared()
    }
}

private data class EditorSave(val allowed: Map<String, String> = emptyMap())

/** Пауза до границы секунды, не короче 4 с после даты — как iOS `Cmd` / `clockTimeDelay`. */
fun Cmd.clockTimeDelay(nowMs: Long): Long {
    val pause = 4_000L
    val target = ((nowMs + pause + 999) / 1000) * 1000
    return (target - nowMs).coerceAtLeast(pause)
}

fun externalTitle(code: Int): String = ExternalSensor.options.firstOrNull { it.first == code }?.second ?: "код $code"
