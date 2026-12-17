package ru.fotofinish.splittime.protocol

import java.util.Locale

/**
 * Пробный заезд: № 999, строки Start и Fin в протокол не попадают.
 * Как iOS `TrialRun` в Readiness.swift.
 */
class TrialRun {
    sealed class Phase {
        data object Idle : Phase()
        data object Armed : Phase()
        data class Running(val at: Long) : Phase()
        data class Done(val seconds: Double) : Phase()
        data class Failed(val text: String) : Phase()
    }

    var phase: Phase = Phase.Idle
        private set
    private var window: LongRange? = null
    private val texts = ArrayList<String>()

    /** Старт пришёл раньше, чем его просили дать. */
    var startedEarly = false
        private set

    /** Когда взвели; null — старт не проверяем (в демо он приходит сам через секунду). */
    private var armedAt: Long? = null

    val isActive: Boolean
        get() = phase is Phase.Armed || phase is Phase.Running

    /** Взвести: окно и проверка раннего старта — от заданного момента. */
    fun armAt(now: Long, demo: Boolean = false) {
        texts.clear()
        startedEarly = false
        armedAt = if (demo) null else now
        window = now..now + 600_000
        phase = Phase.Armed
    }

    fun commands(): List<String> = listOf(Cmd.athlete(BIB), Cmd.sync)

    fun cancelCommands(): List<String> = if (isActive) listOf(Cmd.reset) else emptyList()

    fun cancel() {
        phase = Phase.Idle
        closeWindow()
    }

    fun fail(text: String) {
        phase = Phase.Failed(text)
        closeWindow()
    }

    /** true — строка пробного заезда, в протокол её не пускать. */
    fun consume(line: String, now: Long): Boolean {
        if (!isActive) return false
        return when (val reply = SensorReply.parse(line)) {
            is SensorReply.Start -> {
                texts += line
                // Повторная строка «Start» решение не меняет: важен первый старт.
                val armed = armedAt
                if (phase is Phase.Armed && armed != null) startedEarly = now - armed < EARLY_START_MS
                phase = Phase.Running(now)
                true
            }
            is SensorReply.Finish -> {
                texts += line
                phase = Phase.Done(reply.seconds)
                closeWindow(now)
                true
            }
            is SensorReply.Split -> {
                texts += line
                true
            }
            else -> false
        }
    }

    fun covers(text: String, at: Long?): Boolean {
        val same = texts.any { it.trim() == text.trim() }
        val w = window
        if (!same || w == null || at == null) return false
        return at in w || at - w.last < 30_000
    }

    /**
     * Финиш пульта «F 0 …» во время пробного заезда — не результат.
     * Пока заезд идёт, любой номер 0 — он. После — по времени до сотой, не дольше 15 минут.
     */
    fun coversPult(bib: Int, result: String, at: Long): Boolean {
        if (bib != 0) return false
        val w = window ?: return false
        if (isActive) return true
        if (at - w.last >= 900_000) return false
        val seconds = TimeFormat.seconds(result) ?: return false
        val done = phase as? Phase.Done
        if (done != null && kotlin.math.abs(done.seconds - seconds) < 0.02) return true
        return texts.any { line ->
            val finish = SensorReply.parse(line) as? SensorReply.Finish
            finish != null && kotlin.math.abs(finish.seconds - seconds) < 0.02
        }
    }

    private fun closeWindow(now: Long = System.currentTimeMillis()) {
        val w = window ?: return
        window = w.first..maxOf(w.first, now + 5_000)
    }

    companion object {
        const val BIB = 999
        const val SUSPICIOUS_SECONDS = 1.0

        /**
         * Старт раньше этого срока после «Взвести старт» подозрителен: луч мог сработать сам.
         * Не секунда: #T уходит через 0,4 с, потом датчик сверяется с финишем и лишь тогда включает луч, а об этом не сообщает.
         */
        const val EARLY_START_MS = 5_000L
        const val EARLY_START_TEXT = "Старт пришёл раньше 5 секунд после взвода. Если луч никто не пересекал и калитку не открывали, старт сработал сам: выровняйте стартовый датчик и отражатель, уберите флажки и ветки из луча. Затем повторите пробный заезд"

        fun verdict(seconds: Double, startedEarly: Boolean = false): Pair<Boolean, String> {
            if (seconds < SUSPICIOUS_SECONDS) {
                val finish = "Слишком быстро: финишный луч сработал сам. Выровняйте финишный датчик и отражатель (Sync 3 с), уберите флажки и ветки из луча"
                return false to if (startedEarly) "$finish. $EARLY_START_TEXT" else finish
            }
            if (startedEarly) return false to EARLY_START_TEXT
            return true to "Цепочка работает: старт, радио и финиш. Можно начинать тренировку"
        }

        /**
         * Как `TrialRunView.blocked` на iPhone: в демо датчик не нужен.
         * Пульт в демо уже снят вызывающим (`ownsStarts` ложен), как «в демо пульта нет».
         */
        fun blocked(
            demo: Boolean,
            canSend: Boolean,
            observer: Boolean,
            courseEmpty: Boolean,
            pultBusy: Boolean,
            radioBusy: Boolean,
            clockBusy: Boolean,
        ): String? = when {
            !demo && !canSend -> "Нет связи с датчиком"
            observer -> "Пробный заезд даёт телефон оператора"
            !courseEmpty -> "На трассе спортсмены — дождитесь финиша"
            pultBusy -> "Пульт ведёт старты"
            radioBusy || clockBusy -> "Идёт проверка радио или установка часов"
            else -> null
        }

        /**
         * Шаг экрана «Пробный заезд», как `stepView` на iPhone.
         * Пока старт засчитан, [Step.clock] — секунды с десятой. Кнопка взвода скрыта.
         */
        fun step(phase: Phase, now: Long, blocked: String?, demo: Boolean, startedEarly: Boolean = false): Step {
            val waiting = phase is Phase.Idle || phase is Phase.Failed || phase is Phase.Done
            val block = if (waiting) blocked.orEmpty() else ""
            return when (phase) {
                Phase.Idle -> Step(
                    message = "",
                    block = block,
                    clock = null,
                    armTitle = "Взвести старт",
                    canArm = block.isEmpty(),
                    canCancel = false,
                    demoFinish = false,
                )
                is Phase.Failed -> Step(
                    message = phase.text,
                    block = block,
                    clock = null,
                    armTitle = "Взвести старт",
                    canArm = block.isEmpty(),
                    canCancel = false,
                    demoFinish = false,
                )
                Phase.Armed -> Step(
                    message = "Подождите 5 секунд у датчика, луч не пересекайте. Затем откройте калитку или пересеките стартовый луч",
                    block = "",
                    clock = null,
                    armTitle = "",
                    canArm = false,
                    canCancel = true,
                    demoFinish = false,
                )
                is Phase.Running -> Step(
                    message = "Старт засчитан. Пересеките финишный луч",
                    warning = if (startedEarly) EARLY_START_TEXT else "",
                    block = "",
                    clock = String.format(Locale.US, "%.1f", ((now - phase.at).coerceAtLeast(0)) / 1000.0),
                    armTitle = "",
                    canArm = false,
                    canCancel = true,
                    demoFinish = demo,
                )
                is Phase.Done -> {
                    val verdict = verdict(phase.seconds, startedEarly)
                    Step(
                        message = String.format(Locale.US, "%.2f с. %s", phase.seconds, verdict.second),
                        block = block,
                        clock = String.format(Locale.US, "%.2f", phase.seconds),
                        armTitle = "Ещё раз",
                        canArm = block.isEmpty(),
                        canCancel = false,
                        demoFinish = false,
                        ok = verdict.first,
                    )
                }
            }
        }
    }

    data class Step(
        val message: String,
        val block: String,
        val clock: String?,
        val armTitle: String,
        val canArm: Boolean,
        val canCancel: Boolean,
        val demoFinish: Boolean,
        /** Предупреждение, пока заезд ещё идёт. */
        val warning: String = "",
        /** Вывод по заезду; null — заезд не закончен. */
        val ok: Boolean? = null,
    )
}
