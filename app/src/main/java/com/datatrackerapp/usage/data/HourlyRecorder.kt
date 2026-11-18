package com.datatrackerapp.usage.data

import android.content.Context
import android.net.TrafficStats
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.datatrackerapp.usage.usage.UsageAccess
import com.datatrackerapp.usage.usage.UsageCollector
import com.datatrackerapp.usage.usage.spreadOverHours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * Android only stores usage in buckets a couple of hours long. To get real hour-by-hour numbers the
 * app reads the running totals itself once an hour and saves what changed since the last reading.
 * Totals come from the kernel counters (live). Per-app numbers come from Android's usage stats.
 * Hours before the first reading are still filled from Android's own buckets by [Sync].
 */
object HourlyRecorder {
    private const val HOUR = 3_600_000L
    private const val MAX_GAP_MS = 14 * 24 * HOUR
    private val lock = Mutex()

    suspend fun tick(ctx: Context) {
        if (!UsageAccess.isGranted(ctx)) return
        if (!lock.tryLock()) return
        try {
            withContext(Dispatchers.IO) { run(ctx) }
        } finally {
            lock.unlock()
        }
    }

    private fun counters(): LongArray = longArrayOf(
        TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes(),
        TrafficStats.getMobileRxBytes(), TrafficStats.getMobileTxBytes(),
    )

    private fun decode(s: String): HashMap<String, LongArray> {
        val m = HashMap<String, LongArray>()
        for (line in s.split('\n')) {
            val p = line.split('|')
            if (p.size != 4) continue
            val rx = p[2].toLongOrNull() ?: continue
            val tx = p[3].toLongOrNull() ?: continue
            m[p[0] + "|" + p[1]] = longArrayOf(rx, tx)
        }
        return m
    }

    private fun encode(rows: List<DailyUsage>): String = rows
        .filter { it.pkg != TOTAL_PKG }
        .joinToString("\n") { "${it.network}|${it.pkg}|${it.rx}|${it.tx}" }

    private suspend fun run(ctx: Context) {
        val now = System.currentTimeMillis()
        val cur = counters()
        val last = Prefs.tickMs(ctx)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val collector = UsageCollector(ctx)

        if (last < 0 || now - last > MAX_GAP_MS || now < last) {
            // First reading (or too long ago to trust): start fresh from the next full hour.
            val todayRows = collector.collectDay(today).daily
            if (Prefs.ownSince(ctx) < 0) Prefs.setOwnSince(ctx, now / HOUR + 1)
            Prefs.saveTick(ctx, now, cur, today.toEpochDay(), encode(todayRows))
            return
        }
        val own = Prefs.ownSince(ctx)

        // (hour, network, pkg) -> [rx, tx] to add
        val add = HashMap<Triple<Long, Int, String>, LongArray>()
        fun put(hr: Long, net: Int, pkg: String, rx: Long, tx: Long) {
            if (hr < own || rx + tx <= 0L) return
            val a = add.getOrPut(Triple(hr, net, pkg)) { LongArray(2) }
            a[0] += rx
            a[1] += tx
        }

        // Device totals from the live kernel counters. A drop means the phone restarted.
        val prevC = Prefs.tickCounters(ctx)
        if (prevC.all { it >= 0 } && cur.all { it >= 0 }) {
            fun d(i: Int) = if (cur[i] >= prevC[i]) cur[i] - prevC[i] else cur[i]
            val mobRx = d(2)
            val mobTx = d(3)
            val wifiRx = (d(0) - mobRx).coerceAtLeast(0L)
            val wifiTx = (d(1) - mobTx).coerceAtLeast(0L)
            spreadOverHours(last, now, wifiRx, wifiTx) { hr, r, t -> put(hr, NET_WIFI, TOTAL_PKG, r, t) }
            spreadOverHours(last, now, mobRx, mobTx) { hr, r, t -> put(hr, NET_MOBILE, TOTAL_PKG, r, t) }
        }

        // Per-app changes since the last reading, one calendar day at a time.
        var prevApps = decode(Prefs.tickApps(ctx))
        var date = LocalDate.ofEpochDay(Prefs.tickDay(ctx).coerceAtLeast(today.toEpochDay() - 14))
        var todayRows: List<DailyUsage> = emptyList()
        while (!date.isAfter(today)) {
            val rows = collector.collectDay(date).daily
            val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val from = maxOf(last, dayStart)
            val to = minOf(now, dayEnd)
            if (to > from) {
                for (r in rows) {
                    if (r.pkg == TOTAL_PKG) continue
                    val p = prevApps[r.network.toString() + "|" + r.pkg]
                    val dRx = (r.rx - (p?.get(0) ?: 0L)).coerceAtLeast(0L)
                    val dTx = (r.tx - (p?.get(1) ?: 0L)).coerceAtLeast(0L)
                    spreadOverHours(from, to, dRx, dTx) { hr, rr, tt -> put(hr, r.network, r.pkg, rr, tt) }
                }
            }
            if (date == today) todayRows = rows
            prevApps = HashMap() // later days start from zero
            date = date.plusDays(1)
        }

        if (add.isNotEmpty()) {
            val dao = AppDb.get(ctx).usageDao()
            val hours = add.keys.map { it.first }
            val existing = dao.hourRows(hours.min(), hours.max())
                .associateBy { Triple(it.hour, it.network, it.pkg) }
            val out = add.map { (k, v) ->
                val e = existing[k]
                HourlyUsage(k.first, k.second, k.third, (e?.rx ?: 0L) + v[0], (e?.tx ?: 0L) + v[1])
            }
            dao.upsertHours(out)
        }
        Prefs.saveTick(ctx, now, cur, today.toEpochDay(), encode(todayRows))
    }
}

class HourlyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        try { HourlyRecorder.tick(applicationContext) } catch (_: Exception) {}
        return Result.success()
    }
}
