package ru.fotofinish.splittime.link

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/**
 * Держит процесс, пока судья на связи: экран может погаснуть, сокет моста и сервер правок остаются.
 * Это не новая команда протокола — тот же TCP, что у iPhone, пока приложение не закрыто.
 */
class BridgeKeepAlive : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        val channelId = "bridge"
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
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(7, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(7, notification)
        }
        val power = getSystemService(PowerManager::class.java)
        wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "splittime:bridge").apply { acquire() }
        val radio = applicationContext.getSystemService(WifiManager::class.java)
        wifi = radio.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "splittime:wifi").apply { acquire() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        if (wake?.isHeld == true) wake?.release()
        if (wifi?.isHeld == true) wifi?.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
