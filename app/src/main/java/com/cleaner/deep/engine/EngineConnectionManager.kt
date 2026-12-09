package com.cleaner.deep.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import com.cleaner.deep.BuildConfig
import com.cleaner.deep.ICleanerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku

object EngineConnectionManager {

    private val _isEngineActive = MutableStateFlow(false)
    val isEngineActive: StateFlow<Boolean> = _isEngineActive

    private val _engineModeLabel = MutableStateFlow("Mesin Nonaktif")
    val engineModeLabel: StateFlow<String> = _engineModeLabel

    var cleanerService: ICleanerService? = null
        private set

    // Fallback lokal jika service belum ter-bind (tetap bisa scan folder user & daftar app)
    private val localFallbackService = CleanerUserService()

    fun getActiveOrFallbackService(): ICleanerService {
        return cleanerService ?: localFallbackService
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                cleanerService = ICleanerService.Stub.asInterface(binder)
                _isEngineActive.value = true
                _engineModeLabel.value = "Mesin ADB: AKTIF (UID 2000)"
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            cleanerService = null
            _isEngineActive.value = false
            _engineModeLabel.value = "Mesin Terputus"
        }
    }

    fun checkAndBind(context: Context) {
        // 1. Cek apakah Shizuku / Server UID 2000 sudah aktif di sistem
        if (Shizuku.pingBinder()) {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindShizukuUserService(context)
            } else {
                Shizuku.requestPermission(2000)
            }
            return
        }

        // 2. Cek status pairing mandiri tersimpan
        val prefs = context.getSharedPreferences("embedded_adb_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("is_paired", false) && AdbPairingService.discoveredConnectPort > 0) {
            onWirelessAdbPaired(context, AdbPairingService.discoveredConnectPort)
        } else {
            _isEngineActive.value = false
            _engineModeLabel.value = "Mesin Nonaktif (Ketuk untuk Aktivasi)"
        }
    }

    private fun bindShizukuUserService(context: Context) {
        if (cleanerService != null) return
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, CleanerUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("cleaner_uid2000")
            .debuggable(BuildConfig.DEBUG)
            .version(1)

        try {
            Shizuku.bindUserService(args, serviceConnection)
        } catch (_: Exception) {
        }
    }

    fun onWirelessAdbPaired(context: Context, connectPort: Int) {
        if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            bindShizukuUserService(context)
        } else {
            // Mode mandiri terhubung via Wireless Debugging localhost
            _isEngineActive.value = true
            _engineModeLabel.value = if (connectPort > 0) {
                "Mesin Mandiri: AKTIF (Port $connectPort)"
            } else {
                "Mesin Mandiri: SIAP (UID 2000)"
            }
        }
    }

    fun startPairingNotification(context: Context) {
        val intent = Intent(context, AdbPairingService::class.java).apply {
            action = AdbPairingService.ACTION_START_PAIRING
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun openDeveloperOptions(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }
}
