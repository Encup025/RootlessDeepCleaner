package com.cleaner.deep.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.provider.Settings
import com.cleaner.deep.BuildConfig
import com.cleaner.deep.ICleanerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import rikka.shizuku.Shizuku
import java.util.concurrent.atomic.AtomicBoolean

object EngineConnectionManager {

    private val _isEngineActive = MutableStateFlow(false)
    val isEngineActive: StateFlow<Boolean> = _isEngineActive

    private val _engineModeLabel = MutableStateFlow("Shizuku Nonaktif (Ketuk untuk Cek)")
    val engineModeLabel: StateFlow<String> = _engineModeLabel

    var cleanerService: ICleanerService? = null
        private set

    private val localFallbackService = CleanerUserService()
    private val listenersInitialized = AtomicBoolean(false)

    fun getActiveOrFallbackService(): ICleanerService {
        val remote = cleanerService
        return if (remote != null && remote.asBinder().pingBinder()) {
            remote
        } else {
            localFallbackService
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                cleanerService = ICleanerService.Stub.asInterface(binder)
                _isEngineActive.value = true
                _engineModeLabel.value = "Mesin Shizuku: AKTIF (UID 2000)"
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            cleanerService = null
            _isEngineActive.value = false
            _engineModeLabel.value = "Layanan UID 2000 Terputus"
        }
    }

    private fun ensureListeners(appContext: Context) {
        if (!listenersInitialized.compareAndSet(false, true)) return

        Shizuku.addBinderReceivedListenerSticky {
            checkAndBind(appContext)
        }

        Shizuku.addBinderDeadListener {
            cleanerService = null
            _isEngineActive.value = false
            _engineModeLabel.value = "Shizuku Berhenti (Buka Shizuku)"
        }

        Shizuku.addRequestPermissionResultListener { _, grantResult ->
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                bindShizukuUserService(appContext)
            } else {
                _isEngineActive.value = false
                _engineModeLabel.value = "Izin Shizuku Ditolak (Ketuk Ulang)"
            }
        }
    }

    fun checkAndBind(context: Context) {
        val appContext = context.applicationContext
        ensureListeners(appContext)

        if (!Shizuku.pingBinder()) {
            cleanerService = null
            _isEngineActive.value = false
            _engineModeLabel.value = "Shizuku Nonaktif (Jalankan Shizuku)"
            return
        }

        if (Shizuku.isPreV11()) {
            _isEngineActive.value = false
            _engineModeLabel.value = "Versi Shizuku Terlalu Lama (< v11)"
            return
        }

        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            val current = cleanerService
            if (current != null && current.asBinder().pingBinder()) {
                _isEngineActive.value = true
                _engineModeLabel.value = "Mesin Shizuku: AKTIF (UID 2000)"
            } else {
                _engineModeLabel.value = "Menghubungkan UID 2000..."
                bindShizukuUserService(appContext)
            }
        } else {
            _isEngineActive.value = false
            _engineModeLabel.value = "Ketuk untuk Izinkan Shizuku"
            try {
                Shizuku.requestPermission(2000)
            } catch (_: Exception) {
            }
        }
    }

    private fun bindShizukuUserService(appContext: Context) {
        val current = cleanerService
        if (current != null && current.asBinder().pingBinder()) {
            _isEngineActive.value = true
            _engineModeLabel.value = "Mesin Shizuku: AKTIF (UID 2000)"
            return
        }
        cleanerService = null

        val args = Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, CleanerUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("cleaner_uid2000")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        try {
            Shizuku.bindUserService(args, serviceConnection)
        } catch (e: Exception) {
            _isEngineActive.value = false
            _engineModeLabel.value = "Gagal Bind Shizuku: ${e.message}"
        }
    }

    fun onWirelessAdbPaired(context: Context, connectPort: Int = -1) {
        checkAndBind(context)
    }

    fun startPairingNotification(context: Context) {
        if (Shizuku.pingBinder()) {
            checkAndBind(context)
        } else {
            openShizukuApp(context)
        }
    }

    fun openDeveloperOptions(context: Context) {
        openShizukuApp(context)
    }

    private fun openShizukuApp(context: Context) {
        val shizukuIntent = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (shizukuIntent != null) {
            shizukuIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(shizukuIntent)
        } else {
            try {
                val devIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(devIntent)
            } catch (_: Exception) {
            }
        }
    }
}
