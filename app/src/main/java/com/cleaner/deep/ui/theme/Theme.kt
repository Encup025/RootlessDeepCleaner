package com.cleaner.deep.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0F131A)
val CardDark = Color(0xFF181E29)
val CardElevated = Color(0xFF212938)
val CyanAccent = Color(0xFF38BDF8)
val BluePrimary = Color(0xFF2563EB)
val EmeraldActive = Color(0xFF10B981)
val AmberWarning = Color(0xFFF59E0B)
val CrimsonDanger = Color(0xFFDC2626)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val AppDarkColorScheme = darkColorScheme(
    primary = CyanAccent,
    secondary = BluePrimary,
    background = BgDark,
    surface = CardDark,
    surfaceVariant = CardElevated,
    onPrimary = Color.Black,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    error = CrimsonDanger
)

@Composable
fun DeepCleanerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppDarkColorScheme,
        content = content
    )
}
