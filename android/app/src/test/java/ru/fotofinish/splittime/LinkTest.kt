package ru.fotofinish.splittime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.fotofinish.splittime.link.BridgeLink
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class LinkTest {
    @Test
    fun tcpRoundTripUsesCrlfBytes() {
        val server = ServerSocket(0)
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val ready = CountDownLatch(1)
        val incoming = AtomicReference<ByteArray>()
        val got = CountDownLatch(1)
        val link = BridgeLink(scope)
        link.listener = { event ->
            when (event) {
                BridgeLink.Event.Ready -> ready.countDown()
                is BridgeLink.Event.Bytes -> {
                    incoming.set(event.data)
                    got.countDown()
                }
                else -> Unit
            }
        }
        link.connect("127.0.0.1", server.localPort)
        val client = server.accept()
        assertTrue(ready.await(3, TimeUnit.SECONDS))
        link.send("@ping\r\n".toByteArray())
        client.soTimeout = 3000
        val buf = ByteArray(32)
        val n = client.getInputStream().read(buf)
        assertEquals("@ping\r\n", String(buf, 0, n))
        client.getOutputStream().write("@pong\r\n".toByteArray())
        client.getOutputStream().flush()
        assertTrue(got.await(3, TimeUnit.SECONDS))
        assertEquals("@pong\r\n", String(incoming.get()))
        link.disconnect()
        scope.cancel()
        client.close()
        server.close()
    }

    @Test
    fun missingWifiCallbackStillOpensTheSocket() {
        val server = ServerSocket(0)
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val ready = CountDownLatch(1)
        val link = BridgeLink(scope, bindWifi = true) { null }
        link.listener = { event ->
            if (event is BridgeLink.Event.Ready) ready.countDown()
        }
        link.connect("127.0.0.1", server.localPort)
        val client = server.accept()
        assertTrue(ready.await(3, TimeUnit.SECONDS))
        link.disconnect()
        scope.cancel()
        client.close()
        server.close()
    }
}
