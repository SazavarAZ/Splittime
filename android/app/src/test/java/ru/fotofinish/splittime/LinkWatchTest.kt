package ru.fotofinish.splittime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.protocol.LinkWatch

class LinkWatchTest {
    @Test
    fun keepaliveMatchesIphone() {
        assertEquals(10, LinkWatch.TCP_KEEPALIVE_IDLE_SEC)
        assertEquals(3, LinkWatch.TCP_KEEPALIVE_INTERVAL_SEC)
        assertEquals(5, LinkWatch.TCP_KEEPALIVE_COUNT)
        assertEquals(6_000, LinkWatch.CONNECT_TIMEOUT_MS)
        assertEquals(5_000L, LinkWatch.PING_PERIOD_MS)
        assertEquals(30_000L, LinkWatch.SILENCE_MS)
    }

    @Test
    fun probeWaitsLongerWhileTheBridgeSearches() {
        assertEquals(2_500L, LinkWatch.probeWaitMs(sensorConnected = true))
        assertEquals(6_000L, LinkWatch.probeWaitMs(sensorConnected = false))
    }

    @Test
    fun freshConnectIsNotRestarted() {
        assertFalse(LinkWatch.restartIfDown(ready = false, connectAgeMs = 2_000))
        assertTrue(LinkWatch.restartIfDown(ready = false, connectAgeMs = 3_001))
        assertFalse(LinkWatch.restartIfDown(ready = true, connectAgeMs = 10_000))
    }

    @Test
    fun probeNeedsBytesAfterTheQuestion() {
        assertTrue(LinkWatch.probeUnanswered(lastRxMs = 1_000, askedMs = 2_000))
        assertFalse(LinkWatch.probeUnanswered(lastRxMs = 2_500, askedMs = 2_000))
    }
}
