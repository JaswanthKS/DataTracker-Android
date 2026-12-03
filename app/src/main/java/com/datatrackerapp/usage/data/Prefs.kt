package com.datatrackerapp.usage.data

import android.content.Context

/** Tiny settings store. Everything stays on the device. */
object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    fun liveOn(c: Context) = sp(c).getBoolean("live", false)
    fun setLiveOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("live", v).apply()

    fun capGb(c: Context) = sp(c).getInt("cap_gb", 0)
    fun setCapGb(c: Context, v: Int) = sp(c).edit().putInt("cap_gb", v).apply()

    fun mondayStart(c: Context) = sp(c).getBoolean("monday", true)
    fun setMondayStart(c: Context, v: Boolean) = sp(c).edit().putBoolean("monday", v).apply()

    fun cycleDay(c: Context) = sp(c).getInt("cycle_day", 1)
    fun setCycleDay(c: Context, v: Int) = sp(c).edit().putInt("cycle_day", v).apply()

    fun amoled(c: Context) = sp(c).getBoolean("amoled", false)
    fun setAmoled(c: Context, v: Boolean) = sp(c).edit().putBoolean("amoled", v).apply()
    fun accent(c: Context) = sp(c).getInt("accent", 0)
    fun setAccent(c: Context, v: Int) = sp(c).edit().putInt("accent", v).apply()

    /** Monthly mobile-data limit for one app, in bytes. 0 = no limit. */
    fun appLimit(c: Context, pkg: String) = sp(c).getLong("limit_$pkg", 0L)
    fun setAppLimit(c: Context, pkg: String, bytes: Long) {
        // Changing a limit starts the 80% / 100% warnings over for that app.
        val e = sp(c).edit().remove("limit_seen_$pkg")
        if (bytes <= 0L) e.remove("limit_$pkg") else e.putLong("limit_$pkg", bytes)
        e.apply()
    }
    /** Every app that has a limit, with its limit in bytes. */
    fun appLimits(c: Context): Map<String, Long> = sp(c).all
        .filter { it.key.startsWith("limit_") && !it.key.startsWith("limit_seen_") && it.value is Long }
        .mapKeys { it.key.removePrefix("limit_") }
        .mapValues { it.value as Long }
    /** Highest warning already sent for this app in the billing cycle that starts on [cycleStart]: 0, 80 or 100. */
    fun limitLevelSent(c: Context, pkg: String, cycleStart: Long): Int {
        val v = sp(c).getString("limit_seen_$pkg", null) ?: return 0
        val parts = v.split(":")
        return if (parts.size == 2 && parts[0].toLongOrNull() == cycleStart) parts[1].toIntOrNull() ?: 0 else 0
    }
    fun setLimitLevelSent(c: Context, pkg: String, cycleStart: Long, level: Int) =
        sp(c).edit().putString("limit_seen_$pkg", "$cycleStart:$level").apply()

    fun alertsOn(c: Context) = sp(c).getBoolean("alerts_on", false)
    fun setAlertsOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("alerts_on", v).apply()
    fun alertWifi(c: Context) = sp(c).getBoolean("alert_wifi", false)
    fun setAlertWifi(c: Context, v: Boolean) = sp(c).edit().putBoolean("alert_wifi", v).apply()

    /** Remembers which app/network already got an alert today. Returns false if it was already alerted. */
    fun markAlerted(c: Context, day: Long, key: String): Boolean {
        val p = sp(c)
        val keys = if (p.getLong("alert_day", -1L) == day) {
            (p.getStringSet("alert_keys", emptySet()) ?: emptySet()).toMutableSet()
        } else mutableSetOf()
        if (!keys.add(key)) return false
        p.edit().putLong("alert_day", day).putStringSet("alert_keys", keys).apply()
        return true
    }

    fun backupFolder(c: Context): String? = sp(c).getString("backup_folder", null)
    fun backupFolderName(c: Context): String = sp(c).getString("backup_folder_name", "") ?: ""
    fun setBackupFolder(c: Context, uri: String?, name: String) =
        sp(c).edit().putString("backup_folder", uri).putString("backup_folder_name", name).apply()

    fun backupLastMs(c: Context) = sp(c).getLong("backup_last", 0L)
    fun backupMsg(c: Context): String = sp(c).getString("backup_msg", "") ?: ""
    fun setBackupResult(c: Context, ms: Long, msg: String) =
        sp(c).edit().putLong("backup_last", ms).putString("backup_msg", msg).apply()

    /** The "set up a backup" reminder stays hidden until this time (epoch ms). */
    fun nudgeSnoozeUntil(c: Context) = sp(c).getLong("nudge_snooze", 0L)
    fun setNudgeSnoozeUntil(c: Context, v: Long) = sp(c).edit().putLong("nudge_snooze", v).apply()

    fun lastSyncDay(c: Context) = sp(c).getLong("last_sync_day", -1L)
    fun setLastSyncDay(c: Context, v: Long) = sp(c).edit().putLong("last_sync_day", v).apply()

    fun hourlyDone(c: Context) = sp(c).getBoolean("hourly_v2", false)
    fun setHourlyDone(c: Context) = sp(c).edit().putBoolean("hourly_v2", true).apply()

    // Hourly recorder state. Everything stays on the device.
    fun ownSince(c: Context) = sp(c).getLong("own_since", -1L)
    fun setOwnSince(c: Context, v: Long) = sp(c).edit().putLong("own_since", v).apply()
    fun tickMs(c: Context) = sp(c).getLong("tick_ms", -1L)
    fun tickCounters(c: Context): LongArray =
        longArrayOf(sp(c).getLong("tick_tr", -1L), sp(c).getLong("tick_tt", -1L), sp(c).getLong("tick_mr", -1L), sp(c).getLong("tick_mt", -1L))
    fun tickDay(c: Context) = sp(c).getLong("tick_day", -1L)
    fun tickApps(c: Context): String = sp(c).getString("tick_apps", "") ?: ""
    fun saveTick(c: Context, ms: Long, counters: LongArray, day: Long, apps: String) = sp(c).edit()
        .putLong("tick_ms", ms).putLong("tick_tr", counters[0]).putLong("tick_tt", counters[1])
        .putLong("tick_mr", counters[2]).putLong("tick_mt", counters[3])
        .putLong("tick_day", day).putString("tick_apps", apps).apply()
}
