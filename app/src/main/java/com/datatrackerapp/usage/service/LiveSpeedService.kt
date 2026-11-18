package com.datatrackerapp.usage.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.net.TrafficStats
import android.os.IBinder
import android.os.PowerManager
import com.datatrackerapp.usage.data.Prefs
import com.datatrackerapp.usage.ui.fmtSpeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/** Latest measured speed in bytes per second, shared with the UI. */
object LiveSpeed {
    val flow = MutableStateFlow(Pair(0L, 0L)) // down, up
}

class LiveSpeedService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The user swiped the notification away: stop live speed, keep history tracking untouched.
        if (intent?.action == ACTION_DISMISSED) {
            Prefs.setLiveOn(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Live speed", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(
            ID, build("Measuring…", 0L), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
        if (job == null) job = scope.launch { loop(nm) }
        return START_STICKY
    }

    private suspend fun loop(nm: NotificationManager) {
        val power = getSystemService(PowerManager::class.java)
        var lastRx = -1L
        var lastTx = -1L
        var lastAt = 0L
        while (scope.isActive) {
            // Screen off: stop polling to save battery, and drop the baseline so we don't
            // report one giant average when the screen comes back on.
            if (!power.isInteractive) {
                lastRx = -1L
                delay(5_000)
                continue
            }
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            val now = System.nanoTime()
            // Counters reset on reboot; a lower reading just restarts the baseline.
            if (lastRx >= 0 && rx >= lastRx && tx >= lastTx) {
                val secs = (now - lastAt) / 1_000_000_000.0
                val down = ((rx - lastRx) / secs).toLong()
                val up = ((tx - lastTx) / secs).toLong()
                LiveSpeed.flow.value = Pair(down, up)
                nm.notify(ID, build("↓ ${fmtSpeed(down)}   ↑ ${fmtSpeed(up)}", down))
            }
            lastRx = rx
            lastTx = tx
            lastAt = now
            delay(1_000)
        }
    }

    private fun build(text: String, down: Long): Notification =
        Notification.Builder(this, CHANNEL)
            .setSmallIcon(speedIcon(down))
            .setContentTitle("Data Tracker")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setDeleteIntent(dismissIntent())
            .build()

    private fun dismissIntent(): PendingIntent = PendingIntent.getService(
        this, 1,
        Intent(this, LiveSpeedService::class.java).setAction(ACTION_DISMISSED),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * Draws the download speed as the notification's small icon, so the number shows up in the
     * status bar. Android tints status bar icons, so we only draw white on transparent.
     */
    private fun speedIcon(bytesPerSec: Long): Icon {
        val v = bytesPerSec.toDouble()
        val (num, unit) = when {
            v >= 1048576.0 -> (if (v >= 10485760.0) String.format(Locale.US, "%.0f", v / 1048576.0) else String.format(Locale.US, "%.1f", v / 1048576.0)) to "MB"
            v >= 1024.0 -> String.format(Locale.US, "%.0f", v / 1024.0) to "KB"
            else -> "0" to "KB"
        }
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        paint.textSize = 58f
        while (paint.measureText(num) > 92f) paint.textSize -= 2f
        canvas.drawText(num, size / 2f, 52f, paint)
        paint.textSize = 34f
        canvas.drawText(unit, size / 2f, 90f, paint)
        return Icon.createWithBitmap(bmp)
    }

    override fun onDestroy() {
        scope.cancel()
        LiveSpeed.flow.value = Pair(0L, 0L)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "live_speed"
        private const val ID = 1
        private const val ACTION_DISMISSED = "com.datatrackerapp.usage.DISMISSED"

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, LiveSpeedService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LiveSpeedService::class.java))
        }
    }
}
