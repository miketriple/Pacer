package com.the12414.pacer.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

/** Forest theme (dark) from the phone app's style.css, on a true-black watch background. */
object Forest {
    val accent = Color(0xFF4ADE80)
    val accent2 = Color(0xFFA3E635)
    val onAccent = Color(0xFF052E16)
    val surface = Color(0xFF182C1F)
    val surface2 = Color(0xFF22402F)
    val surface3 = Color(0xFF2D543D)
    val text = Color(0xFFE8F3EA)
    val muted = Color(0xFF8AA896)
    val danger = Color(0xFFFF6B6B)
}

private val forestScheme = ColorScheme(
    primary = Forest.accent,
    onPrimary = Forest.onAccent,
    primaryContainer = Forest.surface3,
    onPrimaryContainer = Forest.text,
    secondary = Forest.accent2,
    onSecondary = Forest.onAccent,
    background = Color.Black,
    onBackground = Forest.text,
    onSurface = Forest.text,
    onSurfaceVariant = Forest.muted,
    surfaceContainerLow = Forest.surface,
    surfaceContainer = Forest.surface2,
    surfaceContainerHigh = Forest.surface3,
    error = Forest.danger,
)

@Composable
fun PacerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = forestScheme, content = content)
}

fun formatClock(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
