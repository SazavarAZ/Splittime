package ru.fotofinish.splittime.protocol

import kotlin.math.abs

enum class RaceVariant(val storage: String, val title: String, val subtitle: String, val timerMode: Int) {
    SKI("ski", "Лыжи / сноуборд", "Старт по номеру, один спортсмен на трассе", 0),
    TIME_TRIAL("timeTrial", "По времени", "Classic: старт — финиш, промежуточные отсечки", 0),
    SHUTTLE("shuttle", "Челночный бег", "Челнок с заданным числом отрезков", 1),
    PARALLEL("parallel", "Параллельный старт", "Один старт и до 14 финишей", 3),
    TURN("turn", "Последовательный старт", "Друг за другом, до 20 спортсменов на трассе", 4),
    SHORT_TRACK("shortTrack", "Шорт-трек", "Круги на одном датчике", 2);

    companion object {
        fun fromStored(raw: String?): RaceVariant = entries.firstOrNull { it.storage == raw } ?: SKI
    }
}

data class SensorSettings(
    val group: Int = 1,
    val sensorNum: Int = 1,
    val sensorTotal: Int = 2,
    val auto: Boolean = false,
    val external: Int = 1,
    val contactsOpen: Boolean = true,
    val board: Int = 0,
    val segments: Int = 2,
    val displayTime: Int = 6,
    val splits: Boolean = false,
)

data class Starter(
    val bib: Int,
    val armedAt: Long,
    val crossedAt: Long? = null,
    val passedOver: Boolean = false,
    val marks: List<Long> = emptyList(),
) {
    fun allMarks(): List<Long> = listOfNotNull(crossedAt) + marks
}

data class Ghost(
    val bib: Int,
    val crossedAt: Long,
    val byPult: Boolean = false,
    /** Снял наблюдатель: «#u» шлёт ведущий, этот телефон команду не посылает. */
    val byLeader: Boolean = false,
)

data class ProtocolEntry(
    val id: Long,
    val at: Long,
    val bib: Int?,
    val seconds: Double?,
    val display: String,
    val raw: String,
    val manual: Boolean,
    val note: String,
    val mode: String,
    val bridgeSeq: Int?,
    val demo: Boolean,
    val run: Int? = null,
    val lane: Int? = null,
    val laneName: String? = null,
    val competitionId: String? = null,
    /** Тот же идентификатор, что iPhone кладёт в `RaceResult.id` и что другие телефоны возвращают в правке. */
    val uuid: String? = null,
    /** Секунды по часам телефона от старта до финиша. Расхождение с датчиком помечает «Проверить». */
    val backup: Double? = null,
    /** Текст до DSQ. Пока стоит DSQ, `seconds` пустые — в рейтинг время не входит. */
    val dsqFrom: String? = null,
    val dsqReason: String? = null,
    val splits: List<Double>? = null,
    /** Имя с карточки в момент записи. Поздняя правка списка старые строки не переписывает. */
    val athleteName: String? = null,
)

/** Удалённая строка протокола: журнал моста не возвращает её снова. */
data class DeletedLine(
    val seq: Int? = null,
    val text: String = "",
    val raw: Double? = null,
    val at: Long = 0L,
)

data class PersistedRace(
    val results: List<ProtocolEntry> = emptyList(),
    val course: List<Starter> = emptyList(),
    val ghosts: List<Ghost> = emptyList(),
    val syncedSeq: Int = 0,
    val bridgeId: String? = null,
    val tombs: List<DeletedLine>? = emptyList(),
)

sealed class StartOutcome {
    data class Send(val commands: List<String>) : StartOutcome()
    data class NeedOverride(val runningBib: Int) : StartOutcome()
    data class Rejected(val reason: String) : StartOutcome()
}

enum class PhoneRole(val storage: String, val title: String, val hint: String) {
    START("start", "Я на старте", "Номеронабиратель, СТАРТ, очередь, кто на трассе."),
    FINISH("finish", "Я на финише", "Кто на трассе с кнопкой «ФИНИШ». Старт даёт другой телефон."),
    WATCH("watch", "Я смотрю", "Только просмотр: кто на трассе и табло. Закончить тренировку и менять записи нельзя.");

    companion object {
        fun fromStored(raw: String?): PhoneRole = entries.firstOrNull { it.storage == raw } ?: START
    }
}

/**
 * Судейский цикл одного телефона: взвод старта, «на трассе», финиш, DNF, протокол.
 * Назначение финиша повторяет ядро iOS `RaceSession.finisherMatch` (допуск 2,5 с).
 * Старты пульта принимаются. Часы датчика, задержка «@ts», дорожки и журнал — как на iPhone.
 */
class JudgeConsole(
    delayStore: DelayStore? = null,
    var clock: () -> Long = { System.currentTimeMillis() },
) {
    var variant: RaceVariant = RaceVariant.SKI
    var settings: SensorSettings = SensorSettings()
    var demo: Boolean = false
    /** Имя на момент финиша, как `fillName` на iPhone. */
    var nameOf: (Int) -> String? = { null }

    val course = ArrayList<Starter>()
    val results = ArrayList<ProtocolEntry>()
    val tombs = ArrayList<DeletedLine>()
    val ghosts = ArrayList<Ghost>()
    val log = ArrayDeque<String>()
    val devices = ArrayList<BridgeDevice>()

    var bridgeState: BridgeSensorState = BridgeSensorState.Unknown
    var sensorConfig: SensorConfig? = null
    var sensorBattery: Double? = null
    var sensorVersion: String? = null
    var radioText: String? = null
    var bridgeBattery: BridgeBattery? = null
    var wifiInfo: String? = null
    var warning: String? = null
    var banner: String? = null
    var linkReady: Boolean = false
    var authFailed: Boolean = false
    var observer: Boolean = false
    var scanning: Boolean = false
    var syncedSeq: Int = 0
    var bridgeId: String? = null
    var password: String = ""
    var rejectedPassword: String? = null
    var role: PhoneRole = PhoneRole.START
    val pult = PultState()
    var startMac: String? = null
    var finishMac: String? = null
    var sharedSession: String? = null
    /** Адрес своей тренировки. Когда мост называет этот телефон оператором, его надо отдать командой @share. */
    var announceShare: String? = null
    /** Адрес ушёл мосту: сессию надо отдавать. */
    var onAnnounce: () -> Unit = {}
    var remoteCommands: List<String> = emptyList()
    /** Один «Стартовать всё равно» поверх пульта: номер и #T уходят, сброс — нет. */
    var acceptPultStart: Boolean = false
    var pultDefaultInterval: Int = 10
    val pultIntervals = HashMap<Int, Int>()
    val trial = TrialRun()
    val heat = ParallelHeat()
    var competition: Competition? = null
    /** Момент последнего старта для отсчёта интервала. Как `RaceSession.lastStartAt`: кнопка, строка `Start`, пульт. */
    var lastIntervalStart: Long? = null
    /** Номер в блоке «СТАРТ». Пустая трасса (не лыжи и не параллель) отдаёт финиш ему. */
    var currentBib: Int = 1
    var autoIncrement: Boolean = false
    var onAutoBib: (Int) -> Unit = {}
    /** Поправка хода часов датчика, млн⁻¹. 0 — выключена. Как `ClockCorrection.ppm`. */
    var clockPpm: Double = 0.0
    /** Номер датчика до шорт-трека. «Включить лыжи» возвращает его командой `#i`. */
    var sensorNumBeforeShort: Int? = null
    var sensorTotalBeforeShort: Int? = null
    var operatorRequest: String? = null
    var bridgePhones: Int = 1
    var logLast: Int = 0
    var logKnown: Boolean = false
    /** Идёт загрузка журнала. Через 10 с тишины считается законченной, как `syncTimeout` на iPhone. */
    var logSyncing: Boolean = false
        get() = field && clock() - logSyncAt < LOG_TIMEOUT_MS
        set(value) {
            field = value
            if (value) logSyncAt = clock()
        }
    private var logSyncAt = 0L

    /** Живые финиши без номера журнала, по порядку: старый мост присылает «@logged N» без строки. */
    private val awaitingLog = ArrayDeque<Pair<Long, Long>>()
    private var liveLine: String? = null
    var logUsed: Int = 0
    var logTotal: Int = 0
    var logReceived: Int = 0
    var logImported: Int = 0
    /** Время каждой строки `log`, для терминала. */
    val logTimes = ArrayDeque<Long>()
    var clockPhase: String = "notSet"
    var clockSetAt: Long? = null
    var clockSync: String = "idle"
    var clockNeedsRetry: Boolean = false
    private var clockTry = 0
    val startClock = SensorStartClock()
    private var bridgeBoot: Int? = null

    private var nextId = 1L
    private var lastStartTap = 0L
    private var startSendingUntil = 0L
    var lastAppliedMode: Int? = null
        private set
    private var lastSensorCommand: String? = null
    private var lastSensorCommandAt = 0L
    var pultCommandText: String? = null
    var pultCommandAt: Long? = null
    var pultStartRefusedAt: Long? = null
    private var seenStarts = ArrayDeque<Pair<String, Long>>()
    private var lastStartLineAt: Long? = null
    private var lateBurstUntil: Long? = null
    private var prevSensorAt: Long? = null
    private var gateArmedForNobody = false
    private var stray: Pair<Long, Set<Int>>? = null
    private var disownedArm: Int? = null
    private val skipSensorDnfUntil = ArrayDeque<Long>()
    /** Ответ «DNF» на «#u» пульта ждём 60 с, не 6. */
    private val pultDnfUntil = ArrayDeque<Long>()
    private val recentlyFinished = ArrayDeque<Pair<Starter, Long>>()
    /** DNF и «Не стартовал» за 30 минут: в список соперников финиша не входят и на трассу не возвращаются. */
    private val recentlyRemoved = ArrayDeque<Pair<Int, Long>>()
    private val pendingSplits = ArrayList<Double>()
    private val seenPultFinishes = ArrayDeque<Pair<String, Long>>()
    private val delay = LineDelay(delayStore)
    private var pendingLog = false
    private var pendingLogAt = 0L
    private var authRetried = false

    /** Новый пароль, отправленный «@setpass» и ещё не подтверждённый мостом. */
    var pendingPassword: String? = null
        private set
    /** Пока мост менял пароль, он потребовал вход: отвечать надо уже с известным итогом смены. */
    private var authAfterChange = false
    /** Отправленные «@auth» по порядку: «@auth fail» относится к паролю, который ушёл, а не к текущему. */
    private val sentAuth = ArrayDeque<Pair<String, Long>>()

    /** Чем кончилась смена пароля моста — строка под кнопкой, как `passwordChange` на iPhone. */
    var passwordChange: PasswordChange? = null

    /** Пароль, на который пришёл ответ. Мост отвечает сразу: запись старше 5 с — ответ потерян. */
    private fun answeredAuth(): String? {
        while (sentAuth.isNotEmpty() && clock() - sentAuth.first().second > 5_000) sentAuth.removeFirst()
        return sentAuth.removeFirstOrNull()?.first
    }
    var undoText: String? = null
        private set
    private var undo: Undo? = null

    private data class Undo(
        val text: String,
        val until: Long,
        val kind: Kind,
        val bib: Int,
        val course: List<Starter>,
        val ghosts: List<Ghost>,
        val resultId: Long?,
        val gate: Boolean,
        val disowned: Int?,
    ) {
        enum class Kind { START, RESULT }
    }

    fun exportRace(): PersistedRace = PersistedRace(
        results.toList(), course.toList(), ghosts.toList(), syncedSeq, bridgeId, tombs.toList(),
    )

    fun importRace(saved: PersistedRace) {
        results.clear()
        results.addAll(saved.results)
        course.clear()
        course.addAll(saved.course)
        ghosts.clear()
        ghosts.addAll(saved.ghosts)
        syncedSeq = saved.syncedSeq
        bridgeId = saved.bridgeId
        tombs.clear()
        tombs.addAll(saved.tombs.orEmpty())
        nextId = (results.maxOfOrNull { it.id } ?: 0L) + 1
    }

    fun canSendToSensor(): Boolean {
        if (demo) return true
        if (!linkReady || authFailed || observer) return false
        return bridgeState is BridgeSensorState.Connected || bridgeState is BridgeSensorState.Unknown
    }

    fun onLinkReady() {
        linkReady = true
        forgetAuthExchange()
        authRetried = false
        authFailed = false
        bridgeState = BridgeSensorState.Unknown
        sensorConfig = null
        delay.connected()
        if (password.isNotEmpty() && password == rejectedPassword) {
            authFailed = true
            banner = "Мост не принял сохранённый пароль. Введите новый: Настройки → Пароль моста."
            addLog("мост не принял сохранённый пароль — введите новый")
        }
    }

    fun onLinkLost() {
        linkReady = false
        forgetAuthExchange()
        logSyncing = false
        bridgeState = BridgeSensorState.Unknown
    }

    private fun forgetAuthExchange() {
        if (pendingPassword != null) passwordChange = PasswordChange.LinkLost
        sentAuth.clear()
        pendingPassword = null
        authAfterChange = false
        pendingLog = false
    }

    fun startPasswordChange(fresh: String) {
        pendingPassword = fresh
        authAfterChange = false
        passwordChange = PasswordChange.Sending
    }

    /**
     * Строка моста во время смены пароля. Старая прошивка сначала шлёт «@auth required» и только потом
     * «@ok пароль установлен», поэтому вход повторяется здесь, уже новым паролем.
     */
    fun passwordChangeReply(line: String): List<String> {
        val fresh = pendingPassword ?: return emptyList()
        if (PasswordReply.refused(line)) {
            passwordChange = PasswordChange.Refused(line.trim().removePrefix("@err").trim())
            return endPasswordChange()
        }
        if (!PasswordReply.accepted(line)) return emptyList()
        password = fresh
        passwordChange = PasswordChange.Done
        rejectedPassword = null
        authFailed = false
        authRetried = false
        return endPasswordChange()
    }

    /** Смена закончилась (принята, отказ или мост промолчал): вход, если мост его за это время потребовал. */
    fun endPasswordChange(): List<String> {
        pendingPassword = null
        val ask = authAfterChange && password.isNotEmpty() && password != rejectedPassword
        authAfterChange = false
        if (!ask) return emptyList()
        authRetried = true
        return listOf("@auth $password")
    }

    /** Старый мост молчит на «@loginfo»: через 2 с журнал запрашивается без него (iPhone `requestPendingLog`). */
    fun overdueLogRequest(): String? {
        if (!pendingLog || clock() - pendingLogAt < LOG_INFO_WAIT_MS) return null
        pendingLog = false
        if (!linkReady || authFailed || demo) return null
        logSyncing = true
        logReceived = 0
        logImported = 0
        return "@log $syncedSeq"
    }

    /** Команды сразу после «Готово». «@time» вызывающий заменяет на «@time <мс>» в момент отправки. */
    fun readyCommands(): List<Pair<Long, String>> {
        val out = ArrayList<Pair<Long, String>>()
        if (password.isNotEmpty() && password != rejectedPassword) {
            out += 600L to "@auth $password"
        }
        out += 1000L to "@status"
        if (password.isEmpty()) out += logSyncPlan(1400L)
        out += 2600L to "@bat"
        return out
    }

    private fun logSyncPlan(startAt: Long): List<Pair<Long, String>> = listOf(
        startAt to "@time",
        startAt + 250 to "@loginfo",
        startAt + 500 to "@diag",
    )

    /**
     * После «#c» телефона пульт тоже очищает «на трассе», иначе он считает, что старты ведёт сам, и телефон
     * больше не стартует. Не шлётся, пока пульт сам занял датчик (1,6 с после его команды).
     */
    fun pultResetAfter(command: String): String? {
        if (!command.trim().equals(Cmd.reset, ignoreCase = true) || demo || !pult.online) return null
        if (pultCommandAt?.let { clock() - it < 1_600 } == true) return null
        return PultCommands.CLEAR_COURSE
    }

    fun noteSent(command: String) {
        val text = command.trim()
        if (!text.startsWith("@")) {
            lastSensorCommand = text
            lastSensorCommandAt = clock()
        }
        when {
            text.startsWith("@auth ") -> {
                sentAuth.addLast(text.removePrefix("@auth ").trim() to clock())
                while (sentAuth.size > 8) sentAuth.removeFirst()
            }
            text == "@loginfo" -> {
                pendingLog = true
                pendingLogAt = clock()
            }
            text.startsWith("@log ") -> pendingLog = false
        }
        addLog("→ " + maskSecrets(text, password))
    }

    fun ingest(line: String, burst: Boolean = false): List<String> {
        val text = line.trim()
        if (text.isEmpty()) return emptyList()
        // Вход заблокирован: на этот «@auth» мост не ответит ни «ok», ни «fail».
        if (text.startsWith("@err слишком много неверных паролей")) answeredAuth()
        BridgeMessage.parse(text)?.let { return handleBridge(it, text) }
        addLog("← $text")
        val seenAt = clock()
        val arrived = delay.lineArrived(seenAt)
        val gapBurst = prevSensorAt?.let { seenAt - it < 50 } == true
        val unsure = !delay.lastTrusted && (burst || gapBurst)
        prevSensorAt = seenAt
        liveLine = text
        return try {
            handleSensor(text, arrived, seenAt, unsure, bridgeSeq = null, fromJournal = false)
        } finally {
            liveLine = null
        }
    }

    fun pultOwnsStarts(): Boolean = pult.ownsStarts(clock(), demo)

    /** «Сброс» не уходит, пока пульт ведёт старты или этот телефон только смотрит. */
    fun resetAllowed(): Boolean = canSendToSensor() && role != PhoneRole.WATCH && !pultOwnsStarts()

    fun planStart(bib: Int, force: Boolean): StartOutcome {
        if (role == PhoneRole.WATCH) return StartOutcome.Rejected("Роль «Я смотрю»: дать старт с этого телефона нельзя")
        if (role == PhoneRole.FINISH) return StartOutcome.Rejected("Старт даёт телефон на старте")
        if (!force && pultOwnsStarts() && !acceptPultStart) return StartOutcome.Rejected("Стартом управляет пульт")
        if (bib <= 0) return StartOutcome.Rejected("Введите номер")
        if (bib == Cmd.TRIAL_BIB) return StartOutcome.Rejected("№ 999 — номер пробного заезда, спортсмену его давать нельзя")
        if (bib > 998) return StartOutcome.Rejected("Номер от 1 до 998")
        val meet = competition
        if (meet != null && !meet.ended) {
            val used = CompetitionRules.usedAttempts(results, meet.id, bib)
            if (used >= meet.attempts) {
                return StartOutcome.Rejected("№ ${Cmd.pad(bib, 3)} уже использовал все попытки")
            }
        }
        val now = clock()
        if (!force && now - lastStartTap < 1200) return StartOutcome.Rejected("Подождите секунду — прошлый старт ещё взводится")
        if (!force && now < startSendingUntil) return StartOutcome.Rejected("Команды прошлого старта ещё уходят")
        val classic = variant.timerMode == TimerMode.CLASSIC.raw
        if (!force && classic && !demo) {
            val running = course.firstOrNull { it.crossedAt != null && it.bib != bib }
            if (running != null) return StartOutcome.NeedOverride(running.bib)
        }
        rememberUndo("Старт № ${Cmd.pad(bib, 3)}", Undo.Kind.START, bib, resultId = null)
        if (force && classic) course.removeAll { it.crossedAt != null && it.bib != bib }
        val want = variant.timerMode
        val reported = sensorConfig?.mode
        val needMode = if (reported != null) reported != want else lastAppliedMode != want
        val needShortId = variant == RaceVariant.SHORT_TRACK && sensorConfig?.total != 1
        // После шорт-трека датчик мог остаться «№ 1 из 1», хотя режим уже совпадает: номер шлём до #f.
        val needRestore = course.isEmpty() && needsSensorRestore(variant, settings)
        val setup = if (needMode || needShortId || needRestore) modeCommands(variant, settings) else emptyList()
        val commands = setup + listOf(Cmd.athlete(bib), Cmd.sync)
        if (setup.isNotEmpty()) lastAppliedMode = want
        startSendingUntil = now + 400L * (commands.size - 1) + 400
        lastStartTap = now
        course.removeAll { it.bib == bib }
        course.add(Starter(bib, now, null))
        currentBib = bib
        lastIntervalStart = now
        gateArmedForNobody = false
        startRefusedBib = null
        if (disownedArm == bib) disownedArm = null
        if (variant == RaceVariant.PARALLEL) heat.markStart(now)
        undoText = undo?.text
        return StartOutcome.Send(commands)
    }

    fun manualFinish(bib: Int): List<String> {
        val s = course.firstOrNull { it.bib == bib } ?: return emptyList()
        val now = clock()
        val seconds = (now - (s.crossedAt ?: s.armedAt)) / 1000.0
        rememberUndo("Финиш № ${Cmd.pad(bib, 3)}", Undo.Kind.RESULT, bib, resultId = null)
        val id = addResult(
            at = now,
            bib = bib,
            seconds = seconds,
            display = TimeFormat.format(seconds),
            raw = "ручное $bib $now",
            manual = true,
            note = "ручной финиш с телефона",
            bridgeSeq = null,
        )
        undo = undo?.copy(resultId = id)
        val send = releaseSensor(s, recordOnSensorDnf = false)
        removeFromCourse(bib, now)
        return send + ghostsToDrop()
    }

    /** Демо-«ФИНИШ»: время запланированного заезда, строка демо, без пометки ручного финиша телефона. */
    fun recordDemoFinish(bib: Int, seconds: Double) {
        if (!demo || course.none { it.bib == bib }) return
        val now = clock()
        val shown = TimeFormat.format(seconds)
        addResult(now, bib, seconds, shown, TimeFormat.demoFin(seconds), manual = false, note = "", bridgeSeq = null)
        removeFromCourse(bib, now)
    }

    /** Нажатие по времени дорожки переносит результат на другую дорожку. */
    fun moveLane(from: Int, to: Int) {
        if (from == to) return
        heat.move(from, to)
        heat.lanes.forEach { lane ->
            val id = lane.resultId ?: return@forEach
            val row = results.firstOrNull { it.id == id } ?: return@forEach
            replace(row.copy(lane = lane.id, laneName = heat.name(lane.id)))
        }
    }

    /**
     * «Записать DNF». В последовательном старте у первого, чей старт датчик видел,
     * уходит «#u», а строка «DNF» датчика пишет протокол. Остальным запись локальная:
     * «#u» сейчас снял бы первого.
     */
    fun recordDnf(bib: Int): List<String> {
        val s = course.firstOrNull { it.bib == bib } ?: return emptyList()
        val turn = variant == RaceVariant.TURN && !demo
        if (turn && s.crossedAt != null && sensorHead() == bib && canSendToSensor()) {
            addLog("DNF № ${Cmd.pad(bib, 3)} — жду ответ датчика")
            return listOf(Cmd.dnf)
        }
        rememberUndo("DNF № ${Cmd.pad(bib, 3)}", Undo.Kind.RESULT, bib, resultId = null)
        val now = clock()
        val id = addResult(now, bib, null, "DNF", "DNF $bib $now", manual = true, note = "", bridgeSeq = null)
        if (variant == RaceVariant.PARALLEL) {
            val lane = heat.recordDnf(id, "DNF", bib)
            if (lane != null) replace(results.first { it.id == id }.copy(lane = lane, laneName = heat.name(lane)))
        }
        undo = undo?.copy(resultId = id)
        val send = releaseSensor(s, recordOnSensorDnf = false)
        dropFromCourse(bib, clock())
        // «#c» уходит после окна «Отменить», не сразу: последний на трассе ждёт пять секунд.
        return send.filter { it != Cmd.reset } + ghostsToDrop()
    }

    /** «Не стартовал — убрать без результата». */
    fun didNotStart(bib: Int): List<String> {
        val s = course.firstOrNull { it.bib == bib } ?: return emptyList()
        rememberUndo("Убран № ${Cmd.pad(bib, 3)}", Undo.Kind.RESULT, bib, resultId = null)
        val send = releaseSensor(s, recordOnSensorDnf = false, started = false)
        dropFromCourse(bib, clock())
        return send + ghostsToDrop()
    }

    fun undo(): List<String> {
        val u = undo ?: return emptyList()
        val now = clock()
        if (now > u.until) {
            undo = null
            undoText = null
            return emptyList()
        }
        if (u.kind == Undo.Kind.START) {
            val current = course.firstOrNull { it.bib == u.bib }
            if (current?.crossedAt != null) {
                banner = "№ ${Cmd.pad(u.bib, 3)} уже ушёл со старта — отменить нельзя"
                undo = null
                undoText = null
                return emptyList()
            }
        }
        course.clear()
        course.addAll(u.course)
        ghosts.clear()
        ghosts.addAll(u.ghosts)
        u.resultId?.let { id -> results.removeAll { it.id == id } }
        gateArmedForNobody = u.gate
        disownedArm = u.disowned
        undo = null
        undoText = null
        if (u.kind == Undo.Kind.START && course.none { it.bib == u.bib }) {
            if (course.isEmpty() && variant != RaceVariant.TURN && resetAllowed() && !demo) return listOf(Cmd.reset)
            if (course.isNotEmpty() && variant != RaceVariant.TURN && !demo) gateArmedForNobody = true
        }
        return emptyList()
    }

    fun clearCourse(): List<String> {
        val send = resetAllowed()
        course.clear()
        ghosts.clear()
        gateArmedForNobody = false
        stray = null
        disownedArm = null
        skipSensorDnfUntil.clear()
        pultDnfUntil.clear()
        recentlyFinished.clear()
        recentlyRemoved.clear()
        return if (send) listOf(Cmd.reset) else emptyList()
    }

    fun deleteResult(id: Long) {
        if (role == PhoneRole.WATCH) return
        val row = results.firstOrNull { it.id == id } ?: return
        rememberDeleted(listOf(row))
        results.removeAll { it.id == id }
    }

    /** DSQ снимает время из рейтинга. «Снять DSQ» возвращает его из `dsqFrom`. № 999 в протокол не пишется. */
    fun setDsq(id: Long, on: Boolean, reason: String? = null): Boolean {
        if (role == PhoneRole.WATCH) return false
        val item = results.firstOrNull { it.id == id } ?: return false
        if (item.bib == Cmd.TRIAL_BIB) return false
        if (on) {
            val why = reason?.trim()?.takeIf { it.isNotEmpty() }
            val from = if (item.display.equals("DSQ", ignoreCase = true)) item.dsqFrom else item.display
            replace(item.copy(display = "DSQ", seconds = null, dsqFrom = from, dsqReason = why))
        } else {
            val shown = item.dsqFrom ?: item.seconds?.let { TimeFormat.format(it) } ?: item.raw.ifBlank { item.display }
            replace(item.copy(display = shown, seconds = TimeFormat.seconds(shown), dsqFrom = null, dsqReason = null))
        }
        return true
    }

    /** Поменять номера двух строк протокола. Пробный номер 999 на место не встаёт. */
    fun swapBibs(first: Long, second: Long): Boolean {
        if (role == PhoneRole.WATCH || first == second) return false
        val a = results.firstOrNull { it.id == first } ?: return false
        val b = results.firstOrNull { it.id == second } ?: return false
        if (a.bib == Cmd.TRIAL_BIB || b.bib == Cmd.TRIAL_BIB) return false
        replace(a.copy(bib = b.bib))
        replace(b.copy(bib = a.bib))
        return true
    }

    fun removeDemo() {
        if (role == PhoneRole.WATCH) return
        results.removeAll { it.demo }
    }

    fun clearResults() {
        if (role == PhoneRole.WATCH) return
        rememberDeleted(results)
        results.clear()
    }

    /** Удаляет только строки на экране. Остальной журнал остаётся, удалённые не возвращаются из моста. */
    fun clearResults(ids: Set<Long>) {
        if (role == PhoneRole.WATCH || ids.isEmpty()) return
        rememberDeleted(results.filter { it.id in ids })
        results.removeAll { it.id in ids }
    }

    fun dismissGate() {
        gateArmedForNobody = false
        stray = null
    }

    /** Снимает номер с трассы и не пишет результат. */
    fun pullOff(bib: Int) {
        dropFromCourse(bib, clock())
        if (startRefusedBib == bib) startRefusedBib = null
    }

    var sensorIdHidden: Boolean = false

    var startRefusedBib: Int? = null

    fun clearPultRefusal() {
        pultStartRefusedAt = null
    }

    fun acknowledgeSensorId() {
        sensorIdHidden = true
    }

    fun undoUntil(): Long = undo?.until ?: 0L

    /** «Изменить»: номер и время или статус DNF / DNS / DSQ. № 999 не ставится. */
    fun editResult(id: Long, bibText: String, timeText: String): Boolean {
        if (role == PhoneRole.WATCH) return false
        val item = results.firstOrNull { it.id == id } ?: return false
        val rawBib = bibText.trim()
        val bib = if (rawBib.isEmpty()) item.bib else rawBib.toIntOrNull()
        if (rawBib.isNotEmpty() && bib == null) return false
        if (bib == Cmd.TRIAL_BIB || (bib != null && bib !in 1..998)) return false
        val text = timeText.trim()
        if (text.isEmpty()) return false
        val upper = text.uppercase()
        val status = upper in setOf("DNF", "DNS", "DSQ")
        val seconds = if (status) null else TimeFormat.seconds(text) ?: return false
        val display = if (status) upper else TimeFormat.format(seconds!!)
        val note = ResultMarks.edited(item.note, item)
        val from = if (upper == "DSQ" && !item.display.equals("DSQ", ignoreCase = true)) item.display else item.dsqFrom
        replace(
            item.copy(
                bib = bib,
                seconds = seconds,
                display = display,
                manual = true,
                note = note,
                dsqFrom = if (upper == "DSQ") from else null,
                dsqReason = if (upper == "DSQ") item.dsqReason else null,
            ),
        )
        if (bib != item.bib) bibEdited(item.bib, bib, item.at, item.seconds)
        return true
    }

    /** Перезаезд: строка выходит из протокола соревнования (в журнале остаётся с пометкой), спортсмен снова в очереди попытки. */
    fun markRerun(id: Long): Boolean {
        if (role == PhoneRole.WATCH) return false
        val item = results.firstOrNull { it.id == id } ?: return false
        if (item.competitionId == null) return false
        val run = item.run?.let { " $it" }.orEmpty()
        val note = listOf(item.note, "перезаезд: попытка$run не засчитана").filter { it.isNotEmpty() }.distinct().joinToString("; ")
        replace(item.copy(note = note, manual = true, competitionId = null, run = null))
        return true
    }

    /** Вписать попытку соревнования вручную: время или DNF / DNS / DSQ. */
    fun addCompetitionResult(bib: Int, run: Int, text: String): Boolean {
        val meet = competition ?: return false
        if (role == PhoneRole.WATCH || bib !in 1..998 || run !in 1..meet.attempts) return false
        val upper = text.trim().uppercase()
        val status = upper in setOf("DNF", "DNS", "DSQ")
        val seconds = if (status) null else TimeFormat.seconds(text.trim()) ?: return false
        val id = addResult(clock(), bib, seconds, if (status) upper else TimeFormat.format(seconds!!), "", true, "нет результата; изменено вручную", null)
        results.firstOrNull { it.id == id }?.let { replace(it.copy(run = run)) }
        return true
    }

    /**
     * Правка с телефона на финише. Вызывается только после разрешения судьи.
     * Идентификатор строки — UUID, тот же, что в `session.json`. Числовой id принимается тоже.
     */
    fun applyRemoteEdit(edit: FinishEdit): Boolean {
        if (role == PhoneRole.WATCH) return false
        return when (edit.action) {
            "bib" -> {
                val item = findResult(edit.id) ?: return false
                val bib = edit.bib ?: return false
                if (bib !in 1..998) return false
                val old = item.bib
                replace(item.copy(bib = bib, note = edit.by.let { by ->
                    listOf(item.note, "номер с финиша${if (by.isBlank()) "" else " · $by"}").filter { it.isNotEmpty() }.joinToString("; ")
                }))
                bibEdited(old, bib, item.at, item.seconds)
                true
            }
            "ok" -> {
                val item = findResult(edit.id) ?: return false
                replace(item.copy(note = ""))
                true
            }
            "dnf" -> {
                if (edit.id != null) {
                    val item = findResult(edit.id) ?: return false
                    replace(item.copy(display = "DNF", seconds = null, note = "DNF с финиша"))
                    true
                } else {
                    val bib = edit.bib ?: return false
                    if (course.none { it.bib == bib }) return false
                    remoteCommands = recordDnf(bib)
                    true
                }
            }
            "dsq" -> {
                val item = findResult(edit.id) ?: return false
                val why = edit.reason?.trim()?.takeIf { it.isNotEmpty() }
                val from = if (item.display.equals("DSQ", ignoreCase = true)) item.dsqFrom else item.display
                replace(item.copy(display = "DSQ", seconds = null, dsqFrom = from, dsqReason = why))
                val lane = heat.lanes.firstOrNull { it.resultId == item.id }
                if (lane != null) heat.record(item.id, null, "DSQ", lane.id)
                true
            }
            else -> false
        }
    }

    private fun takePult(payload: String): List<String> {
        val event = PultEvent.parse(payload)
        val note = pult.apply(event, clock())
        if (note != null) addLog("пульт: $note")
        if (observer && event is PultEvent.Started || observer && event is PultEvent.Finished ||
            observer && event is PultEvent.Dnf || observer && event is PultEvent.CourseReset ||
            observer && event is PultEvent.Course
        ) {
            return emptyList()
        }
        if (observer) return emptyList()
        when (event) {
            is PultEvent.Started -> acceptPultStart(event.bib, event.ageSeconds)
            is PultEvent.Course -> mergePultCourse(event.items)
            is PultEvent.Dnf -> acceptPultDnf(event.bib)
            is PultEvent.Finished -> {
                if (!trial.coversPult(event.bib, event.result, clock())) {
                    acceptPultFinish(event.bib, event.result)
                    return pultCorrection(event.bib, event.result)
                }
            }
            is PultEvent.Command -> {
                pultCommandText = event.text.trim()
                pultCommandAt = clock()
            }
            PultEvent.CourseReset -> {
                course.clear()
                ghosts.clear()
                gateArmedForNobody = false
                stray = null
            }
            else -> Unit
        }
        return emptyList()
    }

    /**
     * В протоколе у этого финиша другой номер, чем записал пульт: поправить экран пульта
     * и заново передать ему, кто на трассе.
     */
    private fun pultCorrection(bib: Int, result: String): List<String> {
        if (!pult.online || observer || variant == RaceVariant.SHORT_TRACK || variant == RaceVariant.PARALLEL) return emptyList()
        val seconds = TimeFormat.seconds(result) ?: return emptyList()
        val right = results.take(20).firstOrNull { it.bridgeSeq == null && it.seconds != null && abs(it.seconds - seconds) < 0.02 }?.bib ?: return emptyList()
        if (right == bib || right <= 0) return emptyList()
        val now = clock()
        val riding = course.mapNotNull { starter -> starter.crossedAt?.let { starter.bib to ((now - it) / 1000).toInt() } }
        return listOf(PultCommands.correctFinish(bib, right), PultCommands.courseCommand(riding))
    }

    private fun acceptPultStart(bib: Int, ageSeconds: Double?) {
        if (ageSeconds != null && ageSeconds > COURSE_MAX_AGE_S) return
        if (course.any { it.bib == bib && it.crossedAt != null }) return
        val at = clock() - ((ageSeconds ?: 0.0) * 1000).toLong()
        course.removeAll { it.bib == bib }
        course.add(Starter(bib, at, at))
        lastIntervalStart = at
    }

    private fun mergePultCourse(items: List<Pair<Int, Int>>) {
        if (variant == RaceVariant.SHORT_TRACK || variant == RaceVariant.PARALLEL) return
        val now = clock()
        for ((bib, seconds) in items) {
            if (course.any { it.bib == bib }) continue
            val at = now - seconds * 1000L
            if (now - at >= COURSE_MAX_AGE_S * 1000) continue
            if (results.any { it.bib == bib && it.at >= at - 2_000 }) continue
            if (recentlyFinished.any { it.first.bib == bib && it.second > at }) continue
            if (recentlyRemoved.any { it.first == bib && now - it.second <= 1_800_000 && it.second > at }) continue
            val starter = Starter(bib, at, at)
            val index = course.indexOfFirst { (it.crossedAt ?: it.armedAt) > at }.let { if (it < 0) course.size else it }
            course.add(index, starter)
        }
    }

    private fun acceptPultDnf(bib: Int) {
        val starter = course.firstOrNull { it.bib == bib } ?: return
        val deferred = pult.firmware == null || pultVersionAtLeast(pult.firmware, 2, 3)
        if (variant == RaceVariant.TURN && !demo && starter.crossedAt != null) {
            val head = sensorHead() == bib
            if (deferred && !head) {
                ghosts.removeAll { it.bib == bib }
                ghosts += Ghost(bib, starter.crossedAt, byPult = true)
            } else {
                pultDnfUntil.addLast(clock() + 60_000)
            }
        }
        val now = clock()
        addResult(now, bib, null, "DNF", "DNF pult $bib $now", manual = true, note = "пульт", bridgeSeq = null)
        dropFromCourse(bib, now)
    }

    private fun acceptPultFinish(bib: Int, result: String) {
        val key = "$bib $result"
        val now = clock()
        while (seenPultFinishes.isNotEmpty() && now - seenPultFinishes.first().second > 900_000) seenPultFinishes.removeFirst()
        if (seenPultFinishes.any { it.first == key }) return
        seenPultFinishes.addLast(key to now)
        val seconds = TimeFormat.seconds(result)
        if (seconds != null && results.take(20).any { it.seconds != null && abs(it.seconds - seconds) < 0.02 }) {
            val match = finisherMatch(seconds, now, false)
            val who = if (match.byTime) match.bib else bib.takeIf { it > 0 }
            if (who != null && variant != RaceVariant.SHORT_TRACK && course.any { it.bib == who }) finishRemove(who, now)
            return
        }
        val match = finisherMatch(seconds, now, false)
        val pultBib = bib.takeIf { it > 0 }
        var note: String? = null
        val athlete = if (match.byTime && match.bib != null) {
            if (pultBib != null && pultBib != match.bib) note = "пульт дал № ${Cmd.pad(pultBib, 3)}"
            else if (match.ambiguous) note = match.note ?: AMBIGUOUS
            match.bib
        } else if (pultBib != null) {
            pultBib
        } else {
            if (match.guessed) note = GUESS
            match.bib
        }
        val display = if (seconds != null) TimeFormat.format(seconds) else result.ifBlank { "—" }
        addResult(now, athlete, seconds, display, "pult $result", manual = false, note = note.orEmpty(), bridgeSeq = null)
        if (athlete != null) {
            if (variant == RaceVariant.SHORT_TRACK) lap(athlete, now) else finishRemove(athlete, now)
        }
    }

    private fun rememberSensors() {
        val target = bridgeState.targetOrNull
        val config = sensorConfig ?: return
        val (start, finish) = SensorAddresses.learn(target, config)
        if (start != null) {
            startMac = start
            if (finishMac?.uppercase() == start) finishMac = null
        }
        if (finish != null) {
            finishMac = finish
            if (startMac?.uppercase() == finish) startMac = null
        }
    }

    fun refreshUndo() {
        val u = undo ?: return
        if (clock() > u.until) {
            undo = null
            undoText = null
        }
    }

    fun modeCommands(variant: RaceVariant = this.variant, settings: SensorSettings = this.settings): List<String> {
        val list = ArrayList<String>()
        if (variant == RaceVariant.SHORT_TRACK) list += Cmd.sensorId(1, 1)
        else if (needsSensorRestore(variant, settings)) {
            val (num, total) = restoreSensorId()
            list += Cmd.sensorId(num, total)
        }
        list += Cmd.mode(variant.timerMode)
        if (variant == RaceVariant.SKI) {
            list += Cmd.auto(false)
            return list
        }
        if (variant == RaceVariant.SHUTTLE) list += Cmd.segments(settings.segments.coerceIn(1, 99))
        list += Cmd.auto(settings.auto)
        if (settings.auto || variant == RaceVariant.SHORT_TRACK) list += Cmd.displayTime(settings.displayTime.coerceIn(1, 99))
        if (variant == RaceVariant.TIME_TRIAL) list += Cmd.splits(settings.splits)
        return list
    }

    fun applyMode(): List<String> {
        if (course.isNotEmpty()) {
            banner = "На трассе есть спортсмены — режим датчику не меняю"
            return emptyList()
        }
        val commands = modeCommands()
        commitSensorId()
        lastAppliedMode = variant.timerMode
        return commands
    }

    /** Шорт-трек оставил «№ 1 из 1». Другой режим возвращает номер, который был до него. */
    fun needsSensorRestore(variant: RaceVariant = this.variant, settings: SensorSettings = this.settings): Boolean =
        variant != RaceVariant.SHORT_TRACK && (settings.sensorTotal == 1 || sensorConfig?.total == 1)

    fun restoreSensorId(): Pair<Int, Int> {
        val total = maxOf(2, sensorTotalBeforeShort ?: 2)
        val num = minOf(sensorNumBeforeShort ?: 1, total)
        return num to total
    }

    private fun commitSensorId() {
        if (variant == RaceVariant.SHORT_TRACK) {
            if (settings.sensorTotal != 1) {
                sensorNumBeforeShort = settings.sensorNum
                sensorTotalBeforeShort = settings.sensorTotal
            }
            settings = settings.copy(sensorNum = 1, sensorTotal = 1)
        } else if (settings.sensorTotal == 1 || sensorConfig?.total == 1) {
            val (num, total) = restoreSensorId()
            settings = settings.copy(sensorNum = num, sensorTotal = total)
        }
    }

    fun nextFinisher(): Int? =
        (course.firstOrNull { it.crossedAt != null } ?: course.firstOrNull { !it.passedOver })?.bib

    fun sensorHead(now: Long = clock()): Int? {
        val riders = course.mapNotNull { s -> s.crossedAt?.let { s.bib to it } }
        return (riders + ghosts.map { it.bib to it.crossedAt }).minByOrNull { it.second }?.first
    }

    fun notStarted(bib: Int): Boolean {
        val last = course.indexOfLast { it.crossedAt != null }
        if (last < 0) return false
        val i = course.indexOfFirst { it.bib == bib }
        return i in 0 until last && course[i].crossedAt == null
    }

    private fun handleBridge(message: BridgeMessage, raw: String): List<String> {
        when (message) {
            is BridgeMessage.State -> {
                val was = bridgeState.isConnected
                if (!message.state.isConnected && was) sensorConfig = null
                val changed = message.state != bridgeState
                bridgeState = message.state
                if (changed) addLog("мост: " + message.state.title)
                if (message.state.isConnected && !was) return listOf(Cmd.query)
            }
            BridgeMessage.ScanStarted -> scanning = true
            is BridgeMessage.ScanFinished -> {
                scanning = false
                addLog("мост: поиск завершён, найдено устройств: ${message.count}")
            }
            is BridgeMessage.Device -> {
                devices.removeAll { it.mac == message.device.mac }
                devices += message.device
                devices.sortByDescending { it.rssi }
            }
            is BridgeMessage.Error -> {
                val shown = maskSecrets(message.text, password)
                addLog("мост: $shown")
                banner = "Мост: $shown"
                if (message.text.contains("парол") || message.text.contains("оператор") || message.text.contains("@admin")) {
                    // отказ сменить пароль — пароль в приложении не подменяем
                }
            }
            is BridgeMessage.Ok -> {
                val text = message.text
                val words = text.split(' ')
                when {
                    text == "operator" -> {
                        observer = false
                        if (role == PhoneRole.WATCH) role = PhoneRole.START
                        addLog("мост: этот телефон — оператор")
                        val url = announceShare
                        if (!url.isNullOrBlank()) {
                            onAnnounce()
                            return listOf("@share $url")
                        }
                    }
                    words.firstOrNull() == "share" -> {
                        val url = words.getOrNull(1) ?: "-"
                        sharedSession = if (url == "-") null else url
                        addLog("мост: тренировка ${if (url == "-") "не объявлена" else url}")
                    }
                    text == "observer" || text == "operator phone" -> {
                        observer = true
                        banner = "Команды датчику шлёт другой телефон. Этот только смотрит протокол."
                        addLog("мост: наблюдатель")
                    }
                    words.size == 4 && words[0] == "phones" -> {
                        bridgePhones = words[1].toIntOrNull() ?: bridgePhones
                        addLog("мост: телефонов с паролем ${words[3]}")
                    }
                    text.startsWith("diag") -> {
                        addLog("мост: $text")
                        bridgeBoot = bootOf(text) ?: bridgeBoot
                        nameBridge()
                    }
                    text == "time" -> Unit
                    else -> addLog("мост: OK $text")
                }
            }
            BridgeMessage.AuthOk -> {
                answeredAuth()
                authRetried = false
                authFailed = false
                rejectedPassword = null
                addLog("мост: пароль принят")
                banner = null
                return logSyncPlan(400).map { it.second }
            }
            BridgeMessage.AuthFailed -> {
                val current = password.trim()
                val sent = answeredAuth() ?: current
                if (sent != current && current.isNotEmpty() && password != rejectedPassword) {
                    addLog("мост: прежний пароль не подошёл")
                    return if (sentAuth.any { it.first == current } || pendingPassword != null) emptyList() else listOf("@auth $current")
                }
                authFailed = true
                if (sent == current) rejectedPassword = password
                banner = "Неверный пароль моста. Настройки → Пароль моста."
                addLog("мост: неверный пароль")
            }
            BridgeMessage.AuthRequired -> {
                if (pendingPassword != null) {
                    authAfterChange = true
                    return emptyList()
                }
                if (password.isNotEmpty() && !authRetried && password != rejectedPassword) {
                    authRetried = true
                    return listOf("@auth $password")
                }
                if (password.isEmpty()) {
                    authFailed = true
                    banner = "Мост защищён паролем. Введите его: Настройки → Пароль моста."
                    addLog("мост защищён паролем")
                }
            }
            is BridgeMessage.Record -> {
                val had = results.size
                logReceived += 1
                if (logSyncing) logSyncing = true
                val answer = importRecord(message.record)
                logImported += (results.size - had).coerceAtLeast(0)
                return answer
            }
            is BridgeMessage.Logged -> {
                val text = message.text
                val ask = noteLogged(message.seq, hasText = !text.isNullOrBlank())
                if (text.isNullOrBlank()) {
                    tagLiveFinish(message.seq)
                    return ask
                }
                val arrived = delay.lineArrived(clock())
                return handleSensor(text, arrived, clock(), unsure = false, bridgeSeq = message.seq, fromJournal = true) + ask
            }
            is BridgeMessage.LogDone -> {
                logLast = message.last
                addLog("мост: журнал, записей ${message.count}")
                // Старый мост без «@loginfo»: о стёртом журнале видно только здесь.
                if (syncedSeq > 0 && message.last < syncedSeq) {
                    syncedSeq = 0
                    logSyncing = true
                    addLog("мост: журнал начат заново, загружаю с начала")
                    return listOf("@log 0")
                }
                logSyncing = false
            }
            is BridgeMessage.LogInfo -> {
                bridgeId = message.id ?: bridgeId
                logLast = message.last
                logKnown = true
                logUsed = message.used
                logTotal = message.total
                logSyncing = true
                logReceived = 0
                logImported = 0
                nameBridge()
                if (syncedSeq > 0 && message.last < syncedSeq) {
                    syncedSeq = 0
                    banner = "Журнал моста начался заново."
                    addLog("мост: журнал начат заново")
                }
                pendingLog = false
                return listOf("@log $syncedSeq")
            }
            BridgeMessage.Pong -> Unit
            is BridgeMessage.Wifi -> {
                wifiInfo = message.info
                addLog("мост: Wi-Fi ${message.info}")
            }
            is BridgeMessage.Pult -> return takePult(message.payload)
            is BridgeMessage.Battery -> {
                bridgeBattery = message.battery
                if (message.battery?.isLow == true) banner = "Мост: заряд ${message.battery.percent}% — пора заряжать"
            }
            is BridgeMessage.OperatorRequest -> {
                operatorRequest = message.who
                if (message.who != null) banner = "Телефон ${message.who} просит роль оператора"
            }
            is BridgeMessage.Stamp -> delay.stamp(message.ms, clock())
            is BridgeMessage.Warning -> {
                val shown = maskSecrets(message.text, password)
                warning = shown
                banner = "Мост предупреждает: $shown"
                addLog("мост: $shown")
            }
            is BridgeMessage.Other -> addLog("мост: " + maskSecrets(raw, password))
        }
        return emptyList()
    }

    /**
     * Мост записал строку [seq]. Если номера перед ней пропущены, часть строк потерялась по дороге:
     * счётчик остаётся перед дыркой, и журнал запрашивается с неё (iPhone `case .logged`).
     */
    private fun noteLogged(seq: Int, hasText: Boolean): List<String> {
        logLast = maxOf(logLast, seq)
        if (logSyncing) return emptyList()
        if (seq == syncedSeq + 1 || syncedSeq == 0 || (!hasText && seq > syncedSeq)) {
            syncedSeq = seq
            return emptyList()
        }
        if (seq <= syncedSeq) return emptyList()
        addLog("мост: пропущены записи журнала ${syncedSeq + 1}–${seq - 1}, загружаю")
        logSyncing = true
        return listOf("@loginfo")
    }

    /** «@logged N» без строки: номер получает первый живой финиш последних двух минут, который его ещё ждёт. */
    private fun tagLiveFinish(seq: Int) {
        while (awaitingLog.isNotEmpty()) {
            val (id, at) = awaitingLog.removeFirst()
            if (clock() - at > 120_000) continue
            val row = results.firstOrNull { it.id == id && it.bridgeSeq == null } ?: continue
            replace(row.copy(bridgeSeq = seq))
            return
        }
    }

    private fun importRecord(rec: BridgeRecord): List<String> {
        syncedSeq = maxOf(syncedSeq, rec.seq)
        if (wasDeleted(rec.seq, rec.text, rec.epochMs)) return emptyList()
        if (trial.covers(rec.text, rec.epochMs)) return emptyList()
        if (rec.athlete == Cmd.TRIAL_BIB) return emptyList()
        if (results.any { it.bridgeSeq == rec.seq && it.raw == rec.text }) return emptyList()
        val whenMs = rec.epochMs
        val fresh = whenMs != null && clock() - whenMs < 600_000
        if (SensorReply.parse(rec.text) is SensorReply.Start) {
            if (whenMs == null) return emptyList()
            if (!fresh) {
                val bib = rec.athlete
                if (bib != null && bib != Cmd.TRIAL_BIB) journalOldStart(bib, whenMs)
                return emptyList()
            }
            return handleSensor(rec.text, whenMs, whenMs, unsure = false, bridgeSeq = rec.seq, fromJournal = true)
        }
        if (!ResultDetector.looksLikeTime(rec.text)) return emptyList()
        if (!fresh) {
            val at = whenMs ?: clock()
            val seconds = TimeFormat.seconds(rec.text)
            val dated = whenMs != null
            addResult(
                at, rec.athlete, seconds, seconds?.let { TimeFormat.format(it) } ?: rec.text, rec.text, false,
                if (dated) "С моста" else "", rec.seq, if (dated) variant.title else JOURNAL,
            )
            return emptyList()
        }
        return handleSensor(rec.text, whenMs!!, whenMs, unsure = false, bridgeSeq = rec.seq, fromJournal = true)
    }

    /** Старт из журнала старше 10 минут: на трассу, если он не старше 3 часов и после него нет результата. */
    private fun journalOldStart(bib: Int, at: Long) {
        if (clock() - at >= COURSE_MAX_AGE_S * 1000) return
        if (results.any { it.bib == bib && it.at >= at }) return
        addMissedStart(bib, at)
    }

    private fun addMissedStart(bib: Int, at: Long) {
        if (bib <= 0 || variant == RaceVariant.SHORT_TRACK || variant == RaceVariant.PARALLEL) return
        if (course.any { it.bib == bib }) return
        if (recentlyFinished.any { it.first.bib == bib && it.second > at }) return
        if (recentlyRemoved.any { it.first == bib && clock() - it.second <= 1_800_000 && it.second > at }) return
        val starter = Starter(bib, at, at)
        val index = course.indexOfFirst { (it.crossedAt ?: it.armedAt) > at }.let { if (it < 0) course.size else it }
        course.add(index, starter)
    }

    private fun nameBridge() {
        val id = bridgeId ?: return
        val boot = bridgeBoot ?: return
        delay.identified("$id#$boot", clock())
    }

    fun beginClock() {
        clockPhase = "sending"
        clockSync = "idle"
        clockTry = 0
        clockNeedsRetry = false
    }

    fun clockAccepted(at: Long = clock()) {
        clockPhase = "set"
        clockSetAt = at
        clockNeedsRetry = false
        clockSync = "idle"
    }

    /** Датчик ответил «Invalid action» на постановку времени: одна повторная попытка, потом отказ. */
    fun clockRefused() {
        if (clockPhase != "sending") return
        if (clockTry >= 1) {
            clockPhase = "refused"
            clockNeedsRetry = false
            banner = "Датчик не принял время с двух попыток. Нажмите «Сброс» на датчике и повторите; время принимает только стартовый датчик"
            return
        }
        clockTry += 1
        clockNeedsRetry = true
    }

    private fun handleSensor(
        line: String,
        arrived: Long,
        seenAt: Long,
        unsure: Boolean,
        bridgeSeq: Int?,
        fromJournal: Boolean,
    ): List<String> {
        if (SensorReply.numBib(line) != null) {
            checkNum(line, arrived)
            return emptyList()
        }
        if (trial.consume(line, arrived)) return emptyList()
        when (val reply = SensorReply.parse(line)) {
            is SensorReply.Finish -> return onFinish(line, reply.seconds, arrived, unsure, bridgeSeq, explicit = true)
            is SensorReply.Start -> return onStart(line, reply.number, arrived, seenAt, learn = !fromJournal)
            is SensorReply.Split -> {
                val alone = variant == RaceVariant.TIME_TRIAL || (variant != RaceVariant.PARALLEL && course.size <= 1)
                if (alone && pendingSplits.none { abs(it - reply.seconds) < 0.0005 }) pendingSplits += reply.seconds
                return emptyList()
            }
            is SensorReply.Config -> {
                sensorConfig = reply.config
                if ((reply.config.total ?: 0) > 1) sensorIdHidden = false
                rememberSensors()
            }
            is SensorReply.Id -> {
                sensorConfig = (sensorConfig ?: SensorConfig()).copy(number = reply.number, total = reply.total)
                if (reply.total > 1) sensorIdHidden = false
            }
            is SensorReply.Battery -> sensorBattery = reply.volts
            is SensorReply.Version -> sensorVersion = reply.text
            is SensorReply.Radio -> {
                val word = when {
                    reply.rssi >= -70 && reply.snr >= 10 -> "отличный"
                    reply.rssi >= -85 && reply.snr >= 5 -> "хороший"
                    else -> "слабый"
                }
                radioText = "Радиосвязь: ${reply.rssi} дБм, SNR ${reply.snr} — $word"
            }
            SensorReply.Ok, SensorReply.Err1, SensorReply.Err2 -> Unit
            SensorReply.InvalidAction -> {
                if (clockPhase == "sending") clockRefused()
                else if (PultRefusal.isPult(pultCommandText, pultCommandAt, lastSensorCommandAt, clock())) {
                    pultStartRefusedAt = clock()
                    banner = "Датчик не принял старт с пульта"
                } else if (course.isNotEmpty()) {
                    val bib = course.last().bib
                    startRefusedBib = bib
                    banner = "Датчик не принял старт"
                }
            }
            SensorReply.Other -> {
                if (variant == RaceVariant.TURN && line.equals("DNF", ignoreCase = true)) return onSensorDnf()
                if (ResultDetector.looksLikeTime(line)) {
                    val seconds = TimeFormat.seconds(line) ?: return emptyList()
                    return onFinish(line, seconds, arrived, unsure, bridgeSeq, explicit = false)
                }
            }
        }
        return emptyList()
    }

    private fun onStart(line: String, number: Int?, arrived: Long, seenAt: Long, learn: Boolean): List<String> {
        if (!takeStartLine(line)) return emptyList()
        val crossed = startClock.crossing(line, arrived, learn = learn, trusted = delay.lastTrusted)
        if (variant == RaceVariant.TURN && number != null && takeDisowned(number, crossed)) return ghostsToDrop()
        if (gateArmedForNobody) {
            gateArmedForNobody = false
            stray = arrived to course.filter { it.crossedAt != null }.map { it.bib }.toSet()
            lastStartLineAt = seenAt
            return emptyList()
        }
        val waiting = course.any { it.crossedAt == null && !it.passedOver }
        if (variant == RaceVariant.TURN && number != null) {
            // Подтверждение ставит номер в конец: первым у датчика становится тот, кто ушёл раньше.
            course.removeAll { it.bib == number }
            course.add(Starter(number, crossed, crossed))
            lastIntervalStart = crossed
        } else if (!waiting && !gateArmedForNobody && number != null && number != Cmd.TRIAL_BIB &&
            (pult.waitingGate == number || pult.queue.any { it.bib == number })
        ) {
            addMissedStart(number, crossed)
            lastIntervalStart = crossed
        } else {
            sensorStarted(crossed)
        }
        lastStartLineAt = seenAt
        if (seenAt - arrived > 1500) lateBurstUntil = seenAt + 1500
        return emptyList()
    }

    private fun sensorStarted(arrived: Long) {
        val waiting: (Starter) -> Boolean = { it.crossedAt == null && !it.passedOver }
        var i = course.indexOfLast { waiting(it) && it.armedAt <= arrived + 1000 }
        if (i < 0) i = course.indexOfLast(waiting)
        if (i < 0) return
        markCrossed(i, arrived)
        lastIntervalStart = arrived
    }

    private fun markCrossed(i: Int, at: Long) {
        course[i] = course[i].copy(crossedAt = at)
        if (variant == RaceVariant.TURN) return
        for (k in 0 until i) {
            if (course[k].crossedAt == null) course[k] = course[k].copy(passedOver = true)
        }
    }

    private fun onFinish(
        line: String,
        seconds: Double,
        arrived: Long,
        unsure: Boolean,
        bridgeSeq: Int?,
        explicit: Boolean,
    ): List<String> {
        if (!seconds.isFinite() || seconds >= TimeFormat.MAX_SECONDS) return emptyList()
        if (bridgeSeq != null && results.any { it.bridgeSeq == bridgeSeq && it.raw == line }) return emptyList()
        val existing = results.firstOrNull { it.raw == line && abs(it.at - arrived) < 120_000 }
        if (existing != null) {
            if (bridgeSeq != null && existing.bridgeSeq == null) replace(existing.copy(bridgeSeq = bridgeSeq))
            return emptyList()
        }
        if (!explicit) {
            val cmd = lastSensorCommand
            if (cmd != null && ResultDetector.isServiceCommand(cmd) && clock() - lastSensorCommandAt < 3000) return emptyList()
        }
        val shown = if (demo) seconds else ClockCorrection.apply(seconds, clockPpm)
        val display = TimeFormat.format(shown)
        if (observer && variant != RaceVariant.TURN) {
            addResult(arrived, null, shown, display, line, false, "", bridgeSeq, mode = COPY, splits = takeSplits(seconds))
            return emptyList()
        }
        if (variant == RaceVariant.TURN) takeGhostFinish(seconds, arrived)
        if (variant == RaceVariant.PARALLEL) {
            val startAt = arrived - (seconds * 1000).toLong()
            if (bridgeSeq == null && heat.belongsToPrevious(startAt)) {
                val late = heat.previousLane(line)
                val lateBib = late?.takeIf { it.resultId == null }?.bib?.takeIf { it > 0 }
                val lateNote = if (lateBib == null) {
                    "финиш прошлого заезда пришёл после «Старт готов», у дорожки уже было время — номер не поставлен"
                } else {
                    "финиш прошлого заезда пришёл после «Старт готов»"
                }
                val id = addResult(arrived, lateBib, shown, display, line, false, lateNote, bridgeSeq, lane = late?.id, laneName = late?.let { heat.name(it.id) }, splits = takeSplits(seconds))
                if (late != null && late.resultId == null) heat.recordPrevious(id, shown, display, late.id)
                return emptyList()
            }
            val raw = heat.laneFor(line)
            val fromJournal = bridgeSeq != null
            val journalLane = if (fromJournal) {
                ParallelHeat.journalLane(line, fresh = clock() - arrived < 600_000, variant = variant, heat = heat)
            } else {
                raw
            }
            val closed = raw != null && heat.lanes.firstOrNull { it.id == raw }?.resultId != null
            val lane = if (fromJournal && journalLane == null && !closed) null else raw
            val bib = lane?.let { heat.bib(it) }?.takeIf { it > 0 }
            val note = when {
                lane == null -> "дорожка не определена"
                closed -> "у дорожки уже есть финиш в этом заезде"
                heat.laneIsFromSensor(line) -> heat.name(lane)
                else -> heat.name(lane) + " — первая свободная"
            }
            val shownLane = if (closed) null else lane
            val id = addResult(
                arrived, bib, shown, display, line, false, note, bridgeSeq,
                lane = shownLane, laneName = shownLane?.let { heat.name(it) }, splits = takeSplits(seconds),
            )
            if (shownLane != null) heat.record(id, shown, display, shownLane)
            if (bib != null) finishRemove(bib, arrived)
            return emptyList()
        }
        var match = finisherMatch(seconds, arrived, unsure)
        var at = arrived
        if (!match.byTime && variant != RaceVariant.SHORT_TRACK) {
            lateFinisher(seconds, arrived)?.let { late ->
                match = match.copy(bib = late.bib, byTime = true, guessed = false, ambiguous = late.ambiguous, note = if (late.ambiguous) AMBIGUOUS else null)
                at = late.finishedAt
            }
        }
        // Запись журнала пришла с опозданием: первый на трассе и «текущий номер» уже чужие — номер только по времени старта.
        val stale = bridgeSeq != null && clock() - arrived >= RECENT_MS
        val fromQueue = match.bib.takeIf { !stale || match.byTime }
        val bib = when (variant) {
            RaceVariant.SKI -> fromQueue
            else -> fromQueue ?: currentBib.takeIf { !stale && it in 1..998 }
        }
        var note = if (stale && bib == null) LATE_JOURNAL else ""
        if (fromQueue != null && (match.ambiguous || match.guessed)) note = match.note.orEmpty()
        if (fromQueue == null && bib != null && variant != RaceVariant.SKI) note = CURRENT_NOTE
        if (takeStray(bib)) note = listOf(note, STRAY).filter { it.isNotEmpty() }.joinToString("; ")
        val starter = bib?.let { b -> course.firstOrNull { it.bib == b } }
        val backup = if (!demo) BackupTime.runTime(starter?.crossedAt, at) else null
        if (backup != null && BackupTime.isSuspicious(shown, backup)) {
            note = listOf(note, CHECK_MARK).filter { it.isNotEmpty() }.joinToString("; ")
        }
        addResult(at, bib, shown, display, line, manual = false, note = note, bridgeSeq = bridgeSeq, backup = backup, splits = takeSplits(seconds))
        // «Увеличивать номер спортсмена после результата»: номер был не из стартового блока, а «текущий».
        if (fromQueue == null && variant != RaceVariant.SKI && autoIncrement && bridgeSeq == null) {
            currentBib = minOf(998, currentBib + 1)
            onAutoBib(currentBib)
        }
        if (fromQueue == null || bib == null) return emptyList()
        if (variant == RaceVariant.SHORT_TRACK) {
            lap(bib, at)
            return emptyList()
        }
        finishRemove(bib, at)
        return ghostsToDrop()
    }

    private data class Match(val bib: Int?, val byTime: Boolean, val guessed: Boolean, val ambiguous: Boolean, val note: String?)

    private fun finisherMatch(runTime: Double?, now: Long, unsure: Boolean): Match {
        var had = false
        if (runTime != null && runTime > 0) {
            val expected = now - (runTime * 1000).toLong()
            val candidates = course.mapNotNull { s ->
                s.allMarks().minOfOrNull { abs(it - expected) }?.let { s.bib to it }
            }.sortedBy { it.second }
            had = candidates.isNotEmpty()
            val best = candidates.firstOrNull()
            if (best != null && best.second <= MATCH_MS) {
                val rival = candidates.getOrNull(1)
                val close = rival != null && rival.second <= MATCH_MS && rival.second - best.second < AMBIGUITY_MS
                val late = lateRival(best.first, runTime, now, unsure)
                val finished = finishedRival(expected, best.second, best.first)
                val ambiguous = close || late != null || finished != null
                val note = when {
                    late != null -> "строка финиша могла опоздать — возможно, это № ${Cmd.pad(late, 3)}"
                    finished != null -> "по времени лучше подходит № ${Cmd.pad(finished, 3)}, у него уже есть финиш — проверьте оба"
                    close -> AMBIGUOUS
                    else -> null
                }
                return Match(best.first, true, false, ambiguous, note)
            }
        }
        val recent = if (variant == RaceVariant.SHORT_TRACK && runTime != null && runTime > 0) {
            val limit = now - (runTime * 1000).toLong() + MATCH_MS
            course.mapNotNull { s -> s.allMarks().filter { it <= limit }.maxOrNull()?.let { s.bib to it } }
                .maxByOrNull { it.second }?.first
        } else {
            null
        }
        if (recent != null) return Match(recent, false, true, false, GUESS)
        val next = nextFinisher()
        val guessed = had && next != null
        return Match(next, false, guessed, false, if (guessed) GUESS else null)
    }

    private data class Late(val bib: Int, val finishedAt: Long, val ambiguous: Boolean)

    private fun lateFinisher(runTime: Double, now: Long): Late? {
        val crossed = course.mapNotNull { s -> s.crossedAt?.let { s.bib to it } }.sortedBy { it.second }
        if (lateBurstUntil != null && now <= lateBurstUntil!!) {
            val runMs = (runTime * 1000).toLong()
            val fits = crossed.map { it.first to it.second + runMs }
                .filter { it.second <= now + MATCH_MS && it.second >= now - 30_000 }
            val first = fits.firstOrNull() ?: return null
            return Late(first.first, first.second, fits.size > 1)
        }
        val lastLine = lastStartLineAt ?: return null
        if (now - lastLine !in 0..500) return null
        val last = crossed.lastOrNull() ?: return null
        val first = crossed.firstOrNull() ?: return null
        val runMs = (runTime * 1000).toLong()
        if (last.second + runMs > now + MATCH_MS) return Late(first.first, now, crossed.size > 1)
        return null
    }

    private fun lateRival(bib: Int, runTime: Double, now: Long, unsure: Boolean): Int? {
        if (variant == RaceVariant.SHORT_TRACK) return null
        val mine = course.firstOrNull { it.bib == bib }?.crossedAt ?: return null
        val expected = now - (runTime * 1000).toLong()
        if (!unsure && abs(expected - mine) <= CLEAN_MS) return null
        val window = if (unsure) 60_000L else 8_000L
        return course.mapNotNull { s ->
            val at = s.crossedAt ?: return@mapNotNull null
            if (s.bib == bib || at >= mine) return@mapNotNull null
            if (expected - at <= window) s.bib to at else null
        }.maxByOrNull { it.second }?.first
    }

    private fun finishedRival(expected: Long, myDiff: Long, except: Int): Int? {
        if (variant == RaceVariant.SHORT_TRACK) return null
        val now = clock()
        val fresh = recentlyFinished.filter { now - it.second <= 1_800_000 }
        return fresh.mapNotNull { (s, _) ->
            if (s.bib == except) return@mapNotNull null
            val marks = s.allMarks()
            if (marks.none { expected - it > 0 }) return@mapNotNull null
            val d = marks.minOf { abs(it - expected) }
            if (d < myDiff && d <= MATCH_MS) s.bib to d else null
        }.minByOrNull { it.second }?.first
    }

    private fun onSensorDnf(): List<String> {
        if (consumeSkipDnf()) return ghostsToDrop()
        if (consumeHeadGhost()) return ghostsToDrop()
        val bib = sensorHead() ?: nextFinisher() ?: return emptyList()
        addResult(clock(), bib, null, "DNF", "DNF", manual = false, note = "", bridgeSeq = null)
        removeFromCourse(bib, clock())
        ghosts.removeAll { it.bib == bib }
        return ghostsToDrop()
    }

    private fun releaseSensor(s: Starter, recordOnSensorDnf: Boolean, started: Boolean = true): List<String> {
        val alone = course.size <= 1
        if (demo || variant != RaceVariant.TURN) {
            if (!demo && variant != RaceVariant.TURN && alone && resetAllowed() && !observer) return listOf(Cmd.reset)
            if (!started && s.crossedAt != null) {
                stray = s.crossedAt to course.filter { it.crossedAt != null && it.bib != s.bib }.map { it.bib }.toSet()
            } else if (!started && s.crossedAt == null && course.lastOrNull { it.crossedAt == null && !it.passedOver }?.bib == s.bib) {
                gateArmedForNobody = true
            }
            return emptyList()
        }
        if (s.crossedAt != null) {
            if (observer) {
                ghosts.removeAll { it.bib == s.bib }
                ghosts += Ghost(s.bib, s.crossedAt, byLeader = true)
                return emptyList()
            }
            if (sensorHead() == s.bib) {
                if (canSendToSensor()) {
                    skipSensorDnfUntil.addLast(clock() + 6_000)
                    return listOf(Cmd.dnf)
                }
                ghosts.removeAll { it.bib == s.bib }
                ghosts += Ghost(s.bib, s.crossedAt)
                return emptyList()
            }
            ghosts.removeAll { it.bib == s.bib }
            ghosts += Ghost(s.bib, s.crossedAt)
            return emptyList()
        }
        if (course.lastOrNull { it.crossedAt == null && !it.passedOver }?.bib == s.bib) disownedArm = s.bib
        return emptyList()
    }

    private fun ghostsToDrop(): List<String> {
        if (variant != RaceVariant.TURN || demo || !canSendToSensor()) return emptyList()
        val cmds = ArrayList<String>()
        while (true) {
            val head = sensorHead() ?: break
            val g = ghosts.indexOfFirst { it.bib == head }
            if (g < 0) break
            val ghost = ghosts[g]
            if (ghost.byLeader) break
            ghosts.removeAt(g)
            if (ghost.byPult) pultDnfUntil.addLast(clock() + 60_000)
            else {
                skipSensorDnfUntil.addLast(clock() + 6_000)
                cmds += Cmd.dnf
            }
        }
        return cmds
    }

    private fun takeGhostFinish(runTime: Double, now: Long) {
        if (runTime <= 0) return
        val expected = now - (runTime * 1000).toLong()
        val g = ghosts.indexOfFirst { abs(it.crossedAt - expected) <= MATCH_MS }
        if (g < 0) return
        val ghostAt = ghosts[g].crossedAt
        val closerOnCourse = course.any { s ->
            s.allMarks().any { abs(it - expected) < abs(ghostAt - expected) }
        }
        if (!closerOnCourse) ghosts.removeAt(g)
    }

    private fun takeDisowned(number: Int, at: Long): Boolean {
        if (disownedArm != number || course.any { it.bib == number }) return false
        disownedArm = null
        ghosts.removeAll { it.bib == number }
        ghosts += Ghost(number, at)
        return true
    }

    private fun consumeSkipDnf(): Boolean {
        val now = clock()
        while (skipSensorDnfUntil.isNotEmpty() && skipSensorDnfUntil.first() < now) skipSensorDnfUntil.removeFirst()
        if (skipSensorDnfUntil.isNotEmpty()) {
            skipSensorDnfUntil.removeFirst()
            return true
        }
        while (pultDnfUntil.isNotEmpty() && pultDnfUntil.first() < now) pultDnfUntil.removeFirst()
        if (pultDnfUntil.isNotEmpty()) {
            pultDnfUntil.removeFirst()
            return true
        }
        return false
    }

    private fun consumeHeadGhost(): Boolean {
        val head = sensorHead() ?: return false
        val g = ghosts.indexOfFirst { it.bib == head }
        if (g < 0) return false
        ghosts.removeAt(g)
        return true
    }

    private fun finishRemove(bib: Int, at: Long) {
        val s = course.firstOrNull { it.bib == bib }
        if (s != null) {
            recentlyFinished.removeAll { it.first.bib == bib || at - it.second > 1_800_000 }
            recentlyFinished.addLast(s to at)
            while (recentlyFinished.size > 40) recentlyFinished.removeFirst()
        }
        leaveCourse(bib)
    }

    /** DNF и «Не стартовал» в список соперников финиша не попадают. */
    private fun dropFromCourse(bib: Int, at: Long) {
        if (course.any { it.bib == bib }) {
            recentlyRemoved.removeAll { it.first == bib || at - it.second > 1_800_000 }
            recentlyRemoved.addLast(bib to at)
        }
        leaveCourse(bib)
    }

    private fun leaveCourse(bib: Int) {
        course.removeAll { it.bib == bib }
        stray?.let { (whenAt, riders) ->
            val left = riders - bib
            stray = if (left.isEmpty()) null else whenAt to left
        }
    }

    private fun removeFromCourse(bib: Int, at: Long) = finishRemove(bib, at)

    /**
     * Правка номера в последовательном старте: новый номер снимается, если стартовал раньше этого финиша,
     * прежний возвращается на трассу. Как `RaceSession.bibEdited`.
     */
    internal fun bibEdited(old: Int?, new: Int?, finishAt: Long, runTime: Double?) {
        if (old == new || variant == RaceVariant.PARALLEL || variant == RaceVariant.SHORT_TRACK) return
        var left: Pair<Int, Long>? = null
        if (new != null) {
            val s = course.firstOrNull { it.bib == new }
            if (s != null && (s.crossedAt ?: s.armedAt) < finishAt) {
                if (variant == RaceVariant.TURN && runTime != null && runTime > 0 && s.crossedAt != null) {
                    val expected = finishAt - (runTime * 1000).toLong()
                    if (abs(expected - s.crossedAt) > MATCH_MS) left = new to s.crossedAt
                }
                finishRemove(new, clock())
            }
        }
        if (left != null) {
            ghosts.removeAll { it.bib == left.first }
            ghosts += Ghost(left.first, left.second)
        }
        if (old == null || course.any { it.bib == old }) return
        val k = recentlyFinished.indexOfLast { it.first.bib == old && abs(it.second - finishAt) <= 120_000 }
        if (k < 0) return
        val starter = recentlyFinished[k].first
        val start = starter.crossedAt ?: starter.armedAt
        if (start >= finishAt) return
        if (results.any { it.bib == old && it.at >= start }) return
        recentlyFinished.removeAt(k)
        val index = course.indexOfFirst { (it.crossedAt ?: it.armedAt) > start }.let { if (it < 0) course.size else it }
        course.add(index, starter)
    }

    private fun takeSplits(total: Double): List<Double>? {
        if (pendingSplits.isEmpty()) return null
        val kept = pendingSplits.filter { abs(it - total) > 0.005 }
        pendingSplits.clear()
        return kept.ifEmpty { null }
    }

    private fun lap(bib: Int, at: Long) {
        val i = course.indexOfFirst { it.bib == bib }
        if (i < 0) return
        val s = course[i]
        if (s.crossedAt != null && s.crossedAt > at) {
            val marks = (s.marks + at).filter { at - it < 900_000 }.takeLast(12)
            course[i] = s.copy(marks = marks)
            return
        }
        val marks = (s.marks + listOfNotNull(s.crossedAt)).filter { at - it < 900_000 }.takeLast(12)
        course.removeAt(i)
        course.add(s.copy(crossedAt = at, marks = marks))
    }

    /** Для теста: круг из журнала, пришедший раньше уже записанного. */
    internal fun lapForTest(bib: Int, at: Long) = lap(bib, at)

    private fun checkNum(line: String, now: Long) {
        val n = SensorReply.numBib(line) ?: return
        val finish = SensorReply.parse(line) as? SensorReply.Finish ?: return
        val i = results.indexOfFirst { abs(it.at - now) < 900_000 && it.seconds != null && abs(it.seconds - finish.seconds) < 0.02 }
        if (i < 0) return
        val item = results[i]
        if (item.bib != n && !item.note.contains("по строке датчика")) {
            replace(item.copy(note = listOf(item.note, "Проверить номер: по строке датчика — № ${Cmd.pad(n, 3)}").filter { it.isNotEmpty() }.joinToString("; ")))
        }
    }

    fun gateWaiting(): Boolean = gateArmedForNobody

    fun strayBibs(): List<Int> = stray?.second?.sorted() ?: emptyList()

    fun commandsInFlight(now: Long): Boolean = now < startSendingUntil

    /** DNS в протоколе соревнования: попытка есть, времени нет. */
    fun markDidNotStart(bib: Int) {
        if (bib <= 0 || bib >= Cmd.TRIAL_BIB) return
        addResult(clock(), bib, null, "DNS", "DNS", true, "не стартовал", null)
    }

    /** Пример тренировки, пока своих финишей нет. Помечается как демо и не смешивается с живым протоколом. */
    fun addSampleTraining(now: Long) {
        if (results.any { !it.demo && it.bib != Cmd.TRIAL_BIB }) return
        val saved = demo
        demo = true
        val rows = listOf(12 to 42.18, 7 to 44.80, 21 to 39.91, 12 to 41.40, 7 to 43.22, 21 to 40.55)
        rows.forEachIndexed { index, (bib, seconds) ->
            addResult(
                now - (rows.size - index) * 90_000L,
                bib,
                seconds,
                TimeFormat.format(seconds),
                "sample",
                false,
                "",
                null,
            )
        }
        demo = saved
    }

    private fun takeStray(bib: Int?): Boolean {
        val b = bib ?: return false
        val s = stray ?: return false
        if (b !in s.second) return false
        val left = s.second - b
        stray = if (left.isEmpty()) null else s.first to left
        return true
    }

    private fun takeStartLine(line: String): Boolean {
        val key = line.trim()
        val now = clock()
        while (seenStarts.isNotEmpty() && now - seenStarts.first().second > 900_000) seenStarts.removeFirst()
        if (seenStarts.any { it.first == key }) return false
        seenStarts.addLast(key to now)
        return true
    }

    private fun addResult(
        at: Long,
        bib: Int?,
        seconds: Double?,
        display: String,
        raw: String,
        manual: Boolean,
        note: String,
        bridgeSeq: Int?,
        mode: String = variant.title,
        lane: Int? = null,
        laneName: String? = null,
        backup: Double? = null,
        splits: List<Double>? = null,
    ): Long {
        val id = nextId++
        val comp = competition
        val entry = ProtocolEntry(
            id, at, bib, seconds, display, raw, manual, note, mode, bridgeSeq, demo,
            run = comp?.run, lane = lane, laneName = laneName, competitionId = comp?.id,
            uuid = java.util.UUID.randomUUID().toString(),
            backup = backup,
            splits = splits,
            athleteName = bib?.let { nameOf(it) }?.takeIf { it.isNotBlank() },
        )
        val index = results.indexOfFirst { it.at < at }.let { if (it < 0) results.size else it }
        results.add(index, entry)
        if (bridgeSeq == null && !demo && raw == liveLine) {
            awaitingLog.addLast(id to clock())
            while (awaitingLog.size > 50) awaitingLog.removeFirst()
        }
        return id
    }

    private fun findResult(id: String?): ProtocolEntry? {
        if (id.isNullOrBlank()) return null
        id.toLongOrNull()?.let { number -> results.firstOrNull { it.id == number } }?.let { return it }
        // iPhone присылает UUID заглавными буквами.
        return results.firstOrNull { ResultIds.of(it).equals(id, ignoreCase = true) }
    }

    private fun replace(entry: ProtocolEntry) {
        val i = results.indexOfFirst { it.id == entry.id }
        if (i >= 0) results[i] = entry
    }

    /** Демо в журнал моста не попадает, поэтому его удаление надгробия не оставляет. */
    private fun rememberDeleted(removed: Collection<ProtocolEntry>) {
        val add = removed.filter { !it.demo }.map { row ->
            DeletedLine(row.bridgeSeq, row.raw.trim(), row.seconds, row.at)
        }
        if (add.isEmpty()) return
        tombs.addAll(add)
        while (tombs.size > TOMB_LIMIT) tombs.removeAt(0)
    }

    /**
     * Строка журнала — уже удалённый результат. Совпадение по номеру записи и тексту,
     * либо без номера — по тексту или секундам и моменту финиша ±2 мин.
     */
    fun wasDeleted(seq: Int, text: String, at: Long?): Boolean {
        val t = text.trim()
        val sec = TimeFormat.seconds(t)
        if (tombs.any { d ->
                d.seq == seq && d.text == t && (at == null || kotlin.math.abs(d.at - at) < 12 * 3_600_000)
            }
        ) return true
        if (at == null) return false
        val i = tombs.indexOfFirst { d ->
            d.seq == null && kotlin.math.abs(d.at - at) < 120_000 &&
                (d.text == t || (sec != null && d.raw != null && kotlin.math.abs(sec - d.raw) < 0.02))
        }
        if (i < 0) return false
        tombs[i] = tombs[i].copy(seq = seq, text = t)
        return true
    }

    private fun rememberUndo(text: String, kind: Undo.Kind, bib: Int, resultId: Long?) {
        undo = Undo(text, clock() + 5_000, kind, bib, course.toList(), ghosts.toList(), resultId, gateArmedForNobody, disownedArm)
        undoText = text
    }

    private fun addLog(text: String) {
        log.addLast(text)
        logTimes.addLast(clock())
        while (log.size > 200) log.removeFirst()
        while (logTimes.size > log.size) logTimes.removeFirst()
    }

    companion object {
        const val COURSE_MAX_AGE_S = 3.0 * 3600
        const val MATCH_MS = 2_500L
        const val AMBIGUITY_MS = 1_500L
        const val CLEAN_MS = 900L
        const val GUESS = "Проверить номер: старт по времени не найден — взят первый на трассе"
        const val AMBIGUOUS = "Проверить номер: по времени подходят два старта — выбран ближний"
        const val CURRENT_NOTE = "Проверить номер: на трассе никого — номер из поля «текущий»"
        const val LATE_JOURNAL = "Проверить номер: финиш пришёл из журнала моста с опозданием, старт по времени не найден — впишите номер"
        const val RECENT_MS = 20_000L
        private const val LOG_TIMEOUT_MS = 10_000L
        const val LOG_INFO_WAIT_MS = 2_000L
        const val CHECK_MARK = "Проверить"
        const val STRAY = "Проверить номер: калитка сработала без спортсмена (отменённый старт) — проверьте время"
        const val JOURNAL = "Журнал моста"
        const val COPY = "Копия · протокол на старте"
        const val TOMB_LIMIT = 5000

        fun bootOf(text: String): Int? {
            val words = text.split(' ')
            if (words.firstOrNull() != "diag") return null
            val i = words.indexOf("boot")
            if (i < 0 || i + 1 >= words.size) return null
            return words[i + 1].toIntOrNull()
        }
    }
}
