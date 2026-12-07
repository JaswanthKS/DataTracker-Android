package com.datatrackerapp.usage.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// These are Compose state, so changing the theme in Settings repaints every screen at once.
var Bg by mutableStateOf(Color(0xFF0B1211)); private set
var Panel1 by mutableStateOf(Color(0xFF141D1B)); private set
var Panel2 by mutableStateOf(Color(0xFF202B28)); private set
/** Hairline border around cards, the nav bar and buttons. */
var Outline by mutableStateOf(Color(0x17FFFFFF)); private set
/** Fill of the floating navigation bar. */
var NavFill by mutableStateOf(Color(0xFF18221F)); private set
val TextMain = Color(0xFFEAF2EF)
val Muted = Color(0xFF93A69F)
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
        Bg = Color(0xFF000000); Panel1 = Color(0xFF0E0E0E); Panel2 = Color(0xFF1C1C1C)
        Outline = Color(0x1CFFFFFF); NavFill = Color(0xFF151515)
    } else {
        Bg = Color(0xFF0B1211); Panel1 = Color(0xFF141D1B); Panel2 = Color(0xFF202B28)
        Outline = Color(0x17FFFFFF); NavFill = Color(0xFF18221F)
    }
    WifiColor = accentColor(accent)
}

@Composable
fun TrackerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = WifiColor,
            onPrimary = Bg,
            secondary = MobileColor,
            onSecondary = Bg,
            background = Bg,
            onBackground = TextMain,
            surface = Bg,
            onSurface = TextMain,
            surfaceVariant = Panel1,
            onSurfaceVariant = Muted,
            outline = Panel2,
            outlineVariant = Panel2,
        ),
        content = content,
    )
}

/** Standard card: rounded, slightly lighter than the background, with a hairline border. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Panel1)
            .border(1.dp, Outline, shape)
            .padding(padding),
        content = content,
    )
}

/** Headline card with a soft accent glow in the corner. */
@Composable
fun HeroPanel(modifier: Modifier = Modifier, tint: Color = WifiColor, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Panel1)
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.30f), tint.copy(alpha = 0.07f), Color.Transparent)))
            .border(1.dp, tint.copy(alpha = 0.22f), shape)
            .padding(20.dp),
        content = content,
    )
}

/** An icon on a tinted rounded square, used in card headers and settings rows. */
@Composable
fun IconBadge(icon: ImageVector, tint: Color, size: Dp = 36.dp) {
    Box(
        Modifier
            .size(size)
            .background(tint.copy(alpha = 0.16f), RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.56f))
    }
}
