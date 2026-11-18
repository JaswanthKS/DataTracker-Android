package com.datatrackerapp.usage

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.datatrackerapp.usage.data.Backup
import com.datatrackerapp.usage.data.HourlyWorker
import com.datatrackerapp.usage.data.Prefs
import com.datatrackerapp.usage.usage.SyncWorker
import java.util.concurrent.TimeUnit

class TrackerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Copy usage into our own database every few hours. Cheap, battery-friendly,
        // and survives reboots.
        val request = PeriodicWorkRequestBuilder<SyncWorker>(3, TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "usage-sync", ExistingPeriodicWorkPolicy.KEEP, request
        )
        // Read the running totals once an hour so the hour-by-hour chart is exact.
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "hourly-tick", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<HourlyWorker>(1, TimeUnit.HOURS).build()
        )
        // Also take a reading each time the app starts, so a fresh install begins right away.
        WorkManager.getInstance(this).enqueueUniqueWork(
            "hourly-tick-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<HourlyWorker>().build()
        )
        if (Prefs.backupFolder(this) != null) Backup.schedule(this, replace = false)
    }
}
