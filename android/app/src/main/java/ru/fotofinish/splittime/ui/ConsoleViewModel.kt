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
import ru.fotofinish.splittime.protocol.BRIDGE_NAME
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.DEFAULT_HOST
import ru.fotofinish.splittime.protocol.ExternalSensor
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LineEnding
import ru.fotofinish.splittime.protocol.LineSplitter
import ru.fotofinish.splittime.protocol.PersistedRace
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.SensorSettings
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.StartOutcome
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.parseBridgeAddress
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
)

class ConsoleViewModel(app: Application) : AndroidViewModel(app) {
    val console = JudgeConsole()
    private val link = BridgeLink(viewModelScope)
    private val splitter = LineSplitter()
    private val finder = BridgeFinder(app)
    private val prefs = app.getSharedPreferences("splittime", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val raceFile = File(app.filesDir, "race.json")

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

    fun start(force: Boolean = false) {
        val bib = entry.toIntOrNull() ?: 0
        when (val outcome = console.planStart(bib, force)) {
            is StartOutcome.Rejected -> console.banner = outcome.reason
            is StartOutcome.NeedOverride -> {
                publish()
                state.value = state.value.copy(overrideBib = outcome.runningBib)
                return
            }
            is StartOutcome.Send -> {
                entry = ""
                sendSequence(outcome.commands)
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
        if (console.demo) cancelDemoAt(bib)
        val cmds = console.didNotStart(bib)
        sendSequence(cmds)
        scheduleIdleReset()
        publish()
        saveRace()
    }

    fun manualFinish(bib: Int) {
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
        resetJob?.cancel()
        val cmds = console.clearCourse()
        sendSequence(cmds)
        if (console.demo) cancelDemo()
        publish()
        saveRace()
    }

    fun sendCommand(command: String) {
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
        if (console.course.isNotEmpty()) {
            console.banner = "Время на датчик не ставлю: идёт забег"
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
            if (body != "time" && !body.startsWith("diag") && body != "operator" && body != "observer") {
                console.password = pendingSetPass!!
                console.rejectedPassword = null
                passwordDraft = console.password
                pendingSetPass = null
                savePrefs()
            }
        }
        val follow = console.ingest(line, burst)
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
        if (!console.canSendToSensor() && !console.demo) return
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
        )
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
            .apply()
    }

    private fun saveRace() {
        runCatching { raceFile.writeText(gson.toJson(console.exportRace())) }
    }

    override fun onCleared() {
        finder.stop()
        link.disconnect()
        super.onCleared()
    }
}

/** Пауза до границы секунды, не короче 4 с после даты — как iOS `Cmd` / `clockTimeDelay`. */
fun Cmd.clockTimeDelay(nowMs: Long): Long {
    val pause = 4_000L
    val target = ((nowMs + pause + 999) / 1000) * 1000
    return (target - nowMs).coerceAtLeast(pause)
}

fun externalTitle(code: Int): String = ExternalSensor.options.firstOrNull { it.first == code }?.second ?: "код $code"
