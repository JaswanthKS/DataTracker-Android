package com.datatrackerapp.usage.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.datatrackerapp.usage.MainActivity
import com.datatrackerapp.usage.R
import com.datatrackerapp.usage.data.AppDb
import com.datatrackerapp.usage.data.NET_MOBILE
import com.datatrackerapp.usage.data.NET_WIFI
import com.datatrackerapp.usage.data.Prefs
import com.datatrackerapp.usage.ui.accentColor
import com.datatrackerapp.usage.ui.cycleStart
import com.datatrackerapp.usage.ui.fmtBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Home-screen widget: today's and this billing cycle's data use. Reads only the local database. */
object UsageWidget {
    private fun ids(ctx: Context): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, UsageWidgetProvider::class.java))

    /** Redraws every placed widget. Safe to call often; does nothing if no widget is on the home screen. */
    suspend fun update(ctx: Context) {
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        val dao = AppDb.get(ctx).usageDao()
        val today = LocalDate.now()
        val day = today.toEpochDay()
        val cycle = cycleStart(today, Prefs.cycleDay(ctx)).toEpochDay()
        val todayRows = dao.totalsBetweenOnce(day, day)
        val cycleRows = dao.totalsBetweenOnce(cycle, day)
        fun sum(rows: List<com.datatrackerapp.usage.data.AppTotal>, net: Int? = null) =
            rows.filter { net == null || it.network == net }.sumOf { it.rx + it.tx }

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val accent = accentColor(Prefs.accent(ctx)).toArgb()
        val views = RemoteViews(ctx.packageName, R.layout.widget_usage).apply {
            setTextViewText(R.id.widget_today, fmtBytes(sum(todayRows)))
            setTextViewText(R.id.widget_cycle, fmtBytes(sum(cycleRows)))
            setTextViewText(
                R.id.widget_split,
                "Wi-Fi ${fmtBytes(sum(cycleRows, NET_WIFI))} · Mobile ${fmtBytes(sum(cycleRows, NET_MOBILE))}",
            )
            setTextColor(R.id.widget_today, accent)
            setOnClickPendingIntent(R.id.widget_root, open)
        }
        AppWidgetManager.getInstance(ctx).updateAppWidget(ids, views)
    }

    fun refreshAsync(ctx: Context) {
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.IO).launch { try { update(app) } catch (_: Exception) {} }
    }
}

class UsageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { UsageWidget.update(context.applicationContext) } catch (_: Exception) {} finally { pending.finish() }
        }
    }
}
