package com.cleaner.deep

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cleaner.deep.engine.EngineConnectionManager
import com.cleaner.deep.ui.*
import com.cleaner.deep.ui.theme.CardDark
import com.cleaner.deep.ui.theme.DeepCleanerTheme

class MainActivity : ComponentActivity() {

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (_: Exception) {
                    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(fallback)
                }
            }
        }

        EngineConnectionManager.checkAndBind(this)

        setContent {
            DeepCleanerTheme {
                val vm: CleanerViewModel = viewModel()
                var currentTab by remember { mutableIntStateOf(0) }
                var showEngineSheet by remember { mutableStateOf(false) }
                var showWhitelistSheet by remember { mutableStateOf(false) }
                val reportMessage by vm.lastActionReport.collectAsState()

                Scaffold(
                    bottomBar = {
                        NavigationBar(containerColor = CardDark) {
                            NavigationBarItem(
                                selected = currentTab == 0,
                                onClick = { currentTab = 0 },
                                icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                                label = { Text("Beranda") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 1,
                                onClick = { currentTab = 1 },
                                icon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                                label = { Text("Pembersih") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 2,
                                onClick = { currentTab = 2 },
                                icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                label = { Text("Aplikasi") }
                            )
                            NavigationBarItem(
                                selected = currentTab == 3,
                                onClick = { currentTab = 3 },
                                icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                                label = { Text("Game Booster") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (currentTab) {
                            0 -> HomeScreen(
                                vm = vm,
                                onNavigateToCleaner = { currentTab = 1 },
                                onNavigateToBooster = { currentTab = 3 },
                                onOpenWhitelist = { showWhitelistSheet = true },
                                onOpenEngineSheet = { showEngineSheet = true }
                            )
                            1 -> CleanerExplorerScreen(vm = vm)
                            2 -> AppManagerScreen(vm = vm)
                            3 -> GameBoosterScreen(vm = vm)
                        }
                    }

                    if (showEngineSheet) {
                        EngineActivationSheet(onDismiss = { showEngineSheet = false })
                    }
                    if (showWhitelistSheet) {
                        WhitelistSheet(vm = vm, onDismiss = { showWhitelistSheet = false })
                    }
                    reportMessage?.let { msg ->
                        AlertDialog(
                            onDismissRequest = { vm.lastActionReport.value = null },
                            title = { Text("Laporan Eksekusi") },
                            text = { Text(msg) },
                            confirmButton = {
                                TextButton(onClick = { vm.lastActionReport.value = null }) {
                                    Text("Tutup")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        EngineConnectionManager.checkAndBind(this)
    }
}
