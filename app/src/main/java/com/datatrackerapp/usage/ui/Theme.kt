package com.datatrackerapp.usage.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// These are Compose state, so changing the theme in Settings repaints every screen at once.
var Bg by mutableStateOf(Color(0xFF0E1513)); private set
var Panel1 by mutableStateOf(Color(0xFF17211E)); private set
var Panel2 by mutableStateOf(Color(0xFF26332F)); private set
val TextMain = Color(0xFFE8F0ED)
val Muted = Color(0xFF9DB0AA)
/** The accent colour (name kept from the first version, when it was only the Wi-Fi colour). */
var WifiColor by mutableStateOf(Color(0xFF4FD1B5)); private set
val MobileColor = Color(0xFFF2A65A)

/** Accent choices, in the order shown in Settings. Orange is left out because it means "mobile". */
val AccentNames = listOf("Teal", "Blue", "Violet", "Green")
private val AccentColors = listOf(Color(0xFF4FD1B5), Color(0xFF5AA9F2), Color(0xFFB59CFF), Color(0xFF8BD66B))

fun accentColor(index: Int): Color = AccentColors[index.coerceIn(0, AccentColors.lastIndex)]

/** Applies the saved theme choice: standard dark or pure-black (AMOLED), plus the accent colour. */
fun applyTheme(amoled: Boolean, accent: Int) {
    if (amoled) {
        Bg = Color(0xFF000000); Panel1 = Color(0xFF0E0E0E); Panel2 = Color(0xFF1E1E1E)
    } else {
        Bg = Color(0xFF0E1513); Panel1 = Color(0xFF17211E); Panel2 = Color(0xFF26332F)
    }
    WifiColor = accentColor(accent)
}

@Composable
fun TrackerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = WifiColor,
            onPrimary = Bg,
            background = Bg,
            onBackground = TextMain,
            surface = Bg,
            onSurface = TextMain,
            surfaceVariant = Panel1,
            onSurfaceVariant = Muted,
        ),
        content = content,
    )
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Panel1, RoundedCornerShape(24.dp))
            .padding(18.dp),
        content = content,
    )
}
