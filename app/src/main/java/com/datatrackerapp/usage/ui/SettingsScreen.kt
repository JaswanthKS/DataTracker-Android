package com.datatrackerapp.usage.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    fun needsNotifPermission() = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    val restoredPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(vm.askNotifications) {
        if (!vm.askNotifications) return@LaunchedEffect
        vm.askedNotifications()
        if (needsNotifPermission()) restoredPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    @Suppress("DEPRECATION")
    val version = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
    }

    ScreenColumn {
        Title("Settings")

        // App card
        HeroPanel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(ctx.packageName, "Data Tracker", 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Data Tracker", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (version.isEmpty()) "Private · on-device" else "Version $version · on-device",
                        color = Muted, fontSize = 13.sp,
                    )
                }
            }
        }

        SettingsSection("Notifications") {
            SettingSwitch(
                Icons.Rounded.Speed,
                "Live speed in status bar",
                "Swipe the notification away and tracking keeps going. Speed still shows on Today while the app is open.",
                vm.liveOn,
            ) { on ->
                if (!on) vm.setLive(false)
                else if (needsNotifPermission()) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else vm.setLive(true)
            }
            RowDivider()
            SettingSwitch(
                Icons.Rounded.NotificationsActive,
                "Unusual usage alerts",
                "When an app uses at least 3x its usual daily data (and 200 MB or more on mobile). Needs about a week of history.",
                vm.alertsOn,
            ) { on ->
                if (!on) vm.setAlerts(false)
                else if (needsNotifPermission()) alertPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else vm.setAlerts(true)
            }
            if (vm.alertsOn) {
                RowDivider()
                SettingSwitch(Icons.Rounded.Wifi, "Also alert on Wi-Fi", "Only when it's 1 GB or more", vm.alertWifi) {
                    vm.updateAlertWifi(it)
                }
            }
        }

        SettingsSection("Usage & billing") {
            SettingSwitch(Icons.Rounded.Today, "Week starts on Monday", "Off means weeks start on Sunday", vm.mondayStart) {
                vm.setMonday(it)
            }
            RowDivider()
            SettingRow(
                Icons.Rounded.SignalCellularAlt,
                "Mobile alert level",
                "Monthly. Shows a progress bar on Today",
                tint = MobileColor,
            ) {
                Stepper(if (vm.capGb == 0) "Off" else "${vm.capGb} GB", { vm.setCap(vm.capGb - 1) }, { vm.setCap(vm.capGb + 1) })
            }
            RowDivider()
            SettingRow(
                Icons.Rounded.Event,
                "Billing cycle start",
                "Day of the month. Leave at 1 for calendar months",
            ) {
                Stepper("${vm.cycleDay}", { vm.updateCycleDay(vm.cycleDay - 1) }, { vm.updateCycleDay(vm.cycleDay + 1) })
            }
        }

        SettingsSection("Appearance") {
            SettingSwitch(Icons.Rounded.DarkMode, "Pure black background", "Saves battery on OLED screens", vm.amoled) {
                vm.updateAmoled(it)
            }
            RowDivider()
            SettingRow(Icons.Rounded.Palette, "Accent color", AccentNames.getOrElse(vm.accent) { AccentNames[0] })
            Row(
                Modifier.fillMaxWidth().padding(start = 64.dp, end = 12.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AccentNames.forEachIndexed { i, label ->
                    AccentSwatch(label, accentColor(i), vm.accent == i) { vm.updateAccent(i) }
                }
            }
        }

        SettingsSection("Backup & restore") {
            if (vm.backupFolder == null) {
                SettingRow(
                    Icons.Rounded.Backup,
                    "Daily automatic backup",
                    "Off. Saves your history around 3 AM to a folder you pick and keeps the newest 7.",
                    rowModifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button) { folderLauncher.launch(null) },
                ) {
                    Text("Set up", color = WifiColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                val last = if (vm.backupLastMs == 0L) "No backup yet"
                else "Last backup " + DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)
                    .format(Instant.ofEpochMilli(vm.backupLastMs).atZone(ZoneId.systemDefault()))
                SettingRow(
                    Icons.Rounded.Backup,
                    "Daily automatic backup",
                    "On · ${vm.backupFolderName}\n$last",
                ) {
                    Box(Modifier.size(10.dp).background(if (vm.backupMsg.isEmpty()) WifiColor else MobileColor, CircleShape))
                }
                if (vm.backupMsg.isNotEmpty()) {
                    Text(
                        "Problem: ${vm.backupMsg}",
                        color = MobileColor,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 64.dp, end = 12.dp, bottom = 8.dp),
                    )
                }
                Row(
                    Modifier.padding(start = 64.dp, end = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SmallButton("Change folder") { folderLauncher.launch(null) }
                    SmallButton("Turn off") { vm.turnOffAutoBackup() }
                }
            }
            RowDivider()
            SettingAction(Icons.Rounded.Save, "Back up now", "Save a backup file anywhere you like", enabled = !vm.busy) {
                saveLauncher.launch("datatracker-${LocalDate.now()}.json")
            }
            RowDivider()
            SettingAction(Icons.Rounded.Restore, "Restore", "Adds missing history and your settings. Never lowers numbers you already have", enabled = !vm.busy) {
                restoreLauncher.launch(arrayOf("*/*"))
            }
            RowDivider()
            SettingAction(Icons.Rounded.TableChart, "Export CSV", "Every saved day, for spreadsheets") {
                exportLauncher.launch("data-usage-${LocalDate.now()}.csv")
            }
            vm.notice?.let {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                        .background(WifiColor.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = WifiColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(it, color = TextMain, fontSize = 13.sp)
                }
            }
        }

        SettingsSection("Privacy") {
            SettingRow(Icons.Rounded.Shield, "No internet permission", "Your usage history never leaves this phone.")
        }
    }
}

// ---------------------------------------------------------------- settings pieces

/** Small accent label above a card that groups related settings. */
@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            title.uppercase(Locale.US),
            color = WifiColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 8.dp),
        )
        Panel(padding = 4.dp, content = content)
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(color = Outline, thickness = 1.dp, modifier = Modifier.padding(start = 64.dp, end = 12.dp))
}

/** Icon, title, optional description, and whatever control goes on the right. */
@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    tint: Color = WifiColor,
    enabled: Boolean = true,
    rowModifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(rowModifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, if (enabled) tint else Muted, 38.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) TextMain else Muted, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** A setting row that toggles when tapped anywhere. */
@Composable
private fun SettingSwitch(icon: ImageVector, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    SettingRow(
        icon,
        title,
        subtitle,
        rowModifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Switch(checked = checked, onCheckedChange = null, colors = switchColors())
    }
}

/** A setting row that runs an action, with a chevron on the right. */
@Composable
private fun SettingAction(icon: ImageVector, title: String, subtitle: String?, enabled: Boolean = true, onClick: () -> Unit) {
    SettingRow(
        icon,
        title,
        subtitle,
        enabled = enabled,
        rowModifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = Muted,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, Panel2),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        modifier = Modifier.height(36.dp),
    ) { Text(label, color = TextMain, fontSize = 13.sp) }
}

/** Round colour swatch with a ring and check mark when selected. */
@Composable
private fun AccentSwatch(label: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(44.dp)
                .then(if (selected) Modifier.border(2.dp, color, CircleShape) else Modifier)
                .padding(4.dp)
                .clip(CircleShape)
                .background(color)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = "$label accent" },
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(0xFF0B1211), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, color = if (selected) TextMain else Muted, fontSize = 11.sp)
    }
}
