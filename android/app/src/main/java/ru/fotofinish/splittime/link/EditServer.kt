package ru.fotofinish.splittime.link

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * HTTP на порту 8080, как iOS `LiveServer`: телефон на финише шлёт `POST /edit?k=…`.
 * Разбор запроса и решение судьи — в [ru.fotofinish.splittime.protocol.LiveEdit].
 */
class EditServer(
    private val port: Int = 8080,
    private val onRequest: (String) -> String,
) {
    private var socket: ServerSocket? = null
    private var thread: Thread? = null

    fun start() {
        if (socket?.isClosed == false) return
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(java.net.InetSocketAddress(port))
        socket = server
        thread = Thread({
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                Thread({ serve(client) }, "fotofinish-edit-client").apply { isDaemon = true }.start()
            }
        }, "fotofinish-edit").apply { isDaemon = true; start() }
    }

    fun stop() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }

    private fun serve(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 4_000
            val request = try {
                readRequest(sock)
            } catch (_: Exception) {
                return
            }
            val reply = try {
                onRequest(request)
            } catch (_: Exception) {
                "HTTP/1.1 400 Bad Request\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
            }
            try {
                sock.getOutputStream().write(reply.toByteArray(Charsets.UTF_8))
                sock.getOutputStream().flush()
            } catch (_: Exception) {
            }
        }
    }

    private fun readRequest(sock: Socket): String {
        val input = sock.getInputStream()
        val buf = ByteArray(4096)
        // Длину тела сервер знает в байтах, а в кириллице на букву их два: считаем байты, не буквы.
        val out = java.io.ByteArrayOutputStream()
        while (out.size() < 64 * 1024) {
            val n = try {
                input.read(buf)
            } catch (_: SocketTimeoutException) {
                break
            }
            if (n < 0) break
            out.write(buf, 0, n)
            if (complete(out.toByteArray())) break
        }
        return out.toString("UTF-8")
    }

    companion object {
        internal fun complete(data: ByteArray): Boolean {
            val text = String(data, Charsets.ISO_8859_1)
            val mark = text.indexOf("\r\n\r\n")
            if (mark < 0) return false
            val length = text.substring(0, mark).lineSequence()
                .firstOrNull { it.lowercase().startsWith("content-length:") }
                ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
            return data.size - (mark + 4) >= length.coerceAtLeast(0)
        }

        /** Адреса страницы для родителей: сеть Wi-Fi и точка доступа этого телефона. Мобильная сеть не подходит. */
        fun pages(accessKey: String): List<Pair<String, String>> {
            val out = ArrayList<Pair<String, String>>()
            runCatching {
                for (face in NetworkInterface.getNetworkInterfaces()) {
                    val title = networkTitle(face.name) ?: continue
                    for (addr in face.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) out += title to "http://${addr.hostAddress}:8080/?k=$accessKey"
                    }
                }
            }
            return out
        }

        fun networkTitle(name: String): String? = when {
            name == "wlan0" || name.startsWith("eth") -> "Wi-Fi"
            name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") || name.startsWith("wlan") -> "Точка доступа"
            else -> null
        }

        /** Адрес в сети моста: сначала 192.168.4.*, иначе любой IPv4 не с петли. */
        fun shareUrl(accessKey: String): String? {
            val ips = ArrayList<String>()
            val faces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (faces.hasMoreElements()) {
                val face = faces.nextElement()
                val addrs = face.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) ips += addr.hostAddress.orEmpty()
                }
            }
            val ip = ips.firstOrNull { it.startsWith("192.168.4.") } ?: ips.firstOrNull { it.isNotEmpty() } ?: return null
            return "http://$ip:8080/session.json?k=$accessKey"
        }
    }
}
