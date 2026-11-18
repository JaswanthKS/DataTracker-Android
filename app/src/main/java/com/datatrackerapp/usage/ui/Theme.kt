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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Bg = Color(0xFF0E1513)
val Panel1 = Color(0xFF17211E)
val Panel2 = Color(0xFF26332F)
val TextMain = Color(0xFFE8F0ED)
val Muted = Color(0xFF9DB0AA)
val WifiColor = Color(0xFF4FD1B5)
val MobileColor = Color(0xFFF2A65A)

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
