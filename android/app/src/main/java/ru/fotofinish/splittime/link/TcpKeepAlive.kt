package ru.fotofinish.splittime.link

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import ru.fotofinish.splittime.protocol.LinkWatch
import java.net.Socket

/**
 * Те же TCP keepalive, что `NWProtocolTCP.Options` на iPhone:
 * idle 10 с, интервал 3 с, 5 проверок. Системные 2 часа сокет моста не держат.
 */
object TcpKeepAlive {
    private const val TCP_KEEPIDLE = 4
    private const val TCP_KEEPINTVL = 5
    private const val TCP_KEEPCNT = 6

    fun apply(socket: Socket) {
        socket.tcpNoDelay = true
        socket.keepAlive = true
        runCatching {
            val dup = ParcelFileDescriptor.fromSocket(socket)
            try {
                val fd = dup.fileDescriptor
                Os.setsockoptInt(fd, OsConstants.IPPROTO_TCP, TCP_KEEPIDLE, LinkWatch.TCP_KEEPALIVE_IDLE_SEC)
                Os.setsockoptInt(fd, OsConstants.IPPROTO_TCP, TCP_KEEPINTVL, LinkWatch.TCP_KEEPALIVE_INTERVAL_SEC)
                Os.setsockoptInt(fd, OsConstants.IPPROTO_TCP, TCP_KEEPCNT, LinkWatch.TCP_KEEPALIVE_COUNT)
            } finally {
                dup.close()
            }
        }
    }
}
