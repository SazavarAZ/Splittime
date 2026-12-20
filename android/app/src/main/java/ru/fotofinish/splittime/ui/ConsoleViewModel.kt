package ru.fotofinish.splittime.ui

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import ru.fotofinish.splittime.protocol.Gender
import ru.fotofinish.splittime.protocol.GoalSave
import ru.fotofinish.splittime.protocol.HeatOutcome
import ru.fotofinish.splittime.protocol.JudgeConsole
import ru.fotofinish.splittime.protocol.LivePage
import ru.fotofinish.splittime.protocol.LiveSnap
import ru.fotofinish.splittime.protocol.LinkStrip
import ru.fotofinish.splittime.protocol.LineEnding
import ru.fotofinish.splittime.protocol.LineSplitter
import ru.fotofinish.splittime.protocol.LiveEdit
import ru.fotofinish.splittime.protocol.OperatorGate
import ru.fotofinish.splittime.protocol.RunComparison
import ru.fotofinish.splittime.protocol.PersistedRace
import ru.fotofinish.splittime.protocol.PhoneRole
import ru.fotofinish.splittime.protocol.ProtocolMenu
import ru.fotofinish.splittime.protocol.SessionCodes
import ru.fotofinish.splittime.protocol.TwoCoursesMerge
import ru.fotofinish.splittime.protocol.WeatherNow
import ru.fotofinish.splittime.protocol.SensorSetup
import ru.fotofinish.splittime.protocol.ProtocolEntry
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
import ru.fotofinish.splittime.protocol.SafeFile
import ru.fotofinish.splittime.protocol.SensorReply
import ru.fotofinish.splittime.protocol.SensorSettings
import ru.fotofinish.splittime.protocol.SensorSwapJob
import ru.fotofinish.splittime.protocol.SharedConditions
import ru.fotofinish.splittime.protocol.SharedSession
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
    val passwordChange: ru.fotofinish.splittime.protocol.PasswordChange? = null,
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
    val trialWarning: String = "",
    val trialOk: Boolean? = null,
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
    val operatorAsk: String? = null,
    val voiceOn: Boolean = false,
    val pultOnline: Boolean = false,
    val goalLine: String = "",
    val trainingOpen: Boolean = false,
    val bracket: Bracket? = null,
    val logoCustom: Boolean = false,
    val logoFailed: Boolean = false,
    val logoStamp: Int = 0,
    val summary: ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page? = null,
    /** Ссылка на выложенную страницу итога: появляется только после удачной публикации. */
    val summaryLink: String = "",
    val summaryError: String = "",
    val summaryPublishing: Boolean = false,
    /** false — наблюдатель и «Я смотрю»: страницу выкладывает ведущий телефон. */
    val summaryPublishes: Boolean = true,
    val shareUrl: String = "",
    val gloves: Boolean = false,
    val finishVideo: Boolean = true,
    val pult: PultUi = PultUi(),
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
    val clockPhase: String = "notSet",
    val clockBusy: Boolean = false,
    val journalPending: Int = 0,
    val journalSyncing: Boolean = false,
    val bridgePhones: Int = 1,
    val gateArmed: Boolean = false,
    val strayBibs: List<Int> = emptyList(),
    val sensorSwitching: Boolean = false,
    val protocolSaveFailed: Boolean = false,
    val damagedNote: String = "",
    val sensorIdMissing: Boolean = false,
    val autoReconnect: Boolean = true,
    val trainingStarted: Long? = null,
    val competitionNext: Int? = null,
    val startRefused: Int? = null,
    val undoUntil: Long = 0,
    val allOnFinish: Boolean = false,
    val lanOn: Boolean = true,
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
    val sensorMode: Int? = null,
    val sensorConfig: ru.fotofinish.splittime.protocol.SensorConfig? = null,
    val sensorAnswers: List<SensorAnswer> = emptyList(),
    val startMac: String = "",
    val finishMac: String = "",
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

/** Строка выбора ориентира: 0 — «ровесник выберет приложение». */
/** Экран «Выносной пульт». */
data class PultUi(
    val known: Boolean = false,
    val online: Boolean = false,
    val battery: String? = null,
    val firmware: String? = null,
    val waitingGate: Int? = null,
    val queue: List<Pair<Int, Int>> = emptyList(),
    val onCourse: List<Int> = emptyList(),
    val events: List<String> = emptyList(),
    val results: List<Pair<Int, String>> = emptyList(),
    val interval: Int = 10,
    val own: List<Pair<Int, Int>> = emptyList(),
    /** Сколько номеров списка примет пульт: в конец очереди и вместо неё. */
    val toAppend: Int = 0,
    val toReplace: Int = 0,
)

/** Настройки списка результатов: на iPhone это `@AppStorage`, поэтому они переживают перезапуск. */
class BoardSettings(private val prefs: android.content.SharedPreferences) {
    private val orderState = androidx.compose.runtime.mutableStateOf(
        if (prefs.getString("r.order", "") == "recent") ru.fotofinish.splittime.protocol.ResultsBoard.Order.NEWEST
        else ru.fotofinish.splittime.protocol.ResultsBoard.Order.RANK,
    )
    private val metricState = androidx.compose.runtime.mutableStateOf(
        if (prefs.getString("r.metric", "") == "speed") ru.fotofinish.splittime.protocol.BoardPool.Metric.SPEED
        else ru.fotofinish.splittime.protocol.BoardPool.Metric.TIME,
    )
    private val metersState = androidx.compose.runtime.mutableStateOf(prefs.getInt("r.distance", 30).coerceIn(5, 1000))

    var order: ru.fotofinish.splittime.protocol.ResultsBoard.Order
        get() = orderState.value
        set(value) {
            orderState.value = value
            prefs.edit().putString("r.order", if (value == ru.fotofinish.splittime.protocol.ResultsBoard.Order.NEWEST) "recent" else "ranking").apply()
        }
    var metric: ru.fotofinish.splittime.protocol.BoardPool.Metric
        get() = metricState.value
        set(value) {
            metricState.value = value
            prefs.edit().putString("r.metric", if (value == ru.fotofinish.splittime.protocol.BoardPool.Metric.SPEED) "speed" else "time").apply()
        }
    var meters: Int
        get() = metersState.value
        set(value) {
            metersState.value = value.coerceIn(5, 1000)
            prefs.edit().putInt("r.distance", metersState.value).apply()
        }
}

class ConsoleViewModel(app: Application) : AndroidViewModel(app) {
    // Выше init: publish() читает список уже при создании модели.
    private var sensorAnswers: List<SensorAnswer> = emptyList()
    private var connectName: String? = null
    private var answerTo: Pair<String, Long>? = null

    private val prefs: android.content.SharedPreferences = ru.fotofinish.splittime.link.SplitPrefs(
        app.getSharedPreferences("splittime", Context.MODE_PRIVATE),
        app.getSharedPreferences(ru.fotofinish.splittime.link.SplitPrefs.FILE, Context.MODE_PRIVATE),
    )
    /** Порядок, показатель и дистанция общие для табло гонки и «Всего протокола». */
    val board = BoardSettings(prefs)
    private val trainings = TrainingLog(
        read = { prefs.getString("training.past", null) },
        write = { value ->
            prefs.edit().apply { if (value == null) remove("training.past") else putString("training.past", value) }.apply()
        },
    )
    private val conditionsBook = ru.fotofinish.splittime.protocol.ConditionsBook(
        read = { prefs.getString("training.conditions", null) },
        write = { value ->
            prefs.edit().apply { if (value == null) remove("training.conditions") else putString("training.conditions", value) }.apply()
        },
        readLegacy = { prefs.getStringSet("training.conditions.legacyDays", null).orEmpty().toSet() },
        writeLegacy = { prefs.edit().putStringSet("training.conditions.legacyDays", it).apply() },
    )
    private var logoFailed = false
    private var logoStamp = 0
    private var summaryPage: ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page? = null
    private var summaryLink = ""
    private var summaryError = ""
    private var summaryPublishing = false
    private var summaryAgain = false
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
    private var savedRace: String? = null
    val roster = TodayRoster()
    private val editors = EditorAccess()
    /** «Делиться этой сессией»: включает тренер или мост, когда объявляет этот телефон ведущим. */
    var coachSharing by mutableStateOf(prefs.getBoolean("coach.share", false))
        private set
    /** День, на котором открыть «Протокол»: туда сохранили чужую сессию. */
    var statsDay by mutableStateOf<Long?>(null)

    /** Последняя строка датчика — под последним результатом, «Датчик: …». */
    var lastLine by mutableStateOf("")
        private set
    private lateinit var accessKey: String
    private lateinit var editorKey: String
    private val editServer = EditServer { raw -> onEditRequest(raw) }

    var state = androidx.compose.runtime.mutableStateOf(UiState())
        private set

    private var entry = ""
    private var orderBeforeStart: List<Int>? = null
    private var nextBeforeStart: Int? = null
    private var passwordDraft = ""
    private var setPassJob: kotlinx.coroutines.Job? = null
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
    private var protocolSaveFailed = false
    private var damagedNote = ""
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
    /** Страница в облаке и пост в Telegram. */
    val cloud: ru.fotofinish.splittime.link.CloudLive by lazy {
        ru.fotofinish.splittime.link.CloudLive(
            prefs, viewModelScope, ::liveJson,
            canPublish = { !console.observer && console.role != PhoneRole.WATCH },
            onChange = ::publish,
            session = { if (coachSharing) coachToken() to sharedSession() else null },
            onTrouble = { telegram, why -> noteQuiet(if (telegram) CrashReports.Problem.LIVE_TELEGRAM else CrashReports.Problem.LIVE_YANDEX, why) },
        )
    }
    private var diskUploading = false
    /** До init: publish() в конструкторе читает это поле. */
    private var bracket: Bracket? = null

    private data class DemoRun(val id: Long, val job: Job, val startedAt: Long)

    init {
        console.trainingStart = { trainingStart() }
        console.nameOf = { bib -> roster.athlete(bib)?.name?.takeIf { it.isNotBlank() } }
        console.onAnnounce = { shareSession(true) }
        console.autoIncrement = prefs.getBoolean("r.autoIncrement", false)
        console.onAutoBib = { entry = it.toString() }
        load()
        adoptOldConditions()
        markSpoken()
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
        cloud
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
                        if (i > 0) delay(Cmd.pauseAfter(outcome.commands[i - 1]))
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
        if (wasStart && console.undone) {
            orderBeforeStart?.let { roster.rememberOrder(it) }
            nextBeforeStart?.let { prefs.edit().putInt("race.nextBib", it).apply() }
            saveRoster()
        }
        sendSequence(cmds)
        publish()
        saveRace()
    }

    /** Время «Отменить» вышло — убрать полосу (`publish` сам проверяет срок). */
    fun expireUndo() = publish()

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

    /** [afterReset] — «Сброс» уже ушёл и свои 3 с датчик отстоял. */
    fun applyMode(afterReset: Boolean = false) {
        if (!afterReset && console.resetBeforeMode()) {
            modeBusyUntil = System.currentTimeMillis() + ru.fotofinish.splittime.protocol.ModeChoice.lockMs(console.modeCommands())
            send(Cmd.reset)
            publish()
            viewModelScope.launch {
                delay(3_000)
                applyMode(afterReset = true)
            }
            return
        }
        val cmds = console.applyMode()
        savePrefs()
        if (cmds.isEmpty()) {
            publish()
            return
        }
        sendSequence(cmds)
        viewModelScope.launch {
            delay(Cmd.spanMs(cmds) + 800)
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
            modeBusyUntil = System.currentTimeMillis() + ru.fotofinish.splittime.protocol.ModeChoice.lockMs(console.modeCommands(variant))
            publish()
        }
        if (step.clearCourse) {
            val reset = console.clearCourse()
            if (reset.isNotEmpty()) sendSequence(reset)
            saveRace()
            if (step.send) {
                viewModelScope.launch {
                    delay(3_000)
                    applyMode(afterReset = true)
                }
            }
            return
        }
        if (step.send) applyMode()
    }

    /** Датчик в выбранном режиме: по его ответу, а если не отвечал — по последней отправке. */
    fun sensorInMode(): Boolean = (console.sensorConfig?.mode ?: console.lastAppliedMode) == console.variant.timerMode

    fun restoringSensor(): Pair<Int, Int>? = if (console.needsSensorRestore()) console.restoreSensorId() else null

    fun laneHeat(): ru.fotofinish.splittime.protocol.ParallelHeat = console.heat

    fun setLaneStyle(color: Boolean) {
        console.heat.style = if (color) ru.fotofinish.splittime.protocol.ParallelHeat.Style.COLOR else ru.fotofinish.splittime.protocol.ParallelHeat.Style.NUMBER
        publish()
        saveRace()
    }

    fun setLaneColor(lane: Int, color: Int) {
        console.heat.setColor(color, lane)
        publish()
        saveRace()
    }

    fun demoRunning(): Int = demoRuns.size

    /** Демо: финиш первого на трассе сейчас, не дожидаясь его времени. */
    fun demoFinishNext() {
        val run = demoRuns.removeFirstOrNull() ?: return
        run.job.cancel()
        console.ingest(TimeFormat.demoFin((System.currentTimeMillis() - run.startedAt) / 1000.0))
        publish()
        saveRace()
    }

    fun modePreview(variant: RaceVariant): String = console.modeCommands(variant).joinToString("  ")

    /** К какому моменту относятся условия «сейчас», как `currentDay` на iPhone. */
    fun conditionsNow(): Long {
        val start = trainingStart()
        val end = endedAt()
        val last = if (start != null && end != null) trainingWindow(start, end).maxOfOrNull { it.at } else null
        return ru.fotofinish.splittime.protocol.ConditionsBook.currentAt(start, end, last, System.currentTimeMillis())
    }

    /** Условия тренировки, к которой относится этот момент. */
    fun conditionsAt(at: Long): SharedConditions {
        conditionsRevision.intValue // экраны, где показаны условия, перерисовываются после записи
        return conditionsBook.at(bounds(), at)
    }

    private val conditionsRevision = androidx.compose.runtime.mutableIntStateOf(0)

    fun saveConditions(value: SharedConditions, at: Long) {
        conditionsBook.set(bounds(), at, value)
        conditionsRevision.intValue++
        publish()
    }

    /** Условия той тренировки, чьи результаты выгружаются: по последнему из них. */
    private fun conditionsText(source: List<ProtocolEntry>): String =
        source.maxOfOrNull { it.at }?.let { conditionsAt(it).summary }.orEmpty()

    /** Один раз: условия прежних сборок лежали раздельно для главного экрана и для «Протокола». */
    private fun adoptOldConditions() {
        val names = listOf("track", "weather", "temperature", "wax", "note").map { "cond.$it" }
        val raw = prefs.getString("cond.book", null)
        if (raw == null && names.none { prefs.contains(it) }) return
        val type = object : com.google.gson.reflect.TypeToken<Map<String, List<String>>>() {}.type
        val old = runCatching { gson.fromJson<Map<String, List<String>>>(raw ?: "{}", type) }.getOrNull().orEmpty()
        conditionsBook.adoptOld(old, names.map { prefs.getString(it, "").orEmpty() }, bounds(), System.currentTimeMillis())
        prefs.edit().apply { (names + "cond.book").forEach { remove(it) } }.apply()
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
        if (console.pendingPassword == null) console.passwordChange = null
        savePrefs()
        if (console.password.isNotEmpty() && transportReady()) send("@auth ${console.password}")
        publish()
    }

    fun setBridgePassword(owner: String = "") {
        val fresh = passwordDraft.trim()
        if (fresh.length < 6) {
            console.banner = "Пароль моста — не короче 6 символов"
            publish()
            return
        }
        if (console.pendingPassword != null) return
        setPassJob?.cancel()
        if (!transportReady()) {
            console.banner = "Нет подключения к мосту — пароль не изменён"
            publish()
            return
        }
        if (console.bridgePhones > 1 && console.observer) {
            console.passwordChange = ru.fotofinish.splittime.protocol.PasswordChange.Refused("оператор на мосту — другой телефон: сначала «Стать оператором»")
            publish()
            return
        }
        console.startPasswordChange(fresh)
        val o = owner.trim()
        send(if (o.isEmpty()) "@setpass $fresh" else "@admin $o @setpass $fresh")
        publish()
        setPassJob = viewModelScope.launch {
            delay(6_000)
            if (console.pendingPassword == null) return@launch
            console.endPasswordChange().forEach { send(it) }
            console.passwordChange = ru.fotofinish.splittime.protocol.PasswordChange.Refused("мост не ответил — пароль не изменён")
            publish()
        }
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

    fun setAutoIncrement(on: Boolean) {
        console.autoIncrement = on
        prefs.edit().putBoolean("r.autoIncrement", on).apply()
        publish()
    }

    fun autoIncrement(): Boolean = console.autoIncrement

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
        lanError = if (!on) null else runCatching { editServer.start() }.exceptionOrNull()?.let { "Не удалось открыть страницу: порт 8080 занят другим приложением" }
        publish()
    }

    private var lanError: String? = null
    fun lanProblem(): String? = lanError

    /** Адреса страницы в сетях этого телефона. */
    fun lanPages(): List<Pair<String, String>> = EditServer.pages(accessKey)

    fun liveSnap(): LiveSnap = LiveSnap.of(liveJson())

    fun enableCloudPublish() {
        cloud.setYandex(true)
        publish()
    }

    /** Из листа «Итог»: включить публикацию и сразу выложить этот итог. */
    fun enableSummaryPublish() {
        enableCloudPublish()
        publishSummary()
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
        val (page, rows) = autoSummary() ?: return
        summaryIds = summaryItems(rows, page)
        summaryPage = page
        publishSummary()
        publish()
    }

    /** Есть ли что показать: в тренировке без заездов кнопка итога неактивна, как на iPhone. */
    fun hasAutoSummary(): Boolean = autoSummary() != null

    private fun autoSummary(): Pair<ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page, List<ProtocolEntry>>? {
        val start = trainingStart() ?: return null
        val end = if (prefs.contains("training.end")) prefs.getLong("training.end", start) else return null
        val rows = trainingWindow(start, end)
        if (rows.isEmpty()) return null
        val page = ru.fotofinish.splittime.protocol.TrainingSummaryPage.build(
            items = rows,
            mode = console.variant.title,
            trainingStart = start,
            name = { bib -> roster.athlete(bib)?.name.orEmpty() },
            logoPng = logoBytes(),
        ) ?: return null
        return page to rows
    }

    /** В PDF и CSV итога — те же заезды, что в его таблице: один вид гонки за последний день. */
    private fun summaryItems(rows: List<ProtocolEntry>, page: ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page): Set<Long> {
        val start = ru.fotofinish.splittime.protocol.TrainingBounds::startOfDay
        val day = rows.maxOfOrNull { it.at }?.let(start)
        return rows.filter { it.mode == page.mode && start(it.at) == day }.map { it.id }.toSet()
    }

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
            // Номер исправлен после обгона: у датчика мог остаться лишний в очереди.
            sendSequence(console.remoteCommands)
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
        return ru.fotofinish.splittime.protocol.AttemptCsv.text(oneMode, { roster.athlete(it) }, stamp, discipline, conditionsText(rows))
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
        if (!on) ru.fotofinish.splittime.link.FinishRecorder.stop()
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
        val before = console.pendingPassword
        val auth = console.passwordChangeReply(line)
        if (before != null && console.pendingPassword == null && console.password == before) {
            passwordDraft = before
            savePrefs()
        }
        auth.forEach { send(it) }
        if (radioBusy && Readiness.isRadioTestLine(line)) {
            radioLines += 1
            val reply = SensorReply.parse(line)
            if (reply is SensorReply.Radio) radioSamples += reply.rssi
        }
        if (!burst && !line.startsWith("@")) lastLine = line.trim()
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
        if (text == "@loginfo") {
            viewModelScope.launch {
                delay(JudgeConsole.LOG_INFO_WAIT_MS + 50)
                if (transportReady()) console.overdueLogRequest()?.let { send(it) }
            }
        }
        console.pultResetAfter(text)?.let { clear ->
            viewModelScope.launch {
                delay(300)
                send(clear)
            }
        }
        return "Отправлено: $text"
    }

    private fun sendSequence(commands: List<String>, interval: Long = 400) {
        if (commands.isEmpty()) return
        viewModelScope.launch {
            commands.forEachIndexed { i, cmd ->
                if (i > 0) delay(maxOf(interval, Cmd.pauseAfter(commands[i - 1])))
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
        lastLine = line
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
            passwordChange = console.passwordChange,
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
            trialWarning = screenText(trial.warning),
            trialOk = trial.ok,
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
            clockPhase = screenText(console.clockPhase),
            clockBusy = clockBusy,
            competitionLine = screenText(console.competition?.let { "${it.name} · попытка ${it.run} из ${it.attempts} · ${it.rankingTitle}" }),
            competitionName = screenText(console.competition?.name.orEmpty()),
            competitionAttempts = console.competition?.attempts ?: 2,
            nextAttemptBody = screenText(console.competition?.let { meet ->
                val order = if (meet.reverseTop > 0) {
                    "Первые ${meet.reverseTop} по сумме времени стартуют в обратном порядке, остальные — по результату."
                } else {
                    "Порядок — по результату после попытки ${meet.run}."
                }
                order + if (meet.dnfContinue) " Сошедшие — в конце." else " Сошедшие не стартуют."
            }.orEmpty()),
            operatorAsk = console.operatorRequest,
            voiceOn = voiceOn,
            pultOnline = console.pult.online,
            pult = pultUi(),
            goalLine = screenText(goalCaption()),
            trainingOpen = trainingOpen(),
            bracket = bracket,
            logoCustom = logoFile().exists(),
            logoFailed = logoFailed,
            logoStamp = logoStamp,
            summary = summaryPage,
            summaryLink = summaryLink,
            summaryError = summaryError,
            summaryPublishing = summaryPublishing,
            summaryPublishes = summaryPublishes(),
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
            damagedNote = damagedNote,
            sensorIdMissing = !console.sensorIdHidden && console.needsSensorRestore() && (transportReady() || console.demo),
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
        prefs.getString("par.state", null)?.let { raw ->
            runCatching { gson.fromJson(raw, ru.fotofinish.splittime.protocol.ParallelHeat.Saved::class.java) }.getOrNull()?.let(console.heat::restore)
        }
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
            val stored = runCatching { gson.fromJson(rosterFile.readText(), StoredRoster::class.java) }.getOrNull()
            if (stored == null) {
                damaged(rosterFile, "Список спортсменов не прочитался — поставлен встроенный.")
                prefs.edit().remove("roster.builtin").apply()
            } else {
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
        loadCompetition()
        if (raceFile.exists()) {
            val read = runCatching { console.importRace(gson.fromJson(raceFile.readText(), PersistedRace::class.java)!!) }
            if (read.isFailure) damaged(raceFile, "Протокол не прочитался, табло пустое.")
        }
    }

    fun dismissDamaged() {
        damagedNote = ""
        publish()
    }

    /** Нечитаемый файл не затирается первым же сохранением: копия остаётся рядом, судья видит предупреждение. */
    private fun damaged(file: File, what: String) {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        val kept = SafeFile.setAside(file, stamp) != null
        val text = what + (if (kept) " Повреждённый файл сохранён." else "") + " Результаты можно вернуть из копии за день: «Настройки» → «Результаты и данные» → «${ru.fotofinish.splittime.protocol.DataBackup.TITLE}»."
        damagedNote = listOf(damagedNote, text).filter { it.isNotEmpty() }.joinToString("\n")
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
        runCatching { SafeFile.write(rosterFile, gson.toJson(rosterSnapshot())) }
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
                SafeFile.write(backup, gson.toJson(rosterSnapshot()))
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
        prefs.edit().putString("par.state", gson.toJson(console.heat.saved())).apply()
        // Вызывается на каждую строку моста: неизменившийся протокол на диск не пишем.
        val json = gson.toJson(console.exportRace())
        if (json == savedRace) return
        protocolSaveFailed = runCatching { SafeFile.write(raceFile, json) }.isFailure
        savedRace = json.takeIf { !protocolSaveFailed }
        if (!protocolSaveFailed) keepDayCopy()
    }

    private fun backupDir() = File(getApplication<Application>().filesDir, "backups").apply { mkdirs() }

    /** Копия результатов за день, семь последних, как `backupOncePerDay` на iPhone. */
    private fun keepDayCopy() {
        if (console.results.isEmpty()) return
        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        val file = File(backupDir(), "results-backup-$day.json")
        if (file.exists()) return
        runCatching { SafeFile.write(file, backupJson(System.currentTimeMillis())) }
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
        val current = trainingStart()
        // Идущая тренировка тоже попадает в копию — с концом «сейчас», как на iPhone.
        val spans = trainings.past().filter { it.start != current }.map { it.start to it.end } +
            listOfNotNull(current?.let { it to maxOf(endedAt() ?: now, it) })
        return ru.fotofinish.splittime.protocol.DataBackup.json(
            results = console.results.toList(),
            master = roster.master.toList(),
            today = roster.today.toList(),
            createdMs = now,
            spans = spans,
            conditions = conditionsBook.all(),
            legacyConditionDays = conditionsBook.legacyDays(),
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
        markSpoken()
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
        // Сначала границы тренировок, потом условия: условия сопоставляются со своими тренировками.
        bundle.trainings?.let { trainings.merge(it, trainingStart(), endedAt()) }
        conditionsBook.merge(bundle.conditions, bundle.legacyDays, trainings.past().map { it.start } + listOfNotNull(trainingStart()))
        conditionsRevision.intValue++
        saveRace()
        publish()
        return text
    }

    fun setRole(role: PhoneRole) {
        console.role = role
        if (role != PhoneRole.FINISH) ru.fotofinish.splittime.link.FinishRecorder.stop()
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

    /** Правка чужой сессии уходит на стартовый телефон по сети моста: ok, wait, denied или fail. */
    suspend fun sendWatchedEdit(sessionUrl: String, edit: FinishEdit): String =
        deliver(edit.copy(by = editorName(), editor = editorKey), sessionUrl)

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

    private suspend fun deliver(edit: FinishEdit, session: String): String = withContext(Dispatchers.IO) {
        val url = LiveEdit.editUrl(session) ?: return@withContext "fail"
        runCatching {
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

    fun editorName(): String {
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
        console.trial.armAt(System.currentTimeMillis(), console.demo)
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
        console.trial.phase, System.currentTimeMillis(), trialBlocked(), console.demo, console.trial.startedEarly,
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

    fun courseCode(which: Int): String =
        prefs.getString(if (which == 1) "coach.two.first" else "coach.two.second", "").orEmpty()

    fun coachRecent(): String = prefs.getString("coach.recent", "").orEmpty()

    fun saveCoachRecent(code: String) {
        prefs.edit().putString("coach.recent", code.trim()).apply()
    }

    fun saveCourseCode(which: Int, value: String) {
        prefs.edit().putString(if (which == 1) "coach.two.first" else "coach.two.second", value).apply()
    }

    private fun readSession(url: String): String =
        runCatching {
            val conn = URL(url).openConnection() as HttpURLConnection
            val limit = if (url.startsWith("http://")) 3_000 else 8_000
            conn.connectTimeout = limit
            conn.readTimeout = limit
            conn.useCaches = false
            conn.inputStream.bufferedReader().use { it.readText() }
        }.getOrDefault("")

    /** Один опрос чужой сессии по адресам: ближние первыми. Адрес и ответ; null — никто не ответил. */
    suspend fun pollSession(urls: List<String>): Pair<String, SharedSession?>? = withContext(Dispatchers.IO) {
        urls.firstNotNullOfOrNull { url -> readSession(url).takeIf { it.isNotBlank() }?.let { url to SharedSession.decode(it) } }
    }

    /** Кнопка погоды. Тесты и сборка APK Open-Meteo не вызывают. */
    fun fetchWeather(done: (WeatherNow.Now?, String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val spot = currentLocation()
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

    fun locationAllowed(): Boolean = locationPermissions.any {
        getApplication<Application>().checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    /** Последнее известное место не старше часа, иначе один запрос места, не дольше 15 секунд. */
    @android.annotation.SuppressLint("MissingPermission")
    private suspend fun currentLocation(): Pair<Double, Double>? {
        if (!locationAllowed()) return null
        val manager = getApplication<Application>().getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
            ?: return null
        val enabled = runCatching { manager.getProviders(true) }.getOrDefault(emptyList())
        val known = enabled.mapNotNull { name -> runCatching { manager.getLastKnownLocation(name) }.getOrNull() }.maxByOrNull { it.time }
        if (known != null && System.currentTimeMillis() - known.time < 3_600_000) return known.latitude to known.longitude
        val provider = listOf("fused", android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.GPS_PROVIDER)
            .firstOrNull { it in enabled }
        val fresh = provider?.let { name ->
            kotlinx.coroutines.withTimeoutOrNull(15_000) {
                kotlinx.coroutines.suspendCancellableCoroutine<android.location.Location?> { next ->
                    val listener = object : android.location.LocationListener {
                        override fun onLocationChanged(location: android.location.Location) {
                            manager.removeUpdates(this)
                            if (next.isActive) next.resumeWith(Result.success(location))
                        }
                        override fun onProviderDisabled(provider: String) = Unit
                        override fun onProviderEnabled(provider: String) = Unit
                        @Deprecated("До Android 10 система вызывает его и требует реализации")
                        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                    }
                    next.invokeOnCancellation { manager.removeUpdates(listener) }
                    runCatching { manager.requestLocationUpdates(name, 0L, 0f, listener, android.os.Looper.getMainLooper()) }
                        .onFailure { if (next.isActive) next.resumeWith(Result.success(null)) }
                }
            }
        } ?: known
        return fresh?.let { it.latitude to it.longitude }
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

    private fun pultList(replace: Boolean): List<Int> = PultCommands.startList(
        roster.queue().map { it.bib }, replace,
        if (replace) emptyList() else console.pult.queue.map { it.bib },
        console.course.map { it.bib }.toSet() + console.pult.onCourse,
    )

    /** Стартовый список — в очередь пульта. Возвращает, сколько номеров отправлено. */
    fun pultLoadList(replace: Boolean): Int {
        if (!console.pult.online || console.observer || (replace && console.pult.waitingGate != null)) return 0
        val count = pultList(replace).size
        val takes = pultVersionAtLeast(console.pult.firmware, 2, 2)
        val cmds = PultCommands.planStartList(
            roster.queue().map { it.bib }, replace, console.pult.queue.map { it.bib },
            console.course.map { it.bib }.toSet() + console.pult.onCourse.toSet(), takes,
        )
        if (cmds.isEmpty()) return 0
        if (replace) console.pult.queue.clear()
        sendSequence(cmds, if (takes) 400 else 500)
        publish()
        return count
    }

    fun pultRefresh() {
        if (transportReady() && !console.demo) sendSequence(PultCommands.refresh(), 600)
    }

    /** «Датчик: калитка без фиксации»: #o3 и через 1,2 с — запрос параметров. */
    fun pultGateSensor() {
        send(Cmd.sensor(3))
        viewModelScope.launch {
            delay(1_200)
            if (console.canSendToSensor()) send(Cmd.query)
        }
    }

    private fun pultUi() = PultUi(
        known = console.pult.known,
        online = console.pult.online,
        battery = console.pult.millivolts?.let { ru.fotofinish.splittime.protocol.BridgeBattery(it, console.pult.charging).text },
        firmware = console.pult.firmware,
        waitingGate = console.pult.waitingGate,
        queue = console.pult.queue.map { it.bib to it.seconds },
        onCourse = console.pult.onCourse.toList(),
        events = console.pult.events.take(30),
        results = console.pult.results.map { it.bib to it.result },
        interval = console.pultDefaultInterval.coerceIn(1, 600),
        own = console.pultIntervals.toSortedMap().map { (bib, seconds) -> bib to seconds },
        toAppend = pultList(false).size,
        toReplace = pultList(true).size,
    )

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
        startList: List<Int>,
        format: String? = null,
    ) {
        if (console.role == PhoneRole.WATCH) {
            console.banner = "Роль «Я смотрю»: начать соревнование нельзя. Смените роль на вкладке «Тренировка»."
            publish()
            return
        }
        val queued = startList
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
        if (knockout) bracket = null
        saveCompetition()
        // Соревнование — отдельная «тренировка»: табло и «На трассе» начинаются заново.
        beginTraining()
        roster.rememberOrder(queued, exclusive = true)
        saveRoster()
        pickBib(queued.first())
    }

    /** Старт-лист идущего соревнования: в первой попытке меняется порядок, дальше новые номера едут в её конце. */
    fun saveStartList(bibs: List<Int>) {
        val meet = console.competition ?: return
        console.competition = meet.withStartList(bibs)
        saveCompetition()
        roster.rememberOrder(bibs, exclusive = true)
        saveRoster()
        publish()
    }

    fun nextAttempt() {
        val c = console.competition ?: return
        if (console.role == PhoneRole.WATCH || c.run >= c.attempts) return
        val next = c.copy(run = c.run + 1)
        console.competition = next
        saveCompetition()
        publish()
        CompetitionRules.order(next, console.results, next.run).firstOrNull()?.let(::pickBib)
    }

    fun endCompetition() {
        if (console.role == PhoneRole.WATCH) return
        console.competition = null
        saveCompetition()
        roster.rememberOrder(emptyList())
        saveRoster()
        if (trainingOpen()) {
            endTraining(summary = false)
        } else {
            val hadRiders = console.course.isNotEmpty()
            console.course.clear()
            if (hadRiders && console.resetAllowed()) send(Cmd.reset)
            publish()
        }
    }

    /** Соревнование и сетка переживают перезапуск приложения, как CompetitionStore и BracketStore. */
    private fun saveCompetition() {
        prefs.edit()
            .putString("competition.state", console.competition?.let(gson::toJson))
            .putString("bracket.state", bracket?.let(gson::toJson))
            .apply()
    }

    private fun loadCompetition() {
        console.competition = prefs.getString("competition.state", null)?.let { runCatching { gson.fromJson(it, Competition::class.java) }.getOrNull() }
        bracket = prefs.getString("bracket.state", null)?.let { runCatching { gson.fromJson(it, Bracket::class.java) }.getOrNull() }
    }

    /** Попытку, которой нет (луч не сработал), вписывают из протокола соревнования. */
    fun addCompetitionResult(bib: Int, run: Int, text: String): Boolean {
        val ok = console.addCompetitionResult(bib, run, text)
        if (ok) {
            markSpoken()
            saveRace()
            publish()
        }
        return ok
    }

    fun setPref(key: String, value: String) = prefs.edit().putString(key, value).apply()

    /** Сколько результатов у текущей (или последней) тренировки. */
    fun trainingCount(): Int = trainingWindow(trainingStart(), endedAt()).size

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
    fun uploadToDisk(publishLink: Boolean = false, ids: Set<Long>? = null, discipline: String? = null, period: String? = null) {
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
        val kind = exportKind(discipline)
        val title = kind.replace("/", "-")
        val who = { bib: Int -> roster.athlete(bib) }
        val source = if (ids == null) console.results else console.results.filter { it.id in ids }
        val json = source.joinToString(prefix = "[", postfix = "]") { row ->
            """{"id":${row.id},"bib":${row.bib ?: "null"},"time":${row.seconds?.let { "\"${TimeFormat.format(it)}\"" } ?: "null"},"mode":"${row.mode.replace("\"", "")}"}"""
        }
        val files = listOf(
            "$title.csv" to protocolCsv(ids).toByteArray(Charsets.UTF_8),
            "$title.xlsx" to TrainingWorkbook.xlsx(source, who, period ?: exportPeriod(source), kind, conditionsText(source)),
            "$title.pdf" to protocolPdf(source, "", title, ru.fotofinish.splittime.protocol.TrainingSummaryPage.dayText(at), false),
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

    fun ribbonLines(ids: Set<Long>): List<String> = ReceiptRibbon.lines(console.results.filter { it.id in ids }) { roster.athlete(it) }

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

    fun setLaneBib(lane: Int, bib: Int) {
        val id = console.heat.setBib(bib, lane)
        if (id != null) {
            val row = console.results.firstOrNull { it.id == id }
            if (row != null) editResult(id, bib.toString(), row.display)
        }
        publish()
    }

    fun lanePlace(lane: Int): Pair<Int, Double>? = console.heat.place(lane)

    /** Пара сетки на дорожки параллельного старта: номер дорожки → номер спортсмена. */
    fun putOnLanes(lanes: Map<Int, Int>) {
        console.heat.seat(lanes)
        saveRace()
        publish()
    }

    fun laneText(bib: Int): String? = console.heat.lanes.firstOrNull { it.bib == bib }?.text

    fun dismissPultRefusal() {
        console.clearPultRefusal()
        publish()
    }

    fun goalSeconds(bib: Int): Double? = goals.goal(bib, trainingStart(), trainingOpen())

    /** Ролики трассы: файлы и список в CourseVideos, как на iPhone. */
    var courseClips by mutableStateOf(loadCourseClips())
        private set

    fun courseDirectory(): File = File(getApplication<Application>().filesDir, "CourseVideos").apply { mkdirs() }

    fun courseFile(clip: ru.fotofinish.splittime.protocol.CourseClip): File = File(courseDirectory(), clip.file)

    private fun loadCourseClips(): List<ru.fotofinish.splittime.protocol.CourseClip> {
        val list = File(courseDirectory(), "clips.json").takeIf { it.isFile }?.readText() ?: return emptyList()
        return ru.fotofinish.splittime.protocol.CourseClip.decode(list).filter { courseFile(it).isFile }
    }

    private fun keepCourseClips(list: List<ru.fotofinish.splittime.protocol.CourseClip>) {
        courseClips = list
        val temp = File(courseDirectory(), "clips.tmp")
        temp.writeText(ru.fotofinish.splittime.protocol.CourseClip.encode(list))
        temp.renameTo(File(courseDirectory(), "clips.json"))
    }

    fun addCourseClip(clip: ru.fotofinish.splittime.protocol.CourseClip) = keepCourseClips(listOf(clip) + courseClips)

    fun deleteCourseClip(file: String) {
        courseClips.firstOrNull { it.file == file }?.let { courseFile(it).delete() }
        keepCourseClips(courseClips.filter { it.file != file })
    }

    fun setCourseClipBib(file: String, bib: Int?) =
        keepCourseClips(courseClips.map { if (it.file == file) it.copy(bib = bib?.takeIf { n -> n in 1..999 }) else it })

    /** Ролик трассы этого результата. */
    fun clipFor(row: ProtocolEntry): ru.fotofinish.splittime.protocol.CourseClip? =
        ru.fotofinish.splittime.protocol.CourseClipMatch.clips(row, courseClips, console.results).firstOrNull()

    fun trainingBounds(): TrainingBounds = bounds()

    /** Ролик финиша этой записи, если он снят. */
    fun finishVideoOf(row: ru.fotofinish.splittime.protocol.ProtocolEntry): String? =
        ru.fotofinish.splittime.protocol.FinishClip.fileName(ru.fotofinish.splittime.protocol.ResultIds.of(row)).takeIf { courseVideoPath(it) != null }

    fun speedLine(seconds: Double?): String? = ru.fotofinish.splittime.protocol.CourseRuns.speedLine(seconds, board.meters.toDouble())

    fun setLaneCount(count: Int) {
        console.heat.laneCount = count
        publish()
        saveRace()
    }

    fun setAllOnFinish(on: Boolean) {
        console.heat.allOnFinish = on
        publish()
        saveRace()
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
        saveRace()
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

    fun activeCompetition(): Competition? = console.competition

    fun competitionStandings(): List<ru.fotofinish.splittime.protocol.Standing> {
        val meet = console.competition ?: return emptyList()
        return CompetitionRules.standings(meet, console.results) { bib -> roster.athlete(bib)?.group }
    }

    private fun sessionJson(): String = if (coachSharing) sharedSession().json() else "{}"

    private fun sharedSession(): SharedSession {
        val meet = console.competition?.takeIf { !it.ended }
        val items = if (meet != null) console.results.filter { it.competitionId == meet.id } else boardItems()
        val from = items.minOfOrNull { it.at }
        val to = items.maxOfOrNull { it.at }
        // Дата и условия — той тренировки, чьи результаты отдаются.
        val day = to ?: trainingStart() ?: System.currentTimeMillis()
        val people = roster.master + roster.today.filter { one -> roster.master.none { it.bib == one.bib } }
        // Конец идущей — последний результат, а не «сейчас»: иначе сессия уходила бы в облако без изменений.
        val spans = trainings.past().filter { it.start != trainingStart() } +
            listOfNotNull(trainingStart()?.let { start -> ru.fotofinish.splittime.protocol.TrainingBounds.Span(start, endedAt() ?: maxOf(to ?: start, start)) })
        return SharedSession(
            title = "Тренировка " + java.text.SimpleDateFormat("d MMMM", java.util.Locale("ru", "RU")).format(java.util.Date(day)),
            coach = pref("coach.name"),
            updated = System.currentTimeMillis(),
            results = items,
            onCourse = ru.fotofinish.splittime.protocol.SharedCourse.snapshot(
                console.variant,
                console.course,
                console.heat.lanes,
                console.lastIntervalStart ?: console.heat.heatStartedAt ?: trainingStart() ?: 0L,
            ),
            conditions = conditionsAt(to ?: conditionsNow()),
            competition = meet?.name,
            roster = people,
            today = roster.today.map { it.bib },
            trainings = if (from == null || to == null) emptyList() else spans.filter { it.start <= to && from <= it.end },
        )
    }

    fun shareSession(on: Boolean) {
        coachSharing = on
        prefs.edit().putBoolean("coach.share", on).apply()
        if (on) {
            coachToken()
            cloud.resetSession()
            runCatching { editServer.start() }
        }
        publish()
    }

    private fun coachToken(): String = prefs.getString("coach.token", null)?.takeIf { it.isNotBlank() } ?: newCoachToken()

    /** Новый код: прежние ссылки новых результатов не показывают. */
    fun newCoachToken(): String {
        val token = EditorAccess.makeAccess()
        prefs.edit().putString("coach.token", token).apply()
        cloud.resetSession()
        publish()
        return token
    }

    fun coachUrls(): List<Pair<String, String>> = lanPages().map { (title, url) -> title to url.replace("/?k=", "/session.json?k=") }

    fun coachLink(): String = SessionCodes.link(
        coachUrls().map { it.second },
        if (cloudKeysReady()) SessionCodes.cloudUrl(prefs.getString("cloud.bucket", "").orEmpty().trim(), coachToken()) else null,
    )

    fun editorNames(): List<String> = editors.allowed.values.toList()

    fun revokeEditors() {
        editors.revokeAll()
        savePrefs()
        publish()
    }

    /** Своя тренировка, внутри которой лежат эти моменты. */
    fun ownTraining(times: List<Long>): ru.fotofinish.splittime.protocol.TrainingBounds.Span? {
        val own = trainings.past() + listOfNotNull(
            trainingStart()?.let { ru.fotofinish.splittime.protocol.TrainingBounds.Span(it, endedAt() ?: System.currentTimeMillis()) },
        )
        return own.sortedByDescending { it.start }.firstOrNull { span -> times.any { it in span.start..span.end } }
    }

    /** «Сохранить эти результаты к себе»: только новые строки и границы тренировок. Возвращает, сколько добавлено. */
    fun importSession(session: SharedSession): Int {
        val (merged, added) = ru.fotofinish.splittime.protocol.DataBackup.merge(console.results, session.results)
        if (added > 0) console.importRace(console.exportRace().copy(results = merged))
        markSpoken()
        trainings.merge(session.spansForImport(), trainingStart(), endedAt())
        saveRace()
        publish()
        return added
    }

    /** Ролик этого финиша, снятый здесь: свой результат с тем же временем. */
    fun ownClip(row: ProtocolEntry): String? {
        val seconds = row.seconds ?: return null
        return console.results.filter { mine -> mine.seconds != null && kotlin.math.abs(mine.seconds - seconds) < 0.005 && kotlin.math.abs(mine.at - row.at) < 120_000 }
            .firstNotNullOfOrNull { courseVideoPath(ru.fotofinish.splittime.protocol.FinishClip.fileName(ru.fotofinish.splittime.protocol.ResultIds.of(it))) }
    }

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

    /** Строки, которые не финиш (запуск, импорт, запись вручную), не объявляются и ролик не снимают. */
    private fun markSpoken() {
        spokenId = console.results.maxOfOrNull { it.id } ?: 0L
    }

    private fun speakLatest() {
        val newest = console.results.maxByOrNull { it.id } ?: return
        val news = ru.fotofinish.splittime.protocol.Announcer.isNews(newest, spokenId, System.currentTimeMillis())
        spokenId = maxOf(spokenId, newest.id)
        if (!news) return
        // Телефон на финише с видео: ролик вокруг этого финиша — к результату.
        ru.fotofinish.splittime.link.FinishRecorder.captureFinish(
            getApplication(), newest.at, newest.seconds, ru.fotofinish.splittime.protocol.FinishClip.fileName(ru.fotofinish.splittime.protocol.ResultIds.of(newest)),
        ) { publish() }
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

    private fun amzNow(): String {
        val fmt = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(java.time.ZoneOffset.UTC)
        return fmt.format(java.time.Instant.now())
    }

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

    /**
     * Посев в сетку: итог идущего соревнования, иначе лучшее время на табло по виду последнего результата,
     * а если результатов нет — список спортсменов по номерам.
     */
    fun qualification(): List<Int> {
        console.competition?.let { meet ->
            CompetitionRules.qualification(meet, console.results) { bib -> roster.athlete(bib)?.group }.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return CompetitionRules.seeds(boardItems()).ifEmpty { roster.activePeople().map { it.bib }.sorted() }
    }

    fun makeBracket(format: KnockoutFormat, size: Int) {
        bracket = Bracket.make(format, qualification(), size)
        saveCompetition()
        publish()
    }

    fun clearBracket() {
        bracket = null
        saveCompetition()
        publish()
    }

    fun saveHeat(id: String, outcome: HeatOutcome) {
        val grid = bracket ?: return
        bracket = grid.copy(outcomes = HashMap(grid.outcomes).apply { put(id, outcome) })
        saveCompetition()
        publish()
    }

    fun setBenchmarkFor(athlete: Int, ref: Int) {
        if (athlete == 0) return
        benchmarks.set(athlete, ref.takeIf { it != 0 })
        publish()
    }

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

    fun endTraining(summary: Boolean = true) {
        if (console.role == PhoneRole.WATCH) return
        val hadRiders = console.course.isNotEmpty()
        val start = trainingStart()
        val rows = trainingWindow(start, null)
        // После соревнования итог тренировки не показывается: у него свой протокол.
        val built = if (!summary) null else ru.fotofinish.splittime.protocol.TrainingSummaryPage.build(
            items = rows,
            mode = console.variant.title,
            trainingStart = start,
            name = { bib -> roster.athlete(bib)?.name.orEmpty() },
            logoPng = logoBytes(),
        )
        val end = trainings.finish(System.currentTimeMillis(), start, prefs.contains("training.end")) ?: return
        prefs.edit().putLong("training.end", end).apply()
        summaryIds = built?.let { summaryItems(rows, it) }.orEmpty()
        summaryPage = built?.let { written ->
            val file = File(exportDir(), "Итог_${written.fileDay}.html")
            file.writeText(written.html)
            written.copy(filePath = file.absolutePath)
        }
        publishSummary()
        console.course.clear()
        if (hadRiders && console.resetAllowed()) send(Cmd.reset)
        publish()
    }

    fun dismissSummary() {
        summaryPage = null
        summaryLink = ""
        summaryError = ""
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
        boardItems = ru.fotofinish.splittime.protocol.BoardPool.of(
            console.results, null, trainingStart(), endedAt(), bounds(), System.currentTimeMillis(),
        ),
        ppm = console.clockPpm,
    )

    fun markRerun(id: Long) {
        if (console.markRerun(id)) {
            saveRace()
            publish()
        }
    }

    private fun goalCaption(): String = goalOf(armedBib())

    /** Строка под номером: цель и лучшая попытка этой тренировки, как `goalLine` на iPhone. */
    private fun goalOf(bib: Int): String {
        if (bib == 0) return ""
        return RunComparison.goalLine(
            bib, goals.goal(bib, trainingStart(), trainingOpen()),
            console.results, console.variant.title, bounds(), System.currentTimeMillis(),
        )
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
        return "$bucket/${coachToken()}"
    }

    private fun parentsPageUrl(): String {
        if (!cloudKeysReady()) return ""
        return ru.fotofinish.splittime.protocol.ParentsLink.url(
            prefs.getString("cloud.bucket", "").orEmpty(),
            prefs.getString("cloud.folder", "live").orEmpty(),
        ).orEmpty()
    }

    private fun summaryPublishes(): Boolean = !console.observer && console.role != PhoneRole.WATCH

    var summaryGrouping: String
        get() = prefs.getString("summary.grouping", null) ?: "По группам"
        set(value) {
            prefs.edit().putString("summary.grouping", value).apply()
            // PDF по ссылке — с той же разбивкой.
            publishSummary()
        }

    private fun summaryPdf(page: ru.fotofinish.splittime.protocol.TrainingSummaryPage.Page): ByteArray =
        protocolPdf(
            console.results.filter { it.id in summaryIds }, summaryGrouping, page.mode,
            ru.fotofinish.splittime.protocol.TrainingSummaryPage.dayText(page.date), false, "Итог тренировки",
        )

    fun shareSummaryPdf() {
        val page = summaryPage ?: return
        shareFile(File(exportDir(), "Итог_${page.fileDay}.pdf").also { it.writeBytes(summaryPdf(page)) })
    }

    fun shareSummaryCsv() {
        val page = summaryPage ?: return
        shareFile(File(exportDir(), "Итог_${page.fileDay}.csv").also { it.writeText(protocolCsv(summaryIds)) })
    }

    /** Постоянная страница итога и рядом protocol.pdf, как `publishArchive`. Ссылка — только после удачи. */
    fun publishSummary() {
        val page = summaryPage ?: return
        // «Публиковать страницу» выключено — не выкладывается ничего, и итог тоже (решение заказчика; на iPhone пока иначе).
        if (!summaryPublishes() || !cloudKeysReady() || !prefs.getBoolean("cloud.on", false)) return
        if (summaryPublishing) {
            summaryAgain = true
            return
        }
        val bucket = prefs.getString("cloud.bucket", "").orEmpty().trim()
        val access = prefs.getString("cloud.key", "").orEmpty().trim()
        val secret = prefs.getString("cloud.secret", "").orEmpty().trim()
        val folder = prefs.getString("cloud.folder", "live").orEmpty()
        val key = ru.fotofinish.splittime.protocol.TrainingSummaryPage.archiveKey(folder, page.fileDay)
        summaryPublishing = true
        summaryAgain = false
        summaryError = ""
        publish()
        // PDF собирается здесь: в фоне список результатов мог бы меняться под рукой.
        val pdf = runCatching { summaryPdf(page) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    putPublic(bucket, key.removeSuffix("index.html") + "protocol.pdf", pdf.getOrThrow(), "application/pdf", access, secret)
                    putPublic(bucket, key, page.html.toByteArray(Charsets.UTF_8), "text/html; charset=utf-8", access, secret)
                }
            }
            summaryPublishing = false
            // Лист закрыли, пока шла отправка, — показывать уже нечего.
            if (summaryPage?.fileDay == page.fileDay) {
                result.onSuccess {
                    summaryLink = ru.fotofinish.splittime.protocol.TrainingSummaryPage.archiveUrl(bucket, folder, page.fileDay)
                }.onFailure { summaryError = summaryFailure(it) }
            }
            publish()
            // Пока отправляли, сменили разбивку или закончили другую тренировку.
            if (summaryAgain) publishSummary()
        }
    }

    private fun summaryFailure(error: Throwable): String = when (error) {
        is java.net.SocketTimeoutException -> "Нет ответа (медленный интернет?)"
        is CloudRefused -> "Яндекс Облако не приняло страницу (код ${error.code})"
        is java.io.IOException -> "Нет интернета"
        else -> error.message ?: "Не получилось выложить страницу"
    }

    private class CloudRefused(val code: Int) : Exception()

    private fun putPublic(bucket: String, key: String, body: ByteArray, type: String, access: String, secret: String) {
        val signed = S3Signer.put(bucket, key, body, access, secret, amzNow())
        val conn = URL(signed.url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "PUT"
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Content-Type", type)
            conn.setRequestProperty("x-amz-acl", "public-read")
            conn.setRequestProperty("x-amz-content-sha256", signed.payloadHash)
            conn.setRequestProperty("x-amz-date", signed.amzDate)
            conn.setRequestProperty("Authorization", signed.authorization)
            conn.doOutput = true
            conn.outputStream.use { it.write(signed.body) }
            if (conn.responseCode !in 200..299) throw CloudRefused(conn.responseCode)
        } finally {
            conn.disconnect()
        }
    }

    private fun protocolPdf(
        source: List<ProtocolEntry>,
        grouping: String,
        discipline: String,
        period: String,
        bySum: Boolean,
        title: String = "Протокол тренировки",
    ): ByteArray {
        val table = ru.fotofinish.splittime.protocol.ReportTable(
            source, { bib -> roster.athlete(bib) }, bySum,
            grouping.ifBlank { ru.fotofinish.splittime.protocol.ReportTable.GROUP },
        )
        val ppm = console.clockPpm
        val correction = if (ppm == 0.0) null else "%+.2f".format(Locale.US, -ppm / 10_000).replace('.', ',').replace('-', '−')
        return PdfReport(getApplication()).make(table, title, period, discipline, conditionsText(source), logoBytes(), correction)
    }

    /** PDF соревнования: своё название, дата и формат, как `CompetitionPDF`. */
    fun shareCompetitionPdf(meet: Competition) {
        val mine = console.results.filter { it.competitionId == meet.id }
        if (mine.isEmpty()) return
        val day = SimpleDateFormat("d MMMM yyyy", Locale("ru", "RU")).format(Date(mine.minOf { it.at }))
        val parts = listOfNotNull(
            meet.formatTitle,
            meet.group?.let { "группа $it" },
            "${meet.attempts} ${if (meet.attempts == 1) "попытка" else "попытки"}, места ${meet.rankingTitle}",
        )
        val bytes = protocolPdf(mine, "", parts.joinToString(" · "), "${meet.name} · $day", !meet.ranksByBest, "Протокол соревнования")
        shareFile(File(exportDir(), "Протокол — ${meet.name.replace("/", "-")}.pdf").also { it.writeBytes(bytes) })
    }

    private fun exportKind(discipline: String?): String = when {
        discipline.isNullOrBlank() -> console.competition?.name ?: console.variant.title
        discipline == "Все" || discipline == "Все виды" -> "Все виды"
        else -> discipline
    }

    /** Период для выгрузки не из «Протокола»: день первого и последнего результата. */
    private fun exportPeriod(source: List<ProtocolEntry>): String {
        val day = SimpleDateFormat("d MMMM yyyy", Locale("ru", "RU"))
        val from = day.format(Date(source.minOfOrNull { it.at } ?: System.currentTimeMillis()))
        val to = day.format(Date(source.maxOfOrNull { it.at } ?: System.currentTimeMillis()))
        return if (from == to) from else "$from – $to"
    }

    /** Одна строка меню выгрузки «Протокола»: Excel, PDF, CSV или FIS XML. Файл уходит в системное «Поделиться». */
    fun exportShare(
        kind: String,
        grouping: String = "",
        ids: Set<Long>? = null,
        discipline: String? = null,
        bySum: Boolean = false,
        at: Long = System.currentTimeMillis(),
        period: String? = null,
    ) {
        val title = exportKind(discipline)
        val who = { bib: Int -> roster.athlete(bib) }
        val source = if (ids == null) console.results else console.results.filter { it.id in ids }
        val dir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date(at))
        val file = when (kind) {
            "xlsx" -> File(dir, "Тренировка_$stamp.xlsx").also {
                it.writeBytes(TrainingWorkbook.xlsx(source, who, period ?: exportPeriod(source), title, conditionsText(source)))
            }
            "pdf" -> File(dir, "Протокол_$stamp.pdf").also { it.writeBytes(protocolPdf(source, grouping, title, ru.fotofinish.splittime.protocol.TrainingSummaryPage.dayText(at), bySum)) }
            "fis" -> File(dir, "FIS_$stamp.xml").also {
                it.writeText(ru.fotofinish.splittime.protocol.FisXml.make(source, who, at, bySum, event = title))
            }
            "txt" -> File(dir, "Протокол_$stamp.txt").also { it.writeBytes(Windows1251.encode(FederationProtocol.text(source, title, at, who))) }
            else -> File(dir, "Протокол_$stamp.csv").also { it.writeText(protocolCsv(ids)) }
        }
        shareFile(file)
    }

    /** ShareSheet: файл выбирают, куда отправить или сохранить. */
    private fun shareFile(file: File) {
        val app = getApplication<Application>()
        val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension) ?: "application/octet-stream"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri(file.name, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        app.startActivity(android.content.Intent.createChooser(send, file.name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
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
                // Время на карточке меняется каждую секунду: со звуком канала планшет пищал или вибрировал весь заезд.
                channel.setSound(null, null)
                channel.enableVibration(false)
                manager.createNotificationChannel(channel)
                manager.deleteNotificationChannel(LiveBoard.OLD_CHANNEL_ID)
            }
            val notification = Notification.Builder(app, LiveBoard.CHANNEL_ID)
                .setOnlyAlertOnce(true)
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

    fun diskPublicUrl(): String = prefs.getString("yadisk.publicURL", "").orEmpty()
    fun diskBusy(): Boolean = diskUploading
    fun liveAutoPublish(): Boolean = prefs.getBoolean("live.autoPublish", false)
    fun setLiveAutoPublish(on: Boolean) = prefs.edit().putBoolean("live.autoPublish", on).apply()

    /** «Живые результаты.pdf» на Яндекс Диске. Ссылка на файл при обновлении остаётся прежней. */
    fun publishLivePdf(done: (Boolean) -> Unit = {}) {
        val token = prefs.getString(YandexDiskApi.TOKEN_KEY, null)?.trim().orEmpty()
        if (token.isEmpty() || diskUploading) return done(false)
        diskUploading = true
        publish()
        val snap = liveSnap()
        val logo = logoBytes()
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { publishPdf(token, LivePdf.make(snap, logo)) }.getOrElse { null to "Не удалось опубликовать. Проверьте интернет." }
            withContext(Dispatchers.Main) {
                diskUploading = false
                val (url, message) = result
                if (url != null) prefs.edit().putString("yadisk.publicURL", url).apply()
                if (message == YandexDiskApi.UNAUTHORIZED) prefs.edit().remove(YandexDiskApi.TOKEN_KEY).apply()
                diskMessage = message
                publish()
                done(url != null)
            }
        }
    }

    private fun publishPdf(token: String, bytes: ByteArray): Pair<String?, String> {
        val folder = "Живые результаты"
        fun refused(reply: YandexDiskApi.Reply) = null to if (reply is YandexDiskApi.Reply.Unauthorized) YandexDiskApi.UNAUTHORIZED else diskFailure(reply)
        val made = YandexDiskApi.folderPut(folder)
        val hasFolder = diskExchange(made.method, made.url, token, null).first is YandexDiskApi.Reply.Ok
        val path = YandexDiskApi.filePath(folder, "Живые результаты.pdf", hasFolder)
        val ask = YandexDiskApi.uploadGet(path)
        val upload = diskExchange(ask.method, ask.url, token, null)
        if (upload.first !is YandexDiskApi.Reply.Ok) return refused(upload.first)
        val href = YandexDiskApi.href(upload.second) ?: return refused(YandexDiskApi.Reply.Bad)
        val sent = diskExchange("PUT", href, null, bytes)
        if (sent.first !is YandexDiskApi.Reply.Ok) return refused(sent.first)
        val open = YandexDiskApi.publishPut(path)
        val opened = diskExchange(open.method, open.url, token, null)
        if (opened.first !is YandexDiskApi.Reply.Ok) return refused(opened.first)
        val look = YandexDiskApi.publicGet(path)
        val got = diskExchange(look.method, look.url, token, null)
        if (got.first !is YandexDiskApi.Reply.Ok) return refused(got.first)
        val url = YandexDiskApi.publicUrl(got.second)?.takeIf { it.isNotEmpty() } ?: return refused(YandexDiskApi.Reply.Bad)
        return url to "Ссылка на протокол: $url\nПри повторной публикации файл обновится, ссылка останется той же."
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

/** Погоде хватает приблизительного места, как точность «километр» на iPhone. */
internal val locationPermissions = arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION)
