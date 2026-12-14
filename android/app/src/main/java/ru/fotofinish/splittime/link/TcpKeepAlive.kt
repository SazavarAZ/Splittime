package ru.fotofinish.splittime.link

import android.system.Os
import android.system.OsConstants
import ru.fotofinish.splittime.protocol.LinkWatch
import java.io.FileDescriptor
import java.net.Socket

/**
 * Те же TCP keepalive, что `NWProtocolTCP.Options` на iPhone:
 * idle 10 с, интервал 3 с, 5 проверок. Дескриптор сокета не закрываем:
 * закрытие копии через ParcelFileDescriptor рвало соединение до `connect`.
 */
object TcpKeepAlive {
    private const val TCP_KEEPIDLE = 4
    private const val TCP_KEEPINTVL = 5
    private const val TCP_KEEPCNT = 6

    fun apply(socket: Socket) {
        socket.tcpNoDelay = true
        socket.keepAlive = true
        runCatching {
            val fd = fileDescriptor(socket) ?: return
            Os.setsockoptInt(fd, OsConstants.IPPROTO_TCP, TCP_KEEPIDLE, LinkWatch.TCP_KEEPALIVE_IDLE_SEC)
            Os.setsockoptInt(fd, OsConstants.IPPROTO_TCP, TCP_KEEPINTVL, LinkWatch.TCP_KEEPALIVE_INTERVAL_SEC)
            Os.setsockoptInt(fd, OsConstants.IPPROTO_TCP, TCP_KEEPCNT, LinkWatch.TCP_KEEPALIVE_COUNT)
        }
    }

    private fun fileDescriptor(socket: Socket): FileDescriptor? {
        val implField = Socket::class.java.getDeclaredField("impl")
        implField.isAccessible = true
        val impl = implField.get(socket) ?: return null
        var type: Class<*>? = impl.javaClass
        while (type != null) {
            val current = type
            val fd = runCatching { current.getDeclaredField("fd") }.getOrNull()
            if (fd != null) {
                fd.isAccessible = true
                return fd.get(impl) as? FileDescriptor
            }
            type = current.superclass
        }
        return null
    }
}
