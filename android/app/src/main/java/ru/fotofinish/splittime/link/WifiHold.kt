package ru.fotofinish.splittime.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/**
 * iOS ставит `requiredInterfaceType = .wifi` на само соединение и сразу его запускает.
 * Здесь Wi-Fi без интернета ищется и удерживается, чтобы система не уводила мост в сотовую сеть.
 * Отсутствие callback не отменяет набор `192.168.4.1`: сокет всё равно открывается.
 */
class WifiHold(context: Context, private val onWifi: () -> Unit) {
    @Volatile private var held: Network? = null

    private val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val callbacks = ArrayList<ConnectivityManager.NetworkCallback>()

    /** Сеть Wi-Fi, если система её уже видит. Иначе null — соединение всё равно можно открыть. */
    @Suppress("DEPRECATION") // allNetworks is the synchronous list; the default network may be cellular.
    fun current(): Network? {
        held?.let { return it }
        return cm.allNetworks.firstOrNull { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    fun start() {
        if (callbacks.isNotEmpty()) return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val listen = callback()
        runCatching { cm.registerNetworkCallback(request, listen) }
            .onSuccess { callbacks += listen }
        val hold = callback()
        runCatching { cm.requestNetwork(request, hold) }
            .onSuccess { callbacks += hold }
    }

    fun stop() {
        callbacks.forEach { runCatching { cm.unregisterNetworkCallback(it) } }
        callbacks.clear()
        held = null
    }

    private fun callback() = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            held = network
            onWifi()
        }

        override fun onLost(network: Network) {
            if (held == network) held = null
        }
    }
}
