package com.todol.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF0891B2),
    secondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF8F9FC),
    surface = Color(0xFFF8F9FC),
    surfaceVariant = Color(0xFFE7E8F0),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF3730A3),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF67E8F9),
    secondaryContainer = Color(0xFF155E75),
    tertiary = Color(0xFFFBBF24),
    background = Color(0xFF111218),
    surface = Color(0xFF111218),
    surfaceVariant = Color(0xFF2A2B36),
)

val PriorityHigh = Color(0xFFEF4444)
val PriorityMedium = Color(0xFFF59E0B)
val PriorityLow = Color(0xFF22C55E)

fun priorityColor(p: Int): Color = when (p) {
    2 -> PriorityHigh
    0 -> PriorityLow
    else -> PriorityMedium
}

fun priorityLabel(p: Int): String = when (p) {
    2 -> "גבוהה"
    0 -> "נמוכה"
    else -> "בינונית"
}

@Composable
fun ToDoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
