package com.datatrackerapp.usage.ui

import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------- layout

/** Height of the floating nav bar itself. */
internal val NavBarHeight = 64.dp
/** Gap between the floating nav bar and the bottom of the screen. */
internal val NavBarMargin = 12.dp
/** Space kept free at the bottom of every screen so the last card can scroll above the nav bar. */
internal val NavClearance = NavBarHeight + NavBarMargin + 24.dp

internal data class NavItem(val label: String, val icon: ImageVector)

/** Pill-shaped bottom navigation that floats above the content. The selected tab grows to show its name. */
@Composable
internal fun FloatingNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = NavBarMargin)
            .fillMaxWidth()
            .height(NavBarHeight)
            .shadow(20.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(NavFill)
            .border(1.dp, Outline, shape)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { i, item ->
            val sel = i == selected
            val grow by animateFloatAsState(if (sel) 1.9f else 1f, label = "navWeight")
            val bg by animateColorAsState(if (sel) WifiColor else Color.Transparent, label = "navBg")
            val fg by animateColorAsState(if (sel) Bg else Muted, label = "navFg")
            Row(
                Modifier
                    .weight(grow)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(bg)
                    .selectable(selected = sel, role = Role.Tab, onClick = { onSelect(i) }),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    item.icon,
                    contentDescription = if (sel) null else item.label,
                    tint = fg,
                    modifier = Modifier.size(22.dp),
                )
                AnimatedVisibility(visible = sel) {
                    Text(
                        item.label,
                        color = fg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

/** Scrolling page body with room at the bottom for the floating nav bar. */
@Composable
internal fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = navBottom + NavClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/** Large page title with an optional small accent line above it and something on the right. */
@Composable
internal fun Title(text: String, sub: String? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (sub != null) {
                Text(
                    sub.uppercase(Locale.US),
                    color = WifiColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                )
            }
            Text(
                text,
                color = TextMain,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) trailing()
    }
}

/** Icon + title row at the top of a card. */
@Composable
internal fun CardHeader(title: String, icon: ImageVector? = null, trailing: String? = null, tint: Color = WifiColor) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            IconBadge(icon, tint, 30.dp)
            Spacer(Modifier.width(10.dp))
        }
        Text(
            title,
            color = TextMain,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) Text(trailing, color = Muted, fontSize = 13.sp, maxLines = 1)
    }
}

// ---------------------------------------------------------------- controls

/** Segmented control: a row of options in a rounded track with the selected one filled in. */
@Composable
internal fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Panel1)
            .border(1.dp, Outline, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            val bg by animateColorAsState(if (sel) WifiColor else Color.Transparent, label = "segBg")
            val fg by animateColorAsState(if (sel) Bg else Muted, label = "segFg")
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(bg)
                    .selectable(selected = sel, role = Role.Tab, onClick = { onSelect(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = fg,
                    fontSize = 13.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun PeriodSelector(period: Period, onChange: (Period) -> Unit) {
    val all = Period.values()
    Segmented(all.map { it.label }, period.ordinal) { onChange(all[it]) }
}

/** "‹ November 2026 ›" stepper to move back and forward through periods. */
@Composable
internal fun PeriodNav(period: Period, offset: Int, weekStart: DayOfWeek, cycleDay: Int, onOffset: (Int) -> Unit) {
    val canBack = period != Period.TOTAL
    val canForward = period != Period.TOTAL && offset > 0
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        CircleIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous period", canBack) { onOffset(offset + 1) }
        Text(
            periodLabel(period, offset, LocalDate.now(), weekStart, cycleDay),
            color = TextMain,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
        )
        CircleIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next period", canForward) { onOffset(offset - 1) }
    }
}

@Composable
internal fun CircleIconButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Panel1)
            .border(1.dp, Outline, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) TextMain else Panel2, modifier = Modifier.size(22.dp))
    }
}

/** Small rounded chip for filters and sorting. */
@Composable
internal fun Pill(
    label: String,
    selected: Boolean,
    icon: ImageVector? = null,
    role: Role = Role.RadioButton,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (selected) WifiColor.copy(alpha = 0.18f) else Panel1, label = "pillBg")
    val border = if (selected) WifiColor.copy(alpha = 0.6f) else Outline
    val fg = if (selected) WifiColor else Muted
    Row(
        Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .selectable(selected = selected, role = role, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = if (selected) TextMain else Muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** "− 5 GB +" control. */
@Composable
internal fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(
        Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(Panel2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton(Icons.Rounded.Remove, "Decrease", onMinus)
        Text(
            value,
            color = TextMain,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = 52.dp),
        )
        StepButton(Icons.Rounded.Add, "Increase", onPlus)
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = WifiColor, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun switchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = Bg,
    checkedTrackColor = WifiColor,
    checkedBorderColor = WifiColor,
    uncheckedThumbColor = Muted,
    uncheckedTrackColor = Panel2,
    uncheckedBorderColor = Panel2,
)

// ---------------------------------------------------------------- charts

@Composable
fun StackedBars(
    buckets: List<Bucket>,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    onSelect: ((Int) -> Unit)? = null,
) {
    val tapModifier = if (onSelect != null) {
        modifier.pointerInput(buckets.size) {
            detectTapGestures { off ->
                val n = buckets.size
                if (n > 0) onSelect((off.x / size.width * n).toInt().coerceIn(0, n - 1))
            }
        }
    } else modifier
    Canvas(tapModifier) {
        // Faint guide lines behind the bars.
        for (k in 1..3) {
            val y = size.height * k / 4f
            drawLine(Outline, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
        val n = buckets.size
        if (n == 0) return@Canvas
        val max = buckets.maxOf { it.total }.coerceAtLeast(1L).toFloat()
        val gap = (if (n > 16) 3.dp else 5.dp).toPx()
        val w = (size.width - gap * (n - 1)) / n
        val r = CornerRadius((w / 2f).coerceAtMost(6.dp.toPx()))
        buckets.forEachIndexed { i, b ->
            val x = i * (w + gap)
            val alpha = if (selected == null || selected == i) 1f else 0.3f
            if (b.total == 0L) {
                drawRoundRect(Panel2, Offset(x, size.height - 3.dp.toPx()), Size(w, 3.dp.toPx()), CornerRadius(1.5.dp.toPx()))
                return@forEachIndexed
            }
            val wh = size.height * b.wifi / max
            val mh = size.height * b.mobile / max
            // One rounded bar per bucket, Wi-Fi at the bottom and mobile stacked on top.
            val top = size.height - wh - mh
            val bar = Path().apply { addRoundRect(RoundRect(Rect(Offset(x, top), Size(w, wh + mh)), r)) }
            clipPath(bar) {
                if (mh > 0f) drawRect(MobileColor.copy(alpha = alpha), Offset(x, top), Size(w, mh))
                if (wh > 0f) drawRect(WifiColor.copy(alpha = alpha), Offset(x, size.height - wh), Size(w, wh))
            }
        }
    }
}

@Composable
private fun BarLabels(buckets: List<Bucket>) {
    if (buckets.isEmpty()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(buckets.first(), buckets[buckets.size / 2], buckets.last()).forEach {
            Text(it.label, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SelectionInfo(b: Bucket?) {
    if (b == null) {
        Text(
            "Tap a bar to see the exact usage",
            color = Muted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Panel2, RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(b.full, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(fmtBytes(b.total), color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Spacer(Modifier.height(8.dp))
            Legend(b.wifi, b.mobile)
        }
    }
}

@Composable
internal fun SelectableChart(buckets: List<Bucket>, height: Dp, selected: Int?, onSelect: (Int) -> Unit) {
    StackedBars(buckets, Modifier.fillMaxWidth().height(height), selected, onSelect)
    Spacer(Modifier.height(8.dp))
    BarLabels(buckets)
    Spacer(Modifier.height(12.dp))
    SelectionInfo(selected?.let { buckets.getOrNull(it) })
}

@Composable
internal fun Legend(wifi: Long, mobile: Long) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendItem(WifiColor, "Wi-Fi", wifi)
        LegendItem(MobileColor, "Mobile", mobile)
    }
}

@Composable
private fun LegendItem(color: Color, label: String, bytes: Long) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Muted, fontSize = 13.sp)
        Spacer(Modifier.width(5.dp))
        Text(fmtBytes(bytes), color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Donut showing the Wi-Fi vs mobile split, with the Wi-Fi share in the middle. */
@Composable
internal fun UsageRing(wifi: Long, mobile: Long, modifier: Modifier = Modifier) {
    val total = wifi + mobile
    val wifiFrac = if (total > 0) wifi.toFloat() / total else 0f
    val grow by animateFloatAsState(if (total > 0) 1f else 0f, tween(900), label = "ring")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 11.dp.toPx()
            val topLeft = Offset(stroke / 2f, stroke / 2f)
            val arc = Size(size.width - stroke, size.height - stroke)
            drawArc(Panel2, 0f, 360f, false, topLeft, arc, style = Stroke(width = stroke))
            if (total > 0) {
                val gapDeg = if (wifi > 0 && mobile > 0) 4f else 0f
                val wifiSweep = (360f * wifiFrac - gapDeg).coerceAtLeast(0f) * grow
                val mobileSweep = (360f * (1f - wifiFrac) - gapDeg).coerceAtLeast(0f) * grow
                if (wifiSweep > 0f) {
                    drawArc(WifiColor, -90f + gapDeg / 2f, wifiSweep, false, topLeft, arc, style = Stroke(width = stroke))
                }
                if (mobileSweep > 0f) {
                    drawArc(MobileColor, -90f + 360f * wifiFrac + gapDeg / 2f, mobileSweep, false, topLeft, arc, style = Stroke(width = stroke))
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (total > 0) "${(wifiFrac * 100).roundToInt()}%" else "–",
                color = TextMain,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Text("Wi-Fi", color = Muted, fontSize = 11.sp)
        }
    }
}

/** Small tile with an icon, a label and a value. */
@Composable
internal fun StatTile(icon: ImageVector, label: String, value: String, color: Color, modifier: Modifier = Modifier, valueColor: Color = TextMain) {
    Panel(modifier, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color, 30.dp)
            Spacer(Modifier.width(8.dp))
            Text(label, color = Muted, fontSize = 13.sp, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        Text(value, color = valueColor, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, letterSpacing = (-0.3).sp)
    }
}

/** Thin rounded progress bar. */
@Composable
internal fun Meter(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(Panel2),
    ) {
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(CircleShape).background(color))
    }
}

// ---------------------------------------------------------------- app icons

/** Recently drawn app icons, so scrolling the list doesn't decode them again. */
private val iconCache = LruCache<String, ImageBitmap>(150)
/** Packages without a readable icon (system UIDs, removed apps, hidden packages). */
private val noIcon = java.util.Collections.synchronizedSet(HashSet<String>())

/** The app's real launcher icon, or its first letter when Android won't share the icon. */
@Composable
internal fun AppIcon(pkg: String, name: String, size: Dp = 40.dp) {
    val ctx = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    val icon by produceState<ImageBitmap?>(iconCache.get(pkg), pkg) {
        if (value == null && !noIcon.contains(pkg)) {
            value = withContext(Dispatchers.IO) {
                try {
                    ctx.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap()
                        .also { iconCache.put(pkg, it) }
                } catch (_: Exception) {
                    noIcon.add(pkg)
                    null
                }
            }
        }
    }
    val bmp = icon
    if (bmp != null) {
        Image(bmp, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Box(
            Modifier
                .size(size)
                .background(Panel2, RoundedCornerShape(size * 0.3f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(name.take(1).uppercase(), color = WifiColor, fontWeight = FontWeight.Bold)
        }
    }
}
