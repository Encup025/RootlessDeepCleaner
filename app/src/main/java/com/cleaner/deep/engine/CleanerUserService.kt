package com.cleaner.deep.engine

import android.os.Environment
import com.cleaner.deep.ICleanerService
import com.cleaner.deep.model.ScanItem
import java.io.File
import java.security.MessageDigest
import kotlin.system.exitProcess

class CleanerUserService : ICleanerService.Stub() {

    private val rootDir = Environment.getExternalStorageDirectory()

    override fun destroy() {
        exitProcess(0)
    }

    override fun scanAllJunk(
        installedPackages: List<String>,
        whitelistPaths: List<String>
    ): List<ScanItem> {
        val results = mutableListOf<ScanItem>()
        val installedSet = installedPackages.toHashSet()
        val whitelistSet = whitelistPaths.map { it.lowercase() }.toHashSet()
        val duplicateCandidates = mutableMapOf<Long, MutableList<File>>()

        // 1. Sisa Uninstall (/Android/data & /Android/obb)
        listOf("Android/data", "Android/obb").forEach { sub ->
            val dir = File(rootDir, sub)
            dir.listFiles()?.forEach { folder ->
                val pkg = folder.name
                if (folder.isDirectory && !pkg.startsWith(".") && !installedSet.contains(pkg)
                    && !whitelistSet.contains(folder.absolutePath.lowercase())
                ) {
                    val size = calculateSize(folder)
                    if (size > 0L) {
                        results.add(
                            ScanItem(
                                id = folder.absolutePath,
                                title = pkg,
                                subtitle = folder.absolutePath,
                                sizeBytes = size,
                                category = "ORPHAN",
                                isSafeDefault = true
                            )
                        )
                    }
                }
            }
        }

        // 2. Cache Aplikasi Eksternal (/Android/data/<pkg>/cache)
        File(rootDir, "Android/data").listFiles()?.forEach { appDir ->
            val cacheDir = File(appDir, "cache")
            if (cacheDir.exists() && cacheDir.isDirectory &&
                !whitelistSet.contains(cacheDir.absolutePath.lowercase())
            ) {
                val size = calculateSize(cacheDir)
                if (size > 1024L) {
                    results.add(
                        ScanItem(
                            id = cacheDir.absolutePath,
                            title = "Cache: ${appDir.name}",
                            subtitle = cacheDir.absolutePath,
                            sizeBytes = size,
                            category = "CACHE",
                            isSafeDefault = true
                        )
                    )
                }
            }
        }

        // 3. Residu Tersembunyi, File APK, Media Chat, File Besar & Duplikat
        scanDirectoryRecursive(rootDir, whitelistSet, results, duplicateCandidates, depth = 0)

        // Deteksi File Duplikat berdasarkan ukuran identik (> 1 MB) + Hash MD5
        duplicateCandidates.filter { it.key > 1024L * 1024L && it.value.size > 1 }.forEach { (_, sameSizeFiles) ->
            val seenHashes = mutableSetOf<String>()
            for (file in sameSizeFiles) {
                val hash = quickMd5(file) ?: continue
                if (!seenHashes.add(hash)) {
                    results.add(
                        ScanItem(
                            id = "dup_${file.absolutePath}",
                            title = "[Duplikat] ${file.name}",
                            subtitle = file.absolutePath,
                            sizeBytes = file.length(),
                            category = "LARGE_FILE",
                            isSafeDefault = false
                        )
                    )
                }
            }
        }

        return results.sortedByDescending { it.sizeBytes }
    }

    private fun scanDirectoryRecursive(
        dir: File,
        whitelistSet: Set<String>,
        outList: MutableList<ScanItem>,
        dupMap: MutableMap<Long, MutableList<File>>,
        depth: Int
    ) {
        if (depth > 6) return
        val files = dir.listFiles() ?: return

        for (file in files) {
            val pathLower = file.absolutePath.lowercase()
            if (whitelistSet.contains(pathLower)) continue

            val nameLower = file.name.lowercase()
            if (depth == 0 && nameLower == "android") {
                scanChatMedia(File(file, "media"), whitelistSet, outList)
                continue
            }

            if (file.isDirectory) {
                if (nameLower == ".thumbnails" || nameLower == "lost.dir" || nameLower == ".trash") {
                    val size = calculateSize(file)
                    if (size > 0L) {
                        outList.add(
                            ScanItem(
                                id = file.absolutePath,
                                title = file.name,
                                subtitle = file.absolutePath,
                                sizeBytes = size,
                                category = "RESIDUAL",
                                isSafeDefault = true
                            )
                        )
                    }
                } else {
                    scanDirectoryRecursive(file, whitelistSet, outList, dupMap, depth + 1)
                }
            } else {
                val size = file.length()
                if (size > 1024L * 1024L) {
                    dupMap.getOrPut(size) { mutableListOf() }.add(file)
                }
                when {
                    nameLower.endsWith(".tmp") || nameLower.endsWith(".log") || nameLower.endsWith(".exo") -> {
                        outList.add(ScanItem(file.absolutePath, file.name, file.absolutePath, size, "RESIDUAL", true))
                    }
                    nameLower.endsWith(".apk") || nameLower.endsWith(".apks") || nameLower.endsWith(".xapk") -> {
                        outList.add(ScanItem(file.absolutePath, file.name, file.absolutePath, size, "APK", false))
                    }
                    size >= 50L * 1024L * 1024L -> {
                        outList.add(ScanItem(file.absolutePath, file.name, file.absolutePath, size, "LARGE_FILE", false))
                    }
                }
            }
        }
    }

    private fun scanChatMedia(mediaDir: File, whitelistSet: Set<String>, outList: MutableList<ScanItem>) {
        if (!mediaDir.exists()) return
        mediaDir.walkTopDown().maxDepth(5).forEach { folder ->
            val name = folder.name.lowercase()
            if (folder.isDirectory && (name == "sent" || name == ".statuses" || name.contains("sticker"))
                && !whitelistSet.contains(folder.absolutePath.lowercase())
            ) {
                val size = calculateSize(folder)
                if (size > 0L) {
                    outList.add(
                        ScanItem(
                            id = folder.absolutePath,
                            title = "Media Chat (${folder.name})",
                            subtitle = folder.absolutePath,
                            sizeBytes = size,
                            category = "CHAT_MEDIA",
                            isSafeDefault = false
                        )
                    )
                }
            }
        }
    }

    override fun deleteSelectedItems(selectedItems: List<ScanItem>): Long {
        var totalFreed = 0L
        var cleanGlobalCache = false

        for (item in selectedItems) {
            if (item.category == "CACHE") cleanGlobalCache = true
            val target = File(item.subtitle)
            if (target.exists()) {
                totalFreed += deleteRecursively(target)
                // Hapus folder induk jika menjadi kosong melompong
                val parent = target.parentFile
                if (parent != null && parent != rootDir && parent.listFiles()?.isEmpty() == true) {
                    parent.delete()
                }
            }
        }

        if (cleanGlobalCache) {
            runShell("pm trim-caches 999999999999999")
        }
        return totalFreed
    }

    override fun uninstallBloatwareForUser(packageName: String): Boolean {
        return runShell("pm uninstall -k --user 0 $packageName") == 0
    }

    override fun disableAppForUser(packageName: String): Boolean {
        return runShell("pm disable-user --user 0 $packageName") == 0
    }

    override fun restoreAppForUser(packageName: String): Boolean {
        runShell("pm enable $packageName")
        return runShell("cmd package install-existing $packageName") == 0
    }

    override fun resetAppData(packageName: String): Boolean {
        return runShell("pm clear $packageName") == 0
    }

    override fun forceStopPackages(packageNames: List<String>) {
        packageNames.forEach { pkg ->
            runShell("am force-stop $pkg")
        }
    }

    override fun cleanMlbbCacheAndLogs(): Long {
        val mlbbBase = File(rootDir, "Android/data/com.mobile.legends")
        if (!mlbbBase.exists()) return 0L
        var freed = 0L
        listOf("cache", "files/UnityCache").forEach { sub ->
            val dir = File(mlbbBase, sub)
            if (dir.exists()) freed += deleteRecursively(dir)
        }
        return freed
    }

    override fun compileGameSpeedProfile(packageName: String): Boolean {
        return runShell("cmd package compile -m speed -f $packageName") == 0
    }

    override fun executeRawShell(command: String): String {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor()
            out
        } catch (e: Exception) {
            ""
        }
    }

    private fun runShell(cmd: String): Int {
        return try {
            Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd)).waitFor()
        } catch (e: Exception) {
            -1
        }
    }

    private fun quickMd5(file: File): String? {
        return try {
            val md = MessageDigest.getInstance("MD5")
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                var read: Int
                var total = 0
                while (input.read(buf).also { read = it } != -1 && total < 262144) {
                    md.update(buf, 0, read)
                    total += read
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun calculateSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun deleteRecursively(target: File): Long {
        var bytes = 0L
        if (target.isDirectory) {
            target.listFiles()?.forEach { child ->
                bytes += deleteRecursively(child)
            }
        }
        val size = if (target.isFile) target.length() else 0L
        if (target.delete()) bytes += size
        return bytes
    }
}
