package com.datatrackerapp.usage.usage

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.room.withTransaction
import com.datatrackerapp.usage.data.AppDb
import com.datatrackerapp.usage.data.DailyUsage
import com.datatrackerapp.usage.data.HourlyUsage
import com.datatrackerapp.usage.data.Prefs
import com.datatrackerapp.usage.data.dayHourRange
import com.datatrackerapp.usage.data.NET_MOBILE
import com.datatrackerapp.usage.data.NET_WIFI
import com.datatrackerapp.usage.data.TOTAL_PKG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate
import java.time.ZoneId

object UsageAccess {
    fun isGranted(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }
}

/**
 * Splits a bucket's bytes across the clock hours it covers, in proportion to the time in each.
 * A bucket inside one hour goes to that hour whole; the last hour takes any rounding remainder.
 */
internal fun spreadOverHours(startMs: Long, endMs: Long, rx: Long, tx: Long, put: (Long, Long, Long) -> Unit) {
    val hour = 3_600_000L
    val first = startMs / hour
    val last = if (endMs > startMs) (endMs - 1) / hour else first
    if (last <= first) { put(first, rx, tx); return }
    val span = (endMs - startMs).toDouble()
    var usedRx = 0L
    var usedTx = 0L
    for (hr in first..last) {
        if (hr == last) { put(hr, rx - usedRx, tx - usedTx); break }
        val from = maxOf(startMs, hr * hour)
        val to = minOf(endMs, (hr + 1) * hour)
        val share = (to - from) / span
        val r = (rx * share).toLong()
        val t = (tx * share).toLong()
        usedRx += r
        usedTx += t
        put(hr, r, t)
    }
}

class DayData(val daily: List<DailyUsage>, val hourly: List<HourlyUsage>)

/** Reads one calendar day of Wi-Fi and mobile usage from Android's NetworkStatsManager. */
class UsageCollector(private val ctx: Context) {
    private val nsm = ctx.getSystemService(NetworkStatsManager::class.java)
    private val pm = ctx.packageManager

    fun collectDay(date: LocalDate): DayData {
        val zone = ZoneId.systemDefault()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val day = date.toEpochDay()
        val (startHour, endHour) = dayHourRange(date, zone)
        val daily = mutableListOf<DailyUsage>()
        val hourly = mutableListOf<HourlyUsage>()

        for (net in listOf(NET_WIFI, NET_MOBILE)) {
            val type = if (net == NET_WIFI) ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_MOBILE
            val perPkg = HashMap<String, LongArray>()
            val perHour = HashMap<Pair<Long, String>, LongArray>()
            try {
                // subscriberId = null: all mobile subscriptions on Android 12+.
                // Daily totals come from the summary query (one bucket per app for the whole day).
                val stats = nsm.querySummary(type, null, start, end)
                val bucket = NetworkStats.Bucket()
                try {
                    while (stats.hasNextBucket()) {
                        stats.getNextBucket(bucket)
                        val a = perPkg.getOrPut(pkgForUid(bucket.uid)) { LongArray(2) }
                        a[0] += bucket.rxBytes
                        a[1] += bucket.txBytes
                    }
                } finally {
                    stats.close()
                }
            } catch (_: SecurityException) {
                continue // usage access not granted yet
            } catch (_: Exception) {
                continue
            }
            try {
                // A summary query squashes the whole range into one bucket, so it can't be used for
                // hours. The detail query keeps Android's own time buckets (often 1 to 2 hours long).
                val details = nsm.queryDetails(type, null, start, end)
                val bucket = NetworkStats.Bucket()
                try {
                    while (details.hasNextBucket()) {
                        details.getNextBucket(bucket)
                        val pkg = pkgForUid(bucket.uid)
                        spreadOverHours(bucket.startTimeStamp, minOf(bucket.endTimeStamp, System.currentTimeMillis()), bucket.rxBytes, bucket.txBytes) { hr, r, t ->
                            if (hr >= startHour && hr < endHour) {
                                val h = perHour.getOrPut(hr to pkg) { LongArray(2) }
                                h[0] += r
                                h[1] += t
                            }
                        }
                    }
                } finally {
                    details.close()
                }
            } catch (_: Exception) {
                // no hourly detail available for this network: the daily totals still stand
            }
            var rx = 0L
            var tx = 0L
            for ((pkg, a) in perPkg) {
                if (a[0] + a[1] == 0L) continue
                daily += DailyUsage(day, net, pkg, a[0], a[1])
                rx += a[0]
                tx += a[1]
            }
            if (rx + tx > 0) daily += DailyUsage(day, net, TOTAL_PKG, rx, tx)

            val hourTotals = HashMap<Long, LongArray>()
            for ((key, a) in perHour) {
                if (a[0] + a[1] == 0L) continue
                hourly += HourlyUsage(key.first, net, key.second, a[0], a[1])
                val t = hourTotals.getOrPut(key.first) { LongArray(2) }
                t[0] += a[0]
                t[1] += a[1]
            }
            for ((hr, t) in hourTotals) hourly += HourlyUsage(hr, net, TOTAL_PKG, t[0], t[1])
        }
        return DayData(daily, hourly)
    }

    private val uidCache = java.util.concurrent.ConcurrentHashMap<Int, String>()

    /**
     * Running totals per app since [startMs]: [wifiRx, wifiTx, mobileRx, mobileTx].
     * The end time is a few hours ahead so the current, unfinished bucket is counted in full.
     * Comparing two snapshots a second or two apart gives live per-app speed.
     * Wi-Fi and mobile are queried in parallel to keep each refresh short.
     */
    suspend fun snapshot(startMs: Long): Map<String, LongArray> = coroutineScope {
        val end = System.currentTimeMillis() + 4 * 3_600_000L
        val parts = listOf(NET_WIFI, NET_MOBILE).map { net ->
            async(Dispatchers.IO) { snapshotNet(net, startMs, end) }
        }.map { it.await() }
        val out = HashMap<String, LongArray>()
        for ((i, part) in parts.withIndex()) {
            for ((pkg, v) in part) {
                val a = out.getOrPut(pkg) { LongArray(4) }
                a[i * 2] += v[0]
                a[i * 2 + 1] += v[1]
            }
        }
        out
    }

    private fun snapshotNet(net: Int, startMs: Long, endMs: Long): Map<String, LongArray> {
        val type = if (net == NET_WIFI) ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_MOBILE
        val out = HashMap<String, LongArray>()
        try {
            val stats = nsm.querySummary(type, null, startMs, endMs)
            val bucket = NetworkStats.Bucket()
            try {
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(bucket)
                    val a = out.getOrPut(pkgForUid(bucket.uid)) { LongArray(2) }
                    a[0] += bucket.rxBytes
                    a[1] += bucket.txBytes
                }
            } finally {
                stats.close()
            }
        } catch (_: Exception) {
            // usage access missing or no data for this network: skip it
        }
        return out
    }

    private fun pkgForUid(uid: Int): String = uidCache.getOrPut(uid) { pkgForUidUncached(uid) }

    private fun pkgForUidUncached(uid: Int): String = when (uid) {
        NetworkStats.Bucket.UID_REMOVED -> "removed.apps"
        NetworkStats.Bucket.UID_TETHERING -> "tethering"
        else -> pm.getPackagesForUid(uid)?.firstOrNull() ?: "uid.$uid"
    }
}

object Sync {
    /**
     * Copies recent usage from the system into our own database.
     * A day is only replaced if the system returned data for it, so history that has already
     * aged out of Android's own stats is never overwritten with zeros.
     * Older days are only touched once, to fill in their hourly detail.
     */
    private val lock = kotlinx.coroutines.sync.Mutex()

    /** Skips if a sync is already running, so frequent refreshes never pile up. */
    suspend fun run(ctx: Context) {
        if (!lock.tryLock()) return
        try {
            runLocked(ctx)
            try { com.datatrackerapp.usage.data.Alerts.check(ctx) } catch (_: Exception) {}
            try { com.datatrackerapp.usage.data.AppLimits.check(ctx) } catch (_: Exception) {}
            try { com.datatrackerapp.usage.widget.UsageWidget.update(ctx) } catch (_: Exception) {}
        } finally { lock.unlock() }
    }

    private suspend fun runLocked(ctx: Context) {
        val db = AppDb.get(ctx)
        val dao = db.usageDao()
        val collector = UsageCollector(ctx)
        val firstRun = dao.firstDay() == null
        val needHourly = !Prefs.hourlyDone(ctx)
        val today = LocalDate.now()
        // If the app hasn't synced for a while (phone off, battery limits, app unused), re-read every
        // day since the last sync, up to the 90 days Android may still hold.
        val last = Prefs.lastSyncDay(ctx)
        val gap = if (last < 0) 3 else (today.toEpochDay() - last + 1).toInt().coerceIn(3, 90)
        val days = if (firstRun || needHourly) 90 else gap
        for (i in days - 1 downTo 0) {
            val date = today.minusDays(i.toLong())
            val data = collector.collectDay(date)
            if (data.daily.isEmpty()) continue
            val writeDaily = firstRun || i < gap
            val (sh, eh) = dayHourRange(date)
            // Hours recorded by our own hourly reader are exact, so the coarser Android buckets
            // only fill hours before that reader started.
            val own = Prefs.ownSince(ctx)
            val hourly = if (own < 0) data.hourly else data.hourly.filter { it.hour < own }
            val delTo = if (own < 0) eh else minOf(eh, own)
            db.withTransaction {
                if (writeDaily) {
                    dao.deleteDay(date.toEpochDay())
                    dao.upsert(data.daily)
                }
                dao.deleteHours(sh, delTo)
                dao.upsertHours(hourly)
            }
        }
        if (needHourly) Prefs.setHourlyDone(ctx)
        Prefs.setLastSyncDay(ctx, today.toEpochDay())
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (UsageAccess.isGranted(applicationContext)) Sync.run(applicationContext)
        return Result.success()
    }
}
