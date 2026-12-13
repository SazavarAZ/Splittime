package ru.fotofinish.splittime.protocol

/**
 * Тайминги связи с мостом, как `WiFiLink.parameters`, `startPing` и `refreshWiFiLink` на iPhone.
 * TCP keepalive: простой 10 с, затем проверка каждые 3 с, 5 раз. `@ping` раз в 5 с, тишина 30 с.
 * Возврат в приложение: если сокет жив, ждём ответ 2,5 с (6 с, пока мост ищет датчик).
 */
object LinkWatch {
    const val PING_PERIOD_MS = 5_000L
    const val SILENCE_MS = 30_000L
    const val PROBE_IF_SENSOR_MS = 2_500L
    const val PROBE_IF_SEARCHING_MS = 6_000L
    const val CONNECT_GRACE_MS = 3_000L
    const val TCP_KEEPALIVE_IDLE_SEC = 10
    const val TCP_KEEPALIVE_INTERVAL_SEC = 3
    const val TCP_KEEPALIVE_COUNT = 5
    const val CONNECT_TIMEOUT_MS = 6_000

    fun probeWaitMs(sensorConnected: Boolean): Long =
        if (sensorConnected) PROBE_IF_SENSOR_MS else PROBE_IF_SEARCHING_MS

    /** Попытка моложе 3 с не сбивается повторным входом в приложение. */
    fun restartIfDown(ready: Boolean, connectAgeMs: Long): Boolean =
        !ready && connectAgeMs > CONNECT_GRACE_MS

    fun probeUnanswered(lastRxMs: Long, askedMs: Long): Boolean = lastRxMs < askedMs
}
