package ru.fotofinish.splittime.link

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import ru.fotofinish.splittime.protocol.BONJOUR_TYPE

/** Bonjour `_fotofinish._tcp`, как iOS `BridgeBrowser`. Нужен, когда мост сидит в сети роутера, а не раздаёт свою. */
class BridgeFinder(context: Context) {
    data class Found(val name: String, val host: String, val port: Int)

    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var discovery: NsdManager.DiscoveryListener? = null

    fun start(onFound: (Found) -> Unit, onLost: (String) -> Unit) {
        stop()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            override fun onDiscoveryStarted(serviceType: String?) {}
            override fun onDiscoveryStopped(serviceType: String?) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo?) {
                serviceInfo?.serviceName?.let(onLost)
            }
            override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                val info = serviceInfo ?: return
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                    override fun onServiceResolved(resolved: NsdServiceInfo?) {
                        val host = resolved?.host?.hostAddress ?: return
                        val port = resolved.port
                        if (port <= 0) return
                        onFound(Found(resolved.serviceName ?: "мост", host, port))
                    }
                })
            }
        }
        discovery = listener
        nsd.discoverServices(BONJOUR_TYPE + ".", NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun stop() {
        val listener = discovery ?: return
        discovery = null
        try {
            nsd.stopServiceDiscovery(listener)
        } catch (_: Exception) {
        }
    }
}
