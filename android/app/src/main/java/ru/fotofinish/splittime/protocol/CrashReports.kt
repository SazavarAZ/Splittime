package ru.fotofinish.splittime.protocol

import java.io.File
import java.util.UUID

/**
 * Отчёты о сбоях, как `CrashReporting` на iPhone.
 * Тот же проект Sentry `splittime-ios`: отчёт с Android попадёт туда же.
 * В теле только постоянный русский заголовок и технический код. Фамилий, номеров,
 * результатов и адресов запросов нет. Сеть отсюда не вызывается.
 */
object CrashReports {
    const val ENABLED_KEY = "s.crashReports"
    const val DSN = "https://e877852e7ad98f4b8777ec681be5a95c@o4512556051660800.ingest.us.sentry.io/4512556055134208"
    const val MIN_INTERVAL_MS = 120_000L
    const val MAX_PER_LAUNCH = 15
    const val FOOTER = "Если приложение упадёт, разработчик увидит, где именно: место в коде, модель телефона, версии системы и приложения. Так же уходят «тихие» неполадки: потеря связи с мостом или датчиком, отказ датчика принять время или старт, неудачная выгрузка на Яндекс Диск, остановка живых результатов. Фамилии, номера и результаты не передаются. Без интернета отчёт сохраняется и уходит при следующем запуске с сетью, тренировке это не мешает."
    const val TEST_MESSAGE = "Тестовый отчёт SplitTime"

    enum class Problem(val title: String) {
        BRIDGE_LOST("Связь с мостом по Wi-Fi потеряна"),
        SENSOR_LOST("Связь с датчиком по Bluetooth потеряна"),
        CLOCK_REFUSED("Датчик не принял время"),
        CLOCK_SYNC_REFUSED("Датчик отказал в сверке времени"),
        START_REFUSED("Датчик не принял старт"),
        DISK_UPLOAD("Не удалась выгрузка на Яндекс Диск"),
        LIVE_YANDEX("Перестали обновляться живые результаты (Яндекс Облако)"),
        LIVE_TELEGRAM("Перестали обновляться живые результаты (Telegram)"),
    }

    class Gate {
        private val last = HashMap<Problem, Long>()
        var sent: Int = 0
            private set

        fun allow(problem: Problem, now: Long): Boolean {
            val prev = last[problem]
            if (prev != null && now - prev < MIN_INTERVAL_MS) return false
            if (sent >= MAX_PER_LAUNCH) return false
            last[problem] = now
            sent += 1
            return true
        }
    }

    data class Event(val id: String, val url: String, val auth: String, val body: String)

    fun storeUrl(): String =
        "https://o4512556051660800.ingest.us.sentry.io/api/4512556055134208/store/"

    fun authHeader(): String =
        "Sentry sentry_version=7, sentry_client=splittime-android/0.2.3, sentry_key=e877852e7ad98f4b8777ec681be5a95c"

    fun quiet(problem: Problem, code: String?, id: String = newId()): Event =
        event(problem.title, code, id)

    fun test(id: String = newId()): Event = event(TEST_MESSAGE, null, id)

    fun event(message: String, code: String?, id: String): Event {
        val tags = buildString {
            append("{\"kind\":\"quiet\"")
            if (code != null) append(",\"code\":\"").append(escape(code)).append('"')
            append('}')
        }
        val body = "{" +
            "\"event_id\":\"${escape(id)}\"," +
            "\"message\":\"${escape(message)}\"," +
            "\"level\":\"warning\"," +
            "\"platform\":\"java\"," +
            "\"tags\":$tags" +
            "}"
        return Event(id, storeUrl(), authHeader(), body)
    }

    fun write(dir: File, event: Event) {
        dir.mkdirs()
        File(dir, "${event.id}.json").writeText(event.body)
    }

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "")

    private fun escape(value: String): String = buildString {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                else -> append(ch)
            }
        }
    }
}
