package ru.fotofinish.splittime.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/**
 * iOS держит TCP только на Wi-Fi (`requiredInterfaceType = .wifi`): сеть моста без интернета
 * не уводится в сотовую и не сбрасывается системой. Здесь запрашивается Wi-Fi без требования
 * интернета, а сокет моста привязывается к этой сети. Весь процесс не привязывается.
 */
class WifiHold(context: Context, private val onWifi: () -> Unit) {
    @Volatile var network: Network? = null
        private set

    private val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        if (callback != null) return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                this@WifiHold.network = network
                onWifi()
            }

            override fun onLost(network: Network) {
                if (this@WifiHold.network == network) this@WifiHold.network = null
            }
        }
        callback = cb
        runCatching { cm.requestNetwork(request, cb) }
    }

    fun stop() {
        val cb = callback ?: return
        callback = null
        network = null
        runCatching { cm.unregisterNetworkCallback(cb) }
    }
}
