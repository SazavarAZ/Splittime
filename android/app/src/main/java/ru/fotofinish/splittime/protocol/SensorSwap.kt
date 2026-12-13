package ru.fotofinish.splittime.protocol

/**
 * Поменять роли датчиков, как iOS `swapSensorRoles`: сначала подключённый становится финишным (`#iN-N`),
 * мост переключается `@connect` на второй адрес, тот становится стартовым (`#i1-N`).
 * Шаги без пауз: паузу в 1 с между `#i` и `?z` делает экран.
 */
class SensorSwapJob(
    val here: String,
    val other: String,
    val total: Int,
) {
    enum class Phase { WRITE_FINISH, CONFIRM_FINISH, CONNECT, WRITE_START, CONFIRM_START, DONE, FAILED }

    var phase = Phase.WRITE_FINISH
        private set
    var failure: String? = null
        private set
    private var tries = 0

    fun start(): List<String> = listOf(Cmd.sensorId(total, total))

    /** Ответ `?z`: номер датчика, к которому мост подключён сейчас. */
    fun onConfig(number: Int?, connectedTo: String?): List<String> {
        if (phase == Phase.FAILED || phase == Phase.DONE) return emptyList()
        return when (phase) {
            Phase.WRITE_FINISH, Phase.CONFIRM_FINISH -> {
                if (number == total) {
                    phase = Phase.CONNECT
                    tries = 0
                    listOf("@connect $other")
                } else retryFinish()
            }
            Phase.CONNECT -> {
                if (connectedTo?.equals(other, ignoreCase = true) == true) {
                    phase = Phase.WRITE_START
                    listOf(Cmd.query)
                } else emptyList()
            }
            Phase.WRITE_START, Phase.CONFIRM_START -> {
                if (number == 1) {
                    phase = Phase.DONE
                    emptyList()
                } else retryStart()
            }
            else -> emptyList()
        }
    }

    /** Мост сообщил, к какому датчику подключился. */
    fun onLinked(mac: String?): List<String> {
        if (phase != Phase.CONNECT) return emptyList()
        if (mac?.equals(other, ignoreCase = true) != true) return emptyList()
        phase = Phase.WRITE_START
        tries = 0
        return listOf(Cmd.sensorId(1, total))
    }

    fun finishCommand(): List<String> = if (phase == Phase.WRITE_START) listOf(Cmd.sensorId(1, total)) else emptyList()

    private fun retryFinish(): List<String> {
        tries += 1
        if (tries >= 2) return fail("Датчик ${SensorAddresses.short(here)} не подтвердил новый номер. Ничего не изменено")
        phase = Phase.CONFIRM_FINISH
        return listOf(Cmd.sensorId(total, total))
    }

    private fun retryStart(): List<String> {
        tries += 1
        if (tries >= 4) return fail("Второй датчик не подтвердил «1-$total». Повторите")
        phase = Phase.CONFIRM_START
        return listOf(Cmd.sensorId(1, total))
    }

    private fun fail(text: String): List<String> {
        phase = Phase.FAILED
        failure = text
        return emptyList()
    }

    companion object {
        fun reject(demo: Boolean, linkReady: Boolean, observer: Boolean, courseEmpty: Boolean, pultBusy: Boolean, connected: Boolean, here: String?, other: String?): String? = when {
            demo -> "В демо-режиме датчиков нет"
            !linkReady -> "Нет связи с мостом"
            observer -> "Роли датчиков меняет телефон оператора"
            !courseEmpty || pultBusy -> "Идёт забег — поменяйте, когда трасса пуста"
            !connected || here.isNullOrBlank() -> "Мост не подключён к датчику"
            other.isNullOrBlank() || other.equals(here, ignoreCase = true) ->
                "Адрес второго датчика не известен: «Найти датчики» и выберите финишный в списке «Табло системы»"
            else -> null
        }
    }
}
