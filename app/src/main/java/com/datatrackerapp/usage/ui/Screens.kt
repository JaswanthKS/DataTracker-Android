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
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import kotlinx.coroutines.delay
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
        NavItem("Today", Icons.Rounded.Home),
        NavItem("Live", Icons.Rounded.Speed),
        NavItem("History", Icons.Rounded.BarChart),
        NavItem("Apps", Icons.Rounded.Apps),
        NavItem("Settings", Icons.Rounded.Settings),
    )
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize().background(Bg)) {
        Crossfade(targetState = tab, modifier = Modifier.fillMaxSize().statusBarsPadding(), label = "tab") { t ->
            when {
                t == 4 -> SettingsScreen(vm)
                !granted -> PermissionGate()
                t == 0 -> TodayScreen(vm) { tab = 4 }
                t == 1 -> LiveScreen()
                t == 2 -> HistoryScreen(vm)
                else -> AppsScreen(vm)
            }
        }
        // Content fades out under the floating bar instead of being cut off by it.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(navBottom + NavBarHeight + NavBarMargin + 28.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Bg.copy(alpha = 0.85f), Bg))),
        )
        FloatingNavBar(items, tab, { tab = it }, Modifier.align(Alignment.BottomCenter))
    }
}

// ---------------------------------------------------------------- shared pieces

@Composable
private fun PermissionGate() {
    val ctx = LocalContext.current
    ScreenColumn {
        Title("Welcome", "One-time setup")
        HeroPanel {
            IconBadge(Icons.Rounded.DataUsage, WifiColor, 56.dp)
            Spacer(Modifier.height(16.dp))
            Text("Allow usage access", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Android only shares per-app data usage with apps you grant Usage access. " +
                    "This app has no internet permission, so your numbers never leave this phone.",
                color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
            )
            Spacer(Modifier.height(16.dp))
            listOf(
                "Tap Open settings below",
                "Pick Data Tracker in the list",
                "Turn on Permit usage access, then come back",
            ).forEachIndexed { i, step ->
                Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(24.dp).background(WifiColor.copy(alpha = 0.18f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text("${i + 1}", color = WifiColor, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(12.dp))
                    Text(step, color = TextMain, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = {
                    val i = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    try { ctx.startActivity(i) } catch (_: Exception) {
                        ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = CircleShape,
            ) { Text("Open settings", fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        }
    }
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
        CardHeader(
            "By hour",
            Icons.Rounded.Schedule,
            trailing = date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)),
        )
        Spacer(Modifier.height(14.dp))
        if (buckets.all { it.total == 0L }) {
            Text("No hourly detail saved for this day.", color = Muted, fontSize = 13.sp)
        } else {
            SelectableChart(buckets, 110.dp, sel) { sel = it }
        }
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
        CardHeader("Totals", Icons.Rounded.DataUsage)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Spacer(Modifier.weight(1.2f))
            Text("Wi-Fi", color = WifiColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            Text("Mobile", color = MobileColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            Text("Total", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
        periods.forEachIndexed { idx, (label, from) ->
            val w = rows.filter { it.day >= from && it.network == NET_WIFI }.sumOf { it.rx + it.tx }
            val m = rows.filter { it.day >= from && it.network == NET_MOBILE }.sumOf { it.rx + it.tx }
            HorizontalDivider(color = Outline, thickness = 1.dp)
            Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = if (idx == 0) TextMain else Muted, fontSize = 13.sp, modifier = Modifier.weight(1.2f))
                Text(fmtBytes(w), color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                Text(fmtBytes(m), color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                Text(fmtBytes(w + m), color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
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
    val maxTotal = (apps.maxOfOrNull { it.total } ?: 1L).coerceAtLeast(1L)
    if (apps.isEmpty()) {
        Text(
            "No usage recorded for this period.",
            color = Muted,
            fontSize = 14.sp,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }
    apps.forEach { a ->
        val rowMod = if (onClick != null) {
            Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { onClick(a.pkg) }
        } else Modifier
        Row(
            Modifier.fillMaxWidth().then(rowMod).padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon(a.pkg, a.name, 42.dp)
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        a.name,
                        color = TextMain,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(fmtBytes(a.total), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Panel2)) {
                    Row(Modifier.fillMaxWidth((a.total.toFloat() / maxTotal).coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape)) {
                        if (a.wifi > 0) Box(Modifier.weight(a.wifi.toFloat()).fillMaxHeight().background(WifiColor))
                        if (a.mobile > 0) Box(Modifier.weight(a.mobile.toFloat()).fillMaxHeight().background(MobileColor))
                    }
                }
                Spacer(Modifier.height(5.dp))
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
    val yesterday = rows.filter { it.day == today.toEpochDay() - 1 }.sumOf { it.rx + it.tx }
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
        Title("Today", today.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)))
        if (nudge != null) {
            Panel {
                CardHeader("Back up your history", Icons.Rounded.NotificationsActive)
                Spacer(Modifier.height(6.dp))
                Text(nudge, color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenSettings) { Text("Open Settings") }
                    OutlinedButton(onClick = { vm.snoozeBackupNudge() }) { Text("Later") }
                }
            }
        }
        HeroPanel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Data used today", color = Muted, fontSize = 13.sp)
                    Text(
                        fmtBytes(wifi + mobile),
                        color = TextMain,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1).sp,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text("Yesterday ${fmtBytes(yesterday)}", color = Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.width(12.dp))
                UsageRing(wifi, mobile, Modifier.size(96.dp))
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SplitTile(Icons.Rounded.Wifi, "Wi-Fi", wifi, WifiColor, Modifier.weight(1f))
                SplitTile(Icons.Rounded.SignalCellularAlt, "Mobile", mobile, MobileColor, Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(Icons.Rounded.ArrowDownward, "Download", fmtSpeed(speed.first), WifiColor, Modifier.weight(1f))
            StatTile(Icons.Rounded.ArrowUpward, "Upload", fmtSpeed(speed.second), MobileColor, Modifier.weight(1f))
        }
        if (vm.capGb > 0) {
            val monthStart = cycleStart(today, vm.cycleDay).toEpochDay()
            val monthMobile = rows.filter { it.network == NET_MOBILE && it.day >= monthStart }.sumOf { it.rx + it.tx }
            val cap = vm.capGb * 1_073_741_824L
            Panel {
                CardHeader(
                    "Mobile alert level",
                    Icons.Rounded.NotificationsActive,
                    trailing = "${fmtBytes(monthMobile)} / ${vm.capGb} GB",
                    tint = MobileColor,
                )
                Spacer(Modifier.height(14.dp))
                Meter(monthMobile.toFloat() / cap, MobileColor)
            }
        }
        Panel {
            CardHeader("Last 7 days", Icons.Rounded.BarChart)
            Spacer(Modifier.height(14.dp))
            SelectableChart(week, 100.dp, selDay) { selDay = it }
        }
        HourlyPanel(selDay?.let { week.getOrNull(it)?.date } ?: today, vm::hours)
        TotalsPanel(rows, weekStart, vm.cycleDay)
        val forecast = remember(rows, vm.cycleDay) { forecastCycle(rows, today, vm.cycleDay) }
        if (forecast != null) {
            Panel {
                CardHeader("Forecast for this cycle", Icons.Rounded.DataUsage)
                Spacer(Modifier.height(8.dp))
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
            CardHeader("Compared with before", Icons.Rounded.BarChart)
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
        Panel {
            CardHeader("Top apps today", Icons.Rounded.Apps)
            Spacer(Modifier.height(6.dp))
            AppList(topApps, null)
        }
    }
}

/** Wi-Fi or mobile share inside the Today headline card. */
@Composable
private fun SplitTile(icon: ImageVector, label: String, bytes: Long, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(Bg.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, color, 34.dp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, color = Muted, fontSize = 12.sp)
            Text(fmtBytes(bytes), color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
        Title("History", "Saved on this phone")
        PeriodSelector(period) { period = it }
        HeroPanel {
            Text("Shown in chart", color = Muted, fontSize = 13.sp)
            Text(
                fmtBytes(wifi + mobile),
                color = TextMain,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
            )
            Spacer(Modifier.height(6.dp))
            Legend(wifi, mobile)
            Spacer(Modifier.height(18.dp))
            SelectableChart(buckets, 140.dp, selected) { selected = it }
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
        Title("Apps", if (apps.size == 1) "1 app" else "${apps.size} apps")
        PeriodSelector(period) { period = it; offset = 0 }
        PeriodNav(period, offset, weekStart, vm.cycleDay) { offset = it }
        HeroPanel {
            Text("Apps shown", color = Muted, fontSize = 13.sp)
            Text(
                fmtBytes(wifi + mobile),
                color = TextMain,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
            )
            Spacer(Modifier.height(8.dp))
            Legend(wifi, mobile)
        }
        Segmented(listOf("All", "Wi-Fi", "Mobile"), filter) { filter = it }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Search apps", color = Muted) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                    }
                }
            } else null,
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextMain,
                unfocusedTextColor = TextMain,
                focusedContainerColor = Panel1,
                unfocusedContainerColor = Panel1,
                focusedBorderColor = WifiColor,
                unfocusedBorderColor = Outline,
                cursorColor = WifiColor,
                focusedLeadingIconColor = WifiColor,
                unfocusedLeadingIconColor = Muted,
                focusedTrailingIconColor = Muted,
                unfocusedTrailingIconColor = Muted,
            ),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill("Most data", !sortByName) { sortByName = false }
            Pill("A–Z", sortByName) { sortByName = true }
            Pill("Hide system apps", hideSystem, role = Role.Checkbox) { hideSystem = !hideSystem }
        }
        Panel(padding = 12.dp) { AppList(apps) { selected = it } }
        Text(
            "Tap an app for its full history. Per-app totals come from Android usage stats; live per-app speed isn't available on Android 10+.",
            color = Muted, fontSize = 12.sp, lineHeight = 17.sp,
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
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back to apps", onClick = onBack)
            Spacer(Modifier.width(14.dp))
            AppIcon(pkg, name, 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    color = TextMain,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(pkg, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.NotificationsActive, MobileColor, 30.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Monthly mobile limit", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("Counts mobile data only", color = Muted, fontSize = 12.sp)
                }
                Stepper(if (limitGb == 0) "Off" else "$limitGb GB", { changeLimit(limitGb - 1) }, { changeLimit(limitGb + 1) })
            }
            if (limitGb > 0) {
                Spacer(Modifier.height(14.dp))
                val over = cycleMobile >= limitGb * GB
                Meter(cycleMobile.toFloat() / (limitGb * GB).toFloat(), if (over) MobileColor else WifiColor)
                Spacer(Modifier.height(6.dp))
                Text("${fmtBytes(cycleMobile)} used this billing cycle", color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "You get a notification at 80% and again at 100% of the limit.",
                color = Muted, fontSize = 12.sp,
            )
        }
        PeriodSelector(period) { period = it }
        HeroPanel {
            Text("Shown in chart", color = Muted, fontSize = 13.sp)
            Text(
                fmtBytes(wifi + mobile),
                color = TextMain,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
            )
            Spacer(Modifier.height(6.dp))
            Legend(wifi, mobile)
            Spacer(Modifier.height(18.dp))
            SelectableChart(buckets, 140.dp, selected) { selected = it }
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
        Title("Live", "Updates every second") { LiveBadge() }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(Icons.Rounded.ArrowDownward, "Download", fmtSpeed(totalDown), WifiColor, Modifier.weight(1f), valueColor = WifiColor)
            StatTile(Icons.Rounded.ArrowUpward, "Upload", fmtSpeed(totalUp), MobileColor, Modifier.weight(1f), valueColor = MobileColor)
        }
        Panel(padding = 14.dp) {
            Box(Modifier.padding(4.dp)) { CardHeader("Apps using data", Icons.Rounded.Apps) }
            if (rows.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Nothing reported yet. Android updates per-app numbers every little while, so a quiet " +
                        "app can take a minute or two to appear.",
                    color = Muted, fontSize = 13.sp, lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            rows.forEach { r ->
                val active = r.down + r.up > 0
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (active) WifiColor.copy(alpha = 0.07f) else Color.Transparent)
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppIcon(r.pkg, r.name, 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            r.name,
                            color = TextMain,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            (if (r.net.isNotEmpty()) r.net + " · " else "") + "since opened " + fmtBytes(r.session),
                            color = Muted, fontSize = 11.sp, maxLines = 1,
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
            color = Muted, fontSize = 12.sp, lineHeight = 17.sp,
        )
    }
}

/** Pulsing "LIVE" tag next to the Live title. */
@Composable
private fun LiveBadge() {
    val pulse = rememberInfiniteTransition(label = "live")
    val glow by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "liveGlow",
    )
    Row(
        Modifier
            .clip(CircleShape)
            .background(WifiColor.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .graphicsLayer { alpha = glow }
                .background(WifiColor, CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text("LIVE", color = WifiColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}
