package com.datatrackerapp.usage.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.datatrackerapp.usage.MainActivity
import com.datatrackerapp.usage.R
import com.datatrackerapp.usage.ui.appLabel
import com.datatrackerapp.usage.ui.cycleStart
import com.datatrackerapp.usage.ui.fmtBytes
import java.time.LocalDate

const val GB = 1_073_741_824L

/**
 * Monthly mobile-data limits you set per app. You get one warning at 80% and one at 100% of an
 * app's limit in each billing cycle. Runs after each sync; everything stays on the phone.
 */
object AppLimits {
    private const val CHANNEL = "app_limits"

    suspend fun check(ctx: Context) {
        val limits = Prefs.appLimits(ctx)
        if (limits.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val today = LocalDate.now()
        val start = cycleStart(today, Prefs.cycleDay(ctx))
        val used = AppDb.get(ctx).usageDao().appsBetweenOnce(start.toEpochDay(), today.toEpochDay())
            .filter { it.network == NET_MOBILE }
            .associate { it.pkg to (it.rx + it.tx) }
        val pm = ctx.packageManager
        for ((pkg, limit) in limits) {
            if (limit <= 0L) continue
            val bytes = used[pkg] ?: 0L
            val level = when {
                bytes >= limit -> 100
                bytes * 100 >= limit * 80 -> 80
                else -> 0
            }
            if (level == 0) continue
            val cycle = start.toEpochDay()
            if (level <= Prefs.limitLevelSent(ctx, pkg, cycle)) continue
            Prefs.setLimitLevelSent(ctx, pkg, cycle, level)
            val label = appLabel(pm, pkg)
            val text = if (level >= 100) {
                "$label has reached its ${fmtBytes(limit)} mobile data limit this cycle (${fmtBytes(bytes)} used)."
            } else {
                "$label has used ${fmtBytes(bytes)} of its ${fmtBytes(limit)} mobile data limit this cycle."
            }
            notify(ctx, "limit:$pkg".hashCode(), if (level >= 100) "Data limit reached" else "Nearing data limit", text)
        }
    }

    private fun notify(ctx: Context, id: Int, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "App data limits", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(id, n)
    }
}
