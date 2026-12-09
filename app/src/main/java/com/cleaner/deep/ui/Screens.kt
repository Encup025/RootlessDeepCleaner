package com.cleaner.deep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleaner.deep.engine.EngineConnectionManager
import com.cleaner.deep.model.ScanItem
import com.cleaner.deep.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ==========================================
// TAB 1: BERANDA (DASHBOARD VIVO Y21s)
// ==========================================
@Composable
fun HomeScreen(
    vm: CleanerViewModel,
    onNavigateToCleaner: () -> Unit,
    onNavigateToBooster: () -> Unit,
    onOpenWhitelist: () -> Unit,
    onOpenEngineSheet: () -> Unit
) {
    val totalBytes by vm.totalStorageBytes.collectAsState()
    val freeBytes by vm.freeStorageBytes.collectAsState()
    val isScanning by vm.isScanning.collectAsState()
    val scanItems by vm.scanItems.collectAsState()
    val isEngineActive by EngineConnectionManager.isEngineActive.collectAsState()
    val engineLabel by EngineConnectionManager.engineModeLabel.collectAsState()

    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedPercent = if (totalBytes > 0) ((usedBytes.toFloat() / totalBytes.toFloat()) * 100).toInt() else 0
    val freePercent = 100 - usedPercent

    val orphanSize = scanItems.filter { it.category == "ORPHAN" }.sumOf { it.sizeBytes }
    val cacheSize = scanItems.filter { it.category == "CACHE" }.sumOf { it.sizeBytes }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("ROOTLESS DEEP CLEANER", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
                Surface(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable { onOpenEngineSheet() },
                    shape = RoundedCornerShape(50),
                    color = if (isEngineActive) EmeraldActive.copy(alpha = 0.2f) else CrimsonDanger.copy(alpha = 0.2f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isEngineActive) EmeraldActive else CrimsonDanger)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = engineLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isEngineActive) EmeraldActive else CrimsonDanger
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = onOpenWhitelist,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Whitelist", fontSize = 12.sp)
            }
        }

        // Hero Card: Kesehatan Penyimpanan Vivo Y21s
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Penyimpanan Internal", color = TextSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(BluePrimary.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$usedPercent%", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = CyanAccent)
                            Text("Terpakai", fontSize = 10.sp, color = TextSecondary)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sisa ${vm.formatSize(freeBytes)} / ${vm.formatSize(totalBytes)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = TextPrimary
                        )
                        if (freePercent < 15) {
                            Surface(
                                modifier = Modifier.padding(top = 6.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = AmberWarning.copy(alpha = 0.18f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarning, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Sisa ruang < 15%: Kecepatan eMMC melambat & berisiko bikin MLBB srendat!",
                                        fontSize = 11.sp,
                                        color = AmberWarning
                                    )
                                }
                            }
                        } else {
                            Text("Kecepatan baca-tulis penyimpanan dalam kondisi optimal.", fontSize = 12.sp, color = EmeraldActive)
                        }
                    }
                }
            }
        }

        // Tombol Utama: Deep Scan
        Button(
            onClick = { vm.runDeepScan { onNavigateToCleaner() } },
            enabled = !isScanning,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(26.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BluePrimary)
        ) {
            if (isScanning) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("MEMINDAI PENYIMPANAN...", fontWeight = FontWeight.Bold, color = Color.White)
            } else {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("PINDAI SAMPAH MENDALAM", fontWeight = FontWeight.Bold, color = Color.White)
            }
        }

        // 3 Kartu Ringkasan Cepat
        QuickSummaryCard(
            title = "Sisa Uninstall (Orphan Data)",
            subtitle = if (scanItems.isEmpty()) "Ketuk Pindai untuk mengecek /Android/data" else vm.formatSize(orphanSize),
            icon = Icons.Rounded.Info,
            onClick = onNavigateToCleaner
        )
        QuickSummaryCard(
            title = "Cache Aplikasi Massal",
            subtitle = if (scanItems.isEmpty()) "Siap dibersihkan serentak via UID 2000" else vm.formatSize(cacheSize),
            icon = Icons.Rounded.Delete,
            onClick = onNavigateToCleaner
        )
        QuickSummaryCard(
            title = "Game Booster MLBB (Anti-Srendat)",
            subtitle = "Optimasi RAM & Speed Profile sebelum main",
            icon = Icons.Rounded.PlayArrow,
            onClick = onNavigateToBooster
        )
    }
}

@Composable
private fun QuickSummaryCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = CyanAccent)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                Text(subtitle, fontSize = 12.sp, color = TextSecondary)
            }
            Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
        }
    }
}

// ==========================================
// TAB 2: PEMBERSIH (CENTANG GRANULAR 2 TINGKAT)
// ==========================================
@Composable
fun CleanerExplorerScreen(vm: CleanerViewModel) {
    val scanItems by vm.scanItems.collectAsState()
    val selectedIds by vm.selectedItemIds.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var sortByLargest by remember { mutableStateOf(true) }
    val expandedCategories = remember { mutableStateMapOf("ORPHAN" to true, "CACHE" to true) }
    var showConfirmDialog by remember { mutableStateOf(false) }

    val filteredItems = remember(scanItems, searchQuery, sortByLargest) {
        val list = if (searchQuery.isBlank()) scanItems else {
            scanItems.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                it.subtitle.contains(searchQuery, ignoreCase = true)
            }
        }
        if (sortByLargest) list.sortedByDescending { it.sizeBytes } else list.sortedBy { it.title.lowercase() }
    }

    val categories = listOf(
        "ORPHAN" to "Sisa Uninstall (Orphan Data)",
        "CACHE" to "Cache Aplikasi Massal",
        "RESIDUAL" to "Residu Tersembunyi (.thumbnails, .log, .tmp)",
        "APK" to "File Installer (.APK / .XAPK)",
        "CHAT_MEDIA" to "Residu Media Chat (Sent, Status, Stiker)",
        "LARGE_FILE" to "File Besar (>50 MB) & Duplikat"
    )

    val selectedItemsList = scanItems.filter { selectedIds.contains(it.id) }
    val totalSelectedBytes = selectedItemsList.sumOf { it.sizeBytes }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("Pembersih Mendalam", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
        Spacer(Modifier.height(8.dp))

        // Search & Sort Row
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Cari nama file atau folder...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { sortByLargest = !sortByLargest },
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardDark)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Urutkan", tint = CyanAccent)
            }
        }

        // Quick Select Chips
        Row(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = false,
                onClick = { vm.selectSafeOnly() },
                label = { Text("Pilih Aman Saja", fontSize = 12.sp) }
            )
            FilterChip(
                selected = false,
                onClick = { vm.clearAllSelections() },
                label = { Text("Batal Pilih Semua", fontSize = 12.sp) }
            )
            FilterChip(
                selected = false,
                onClick = { vm.runDeepScan() },
                label = { Text("Pindai Ulang", fontSize = 12.sp) }
            )
        }

        if (filteredItems.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Belum ada hasil pindai.", color = TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { vm.runDeepScan() }) {
                        Text("Mulai Pindai Sekarang")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                categories.forEach { (catKey, catTitle) ->
                    val itemsInCat = filteredItems.filter { it.category == catKey }
                    if (itemsInCat.isNotEmpty()) {
                        val catSize = itemsInCat.sumOf { it.sizeBytes }
                        val checkedCount = itemsInCat.count { selectedIds.contains(it.id) }
                        val toggleState = when (checkedCount) {
                            0 -> ToggleableState.Off
                            itemsInCat.size -> ToggleableState.On
                            else -> ToggleableState.Indeterminate
                        }
                        val isExpanded = expandedCategories[catKey] ?: false

                        item(key = "header_$catKey") {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = CardDark)
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { expandedCategories[catKey] = !isExpanded }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = CyanAccent
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(catTitle, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                            Text(
                                                "${vm.formatSize(catSize)} • Terpilih $checkedCount/${itemsInCat.size}",
                                                fontSize = 11.sp,
                                                color = TextSecondary
                                            )
                                        }
                                        TriStateCheckbox(
                                            state = toggleState,
                                            onClick = { vm.toggleCategory(catKey) }
                                        )
                                    }

                                    if (isExpanded) {
                                        HorizontalDivider(color = CardElevated)
                                        itemsInCat.forEach { scanItem ->
                                            val isChecked = selectedIds.contains(scanItem.id)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { vm.toggleScanItem(scanItem.id) }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Info,
                                                    contentDescription = null,
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        scanItem.title,
                                                        fontSize = 13.sp,
                                                        color = TextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        "${vm.formatSize(scanItem.sizeBytes)} • ${scanItem.subtitle}",
                                                        fontSize = 11.sp,
                                                        color = TextSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { vm.addToWhitelist(scanItem) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Close,
                                                        contentDescription = "Whitelist",
                                                        tint = TextSecondary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                                Checkbox(
                                                    checked = isChecked,
                                                    onCheckedChange = { vm.toggleScanItem(scanItem.id) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky Bottom Execution Bar
        if (selectedItemsList.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = CardElevated)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "Terpilih: ${vm.formatSize(totalSelectedBytes)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TextPrimary
                        )
                        Text("${selectedItemsList.size} item siap dibersihkan", fontSize = 11.sp, color = TextSecondary)
                    }
                    Button(
                        onClick = { showConfirmDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDanger),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("BERSIHKAN", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("Konfirmasi Pembersihan") },
            text = {
                Text("Hapus permanen ${selectedItemsList.size} item terpilih sebesar ${vm.formatSize(totalSelectedBytes)}?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        vm.cleanSelectedJunk()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonDanger)
                ) {
                    Text("Ya, Hapus Sekarang", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

// ==========================================
// TAB 3: KELOLA APLIKASI (HAPUS BAWAAN / RESET / RESTORE)
// ==========================================
@Composable
fun AppManagerScreen(vm: CleanerViewModel) {
    var subTab by remember { mutableIntStateOf(0) } // 0: Hapus Bawaan, 1: Reset Data, 2: Pulihkan
    var vendorFilter by remember { mutableStateOf("Semua") }
    val bloatware by vm.bloatwareApps.collectAsState()
    val userApps by vm.userApps.collectAsState()
    val deletedApps by vm.deletedApps.collectAsState()
    val selectedPkgs by vm.selectedAppPackages.collectAsState()

    LaunchedEffect(subTab) {
        vm.selectedAppPackages.value = emptySet()
    }

    val currentList = when (subTab) {
        0 -> if (vendorFilter == "Semua") bloatware else bloatware.filter { it.vendorCategory == vendorFilter }
        1 -> userApps
        else -> deletedApps
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(16.dp)
    ) {
        Text("Kelola Aplikasi", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)
        Spacer(Modifier.height(10.dp))

        TabRow(selectedTabIndex = subTab, containerColor = CardDark) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Hapus Bawaan", fontSize = 12.sp) })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Reset Data", fontSize = 12.sp) })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("Pulihkan", fontSize = 12.sp) })
        }

        if (subTab == 0) {
            Row(
                modifier = Modifier.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Semua", "Bawaan Google", "Bawaan Vivo & Sponsor").forEach { filter ->
                    FilterChip(
                        selected = vendorFilter == filter,
                        onClick = { vendorFilter = filter },
                        label = { Text(filter, fontSize = 11.sp) }
                    )
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(currentList, key = { it.packageName }) { app ->
                val isChecked = selectedPkgs.contains(app.packageName)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.toggleAppPackage(app.packageName) },
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = CardDark)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { vm.toggleAppPackage(app.packageName) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.appName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                            Text(
                                "${app.packageName} • ${vm.formatSize(app.estimatedSizeBytes)}",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (subTab == 0) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = EmeraldActive.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    "Aman Dihapus",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontSize = 10.sp,
                                    color = EmeraldActive
                                )
                            }
                        }
                    }
                }
            }
        }

        if (selectedPkgs.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            when (subTab) {
                0 -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { vm.executeBloatwareAction(uninstall = false) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Nonaktifkan (${selectedPkgs.size})")
                    }
                    Button(
                        onClick = { vm.executeBloatwareAction(uninstall = true) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonDanger)
                    ) {
                        Text("Hapus Aplikasi (${selectedPkgs.size})", color = Color.White)
                    }
                }
                1 -> Button(
                    onClick = { vm.executeResetUserApps() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AmberWarning)
                ) {
                    Text("Reset Data Terpilih (${selectedPkgs.size})", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                2 -> Button(
                    onClick = { vm.executeRestoreApps() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldActive)
                ) {
                    Text("Pulihkan Aplikasi (${selectedPkgs.size})", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ==========================================
// TAB 4: GAME BOOSTER MLBB (VIVO Y21s)
// ==========================================
@Composable
fun GameBoosterScreen(vm: CleanerViewModel) {
    val totalRam by vm.totalRamMb.collectAsState()
    val usedRam by vm.usedRamMb.collectAsState()
    val isMlbbOptimized by vm.isMlbbOptimized.collectAsState()
    val bgApps by vm.backgroundApps.collectAsState()
    val selectedBg by vm.selectedBgPackages.collectAsState()

    var cleanMlbbCache by remember { mutableStateOf(true) }
    var forceStopBg by remember { mutableStateOf(true) }
    var compileSpeed by remember(isMlbbOptimized) { mutableStateOf(!isMlbbOptimized) }
    var isForceCompiling by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val ramRatio = if (totalRam > 0) (usedRam.toFloat() / totalRam.toFloat()).coerceIn(0f, 1f) else 0.7f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Game Booster MLBB", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TextPrimary)

        // RAM Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("RAM Vivo Y21s", fontSize = 12.sp, color = TextSecondary)
                    Text("${(ramRatio * 100).toInt()}% Terpakai", fontSize = 12.sp, color = CyanAccent)
                }
                Text(
                    "${"%.1f".format(usedRam / 1024f)} GB / ${"%.1f".format(totalRam / 1024f)} GB",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { ramRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (ramRatio > 0.75f) AmberWarning else EmeraldActive
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isMlbbOptimized) "Status MLBB: Optimal (Speed Profile Aktif)" else "Status MLBB: Belum Dioptimasi (Risiko Srendat saat War)",
                    fontSize = 12.sp,
                    color = if (isMlbbOptimized) EmeraldActive else AmberWarning
                )
            }
        }

        // 3 Checklist Pra-Main
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = CardDark)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                BoosterCheckRow("Deep Force Stop Aplikasi Latar Belakang + Animasi 0.5x", forceStopBg) { forceStopBg = it }
                BoosterCheckRow("Optimasi Speed Profile MLBB (Otomatis Lewati Jika Optimal)", compileSpeed) { compileSpeed = it }
                BoosterCheckRow("Bersihkan Cache & Log MLBB (Aman Tanpa Hapus Skin)", cleanMlbbCache) { cleanMlbbCache = it }
            }
        }

        Text("Aplikasi Latar Belakang (${selectedBg.size} dipilih)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextSecondary)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(bgApps, key = { it.packageName }) { app ->
                val isChecked = selectedBg.contains(app.packageName)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CardDark)
                        .clickable { vm.toggleBgPackage(app.packageName) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = isChecked, onCheckedChange = { vm.toggleBgPackage(app.packageName) })
                    Spacer(Modifier.width(8.dp))
                    Text(app.appName, modifier = Modifier.weight(1f), fontSize = 13.sp, color = TextPrimary)
                    Text("~${app.estimatedRamMb} MB", fontSize = 12.sp, color = CyanAccent)
                }
            }
        }

        // Tombol Khusus: Paksa Compile Ulang Setelah Patch MLBB
        OutlinedButton(
            onClick = {
                isForceCompiling = true
                scope.launch {
                    val output = withContext(Dispatchers.IO) {
                        EngineConnectionManager.getActiveOrFallbackService()
                            .executeRawShell("cmd package compile -m speed -f com.mobile.legends 2>&1")
                    }
                    isForceCompiling = false
                    vm.lastActionReport.value = if (output.contains("Success", ignoreCase = true)) {
                        "Paksa Compile Ulang MLBB (Speed Profile) selesai! Seluruh file game berhasil dikompilasi ulang untuk mengurangi srendat setelah patch."
                    } else {
                        "Status Paksa Compile MLBB:\n${output.ifBlank { "Pastikan Shizuku aktif dan Mobile Legends terpasang." }}"
                    }
                }
            },
            enabled = !isForceCompiling,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            if (isForceCompiling) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CyanAccent)
                Spacer(Modifier.width(8.dp))
                Text("MENGOMPILASI ULANG ASET MLBB...", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            } else {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp), tint = CyanAccent)
                Spacer(Modifier.width(6.dp))
                Text("PAKSA COMPILE ULANG MLBB (SETELAH PATCH)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CyanAccent)
            }
        }

        // Tombol Utama: Booster Cepat & Buka MLBB
        Button(
            onClick = { vm.boostAndLaunchMlbb(cleanMlbbCache, forceStopBg, compileSpeed) },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BluePrimary)
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
            Spacer(Modifier.width(8.dp))
            Text("OPTIMASI & MAIN MOBILE LEGENDS", fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@Composable
private fun BoosterCheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 12.sp, color = TextPrimary)
    }
}

// ==========================================
// MODAL PANEL: STATUS SHIZUKU & WHITELIST
// ==========================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineActivationSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val isEngineActive by EngineConnectionManager.isEngineActive.collectAsState()
    val engineLabel by EngineConnectionManager.engineModeLabel.collectAsState()

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CardDark) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Koneksi Mesin Sistem (Shizuku UID 2000)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
            Text(
                "Status: $engineLabel",
                fontSize = 13.sp,
                color = if (isEngineActive) EmeraldActive else AmberWarning
            )
            Button(
                onClick = { EngineConnectionManager.startPairingNotification(context) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("1. Buka Shizuku / Minta Izin Akses")
            }
            OutlinedButton(
                onClick = { EngineConnectionManager.checkAndBind(context) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("2. Segarkan Koneksi UID 2000")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhitelistSheet(vm: CleanerViewModel, onDismiss: () -> Unit) {
    val paths by vm.whitelistPaths.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CardDark) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Daftar Pengecualian (Whitelist)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
            if (paths.isEmpty()) {
                Text("Mobile Legends, Shizuku, DCIM, Pictures, Documents, dan Download otomatis dilindungi.", fontSize = 12.sp, color = TextSecondary)
            } else {
                paths.forEach { path ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(path, modifier = Modifier.weight(1f), fontSize = 12.sp, color = TextPrimary)
                        IconButton(onClick = { vm.removeFromWhitelist(path) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Hapus", tint = CrimsonDanger)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
