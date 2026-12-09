package com.cleaner.deep.engine

import android.content.pm.PackageManager
import android.os.Environment
import com.cleaner.deep.ICleanerService
import com.cleaner.deep.model.ScanItem
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileInputStream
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

        // 1. Sisa Uninstall (/Android/data & /Android/obb) via jalur UID 2000 Shizuku
        val (_, orphanOut) = execShizukuOrLocal("du -sk /sdcard/Android/data/* /sdcard/Android/obb/* 2>/dev/null")
        if (orphanOut.isNotBlank()) {
            orphanOut.lines().forEach { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 2)
                if (parts.size == 2) {
                    val sizeBytes = (parts[0].toLongOrNull() ?: 0L) * 1024L
                    val path = parts[1]
                    val pkg = File(path).name
                    if (sizeBytes > 0L && !pkg.startsWith(".") && !installedSet.contains(pkg)
                        && !whitelistSet.contains(path.lowercase())
                    ) {
                        results.add(
                            ScanItem(
                                id = path,
                                title = pkg,
                                subtitle = path,
                                sizeBytes = sizeBytes,
                                category = "ORPHAN",
                                isSafeDefault = true
                            )
                        )
                    }
                }
            }
        } else {
            listOf("Android/data", "Android/obb").forEach { sub ->
                File(rootDir, sub).listFiles()?.forEach { folder ->
                    val pkg = folder.name
                    if (folder.isDirectory && !pkg.startsWith(".") && !installedSet.contains(pkg)
                        && !whitelistSet.contains(folder.absolutePath.lowercase())
                    ) {
                        val size = calculateSize(folder)
                        if (size > 0L) {
                            results.add(ScanItem(folder.absolutePath, pkg, folder.absolutePath, size, "ORPHAN", true))
                        }
                    }
                }
            }
        }

        // 2. Cache Aplikasi Eksternal (/Android/data/<pkg>/cache)
        val (_, cacheOut) = execShizukuOrLocal("du -sk /sdcard/Android/data/*/cache 2>/dev/null")
        if (cacheOut.isNotBlank()) {
            cacheOut.lines().forEach { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 2)
                if (parts.size == 2) {
                    val sizeBytes = (parts[0].toLongOrNull() ?: 0L) * 1024L
                    val path = parts[1]
                    val pkgName = File(path).parentFile?.name ?: "app"
                    if (sizeBytes > 1024L && !whitelistSet.contains(path.lowercase())) {
                        results.add(
                            ScanItem(
                                id = path,
                                title = "Cache: $pkgName",
                                subtitle = path,
                                sizeBytes = sizeBytes,
                                category = "CACHE",
                                isSafeDefault = true
                            )
                        )
                    }
                }
            }
        }

        // 3. Residu Tersembunyi, File APK, Media Chat, File Besar & Duplikat
        scanDirectoryRecursive(rootDir, whitelistSet, results, duplicateCandidates, depth = 0)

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
                        outList.add(ScanItem(file.absolutePath, file.name, file.absolutePath, size, "RESIDUAL", true))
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
                val parent = target.parentFile
                if (parent != null && parent != rootDir && parent.listFiles()?.isEmpty() == true) {
                    parent.delete()
                }
            } else {
                val escaped = item.subtitle.replace("'", "'\\''")
                val (code, _) = execShizukuOrLocal("rm -rf '$escaped'")
                if (code == 0) {
                    totalFreed += item.sizeBytes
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
        val (_, out) = execShizukuOrLocal(
            "du -sk /sdcard/Android/data/com.mobile.legends/cache /sdcard/Android/data/com.mobile.legends/files/UnityCache 2>/dev/null"
        )
        var freed = 0L
        out.lines().forEach { line ->
            val kb = line.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L
            freed += kb * 1024L
        }
        execShizukuOrLocal(
            "rm -rf /sdcard/Android/data/com.mobile.legends/cache/* /sdcard/Android/data/com.mobile.legends/files/UnityCache/* 2>/dev/null"
        )
        return freed
    }

    override fun compileGameSpeedProfile(packageName: String): Boolean {
        return runShell("cmd package compile -m speed -f $packageName") == 0
    }

    override fun executeRawShell(command: String): String {
        return execShizukuOrLocal(command).second
    }

    private fun runShell(command: String): Int {
        return execShizukuOrLocal(command).first
    }

    private fun execShizukuOrLocal(command: String): Pair<Int, String> {
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                method.isAccessible = true
                val proc = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
                val out = proc.inputStream.bufferedReader().use { it.readText() }
                val code = proc.waitFor()
                proc.destroy()
                return code to out
            }
        } catch (_: Exception) {
        }
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            val code = proc.waitFor()
            proc.destroy()
            code to out
        } catch (_: Exception) {
            -1 to ""
        }
    }

    private fun calculateSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        file.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }

    private fun deleteRecursively(file: File): Long {
        if (!file.exists()) return 0L
        var freed = 0L
        file.walkBottomUp().forEach { f ->
            val len = if (f.isFile) f.length() else 0L
            if (f.delete()) freed += len
        }
        return freed
    }

    private fun quickMd5(file: File): String? {
        return try {
            val md = MessageDigest.getInstance("MD5")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(8192)
                var read = fis.read(buf)
                var totalRead = 0
                while (read > 0 && totalRead < 1024 * 1024) {
                    md.update(buf, 0, read)
                    totalRead += read
                    read = fis.read(buf)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }
}
