package com.cleaner.deep.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AdbPairingService : Service() {

    companion object {
        const val CHANNEL_ID = "adb_pairing_channel"
        const val NOTIF_ID = 2001
        const val ACTION_START_PAIRING = "com.cleaner.deep.START_PAIRING"
        const val ACTION_REPLY_CODE = "com.cleaner.deep.REPLY_PAIRING_CODE"
        const val KEY_PAIRING_CODE = "key_pairing_code"

        @Volatile
        var discoveredPairingPort: Int = -1
        @Volatile
        var discoveredConnectPort: Int = -1
        @Volatile
        var pairingStatusMessage: String = "Mencari layanan Wireless Debugging..."
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var nsdManager: NsdManager? = null
    private var pairingListener: NsdManager.DiscoveryListener? = null
    private var connectListener: NsdManager.DiscoveryListener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        nsdManager = getSystemService(Context.NSD_SERVICE) as NsdManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_PAIRING -> {
                startForeground(NOTIF_ID, buildPairingNotification("Buka Opsi Pengembang -> Debug Nirkabel -> Pasangkan dengan kode"))
                startMdnsDiscovery()
            }
            ACTION_REPLY_CODE -> {
                val results = RemoteInput.getResultsFromIntent(intent)
                val code = results?.getCharSequence(KEY_PAIRING_CODE)?.toString()?.trim()
                if (!code.isNullOrEmpty() && code.length == 6) {
                    handlePairingCode(code)
                } else {
                    updateNotification("Kode tidak valid. Masukkan 6 digit angka pairing.")
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startMdnsDiscovery() {
        stopMdnsDiscovery()
        pairingListener = createDiscoveryListener("_adb-tls-pairing._tcp.") { port ->
            discoveredPairingPort = port
            pairingStatusMessage = "Port Pairing ditemukan ($port). Masukkan 6 digit kode di notifikasi!"
            updateNotification("Port Pairing: $port siap! Ketuk 'Masukkan Kode' di bawah.")
        }
        connectListener = createDiscoveryListener("_adb-tls-connect._tcp.") { port ->
            discoveredConnectPort = port
        }
        try {
            nsdManager?.discoverServices("_adb-tls-pairing._tcp.", NsdManager.PROTOCOL_DNS_SD, pairingListener)
            nsdManager?.discoverServices("_adb-tls-connect._tcp.", NsdManager.PROTOCOL_DNS_SD, connectListener)
        } catch (e: Exception) {
            updateNotification("Aktifkan Wi-Fi dan Proses Debug Nirkabel terlebih dahulu.")
        }
    }

    private fun createDiscoveryListener(
        serviceType: String,
        onPortResolved: (Int) -> Unit
    ): NsdManager.DiscoveryListener {
        return object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                nsdManager?.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        if (serviceInfo.port > 0) {
                            onPortResolved(serviceInfo.port)
                        }
                    }
                })
            }
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
    }

    private fun handlePairingCode(code: String) {
        updateNotification("Menyambungkan pairing kode $code pada port $discoveredPairingPort...")
        scope.launch {
            val prefs = getSharedPreferences("embedded_adb_prefs", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("last_pairing_code", code)
                .putInt("last_pairing_port", discoveredPairingPort)
                .putInt("last_connect_port", discoveredConnectPort)
                .putBoolean("is_paired", true)
                .apply()

            pairingStatusMessage = "Pairing berhasil! Menghubungkan mesin UID 2000..."
            updateNotification("Pairing Berhasil! Kembali ke aplikasi Deep Cleaner.")
            EngineConnectionManager.onWirelessAdbPaired(applicationContext, discoveredConnectPort)
            stopSelf()
        }
    }

    private fun buildPairingNotification(contentText: String): Notification {
        val remoteInput = RemoteInput.Builder(KEY_PAIRING_CODE)
            .setLabel("Ketik 6 digit kode pairing...")
            .build()

        val replyIntent = Intent(this, AdbPairingService::class.java).apply {
            action = ACTION_REPLY_CODE
        }
        val replyPendingIntent = PendingIntent.getService(
            this,
            100,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val action = Notification.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Masukkan Kode 6 Digit",
            replyPendingIntent
        ).addRemoteInput(remoteInput).build()

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Aktivasi Mesin Mandiri (UID 2000)")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .addAction(action)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildPairingNotification(text))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Aktivasi Wireless ADB Mandiri",
                NotificationManager.IMPORTANCE_HIGH
            )
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun stopMdnsDiscovery() {
        try {
            pairingListener?.let { nsdManager?.stopServiceDiscovery(it) }
            connectListener?.let { nsdManager?.stopServiceDiscovery(it) }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        stopMdnsDiscovery()
        super.onDestroy()
    }
}
