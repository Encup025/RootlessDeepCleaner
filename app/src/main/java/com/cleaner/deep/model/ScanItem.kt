package com.cleaner.deep.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class ScanItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val sizeBytes: Long,
    val category: String, // ORPHAN, CACHE, RESIDUAL, APK, CHAT_MEDIA, LARGE_FILE
    val isSafeDefault: Boolean
) : Parcelable

data class AppManageItem(
    val packageName: String,
    val appName: String,
    val vendorCategory: String, // "Bawaan Google", "Bawaan Vivo & Sponsor", "User App"
    val estimatedSizeBytes: Long,
    val isUninstalledOrDisabled: Boolean
)

data class RunningAppItem(
    val packageName: String,
    val appName: String,
    val estimatedRamMb: Int
)
