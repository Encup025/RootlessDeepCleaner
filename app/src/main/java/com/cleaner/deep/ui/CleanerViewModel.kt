package com.cleaner.deep.ui

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cleaner.deep.engine.EngineConnectionManager
import com.cleaner.deep.model.AppManageItem
import com.cleaner.deep.model.RunningAppItem
import com.cleaner.deep.model.ScanItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class CleanerViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    private val prefs = ctx.getSharedPreferences("cleaner_whitelist_prefs", Context.MODE_PRIVATE)

    // Storage Stats (Vivo Y21s eMMC)
    val totalStorageBytes = MutableStateFlow(64L * 1024 * 1024 * 1024)
    val freeStorageBytes = MutableStateFlow(10L * 1024 * 1024 * 1024)

    // Deep Scan Results & Granular Checkbox State
    val isScanning = MutableStateFlow(false)
    val scanItems = MutableStateFlow<List<ScanItem>>(emptyList())
    val selectedItemIds = MutableStateFlow<Set<String>>(emptySet())
    val whitelistPaths = MutableStateFlow<Set<String>>(loadWhitelist())
    val lastActionReport = MutableStateFlow<String?>(null)

    // App Manager (Bloatware, User Apps, Restore)
    val bloatwareApps = MutableStateFlow<List<AppManageItem>>(emptyList())
    val userApps = MutableStateFlow<List<AppManageItem>>(emptyList())
    val deletedApps = MutableStateFlow<List<AppManageItem>>(emptyList())
    val selectedAppPackages = MutableStateFlow<Set<String>>(emptySet())

    // Game Booster (MLBB Vivo Y21s)
    val totalRamMb = MutableStateFlow(4096)
    val usedRamMb = MutableStateFlow(2800)
    val isMlbbInstalled = MutableStateFlow(false)
    val isMlbbOptimized = MutableStateFlow(false)
    val backgroundApps = MutableStateFlow<List<RunningAppItem>>(emptyList())
    val selectedBgPackages = MutableStateFlow<Set<String>>(emptySet())

    init {
        refreshStorageAndRam()
        loadInstalledApps()
    }

    fun refreshStorageAndRam() {
        val stat = StatFs(Environment.getDataDirectory().path)
        totalStorageBytes.value = stat.blockCountLong * stat.blockSizeLong
        freeStorageBytes.value = stat.availableBlocksLong * stat.blockSizeLong

        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / (1024 * 1024)).toInt()
        val availMb = (memInfo.availMem / (1024 * 1024)).toInt()
        totalRamMb.value = totalMb
        usedRamMb.value = (totalMb - availMb).coerceAtLeast(0)
    }

    fun runDeepScan(onFinished: () -> Unit = {}) {
        viewModelScope.launch {
            isScanning.value = true
            val results = withContext(Dispatchers.IO) {
                val pm = ctx.packageManager
                val installed = pm.getInstalledPackages(0).map { it.packageName }
                val defaultProtected = listOf(
                    File(Environment.getExternalStorageDirectory(), "DCIM").absolutePath,
                    File(Environment.getExternalStorageDirectory(), "Pictures").absolutePath,
                    File(Environment.getExternalStorageDirectory(), "Documents").absolutePath,
                    File(Environment.getExternalStorageDirectory(), "Download").absolutePath
                )
                val allWhitelist = (whitelistPaths.value + defaultProtected).toList()
                EngineConnectionManager.getActiveOrFallbackService()
                    .scanAllJunk(installed, allWhitelist)
            }
            scanItems.value = results
            // Smart Default: otomatis centang hanya kategori aman
            selectedItemIds.value = results.filter { it.isSafeDefault }.map { it.id }.toSet()
            isScanning.value = false
            refreshStorageAndRam()
            onFinished()
        }
    }

    fun toggleScanItem(id: String) {
        val current = selectedItemIds.value.toMutableSet()
        if (!current.add(id)) current.remove(id)
        selectedItemIds.value = current
    }

    fun toggleCategory(category: String) {
        val catItems = scanItems.value.filter { it.category == category }
        val current = selectedItemIds.value.toMutableSet()
        val allChecked = catItems.all { current.contains(it.id) }
        if (allChecked) {
            catItems.forEach { current.remove(it.id) }
        } else {
            catItems.forEach { current.add(it.id) }
        }
        selectedItemIds.value = current
    }

    fun selectSafeOnly() {
        selectedItemIds.value = scanItems.value.filter { it.isSafeDefault }.map { it.id }.toSet()
    }

    fun clearAllSelections() {
        selectedItemIds.value = emptySet()
    }

    fun addToWhitelist(item: ScanItem) {
        val updated = whitelistPaths.value.toMutableSet().apply { add(item.subtitle) }
        whitelistPaths.value = updated
        prefs.edit().putStringSet("paths", updated).apply()

        scanItems.value = scanItems.value.filterNot { it.id == item.id }
        selectedItemIds.value = selectedItemIds.value - item.id
    }

    fun removeFromWhitelist(path: String) {
        val updated = whitelistPaths.value.toMutableSet().apply { remove(path) }
        whitelistPaths.value = updated
        prefs.edit().putStringSet("paths", updated).apply()
    }

    fun cleanSelectedJunk() {
        viewModelScope.launch {
            val targets = scanItems.value.filter { selectedItemIds.value.contains(it.id) }
            if (targets.isEmpty()) return@launch
            val freed = withContext(Dispatchers.IO) {
                EngineConnectionManager.getActiveOrFallbackService().deleteSelectedItems(targets)
            }
            val cleanedIds = targets.map { it.id }.toSet()
            scanItems.value = scanItems.value.filterNot { cleanedIds.contains(it.id) }
            selectedItemIds.value = emptySet()
            refreshStorageAndRam()
            lastActionReport.value = "Berhasil membebaskan ${formatSize(freed)} (${targets.size} item dihapus)."
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = ctx.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val launchablePkgs = pm.queryIntentActivities(launcherIntent, 0)
                .map { it.activityInfo.packageName }
                .toSet()

            val allPackages = pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)
            val bloatList = mutableListOf<AppManageItem>()
            val userList = mutableListOf<AppManageItem>()
            val removedList = mutableListOf<AppManageItem>()
            val bgCandidates = mutableListOf<RunningAppItem>()

            var mlbbFound = false

            for (pkgInfo in allPackages) {
                val appInfo = pkgInfo.applicationInfo ?: continue
                val pkg = pkgInfo.packageName
                if (pkg == ctx.packageName) continue
                if (pkg == "com.mobile.legends") mlbbFound = true

                val label = appInfo.loadLabel(pm).toString()
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isInstalled = (appInfo.flags and ApplicationInfo.FLAG_INSTALLED) != 0
                val apkSize = try { File(appInfo.sourceDir).length() } catch (_: Exception) { 0L }

                if (isSystem) {
                    // Hanya tampilkan aplikasi bawaan berantarmuka (bukan mesin sistem inti)
                    val isSafeUserFacingSystem = launchablePkgs.contains(pkg) ||
                        pkg.startsWith("com.google.android.youtube") ||
                        pkg.startsWith("com.google.android.apps.") ||
                        pkg.contains("chrome") ||
                        pkg.contains("bbk") ||
                        pkg.contains("vivo")

                    val isCoreProtected = pkg == "com.android.settings" ||
                        pkg == "com.android.systemui" ||
                        pkg == "com.google.android.gms" ||
                        pkg == "com.android.vending" ||
                        pkg.contains("dialer") ||
                        pkg.contains("contacts") ||
                        pkg.contains("mms")

                    if (isSafeUserFacingSystem && !isCoreProtected) {
                        val vendor = if (pkg.startsWith("com.google") || pkg.startsWith("com.android.chrome")) {
                            "Bawaan Google"
                        } else {
                            "Bawaan Vivo & Sponsor"
                        }
                        val item = AppManageItem(pkg, label, vendor, apkSize, !isInstalled || !appInfo.enabled)
                        if (!isInstalled || !appInfo.enabled) {
                            removedList.add(item)
                        } else {
                            bloatList.add(item)
                        }
                    }
                } else if (isInstalled) {
                    userList.add(AppManageItem(pkg, label, "User App", apkSize, false))
                    if (pkg != "com.mobile.legends") {
                        bgCandidates.add(RunningAppItem(pkg, label, ((apkSize / (1024 * 1024)).toInt().coerceIn(45, 260))))
                    }
                }
            }

            isMlbbInstalled.value = mlbbFound
            bloatwareApps.value = bloatList.sortedBy { it.appName }
            userApps.value = userList.sortedByDescending { it.estimatedSizeBytes }
            deletedApps.value = removedList.sortedBy { it.appName }
            backgroundApps.value = bgCandidates.sortedByDescending { it.estimatedRamMb }
            selectedBgPackages.value = bgCandidates.take(6).map { it.packageName }.toSet()
        }
    }

    fun toggleAppPackage(pkg: String) {
        val current = selectedAppPackages.value.toMutableSet()
        if (!current.add(pkg)) current.remove(pkg)
        selectedAppPackages.value = current
    }

    fun executeBloatwareAction(uninstall: Boolean) {
        viewModelScope.launch {
            val targets = selectedAppPackages.value.toList()
            if (targets.isEmpty()) return@launch
            var successCount = 0
            withContext(Dispatchers.IO) {
                val service = EngineConnectionManager.getActiveOrFallbackService()
                for (pkg in targets) {
                    val ok = if (uninstall) service.uninstallBloatwareForUser(pkg) else service.disableAppForUser(pkg)
                    if (ok) successCount++
                }
            }
            selectedAppPackages.value = emptySet()
            loadInstalledApps()
            refreshStorageAndRam()
            lastActionReport.value = "$successCount dari ${targets.size} aplikasi bawaan berhasil diproses."
        }
    }

    fun executeResetUserApps() {
        viewModelScope.launch {
            val targets = selectedAppPackages.value.toList()
            if (targets.isEmpty()) return@launch
            var successCount = 0
            withContext(Dispatchers.IO) {
                val service = EngineConnectionManager.getActiveOrFallbackService()
                for (pkg in targets) {
                    if (service.resetAppData(pkg)) successCount++
                }
            }
            selectedAppPackages.value = emptySet()
            refreshStorageAndRam()
            lastActionReport.value = "$successCount aplikasi berhasil di-reset ke setelan awal pabrik."
        }
    }

    fun executeRestoreApps() {
        viewModelScope.launch {
            val targets = selectedAppPackages.value.toList()
            if (targets.isEmpty()) return@launch
            var successCount = 0
            withContext(Dispatchers.IO) {
                val service = EngineConnectionManager.getActiveOrFallbackService()
                for (pkg in targets) {
                    if (service.restoreAppForUser(pkg)) successCount++
                }
            }
            selectedAppPackages.value = emptySet()
            loadInstalledApps()
            lastActionReport.value = "$successCount aplikasi bawaan berhasil dipulihkan ke layar utama."
        }
    }

    fun toggleBgPackage(pkg: String) {
        val current = selectedBgPackages.value.toMutableSet()
        if (!current.add(pkg)) current.remove(pkg)
        selectedBgPackages.value = current
    }

    fun boostAndLaunchMlbb(
        cleanMlbbCache: Boolean,
        forceStopBg: Boolean,
        compileSpeed: Boolean
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val service = EngineConnectionManager.getActiveOrFallbackService()
                if (cleanMlbbCache) {
                    service.cleanMlbbCacheAndLogs()
                }
                if (forceStopBg && selectedBgPackages.value.isNotEmpty()) {
                    service.forceStopPackages(selectedBgPackages.value.toList())
                }
                if (compileSpeed) {
                    val ok = service.compileGameSpeedProfile("com.mobile.legends")
                    isMlbbOptimized.value = ok
                }
            }
            refreshStorageAndRam()
            val launchIntent = ctx.packageManager.getLaunchIntentForPackage("com.mobile.legends")
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(launchIntent)
            } else {
                lastActionReport.value = "Optimasi RAM & sistem selesai! (Mobile Legends tidak terdeteksi di perangkat)."
            }
        }
    }

    private fun loadWhitelist(): Set<String> {
        return prefs.getStringSet("paths", emptySet()) ?: emptySet()
    }

    fun formatSize(bytes: Long): String {
        return Formatter.formatShortFileSize(ctx, bytes)
    }
}
