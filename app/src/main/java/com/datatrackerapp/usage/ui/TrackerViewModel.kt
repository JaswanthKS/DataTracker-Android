package com.datatrackerapp.usage.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.datatrackerapp.usage.data.AppDb
import com.datatrackerapp.usage.data.AppTotal
import com.datatrackerapp.usage.data.AppLimits
import com.datatrackerapp.usage.data.Backup
import com.datatrackerapp.usage.data.GB
import com.datatrackerapp.usage.widget.UsageWidget
import com.datatrackerapp.usage.data.DayTotal
import com.datatrackerapp.usage.data.HourTotal
import com.datatrackerapp.usage.data.Prefs
import com.datatrackerapp.usage.service.LiveSpeedService
import com.datatrackerapp.usage.usage.Sync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.documentfile.provider.DocumentFile
import java.time.LocalDate

class TrackerViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDb.get(app).usageDao()

    /** Device-wide daily totals (Wi-Fi and mobile) for all saved history. */
    val totals: StateFlow<List<DayTotal>> = dao.totalsSince(0)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Per-app totals between two epoch days (inclusive). */
    fun apps(from: Long, to: Long): Flow<List<AppTotal>> = dao.appsBetween(from, to)

    /** Daily Wi-Fi/mobile rows for one app. */
    fun appDays(pkg: String): Flow<List<DayTotal>> = dao.appDays(pkg)

    /** Hourly device totals for [from, to) epoch hours. */
    fun hours(from: Long, to: Long): Flow<List<HourTotal>> = dao.hoursBetween(from, to)

    /** Hourly rows for one app. */
    fun appHours(pkg: String, from: Long, to: Long): Flow<List<HourTotal>> = dao.appHoursBetween(pkg, from, to)

    var capGb by mutableIntStateOf(Prefs.capGb(app)); private set // 0 = no limit
    var cycleDay by mutableIntStateOf(Prefs.cycleDay(app)); private set // 1 = calendar months
    var mondayStart by mutableStateOf(Prefs.mondayStart(app)); private set
    var liveOn by mutableStateOf(Prefs.liveOn(app)); private set
    var alertsOn by mutableStateOf(Prefs.alertsOn(app)); private set
    var alertWifi by mutableStateOf(Prefs.alertWifi(app)); private set
    var amoled by mutableStateOf(Prefs.amoled(app)); private set
    var accent by mutableIntStateOf(Prefs.accent(app)); private set

    var backupFolder by mutableStateOf(Prefs.backupFolder(app)); private set
    var backupFolderName by mutableStateOf(Prefs.backupFolderName(app)); private set
    var backupLastMs by mutableLongStateOf(Prefs.backupLastMs(app)); private set
    var backupMsg by mutableStateOf(Prefs.backupMsg(app)); private set
    var nudgeSnoozeUntil by mutableLongStateOf(Prefs.nudgeSnoozeUntil(app)); private set
    var busy by mutableStateOf(false); private set
    var notice by mutableStateOf<String?>(null); private set
    /** A restore brought back limits or alerts, which need Android's notification permission on a new phone. */
    var askNotifications by mutableStateOf(false); private set
    fun askedNotifications() { askNotifications = false }

    init {
        // If the phone was off at backup time, catch up now.
        viewModelScope.launch(Dispatchers.IO) {
            Backup.catchUp(getApplication())
            refreshPrefs()
        }
    }

    /** Re-reads settings that can change behind the screen's back (notification swipe, backups, restore). */
    fun refreshPrefs() {
        val app = getApplication<Application>()
        liveOn = Prefs.liveOn(app)
        capGb = Prefs.capGb(app)
        cycleDay = Prefs.cycleDay(app)
        mondayStart = Prefs.mondayStart(app)
        alertsOn = Prefs.alertsOn(app)
        alertWifi = Prefs.alertWifi(app)
        amoled = Prefs.amoled(app)
        accent = Prefs.accent(app)
        backupFolder = Prefs.backupFolder(app)
        backupFolderName = Prefs.backupFolderName(app)
        backupLastMs = Prefs.backupLastMs(app)
        backupMsg = Prefs.backupMsg(app)
    }

    /** One-off backup to a file the user picked. */
    fun saveBackupTo(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            busy = true
            notice = try {
                val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                    ?: throw IllegalStateException("Couldn't open the file.")
                out.use { Backup.write(getApplication(), it) }
                "Backup saved."
            } catch (e: Exception) {
                "Backup failed: ${e.message}"
            }
            busy = false
        }
    }

    /** Merges a backup file into the saved history. Never lowers existing numbers. */
    fun restoreFrom(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            busy = true
            notice = try {
                val input = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Couldn't open the file.")
                val n = input.use { Backup.restore(getApplication(), it) }
                refreshPrefs()
                applyTheme(amoled, accent)
                UsageWidget.refreshAsync(getApplication())
                askNotifications = alertsOn || Prefs.appLimits(getApplication()).isNotEmpty()
                if (n == 0) "Restore done. Everything in that file was already here." else "Restored $n rows and your settings."
            } catch (e: Backup.BadBackup) {
                e.message
            } catch (e: Exception) {
                "Restore failed: ${e.message}"
            }
            busy = false
        }
    }

    /** Picks the folder for the daily automatic backup and makes the first backup right away. */
    fun chooseBackupFolder(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            busy = true
            try {
                app.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                val old = Prefs.backupFolder(app)
                if (old != null && old != uri.toString()) releaseFolder(Uri.parse(old))
                val name = DocumentFile.fromTreeUri(app, uri)?.name ?: "Selected folder"
                Prefs.setBackupFolder(app, uri.toString(), name)
                Backup.schedule(app, replace = true)
                Backup.runAuto(app)
                refreshPrefs()
                notice = if (Prefs.backupMsg(app).isEmpty()) "First backup saved. Next one runs around 3 AM." else null
            } catch (e: Exception) {
                notice = "Couldn't use that folder: ${e.message}"
            }
            busy = false
        }
    }

    fun turnOffAutoBackup() {
        val app = getApplication<Application>()
        Prefs.backupFolder(app)?.let { releaseFolder(Uri.parse(it)) }
        Prefs.setBackupFolder(app, null, "")
        Prefs.setBackupResult(app, 0L, "")
        Backup.cancel(app)
        notice = "Automatic backup is off. Existing backup files were left in the folder."
        refreshPrefs()
    }

    private fun releaseFolder(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.releasePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (_: Exception) {}
    }

    fun syncNow() {
        viewModelScope.launch(Dispatchers.IO) { Sync.run(getApplication()) }
    }

    fun setCap(gb: Int) {
        capGb = gb.coerceIn(0, 500)
        Prefs.setCapGb(getApplication(), capGb)
    }

    fun updateCycleDay(day: Int) {
        cycleDay = day.coerceIn(1, 28)
        Prefs.setCycleDay(getApplication(), cycleDay)
    }

    fun setAlerts(v: Boolean) {
        alertsOn = v
        Prefs.setAlertsOn(getApplication(), v)
    }

    fun updateAlertWifi(v: Boolean) {
        alertWifi = v
        Prefs.setAlertWifi(getApplication(), v)
    }

    /** Hides the backup reminder for 3 days. */
    fun snoozeBackupNudge() {
        nudgeSnoozeUntil = System.currentTimeMillis() + 3L * 24 * 3_600_000
        Prefs.setNudgeSnoozeUntil(getApplication(), nudgeSnoozeUntil)
    }

    fun updateAmoled(v: Boolean) {
        amoled = v
        Prefs.setAmoled(getApplication(), v)
        applyTheme(amoled, accent)
        UsageWidget.refreshAsync(getApplication())
    }

    fun updateAccent(i: Int) {
        accent = i
        Prefs.setAccent(getApplication(), i)
        applyTheme(amoled, accent)
        UsageWidget.refreshAsync(getApplication())
    }

    /** Monthly mobile-data limit for one app in whole GB. 0 = off. */
    fun appLimitGb(pkg: String): Int = (Prefs.appLimit(getApplication(), pkg) / GB).toInt()

    fun setAppLimitGb(pkg: String, gb: Int) {
        Prefs.setAppLimit(getApplication(), pkg, gb.coerceIn(0, 500) * GB)
        viewModelScope.launch(Dispatchers.IO) { AppLimits.check(getApplication()) }
    }

    fun setMonday(v: Boolean) {
        mondayStart = v
        Prefs.setMondayStart(getApplication(), v)
    }

    fun setLive(v: Boolean) {
        liveOn = v
        Prefs.setLiveOn(getApplication(), v)
        if (v) LiveSpeedService.start(getApplication()) else LiveSpeedService.stop(getApplication())
    }

    /** Writes every saved row to a CSV file the user picked. No network involved. */
    fun exportCsv(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val rows = dao.all()
            getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
                w.write("date,network,package,rx_bytes,tx_bytes\n")
                for (r in rows) {
                    val net = if (r.network == 0) "wifi" else "mobile"
                    w.write("${LocalDate.ofEpochDay(r.day)},$net,${r.pkg},${r.rx},${r.tx}\n")
                }
            }
        }
    }
}
