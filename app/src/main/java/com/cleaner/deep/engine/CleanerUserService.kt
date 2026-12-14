package com.cleaner.deep.engine

import android.content.pm.PackageManager
import android.os.Environment
import com.cleaner.deep.ICleanerService
import com.cleaner.deep.model.ScanItem
import rikka.shizuku.Shizuku
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.system.exitProcess

class CleanerUserService : ICleanerService.Stub() {

    private val rootDir = Environment.getExternalStorageDirectory()

    // Perlindungan permanen agar MLBB, Shizuku, dan aplikasi ini tidak pernah terhenti atau terhapus
    private val protectedPackages = setOf(
        "com.mobile.legends",
        "moe.shizuku.privileged.api",
        "com.cleaner.deep"
    )

    override fun destroy() {
        exitProcess(0)
    }

    private fun isProtectedPath(path: String): Boolean {
        val lower = path.lowercase()
        return protectedPackages.any { pkg -> lower.contains(pkg) }
    }

    override fun scanAllJunk(
        installedPackages: List<String>,
        whitelistPaths: List<String>
    ): List<ScanItem> {
        val results = mutableListOf<ScanItem>()
        val installedSet = installedPackages.toHashSet()
        val whitelistSet = whitelistPaths.map { it.lowercase() }.toHashSet()
        val foundOrphanPaths = mutableSetOf<String>()
        val duplicateCandidates = mutableMapOf<Long, MutableList<File>>()

        // 1. Sisa Uninstall (/Android/data, /Android/obb, /Android/media) termasuk folder kosong
        val (_, orphanOut) = execShizukuOrLocal(
            "du -sk /storage/emulated/0/Android/data/* /storage/emulated/0/Android/obb/* /storage/emulated/0/Android/media/* 2>/dev/null"
        )
        if (orphanOut.isNotBlank()) {
            orphanOut.lines().forEach { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 2)
                if (parts.size == 2) {
                    val sizeBytes = (parts[0].toLongOrNull() ?: 0L) * 1024L
                    val path = parts[1]
                    val pkg = File(path).name
                    if (!pkg.startsWith(".") &&
                        pkg.contains(".") &&
                        !installedSet.contains(pkg) &&
                        !isProtectedPath(path) &&
                        !whitelistSet.contains(path.lowercase()) &&
                        foundOrphanPaths.add(path)
                    ) {
                        val parentTag = File(path).parentFile?.name ?: "Android"
                        results.add(
                            ScanItem(
                                id = path,
                                title = "$pkg ($parentTag)",
                                subtitle = path,
                                sizeBytes = sizeBytes,
                                category = "ORPHAN",
                                isSafeDefault = true
                            )
                        )
                    }
                }
            }
        }

        // 2. Sisa data paket sistem dari aplikasi yang sudah di-uninstall
        val (_, allPkgOut) = execShizukuOrLocal("pm list packages -u 2>/dev/null")
        val (_, activePkgOut) = execShizukuOrLocal("pm list packages 2>/dev/null")
        if (allPkgOut.isNotBlank() && activePkgOut.isNotBlank()) {
            val activeSystemSet = activePkgOut.lines()
                .mapNotNull { it.removePrefix("package:").trim().takeIf { p -> p.isNotEmpty() } }
                .toHashSet()

            allPkgOut.lines()
                .mapNotNull { it.removePrefix("package:").trim().takeIf { p -> p.isNotEmpty() } }
                .filter { pkg ->
                    !activeSystemSet.contains(pkg) &&
                    !installedSet.contains(pkg) &&
                    !protectedPackages.contains(pkg)
                }
                .forEach { ghostPkg ->
                    val ghostId = "ghost_pkg:$ghostPkg"
                    if (!whitelistSet.contains(ghostId.lowercase())) {
                        results.add(
                            ScanItem(
                                id = ghostId,
                                title = "Data Sistem Bekas: $ghostPkg",
                                subtitle = ghostId,
                                sizeBytes = 4096L,
                                category = "ORPHAN",
                                isSafeDefault = true
                            )
                        )
                    }
                }
        }

        // 3. Cache Internal Sistem & Semua Aplikasi (Chrome, TikTok, YouTube, dll)
        val (_, diskOut) = execShizukuOrLocal("dumpsys diskstats 2>/dev/null | grep -i 'Cache Size'")
        val internalCacheBytes = Regex("(\\d+)").find(diskOut)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        if (internalCacheBytes > 1024L * 1024L) {
            results.add(
                ScanItem(
                    id = "global_internal_cache",
                    title = "Cache Internal Sistem & Aplikasi",
                    subtitle = "Sapu bersih via pm trim-caches (Aman tanpa hapus data login)",
                    sizeBytes = internalCacheBytes,
                    category = "CACHE",
                    isSafeDefault = true
                )
            )
        }

        // 4. Cache Eksternal per Aplikasi (/Android/data/<pkg>/cache)
        val (_, cacheOut) = execShizukuOrLocal("du -sk /storage/emulated/0/Android/data/*/cache 2>/dev/null")
        if (cacheOut.isNotBlank()) {
            cacheOut.lines().forEach { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 2)
                if (parts.size == 2) {
                    val sizeBytes = (parts[0].toLongOrNull() ?: 0L) * 1024L
                    val path = parts[1]
                    val pkgName = File(path).parentFile?.name ?: "app"
                    if (sizeBytes > 1024L &&
                        installedSet.contains(pkgName) &&
                        !isProtectedPath(path) &&
                        !whitelistSet.contains(path.lowercase())
                    ) {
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

        // 5. Residu Tersembunyi, File APK, Media Chat, File Besar (>50 MB) & Kumpulkan Kandidat Duplikat
        scanDirectoryFast(rootDir, whitelistSet, results, duplicateCandidates, depth = 0)

        // 6. Deteksi File Duplikat Cepat (Ukuran identik > 1 MB + Hash sampel awal & akhir file)
        // isSafeDefault = false agar TIDAK otomatis tercentang; pengguna memilih sendiri mau dihapus atau tidak
        duplicateCandidates.filter { it.key > 1024L * 1024L && it.value.size > 1 }.forEach { (_, sameSizeFiles) ->
            val seenHashes = mutableSetOf<String>()
            for (file in sameSizeFiles.sortedBy { it.lastModified() }) {
                val hash = quickSampleMd5(file) ?: continue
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

    private fun scanDirectoryFast(
        dir: File,
        whitelistSet: Set<String>,
        outList: MutableList<ScanItem>,
        dupMap: MutableMap<Long, MutableList<File>>,
        depth: Int
    ) {
        if (depth > 5) return
        val files = dir.listFiles() ?: return

        for (file in files) {
            val pathLower = file.absolutePath.lowercase()
            if (whitelistSet.contains(pathLower) || isProtectedPath(pathLower)) continue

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
                    scanDirectoryFast(file, whitelistSet, outList, dupMap, depth + 1)
                }
            } else {
                val size = file.length()
                if (size > 1024L * 1024L && !nameLower.startsWith(".")) {
                    dupMap.getOrPut(size) { mutableListOf() }.add(file)
                }
                when {
                    nameLower.endsWith(".tmp") || nameLower.endsWith(".log") || nameLower.endsWith(".exo") -> {
                        if (size > 0L) {
                            outList.add(ScanItem(file.absolutePath, file.name, file.absolutePath, size, "RESIDUAL", true))
                        }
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
        mediaDir.walkTopDown().maxDepth(4).forEach { folder ->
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
        val shellPaths = mutableListOf<String>()

        for (item in selectedItems) {
            if (isProtectedPath(item.subtitle)) continue

            if (item.category == "CACHE" || item.id == "global_internal_cache") {
                cleanGlobalCache = true
            }
            if (item.id == "global_internal_cache") {
                totalFreed += item.sizeBytes
                continue
            }

            if (item.subtitle.startsWith("ghost_pkg:")) {
                val pkg = item.subtitle.removePrefix("ghost_pkg:").trim()
                if (pkg.isNotEmpty() && !protectedPackages.contains(pkg)) {
                    runShell("pm uninstall $pkg 2>/dev/null")
                    totalFreed += item.sizeBytes
                }
                continue
            }

            val target = File(item.subtitle)
            if (target.exists() && target.canWrite()) {
                totalFreed += deleteRecursively(target)
                val parent = target.parentFile
                if (parent != null && parent != rootDir && parent.listFiles()?.isEmpty() == true) {
                    parent.delete()
                }
            } else {
                shellPaths.add(item.subtitle)
                totalFreed += item.sizeBytes
            }
        }

        shellPaths.chunked(25).forEach { batch ->
            val joined = batch.joinToString(" ") { "'${it.replace("'", "'\\''")}'" }
            execShizukuOrLocal("rm -rf $joined 2>/dev/null")
        }

        if (cleanGlobalCache) {
            runShell("pm trim-caches 999999999999999")
        }
        return totalFreed
    }

    override fun uninstallBloatwareForUser(packageName: String): Boolean {
        if (protectedPackages.contains(packageName)) return false
        return runShell("pm uninstall --user 0 $packageName") == 0
    }

    override fun disableAppForUser(packageName: String): Boolean {
        if (protectedPackages.contains(packageName)) return false
        return runShell("pm disable-user --user 0 $packageName") == 0
    }

    override fun restoreAppForUser(packageName: String): Boolean {
        runShell("pm enable $packageName")
        return runShell("cmd package install-existing $packageName") == 0
    }

    override fun resetAppData(packageName: String): Boolean {
        if (protectedPackages.contains(packageName)) return false
        return runShell("pm clear $packageName") == 0
    }

    override fun forceStopPackages(packageNames: List<String>) {
        val filtered = packageNames.filter { !protectedPackages.contains(it) }
        val stopCmd = if (filtered.isNotEmpty()) {
            val safeList = filtered.joinToString(" ") { "'${it.replace("'", "")}'" }
            "for p in $safeList; do am force-stop \"\$p\"; done; "
        } else {
            ""
        }
        // Tutup aplikasi latar belakang + percepat animasi sistem ke 0.5x agar transisi layar lebih ringan
        runShell(
            stopCmd +
            "settings put global window_animation_scale 0.5; " +
            "settings put global transition_animation_scale 0.5; " +
            "settings put global animator_duration_scale 0.5"
        )
    }

    override fun cleanMlbbCacheAndLogs(): Long {
        val (_, out) = execShizukuOrLocal(
            "du -sk /storage/emulated/0/Android/data/com.mobile.legends/cache /storage/emulated/0/Android/data/com.mobile.legends/files/UnityCache 2>/dev/null && " +
            "rm -rf /storage/emulated/0/Android/data/com.mobile.legends/cache/* /storage/emulated/0/Android/data/com.mobile.legends/files/UnityCache/* 2>/dev/null"
        )
        var freed = 0L
        out.lines().forEach { line ->
            val kb = line.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L
            freed += kb * 1024L
        }
        return freed
    }

    override fun compileGameSpeedProfile(packageName: String): Boolean {
        val (_, dumpOut) = execShizukuOrLocal("dumpsys package $packageName | grep -m 1 'status='")
        if (dumpOut.contains("status=speed")) {
            return true
        }
        return runShell("cmd package compile -m speed $packageName") == 0
    }

    override fun executeRawShell(command: String): String {
        return execShizukuOrLocal(command, needShell = true).second
    }

    private fun runShell(command: String): Int {
        return execShizukuOrLocal(command, needShell = true).first
    }

    private fun execShizukuOrLocal(command: String, needShell: Boolean = false): Pair<Int, String> {
        var reason = "Shizuku belum berjalan atau izin belum diberikan"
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
        } catch (e: Exception) {
            reason = e.cause?.message ?: e.message ?: e.javaClass.simpleName
        }
        // Proses aplikasi biasa tidak boleh menjalankan perintah khusus shell
        val uid = android.os.Process.myUid()
        if (needShell && uid != 2000 && uid != 0) {
            return -1 to "Perintah tidak dijalankan (UID $uid): $reason"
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

    // Hash sampel 256 KB awal + 256 KB akhir file agar deteksi duplikat video/file besar tetap instan
    private fun quickSampleMd5(file: File): String? {
        return try {
            val len = file.length()
            val md = MessageDigest.getInstance("MD5")
            RandomAccessFile(file, "r").use { raf ->
                val chunkSize = 256 * 1024
                val buf = ByteArray(chunkSize)
                val firstRead = raf.read(buf)
                if (firstRead > 0) md.update(buf, 0, firstRead)
                if (len > chunkSize) {
                    val tailOffset = (len - chunkSize).coerceAtLeast(0L)
                    raf.seek(tailOffset)
                    val lastRead = raf.read(buf)
                    if (lastRead > 0) md.update(buf, 0, lastRead)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }
}
