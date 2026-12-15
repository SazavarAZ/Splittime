package ru.fotofinish.splittime.ui

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.fotofinish.splittime.link.BleUart
import ru.fotofinish.splittime.link.BridgeFinder
import ru.fotofinish.splittime.link.BridgeLink
import ru.fotofinish.splittime.link.EditServer
import ru.fotofinish.splittime.link.PrefsDelayStore
import ru.fotofinish.splittime.R
import ru.fotofinish.splittime.protocol.AthleteBenchmark
import ru.fotofinish.splittime.protocol.AthleteGoals
import ru.fotofinish.splittime.protocol.PngRgb
import ru.fotofinish.splittime.protocol.TeamLogo
import ru.fotofinish.splittime.protocol.TrainingBounds
import ru.fotofinish.splittime.protocol.TrainingLog
import ru.fotofinish.splittime.protocol.Announcer
import ru.fotofinish.splittime.protocol.CrashReports
import ru.fotofinish.splittime.protocol.HandFinish
import ru.fotofinish.splittime.protocol.LiveBoard
import ru.fotofinish.splittime.protocol.ReceiptRibbon
import ru.fotofinish.splittime.protocol.StartInterval
import ru.fotofinish.splittime.protocol.YandexDiskApi
import ru.fotofinish.splittime.protocol.BleLink
import ru.fotofinish.splittime.protocol.Bracket
import ru.fotofinish.splittime.protocol.KnockoutFormat
import ru.fotofinish.splittime.protocol.Athlete
import ru.fotofinish.splittime.protocol.AthleteForm
import ru.fotofinish.splittime.protocol.BatteryForecast
import ru.fotofinish.splittime.protocol.BridgePassword
import ru.fotofinish.splittime.protocol.BuiltinRoster
import ru.fotofinish.splittime.protocol.BRIDGE_NAME
import ru.fotofinish.splittime.protocol.CheckState
import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.IdleTraining
import ru.fotofinish.splittime.protocol.LinkWatch
import ru.fotofinish.splittime.protocol.Competition
import ru.fotofinish.splittime.protocol.CompetitionRules
import ru.fotofinish.splittime.protocol.DEFAULT_HOST
import ru.fotofinish.splittime.protocol.DemoFinish
import ru.fotofinish.splittime.protocol.DemoSensor
import ru.fotofinish.splittime.protocol.QueueAdvance
import ru.fotofinish.splittime.protocol.EditorAccess
import ru.fotofinish.splittime.protocol.ExternalSensor
import ru.fotofinish.splittime.protocol.FederationProtocol
import ru.fotofinish.splittime.protocol.FirstRun
import ru.fotofinish.splittime.protocol.FinishEdit
import ru.fotofinish.splittime.protocol.FisTime
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.GoalSave
import ru.fotofinish.splittime.protocol.HeatEntry
import ru.fotofinish.splittime.protocol.HeatOutcome
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LivePage
import ru.fotofinish.splittime.protocol.LinkStrip
import ru.fotofinish.splittime.protocol.LineEnding
import ru.fotofinish.splittime.protocol.LineSplitter
import ru.fotofinish.splittime.protocol.LiveEdit
import ru.fotofinish.splittime.protocol.OperatorGate
import ru.fotofinish.splittime.protocol.RunComparison
import ru.fotofinish.splittime.protocol.PersistedRace
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.ProtocolTable
import ru.fotofinish.splittime.protocol.SessionCodes
import ru.fotofinish.splittime.protocol.StartList
import ru.fotofinish.splittime.protocol.TwoCoursesMerge
import ru.fotofinish.splittime.protocol.WeatherNow
import ru.fotofinish.splittime.protocol.SensorSetup
import ru.fotofinish.splittime.protocol.ProtocolEntry
import ru.fotofinish.splittime.protocol.ProtocolPdf
import ru.fotofinish.splittime.protocol.ScoreboardJob
import ru.fotofinish.splittime.protocol.ScoreboardPlace
import ru.fotofinish.splittime.protocol.PultCommands
import ru.fotofinish.splittime.protocol.RaceVariant
import ru.fotofinish.splittime.protocol.RadioCheck
import ru.fotofinish.splittime.protocol.Readiness
import ru.fotofinish.splittime.protocol.ReadinessCheck
import ru.fotofinish.splittime.protocol.ReadinessInput
import ru.fotofinish.splittime.protocol.S3Signer
import ru.fotofinish.splittime.protocol.SensorAddresses
import ru.fotofinish.splittime.protocol.SensorReply
import ru.fotofinish.splittime.protocol.SensorSettings
import ru.fotofinish.splittime.protocol.SensorSwapJob
import ru.fotofinish.splittime.protocol.SessionPage
import ru.fotofinish.splittime.protocol.Starter
import ru.fotofinish.splittime.protocol.StartBib
import ru.fotofinish.splittime.protocol.StartOutcome
import ru.fotofinish.splittime.protocol.StoredRoster
import ru.fotofinish.splittime.protocol.TelegramText
import ru.fotofinish.splittime.protocol.TimeFormat
import ru.fotofinish.splittime.protocol.TodayRoster
import ru.fotofinish.splittime.protocol.TrainingWorkbook
import ru.fotofinish.splittime.protocol.TrialRun
import ru.fotofinish.splittime.protocol.VolumeStart
import ru.fotofinish.splittime.protocol.Windows1251
import ru.fotofinish.splittime.protocol.parseBridgeAddress
import ru.fotofinish.splittime.protocol.pultVersionAtLeast
import ru.fotofinish.splittime.link.BridgeKeepAlive
import ru.fotofinish.splittime.link.WifiHold
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.BatteryManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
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

/** Ответ датчика на служебную команду, как BLEManager.SensorAnswer на iPhone. */
data class SensorAnswer(val command: String, val text: String, val isError: Boolean, val at: Long)

/** Всё, что показывает экран «Датчик» (ConnectView) и терминал. Отдельно от UiState: там предел числа полей. */
data class LinkPage(
    val wifi: Boolean = true,
    val phase: String = "off",
    val name: String = "",
    /** На том конце мост, а не датчик напрямую. */
    val isBridge: Boolean = true,
    val bleDevices: List<BleUart.Found> = emptyList(),
    val bleScanning: Boolean = false,
    val bleLast: String? = null,
    val bridge: ru.fotofinish.splittime.protocol.BridgeSensorState = ru.fotofinish.splittime.protocol.BridgeSensorState.Unknown,
    val devices: List<ru.fotofinish.splittime.protocol.BridgeDevice> = emptyList(),
    val logKnown: Boolean = false,
    val logLast: Int = 0,
    val logUsed: Int = 0,
    val logTotal: Int = 0,
    val logReceived: Int = 0,
    val logImported: Int = 0,
    val logTimes: List<Long> = emptyList(),
) {
    val ready: Boolean get() = phase == "ready"
}

data class UiState(
    val link: LinkPage = LinkPage(),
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
    val trialText: String = "",
    val trialBlock: String = "",
    val trialRunningAt: Long? = null,
    val trialArmTitle: String = "",
    val trialCanArm: Boolean = false,
    val trialCanCancel: Boolean = false,
    val trialDemoFinish: Boolean = false,
    val lanes: List<String> = emptyList(),
    val competitionLine: String = "",
    val competitionName: String = "",
    val competitionAttempts: Int = 2,
    val nextAttemptBody: String = "",
    val standings: String = "",
    val operatorAsk: String? = null,
    val federation: String? = null,
    val voiceOn: Boolean = false,
    val pultOnline: Boolean = false,
    val pultQueue: String = "",
    val bracketText: String = "",
    val goalLine: String = "",
    val benchmarkLine: String = "",
    val benchmarkChoices: List<BenchmarkChoice> = emptyList(),
    val trainingOpen: Boolean = false,
    val heat: HeatDraft? = null,
    val logoCustom: Boolean = false,
    val logoFailed: Boolean = false,
    val logoStamp: Int = 0,
    val summary: ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page? = null,
    val shareUrl: String = "",
    val gloves: Boolean = false,
    val finishVideo: Boolean = true,
    val pultSeen: Boolean = false,
    val appearance: String = "dark",
    val volumeKeys: Boolean = false,
    val finishSound: Boolean = true,
    val finishVibration: Boolean = true,
    val intervalLine: String = "",
    val intervalTone: String = "",
    val diskSignedIn: Boolean = false,
    val diskMessage: String = "",
    val diskClient: String = "",
    val crashReports: Boolean = true,
    val crashTestSent: Boolean = false,
    val voiceCall: Boolean = true,
    val intervalBeeps: Boolean = true,
    val liveBoard: Boolean = true,
    val laneIds: List<Int> = emptyList(),
    val bibIntervals: List<String> = emptyList(),
    val pultInterval: Int = 10,
    val clockPhase: String = "notSet",
    val clockBusy: Boolean = false,
    val journalPending: Int = 0,
    val journalSyncing: Boolean = false,
    val bridgePhones: Int = 1,
    val gateArmed: Boolean = false,
    val strayBibs: List<Int> = emptyList(),
    val sensorSwitching: Boolean = false,
    val protocolSaveFailed: Boolean = false,
    val sensorIdMissing: Boolean = false,
    val pultFirmware: String? = null,
    val pultBattery: String? = null,
    val autoReconnect: Boolean = true,
    val trainingStarted: Long? = null,
    val competitionNext: Int? = null,
    val startRefused: Int? = null,
    val undoUntil: Long = 0,
    val allOnFinish: Boolean = false,
    val lanOn: Boolean = true,
    val localUrl: String = "",
    val autoEndedAt: Long = 0,
    val backupDue: Boolean = false,
    val laneTimes: List<String> = emptyList(),
    val laneBibs: List<Int> = emptyList(),
    val laneSeconds: List<Double?> = emptyList(),
    val pultRefusedAt: Long? = null,
    val sharedSession: String? = null,
    val competitionGroup: String = "",
    val competitionStartCount: Int = 0,
    val competitionFormat: String = "",
    val competitionRun: Int = 1,
    val competitionField: Int = 0,
    val competitionStartedCount: Int = 0,
    val competitionWaiting: List<Int> = emptyList(),
    val cloudOn: Boolean = false,
    val cloudReady: Boolean = false,
    val publicUrl: String = "",
    val trainingEnded: Long? = null,
    val rosterTitle: String = "На сегодня",
    val rosterSource: String = "today",
    val savedLists: ru.fotofinish.splittime.protocol.SavedLists = ru.fotofinish.splittime.protocol.SavedLists(),
    val activeAthletes: List<Athlete> = emptyList(),
    val pageOpens: Int = 0,
    val coachCode: String = "",
    val pultEvents: List<String> = emptyList(),
    val pultResults: List<String> = emptyList(),
    val pultOnCourse: String = "",
    val sensorMode: Int? = null,
    val sensorConfig: ru.fotofinish.splittime.protocol.SensorConfig? = null,
    val sensorAnswers: List<SensorAnswer> = emptyList(),
    val startMac: String = "",
    val finishMac: String = "",
    val bracketHeats: List<String> = emptyList(),
    val bracketSize: Int = 8,
    val sensorBatteryLine: String = "",
    val todayChecklist: List<Athlete> = emptyList(),
    val chargeCaption: String = "Заряд",
    val sensorCaption: String = "Датчик",
    val radioCaption: String = "Радио",
    val sensorVolts: Double? = null,
)

/** Текст для не-null поля экрана. Неинициализированное поле на JVM ещё null — в конструктор UiState его нельзя. */
internal fun screenText(value: String?): String = value ?: ""

/** Нерешённый заезд сетки, в который судья вписывает итог. */
data class HeatDraft(val id: String, val title: String, val bibs: List<Int>, val parallel: Boolean)

/** Строка выбора ориентира: 0 — «ровесник выберет приложение». */
data class BenchmarkChoice(val bib: Int, val label: String)

class ConsoleViewModel(app: Application) : AndroidViewModel(app) {
    // Выше init: publish() читает список уже при создании модели.
    private var sensorAnswers: List<SensorAnswer> = emptyList()
    private var connectName: String? = null
    private var answerTo: Pair<String, Long>? = null

    private val prefs = app.getSharedPreferences("splittime", Context.MODE_PRIVATE)
    private val trainings = TrainingLog(
        read = { prefs.getString("training.past", null) },
        write = { value ->
            prefs.edit().apply { if (value == null) remove("training.past") else putString("training.past", value) }.apply()
        },
    )
    private var logoFailed = false
    private var logoStamp = 0
    private var summaryPage: ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page? = null
    private val benchmarks = AthleteBenchmark(
        read = { prefs.getString("athlete.benchmark", null) },
        write = { value ->
            prefs.edit().apply { if (value == null) remove("athlete.benchmark") else putString("athlete.benchmark", value) }.apply()
        },
    )
    private val goals = AthleteGoals(
        read = { prefs.getString(it, null) },
        write = { key, value ->
            prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
        },
    )
    val console = JudgeConsole(delayStore = PrefsDelayStore(prefs))
    private val wifiHold = WifiHold(app) {
        viewModelScope.launch(Dispatchers.Main.immediate) { refreshWifiLink("телефон снова в сети Wi-Fi") }
    }
    private val link = BridgeLink(viewModelScope, bindWifi = true) { wifiHold.current() }
    private val ble = BleUart(app, onDevices = { viewModelScope.launch(Dispatchers.Main.immediate) { publish() } }) { event ->
        viewModelScope.launch(Dispatchers.Main.immediate) { onLink(event) }
    }
    private var transportWifi = true
    private val splitter = LineSplitter()
    private val finder = BridgeFinder(app)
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
    private var orderBeforeStart: List<Int>? = null
    private var nextBeforeStart: Int? = null
    private var passwordDraft = ""
    private var pendingSetPass: String? = null
    private var userDisconnected = false
    private var phase = "off"
    private var lastRx = 0L
    private var wifiConnectStarted = 0L
    private var expectClose = false
    private var pingJob: Job? = null
    private var probeJob: Job? = null
    private var retryJob: Job? = null
    private var tailJob: Job? = null
    private var resetJob: Job? = null
    private var handshakeJob: Job? = null
    private val demoRuns = ArrayList<DemoRun>()
    private var demoSerial = 0
    private val bridges = LinkedHashMap<String, BridgeFinder.Found>()
    private var radio: RadioCheck = RadioCheck.Idle
    private var radioBusy = false
    private var clockBusy = false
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
    private val forecast = BatteryForecast()
    private var voiceOn = false
    private var glovesOn = false
    private var finishVideoOn = true
    private var pultSeen = false
    private var volumeKeysOn = false
    private var finishSoundOn = true
    private var finishVibrationOn = true
    private var voiceCallOn = true
    private var intervalBeepsOn = true
    private var crashReportsOn = true
    private var liveBoardOn = true
    private var autoReconnect = true
    private var pageOpens = 0
    private var bracketSize = 8
    private var protocolSaveFailed = false
    private var modeBusyUntil = 0L
    private var crashTestSent = false
    private var diskMessage = ""

    internal fun clearDiskMessage() {
        diskMessage = ""
        publish()
    }
    private var intervalLine = ""
    private var intervalTone = ""
    private val crashGate = CrashReports.Gate()
    private var liveShown: String? = null
    private var intervalSecond: Int? = null
    private var intervalCalledFor: Long? = null
    private var tones: ToneGenerator? = null
    private var spokenId = 0L
    private var tts: TextToSpeech? = null
    private var federation: String? = null
    private var compName = "Слалом"
    /** До init: publish() в конструкторе читает эти поля. Объявление ниже init оставляет String равным null. */
    private var bracketText = ""
    private var bracket: Bracket? = null

    private data class DemoRun(val id: Long, val job: Job, val startedAt: Long)

    init {
        console.nameOf = { bib -> roster.athlete(bib)?.name?.takeIf { it.isNotBlank() } }
        load()
        link.listener = { event ->
            viewModelScope.launch(Dispatchers.Main.immediate) { onLink(event) }
        }
        wifiConnectStarted = System.currentTimeMillis()
        wifiHold.start()
        if (!userDisconnected && !console.demo) {
            viewModelScope.launch {
                delay(500)
                if (!userDisconnected && !console.demo) connect()
            }
        }
        if (console.role == PhoneRole.START) {
            runCatching { editServer.start() }
        }
        runCatching {
            getApplication<Application>().startForegroundService(Intent(getApplication(), BridgeKeepAlive::class.java))
        }
        publish()
        watchInterval()
    }

    fun connect() {
        if (prefs.getString("linkKind", "wifi") == "ble") connectBle() else connectWifi()
    }

    fun connectWifi(quiet: Boolean = false) {
        transportWifi = true
        ble.close()
        prefs.edit().putString("linkKind", "wifi").apply()
        userDisconnected = false
        phase = "connecting"
        wifiConnectStarted = System.currentTimeMillis()
        console.demo = false
        cancelDemo()
        val (host, port) = parseBridgeAddress(prefs.getString("host", DEFAULT_HOST).orEmpty())
        if (!quiet) state.value = state.value.copy(
            linkTitle = "Подключение к $BRIDGE_NAME…",
            demo = false,
            link = state.value.link.copy(wifi = true, phase = "connecting", name = BRIDGE_NAME),
        )
        retryJob?.cancel()
        probeJob?.cancel()
        link.connect(host, port)
        savePrefs()
    }

    /**
     * Как iOS `refreshWiFiLink`: возврат в приложение или появление Wi-Fi.
     * Мёртвый сокет поднимается сразу, живой — после `@ping` без ответа.
     */
    fun refreshWifiLink(reason: String) {
        if (!transportWifi || userDisconnected || console.demo) return
        if (!link.ready) {
            if (LinkWatch.restartIfDown(ready = false, connectAgeMs = System.currentTimeMillis() - wifiConnectStarted)) {
                connectWifi(quiet = true)
            }
            return
        }
        val asked = System.currentTimeMillis()
        link.send("@ping\r\n".toByteArray())
        probeJob?.cancel()
        val wait = LinkWatch.probeWaitMs(console.bridgeState.isConnected)
        probeJob = viewModelScope.launch {
            delay(wait)
            if (!LinkWatch.probeUnanswered(lastRx, asked)) return@launch
            if (!transportWifi || userDisconnected || console.demo || !link.ready) return@launch
            console.banner = "Мост не ответил ($reason) — подключаюсь заново"
            publish()
            connectWifi(quiet = true)
        }
    }

    fun connectBle() {
        transportWifi = false
        link.disconnect()
        prefs.edit().putString("linkKind", "ble").apply()
        userDisconnected = false
        phase = "connecting"
        console.demo = false
        cancelDemo()
        state.value = state.value.copy(linkTitle = "Поиск Bluetooth…", demo = false)
        retryJob?.cancel()
        connectName = null
        ble.scan(prefs.getString("ble.last", null))
        publish()
    }

    /** Переключатель Bluetooth / Wi-Fi: рвёт прежнюю связь и ждёт выбора устройства или «Подключиться». */
    fun chooseLink(wifi: Boolean) {
        if (wifi == transportWifi) return
        if (console.demo) setDemo(false)
        disconnect()
        transportWifi = wifi
        prefs.edit().putString("linkKind", if (wifi) "wifi" else "ble").apply()
        publish()
    }

    fun bluetoothOn(): Boolean = ble.enabled
    fun bluetoothSupported(): Boolean = ble.supported

    fun discoverBle() {
        if (transportWifi || ble.ready || phase == "connecting" || !ble.enabled) return
        ble.discover()
        publish()
    }

    fun stopDiscoverBle() {
        if (!transportWifi && ble.scanning && phase == "off") ble.close()
    }

    /** Нажатие на устройство в списке «Найденные устройства». */
    fun connectBleDevice(address: String, name: String?) {
        transportWifi = false
        link.disconnect()
        prefs.edit().putString("linkKind", "ble").putString("ble.last", address).apply()
        userDisconnected = false
        console.demo = false
        cancelDemo()
        retryJob?.cancel()
        phase = "connecting"
        connectName = name
        ble.connectTo(address)
        publish()
    }

    fun forgetDevice() {
        prefs.edit().remove("ble.last").apply()
        disconnect()
    }

    fun clearBridgeJournal() {
        send("@logclear")
        viewModelScope.launch {
            delay(600)
            send("@loginfo")
        }
    }

    private fun transportReady() = if (transportWifi) link.ready else ble.ready

    private fun transportSend(bytes: ByteArray) {
        if (transportWifi) link.send(bytes) else ble.send(bytes)
    }

    fun disconnect() {
        userDisconnected = true
        phase = "off"
        retryJob?.cancel()
        pingJob?.cancel()
        probeJob?.cancel()
        handshakeJob?.cancel()
        link.disconnect()
        ble.close()
        console.onLinkLost()
        publish()
        savePrefs()
    }

    fun setDemo(on: Boolean) {
        console.demo = on
        if (on) {
            userDisconnected = true
            phase = "off"
            handshakeJob?.cancel()
            radioJob?.cancel()
            radioBusy = false
            link.disconnect()
            ble.close()
            pingJob?.cancel()
            probeJob?.cancel()
            retryJob?.cancel()
            console.onLinkLost()
            console.observer = false
            if (console.clockPhase == "sending") {
                console.clockPhase = "notSet"
                console.clockSync = "idle"
            }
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
        val now = System.currentTimeMillis()
        if (!force && (now < modeBusyUntil || console.commandsInFlight(now))) {
            console.banner = "Датчик ещё меняет режим — несколько секунд."
            publish()
            return
        }
        if (!force && !transportReady() && !console.demo) {
            console.banner = "Пока нельзя стартовать: нет связи с датчиком"
            publish()
            return
        }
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
                orderBeforeStart = roster.order
                nextBeforeStart = storedNextBib()
                val advanced = QueueAdvance.afterStart(roster, bib)
                prefs.edit().putInt("race.nextBib", advanced).apply()
                saveRoster()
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
        if (cmds.none { it == Cmd.reset }) scheduleIdleReset()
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
        if (cmds.none { it == Cmd.reset }) scheduleIdleReset()
        publish()
        saveRace()
    }

    fun manualFinish(bib: Int) {
        if (HandFinish.commands(console.role, console.observer, emptyList()) == null) return
        if (console.demo) {
            finishDemoOnCourse(bib)
            return
        }
        val recorded = console.manualFinish(bib)
        val cmds = HandFinish.commands(console.role, console.observer, recorded) ?: return
        if (console.observer) {
            console.banner = "Финиш записан на этом телефоне. В обмене телефонов отдельного финиша нет, на датчик команда не уходит."
        } else {
            if (console.demo) cmds.forEach { demoRespond(it) } else sendSequence(cmds)
            if (cmds.none { it == Cmd.reset }) scheduleIdleReset()
        }
        publish()
        saveRace()
    }

    /** Демо-«ФИНИШ»: время запланированного заезда, без пометки ручного финиша телефона. */
    private fun finishDemoOnCourse(bib: Int) {
        val index = console.course.indexOfFirst { it.bib == bib }
        val run = if (index in demoRuns.indices) demoRuns.removeAt(index) else null
        run?.job?.cancel()
        val starter = console.course.firstOrNull { it.bib == bib }
        val from = run?.startedAt ?: starter?.crossedAt ?: starter?.armedAt
        val seconds = if (from == null) {
            DemoFinish.rangeMs(console.variant).first / 1000.0
        } else {
            ((System.currentTimeMillis() - from) / 1000.0).coerceAtLeast(0.01)
        }
        console.recordDemoFinish(bib, seconds)
        publish()
        saveRace()
    }

    fun undo() {
        resetJob?.cancel()
        val wasStart = console.undoText?.startsWith("Старт") == true
        val cmds = console.undo()
        if (wasStart) {
            orderBeforeStart?.let { roster.rememberOrder(it) }
            nextBeforeStart?.let { prefs.edit().putInt("race.nextBib", it).apply() }
            saveRoster()
        }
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

    /** Шлёт команду и возвращает строку, которую нужно показать рядом с кнопкой. */
    fun sendCommand(command: String): String {
        if (command == Cmd.sync && System.currentTimeMillis() < modeBusyUntil) {
            return "датчик меняет режим — около 4 с"
        }
        if (console.pultOwnsStarts() && disturbsPult(command)) {
            console.banner = "Пульт ведёт старты: «Сброс», «Старт готов» и «Лазер» закрыты. Сбросить можно на пульте — «C», держать 2 с."
            publish()
            return console.banner.orEmpty()
        }
        val note = send(command)
        if (note.isNotEmpty()) console.banner = note
        publish()
        return note.ifEmpty { "Команда не отправлена" }
    }

    fun sendSequencePublic(commands: List<String>) {
        sendSequence(commands)
        publish()
    }

    fun applyMode() {
        val cmds = console.applyMode()
        savePrefs()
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

    /** «Выбрать этот режим». Тот же режим трассу не чистит. Пока датчик переключается, «СТАРТ» закрыт. */
    fun chooseVariant(variant: RaceVariant) {
        val step = ru.fotofinish.splittime.protocol.ModeChoice.step(
            same = console.variant == variant,
            sensorMode = console.sensorConfig?.mode,
            want = variant.timerMode,
            courseEmpty = console.course.isEmpty(),
            watching = console.role == PhoneRole.WATCH,
            switching = System.currentTimeMillis() < modeBusyUntil,
            commands = console.modeCommands(variant).size,
        )
        if (!step.applyVariant && !step.send) return
        if (step.applyVariant) setVariant(variant)
        if (step.holdMs > 0) {
            modeBusyUntil = System.currentTimeMillis() + step.holdMs
            publish()
        }
        if (step.clearCourse) {
            val reset = console.clearCourse()
            if (reset.isNotEmpty()) sendSequence(reset)
            saveRace()
            if (step.send) {
                viewModelScope.launch {
                    delay(3_000)
                    applyMode()
                }
            }
            return
        }
        if (step.send) applyMode()
    }

    fun modePreview(variant: RaceVariant): String = console.modeCommands(variant).joinToString("  ")

    fun conditions(): List<String> = listOf(
        prefs.getString("cond.track", "").orEmpty(),
        prefs.getString("cond.weather", "").orEmpty(),
        prefs.getString("cond.temperature", "").orEmpty(),
        prefs.getString("cond.wax", "").orEmpty(),
    )

    fun conditionsNote(): String = prefs.getString("cond.note", "").orEmpty()

    /** Ключ условий: день или начало тренировки и часть дня. У каждой тренировки свои. */
    fun conditionKey(current: Boolean, day: Long?, part: String?): String {
        val partKey = part?.trim().orEmpty()
        val stamp = if (current) trainingStart() ?: 0L else day ?: 0L
        return "$stamp|$partKey"
    }

    fun conditionsFor(key: String): List<String> {
        val stored = conditionBook()[key]
        return stored ?: listOf("", "", "", "", "")
    }

    fun saveConditionsFor(key: String, track: String, weather: String, temperature: String, wax: String, note: String) {
        val book = conditionBook()
        book[key] = listOf(track, weather, temperature, wax, note)
        prefs.edit().putString("cond.book", gson.toJson(book)).apply()
    }

    private fun conditionBook(): MutableMap<String, List<String>> {
        val raw = prefs.getString("cond.book", null) ?: return HashMap()
        val type = object : com.google.gson.reflect.TypeToken<Map<String, List<String>>>() {}.type
        return (gson.fromJson<Map<String, List<String>>>(raw, type) ?: emptyMap()).toMutableMap()
    }

    fun saveConditions(track: String, weather: String, temperature: String, wax: String, note: String = conditionsNote()) {
        prefs.edit()
            .putString("cond.track", track)
            .putString("cond.weather", weather)
            .putString("cond.temperature", temperature)
            .putString("cond.wax", wax)
            .putString("cond.note", note)
            .apply()
    }

    fun setAutoReconnect(on: Boolean) {
        autoReconnect = on
        prefs.edit().putBoolean("link.auto", on).apply()
        publish()
    }

    /** Рейтинг протокола: по лучшей попытке или по сумме двух лучших. */
    fun statsBySum(): Boolean = prefs.getBoolean("stats.bySum", false)
    fun setStatsBySum(on: Boolean) = prefs.edit().putBoolean("stats.bySum", on).apply()

    fun addSampleTraining() {
        console.addSampleTraining(System.currentTimeMillis())
        saveRace()
        publish()
    }

    /** «DNS» следующего по старт-листу. */
    fun markCompetitionDns() {
        val next = state.value.competitionNext ?: return
        console.markDidNotStart(next)
        saveRace()
        publish()
    }

    /** «В блок»: следующий по старт-листу становится номером стартового блока. */
    fun armCompetitionBib() {
        val next = state.value.competitionNext ?: return
        pickBib(next)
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
        if (console.password.isNotEmpty() && transportReady()) send("@auth ${console.password}")
        publish()
    }

    fun setBridgePassword(owner: String = "") {
        if (passwordDraft.length < 6) {
            console.banner = "Пароль моста — не короче 6 символов"
            publish()
            return
        }
        pendingSetPass = passwordDraft
        val o = owner.trim()
        send(if (o.isEmpty()) "@setpass $passwordDraft" else "@admin $o @setpass $passwordDraft")
        publish()
    }

    fun setLineEnding(ending: LineEnding) {
        prefs.edit().putString("ending", ending.name).apply()
        publish()
    }

    fun sendClock() {
        if (console.course.isNotEmpty() || console.pultOwnsStarts() || console.role == PhoneRole.WATCH) {
            console.banner = if (console.pultOwnsStarts()) {
                "Время на датчик не ставлю: пульт ведёт старты — дождитесь пустой очереди и трассы"
            } else if (console.role == PhoneRole.WATCH) {
                "Время на датчик не ставлю: роль «Я смотрю»"
            } else {
                "Время на датчик не ставлю: идёт забег"
            }
            publish()
            return
        }
        clockBusy = true
        console.beginClock()
        viewModelScope.launch { runClock(0) }
        publish()
    }

    /** Тот же порядок, что `BLEManager.runClock`: #c, пауза 2 с, #d, пауза до границы секунды, #t, 5 с, затем 3 с и сверка #T, #c. */
    private suspend fun runClock(waited: Int) {
        if (radioBusy && waited < 19) {
            delay(1_000)
            runClock(waited + 1)
            return
        }
        if (console.demo || console.course.isNotEmpty() || console.pultOwnsStarts()) {
            console.clockPhase = "notSet"
            clockBusy = false
            publish()
            return
        }
        send(Cmd.reset)
        delay(2_000)
        if (console.course.isNotEmpty() || console.pultOwnsStarts()) {
            console.clockPhase = "notSet"
            clockBusy = false
            console.banner = "Время на датчик не ставлю: начались старты — поставьте, когда трасса и очередь пульта пусты"
            publish()
            return
        }
        send(Cmd.date(System.currentTimeMillis()))
        delay(Cmd.clockTimeDelay(System.currentTimeMillis()))
        send(Cmd.time(System.currentTimeMillis()))
        delay(5_000)
        if (console.clockNeedsRetry) {
            console.clockNeedsRetry = false
            delay(3_000)
            runClock(0)
            return
        }
        if (console.clockPhase == "refused") {
            clockBusy = false
            noteQuiet(CrashReports.Problem.CLOCK_REFUSED)
            publish()
            return
        }
        console.clockAccepted()
        publish()
        delay(3_000)
        val total = console.sensorConfig?.total ?: 2
        if (total >= 2 && console.course.isEmpty() && !console.pultOwnsStarts() && !console.demo && !radioBusy) {
            console.clockSync = "running"
            publish()
            send(Cmd.sync)
            delay(5_000)
            if (console.course.isEmpty() && !console.pultOwnsStarts()) send(Cmd.reset)
            console.clockSync = "sent"
            delay(2_000)
        }
        clockBusy = false
        publish()
    }

    fun deleteResult(id: Long) {
        console.deleteResult(id)
        publish()
        saveRace()
    }

    fun setDsq(id: Long, on: Boolean, reason: String? = null) {
        if (console.setDsq(id, on, reason)) {
            publish()
            saveRace()
        }
    }

    fun swapResults(first: Long, second: Long) {
        if (console.swapBibs(first, second)) {
            publish()
            saveRace()
        }
    }

    fun removeDemoResults() {
        console.removeDemo()
        publish()
        saveRace()
    }

    /** Стирает весь протокол. Кнопка на экране протокола передаёт только видимые строки. */
    fun clearProtocol() = clearProtocol(console.results.map { it.id })

    /** Стирает только переданные строки. Пустой набор ничего не трогает. */
    fun clearProtocol(ids: Collection<Long>) {
        console.clearResults(ids.toSet())
        publish()
        saveRace()
    }

    fun dismissGate() {
        console.dismissGate()
        publish()
    }

    fun pullOffCourse(bib: Int) {
        console.pullOff(bib)
        console.banner = null
        publish()
        saveRace()
    }

    fun hideSensorId() {
        console.acknowledgeSensorId()
        prefs.edit().putBoolean("sensor.id.hidden", true).apply()
        publish()
    }

    fun restoreSensorNumber() {
        if (console.course.isNotEmpty() || console.pultOwnsStarts() || console.role == PhoneRole.WATCH) {
            console.banner = "Номер датчика верну, когда трасса пустая и пульт не ведёт старты"
            publish()
            return
        }
        val (num, total) = console.restoreSensorId()
        console.settings = console.settings.copy(sensorNum = num, sensorTotal = total)
        console.sensorIdHidden = false
        prefs.edit().putBoolean("sensor.id.hidden", false).apply()
        send(Cmd.sensorId(num, total))
        savePrefs()
        publish()
    }

    fun setClockPpm(text: String) {
        val value = text.replace(',', '.').replace('−', '-').trim().toDoubleOrNull() ?: return
        console.clockPpm = value
        prefs.edit().putString("clock.ppm", value.toString()).apply()
        publish()
    }

    fun setOwnerPassword(text: String) {
        prefs.edit().putString("bridge.owner", text).apply()
    }

    fun ownerPassword(): String = prefs.getString("bridge.owner", "").orEmpty()

    fun pref(key: String, fallback: String = ""): String = prefs.getString(key, fallback).orEmpty()

    fun saveCoachName(name: String) {
        prefs.edit().putString("coach.name", name.trim()).apply()
        publish()
    }

    fun setLanPage(on: Boolean) {
        prefs.edit().putBoolean("live.lan", on).apply()
        publish()
    }

    fun enableCloudPublish() {
        prefs.edit().putBoolean("cloud.on", true).apply()
        if (cloudKeysReady()) publishCloud()
        publish()
    }

    fun boardItems(): List<ProtocolEntry> = ru.fotofinish.splittime.protocol.BoardPool.of(
        console.results,
        console.variant.title,
        trainingStart(),
        endedAt(),
        bounds(),
        System.currentTimeMillis(),
    )

    fun snoozeBackup() {
        prefs.edit().putLong("backup.remindAt", System.currentTimeMillis() + 7L * 24 * 3600_000).apply()
        publish()
    }

    /** «Не надо»: заезды до этой минуты остаются вне тренировки. Плашка о конце остаётся. */
    fun dismissAutoEnd() {
        if (!prefs.contains("training.autoEnded")) return
        val now = System.currentTimeMillis()
        val end = prefs.getLong("training.end", 0L)
        val ids = IdleTraining.ownAfter(console.results, end, now, trainings.past(), false).map { it.id }
        val riders = if (console.demo) emptyList() else console.course.map { it.bib }
        prefs.edit()
            .putLong("training.afterEndDismissed", now)
            .putString("training.afterEndDismissedIDs", ids.joinToString(","))
            .putString("training.afterEndDismissedRiders", riders.joinToString(","))
            .apply()
        publish()
    }

    /**
     * Цепочка как на iPhone: конец — последний заезд перед паузой больше 2 часов.
     * Поздний финиш той же цепочки снова открывает тренировку. Чужая тренировка поверх
     * своей не даёт ей продолжиться: конец только сдвигается до её начала.
     */
    fun considerIdleEnd() {
        if (console.role == PhoneRole.WATCH) return
        val start = trainingStart() ?: return
        val now = System.currentTimeMillis()
        noteCourseStarts(start, now)
        val remembered = longList("training.starts")
        val courseStarts = if (console.demo) emptyList() else console.course.map { it.armedAt }
        val activities = IdleTraining.ownActivityDates(console.results) + remembered + courseStarts
        val active = !prefs.contains("training.end")
        if (active) {
            val idle = IdleTraining.endIfIdle(start, longOrNull("training.verifiedUntil"), activities, now, true)
            if (idle.verified != null) prefs.edit().putLong("training.verifiedUntil", idle.verified).apply()
            if (idle.ended) {
                val end = maxOf(idle.end, start)
                trainings.remember(ru.fotofinish.splittime.protocol.TrainingBounds.Span(start, end))
                prefs.edit().putLong("training.end", end).putLong("training.autoEnded", end).apply()
                publish()
            }
            return
        }
        if (!prefs.contains("training.autoEnded")) return
        val end = prefs.getLong("training.end", start)
        val reopen = IdleTraining.reopen(
            start, end, true, false, console.results, remembered + courseStarts, trainings.past(),
            longOrNull("training.verifiedUntil"), now,
        )
        if (reopen.reopened) {
            trainings.drop(start)
            prefs.edit().remove("training.end").remove("training.autoEnded").apply()
            reopen.verified?.let { prefs.edit().putLong("training.verifiedUntil", it).apply() }
            publish()
            return
        }
        val shifted = reopen.shiftedEnd
        if (shifted != null && shifted > end) {
            trainings.remember(ru.fotofinish.splittime.protocol.TrainingBounds.Span(start, shifted))
            prefs.edit().putLong("training.end", shifted).putLong("training.autoEnded", shifted).apply()
            publish()
        }
    }

    /** Серия заездов после автоматического конца, с которой можно начать новую тренировку. */
    fun laterAfterAutoEnd(): IdleTraining.Later {
        val start = trainingStart() ?: return IdleTraining.Later(emptyList(), 0, null)
        val now = System.currentTimeMillis()
        val starts = if (console.demo) emptyList() else console.course.map { it.armedAt }
        return IdleTraining.runsAfter(
            start,
            if (prefs.contains("training.end")) prefs.getLong("training.end", start) else null,
            prefs.contains("training.autoEnded"),
            !prefs.contains("training.end"),
            console.results,
            longList("training.starts") + starts,
            trainings.past(),
            longOrNull("training.afterEndDismissed"),
            longList("training.afterEndDismissedIDs").toSet(),
            now,
        )
    }

    /** Новая тренировка с первой серии после автоматического конца. Забытые на трассе снимаются. */
    fun startAfterAutoEnd() {
        val now = System.currentTimeMillis()
        val later = laterAfterAutoEnd()
        val series = later.start ?: return
        val previous = trainingStart() ?: return
        val end = if (prefs.contains("training.end")) prefs.getLong("training.end", previous) else previous
        if (!console.demo) {
            console.course.filter { rider ->
                val beforeSeries = rider.armedAt < series
                rider.armedAt <= end || (beforeSeries && now - rider.armedAt > IdleTraining.LIMIT_MS)
            }.map { it.bib }.forEach { console.pullOff(it) }
        }
        trainings.remember(ru.fotofinish.splittime.protocol.TrainingBounds.Span(previous, maxOf(end, previous)))
        prefs.edit()
            .putLong("training.start", series)
            .remove("training.end")
            .remove("training.autoEnded")
            .remove("training.afterEndDismissed")
            .remove("training.afterEndDismissedIDs")
            .remove("training.afterEndDismissedRiders")
            .remove("training.verifiedUntil")
            .apply()
        publish()
        saveRace()
    }

    /** Итог уже законченной тренировки. Повтор не публикует страницу заново с наблюдателя. */
    fun openAutoSummary() {
        val start = trainingStart() ?: return
        val end = if (prefs.contains("training.end")) prefs.getLong("training.end", start) else return
        val rows = trainingWindow(start, end)
        summaryIds = rows.map { it.id }.toSet()
        summaryPage = ru.fotofinish.splittime.protocol.TrainingSummaryPage.build(
            items = rows,
            mode = console.variant.title,
            trainingStart = start,
            name = { bib -> roster.athlete(bib)?.name.orEmpty() },
            logoPng = logoBytes(),
        )
        publish()
    }

    fun summaryResultIds(): Set<Long> = summaryIds

    private var summaryIds: Set<Long> = emptySet()

    private fun trainingWindow(start: Long?, end: Long?): List<ProtocolEntry> {
        val source = console.results
        val real = if (source.any { !it.demo }) source.filter { !it.demo } else source
        return real.filter { row ->
            row.bib != Cmd.TRIAL_BIB &&
                (start == null || row.at >= start) &&
                (end == null || row.at <= end)
        }
    }

    private fun noteCourseStarts(start: Long, now: Long) {
        if (console.demo || prefs.contains("training.end")) return
        val known = longList("training.starts").toMutableSet()
        console.course.map { it.armedAt }
            .filter { it >= start && it <= now + IdleTraining.CLOCK_SLACK_MS }
            .forEach { known += it }
        prefs.edit().putString("training.starts", known.sorted().takeLast(2000).joinToString(",")).apply()
    }

    private fun longList(key: String): List<Long> =
        prefs.getString(key, "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    private fun longOrNull(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0L) else null

    fun editResult(id: Long, bib: String, time: String): Boolean {
        val ok = console.editResult(id, bib, time)
        if (ok) {
            publish()
            saveRace()
        }
        return ok
    }

    fun protocolCsv(ids: Set<Long>? = null): String {
        val rows = if (ids == null) console.results else console.results.filter { it.id in ids }
        val shown = ru.fotofinish.splittime.protocol.ShownProtocol.dropService(rows)
        val modes = ru.fotofinish.splittime.protocol.ShownProtocol.modes(shown)
        val discipline = if (modes.size == 1) modes.first() else if (modes.size > 1) {
            ru.fotofinish.splittime.protocol.ShownProtocol.discipline(shown, "")
        } else console.variant.title
        val oneMode = if (modes.size > 1) shown.filter { it.mode == discipline } else shown
        val stamp = trainingStart()?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(it)) }.orEmpty()
        val conditions = conditions().filter { it.isNotBlank() }.joinToString(", ")
        return ru.fotofinish.splittime.protocol.AttemptCsv.text(oneMode, { roster.athlete(it) }, stamp, discipline, conditions)
    }

    fun sendAllSettings(lidarCm: Int?) {
        val commands = SensorSetup.allCommands(console.modeCommands(), console.settings, lidarCm)
        sendSequence(commands)
        console.banner = "Отправлено настроек: ${commands.size}"
        publish()
    }

    fun setGloves(on: Boolean) {
        glovesOn = on
        prefs.edit().putBoolean("gloves", on).apply()
        publish()
    }

    fun setFinishVideo(on: Boolean) {
        finishVideoOn = on
        prefs.edit().putBoolean("finishVideo", on).apply()
        publish()
    }

    fun checkVoice() {
        setVoice(true)
        tts?.speak("Номер 12. 31 и 25. Второе место.", TextToSpeech.QUEUE_FLUSH, null, "check")
    }

    fun setAppearance(look: ConsoleAppearance) {
        RaceColors.appearance = look
        prefs.edit().putString("s.appearance", look.storage).apply()
        publish()
    }

    fun setVolumeKeys(on: Boolean) {
        volumeKeysOn = on
        prefs.edit().putBoolean("s.volumeKeys", on).apply()
        publish()
    }

    fun setFinishSound(on: Boolean) {
        finishSoundOn = on
        prefs.edit().putBoolean("r.finishSound", on).apply()
        publish()
    }

    fun setFinishVibration(on: Boolean) {
        finishVibrationOn = on
        prefs.edit().putBoolean("r.finishVibration", on).apply()
        publish()
    }

    /** Клавиша громкости. true — съесть событие. Старт уходит только если тренировка идёт и телефон на старте. */
    fun onVolume(up: Boolean): Boolean {
        val act = VolumeStart.action(volumeKeysOn, trainingOpen(), console.role == PhoneRole.START, up)
        return when (act) {
            VolumeStart.Action.IGNORE -> false
            VolumeStart.Action.START -> {
                start(false)
                true
            }
            VolumeStart.Action.DNF -> {
                console.course.firstOrNull()?.bib?.let { askDnf(it) }
                true
            }
        }
    }

    fun dismissBanner() {
        console.banner = null
        console.warning = null
        console.startRefusedBib = null
        publish()
    }

    fun scanSensors() {
        console.devices.clear()
        send("@scan")
        publish()
    }

    fun connectSensor(mac: String) {
        rememberBridgeTarget(mac)
        send("@connect $mac")
    }

    /** Адрес переподключения: текущий, иначе последний запомненный, иначе HC-06. */
    fun reconnectSensor() {
        val current = console.bridgeState.targetOrNull?.takeIf { it.isNotBlank() }
        val remembered = prefs.getString("bridge.lastTarget", null)?.takeIf { it.isNotBlank() }
        send("@connect ${current ?: remembered ?: "HC-06"}")
    }

    private fun rememberBridgeTarget(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || prefs.getString("bridge.lastTarget", null) == clean) return
        prefs.edit().putString("bridge.lastTarget", clean).apply()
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
                expectClose = false
                lastRx = System.currentTimeMillis()
                console.onLinkReady()
                if (transportWifi || ble.bridge) {
                    startPing()
                    scheduleHandshake()
                } else {
                    viewModelScope.launch {
                        delay(1_000)
                        send(Cmd.query)
                    }
                }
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
                        delay(BleLink.tailFlushMs(transportWifi))
                        splitter.flush().forEach { takeLine(it, burst = false) }
                    }
                }
            }
            is BridgeLink.Event.Failed -> {
                if (!transportWifi && event.reason.contains("пробую Wi-Fi")) {
                    connectWifi()
                    console.banner = event.reason
                    publish()
                    return
                }
                if (!transportWifi) noteQuiet(CrashReports.Problem.SENSOR_LOST)
                phase = "connecting"
                console.banner = if (transportWifi) {
                    "Мост по Wi-Fi недоступен (${event.reason}). Подключите телефон к сети «SplitTimeSBL»: Настройки → Wi-Fi."
                } else {
                    "Bluetooth: ${event.reason}"
                }
                console.onLinkLost()
                publish()
                scheduleRetry(3_000)
            }
            BridgeLink.Event.Closed -> {
                if (expectClose) {
                    expectClose = false
                    return
                }
                if (!userDisconnected && !console.demo) {
                    phase = "connecting"
                    console.banner = "Связь с мостом по Wi-Fi потеряна — переподключаюсь"
                    console.onLinkLost()
                    noteQuiet(if (transportWifi) CrashReports.Problem.BRIDGE_LOST else CrashReports.Problem.SENSOR_LOST)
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
        if (!burst) noteAnswer(line)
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

    /** Ответ на команду за последние 8 с — для списка «Ответы датчика» в настройках. */
    private fun noteAnswer(line: String) {
        val (command, at) = answerTo ?: return
        val now = System.currentTimeMillis()
        if (now - at > 8_000 || line.startsWith("@")) return
        val answer = SensorAnswers.of(line, command) ?: return
        sensorAnswers = (listOf(SensorAnswer(command, answer.first, answer.second, now)) + sensorAnswers).take(12)
    }

    fun saveLidar(on: Boolean, width: Int) {
        prefs.edit().putString("lidar.on", if (on) "1" else "0").putString("lidar.width", width.toString()).apply()
    }

    fun allSettingsCommands(lidarCm: Int?): List<String> =
        SensorSetup.allCommands(console.modeCommands(), console.settings, lidarCm)

    private fun scheduleHandshake() {
        handshakeJob?.cancel()
        val plan = console.readyCommands()
        handshakeJob = viewModelScope.launch {
            val started = System.currentTimeMillis()
            for ((at, cmd) in plan.sortedBy { it.first }) {
                val wait = at - (System.currentTimeMillis() - started)
                if (wait > 0) delay(wait)
                if (!transportReady() || console.demo) return@launch
                if (cmd == "@time") send("@time ${System.currentTimeMillis()}")
                else send(cmd)
            }
        }
    }

    private fun startPing() {
        pingJob?.cancel()
        pingJob = viewModelScope.launch {
            while (isActive) {
                delay(LinkWatch.PING_PERIOD_MS)
                if (!transportReady()) continue
                if (!transportWifi && !ble.bridge) continue
                if (System.currentTimeMillis() - lastRx > LinkWatch.SILENCE_MS) {
                    console.banner = "Мост не отвечает по Wi-Fi — переподключаюсь"
                    expectClose = true
                    if (transportWifi) link.disconnect() else ble.close()
                    scheduleRetry(1_000)
                    return@launch
                }
                transportSend("@ping\r\n".toByteArray())
            }
        }
    }

    private fun scheduleRetry(ms: Long) {
        if (userDisconnected || console.demo || !autoReconnect) return
        pingJob?.cancel()
        retryJob?.cancel()
        retryJob = viewModelScope.launch {
            delay(ms)
            if (!userDisconnected && !console.demo) connect()
        }
    }

    private fun send(command: String): String {
        var text = command.trim()
        if (text.isEmpty()) return ""
        if (text.startsWith("@")) {
            val gated = OperatorGate.bridgeCommand(text, console.bridgePhones, console.observer)
            if (gated == null) {
                console.banner = "На мосту несколько телефонов, оператор — другой. Сначала «Стать оператором»."
                publish()
                return console.banner.orEmpty()
            }
            text = gated
        }
        if (console.demo) {
            console.noteSent(text)
            if (!text.startsWith("@")) answerTo = text to System.currentTimeMillis()
            demoRespond(text)
            return "Отправлено: $text"
        }
        val toBridge = text.startsWith("@")
        if (!transportReady()) {
            console.banner = "Нет подключения — команда $text не отправлена"
            return console.banner.orEmpty()
        }
        if (!toBridge && !console.canSendToSensor()) {
            console.banner = if (console.observer) "Команды датчику шлёт другой телефон"
            else "Мост не подключён к датчику — команда $text не отправлена"
            return console.banner.orEmpty()
        }
        if (!toBridge && console.pultOwnsStarts() && !allowPultStart && disturbsPult(text)) {
            console.banner = "Пульт ведёт старты — команду не отправляю, она сняла бы его взвод"
            return console.banner.orEmpty()
        }
        if (!toBridge && text.equals(Cmd.reset, ignoreCase = true) && console.pultOwnsStarts()) {
            console.banner = "Пульт ведёт старты — сброс не отправляю"
            return console.banner.orEmpty()
        }
        val ending = lineEnding().let { if (toBridge && it == LineEnding.NONE) "\r\n" else it.suffix }
        transportSend((text + ending).toByteArray())
        console.noteSent(text)
        if (!toBridge) answerTo = text to System.currentTimeMillis()
        return "Отправлено: $text"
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
            if (!console.demo) return@launch
            when (DemoSensor.kind(cmd)) {
                DemoSensor.Kind.SYNC -> {
                    demoSerial += 1
                    val number = demoSerial
                    delay(750)
                    if (!console.demo) return@launch
                    console.ingest(DemoSensor.startLine(number, System.currentTimeMillis()))
                    val range = DemoFinish.rangeMs(console.variant)
                    val count = DemoFinish.perStart(console.variant, console.heat.laneCount)
                    repeat(count) {
                        val runMs = Random.nextLong(range.first, range.last + 1)
                        val id = System.nanoTime() + it
                        val job = viewModelScope.launch {
                            delay(runMs)
                            if (!console.demo || demoRuns.none { run -> run.id == id }) return@launch
                            demoRuns.removeAll { run -> run.id == id }
                            console.ingest(TimeFormat.demoFin(runMs / 1000.0))
                            publish()
                            saveRace()
                        }
                        demoRuns += DemoRun(id, job, System.currentTimeMillis())
                    }
                }
                DemoSensor.Kind.RESET -> {
                    cancelDemo()
                    console.ingest("Ok")
                }
                DemoSensor.Kind.DNF -> {
                    demoRuns.removeFirstOrNull()?.job?.cancel()
                    console.ingest("DNF")
                }
                DemoSensor.Kind.BATTERY -> demoAnswer("Vbat= 3.92")
                DemoSensor.Kind.VERSION -> demoAnswer("ver=3.3")
                DemoSensor.Kind.QUERY -> demoAnswer("z: !=0001_i=1-2_ver=3.3_b=0_Vbat=3.92_n=0_p=6_o=1_h=2_f=0_a=h")
                DemoSensor.Kind.ID -> demoAnswer(DemoSensor.ID_REPLY)
                DemoSensor.Kind.BRIDGE -> console.ingest("@err в демо-режиме моста нет")
                DemoSensor.Kind.OK -> demoAnswer("Ok")
            }
            publish()
            saveRace()
        }
    }

    private fun demoAnswer(line: String) {
        noteAnswer(line)
        console.ingest(line)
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
        console.bridgeState.targetOrNull?.let { rememberBridgeTarget(it) }
        val cfg = console.sensorConfig
        val sensorLine = buildString {
            if (cfg != null) {
                append(cfg.roleTitle)
                cfg.idText?.let { append(" · ").append(it) }
                cfg.version?.let { append(" · v").append(it) }
                cfg.battery?.let { append(" · ").append("%.2f В".format(java.util.Locale.ROOT, it)) }
                TimerModeTitle(cfg.mode)?.let { append(" · ").append(it) }
            }
        }
        val host = prefs.getString("host", DEFAULT_HOST).orEmpty().ifEmpty { DEFAULT_HOST }
        if (!pultSeen && (console.pult.online || !console.pult.courseLabel().isNullOrBlank())) {
            pultSeen = true
            prefs.edit().putBoolean("pult.seen", true).apply()
        }
        val trial = trialStep()
        val meet = console.competition
        val competitionOrder = if (meet == null) emptyList() else CompetitionRules.order(meet, console.results, meet.run)
        val competitionWaitingList = if (meet == null || meet.ended) {
            emptyList()
        } else {
            CompetitionRules.waiting(meet, console.results, console.course.map { it.bib })
        }
        state.value = UiState(
            link = LinkPage(
                wifi = transportWifi,
                phase = if (phase == "ready" && !transportReady()) "connecting" else phase,
                name = if (transportWifi) BRIDGE_NAME else connectName ?: ble.deviceName ?: "FotoFinish-Bridge",
                isBridge = transportWifi || ble.bridge,
                bleDevices = ble.found,
                bleScanning = ble.scanning,
                bleLast = prefs.getString("ble.last", null),
                bridge = console.bridgeState,
                devices = console.devices.toList(),
                logKnown = console.logKnown,
                logLast = console.logLast,
                logUsed = console.logUsed,
                logTotal = console.logTotal,
                logReceived = console.logReceived,
                logImported = console.logImported,
                logTimes = console.logTimes.toList().asReversed(),
            ),
            linkTitle = screenText(
                when {
                    console.demo -> "ДЕМО-РЕЖИМ"
                    phase == "ready" && transportReady() && console.canSendToSensor() -> "Мост на связи, датчик на связи"
                    phase == "ready" && transportReady() -> "Мост на связи, датчик не подключен"
                    phase == "connecting" -> "Подключение к $BRIDGE_NAME…"
                    else -> "Не подключено"
                },
            ),
            bridgeTitle = screenText(if (console.demo) "Демо: ответы датчика имитируются" else console.bridgeState.title),
            sensorLine = screenText(sensorLine),
            battery = console.bridgeBattery?.text,
            batteryLow = console.bridgeBattery?.isLow == true,
            course = console.course.toList(),
            results = console.results.toList(),
            entry = screenText(entry),
            variant = console.variant,
            demo = console.demo,
            canSend = console.canSendToSensor(),
            linkReady = transportReady() || console.demo,
            undoText = console.undoText,
            banner = console.banner,
            warning = console.warning,
            log = console.log.toList().asReversed(),
            devices = console.devices.map { "${it.name}  ${it.mac}  ${it.rssi}" },
            foundBridges = bridges.keys.toList(),
            scanningSensors = console.scanning,
            hostText = screenText(host),
            password = screenText(passwordDraft),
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
            draftBib = screenText(draftBib),
            draftLast = screenText(draftLast),
            draftFirst = screenText(draftFirst),
            draftYear = screenText(draftYear),
            draftGender = screenText(draftGender),
            trialText = screenText(trial.message),
            trialBlock = screenText(trial.block),
            trialRunningAt = (console.trial.phase as? TrialRun.Phase.Running)?.at,
            trialArmTitle = screenText(trial.armTitle),
            trialCanArm = trial.canArm,
            trialCanCancel = trial.canCancel,
            trialDemoFinish = trial.demoFinish,
            lanes = console.heat.lanes.map { lane ->
                val mark = lane.text ?: "ждёт"
                "${console.heat.name(lane.id)} № ${Cmd.pad(lane.bib, 3)} · $mark"
            },
            laneIds = console.heat.lanes.map { it.id },
            bibIntervals = console.pultIntervals.toSortedMap().map { (bib, seconds) -> "$bib:$seconds" },
            pultInterval = console.pultDefaultInterval.coerceIn(1, 600),
            clockPhase = screenText(console.clockPhase),
            clockBusy = clockBusy,
            competitionLine = screenText(console.competition?.let { "${it.name} · попытка ${it.run} из ${it.attempts} · ${it.rankingTitle}" }),
            competitionName = screenText(console.competition?.name.orEmpty()),
            competitionAttempts = console.competition?.attempts ?: 2,
            nextAttemptBody = screenText(console.competition?.let { meet ->
                val next = meet.run + 1
                val order = if (meet.reverseTop > 0 && next > 1) {
                    "Порядок обратный: первые ${meet.reverseTop} едут в конце."
                } else {
                    "Порядок как в старт-листе."
                }
                val dnf = if (meet.dnfContinue) "Сошедшие продолжают." else "Сошедшие в эту попытку не выходят."
                "Попытка $next из ${meet.attempts}. $order $dnf"
            }.orEmpty()),
            standings = screenText(standingsText()),
            operatorAsk = console.operatorRequest,
            federation = federation,
            voiceOn = voiceOn,
            pultOnline = console.pult.online,
            pultQueue = screenText(console.pult.queue.joinToString(", ") { "№ ${Cmd.pad(it.bib, 3)} +${it.seconds} с" }),
            bracketText = screenText(bracketText),
            goalLine = screenText(goalCaption()),
            benchmarkLine = screenText(benchmarkCaption()),
            benchmarkChoices = benchmarkChoices(),
            trainingOpen = trainingOpen(),
            heat = openHeat(),
            logoCustom = logoFile().exists(),
            logoFailed = logoFailed,
            logoStamp = logoStamp,
            summary = summaryPage,
            shareUrl = screenText(console.announceShare),
            gloves = glovesOn,
            finishVideo = finishVideoOn,
            pultSeen = pultSeen || console.pult.online || console.pult.courseLabel() != null,
            appearance = RaceColors.appearance.storage,
            volumeKeys = volumeKeysOn,
            finishSound = finishSoundOn,
            finishVibration = finishVibrationOn,
            intervalLine = screenText(intervalLine),
            intervalTone = screenText(intervalTone),
            diskSignedIn = !prefs.getString(YandexDiskApi.TOKEN_KEY, null).isNullOrBlank(),
            diskMessage = screenText(diskMessage),
            diskClient = screenText(prefs.getString(YandexDiskApi.CLIENT_KEY, "").orEmpty()),
            crashReports = crashReportsOn,
            crashTestSent = crashTestSent,
            voiceCall = voiceCallOn,
            intervalBeeps = intervalBeepsOn,
            liveBoard = liveBoardOn,
            journalPending = if (console.logKnown) maxOf(0, console.logLast - console.syncedSeq) else 0,
            journalSyncing = console.logSyncing,
            bridgePhones = console.bridgePhones,
            gateArmed = console.gateWaiting(),
            strayBibs = console.strayBibs(),
            sensorSwitching = System.currentTimeMillis() < modeBusyUntil || console.commandsInFlight(System.currentTimeMillis()),
            protocolSaveFailed = protocolSaveFailed,
            sensorIdMissing = !console.sensorIdHidden && console.needsSensorRestore() && (transportReady() || console.demo),
            pultFirmware = console.pult.firmware,
            pultBattery = console.pult.millivolts?.let { mv ->
                ru.fotofinish.splittime.protocol.BridgeBattery(mv, console.pult.charging).text
            },
            autoReconnect = autoReconnect,
            trainingStarted = trainingStart(),
            competitionNext = console.competition?.let { race ->
                if (race.ended) null
                else ru.fotofinish.splittime.protocol.CompetitionRules.waiting(
                    race,
                    console.results,
                    console.course.map { it.bib },
                ).firstOrNull()
            },
            startRefused = console.startRefusedBib,
            undoUntil = console.undoUntil(),
            allOnFinish = console.heat.allOnFinish,
            lanOn = prefs.getBoolean("live.lan", true),
            localUrl = if (::accessKey.isInitialized && prefs.getBoolean("live.lan", true)) EditServer.shareUrl(accessKey).orEmpty() else "",
            autoEndedAt = if (trainingStart() == null || prefs.contains("training.end")) prefs.getLong("training.autoEnded", 0) else 0,
            backupDue = backupIsDue(),
            laneTimes = console.heat.lanes.map { it.text.orEmpty() },
            laneBibs = console.heat.lanes.map { it.bib },
            laneSeconds = console.heat.lanes.map { it.seconds },
            pultRefusedAt = console.pultStartRefusedAt,
            sharedSession = console.sharedSession,
            competitionGroup = screenText(console.competition?.group.orEmpty()),
            competitionStartCount = console.competition?.startList?.size ?: 0,
            competitionFormat = screenText(console.competition?.format.orEmpty()),
            competitionRun = console.competition?.run ?: 1,
            competitionField = competitionOrder.size,
            competitionStartedCount = (competitionOrder.size - competitionWaitingList.size).coerceAtLeast(0),
            competitionWaiting = competitionWaitingList,
            cloudOn = prefs.getBoolean("cloud.on", false),
            cloudReady = cloudKeysReady(),
            publicUrl = screenText(parentsPageUrl()),
            trainingEnded = endedAt(),
            rosterTitle = screenText(roster.activeTitle()),
            rosterSource = if (roster.source == ru.fotofinish.splittime.protocol.RosterSource.SAVED) "saved" else "today",
            savedLists = ru.fotofinish.splittime.protocol.SavedLists(roster.saved.toList(), roster.selectedSaved),
            activeAthletes = roster.activePeople(),
            pageOpens = pageOpens,
            coachCode = screenText(coachShortCode()),
            pultEvents = console.pult.events.toList(),
            pultResults = console.pult.results.map { finish -> "${finish.bib}|${finish.result}" },
            pultOnCourse = screenText(
                if (console.pult.onCourse.isEmpty()) "" else console.pult.onCourse.joinToString(", ") { "№ ${Cmd.pad(it, 3)}" },
            ),
            sensorMode = console.sensorConfig?.mode,
            sensorConfig = console.sensorConfig,
            sensorAnswers = sensorAnswers,
            startMac = console.startMac.orEmpty(),
            finishMac = console.finishMac.orEmpty(),
            sensorBatteryLine = screenText(
                ru.fotofinish.splittime.protocol.SensorCharge.warning(
                    console.sensorBattery,
                    console.sensorConfig?.roleTitle,
                ).orEmpty(),
            ),
            todayChecklist = roster.checklist(),
            chargeCaption = LinkStrip.charge(console.bridgeBattery?.percent),
            sensorCaption = LinkStrip.sensor(console.sensorBattery, console.canSendToSensor() && !console.demo),
            radioCaption = LinkStrip.radio(radio),
            sensorVolts = console.sensorBattery,
            bracketHeats = bracket?.rounds()?.flatMap { round ->
                round.heats.map { heat ->
                    val line = heat.bibs.joinToString("–") { Cmd.pad(it, 3) }.ifEmpty { "нет пары" }
                    val decided = heat.ranking?.joinToString("–") { Cmd.pad(it, 3) }.orEmpty()
                    "${round.title}|${heat.id}|${heat.title}|$line|$decided"
                }
            }.orEmpty(),
            bracketSize = bracketSize,
        )
        speakLatest()
        refreshLiveBoard()
    }

    private fun armedBib(): Int {
        if (entry.isNotEmpty()) return entry.toIntOrNull() ?: 0
        val comp = console.competition
        if (comp != null && !comp.ended) {
            val next = CompetitionRules.waiting(comp, console.results, console.course.map { it.bib })
            if (next.isNotEmpty()) return next.first()
        }
        return StartBib.shown("", roster.nextBib(console.course.map { it.bib }.toSet()), storedNextBib())
    }

    /** Следующий номер, если очереди нет. На iPhone `RaceSession.nextBib` начинается с 1. */
    private fun storedNextBib(): Int = prefs.getInt("race.nextBib", 1).coerceIn(1, 998)

    private fun readinessNow(): List<ReadinessCheck> = Readiness.checks(
        ReadinessInput(
            phase = when {
                console.demo -> "demo"
                phase == "ready" && (transportReady() || console.demo) -> "ready"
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
            bridgeBattery = console.bridgeBattery,
            bridgeForecast = console.bridgeBattery?.let { battery ->
                forecast.record("bridge", battery.percent.toDouble(), battery.charging, System.currentTimeMillis())
                forecast.text("bridge", System.currentTimeMillis())
            },
            phonePercent = phoneBattery()?.first,
            phoneCharging = phoneBattery()?.second == true,
            phoneForecast = phoneBattery()?.let { (percent, charging) ->
                forecast.record("phone", percent.toDouble(), charging, System.currentTimeMillis())
                forecast.text("phone", System.currentTimeMillis())
            },
            pultKnown = console.pult.known,
            pultOnline = console.pult.online,
            pultInUse = console.pult.known,
            pultBatteryText = console.pult.millivolts?.let { mv ->
                val charging = console.pult.charging
                val percent = ru.fotofinish.splittime.protocol.BridgeBattery(mv, charging).percent
                forecast.record("pult", percent.toDouble(), charging, System.currentTimeMillis())
                ru.fotofinish.splittime.protocol.BridgeBattery(mv, charging).text
            },
            pultForecast = forecast.text("pult", System.currentTimeMillis()),
            journalKnown = console.logKnown,
            journalSyncing = console.logSyncing,
            journalPending = if (console.logKnown) maxOf(0, console.logLast - console.syncedSeq) else 0,
            journalLast = console.logLast,
            clockPhase = console.clockPhase,
            clockSetAt = console.clockSetAt,
            clockSync = console.clockSync,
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
        console.password = BridgePassword.load(prefs.getString("password", null))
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
        glovesOn = prefs.getBoolean("gloves", false)
        finishVideoOn = prefs.getBoolean("finishVideo", true)
        pultSeen = prefs.getBoolean("pult.seen", false)
        volumeKeysOn = prefs.getBoolean("s.volumeKeys", false)
        finishSoundOn = prefs.getBoolean("r.finishSound", true)
        finishVibrationOn = prefs.getBoolean("r.finishVibration", true)
        voiceOn = prefs.getBoolean("voice", false)
        voiceCallOn = prefs.getBoolean(StartInterval.CALL_KEY, true)
        intervalBeepsOn = prefs.getBoolean(StartInterval.BEEPS_KEY, true)
        crashReportsOn = prefs.getBoolean(CrashReports.ENABLED_KEY, true)
        liveBoardOn = prefs.getBoolean(LiveBoard.ENABLED_KEY, true)
        autoReconnect = prefs.getBoolean("link.auto", true)
        pageOpens = prefs.getInt("live.opens", 0)
        if (voiceOn && tts == null) openVoice()
        RaceColors.appearance = ConsoleAppearance.fromStored(prefs.getString("s.appearance", null))
        console.role = PhoneRole.fromStored(prefs.getString("s.role", null))
        val beforeNum = prefs.getInt("sensor.before.num", -1)
        if (beforeNum >= 0) console.sensorNumBeforeShort = beforeNum
        val beforeTotal = prefs.getInt("sensor.before.total", -1)
        if (beforeTotal >= 0) console.sensorTotalBeforeShort = beforeTotal
        prefs.getString("clock.ppm", null)?.toDoubleOrNull()?.let { console.clockPpm = it }
        console.sensorIdHidden = prefs.getBoolean("sensor.id.hidden", false)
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
                roster.master += stored.master.orEmpty()
                roster.today += stored.today.orEmpty()
                roster.order = stored.order.orEmpty()
                roster.exclusiveOrder = stored.exclusive
                roster.saved += stored.saved.orEmpty()
                roster.source = if (stored.source == "saved") ru.fotofinish.splittime.protocol.RosterSource.SAVED else ru.fotofinish.splittime.protocol.RosterSource.TODAY
                roster.selectedSaved = stored.selectedSaved
            }
        }
        installBuiltinRoster()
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
            .putInt("sensor.before.num", console.sensorNumBeforeShort ?: -1)
            .putInt("sensor.before.total", console.sensorTotalBeforeShort ?: -1)
            .putString("clock.ppm", console.clockPpm.toString())
            .putBoolean("sensor.id.hidden", console.sensorIdHidden)
            .putString("s.role", console.role.storage)
            .putString("bridge.startMac", console.startMac)
            .putString("bridge.finishMac", console.finishMac)
            .putString("live.editors", gson.toJson(EditorSave(editors.allowed.toMap())))
            .apply()
    }

    private fun rosterSnapshot() = StoredRoster(
        roster.master.toList(),
        roster.today.toList(),
        roster.order,
        roster.exclusiveOrder,
        roster.saved.toList(),
        if (roster.source == ru.fotofinish.splittime.protocol.RosterSource.SAVED) "saved" else "today",
        roster.selectedSaved,
    )

    private fun saveRoster() {
        runCatching { rosterFile.writeText(gson.toJson(rosterSnapshot())) }
    }

    /** Один раз ставит `BuiltinRoster.csv` той же версии, что iPhone. Прежний состав остаётся копией рядом. */
    private fun installBuiltinRoster() {
        val csv = runCatching {
            getApplication<Application>().assets.open("BuiltinRoster.csv").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return
        val incoming = BuiltinRoster.parse(csv)
        val next = BuiltinRoster.install(
            roster.master.toList(),
            roster.today.toList(),
            prefs.getString("roster.builtin", null),
            incoming,
        )
        if (!next.applied) return
        if (next.replaced && (roster.master.isNotEmpty() || roster.today.isNotEmpty())) {
            val backup = File(getApplication<Application>().filesDir, "rosters-before-builtin.json")
            val wrote = runCatching {
                backup.writeText(gson.toJson(rosterSnapshot()))
            }.isSuccess
            if (!wrote) return
        }
        roster.master.clear()
        roster.master += next.master
        roster.today.clear()
        roster.today += next.today
        prefs.edit().putString("roster.builtin", BuiltinRoster.VERSION).apply()
        saveRoster()
    }

    private fun saveRace() {
        protocolSaveFailed = runCatching { raceFile.writeText(gson.toJson(console.exportRace())) }.isFailure
        if (!protocolSaveFailed) keepDayCopy()
    }

    private fun backupDir() = File(getApplication<Application>().filesDir, "backups").apply { mkdirs() }

    /** Копия результатов за день, семь последних, как `backupOncePerDay` на iPhone. */
    private fun keepDayCopy() {
        if (console.results.isEmpty()) return
        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        val file = File(backupDir(), "results-backup-$day.json")
        if (file.exists()) return
        runCatching { file.writeText(backupJson(System.currentTimeMillis())) }
        val old = backupDir().listFiles { item -> item.name.startsWith("results-backup-") && item.name.endsWith(".json") }
            ?.sortedBy { it.name }
            .orEmpty()
        old.dropLast(7).forEach { it.delete() }
    }

    fun dayCopies(): List<Pair<String, String>> =
        backupDir().listFiles { item -> item.name.startsWith("results-backup-") && item.name.endsWith(".json") }
            ?.sortedByDescending { it.name }
            ?.map { file ->
                val day = file.name.removePrefix("results-backup-").removeSuffix(".json")
                "Копия за ${ru.fotofinish.splittime.protocol.DataBackup.dayTitle(day)}" to file.absolutePath
            }
            .orEmpty()

    fun readDayCopy(path: String): ru.fotofinish.splittime.protocol.DataBackup.Bundle? =
        runCatching { ru.fotofinish.splittime.protocol.DataBackup.read(File(path).readText(), File(path).name) }.getOrNull()

    private fun backupJson(now: Long): String {
        val cond = conditions()
        val spans = trainings.past().map { it.start to it.end }
        val current = trainingStart()
        val ended = prefs.getLong("training.end", 0L).takeIf { it > 0L }
        val all = if (current != null && ended != null) spans + (current to ended) else spans
        return ru.fotofinish.splittime.protocol.DataBackup.json(
            results = console.results.toList(),
            master = roster.master.toList(),
            today = roster.today.toList(),
            createdMs = now,
            spans = all,
            track = cond.getOrElse(0) { "" },
            weather = cond.getOrElse(1) { "" },
            temperature = cond.getOrElse(2) { "" },
            wax = cond.getOrElse(3) { "" },
        )
    }

    /** Файл для «Сохранить копию»: его уже отдаёт окно «Поделиться». */
    fun writeBackupShare(): File {
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", java.util.Locale.US).format(java.util.Date())
        val dir = File(getApplication<Application>().cacheDir, "backups").apply { mkdirs() }
        val file = File(dir, "FotoFinish-копия-$stamp.json")
        file.writeText(backupJson(System.currentTimeMillis()))
        prefs.edit().putLong("backup.fullSavedAt", System.currentTimeMillis()).apply()
        return file
    }

    private fun backupIsDue(): Boolean {
        val now = System.currentTimeMillis()
        if (now < prefs.getLong("backup.remindAt", 0)) return false
        val saved = prefs.getLong("backup.fullSavedAt", 0)
        if (saved == 0L) return console.results.isNotEmpty()
        return now - saved > 7L * 24 * 3600_000
    }

    fun readBackup(text: String, name: String): ru.fotofinish.splittime.protocol.DataBackup.Bundle? =
        ru.fotofinish.splittime.protocol.DataBackup.read(text, name)

    fun backupNewCount(bundle: ru.fotofinish.splittime.protocol.DataBackup.Bundle): Int =
        ru.fotofinish.splittime.protocol.DataBackup.newCount(console.results, bundle.results)

    /** Добавляет недостающие результаты. Списки заменяет только если об этом попросили. */
    fun applyBackup(bundle: ru.fotofinish.splittime.protocol.DataBackup.Bundle, withRosters: Boolean): String {
        val (merged, added) = ru.fotofinish.splittime.protocol.DataBackup.merge(console.results, bundle.results)
        console.importRace(console.exportRace().copy(results = merged))
        var text = "Добавлено результатов: $added."
        if (withRosters) {
            val lists = bundle.rosters
            if (lists == null) {
                text += " Списки спортсменов в файле не читаются — оставлены прежние."
            } else {
                roster.master.clear()
                roster.master += lists.master
                roster.today.clear()
                roster.today += lists.today
                saveRoster()
                text += " Списки спортсменов заменены."
            }
        }
        val local = conditions()
        if (local.all { it.isBlank() } && (bundle.track.isNotBlank() || bundle.weather.isNotBlank() || bundle.temperature.isNotBlank() || bundle.wax.isNotBlank())) {
            saveConditions(bundle.track, bundle.weather, bundle.temperature, bundle.wax)
        }
        saveRace()
        publish()
        return text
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

    /** Сохраняет карточку. Возвращает текст ошибки, как `AthleteForm`; пусто — спортсмен уже в списке на сегодня. */
    fun addAthlete(
        bib: String,
        last: String,
        first: String,
        year: String,
        gender: String,
        rank: String = "",
        club: String = "",
    ): String? {
        draftBib = bib.filter { it.isDigit() }.take(3)
        draftLast = last
        draftFirst = first
        draftYear = year.filter { it.isDigit() }.take(4)
        draftGender = if (gender == "Ж") "Ж" else "М"
        val problem = AthleteForm.problem(draftBib, draftLast, draftFirst, draftYear, roster.master.map { it.bib }.toSet())
        if (problem != null) {
            console.banner = problem
            publish()
            return problem
        }
        val ok = roster.upsert(
            Athlete(
                bib = draftBib.toInt(),
                lastName = draftLast,
                firstName = draftFirst,
                birthYear = draftYear.toInt(),
                gender = Gender.parse(draftGender) ?: Gender.MALE,
                rank = rank.trim(),
                club = club.trim(),
            ),
        )
        if (!ok) {
            console.banner = "Номер 999 — пробный заезд, в список не ставится."
            publish()
            return console.banner
        }
        draftBib = ""
        draftLast = ""
        draftFirst = ""
        draftYear = ""
        console.banner = null
        saveRoster()
        publish()
        return null
    }

    fun importAthletes(text: String, into: String = openPasteTarget()): Int {
        val (list, skipped) = TodayRoster.parse(text)
        val wrote = roster.writeInto(into, list)
        val where = when (into) {
            "master" -> "В эталон: $wrote"
            "today" -> "На сегодня: $wrote"
            else -> "В список «${roster.saved.firstOrNull { it.id == into }?.title ?: roster.activeTitle().substringBefore(" · ")}»: $wrote"
        }
        console.banner = where + if (skipped > 0) ", строк без обязательных полей: $skipped" else ""
        if (wrote > 0) saveRoster()
        publish()
        return wrote
    }

    /** Куда пишет «Вставить списком», если экран не назвал список. */
    fun openPasteTarget(): String = when (roster.source) {
        ru.fotofinish.splittime.protocol.RosterSource.SAVED -> roster.selectedSaved ?: "master"
        ru.fotofinish.splittime.protocol.RosterSource.TODAY -> "today"
    }

    fun markEveryoneToday(on: Boolean) {
        roster.markAllToday(on)
        saveRoster()
        publish()
    }

    /** Карточка эталона не ставит номер на сегодня. Смена номера убирает старую карточку. */
    fun saveMaster(athlete: ru.fotofinish.splittime.protocol.Athlete, previous: Int? = null) {
        val clean = athlete.trimmed()
        val stay = previous != null && roster.today.any { it.bib == previous }
        if (previous != null && previous != clean.bib) roster.remove(previous)
        roster.writeMaster(listOf(clean))
        if (stay) roster.setToday(clean.bib, true)
        saveRoster()
        publish()
    }

    fun clearAllAthletes() {
        roster.clearMaster()
        saveRoster()
        publish()
    }

    fun importOntoToday(list: List<ru.fotofinish.splittime.protocol.Athlete>): Int {
        var wrote = 0
        list.forEach { if (roster.upsert(it)) wrote += 1 }
        if (wrote > 0) saveRoster()
        publish()
        return wrote
    }

    fun saveIntoOpenRoster(athlete: ru.fotofinish.splittime.protocol.Athlete) {
        val clean = athlete.trimmed()
        when (roster.source) {
            ru.fotofinish.splittime.protocol.RosterSource.SAVED -> {
                val id = roster.selectedSaved
                if (id == null) roster.writeMaster(listOf(clean)) else roster.writeSaved(id, listOf(clean), replace = false)
            }
            else -> roster.upsert(clean)
        }
        saveRoster()
        publish()
    }

    fun writeEmptyRosterCsv(): File {
        val dir = File(getApplication<Application>().cacheDir, "backups").apply { mkdirs() }
        val file = File(dir, "sport.csv")
        file.writeText(ru.fotofinish.splittime.protocol.RosterTemplate.CSV)
        return file
    }

    fun setSegments(value: Int) {
        val next = value.coerceIn(1, 99)
        updateSettings(console.settings.copy(segments = next))
        sendCommand(Cmd.segments(next))
    }

    fun setDisplayTime(value: Int) {
        val next = value.coerceIn(1, 99)
        updateSettings(console.settings.copy(displayTime = next))
        sendCommand(Cmd.displayTime(next))
    }

    fun moveLane(from: Int, to: Int) {
        console.moveLane(from, to)
        publish()
        saveRace()
    }

    fun saveSavedAthlete(id: String, athlete: ru.fotofinish.splittime.protocol.Athlete, previous: Int? = null) {
        val clean = athlete.trimmed()
        val current = roster.saved.firstOrNull { it.id == id }?.athletes.orEmpty()
            .filter { it.bib != clean.bib && it.bib != previous }
        roster.writeSaved(id, current + clean, replace = true)
        saveRoster()
        publish()
    }

    fun deleteSavedAthlete(id: String, bib: Int) {
        val left = roster.saved.firstOrNull { it.id == id }?.athletes?.filter { it.bib != bib }.orEmpty()
        roster.writeSaved(id, left, replace = true)
        saveRoster()
        publish()
    }

    /** Список из файла или вставки: в предварительный (`id`) или в общий. Отметки «на сегодня» не меняются. */
    fun writeList(id: String?, list: List<ru.fotofinish.splittime.protocol.Athlete>, replace: Boolean) {
        if (id != null) {
            roster.writeSaved(id, list, replace)
        } else {
            if (replace) roster.master.clear()
            roster.writeMaster(list)
        }
        saveRoster()
        publish()
    }

    fun renameSavedList(id: String, title: String) {
        val index = roster.saved.indexOfFirst { it.id == id }
        if (index < 0) return
        roster.saved[index] = roster.saved[index].copy(title = title)
        saveRoster()
        publish()
    }

    fun addSampleList() {
        roster.addSample()
        saveRoster()
        publish()
    }

    fun benchmarkRefs(): Map<Int, Int> = benchmarks.all()

    /** Правка чужой сессии уходит на стартовый телефон по сети моста. */
    fun sendWatchedEdit(sessionUrl: String, edit: FinishEdit, done: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val reply = deliver(edit.copy(by = editorName(), editor = editorKey), sessionUrl)
            val line = when (reply) {
                "ok" -> ""
                "wait" -> "Правка не принята: на стартовом телефоне ещё не нажали «Разрешить». После разрешения повторите правку."
                "denied" -> "Правка не принята: стартовый телефон не разрешил правки с этого телефона."
                else -> if (sessionUrl.trim().startsWith("http://")) {
                    "Правка не дошла до стартового телефона — повторите"
                } else {
                    "Правки уходят только по сети моста, рядом со стартом"
                }
            }
            withContext(Dispatchers.Main) { done(line) }
        }
    }

    fun useRosterToday() {
        roster.useToday()
        saveRoster()
        publish()
    }

    fun useRosterSaved() {
        roster.useSaved()
        saveRoster()
        publish()
    }

    fun useSavedList(id: String?) {
        if (id == null) roster.selectedSaved = null else roster.selectSaved(id)
        saveRoster()
        publish()
    }

    fun addSavedList(title: String) {
        roster.addSaved(title)
        saveRoster()
        publish()
    }

    fun removeSavedList(id: String) {
        roster.removeSaved(id)
        saveRoster()
        publish()
    }

    fun openReadiness(open: Boolean) {
        readinessOpen = open
        if (open) refreshReadiness() else publish()
    }

    fun refreshReadiness() {
        if (!console.demo && (transportReady() || console.demo)) {
            sendSequence(listOf("@status", "@bat", "@loginfo", "@pult", "@pult R", Cmd.query, Cmd.battery), 350)
        }
        publish()
    }

    fun readinessAction(check: ReadinessCheck) {
        when (check.id) {
            "link" -> if (console.demo) setDemo(false) else connect()
            "sensor-link" -> reconnectSensor()
            "sensor-roles" -> if (check.action == "Поменять местами") swapSensors() else if (console.course.isEmpty() && console.resetAllowed()) {
                val total = maxOf(2, console.sensorConfig?.total ?: 2)
                sendSequence(listOf(Cmd.sensorId(1, total), Cmd.query), 1000)
            }
            "clock" -> sendClock()
            "journal" -> loadJournal(full = true)
            "pult" -> sendSequence(PultCommands.refresh(), 600)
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
        val head = raw.lineSequence().firstOrNull().orEmpty()
        val path = head.substringAfter(" ").substringBefore(" ").substringBefore("?")
        if (head.startsWith("GET ") && (path == "/" || path == "/index.html") && prefs.getBoolean("live.lan", true)) {
            pageOpens += 1
            prefs.edit().putInt("live.opens", pageOpens).apply()
        }
        val reply = LiveEdit.respond(
            raw, accessKey, editors, System.currentTimeMillis(),
            sessionJson = sessionJson(),
            pageHtml = if (prefs.getBoolean("live.lan", true)) LivePage.html() else null,
            dataJson = liveJson(),
        ) { edit ->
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

    fun moveQueue(bib: Int, place: String) {
        roster.move(bib, place)
        saveRoster()
        publish()
    }

    fun armTrial() {
        val why = trialBlocked()
        if (why != null) {
            console.banner = why
            publish()
            return
        }
        console.trial.armAt(System.currentTimeMillis())
        sendSequence(console.trial.commands())
        publish()
    }

    /** Финиш пробного заезда в демо. На мост ничего не уходит: строка «Fin» только локальная. */
    fun finishDemoTrial() {
        if (!console.demo) return
        val running = console.trial.phase as? TrialRun.Phase.Running ?: return
        val seconds = ((System.currentTimeMillis() - running.at) / 1000.0).coerceAtLeast(0.0)
        val run = demoRuns.removeFirstOrNull()
        run?.job?.cancel()
        console.ingest(TimeFormat.demoFin(seconds))
        publish()
        saveRace()
    }

    private fun trialBlocked(): String? = TrialRun.blocked(
        console.demo, console.canSendToSensor(), console.observer || console.role == PhoneRole.WATCH,
        console.course.isEmpty(), console.pultOwnsStarts(), radioBusy, console.clockPhase == "sending",
    )

    private fun trialStep(): TrialRun.Step = TrialRun.step(
        console.trial.phase, System.currentTimeMillis(), trialBlocked(), console.demo,
    )

    fun cancelTrial() {
        val reset = console.trial.cancelCommands()
        console.trial.cancel()
        reset.forEach { send(it) }
        publish()
    }

    fun swapSensors() {
        val here = console.bridgeState.targetOrNull
        val other = listOfNotNull(console.finishMac, console.startMac).firstOrNull { !it.equals(here, ignoreCase = true) }
        val why = SensorSwapJob.reject(
            console.demo, transportReady() || console.demo, console.observer,
            console.course.isEmpty(), console.pultOwnsStarts(),
            console.bridgeState.isConnected, here, other,
        )
        if (why != null || here == null || other == null) {
            console.banner = why ?: "Адрес второго датчика не известен"
            publish()
            return
        }
        val job = SensorSwapJob(here, other, maxOf(2, console.sensorConfig?.total ?: 2))
        viewModelScope.launch {
            job.start().forEach { send(it) }
            delay(1_000)
            send(Cmd.query)
            delay(1_500)
            job.onConfig(console.sensorConfig?.number, console.bridgeState.targetOrNull).forEach { send(it) }
            val until = System.currentTimeMillis() + 8_000
            while (System.currentTimeMillis() < until &&
                !console.bridgeState.targetOrNull.equals(other, ignoreCase = true)
            ) {
                delay(300)
            }
            job.onLinked(console.bridgeState.targetOrNull).forEach { send(it) }
            delay(1_000)
            send(Cmd.query)
            delay(1_500)
            job.onConfig(console.sensorConfig?.number, console.bridgeState.targetOrNull)
            if (job.phase == SensorSwapJob.Phase.DONE) {
                console.startMac = other.uppercase()
                console.finishMac = here.uppercase()
                console.banner = "Готово: старт — ${SensorAddresses.short(other)}, финиш — ${SensorAddresses.short(here)}. Мост подключён к стартовому"
            } else {
                console.banner = job.failure ?: "Роли датчиков не поменялись"
            }
            publish()
            savePrefs()
        }
    }

    fun loadJournal(full: Boolean) {
        console.logSyncing = true
        console.logReceived = 0
        console.logImported = 0
        send(if (full) "@log 0" else "@log ${console.syncedSeq}")
        publish()
    }

    fun pultSetAll(seconds: Int) {
        val sec = seconds.coerceIn(1, 600)
        console.pultDefaultInterval = sec
        console.pultIntervals.clear()
        send(PultCommands.applyAll(sec))
        publish()
    }

    fun pultSetBibInterval(bib: Int, seconds: Int) {
        if (bib <= 0) return
        console.pultIntervals[bib] = seconds.coerceIn(1, 600)
        send(PultCommands.setInterval(bib, seconds.coerceIn(1, 600)))
        publish()
    }

    /** Номер снова идёт с общим интервалом: та же команда `@pult I`, секунды — общие. */
    fun pultClearBibInterval(bib: Int) {
        console.pultIntervals.remove(bib)
        send(PultCommands.setInterval(bib, console.pultDefaultInterval.coerceIn(1, 600)))
        publish()
    }

    fun clearLog() {
        console.log.clear()
        console.logTimes.clear()
        publish()
    }

    fun onboardingPending(): Boolean = !prefs.getBoolean(FirstRun.PREF, false)

    fun finishOnboarding() {
        prefs.edit().putBoolean(FirstRun.PREF, true).apply()
    }

    fun courseVideos(): List<String> {
        val dir = File(getApplication<Application>().filesDir, "FinishVideos")
        return dir.listFiles()
            ?.filter { it.isFile && it.extension.equals("mp4", true) && !it.name.startsWith("seg-") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { it.name }
            ?: emptyList()
    }

    fun courseCode(which: Int): String =
        prefs.getString(if (which == 1) "coach.two.first" else "coach.two.second", "").orEmpty()

    fun saveCourseCode(which: Int, value: String) {
        prefs.edit().putString(if (which == 1) "coach.two.first" else "coach.two.second", value).apply()
    }

    /** Кнопка «Смотреть обе трассы». Тесты и сборка APK этот запрос не вызывают. */
    fun loadTwoCourses(first: String, second: String, done: (TwoCoursesMerge.View) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val left = SessionCodes.urls(first).firstOrNull()?.let { readSession(it) }.orEmpty()
            val right = SessionCodes.urls(second).firstOrNull()?.let { readSession(it) }.orEmpty()
            val sides = listOf(TwoCoursesMerge.side(left, 1), TwoCoursesMerge.side(right, 2))
            val view = TwoCoursesMerge.View(
                sides,
                TwoCoursesMerge.rows(sides[0].rows, sides[1].rows),
            )
            withContext(Dispatchers.Main) { done(view) }
        }
    }

    private fun readSession(url: String): String =
        runCatching { java.net.URL(url).openStream().bufferedReader().use { it.readText() } }.getOrDefault("")

    /** Кнопка погоды. Тесты и сборка APK Open-Meteo не вызывают. */
    fun fetchWeather(done: (WeatherNow.Now?, String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val spot = lastLocation()
            if (spot == null) {
                withContext(Dispatchers.Main) { done(null, ProtocolMenu.WEATHER_NO_PLACE) }
                return@launch
            }
            val (lat, lon) = spot
            val body = runCatching { java.net.URL(WeatherNow.url(lat, lon)).readText() }.getOrNull()
            val parsed = body?.let { WeatherNow.parse(it) }
            val error = when {
                body == null -> ProtocolMenu.WEATHER_OFFLINE
                parsed == null -> ProtocolMenu.WEATHER_BAD
                else -> null
            }
            withContext(Dispatchers.Main) { done(parsed, error) }
        }
    }

    private fun lastLocation(): Pair<Double, Double>? {
        val manager = getApplication<Application>().getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
            ?: return null
        val providers = listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)
        val point = providers.firstNotNullOfOrNull { name ->
            runCatching { manager.getLastKnownLocation(name) }.getOrNull()
        } ?: return null
        return point.latitude to point.longitude
    }

    /** Пишет открытый список и его порядок. Эталон и «на сегодня» вместе не заполняются. */
    private fun placeOnActive(list: List<ru.fotofinish.splittime.protocol.Athlete>, replaceOrder: Boolean) {
        val savedId = roster.selectedSaved
        if (roster.source == ru.fotofinish.splittime.protocol.RosterSource.SAVED && savedId != null) {
            roster.writeSaved(savedId, list, replace = false)
        } else {
            roster.writeToday(list)
        }
        val bibs = list.map { it.bib }
        val kept = if (replaceOrder) {
            bibs
        } else {
            val have = (if (roster.exclusiveOrder) roster.order else roster.queue().map { it.bib }).toMutableList()
            bibs.forEach { if (it !in have) have += it }
            have
        }
        roster.rememberOrder(kept, exclusive = true)
    }

    /** Порядок строк становится стартовым списком. Команду старта датчику это не шлёт. */
    fun applyStartList(text: String): String {
        val list = StartList.athletes(text)
        if (list.isEmpty()) {
            console.banner = "В списке нет строк с номером, фамилией, именем, годом и полом"
            publish()
            return console.banner.orEmpty()
        }
        placeOnActive(list, replaceOrder = true)
        saveRoster()
        console.banner = "Старт-лист: ${list.size}. Порядок записан, соревнование не начато."
        publish()
        return console.banner.orEmpty()
    }

    /** Порядок из предпросмотра Excel или CSV. Команду старта датчику это не шлёт и гонку не открывает. */
    fun applyImported(list: List<ru.fotofinish.splittime.protocol.Athlete>, replace: Boolean = false): String {
        if (list.isEmpty()) return "В списке никого нет"
        placeOnActive(list, replaceOrder = replace)
        saveRoster()
        console.banner = "Старт-лист: ${roster.order.size}. Порядок записан, соревнование не начато."
        publish()
        return console.banner.orEmpty()
    }

    fun deleteAthlete(bib: Int) {
        roster.remove(bib)
        saveRoster()
        publish()
    }

    fun saveAthlete(athlete: ru.fotofinish.splittime.protocol.Athlete, previous: Int? = null) {
        val clean = athlete.trimmed()
        if (previous != null && previous != clean.bib) roster.remove(previous)
        roster.upsert(clean)
        saveRoster()
        publish()
    }

    fun courseVideoPath(name: String): String? {
        if (name.contains('/') || name.contains('\\') || !name.endsWith(".mp4", true)) return null
        val file = File(File(getApplication<Application>().filesDir, "FinishVideos"), name)
        return file.takeIf { it.isFile }?.absolutePath
    }

    /** Живая сессия другого тренера. Вызывается только с открытого экрана, не при сборке. */
    fun fetchCoachSession(input: String, done: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val url = SessionCodes.urls(input).firstOrNull()
            val body = if (url == null) "" else readSession(url)
            withContext(Dispatchers.Main) { done(body) }
        }
    }

    fun pultClearEvents() {
        console.pult.clearEvents()
        publish()
    }

    fun pultEnqueue(bib: Int) {
        if (bib <= 0 || !console.pult.online) return
        send(PultCommands.enqueue(bib))
    }

    fun pultRemove(bib: Int) {
        send(PultCommands.remove(bib))
    }

    fun pultLoadList(replace: Boolean) {
        if (!console.pult.online || console.observer) {
            console.banner = "Список на пульт отправляет телефон оператора, когда пульт на связи"
            publish()
            return
        }
        if (replace && console.pult.waitingGate != null) {
            console.banner = "Заменить очередь во время отсчёта пульт не даст"
            publish()
            return
        }
        val bibs = roster.queue().map { it.bib }
        val takes = pultVersionAtLeast(console.pult.firmware, 2, 2)
        val cmds = PultCommands.planStartList(
            bibs, replace, console.pult.queue.map { it.bib },
            console.course.map { it.bib }.toSet() + console.pult.onCourse.toSet(), takes,
        )
        if (cmds.isEmpty()) {
            console.banner = "В список пульта некого добавить"
            publish()
            return
        }
        if (replace) console.pult.queue.clear()
        sendSequence(cmds, if (takes) 400 else 500)
        console.banner = "Пульт: стартовый список, команд ${cmds.size}"
        publish()
    }

    fun pultCorrect(was: Int, now: Int) {
        if (!console.pult.online || console.observer || now <= 0) return
        send(PultCommands.correctFinish(was, now))
        val course = console.course.mapNotNull { starter ->
            val at = starter.crossedAt ?: return@mapNotNull null
            starter.bib to ((System.currentTimeMillis() - at) / 1000).toInt()
        }
        if (course.isNotEmpty()) send(PultCommands.courseCommand(course))
    }

    fun answerOperator(allow: Boolean) {
        send(if (allow) OperatorGate.allow() else OperatorGate.deny())
        console.operatorRequest = null
        console.banner = if (allow) "Роль оператора отдана" else "Роль оператора остаётся здесь"
        publish()
    }

    fun becomeOperator() {
        send(OperatorGate.ask())
        console.banner = "Запрос роли отправлен — ждём подтверждения оператора"
        publish()
    }

    fun startCompetition(
        name: String,
        attempts: Int,
        reverseTop: Int,
        byBest: Boolean,
        interval: Int = 0,
        group: String? = null,
        dnfContinue: Boolean = false,
        startList: List<Int> = emptyList(),
        format: String? = null,
    ) {
        if (console.role == PhoneRole.WATCH) {
            console.banner = "Роль «Я смотрю»: начать соревнование нельзя. Смените роль на вкладке «Тренировка»."
            publish()
            return
        }
        val queued = if (startList.isNotEmpty()) startList else if (roster.exclusiveOrder) roster.order else emptyList()
        if (queued.isEmpty() || name.isBlank()) {
            console.banner = "Сначала составьте старт-лист"
            publish()
            return
        }
        val knockout = format == "parallel" || format == "cross"
        val runs = if (knockout) attempts.coerceIn(1, 3) else attempts.coerceIn(2, 3)
        console.competition = Competition(
            id = java.util.UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Соревнование" },
            attempts = runs,
            reverseTop = reverseTop.coerceAtLeast(0),
            startList = queued,
            ranksByBest = byBest || runs <= 1,
            interval = interval.takeIf { it > 0 },
            group = group?.trim()?.ifBlank { null },
            dnfContinue = dnfContinue,
            format = format?.takeIf { it == "parallel" || it == "cross" },
        )
        compName = console.competition?.name ?: compName
        roster.rememberOrder(queued, exclusive = true)
        saveRoster()
        publish()
    }

    /** Очередь старта: идущее соревнование, иначе составленный старт-лист, иначе открытый список. */
    fun draftStartBibs(): List<Int> {
        console.competition?.startList?.takeIf { it.isNotEmpty() }?.let { return it }
        if (roster.exclusiveOrder && roster.order.isNotEmpty()) return roster.order
        return roster.activePeople().map { it.bib }
    }

    fun saveStartList(bibs: List<Int>) {
        val meet = console.competition
        if (meet != null) {
            console.competition = meet.withStartList(bibs)
            saveRace()
            console.banner = "Старт-лист: ${bibs.size}."
        } else {
            roster.rememberOrder(bibs, exclusive = true)
            saveRoster()
            console.banner = "Старт-лист: ${bibs.size}. Порядок записан, соревнование не начато."
        }
        publish()
    }

    fun nextAttempt() {
        val c = console.competition ?: return
        if (c.run >= c.attempts) return
        console.competition = c.copy(run = c.run + 1)
        publish()
    }

    fun endCompetition() {
        if (console.role == PhoneRole.WATCH) return
        console.competition = null
        if (trainingOpen()) {
            endTraining()
        } else {
            val hadRiders = console.course.isNotEmpty()
            console.course.clear()
            if (hadRiders && console.resetAllowed()) send(Cmd.reset)
            publish()
        }
    }

    fun showFederation() {
        federation = FederationProtocol.text(
            console.results, console.competition?.name ?: "СплитТайм SBL",
            System.currentTimeMillis(), roster::athlete,
        )
        publish()
    }

    fun hideFederation() {
        federation = null
        publish()
    }

    fun setVoice(on: Boolean) {
        voiceOn = on
        prefs.edit().putBoolean("voice", on).apply()
        if (on && tts == null) openVoice()
        publish()
    }

    fun setVoiceCall(on: Boolean) {
        voiceCallOn = on
        prefs.edit().putBoolean(StartInterval.CALL_KEY, on).apply()
        publish()
    }

    fun setIntervalBeeps(on: Boolean) {
        intervalBeepsOn = on
        prefs.edit().putBoolean(StartInterval.BEEPS_KEY, on).apply()
        publish()
    }

    fun setLiveBoard(on: Boolean) {
        liveBoardOn = on
        prefs.edit().putBoolean(LiveBoard.ENABLED_KEY, on).apply()
        if (!on) liveShown = null
        publish()
    }

    fun setCrashReports(on: Boolean) {
        crashReportsOn = on
        crashTestSent = false
        prefs.edit().putBoolean(CrashReports.ENABLED_KEY, on).apply()
        publish()
    }

    fun sendCrashTest() {
        if (!crashReportsOn) return
        crashTestSent = true
        queueCrash(CrashReports.test())
        publish()
    }

    fun setDiskClient(id: String) {
        prefs.edit().putString(YandexDiskApi.CLIENT_KEY, id.trim()).apply()
        publish()
    }

    fun diskAuthorizeUrl(): String? =
        YandexDiskApi.authorizeUrl(prefs.getString(YandexDiskApi.CLIENT_KEY, "").orEmpty())

    fun signInDisk(token: String) {
        val saved = token.trim()
        if (saved.isEmpty()) return
        prefs.edit().putString(YandexDiskApi.TOKEN_KEY, saved).apply()
        diskMessage = "Вход в Яндекс Диск выполнен."
        publish()
    }

    fun signOutDisk() {
        prefs.edit().remove(YandexDiskApi.TOKEN_KEY).apply()
        diskMessage = ""
        publish()
    }

    /** Выгрузка архива тренировки на Диск. Запрос уходит только с этой кнопки. */
    fun uploadToDisk(publishLink: Boolean = false, ids: Set<Long>? = null) {
        val token = prefs.getString(YandexDiskApi.TOKEN_KEY, null)?.trim().orEmpty()
        if (token.isEmpty()) {
            diskMessage = YandexDiskApi.NOT_SIGNED_IN
            publish()
            return
        }
        val at = trainingStart() ?: System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date(at))
        val day = stamp.substringBefore(' ')
        val time = stamp.substringAfter(' ')
        val folder = YandexDiskApi.folderName(day, time)
        val title = (console.competition?.name ?: console.variant.title).replace("/", "-")
        val who = { bib: Int -> roster.athlete(bib) }
        val source = if (ids == null) console.results else console.results.filter { it.id in ids }
        val rows = ProtocolPdf.standings(source, { bib -> roster.athlete(bib)?.name.orEmpty() })
        val json = source.joinToString(prefix = "[", postfix = "]") { row ->
            """{"id":${row.id},"bib":${row.bib ?: "null"},"time":${row.seconds?.let { "\"${TimeFormat.format(it)}\"" } ?: "null"},"mode":"${row.mode.replace("\"", "")}"}"""
        }
        val files = listOf(
            "$title.csv" to protocolCsv(ids).toByteArray(Charsets.UTF_8),
            "$title.xlsx" to TrainingWorkbook.xlsx(source, who, stamp, title),
            "$title.pdf" to ProtocolPdf.colored(title, rows, stamp, logoBytes()),
            "$title.json" to json.toByteArray(Charsets.UTF_8),
        )
        viewModelScope.launch(Dispatchers.IO) {
            val message = runCatching { putOnDisk(token, folder, files, publishLink) }.getOrElse {
                "Не удалось отправить. Проверьте интернет."
            }
            withContext(Dispatchers.Main) {
                if (message == YandexDiskApi.UNAUTHORIZED) {
                    prefs.edit().remove(YandexDiskApi.TOKEN_KEY).apply()
                }
                diskMessage = message
                publish()
            }
        }
    }

    fun ribbonLines(): List<String> = ReceiptRibbon.lines(console.results) { roster.athlete(it) }

    fun ribbonTitle(): String = console.competition?.name ?: console.variant.title

    fun setLaneTime(lane: Int, text: String) {
        val row = console.heat.lanes.firstOrNull { it.id == lane } ?: return
        val trimmed = text.trim()
        row.text = trimmed.ifBlank { null }
        row.seconds = trimmed.takeIf { it.isNotEmpty() }?.let { TimeFormat.seconds(it) }
        publish()
    }

    fun reorderToday(bibs: List<Int>) {
        roster.rememberOrder(bibs, exclusive = true)
        saveRoster()
        publish()
    }

    fun setCloudMinute(on: Boolean) {
        prefs.edit().putString("cloud.minute", if (on) "1" else "0").apply()
    }

    fun setLaneBib(lane: Int, bib: Int) {
        val id = console.heat.setBib(bib, lane)
        if (id != null) {
            val row = console.results.firstOrNull { it.id == id }
            if (row != null) console.editResult(id, bib.toString(), row.display)
        }
        publish()
    }

    fun lanePlace(lane: Int): Pair<Int, Double>? = console.heat.place(lane)

    fun putOnLanes(bibs: List<Int>) {
        if (bibs.isEmpty()) return
        val count = bibs.size.coerceIn(1, console.heat.maxLanes)
        if (console.heat.laneCount < count) console.heat.laneCount = count
        bibs.take(count).forEachIndexed { index, bib -> console.heat.setBib(bib, index + 1) }
        publish()
    }

    fun laneText(bib: Int): String? = console.heat.lanes.firstOrNull { it.bib == bib }?.text

    fun dismissPultRefusal() {
        console.clearPultRefusal()
        publish()
    }

    fun goalSeconds(bib: Int): Double? = goals.goal(bib, trainingStart(), trainingOpen())

    private val courseBook = ArrayList<ru.fotofinish.splittime.protocol.CourseRuns.Clip>()
    private var lockedRuns: Pair<String, String>? = null

    fun courseClips(): List<ru.fotofinish.splittime.protocol.CourseRuns.Clip> = courseBook.toList()

    fun saveRun(file: String, bib: Int?, start: Long, end: Long) {
        courseBook.removeAll { it.file == file }
        courseBook.add(0, ru.fotofinish.splittime.protocol.CourseRuns.Clip(file, bib, start, end))
        publish()
    }

    fun deleteRun(file: String) {
        courseBook.removeAll { it.file == file }
        publish()
    }

    fun setRunBib(file: String, bib: Int?) {
        val index = courseBook.indexOfFirst { it.file == file }
        if (index < 0) return
        val clean = bib?.takeIf { it in 1..999 }
        courseBook[index] = courseBook[index].copy(bib = clean)
        publish()
    }

    fun lockRuns(first: String, second: String): Boolean {
        val pair = ru.fotofinish.splittime.protocol.CourseRuns.lock(first, second) ?: return false
        lockedRuns = pair
        publish()
        return true
    }

    fun lockedRunNames(): Pair<String, String>? = lockedRuns

    fun clipFor(row: ru.fotofinish.splittime.protocol.ProtocolEntry): ru.fotofinish.splittime.protocol.CourseRuns.Clip? =
        ru.fotofinish.splittime.protocol.CourseRuns.match(courseBook, row)

    fun speedLine(seconds: Double?): String? = ru.fotofinish.splittime.protocol.CourseRuns.speedLine(seconds)

    fun readSessionText(url: String, done: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val text = readSession(url)
            withContext(Dispatchers.Main) { done(text) }
        }
    }

    /** Сессия другого телефона: fotofinish://coach, ссылка или уже готовый session.json. */
    fun watchSession(input: String, done: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val url = coachSessionUrl(input)
            val body = if (url == null) "" else readSession(url)
            val text = when {
                url == null -> "Жду ведущий телефон…"
                body.isBlank() -> "Сессия ещё не открылась"
                else -> ru.fotofinish.splittime.protocol.SessionGlance.lines(body)
            }
            withContext(Dispatchers.Main) { done(text) }
        }
    }

    private fun coachSessionUrl(input: String): String? {
        val raw = SessionCodes.urls(input).firstOrNull() ?: return null
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            return SessionCodes.urls(raw).firstOrNull() ?: raw
        }
        return raw
    }

    fun setLaneCount(count: Int) {
        console.heat.laneCount = count
        publish()
    }

    fun setAllOnFinish(on: Boolean) {
        console.heat.allOnFinish = on
        publish()
    }

    fun clearHeatTimes() {
        console.heat.lanes.forEach { lane ->
            lane.seconds = null
            lane.text = null
            lane.resultId = null
        }
        publish()
    }

    fun nextHeat() {
        console.heat.nextHeat()
        publish()
    }

    /** Параллельный старт на iPhone — только «#T», без номера. Новый заезд, затем взвод. */
    fun armParallel() {
        if (System.currentTimeMillis() < modeBusyUntil) return
        if (console.pultOwnsStarts() || console.role != PhoneRole.START) return
        console.heat.newHeat()
        console.heat.markStart(System.currentTimeMillis())
        send(Cmd.sync)
        publish()
    }

    fun setCompName(name: String) {
        compName = name
    }

    fun competitionStandings(): List<ru.fotofinish.splittime.protocol.Standing> {
        val meet = console.competition ?: return emptyList()
        return CompetitionRules.standings(meet, console.results) { bib -> roster.athlete(bib)?.group }
    }

    private fun standingsText(): String {
        val c = console.competition ?: return ""
        return CompetitionRules.standings(c, console.results) { bib -> roster.athlete(bib)?.let { "${it.gender.mark}, ${it.birthYear}" } }
            .joinToString("\n") { row ->
                val place = row.place?.toString() ?: "—"
                val total = row.total?.let { FisTime.format(it) } ?: ""
                "$place  № ${Cmd.pad(row.bib, 3)}  $total"
            }
    }

    private fun sessionJson(): String = SessionPage.json(
        title = console.competition?.name ?: "Тренировка",
        coach = editorName(),
        updated = System.currentTimeMillis(),
        results = console.results,
        course = ru.fotofinish.splittime.protocol.SharedCourse.snapshot(
            console.variant,
            console.course,
            console.heat.lanes,
            console.lastIntervalStart ?: console.heat.heatStartedAt ?: System.currentTimeMillis(),
        ),
        competition = console.competition?.name,
        roster = roster.master,
        today = roster.today.map { it.bib },
    )

    private fun phoneBattery(): Pair<Int, Boolean>? {
        val app = getApplication<Application>()
        val manager = app.getSystemService(android.content.Context.BATTERY_SERVICE) as BatteryManager
        val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (percent < 0) return null
        val sticky = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return percent to charging
    }

    private fun speakLatest() {
        val newest = console.results.maxByOrNull { it.id } ?: return
        if (spokenId == 0L) {
            spokenId = newest.id
            return
        }
        if (newest.id <= spokenId || newest.demo) return
        spokenId = newest.id
        publishCloud()
        if (finishSoundOn) beepFinish()
        if (finishVibrationOn) buzzFinish()
        if (!voiceOn) return
        val pool = console.results.filter { it.seconds != null && it.competitionId == newest.competitionId && !it.demo }
        val place = pool.sortedBy { it.seconds }.indexOfFirst { it.id == newest.id }.let { if (it < 0) null else it + 1 }
        val phrase = Announcer.resultText(newest.bib, newest.seconds, newest.display, place)
        tts?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "finish-${newest.id}")
    }

    private fun beepFinish() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            viewModelScope.launch {
                delay(200)
                tone.release()
            }
        }
    }

    private fun buzzFinish() {
        val app = getApplication<Application>()
        val vib = app.getSystemService(Vibrator::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            vib.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun publishCloud() {
        val bucket = prefs.getString("cloud.bucket", "").orEmpty().trim()
        val access = prefs.getString("cloud.key", "").orEmpty().trim()
        val secret = prefs.getString("cloud.secret", "").orEmpty().trim()
        if (prefs.getBoolean("cloud.on", false) && bucket.isNotEmpty() && access.isNotEmpty() && secret.isNotEmpty()) {
            val body = sessionJson().toByteArray(Charsets.UTF_8)
            val folder = prefs.getString("cloud.folder", "live").orEmpty().ifBlank { "live" }
            val signed = S3Signer.put(bucket, "$folder/session.json", body, access, secret, amzNow())
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    val conn = URL(signed.url).openConnection() as HttpURLConnection
                    conn.requestMethod = "PUT"
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("x-amz-acl", "public-read")
                    conn.setRequestProperty("x-amz-content-sha256", signed.payloadHash)
                    conn.setRequestProperty("x-amz-date", signed.amzDate)
                    conn.setRequestProperty("Authorization", signed.authorization)
                    conn.doOutput = true
                    conn.outputStream.use { it.write(signed.body) }
                    conn.responseCode
                    conn.disconnect()
                }
            }
        }
        val token = prefs.getString("tg.token", "").orEmpty().trim()
        val chat = prefs.getString("tg.chat", "").orEmpty().trim()
        if (prefs.getBoolean("tg.on", false) && token.isNotEmpty() && chat.isNotEmpty()) {
            val table = TelegramText.table(
                listOf("№", "Результат"),
                console.results.take(20).map { listOf(it.bib?.toString() ?: "", it.display) },
            )
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    val conn = URL("https://api.telegram.org/bot$token/sendMessage").openConnection() as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.doOutput = true
                    val payload = """{"chat_id":${TelegramText.esc(chat).let { if (it.toLongOrNull() != null) it else "\"$it\"" }},"text":${jsonString(table)}}"""
                    conn.outputStream.use { it.write(payload.toByteArray()) }
                    conn.responseCode
                    conn.disconnect()
                }
            }
        }
    }

    fun setCloud(on: Boolean, bucket: String, key: String, secret: String, folder: String = "") {
        val editor = prefs.edit().putBoolean("cloud.on", on)
        if (bucket.isNotBlank()) editor.putString("cloud.bucket", bucket.trim())
        if (key.isNotBlank()) editor.putString("cloud.key", key.trim())
        if (secret.isNotBlank()) editor.putString("cloud.secret", secret.trim())
        if (folder.isNotBlank()) editor.putString("cloud.folder", folder.trim())
        editor.apply()
        val storedBucket = prefs.getString("cloud.bucket", "").orEmpty()
        val storedKey = prefs.getString("cloud.key", "").orEmpty()
        val storedSecret = prefs.getString("cloud.secret", "").orEmpty()
        if (on) publishCloud()
        console.banner = if (storedBucket.isBlank() || storedKey.isBlank() || storedSecret.isBlank()) {
            "Яндекс Облако: нужны бакет и ключи. Без них ничего не отправляется."
        } else "Снимок отправлен в бакет, если ключи верные"
        publish()
    }

    fun setTelegram(on: Boolean, token: String, chat: String) {
        val editor = prefs.edit().putBoolean("tg.on", on)
        if (token.isNotBlank()) editor.putString("tg.token", token.trim())
        if (chat.isNotBlank()) editor.putString("tg.chat", chat.trim())
        editor.apply()
        if (on) publishCloud()
        publish()
    }

    private fun amzNow(): String {
        val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(java.time.ZoneOffset.UTC)
        return fmt.format(java.time.Instant.now())
    }

    private fun jsonString(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    fun applyScoreboard() {
        val here = console.bridgeState.targetOrNull
        val why = ScoreboardJob.reject(
            console.demo, transportReady() || console.demo, console.observer,
            console.course.isEmpty(), console.pultOwnsStarts(),
            console.bridgeState.isConnected && here.equals(console.startMac, ignoreCase = true),
            console.sensorConfig?.number, console.finishMac, here,
        )
        if (why != null || here == null || console.finishMac == null) {
            console.banner = why ?: "Финишный датчик ещё не известен"
            publish()
            return
        }
        val job = ScoreboardJob(ScoreboardPlace.from(console.settings.board), here, console.finishMac!!)
        viewModelScope.launch {
            var commands = job.start()
            val until = System.currentTimeMillis() + 60_000
            while (commands.isNotEmpty() && job.phase != ScoreboardJob.Phase.DONE &&
                job.phase != ScoreboardJob.Phase.FAILED && System.currentTimeMillis() < until
            ) {
                commands.forEach { send(it) }
                when (job.phase) {
                    ScoreboardJob.Phase.START_BOARD, ScoreboardJob.Phase.FINISH_BOARD -> {
                        delay(900)
                        send(Cmd.query)
                        delay(1_500)
                        commands = job.onConfig(console.sensorConfig?.board, console.sensorConfig?.number)
                    }
                    ScoreboardJob.Phase.FINISH_ID -> {
                        delay(400)
                        send(Cmd.query)
                        delay(1_500)
                        commands = job.onConfig(console.sensorConfig?.board, console.sensorConfig?.number)
                    }
                    ScoreboardJob.Phase.TO_FINISH, ScoreboardJob.Phase.TO_START -> {
                        val want = if (job.phase == ScoreboardJob.Phase.TO_FINISH) job.finishMac else job.startMac
                        val end = System.currentTimeMillis() + 12_000
                        while (System.currentTimeMillis() < end &&
                            !console.bridgeState.targetOrNull.equals(want, ignoreCase = true)
                        ) delay(300)
                        commands = if (console.bridgeState.targetOrNull.equals(want, ignoreCase = true)) {
                            job.onLinked(console.bridgeState.targetOrNull)
                        } else job.linkTimedOut()
                    }
                    else -> break
                }
            }
            console.banner = job.success ?: job.failure ?: "Табло не настроено"
            publish()
        }
    }

    fun setBracketSize(size: Int) {
        bracketSize = listOf(4, 8, 16, 32).firstOrNull { it == size } ?: 8
        publish()
    }

    fun makeBracket(cross: Boolean, size: Int? = null) {
        val order = console.results.filter { it.seconds != null && it.bib != null }
            .groupBy { it.bib }
            .entries
            .sortedBy { it.value.minOf { row -> row.seconds ?: Double.MAX_VALUE } }
            .mapNotNull { it.key }
        val picked = size ?: bracketSize
        bracketSize = listOf(32, 16, 8, 4).firstOrNull { it == picked } ?: listOf(32, 16, 8, 4).firstOrNull { it <= order.size.coerceAtLeast(4) } ?: 4
        val seeds = if (order.isEmpty()) roster.activePeople().map { it.bib } else order
        bracket = Bracket.make(if (cross) KnockoutFormat.SNOWBOARD_CROSS else KnockoutFormat.PARALLEL, seeds, bracketSize)
        bracketText = bracketLines(bracket!!)
        publish()
    }

    /** Итог заезда сетки: для параллели два времени (или dnf/dsq/dns), для кросса — место. */
    fun saveHeat(id: String, fields: Map<Int, Pair<String, String>>) {
        val grid = bracket ?: return
        val outcome = HeatOutcome()
        fields.forEach { (bib, pair) ->
            outcome[bib] = if (grid.format == KnockoutFormat.PARALLEL) {
                HeatEntry.fromText(pair.first, pair.second)
            } else {
                HeatEntry.fromPlace(pair.first)
            }
        }
        grid.outcomes[id] = outcome
        bracketText = bracketLines(grid)
        publish()
    }

    fun setBenchmark(bib: Int) = setBenchmarkFor(armedBib(), bib)

    fun setBenchmarkFor(athlete: Int, ref: Int) {
        if (athlete == 0) return
        benchmarks.set(athlete, ref.takeIf { it != 0 })
        publish()
    }

    fun setGoal(text: String): String = setGoalFor(armedBib(), text)

    fun setGoalFor(bib: Int, text: String): String {
        val message = GoalSave.message(bib, text)
        if (bib != 0 && (GoalSave.keeps(text) || text.isBlank())) {
            goals.set(bib, text, trainingStart(), trainingOpen())
        }
        console.banner = message
        publish()
        return message
    }

    fun beginTraining() {
        val now = System.currentTimeMillis()
        val start = trainings.begin(now, trainingStart(), endedAt())
        goals.adopt(now)
        console.course.clear()
        prefs.edit()
            .putLong("training.start", start)
            .remove("training.end")
            .remove("training.autoEnded")
            .remove("training.afterEndDismissed")
            .remove("training.afterEndDismissedIDs")
            .remove("training.afterEndDismissedRiders")
            .remove("training.verifiedUntil")
            .remove("training.starts")
            .putInt("race.nextBib", 1)
            .apply()
        roster.rememberOrder(emptyList())
        saveRoster()
        if (console.resetAllowed()) send(Cmd.reset)
        publish()
    }

    fun endTraining() {
        if (console.role == PhoneRole.WATCH) return
        val hadRiders = console.course.isNotEmpty()
        val start = trainingStart()
        val rows = trainingWindow(start, null)
        summaryIds = rows.map { it.id }.toSet()
        val built = ru.fotofinish.splittime.protocol.TrainingSummaryPage.build(
            items = rows,
            mode = console.variant.title,
            trainingStart = start,
            name = { bib -> roster.athlete(bib)?.name.orEmpty() },
            logoPng = logoBytes(),
        )
        val end = trainings.finish(System.currentTimeMillis(), start, prefs.contains("training.end")) ?: return
        prefs.edit().putLong("training.end", end).apply()
        val page = built?.let { shareSummary(it) }
        summaryPage = page?.let { written ->
            val file = File(exportDir(), "Итог_${written.fileDay}.html")
            file.writeText(written.html)
            written.copy(filePath = file.absolutePath)
        }
        if (page != null && cloudReady()) publishSummary(page)
        console.course.clear()
        if (hadRiders && console.resetAllowed()) send(Cmd.reset)
        publish()
    }

    fun dismissSummary() {
        summaryPage = null
        publish()
    }

    fun setLogo(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val app = getApplication<Application>()
                val src = app.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) } ?: return@runCatching false
                val (width, height) = TeamLogo.fitted(src.width, src.height)
                val scaled = if (width == src.width && height == src.height) src else Bitmap.createScaledBitmap(src, width, height, true)
                logoFile().outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (scaled !== src) scaled.recycle()
                true
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                logoFailed = !ok
                logoStamp += 1
                if (!ok) console.banner = "Не удалось прочитать картинку — выберите другую."
                publish()
            }
        }
    }

    fun resetLogo() {
        logoFile().delete()
        logoFailed = false
        logoStamp += 1
        publish()
    }

    fun logoPreview(): Bitmap? {
        val custom = logoFile()
        if (custom.exists()) return BitmapFactory.decodeFile(custom.absolutePath)
        return getApplication<Application>().resources.openRawResource(R.raw.club_logo).use { BitmapFactory.decodeStream(it) }
    }

    private fun logoFile() = java.io.File(getApplication<Application>().filesDir, TeamLogo.FILE_NAME)

    private fun logoBytes(): ByteArray {
        val custom = logoFile()
        if (custom.exists()) {
            val bytes = custom.readBytes()
            if (PngRgb.decode(bytes) != null) return bytes
        }
        return getApplication<Application>().resources.openRawResource(R.raw.club_logo).use { it.readBytes() }
    }

    private fun trainingStart(): Long? = prefs.getLong("training.start", 0L).takeIf { it > 0L }

    private fun endedAt(): Long? = prefs.getLong("training.end", 0L).takeIf { it > 0L }

    internal fun sessionBounds(): TrainingBounds = bounds()

    internal fun currentTrainingStart(): Long? = trainingStart()

    internal fun currentTrainingEnd(): Long? = endedAt()

    private fun bounds(): TrainingBounds = trainings.bounds(trainingStart(), endedAt())

    private fun trainingOpen(): Boolean {
        val start = trainingStart() ?: return false
        if (prefs.contains("training.end")) return false
        return AthleteGoals.sameDay(start, System.currentTimeMillis())
    }

    private fun liveJson(): String = LivePage.snapshot(
        items = console.results,
        onCourse = console.course,
        name = { bib -> roster.athlete(bib)?.name.orEmpty() },
        year = { bib -> roster.athlete(bib)?.birthYear?.takeIf { it > 0 } },
        now = System.currentTimeMillis(),
        benchmarks = benchmarks.all(),
        competition = console.competition,
        bracket = bracket,
        bounds = bounds(),
    )

    private fun dayBests(bib: Int): Map<String, Double> {
        val out = HashMap<String, Double>()
        console.results.forEach { row ->
            if (row.bib != bib || row.demo || row.seconds == null) return@forEach
            val key = bounds().seasonKey(row.at) + "|" + row.mode
            out[key] = minOf(out[key] ?: Double.POSITIVE_INFINITY, row.seconds)
        }
        return out
    }

    fun choicesFor(bib: Int): List<BenchmarkChoice> = choicesOf(bib)

    fun goalLineFor(bib: Int): String = goalOf(bib)

    fun benchmarkLineFor(bib: Int): String = benchmarkOf(bib)

    fun markRerun(id: Long) {
        if (console.markRerun(id)) publish()
    }

    private fun benchmarkChoices(): List<BenchmarkChoice> = choicesOf(armedBib())

    private fun choicesOf(bib: Int): List<BenchmarkChoice> {
        if (bib == 0) return emptyList()
        val me = roster.athlete(bib)?.birthYear ?: 0
        val others = AthleteBenchmark.sortedOthers(me, roster.master.toList(), bib)
        return listOf(BenchmarkChoice(0, "Ровесник (выберет приложение)")) + others.map { athlete ->
            BenchmarkChoice(athlete.bib, "№ ${Cmd.pad(athlete.bib, 3)} ${athlete.name}")
        }
    }

    private fun benchmarkCaption(): String = benchmarkOf(armedBib())

    private fun benchmarkOf(bib: Int): String {
        if (bib == 0) return ""
        val mine = dayBests(bib)
        val candidates = roster.master.map { athlete ->
            AthleteBenchmark.Candidate(athlete.bib, athlete.birthYear.takeIf { it > 0 }, dayBests(athlete.bib).keys)
        }
        val ref = benchmarks.ref(bib) ?: AthleteBenchmark.peer(
            bib,
            roster.athlete(bib)?.birthYear?.takeIf { it > 0 },
            candidates,
            mine.keys,
        )
        val who = ref?.let { "№ ${Cmd.pad(it, 3)} ${roster.athlete(it)?.name.orEmpty()}".trim() } ?: "не выбран"
        val gap = ref?.let { AthleteBenchmark.gaps(mine, dayBests(it)).lastOrNull() }
        val tail = if (gap == null) "" else {
            val percent = gap.second
            val sign = if (percent > 0) "+" else ""
            " · ${sign}${"%.1f".format(java.util.Locale.ROOT, percent)}%"
        }
        val picked = if (benchmarks.ref(bib) == null) "приложение выберет" else "выбран"
        return "Ориентир ($picked): $who$tail"
    }

    private fun goalCaption(): String = goalOf(armedBib())

    private fun goalOf(bib: Int): String {
        if (bib == 0) return ""
        val goal = goals.goal(bib, trainingStart(), trainingOpen())
        val last = console.results.filter { it.bib == bib }.maxByOrNull { it.at }
        val notes = if (last != null) RunComparison.notes(last, console.results, goal, bounds()) else emptyList()
        if (notes.isNotEmpty()) return notes.joinToString(" · ") { it.text }
        return goal?.let { "цель ${TimeFormat.format(it)}" }.orEmpty()
    }

    private fun openHeat(): HeatDraft? {
        val grid = bracket ?: return null
        val heat = grid.rounds().asSequence().flatMap { it.heats.asSequence() }
            .firstOrNull { it.ranking == null && it.bibs.size >= 2 } ?: return null
        return HeatDraft(heat.id, heat.title, heat.bibs, grid.format == KnockoutFormat.PARALLEL)
    }

    private fun bracketLines(grid: Bracket): String {
        val rounds = grid.rounds().joinToString("\n") { round ->
            round.title + ": " + round.heats.joinToString("; ") { heat ->
                heat.bibs.joinToString("–") { "№ ${Cmd.pad(it, 3)}" }.ifEmpty { "нет пары" } +
                    (heat.ranking?.let { " → " + it.joinToString("–") } ?: "")
            }
        }
        val places = grid.standings().joinToString("\n") { row ->
            val place = row.place?.toString() ?: "·"
            "$place  № ${Cmd.pad(row.bib, 3)}  ${row.stage}"
        }
        return grid.statusText + "\n" + rounds + if (places.isBlank()) "" else "\n" + places
    }

    private fun exportDir() = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }

    private fun cloudKeysReady(): Boolean {
        val bucket = prefs.getString("cloud.bucket", "").orEmpty().trim()
        val access = prefs.getString("cloud.key", "").orEmpty().trim()
        val secret = prefs.getString("cloud.secret", "").orEmpty().trim()
        return bucket.isNotEmpty() && access.isNotEmpty() && secret.isNotEmpty()
    }

    private fun coachShortCode(): String {
        if (!cloudKeysReady()) return ""
        val bucket = prefs.getString("cloud.bucket", "").orEmpty().trim()
        if (bucket.isEmpty()) return ""
        var token = prefs.getString("coach.token", null)
        if (token.isNullOrBlank()) {
            token = java.util.UUID.randomUUID().toString().replace("-", "").take(6)
            prefs.edit().putString("coach.token", token).apply()
        }
        return "$bucket/$token"
    }

    private fun parentsPageUrl(): String {
        if (!cloudKeysReady()) return ""
        return ru.fotofinish.splittime.protocol.ParentsLink.url(
            prefs.getString("cloud.bucket", "").orEmpty(),
            prefs.getString("cloud.folder", "live").orEmpty(),
        ).orEmpty()
    }

    private fun cloudReady(): Boolean = prefs.getBoolean("cloud.on", false) && cloudKeysReady()

    private fun shareSummary(page: ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page): ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page {
        if (!cloudReady()) return page
        val bucket = prefs.getString("cloud.bucket", "").orEmpty().trim()
        val url = ru.fotofinish.splittime.protocol.TrainingSummaryPage.archiveUrl(
            bucket,
            prefs.getString("cloud.folder", "live").orEmpty(),
            page.fileDay,
        )
        return page.copy(shareText = page.text + "\n\nРезультаты и протокол: " + url)
    }

    private fun publishSummary(page: ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page) {
        val bucket = prefs.getString("cloud.bucket", "").orEmpty().trim()
        val access = prefs.getString("cloud.key", "").orEmpty().trim()
        val secret = prefs.getString("cloud.secret", "").orEmpty().trim()
        if (bucket.isEmpty() || access.isEmpty() || secret.isEmpty()) return
        val folder = prefs.getString("cloud.folder", "live").orEmpty()
        val key = ru.fotofinish.splittime.protocol.TrainingSummaryPage.archiveKey(folder, page.fileDay)
        val signed = S3Signer.put(bucket, key, page.html.toByteArray(Charsets.UTF_8), access, secret, amzNow())
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val conn = URL(signed.url).openConnection() as HttpURLConnection
                conn.requestMethod = "PUT"
                conn.setRequestProperty("Content-Type", "text/html; charset=utf-8")
                conn.setRequestProperty("x-amz-acl", "public-read")
                conn.setRequestProperty("x-amz-content-sha256", signed.payloadHash)
                conn.setRequestProperty("x-amz-date", signed.amzDate)
                conn.setRequestProperty("Authorization", signed.authorization)
                conn.doOutput = true
                conn.outputStream.use { it.write(signed.body) }
                conn.responseCode
                conn.disconnect()
            }
        }
    }

    fun exportReports() {
        val title = console.competition?.name ?: console.variant.title
        val who = { bib: Int -> roster.athlete(bib) }
        val text = FederationProtocol.text(console.results, title, System.currentTimeMillis(), who)
        val dir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())
        File(dir, "Протокол_$stamp.txt").writeBytes(Windows1251.encode(text))
        File(dir, "Тренировка_$stamp.xlsx").writeBytes(
            TrainingWorkbook.xlsx(console.results, who, stamp, title),
        )
        val rows = ProtocolPdf.standings(console.results, { bib -> roster.athlete(bib)?.name.orEmpty() })
        File(dir, "Протокол_$stamp.pdf").writeBytes(ProtocolPdf.colored(title, rows, stamp, logoBytes()))
        console.banner = "Файлы в ${dir.absolutePath}: протокол Windows-1251, xlsx и pdf"
        publish()
    }

    /** Одна строка меню выгрузки «Протокола»: Excel, PDF, CSV или FIS XML. Файл пишется на телефон, в сеть ничего не уходит. */
    fun exportShare(
        kind: String,
        grouping: String = "",
        ids: Set<Long>? = null,
        discipline: String? = null,
        bySum: Boolean = false,
        at: Long = System.currentTimeMillis(),
    ) {
        val title = when {
            discipline.isNullOrBlank() -> console.competition?.name ?: console.variant.title
            discipline == "Все" || discipline == "Все виды" -> "Все виды"
            else -> discipline
        }
        val who = { bib: Int -> roster.athlete(bib) }
        val source = if (ids == null) console.results else console.results.filter { it.id in ids }
        val dir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date(at))
        val file = when (kind) {
            "xlsx" -> File(dir, "Тренировка_$stamp.xlsx").also {
                it.writeBytes(TrainingWorkbook.xlsx(source, who, stamp, title))
            }
            "pdf" -> {
                val who = { bib: Int -> roster.athlete(bib)?.name.orEmpty() }
                val mode = if (grouping.isBlank()) "По группам" else grouping
                val rows = if (mode == "Все вместе") {
                    ProtocolPdf.standings(source, who, bySum)
                } else {
                    ProtocolPdf.grouped(source, mode, who, { bib ->
                        val athlete = roster.athlete(bib)
                        when (mode) {
                            "По возрасту" -> athlete?.birthYear?.takeIf { it > 0 }?.toString() ?: "Год рождения не указан"
                            "По номерам", "По попыткам" -> ""
                            else -> athlete?.group ?: "Без группы"
                        }
                    }, bySum)
                }
                File(dir, "Протокол_$stamp.pdf").also {
                    it.writeBytes(ProtocolPdf.colored(title, rows, stamp, logoBytes()))
                }
            }
            "fis" -> File(dir, "FIS_$stamp.xml").also {
                it.writeText(ru.fotofinish.splittime.protocol.FisXml.make(source, who, at, bySum, event = title))
            }
            else -> File(dir, "Протокол_$stamp.csv").also { it.writeText(protocolCsv(ids)) }
        }
        console.banner = when (kind) {
            "xlsx" -> "Excel (.xlsx) — статистика и графики: ${file.name}"
            "pdf" -> "PDF — протокол с логотипом: ${file.name}"
            "fis" -> "FIS XML — для программ соревнований: ${file.name}"
            else -> "CSV — протокол (номера и попытки): ${file.name}"
        }
        publish()
    }

    fun seenBib(lines: List<String>): Int? {
        val known = roster.queue().map { it.bib }.toSet()
        return ru.fotofinish.splittime.protocol.BibRecognition.pick(
            ru.fotofinish.splittime.protocol.BibRecognition.numbers(lines),
            known,
        )
    }

    private fun openVoice() {
        tts = TextToSpeech(getApplication()) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale("ru", "RU")
        }
    }

    private fun watchInterval() {
        viewModelScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val comp = console.competition
                val interval = comp?.interval?.takeIf { it > 0 }
                val next = comp?.let {
                    CompetitionRules.waiting(it, console.results, console.course.map { starter -> starter.bib }).firstOrNull()
                }
                val step = StartInterval.tick(
                    interval, console.lastIntervalStart, now, next, intervalSecond, intervalCalledFor,
                )
                intervalSecond = step.second
                intervalCalledFor = step.calledFor
                if (step.call && next != null && voiceOn && voiceCallOn) {
                    val phrase = Announcer.callText(next, roster.athlete(next)?.name)
                    tts?.speak(phrase, TextToSpeech.QUEUE_ADD, null, "call-$next")
                }
                if ((step.beep || step.final) && intervalBeepsOn) tone(step.final)
                val caption = StartInterval.caption(interval, console.lastIntervalStart, now)
                val changed = caption.text != intervalLine || caption.tone != intervalTone
                intervalLine = caption.text
                intervalTone = caption.tone
                if (changed) publish() else refreshLiveBoard(now)
                delay(250)
            }
        }
    }

    private fun tone(final: Boolean) {
        runCatching {
            if (tones == null) tones = ToneGenerator(AudioManager.STREAM_ALARM, 80)
            tones?.startTone(if (final) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP, if (final) 280 else 90)
        }
        runCatching {
            val vibrator = getApplication<Application>().getSystemService(Vibrator::class.java) ?: return
            vibrator.vibrate(VibrationEffect.createOneShot(if (final) 45 else 18, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun refreshLiveBoard(now: Long = System.currentTimeMillis()) {
        runCatching {
            val app = getApplication<Application>()
            val manager = app.getSystemService(NotificationManager::class.java) ?: return
            if (!liveBoardOn) {
                if (liveShown != null) manager.cancel(LiveBoard.NOTIFICATION_ID)
                liveShown = null
                return
            }
            val card = LiveBoard.make(
                console.results.toList(),
                console.competition,
                console.course.toList(),
                console.variant.title,
                { bib -> roster.athlete(bib)?.name },
                now,
            )
            if (card == null) {
                if (liveShown != null) manager.cancel(LiveBoard.NOTIFICATION_ID)
                liveShown = null
                return
            }
            val text = LiveBoard.lines(card, now).joinToString("\n")
            if (text == liveShown) return
            liveShown = text
            if (Build.VERSION.SDK_INT >= 26) {
                val channel = NotificationChannel(LiveBoard.CHANNEL_ID, "Экран блокировки", NotificationManager.IMPORTANCE_DEFAULT)
                channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                manager.createNotificationChannel(channel)
            }
            val notification = Notification.Builder(app, LiveBoard.CHANNEL_ID)
                .setContentTitle(card.title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .build()
            manager.notify(LiveBoard.NOTIFICATION_ID, notification)
        }
    }

    private fun noteQuiet(problem: CrashReports.Problem, code: String? = null) {
        val run = {
            if (crashReportsOn && crashGate.allow(problem, System.currentTimeMillis())) {
                queueCrash(CrashReports.quiet(problem, code))
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run() else Handler(Looper.getMainLooper()).post(run)
    }

    private fun queueCrash(event: CrashReports.Event) {
        val dir = File(getApplication<Application>().filesDir, "crash-queue")
        CrashReports.write(dir, event)
        viewModelScope.launch(Dispatchers.IO) {
            if (postCrash(event)) File(dir, "${event.id}.json").delete()
        }
    }

    private fun postCrash(event: CrashReports.Event): Boolean = runCatching {
        val conn = URL(event.url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("X-Sentry-Auth", event.auth)
        conn.setRequestProperty("Content-Type", "application/json")
        conn.connectTimeout = 8_000
        conn.readTimeout = 8_000
        conn.doOutput = true
        conn.outputStream.use { it.write(event.body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        conn.disconnect()
        code in 200..299
    }.getOrDefault(false)

    private fun putOnDisk(token: String, folder: String, files: List<Pair<String, ByteArray>>, publishLink: Boolean): String {
        val made = YandexDiskApi.folderPut(folder)
        val folderReply = diskExchange(made.method, made.url, token, null)
        if (folderReply.first is YandexDiskApi.Reply.Unauthorized) return YandexDiskApi.UNAUTHORIZED
        val hasFolder = folderReply.first is YandexDiskApi.Reply.Ok
        for ((name, bytes) in files) {
            val path = YandexDiskApi.filePath(folder, name, hasFolder)
            val ask = YandexDiskApi.uploadGet(path)
            val upload = diskExchange(ask.method, ask.url, token, null)
            if (upload.first is YandexDiskApi.Reply.Unauthorized) return YandexDiskApi.UNAUTHORIZED
            if (upload.first !is YandexDiskApi.Reply.Ok) return diskFailure(upload.first)
            val href = YandexDiskApi.href(upload.second) ?: return diskFailure(YandexDiskApi.Reply.Bad)
            val sent = diskExchange("PUT", href, null, bytes)
            if (sent.first is YandexDiskApi.Reply.Unauthorized) return YandexDiskApi.UNAUTHORIZED
            if (sent.first !is YandexDiskApi.Reply.Ok) return diskFailure(sent.first)
        }
        val uploaded = if (hasFolder) {
            "Отправлено на Яндекс Диск: ${files.size} файла в папку «$folder»."
        } else {
            "Отправлено на Яндекс Диск: ${files.size} файла в папку приложения."
        }
        if (!publishLink || !hasFolder) return uploaded
        val ask = YandexDiskApi.publishPut(YandexDiskApi.folderPath(folder))
        val published = diskExchange(ask.method, ask.url, token, null)
        if (published.first is YandexDiskApi.Reply.Unauthorized) return YandexDiskApi.UNAUTHORIZED
        if (published.first !is YandexDiskApi.Reply.Ok) return diskFailure(published.first)
        val look = YandexDiskApi.publicGet(YandexDiskApi.folderPath(folder))
        val got = diskExchange(look.method, look.url, token, null)
        if (got.first is YandexDiskApi.Reply.Unauthorized) return YandexDiskApi.UNAUTHORIZED
        val url = YandexDiskApi.publicUrl(got.second)
        return if (url.isNullOrEmpty()) uploaded else ProtocolMenu.publishBody(url)
    }

    private fun diskFailure(reply: YandexDiskApi.Reply): String = when (reply) {
        is YandexDiskApi.Reply.Http -> {
            noteQuiet(CrashReports.Problem.DISK_UPLOAD, "HTTP ${reply.code}")
            YandexDiskApi.httpError(reply.code, reply.message)
        }
        YandexDiskApi.Reply.Bad -> {
            noteQuiet(CrashReports.Problem.DISK_UPLOAD, "bad response")
            YandexDiskApi.BAD_RESPONSE
        }
        else -> YandexDiskApi.BAD_RESPONSE
    }

    private fun diskExchange(method: String, url: String, token: String?, body: ByteArray?): Pair<YandexDiskApi.Reply, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 30_000
        conn.readTimeout = 30_000
        if (token != null) {
            conn.setRequestProperty("Authorization", YandexDiskApi.authorization(token))
            conn.setRequestProperty("Accept", "application/json")
        }
        if (body != null) {
            conn.doOutput = true
            conn.outputStream.use { it.write(body) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        val allow = if (method == "PUT" && url.contains("/resources?") && body == null) setOf(409) else emptySet()
        return YandexDiskApi.interpret(code, text, allow) to text
    }

    override fun onCleared() {
        finder.stop()
        wifiHold.stop()
        link.disconnect()
        ble.close()
        editServer.stop()
        tts?.shutdown()
        tones?.release()
        runCatching { getApplication<Application>().stopService(Intent(getApplication(), BridgeKeepAlive::class.java)) }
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
