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
import com.datatrackerapp.usage.ui.fmtBytes
import java.time.LocalDate

/**
 * Tells you when one app uses far more data than it normally does.
 * "Unusual" = today's use is at least 3x that app's average over the previous 14 days AND above a
 * minimum (200 MB on mobile, 1 GB on Wi-Fi). Needs a week of saved history, and tells you at most
 * once per app per network per day. Runs after each sync; everything stays on the phone.
 */
object Alerts {
    private const val CHANNEL = "usage_alerts"
    private const val MIN_HISTORY_DAYS = 7L
    private const val BASELINE_DAYS = 14L
    private const val MOBILE_FLOOR = 200_000_000L
    private const val WIFI_FLOOR = 1_000_000_000L
    private const val FACTOR = 3.0
    private const val MAX_PER_CHECK = 3

    suspend fun check(ctx: Context) {
        if (!Prefs.alertsOn(ctx)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val dao = AppDb.get(ctx).usageDao()
        val today = LocalDate.now().toEpochDay()
        val first = dao.firstDay() ?: return
        if (today - first < MIN_HISTORY_DAYS) return

        val nets = if (Prefs.alertWifi(ctx)) listOf(NET_MOBILE, NET_WIFI) else listOf(NET_MOBILE)
        val past = dao.appsBetweenOnce(today - BASELINE_DAYS, today - 1)
            .associate { (it.pkg to it.network) to (it.rx + it.tx) }
        val pm = ctx.packageManager
        var sent = 0
        for (r in dao.appsBetweenOnce(today, today).sortedByDescending { it.rx + it.tx }) {
            if (sent >= MAX_PER_CHECK) break
            if (r.network !in nets || r.pkg.startsWith("uid.")) continue
            val used = r.rx + r.tx
            val floor = if (r.network == NET_MOBILE) MOBILE_FLOOR else WIFI_FLOOR
            if (used < floor) continue
            val avg = (past[r.pkg to r.network] ?: 0L) / BASELINE_DAYS.toDouble()
            if (used < avg * FACTOR) continue
            val key = "${r.pkg}:${r.network}"
            if (!Prefs.markAlerted(ctx, today, key)) continue

            val net = if (r.network == NET_MOBILE) "mobile data" else "Wi-Fi"
            val label = appLabel(pm, r.pkg)
            val text = if (avg > 0) {
                "$label used ${fmtBytes(used)} of $net today, about ${Math.round(used / avg)}x its usual."
            } else {
                "$label used ${fmtBytes(used)} of $net today, far more than usual."
            }
            notify(ctx, key.hashCode(), "Unusual data use", text)
            sent++
        }
    }

    private fun notify(ctx: Context, id: Int, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Unusual usage alerts", NotificationManager.IMPORTANCE_DEFAULT)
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
