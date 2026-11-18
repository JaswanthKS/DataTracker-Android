package com.datatrackerapp.usage

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.datatrackerapp.usage.data.Backup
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
        if (Prefs.backupFolder(this) != null) Backup.schedule(this, replace = false)
    }
}
