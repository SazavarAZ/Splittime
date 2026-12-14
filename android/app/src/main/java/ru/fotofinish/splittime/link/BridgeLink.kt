package ru.fotofinish.splittime.link

import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.fotofinish.splittime.protocol.LinkWatch
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

/**
 * TCP к мосту, как iOS `WiFiLink`: без TLS, TCP_NODELAY, keepalive 10/3/5, таймаут соединения 6 с.
 * Если сеть Wi-Fi уже известна, сокет садится на неё. Если callback ещё не пришёл, соединение
 * всё равно открывается — iOS тоже запускает `NWConnection` сразу, а не ждёт отдельного разрешения.
 * Слушатель вызывается не с главного потока.
 */
class BridgeLink(
    private val scope: CoroutineScope,
    private val bindWifi: Boolean = false,
    private val wifiNetwork: () -> Network? = { null },
) {
    sealed class Event {
        data object Ready : Event()
        data class Bytes(val data: ByteArray) : Event()
        data class Failed(val reason: String) : Event()
        data object Closed : Event()
    }

    var listener: ((Event) -> Unit)? = null
    @Volatile var ready: Boolean = false
        private set

    private var job: Job? = null
    private var socket: Socket? = null
    private var generation = 0
    private val writeLock = Any()
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "bridge-tx").apply { isDaemon = true }
    }

    fun connect(host: String, port: Int) {
        val gen = ++generation
        job?.cancel()
        closeSocket()
        ready = false
        job = scope.launch(Dispatchers.IO) {
            var opened = false
            try {
                var s = Socket()
                TcpKeepAlive.apply(s)
                val net = if (bindWifi) wifiNetwork() else null
                if (net != null && !bind(net, s)) {
                    runCatching { s.close() }
                    s = Socket()
                    TcpKeepAlive.apply(s)
                }
                s.connect(InetSocketAddress(host, port), LinkWatch.CONNECT_TIMEOUT_MS)
                if (gen != generation) {
                    s.close()
                    return@launch
                }
                socket = s
                ready = true
                opened = true
                listener?.invoke(Event.Ready)
                val input = s.getInputStream()
                val buf = ByteArray(4096)
                while (isActive && gen == generation) {
                    val n = input.read(buf)
                    if (n < 0) break
                    listener?.invoke(Event.Bytes(buf.copyOf(n)))
                }
            } catch (e: Exception) {
                if (gen == generation && !opened) listener?.invoke(Event.Failed(e.message ?: "нет связи"))
            } finally {
                ready = false
                closeSocket()
                if (gen == generation && opened) listener?.invoke(Event.Closed)
            }
        }
    }

    fun send(bytes: ByteArray) {
        val s = socket ?: return
        val gen = generation
        writer.execute {
            if (gen != generation) return@execute
            try {
                synchronized(writeLock) {
                    val out = s.getOutputStream()
                    out.write(bytes)
                    out.flush()
                }
            } catch (e: Exception) {
                if (gen == generation) listener?.invoke(Event.Failed(e.message ?: "отправка"))
            }
        }
    }

    private fun bind(network: Network, socket: Socket): Boolean =
        runCatching { network.bindSocket(socket) }.isSuccess

    fun disconnect() {
        generation++
        job?.cancel()
        ready = false
        closeSocket()
    }

    private fun closeSocket() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }
}
