@file:OptIn(ExperimentalMaterial3Api::class)

package com.datatrackerapp.usage.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.TrafficStats
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.datatrackerapp.usage.data.AppTotal
import com.datatrackerapp.usage.data.GB
import com.datatrackerapp.usage.data.DayTotal
import com.datatrackerapp.usage.data.HourTotal
import com.datatrackerapp.usage.data.dayHourRange
import com.datatrackerapp.usage.data.NET_MOBILE
import com.datatrackerapp.usage.data.NET_WIFI
import com.datatrackerapp.usage.service.LiveSpeed
import com.datatrackerapp.usage.usage.UsageAccess
import com.datatrackerapp.usage.usage.UsageCollector
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow

@Composable
fun TrackerApp(vm: TrackerViewModel = viewModel()) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(UsageAccess.isGranted(ctx)) }
    LifecycleResumeEffect(Unit) {
        granted = UsageAccess.isGranted(ctx)
        vm.refreshPrefs()
        onPauseOrDispose { }
    }
    // Re-read Android's usage stats every 30 seconds while the app is on screen,
    // and immediately each time it is opened.
    val syncOwner = LocalLifecycleOwner.current
    LaunchedEffect(granted) {
        if (granted) {
            syncOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    vm.syncNow()
                    delay(30_000)
                }
            }
        }
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    val items = listOf(
        "Today" to Icons.Default.Home,
        "Live" to Icons.Default.PlayArrow,
        "History" to Icons.Default.DateRange,
        "Apps" to Icons.Default.Menu,
        "Settings" to Icons.Default.Settings,
    )
    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Bg) {
                items.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(icon, contentDescription = null) },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Bg,
                            selectedTextColor = WifiColor,
                            indicatorColor = WifiColor,
                            unselectedIconColor = Muted,
                            unselectedTextColor = Muted,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                tab == 4 -> SettingsScreen(vm)
                !granted -> PermissionGate()
                tab == 0 -> TodayScreen(vm) { tab = 4 }
                tab == 1 -> LiveScreen()
                tab == 2 -> HistoryScreen(vm)
                else -> AppsScreen(vm)
            }
        }
    }
}

// ---------------------------------------------------------------- shared pieces

@Composable
private fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
private fun Title(text: String, sub: String? = null) {
    Column {
        if (sub != null) Text(sub, color = Muted, fontSize = 13.sp)
        Text(text, color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PermissionGate() {
    val ctx = LocalContext.current
    ScreenColumn {
        Title("One-time setup")
        Panel {
            Text("Allow usage access", color = TextMain, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Android only shares per-app data usage with apps you grant Usage access. " +
                    "This app has no internet permission, so your numbers never leave this phone.",
                color = Muted, fontSize = 14.sp,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                val i = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                try { ctx.startActivity(i) } catch (_: Exception) {
                    ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
            }) { Text("Open settings") }
        }
    }
}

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
        val n = buckets.size
        if (n == 0) return@Canvas
        val max = buckets.maxOf { it.total }.coerceAtLeast(1L).toFloat()
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        val r = CornerRadius(3.dp.toPx())
        buckets.forEachIndexed { i, b ->
            val x = i * (w + gap)
            val alpha = if (selected == null || selected == i) 1f else 0.35f
            if (b.total == 0L) {
                drawRoundRect(Panel2, Offset(x, size.height - 3.dp.toPx()), Size(w, 3.dp.toPx()), r)
                return@forEachIndexed
            }
            val wh = size.height * b.wifi / max
            val mh = size.height * b.mobile / max
            if (wh > 0f) drawRoundRect(WifiColor.copy(alpha = alpha), Offset(x, size.height - wh), Size(w, wh), r)
            if (mh > 0f) drawRoundRect(MobileColor.copy(alpha = alpha), Offset(x, size.height - wh - mh), Size(w, mh), r)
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
        Text("Tap a bar to see the exact usage", color = Muted, fontSize = 12.sp)
    } else {
        Column(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(14.dp)).padding(12.dp)) {
            Text(b.full, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Legend(b.wifi, b.mobile)
            Spacer(Modifier.height(4.dp))
            Text("Total ${fmtBytes(b.total)}", color = TextMain, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SelectableChart(buckets: List<Bucket>, height: Dp, selected: Int?, onSelect: (Int) -> Unit) {
    StackedBars(buckets, Modifier.fillMaxWidth().height(height), selected, onSelect)
    Spacer(Modifier.height(6.dp))
    BarLabels(buckets)
    Spacer(Modifier.height(12.dp))
    SelectionInfo(selected?.let { buckets.getOrNull(it) })
}

/** Usage for each hour of one day. Tap a bar for that hour's Wi-Fi and mobile data. */
@Composable
private fun HourlyPanel(date: LocalDate, hoursFor: (Long, Long) -> Flow<List<HourTotal>>) {
    val (sh, eh) = dayHourRange(date)
    val flow = remember(date) { hoursFor(sh, eh) }
    val rows by flow.collectAsStateWithLifecycle(initialValue = emptyList<HourTotal>())
    val buckets = remember(rows, date) { buildHourBuckets(rows, sh, eh, ZoneId.systemDefault()) }
    var sel by remember(date) { mutableStateOf<Int?>(null) }
    Panel {
        Text(
            "By hour · " + date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)),
            color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
        )
        Spacer(Modifier.height(12.dp))
        if (buckets.all { it.total == 0L }) {
            Text("No hourly detail saved for this day.", color = Muted, fontSize = 13.sp)
        } else {
            SelectableChart(buckets, 110.dp, sel) { sel = it }
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.padding(top = 2.dp, end = 6.dp).size(10.dp).background(color, CircleShape))
}

@Composable
private fun Legend(wifi: Long, mobile: Long) {
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Row { Dot(WifiColor); Text("Wi-Fi ${fmtBytes(wifi)}", color = TextMain, fontSize = 13.sp) }
        Row { Dot(MobileColor); Text("Mobile ${fmtBytes(mobile)}", color = TextMain, fontSize = 13.sp) }
    }
}

@Composable
private fun PeriodSelector(period: Period, onChange: (Period) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Panel1, RoundedCornerShape(26.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Period.values().forEach { p ->
            val sel = p == period
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (sel) WifiColor else Color.Transparent)
                    .selectable(selected = sel, role = Role.Tab, onClick = { onChange(p) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    p.label,
                    color = if (sel) Bg else Muted,
                    fontSize = 13.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

/** "‹ November 2026 ›" stepper to move back and forward through periods. */
@Composable
private fun PeriodNav(period: Period, offset: Int, weekStart: DayOfWeek, cycleDay: Int, onOffset: (Int) -> Unit) {
    val canBack = period != Period.TOTAL
    val canForward = period != Period.TOTAL && offset > 0
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(
            onClick = { onOffset(offset + 1) },
            enabled = canBack,
            modifier = Modifier.semantics { contentDescription = "Previous period" },
        ) { Text("‹", color = if (canBack) WifiColor else Panel2, fontSize = 28.sp) }
        Text(periodLabel(period, offset, LocalDate.now(), weekStart, cycleDay), color = TextMain, fontWeight = FontWeight.SemiBold)
        TextButton(
            onClick = { onOffset(offset - 1) },
            enabled = canForward,
            modifier = Modifier.semantics { contentDescription = "Next period" },
        ) { Text("›", color = if (canForward) WifiColor else Panel2, fontSize = 28.sp) }
    }
}

/** Today / week / month / year / all time, split into Wi-Fi and mobile. */
@Composable
private fun TotalsPanel(rows: List<DayTotal>, weekStart: DayOfWeek, cycleDay: Int) {
    val today = LocalDate.now()
    val periods = listOf(
        "Today" to today.toEpochDay(),
        "This week" to today.with(TemporalAdjusters.previousOrSame(weekStart)).toEpochDay(),
        "This month" to cycleStart(today, cycleDay).toEpochDay(),
        "This year" to today.withDayOfYear(1).toEpochDay(),
        "All time" to 0L,
    )
    Panel {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Spacer(Modifier.weight(1.2f))
            Text("Wi-Fi", color = WifiColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            Text("Mobile", color = MobileColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            Text("Total", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
        periods.forEach { (label, from) ->
            val w = rows.filter { it.day >= from && it.network == NET_WIFI }.sumOf { it.rx + it.tx }
            val m = rows.filter { it.day >= from && it.network == NET_MOBILE }.sumOf { it.rx + it.tx }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1.2f))
                Text(fmtBytes(w), color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                Text(fmtBytes(m), color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                Text(fmtBytes(w + m), color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
        }
    }
}

private data class AppRow(val pkg: String, val name: String, val wifi: Long, val mobile: Long, val system: Boolean = false) {
    val total get() = wifi + mobile
}

private fun buildAppRows(data: List<AppTotal>, filter: Int, pm: PackageManager): List<AppRow> =
    data.groupBy { it.pkg }.map { (pkg, list) ->
        val w = if (filter == 2) 0L else list.filter { it.network == NET_WIFI }.sumOf { it.rx + it.tx }
        val m = if (filter == 1) 0L else list.filter { it.network == NET_MOBILE }.sumOf { it.rx + it.tx }
        AppRow(pkg, appLabel(pm, pkg), w, m, isSystemApp(pm, pkg))
    }.filter { it.total > 0 }.sortedByDescending { it.total }

@Composable
private fun AppList(apps: List<AppRow>, onClick: ((String) -> Unit)?) {
    val maxTotal = (apps.firstOrNull()?.total ?: 1L).coerceAtLeast(1L)
    if (apps.isEmpty()) Text("No usage recorded for this period.", color = Muted, fontSize = 14.sp)
    apps.forEach { a ->
        val rowMod = if (onClick != null) Modifier.clickable(role = Role.Button) { onClick(a.pkg) } else Modifier
        Row(
            Modifier.fillMaxWidth().then(rowMod).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(40.dp).background(Panel2, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Text(a.name.take(1).uppercase(), color = WifiColor, fontWeight = FontWeight.Bold) }
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(a.name, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    Text(fmtBytes(a.total), color = TextMain, fontSize = 14.sp)
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Panel2)) {
                    Row(Modifier.fillMaxWidth((a.total.toFloat() / maxTotal).coerceIn(0.02f, 1f)).fillMaxHeight()) {
                        if (a.wifi > 0) Box(Modifier.weight(a.wifi.toFloat()).fillMaxHeight().background(WifiColor))
                        if (a.mobile > 0) Box(Modifier.weight(a.mobile.toFloat()).fillMaxHeight().background(MobileColor))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Wi-Fi ${fmtBytes(a.wifi)} · Mobile ${fmtBytes(a.mobile)}", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- Today

@Composable
fun TodayScreen(vm: TrackerViewModel, onOpenSettings: () -> Unit = {}) {
    val ctx = LocalContext.current
    val rows by vm.totals.collectAsStateWithLifecycle()
    val speed by LiveSpeed.flow.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val weekStart = if (vm.mondayStart) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
    val todayRows = rows.filter { it.day == today.toEpochDay() }
    val wifi = todayRows.filter { it.network == NET_WIFI }.sumOf { it.rx + it.tx }
    val mobile = todayRows.filter { it.network == NET_MOBILE }.sumOf { it.rx + it.tx }
    val week = buildBuckets(rows, Period.DAY, today, weekStart).takeLast(7)
    var selDay by remember { mutableStateOf<Int?>(null) }

    // With the status bar notification off, measure live speed inside the app while it is open.
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(vm.liveOn) {
        if (!vm.liveOn) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var lastRx = TrafficStats.getTotalRxBytes()
                var lastTx = TrafficStats.getTotalTxBytes()
                var lastAt = System.nanoTime()
                while (true) {
                    delay(1_000)
                    val rx = TrafficStats.getTotalRxBytes()
                    val tx = TrafficStats.getTotalTxBytes()
                    val now = System.nanoTime()
                    if (rx >= lastRx && tx >= lastTx) {
                        val secs = (now - lastAt) / 1_000_000_000.0
                        LiveSpeed.flow.value = Pair(((rx - lastRx) / secs).toLong(), ((tx - lastTx) / secs).toLong())
                    }
                    lastRx = rx; lastTx = tx; lastAt = now
                }
            }
        }
    }

    val topFlow = remember { vm.apps(today.toEpochDay(), today.toEpochDay()) }
    val topData by topFlow.collectAsStateWithLifecycle(initialValue = emptyList<AppTotal>())
    val topApps = remember(topData) { buildAppRows(topData, 0, ctx.packageManager).take(5) }

    // Backup reminder: only once there is history worth protecting, and never more than every 3 days.
    val nowMs = System.currentTimeMillis()
    val hasHistory = rows.map { it.day }.distinct().size >= 3
    val nudge: String? = when {
        !hasHistory || nowMs < vm.nudgeSnoozeUntil -> null
        vm.backupFolder == null -> "Your history only lives on this phone. Set up the daily backup so it survives a lost or reset phone."
        vm.backupLastMs > 0L && nowMs - vm.backupLastMs > 7L * 24 * 3_600_000 ->
            "The last backup was more than 7 days ago. Check your backup folder in Settings."
        else -> null
    }

    ScreenColumn {
        Title("Today", today.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)))
        if (nudge != null) {
            Panel {
                Text("Back up your history", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(nudge, color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenSettings) { Text("Open Settings") }
                    OutlinedButton(onClick = { vm.snoozeBackupNudge() }) { Text("Later") }
                }
            }
        }
        Panel {
            Text("Total data used today", color = Muted, fontSize = 13.sp)
            Text(fmtBytes(wifi + mobile), color = TextMain, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
                Box(Modifier.weight(wifi.coerceAtLeast(1L).toFloat()).fillMaxHeight().background(WifiColor))
                Box(Modifier.weight(mobile.coerceAtLeast(1L).toFloat()).fillMaxHeight().background(MobileColor))
            }
            Spacer(Modifier.height(12.dp))
            Legend(wifi, mobile)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel(Modifier.weight(1f)) {
                Text("Download now", color = Muted, fontSize = 12.sp)
                Text(fmtSpeed(speed.first), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Panel(Modifier.weight(1f)) {
                Text("Upload now", color = Muted, fontSize = 12.sp)
                Text(fmtSpeed(speed.second), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
        TotalsPanel(rows, weekStart, vm.cycleDay)
        val forecast = remember(rows, vm.cycleDay) { forecastCycle(rows, today, vm.cycleDay) }
        if (forecast != null) {
            Panel {
                Text("Forecast for this cycle", color = Muted, fontSize = 13.sp)
                Text("About ${fmtBytes(forecast.projTotal)}", color = TextMain, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    "by ${forecast.cycleEnd.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))}, " +
                        "of which about ${fmtBytes(forecast.projMobile)} on mobile data. Based on your use so far this cycle.",
                    color = Muted, fontSize = 12.sp,
                )
                if (vm.capGb > 0 && forecast.projMobile > vm.capGb * 1_073_741_824L) {
                    Spacer(Modifier.height(6.dp))
                    Text("That is over your ${vm.capGb} GB mobile alert level.", color = MobileColor, fontSize = 13.sp)
                }
            }
        }
        val compares = remember(rows, vm.mondayStart, vm.cycleDay) { comparisons(rows, today, weekStart, vm.cycleDay) }
        Panel {
            Text("Compared with before", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("Same number of days in each period.", color = Muted, fontSize = 12.sp)
            compares.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.label, color = TextMain, fontSize = 13.sp)
                        Text("${fmtBytes(c.now)} vs ${fmtBytes(c.before)}", color = Muted, fontSize = 12.sp)
                    }
                    val pct = c.pct
                    when {
                        pct == null -> Text("No earlier data", color = Muted, fontSize = 12.sp)
                        pct > 0 -> Text("▲ $pct% more", color = MobileColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        pct < 0 -> Text("▼ ${-pct}% less", color = WifiColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        else -> Text("No change", color = Muted, fontSize = 13.sp)
                    }
                }
            }
        }
        if (vm.capGb > 0) {
            val monthStart = cycleStart(today, vm.cycleDay).toEpochDay()
            val monthMobile = rows.filter { it.network == NET_MOBILE && it.day >= monthStart }.sumOf { it.rx + it.tx }
            val cap = vm.capGb * 1_073_741_824L
            Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Mobile alert level", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("${fmtBytes(monthMobile)} / ${vm.capGb} GB", color = Muted, fontSize = 14.sp)
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (monthMobile.toFloat() / cap).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = MobileColor,
                    trackColor = Panel2,
                )
            }
        }
        Panel {
            Text("Last 7 days", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            SelectableChart(week, 90.dp, selDay) { selDay = it }
        }
        HourlyPanel(selDay?.let { week.getOrNull(it)?.date } ?: today, vm::hours)
        Panel {
            Text("Top apps today", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            AppList(topApps, null)
        }
    }
}

// ---------------------------------------------------------------- History

@Composable
fun HistoryScreen(vm: TrackerViewModel) {
    val rows by vm.totals.collectAsStateWithLifecycle()
    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    val today = LocalDate.now()
    val weekStart = if (vm.mondayStart) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
    val buckets = buildBuckets(rows, period, today, weekStart, vm.cycleDay)
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    val wifi = buckets.sumOf { it.wifi }
    val mobile = buckets.sumOf { it.mobile }

    ScreenColumn {
        Title("History")
        PeriodSelector(period) { period = it }
        Panel {
            Text("Shown in chart", color = Muted, fontSize = 13.sp)
            Text(fmtBytes(wifi + mobile), color = TextMain, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            SelectableChart(buckets, 130.dp, selected) { selected = it }
            Spacer(Modifier.height(12.dp))
            Legend(wifi, mobile)
        }
        val selDate = if (period == Period.DAY) selected?.let { buckets.getOrNull(it)?.date } else null
        if (selDate != null) HourlyPanel(selDate, vm::hours)
        TotalsPanel(rows, weekStart, vm.cycleDay)
    }
}

// ---------------------------------------------------------------- Apps

@Composable
fun AppsScreen(vm: TrackerViewModel) {
    val ctx = LocalContext.current
    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableIntStateOf(0) } // 0 all, 1 Wi-Fi, 2 mobile
    var query by rememberSaveable { mutableStateOf("") }
    var sortByName by rememberSaveable { mutableStateOf(false) }
    var hideSystem by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val weekStart = if (vm.mondayStart) DayOfWeek.MONDAY else DayOfWeek.SUNDAY

    val sel = selected
    if (sel != null) {
        BackHandler { selected = null }
        AppDetail(vm, sel, weekStart) { selected = null }
        return
    }

    val (from, to) = periodRange(period, offset, LocalDate.now(), weekStart, vm.cycleDay)
    val flow = remember(from, to) { vm.apps(from.toEpochDay(), to.toEpochDay()) }
    val data by flow.collectAsStateWithLifecycle(initialValue = emptyList<AppTotal>())
    val apps = remember(data, filter, query, sortByName, hideSystem) {
        val q = query.trim()
        buildAppRows(data, filter, ctx.packageManager)
            .filter { !hideSystem || !it.system }
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.pkg.contains(q, ignoreCase = true) }
            .let { list -> if (sortByName) list.sortedBy { it.name.lowercase() } else list }
            .take(200)
    }
    val wifi = apps.sumOf { it.wifi }
    val mobile = apps.sumOf { it.mobile }

    ScreenColumn {
        Title("Apps")
        PeriodSelector(period) { period = it; offset = 0 }
        PeriodNav(period, offset, weekStart, vm.cycleDay) { offset = it }
        Panel {
            Text("Apps shown", color = Muted, fontSize = 13.sp)
            Text(fmtBytes(wifi + mobile), color = TextMain, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Legend(wifi, mobile)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Wi-Fi", "Mobile").forEachIndexed { i, label ->
                FilterChip(
                    selected = filter == i,
                    onClick = { filter = i },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = WifiColor,
                        selectedLabelColor = Bg,
                        containerColor = Panel1,
                        labelColor = Muted,
                    ),
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Search apps", color = Muted) },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextMain,
                unfocusedTextColor = TextMain,
                focusedBorderColor = WifiColor,
                unfocusedBorderColor = Panel2,
                cursorColor = WifiColor,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Most data", "A–Z").forEachIndexed { i, label ->
                FilterChip(
                    selected = (i == 1) == sortByName,
                    onClick = { sortByName = i == 1 },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = WifiColor,
                        selectedLabelColor = Bg,
                        containerColor = Panel1,
                        labelColor = Muted,
                    ),
                )
            }
            FilterChip(
                selected = hideSystem,
                onClick = { hideSystem = !hideSystem },
                label = { Text("Hide system apps") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = WifiColor,
                    selectedLabelColor = Bg,
                    containerColor = Panel1,
                    labelColor = Muted,
                ),
            )
        }
        Panel { AppList(apps) { selected = it } }
        Text(
            "Tap an app for its full history. Per-app totals come from Android usage stats; live per-app speed isn't available on Android 10+.",
            color = Muted, fontSize = 12.sp,
        )
    }
}

@Composable
private fun AppDetail(vm: TrackerViewModel, pkg: String, weekStart: DayOfWeek, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val name = remember(pkg) { appLabel(ctx.packageManager, pkg) }
    val flow = remember(pkg) { vm.appDays(pkg) }
    val rows by flow.collectAsStateWithLifecycle(initialValue = emptyList<DayTotal>())
    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    val buckets = buildBuckets(rows, period, LocalDate.now(), weekStart, vm.cycleDay)
    var selected by remember(period) { mutableStateOf<Int?>(null) }
    val wifi = buckets.sumOf { it.wifi }
    val mobile = buckets.sumOf { it.mobile }

    ScreenColumn {
        TextButton(onClick = onBack) { Text("‹ Back to apps", color = WifiColor) }
        Title(name, pkg)
        val cycleFrom = cycleStart(LocalDate.now(), vm.cycleDay).toEpochDay()
        val cycleMobile = rows.filter { it.network == NET_MOBILE && it.day >= cycleFrom }.sumOf { it.rx + it.tx }
        var limitGb by remember(pkg) { mutableIntStateOf(vm.appLimitGb(pkg)) }
        val limitNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        fun changeLimit(v: Int) {
            limitGb = v.coerceIn(0, 500)
            vm.setAppLimitGb(pkg, limitGb)
            if (limitGb > 0 && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) limitNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Panel {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Monthly mobile data limit", color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { changeLimit(limitGb - 1) }) { Text("−") }
                Text(if (limitGb == 0) "Off" else "$limitGb GB", color = TextMain, modifier = Modifier.padding(horizontal = 10.dp))
                OutlinedButton(onClick = { changeLimit(limitGb + 1) }) { Text("+") }
            }
            if (limitGb > 0) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (cycleMobile.toFloat() / (limitGb * GB).toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = if (cycleMobile >= limitGb * GB) MobileColor else WifiColor,
                    trackColor = Panel2,
                )
                Spacer(Modifier.height(4.dp))
                Text("${fmtBytes(cycleMobile)} used this billing cycle", color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "You get a notification at 80% and again at 100% of the limit. Counts mobile data only.",
                color = Muted, fontSize = 12.sp,
            )
        }
        PeriodSelector(period) { period = it }
        Panel {
            Text("Shown in chart", color = Muted, fontSize = 13.sp)
            Text(fmtBytes(wifi + mobile), color = TextMain, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            SelectableChart(buckets, 130.dp, selected) { selected = it }
            Spacer(Modifier.height(12.dp))
            Legend(wifi, mobile)
        }
        val selDate = if (period == Period.DAY) selected?.let { buckets.getOrNull(it)?.date } else null
        if (selDate != null) HourlyPanel(selDate, { f, t -> vm.appHours(pkg, f, t) })
        TotalsPanel(rows, weekStart, vm.cycleDay)
    }
}

// ---------------------------------------------------------------- Live

private data class LiveRow(
    val pkg: String,
    val name: String,
    val down: Long,
    val up: Long,
    val session: Long,
    val net: String,
)

/** Which apps are using data right now, refreshed every second while this tab is open. */
@Composable
fun LiveScreen() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var rows by remember { mutableStateOf<List<LiveRow>>(emptyList()) }
    var totalDown by remember { mutableLongStateOf(0L) }
    var totalUp by remember { mutableLongStateOf(0L) }
    var queryMs by remember { mutableLongStateOf(0L) }

    var staleSecs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val collector = UsageCollector(ctx)
            val pm = ctx.packageManager
            // A short, fixed window keeps each query cheap. Start is 6 hours back so the current
            // 2-hour bucket is always counted in full.
            val start = System.currentTimeMillis() - 6 * 3_600_000L
            val names = HashMap<String, String>()
            val session = HashMap<String, Long>()
            val lastNet = HashMap<String, String>()
            val rate = HashMap<String, Pair<Double, Double>>()
            val changedAt = HashMap<String, Long>()
            var prev = collector.snapshot(start)
            var changeAt = System.nanoTime()
            var lastTick = changeAt
            var lastRx = TrafficStats.getTotalRxBytes()
            var lastTx = TrafficStats.getTotalTxBytes()
            while (true) {
                delay(1_000)
                val t0 = System.nanoTime()
                // Real-time totals come straight from the kernel counters, so they never lag.
                val rx = TrafficStats.getTotalRxBytes()
                val tx = TrafficStats.getTotalTxBytes()
                val dt = ((t0 - lastTick) / 1_000_000_000.0).coerceAtLeast(0.5)
                if (rx >= 0 && lastRx >= 0) totalDown = ((rx - lastRx) / dt).toLong().coerceAtLeast(0L)
                if (tx >= 0 && lastTx >= 0) totalUp = ((tx - lastTx) / dt).toLong().coerceAtLeast(0L)
                lastRx = rx
                lastTx = tx
                lastTick = t0

                val cur = collector.snapshot(start)
                val now = System.nanoTime()
                queryMs = (now - t0) / 1_000_000L

                // Android only publishes per-app numbers every so often (more often on busy
                // connections), so most ticks show no change. Apps are only re-rated when it does.
                val fresh = HashMap<String, LongArray>()
                for ((pkg, c) in cur) {
                    val p = prev[pkg] ?: LongArray(4)
                    val dRx = ((c[0] - p[0]) + (c[2] - p[2])).coerceAtLeast(0L)
                    val dTx = ((c[1] - p[1]) + (c[3] - p[3])).coerceAtLeast(0L)
                    if (dRx + dTx <= 0L) continue
                    val dWifi = ((c[0] - p[0]) + (c[1] - p[1])).coerceAtLeast(0L)
                    val dMob = ((c[2] - p[2]) + (c[3] - p[3])).coerceAtLeast(0L)
                    lastNet[pkg] = if (dWifi >= dMob) "Wi-Fi" else "Mobile"
                    fresh[pkg] = longArrayOf(dRx, dTx)
                }
                if (fresh.isNotEmpty()) {
                    val secs = ((now - changeAt) / 1_000_000_000.0).coerceIn(1.0, 1800.0)
                    rate.clear()
                    val stamp = System.currentTimeMillis()
                    for ((pkg, d) in fresh) {
                        session[pkg] = (session[pkg] ?: 0L) + d[0] + d[1]
                        rate[pkg] = Pair(d[0] / secs, d[1] / secs)
                        changedAt[pkg] = stamp
                    }
                    prev = cur
                    changeAt = now
                }
                staleSecs = (now - changeAt) / 1_000_000_000L

                val list = session.map { (pkg, total) ->
                    val r = rate[pkg]
                    val d = r?.first ?: 0.0
                    val u = r?.second ?: 0.0
                    LiveRow(
                        pkg, names.getOrPut(pkg) { appLabel(pm, pkg) },
                        if (d < 1024.0) 0L else d.toLong(),
                        if (u < 1024.0) 0L else u.toLong(),
                        total, lastNet[pkg] ?: "",
                    )
                }
                rows = list.sortedWith(
                    compareByDescending<LiveRow> { it.down + it.up }
                        .thenByDescending { changedAt[it.pkg] ?: 0L }
                        .thenByDescending { it.session }
                ).take(15)
            }
        }
    }

    ScreenColumn {
        Title("Live", "Updates every second")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel(Modifier.weight(1f)) {
                Text("Download", color = Muted, fontSize = 12.sp)
                Text(fmtSpeed(totalDown), color = WifiColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Panel(Modifier.weight(1f)) {
                Text("Upload", color = Muted, fontSize = 12.sp)
                Text(fmtSpeed(totalUp), color = MobileColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
        }
        Panel {
            Text("Apps using data", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (rows.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Nothing reported yet. Android updates per-app numbers every little while, so a quiet " +
                        "app can take a minute or two to appear.",
                    color = Muted, fontSize = 13.sp,
                )
            }
            rows.forEach { r ->
                val active = r.down + r.up > 0
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(40.dp).background(Panel2, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Text(r.name.take(1).uppercase(), color = WifiColor, fontWeight = FontWeight.Bold) }
                    Column(Modifier.weight(1f)) {
                        Text(r.name, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                        Text(
                            (if (r.net.isNotEmpty()) r.net + " · " else "") + "since opened " + fmtBytes(r.session),
                            color = Muted, fontSize = 11.sp,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("↓ " + fmtSpeed(r.down), color = if (active) WifiColor else Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("↑ " + fmtSpeed(r.up), color = if (active) MobileColor else Muted, fontSize = 13.sp)
                    }
                }
            }
        }
        Text(
            "Speed at the top is real-time. App rows come from Android's usage stats, which are " +
                "published in batches (last update ${staleSecs}s ago), so an app can show up a little late.",
            color = Muted, fontSize = 12.sp,
        )
    }
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(vm: TrackerViewModel) {
    val ctx = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.setLive(true)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(uri)
    }
    val alertPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.setAlerts(true)
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.saveBackupTo(uri)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restoreFrom(uri)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.chooseBackupFolder(uri)
    }
    ScreenColumn {
        Title("Settings")
        Panel {
            ToggleRow("Show live speed in status bar", vm.liveOn) { on ->
                if (!on) vm.setLive(false)
                else if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else vm.setLive(true)
            }
            Text(
                "Turn this off, or swipe the notification away, and the app keeps tracking your data history. " +
                    "Live speed still shows on the Today screen while the app is open.",
                color = Muted, fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            ToggleRow("Unusual usage alerts", vm.alertsOn) { on ->
                if (!on) vm.setAlerts(false)
                else if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) alertPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else vm.setAlerts(true)
            }
            Text(
                "Notifies you when an app uses at least 3x its usual daily data (and 200 MB or more on mobile). " +
                    "Needs about a week of saved history. Checked after each background sync.",
                color = Muted, fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            if (vm.alertsOn) {
                ToggleRow("Also alert on Wi-Fi (1 GB or more)", vm.alertWifi) { vm.updateAlertWifi(it) }
            }
            ToggleRow("Week starts on Monday", vm.mondayStart) { vm.setMonday(it) }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Monthly mobile alert level", color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.setCap(vm.capGb - 1) }) { Text("−") }
                Text(
                    if (vm.capGb == 0) "Off" else "${vm.capGb} GB",
                    color = TextMain,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
                OutlinedButton(onClick = { vm.setCap(vm.capGb + 1) }) { Text("+") }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Billing cycle starts on day", color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.updateCycleDay(vm.cycleDay - 1) }) { Text("−") }
                Text("${vm.cycleDay}", color = TextMain, modifier = Modifier.padding(horizontal = 10.dp))
                OutlinedButton(onClick = { vm.updateCycleDay(vm.cycleDay + 1) }) { Text("+") }
            }
            Text("Leave at 1 to use normal calendar months.", color = Muted, fontSize = 12.sp)
        }
        Panel {
            Text("Appearance", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            ToggleRow("Pure black background (AMOLED)", vm.amoled) { vm.updateAmoled(it) }
            Spacer(Modifier.height(4.dp))
            Text("Accent color", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentNames.forEachIndexed { i, label ->
                    FilterChip(
                        selected = vm.accent == i,
                        onClick = { vm.updateAccent(i) },
                        label = { Text(label) },
                        leadingIcon = { Box(Modifier.size(10.dp).background(accentColor(i), CircleShape)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Panel2,
                            selectedLabelColor = TextMain,
                            containerColor = Panel1,
                            labelColor = Muted,
                        ),
                    )
                }
            }
        }
        Panel {
            Text("Backup", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "Saves your full history every day at about 3 AM into a folder you choose, and keeps the newest 7 days. " +
                    "Nothing leaves the phone unless an app you use syncs that folder.",
                color = Muted, fontSize = 13.sp,
            )
            Spacer(Modifier.height(10.dp))
            if (vm.backupFolder == null) {
                Button(onClick = { folderLauncher.launch(null) }) { Text("Choose backup folder") }
            } else {
                Text("Folder: ${vm.backupFolderName}", color = TextMain, fontSize = 14.sp)
                Text(
                    if (vm.backupLastMs == 0L) "No backup yet"
                    else "Last backup: " + java.time.format.DateTimeFormatter.ofPattern("MMM d, h:mm a")
                        .format(java.time.Instant.ofEpochMilli(vm.backupLastMs).atZone(java.time.ZoneId.systemDefault())),
                    color = Muted, fontSize = 12.sp,
                )
                if (vm.backupMsg.isNotEmpty()) {
                    Text("Problem: ${vm.backupMsg}", color = MobileColor, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { folderLauncher.launch(null) }) { Text("Change folder") }
                    OutlinedButton(onClick = { vm.turnOffAutoBackup() }) { Text("Turn off") }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Manual", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !vm.busy, onClick = { saveLauncher.launch("datatracker-${LocalDate.now()}.json") }) { Text("Back up now") }
                OutlinedButton(enabled = !vm.busy, onClick = { restoreLauncher.launch(arrayOf("*/*")) }) { Text("Restore") }
            }
            vm.notice?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Muted, fontSize = 13.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text("Restore adds missing history and never lowers numbers you already have.", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { exportLauncher.launch("data-usage-${LocalDate.now()}.csv") }) { Text("Export CSV (for spreadsheets)") }
        }
        Panel {
            Text("Privacy", color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Text("No internet permission. Your usage history stays on this phone.", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
