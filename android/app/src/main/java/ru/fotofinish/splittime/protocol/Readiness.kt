package ru.fotofinish.splittime.protocol

/**
 * Звенья «Готовности», из-за которых на iPhone пропадает время.
 * Красные из [START_BLOCKING] закрывают «СТАРТ», пока судья не нажмёт «Стартовать всё равно».
 * Тексты — из `Readiness.swift` и строки пробного заезда про финишный датчик.
 */
enum class CheckState { OK, WARN, BAD, UNKNOWN }

data class ReadinessCheck(
    val id: String,
    val title: String,
    val detail: String,
    val state: CheckState,
    val action: String? = null,
)

enum class RadioLevel { GOOD, WEAK, NONE }

sealed class RadioCheck {
    data object Idle : RadioCheck()
    data object Running : RadioCheck()
    data class Done(val text: String, val level: RadioLevel) : RadioCheck()
    data object Stuck : RadioCheck()
}

data class ReadinessInput(
    val phase: String,
    val linkName: String,
    val authFailed: Boolean,
    val bridgeKnown: Boolean,
    val bridgeConnected: Boolean,
    val bridgeTarget: String?,
    val sensor: SensorConfig?,
    val variant: RaceVariant,
    val courseEmpty: Boolean,
    val canSend: Boolean,
    val watching: Boolean,
    val pultOwns: Boolean,
    val boardSetting: Int,
    val radio: RadioCheck,
    val startMac: String?,
    val finishMac: String?,
    val sensorVolts: Double?,
)

object Readiness {
    val START_BLOCKING = setOf("auth", "sensor-link", "sensor-roles", "scoreboard", "radio", "sensor-bat")
    const val SENSOR_LOW_VOLTS = 3.45

    fun startBlockers(checks: List<ReadinessCheck>): List<ReadinessCheck> =
        checks.filter { it.state == CheckState.BAD && it.id in START_BLOCKING }

    fun checks(input: ReadinessInput): List<ReadinessCheck> {
        val list = ArrayList<ReadinessCheck>()
        when (input.phase) {
            "demo" -> list += ReadinessCheck(
                "link", "Телефон — мост",
                "Демо-режим: датчик не нужен, результаты имитируются",
                CheckState.WARN, "Подключить",
            )
            "ready" -> list += ReadinessCheck(
                "link", "Телефон — мост",
                "Wi-Fi · ${input.linkName}",
                CheckState.OK,
            )
            "connecting" -> list += ReadinessCheck(
                "link", "Телефон — мост",
                "Подключение к ${input.linkName}…",
                CheckState.WARN,
            )
            else -> list += ReadinessCheck(
                "link", "Телефон — мост",
                "Нет связи",
                CheckState.BAD, "Подключить",
            )
        }
        if (input.phase == "demo" || input.phase != "ready") return list

        list += ReadinessCheck(
            "auth", "Пароль моста",
            if (input.authFailed) "Мост не принял пароль — команды не проходят" else "Принят или не нужен",
            if (input.authFailed) CheckState.BAD else CheckState.OK,
        )
        val connected = input.bridgeConnected
        val linkDetail = if (connected) {
            "Подключён: " + SensorAddresses.name(input.bridgeTarget, input.startMac, input.finishMac)
        } else if (!input.bridgeKnown) {
            "Состояние моста уточняется…"
        } else {
            "Мост не подключён к датчику"
        }
        val linkState = when {
            connected -> CheckState.OK
            !input.bridgeKnown -> CheckState.UNKNOWN
            else -> CheckState.BAD
        }
        list += ReadinessCheck(
            "sensor-link", "Мост — датчик", linkDetail, linkState,
            action = if (connected) null else "Переподключить",
        )

        val problem = SensorAddresses.roleProblem(input.sensor)
        if (connected && problem != null) {
            val otherKnown = input.otherSensorKnown()
            list += ReadinessCheck(
                "sensor-roles", "Роли датчиков", problem, CheckState.BAD,
                action = if (!input.courseEmpty) null else if (otherKnown) null else "Сделать стартовым",
            )
        }
        val startDetail = when {
            !connected -> "Мост не подключён к датчику"
            problem != null -> problem
            else -> SensorAddresses.name(input.bridgeTarget, input.startMac, input.finishMac)
        }
        list += ReadinessCheck(
            "start-sensor", "Стартовый датчик", startDetail,
            if (!connected || problem != null) CheckState.BAD else CheckState.OK,
        )
        if (input.finishMac != null) {
            list += ReadinessCheck(
                "finish-sensor", "Финишный датчик",
                "Финиш · " + SensorAddresses.short(input.finishMac),
                CheckState.OK,
            )
        } else {
            list += ReadinessCheck(
                "finish-sensor", "Финишный датчик",
                "Адрес ещё не известен — пробный заезд всё равно покажет, отвечает ли финиш",
                CheckState.UNKNOWN,
            )
        }

        input.sensor?.let { sensor ->
            list += sensorMode(sensor, input)
            list += scoreboard(sensor, input)
        } ?: list.add(
            ReadinessCheck("sensor", "Датчик", "Настройки ещё не прочитаны", CheckState.UNKNOWN, "Опросить"),
        )
        val volts = input.sensorVolts ?: input.sensor?.battery
        if (volts != null) {
            val state = when {
                volts >= 3.6 -> CheckState.OK
                volts > SENSOR_LOW_VOLTS -> CheckState.WARN
                else -> CheckState.BAD
            }
            list += ReadinessCheck("sensor-bat", "Заряд датчика", "%.2f В".format(volts), state)
        }

        val (radioDetail, radioState) = when (val radio = input.radio) {
            RadioCheck.Idle -> "Проверится само после подключения к стартовому датчику" to CheckState.UNKNOWN
            RadioCheck.Running -> "Проверяю… около 15 секунд" to CheckState.UNKNOWN
            is RadioCheck.Done -> radio.text to when (radio.level) {
                RadioLevel.GOOD -> CheckState.OK
                RadioLevel.WEAK -> CheckState.WARN
                RadioLevel.NONE -> CheckState.BAD
            }
            RadioCheck.Stuck -> "Тест радио не остановился — выключите и включите стартовый датчик" to CheckState.BAD
        }
        val canCheck = input.courseEmpty && input.radio !is RadioCheck.Running && !input.pultOwns && input.canSend
        list += ReadinessCheck(
            "radio", "Радио старт — финиш", radioDetail, radioState,
            action = if (canCheck) "Проверить" else null,
        )
        return list
    }

    private fun ReadinessInput.otherSensorKnown(): Boolean {
        val current = bridgeTarget?.uppercase()
        return listOfNotNull(startMac, finishMac).any { it.uppercase() != current }
    }

    private fun sensorMode(sensor: SensorConfig, input: ReadinessInput): ReadinessCheck {
        val want = input.variant.timerMode
        val modeOk = sensor.mode == null || sensor.mode == want
        val autoInSki = input.variant == RaceVariant.SKI && sensor.isAuto == true
        val leftAlone = input.variant != RaceVariant.SHORT_TRACK && sensor.total == 1
        val matches = modeOk && !autoInSki && !leftAlone
        val name = "«${input.variant.title}»"
        val blockedBy = when {
            input.pultOwns -> "пульт ведёт старты"
            input.watching -> "роль «Я смотрю»"
            !input.canSend -> "команды датчику даёт телефон оператора"
            else -> null
        }
        val detail = when {
            matches -> "Режим датчика подходит для $name"
            leftAlone && blockedBy == null ->
                "Датчик остался «старт и финиш» (№ 1 из 1) после шорт-трека — для $name нужен свой номер в системе" +
                    if (input.courseEmpty) "" else ". Вернуть можно, когда на трассе никого нет"
            blockedBy != null -> "Датчик настроен не для $name. Отсюда не переключить: $blockedBy"
            modeOk && input.courseEmpty -> "Подрежим «Авто»: датчик сам взводит старт. Для лыж нужен ручной"
            input.courseEmpty -> "Датчик в другом режиме — финиши $name могут не прийти или уйти не тому"
            else -> "Датчик настроен не для $name. Переключить можно, когда на трассе никого нет"
        }
        val canApply = !matches && input.courseEmpty && blockedBy == null
        return ReadinessCheck(
            "sensor", "Датчик: ${sensor.roleTitle}", detail,
            if (matches) CheckState.OK else CheckState.WARN,
            action = if (canApply) "Включить $name" else null,
        )
    }

    private fun scoreboard(sensor: SensorConfig, input: ReadinessInput): ReadinessCheck {
        val want = ScoreboardPlace.from(input.boardSetting)
        val board = sensor.board
        if (board == null) {
            return ReadinessCheck(
                "scoreboard", "Табло",
                "Датчик ещё не сообщил табло. В настройке — «${want.title}»",
                CheckState.UNKNOWN,
            )
        }
        if (board != want.code) {
            val lost = board != 0 && want == ScoreboardPlace.NONE
            val sensorTitle = sensor.boardTitle ?: "b$board"
            return ReadinessCheck(
                "scoreboard", "Табло",
                "На датчике «$sensorTitle», в настройке — «${want.title}». " +
                    if (lost) "Датчики ждут табло и теряют финиш" else "Табло не покажет результаты",
                if (lost) CheckState.BAD else CheckState.WARN,
                action = if (input.courseEmpty && input.canSend && !input.pultOwns) "Настроить" else null,
            )
        }
        if (want != ScoreboardPlace.NONE && board != null) {
            return ReadinessCheck(
                "scoreboard", "Табло",
                "${want.title}. Включайте табло раньше датчиков",
                CheckState.OK,
            )
        }
        return ReadinessCheck("scoreboard", "Табло", want.title, CheckState.OK)
    }

    /** Шкала iOS `BLEManager.radioVerdict`: до −65 отлично, до −95 хорошо, до −105 средне. */
    fun radioVerdict(rssi: List<Int>, lines: Int): Pair<String, RadioLevel> {
        val best = rssi.maxOrNull() ?: return if (lines > 0) {
            "Нет связи между датчиками — проверьте, что второй включён и в той же системе" to RadioLevel.NONE
        } else {
            "Проверка не прошла: датчик не ответил на тест. Нажмите «Проверить» ещё раз" to RadioLevel.NONE
        }
        return when {
            best >= -65 -> "Связь отличная ($best дБм)" to RadioLevel.GOOD
            best >= -95 -> "Связь хорошая ($best дБм)" to RadioLevel.GOOD
            best >= -105 -> "Связь средняя ($best дБм)" to RadioLevel.WEAK
            else -> "Связь на пределе ($best дБм) — результаты могут теряться. Проверьте антенны и расположение датчиков" to RadioLevel.WEAK
        }
    }

    fun isRadioTestLine(line: String): Boolean {
        val l = line.lowercase()
        return l.contains("rssi") || l.contains("no signal")
    }
}

enum class ScoreboardPlace(val code: Int, val title: String) {
    NONE(0, "Нет табло"),
    FINISH(1, "У финиша"),
    START(2, "У старта"),
    BOTH(3, "У старта и у финиша");

    companion object {
        fun from(code: Int): ScoreboardPlace = entries.firstOrNull { it.code == code } ?: NONE
    }
}

object SensorAddresses {
    fun isMac(raw: String): Boolean {
        val parts = raw.split(':')
        return parts.size == 6 && parts.all { it.length == 2 && it.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' } }
    }

    fun short(mac: String): String {
        val parts = mac.uppercase().split(':')
        return if (parts.size >= 2) parts.takeLast(2).joinToString(":") else mac.uppercase()
    }

    fun name(mac: String?, startMac: String?, finishMac: String?): String {
        val m = mac?.uppercase() ?: return "датчик"
        if (!isMac(m)) return mac ?: "датчик"
        if (startMac?.uppercase() == m) return "Старт · ${short(m)}"
        if (finishMac?.uppercase() == m) return "Финиш · ${short(m)}"
        return short(m)
    }

    /** Мост должен сидеть на датчике «1-N». Иначе старт не засечётся — текст iOS `roleProblem`. */
    fun roleProblem(config: SensorConfig?): String? {
        val n = config?.number ?: return null
        val total = config.total ?: 2
        if (n == 1) return null
        val kind = if (n == total) "финишный" else "промежуточный"
        return "Мост подключён к датчику «$n-$total» — это $kind. " +
            "Стартовым должен быть «1-$total», иначе старт не засечётся"
    }

    fun learn(target: String?, config: SensorConfig): Pair<String?, String?> {
        val mac = target?.uppercase() ?: return null to null
        val number = config.number
        val total = config.total
        if (!isMac(mac) || number == null || total == null || total < 2) return null to null
        return when (number) {
            1 -> mac to null
            total -> null to mac
            else -> null to null
        }
    }
}
