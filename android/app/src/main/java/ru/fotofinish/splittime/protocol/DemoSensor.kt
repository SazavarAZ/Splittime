package ru.fotofinish.splittime.protocol

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ответы демо-датчика, как `BLEManager.demoRespond` на iPhone.
 * `#T` — это старт: через секунду строка `Start n:`, не «Ok».
 * `#t` с временем суток — постановка часов, старт не открывает.
 */
object DemoSensor {
    const val ID_REPLY = "i=1-2"

    enum class Kind { SYNC, RESET, DNF, BATTERY, VERSION, QUERY, ID, OK, BRIDGE }

    fun kind(cmd: String): Kind = when (cmd.trim()) {
        Cmd.sync -> Kind.SYNC
        Cmd.reset -> Kind.RESET
        Cmd.dnf -> Kind.DNF
        Cmd.battery -> Kind.BATTERY
        Cmd.version -> Kind.VERSION
        Cmd.query -> Kind.QUERY
        "?i" -> Kind.ID
        else -> if (cmd.trim().startsWith("@")) Kind.BRIDGE else Kind.OK
    }

    /** «Start 1: yy/MM/dd  HH-mm-ss» — два пробела, как формат iPhone. */
    fun startLine(number: Int, atMs: Long): String {
        val stamp = SimpleDateFormat("yy/MM/dd  HH-mm-ss", Locale.US).format(Date(atMs))
        return "Start $number: $stamp"
    }
}
