package ru.fotofinish.splittime.link

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import ru.fotofinish.splittime.protocol.KeepAlivePolicy

/**
 * Держит процесс, пока судья на связи: экран может погаснуть, сокет моста и сервер правок остаются.
 * Это не новая команда протокола — тот же TCP, что у iPhone, пока приложение не закрыто.
 */
class BridgeKeepAlive : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> if (KeepAlivePolicy.onScreenOff() == KeepAlivePolicy.Screen.HOLD) hold()
                Intent.ACTION_SCREEN_ON -> if (KeepAlivePolicy.onScreenOn() == KeepAlivePolicy.Screen.HOLD) hold()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val channelId = KeepAlivePolicy.CHANNEL_ID
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(channelId, "Связь с мостом", NotificationManager.IMPORTANCE_LOW)
            manager.createNotificationChannel(channel)
        }
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("СплитТайм SBL")
            .setContentText("Связь с мостом держится, экран может погаснуть")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29 && KeepAlivePolicy.FOREGROUND_TYPE == "dataSync") {
            startForeground(
                KeepAlivePolicy.NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(KeepAlivePolicy.NOTIFICATION_ID, notification)
        }
        hold()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screen, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
        if (KeepAlivePolicy.start() == KeepAlivePolicy.Start.STICKY) START_STICKY else START_NOT_STICKY

    private fun hold() {
        if (!KeepAlivePolicy.locks.contains("partial-wake") || !KeepAlivePolicy.locks.contains("wifi-high-perf")) return
        if (wake?.isHeld != true) {
            val power = getSystemService(PowerManager::class.java)
            wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "splittime:bridge").apply { acquire() }
        }
        if (wifi?.isHeld != true) {
            val radio = applicationContext.getSystemService(WifiManager::class.java)
            wifi = radio.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "splittime:wifi").apply { acquire() }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screen) }
        if (wake?.isHeld == true) wake?.release()
        if (wifi?.isHeld == true) wifi?.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
