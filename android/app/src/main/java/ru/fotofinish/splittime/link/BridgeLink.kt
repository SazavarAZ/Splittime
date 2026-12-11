package ru.fotofinish.splittime.link

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket

/**
 * TCP к мосту, как iOS `WiFiLink`: без TLS, TCP_NODELAY, таймаут соединения 6 с.
 * Слушатель вызывается не с главного потока.
 */
class BridgeLink(private val scope: CoroutineScope) {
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

    fun connect(host: String, port: Int) {
        val gen = ++generation
        job?.cancel()
        closeSocket()
        ready = false
        job = scope.launch(Dispatchers.IO) {
            var opened = false
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.keepAlive = true
                s.connect(InetSocketAddress(host, port), 6_000)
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
        scope.launch(Dispatchers.IO) {
            try {
                synchronized(writeLock) {
                    val out = s.getOutputStream()
                    out.write(bytes)
                    out.flush()
                }
            } catch (e: Exception) {
                listener?.invoke(Event.Failed(e.message ?: "отправка"))
            }
        }
    }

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
