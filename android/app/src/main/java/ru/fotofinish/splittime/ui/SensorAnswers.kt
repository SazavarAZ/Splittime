package ru.fotofinish.splittime.ui

import ru.fotofinish.splittime.protocol.Cmd
import ru.fotofinish.splittime.protocol.SensorReply
import java.util.Locale

/** Ответы датчика понятными словами, как BLEManager.explain на iPhone. */
object SensorAnswers {
    /** Текст и признак ошибки; null — строка не ответ на команду (старт, финиш, отсечка). */
    fun of(line: String, command: String): Pair<String, Boolean>? {
        val reply = SensorReply.parse(line)
        if (reply is SensorReply.Finish || reply is SensorReply.Start || reply is SensorReply.Split) return null
        if (command == Cmd.sync && reply != SensorReply.InvalidAction) return null
        val error = reply == SensorReply.InvalidAction || reply == SensorReply.Err1 || reply == SensorReply.Err2
        return explain(line, reply, command) to error
    }

    private fun explain(line: String, reply: SensorReply, command: String): String = when (reply) {
        is SensorReply.Battery -> {
            val state = if (reply.volts >= 3.6) "заряжен" else if (reply.volts > 3.3) "больше 50%" else "пора зарядить"
            "Аккумулятор %.2f В — %s".format(Locale.ROOT, reply.volts, state)
        }
        is SensorReply.Version -> "Версия прошивки датчика: ${reply.text}"
        is SensorReply.Config -> {
            val c = reply.config
            "Датчик: ${c.roleTitle}${c.idText?.let { " ($it)" }.orEmpty()}, система ${c.group ?: "?"}, табло: ${c.boardTitle ?: "?"}"
        }
        is SensorReply.Id -> "Номер датчика в системе: ${reply.number} из ${reply.total}"
        is SensorReply.Radio -> {
            val quality = if (reply.rssi >= -65) "отличный" else if (reply.rssi >= -95) "хороший" else if (reply.rssi >= -109) "слабый" else "нет связи"
            "Радиосвязь%s: %d дБм, SNR %.1f — %s".format(Locale.ROOT, reply.device?.let { " с датчиком $it" }.orEmpty(), reply.rssi, reply.snr, quality)
        }
        SensorReply.Ok -> "Датчик принял команду $command"
        SensorReply.InvalidAction ->
            if (command.startsWith("#f") || command.startsWith("#d") || command.startsWith("#t") || command == Cmd.sync) {
                "Датчик отказался (Invalid action) выполнить $command. Её принимает только стартовый датчик (СТАРТ, № 1) и только в покое: если идёт забег или тест радиоканала, нажмите «Сброс» (#c) и повторите."
            } else {
                "Датчик отказался выполнить $command (Invalid action)"
            }
        SensorReply.Err1 -> "Err1 — в команде $command недопустимый символ"
        SensorReply.Err2 -> "Err2 — в команде $command неверное количество символов"
        else -> line
    }
}
