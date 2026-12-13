package ru.fotofinish.splittime.protocol

/**
 * Запись `#b` в оба датчика, как iOS `applyScoreboard`: сначала стартовый, затем `@connect`
 * на финишный, та же команда ему, затем мост возвращается к стартовому.
 * Паузы между `#b` и `?z` делает экран (0,9 с, как `writeBoard`).
 */
class ScoreboardJob(
    val place: ScoreboardPlace,
    val startMac: String,
    val finishMac: String,
) {
    enum class Phase {
        START_BOARD, TO_FINISH, FINISH_ID, FINISH_BOARD, TO_START, DONE, FAILED
    }

    var phase = Phase.START_BOARD
        private set
    var failure: String? = null
        private set
    var success: String? = null
        private set
    private var tries = 0
    private var finishDone = false
    private var finishNote = "финишный датчик не ответил"

    fun start(): List<String> = listOf(place.command)

    fun onConfig(board: Int?, number: Int?): List<String> {
        if (phase == Phase.DONE || phase == Phase.FAILED) return emptyList()
        return when (phase) {
            Phase.START_BOARD -> if (board == place.code) {
                tries = 0
                phase = Phase.TO_FINISH
                listOf("@connect $finishMac")
            } else retry(startSensor = true)
            Phase.FINISH_ID -> if (number == 1) {
                finishNote = "по адресу $finishMac отвечает стартовый датчик — выберите финишный заново"
                phase = Phase.TO_START
                listOf("@connect $startMac")
            } else {
                tries = 0
                phase = Phase.FINISH_BOARD
                listOf(place.command)
            }
            Phase.FINISH_BOARD -> if (board == place.code) {
                finishDone = true
                phase = Phase.TO_START
                listOf("@connect $startMac")
            } else retry(startSensor = false)
            else -> emptyList()
        }
    }

    fun onLinked(mac: String?): List<String> {
        if (phase == Phase.TO_FINISH && mac.equals(finishMac, ignoreCase = true)) {
            phase = Phase.FINISH_ID
            return listOf(Cmd.query)
        }
        if (phase == Phase.TO_START && mac.equals(startMac, ignoreCase = true)) conclude(back = true)
        return emptyList()
    }

    /** Ожидание `@connect` истекло: финиш не ответил или мост не вернулся. */
    fun linkTimedOut(): List<String> {
        if (phase == Phase.TO_FINISH) {
            phase = Phase.TO_START
            return listOf("@connect $startMac")
        }
        if (phase == Phase.TO_START) conclude(back = false)
        return emptyList()
    }

    private fun retry(startSensor: Boolean): List<String> {
        tries += 1
        if (tries >= 2) {
            if (startSensor) {
                fail("Стартовый датчик не подтвердил ${place.command}. Повторите или проверьте связь с датчиком")
                return emptyList()
            }
            finishNote = "финишный датчик не подтвердил ${place.command}"
            phase = Phase.TO_START
            return listOf("@connect $startMac")
        }
        return listOf(place.command)
    }

    private fun conclude(back: Boolean) {
        when {
            finishDone && back -> done(
                "Оба датчика: «${place.title}». Выключите и включите датчики (табло — первым): на экране «b${place.code}»",
            )
            finishDone -> fail("Оба датчика настроены, но мост не вернулся к стартовому — «Переподключить датчик»")
            else -> fail(
                "Стартовый датчик настроен, $finishNote" +
                    if (back) "" else "; мост не вернулся к стартовому — «Переподключить датчик»",
            )
        }
    }

    private fun done(text: String) {
        phase = Phase.DONE
        success = text
    }

    private fun fail(text: String) {
        phase = Phase.FAILED
        failure = text
    }

    companion object {
        fun reject(
            demo: Boolean,
            linkReady: Boolean,
            observer: Boolean,
            courseEmpty: Boolean,
            pultBusy: Boolean,
            connectedToStart: Boolean,
            sensorNumber: Int?,
            finishMac: String?,
            startMac: String?,
        ): String? = when {
            demo -> "В демо-режиме датчиков нет — настройка сохранена"
            !linkReady -> "Нет связи с мостом — настройка сохранена, отправлю, когда подключитесь"
            observer -> "Датчики настраивает телефон оператора"
            !courseEmpty -> "Идёт забег — настройте табло, когда трасса пуста"
            pultBusy -> "Пульт ведёт старты — настройте табло, когда очередь пульта пуста и на трассе никого"
            !connectedToStart || sensorNumber != 1 -> "Подключите мост к стартовому датчику (№ 1) и повторите"
            finishMac.isNullOrBlank() || finishMac.equals(startMac, ignoreCase = true) ->
                "Финишный датчик ещё не известен: нажмите «Найти датчики», выберите финишный в списке ниже и снова «Настроить оба датчика». Датчики не изменены"
            else -> null
        }
    }
}
