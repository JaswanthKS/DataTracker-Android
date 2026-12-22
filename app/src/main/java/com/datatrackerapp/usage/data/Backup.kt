package com.datatrackerapp.usage.data

import android.content.Context
import android.net.Uri
import android.util.JsonReader
import android.util.JsonWriter
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.datatrackerapp.usage.usage.Sync
import java.io.InputStream
import java.io.OutputStream
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Full backup of everything the app has saved (daily + hourly rows and settings) as one JSON file.
 * Restore merges: for a row present in both, the larger number wins, so it never loses newer data.
 * Settings in the file replace the ones here; app limits that aren't in the file are kept.
 * Nothing here uses the network.
 */
object Backup {
    const val KEEP = 7
    private const val VERSION = 1
    private const val WORK = "auto-backup"
    private const val MAX_LIMIT = 500 * GB
    private val NAME = Regex("""datatracker-\d{4}-\d{2}-\d{2}\.json""")

    class BadBackup(msg: String) : Exception(msg)

    // ------------------------------------------------------------ file format

    suspend fun write(ctx: Context, out: OutputStream) {
        val dao = AppDb.get(ctx).usageDao()
        val daily = dao.all()
        val hourly = dao.allHours()
        JsonWriter(out.bufferedWriter()).use { w ->
            w.beginObject()
            w.name("app").value("datatracker")
            w.name("version").value(VERSION.toLong())
            w.name("created").value(System.currentTimeMillis())
            w.name("settings").beginObject()
            w.name("capGb").value(Prefs.capGb(ctx).toLong())
            w.name("mondayStart").value(Prefs.mondayStart(ctx))
            w.name("cycleDay").value(Prefs.cycleDay(ctx).toLong())
            w.name("amoled").value(Prefs.amoled(ctx))
            w.name("accent").value(Prefs.accent(ctx).toLong())
            w.name("alerts").value(Prefs.alertsOn(ctx))
            w.name("alertWifi").value(Prefs.alertWifi(ctx))
            // app -> monthly mobile data limit in bytes
            w.name("limits").beginObject()
            for ((pkg, bytes) in Prefs.appLimits(ctx)) w.name(pkg).value(bytes)
            w.endObject()
            w.endObject()
            w.name("daily").beginArray()
            for (r in daily) row(w, r.day, r.network, r.pkg, r.rx, r.tx)
            w.endArray()
            w.name("hourly").beginArray()
            for (r in hourly) row(w, r.hour, r.network, r.pkg, r.rx, r.tx)
            w.endArray()
            w.endObject()
        }
    }

    private fun row(w: JsonWriter, t: Long, net: Int, pkg: String, rx: Long, tx: Long) {
        w.beginArray()
        w.value(t)
        w.value(net.toLong())
        w.value(pkg)
        w.value(rx)
        w.value(tx)
        w.endArray()
    }

    /** Merges a backup into the database. Returns how many rows were added or raised. */
    suspend fun restore(ctx: Context, input: InputStream): Int {
        val dao = AppDb.get(ctx).usageDao()
        val daily = ArrayList<DailyUsage>()
        val hourly = ArrayList<HourlyUsage>()
        var isOurs = false
        var cap: Int? = null
        var monday: Boolean? = null
        var cycle: Int? = null
        var amoled: Boolean? = null
        var accent: Int? = null
        var alerts: Boolean? = null
        var alertWifi: Boolean? = null
        val limits = HashMap<String, Long>()
        try {
            JsonReader(input.bufferedReader()).use { r ->
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "app" -> isOurs = r.nextString() == "datatracker"
                        "version" -> if (r.nextInt() > VERSION) {
                            throw BadBackup("This backup is from a newer version of the app. Update the app first.")
                        }
                        "settings" -> {
                            r.beginObject()
                            while (r.hasNext()) {
                                when (r.nextName()) {
                                    "capGb" -> cap = r.nextInt()
                                    "mondayStart" -> monday = r.nextBoolean()
                                    "cycleDay" -> cycle = r.nextInt()
                                    "amoled" -> amoled = r.nextBoolean()
                                    "accent" -> accent = r.nextInt()
                                    "alerts" -> alerts = r.nextBoolean()
                                    "alertWifi" -> alertWifi = r.nextBoolean()
                                    "limits" -> {
                                        r.beginObject()
                                        while (r.hasNext()) {
                                            val pkg = r.nextName()
                                            val bytes = r.nextLong()
                                            if (pkg.isNotEmpty() && pkg.length <= 256 && bytes in 1..MAX_LIMIT) limits[pkg] = bytes
                                        }
                                        r.endObject()
                                    }
                                    else -> r.skipValue()
                                }
                            }
                            r.endObject()
                        }
                        "daily" -> readRows(r) { t, n, p, rx, tx ->
                            if (t in 0..60_000) daily.add(DailyUsage(t, n, p, rx, tx))
                        }
                        "hourly" -> readRows(r) { t, n, p, rx, tx ->
                            if (t in 0..1_500_000_000) hourly.add(HourlyUsage(t, n, p, rx, tx))
                        }
                        else -> r.skipValue()
                    }
                }
                r.endObject()
            }
        } catch (e: BadBackup) {
            throw e
        } catch (e: Exception) {
            throw BadBackup("This file isn't a readable Data Tracker backup.")
        }
        if (!isOurs) throw BadBackup("This file isn't a Data Tracker backup.")

        val haveD = dao.all().associateBy { Triple(it.day, it.network, it.pkg) }
        val newD = daily.mapNotNull { r ->
            val e = haveD[Triple(r.day, r.network, r.pkg)]
            when {
                e == null -> r
                r.rx > e.rx || r.tx > e.tx -> r.copy(rx = maxOf(r.rx, e.rx), tx = maxOf(r.tx, e.tx))
                else -> null
            }
        }
        val haveH = dao.allHours().associateBy { Triple(it.hour, it.network, it.pkg) }
        val newH = hourly.mapNotNull { r ->
            val e = haveH[Triple(r.hour, r.network, r.pkg)]
            when {
                e == null -> r
                r.rx > e.rx || r.tx > e.tx -> r.copy(rx = maxOf(r.rx, e.rx), tx = maxOf(r.tx, e.tx))
                else -> null
            }
        }
        newD.chunked(500).forEach { dao.upsert(it) }
        newH.chunked(500).forEach { dao.upsertHours(it) }

        cap?.let { Prefs.setCapGb(ctx, it.coerceIn(0, 500)) }
        monday?.let { Prefs.setMondayStart(ctx, it) }
        cycle?.let { Prefs.setCycleDay(ctx, it.coerceIn(1, 28)) }
        amoled?.let { Prefs.setAmoled(ctx, it) }
        accent?.let { Prefs.setAccent(ctx, it.coerceAtLeast(0)) }
        alerts?.let { Prefs.setAlertsOn(ctx, it) }
        alertWifi?.let { Prefs.setAlertWifi(ctx, it) }
        // an unchanged limit is left alone, so a warning already sent this cycle isn't sent again
        for ((pkg, bytes) in limits) if (Prefs.appLimit(ctx, pkg) != bytes) Prefs.setAppLimit(ctx, pkg, bytes)
        return newD.size + newH.size
    }

    private fun readRows(r: JsonReader, add: (Long, Int, String, Long, Long) -> Unit) {
        r.beginArray()
        while (r.hasNext()) {
            r.beginArray()
            val t = r.nextLong()
            val n = r.nextInt()
            val p = r.nextString()
            val rx = r.nextLong()
            val tx = r.nextLong()
            r.endArray()
            if ((n == NET_WIFI || n == NET_MOBILE) && p.isNotEmpty() && p.length <= 256 && rx >= 0 && tx >= 0) {
                add(t, n, p, rx, tx)
            }
        }
        r.endArray()
    }

    // ------------------------------------------------------------ automatic daily backup

    /** Refreshes usage, writes today's file into the chosen folder and removes files older than the newest 7. */
    suspend fun runAuto(ctx: Context) {
        val folder = Prefs.backupFolder(ctx) ?: return
        var created: DocumentFile? = null
        try {
            Sync.run(ctx)
            val tree = DocumentFile.fromTreeUri(ctx, Uri.parse(folder))
                ?: throw IllegalStateException("Backup folder not found. Choose it again.")
            if (!tree.canWrite()) throw IllegalStateException("No permission for the backup folder. Choose it again.")
            val name = "datatracker-${LocalDate.now()}.json"
            val file = tree.findFile(name) ?: tree.createFile("application/json", name)
                ?: throw IllegalStateException("Couldn't create the backup file.")
            created = file
            val out = ctx.contentResolver.openOutputStream(file.uri, "wt")
                ?: throw IllegalStateException("Couldn't write the backup file.")
            out.use { write(ctx, it) }
            created = null
            tree.listFiles()
                .filter { it.isFile && it.name?.matches(NAME) == true }
                .sortedByDescending { it.name }
                .drop(KEEP)
                .forEach { it.delete() }
            Prefs.setBackupResult(ctx, System.currentTimeMillis(), "")
        } catch (e: Exception) {
            try { created?.delete() } catch (_: Exception) {}
            Prefs.setBackupResult(ctx, Prefs.backupLastMs(ctx), e.message ?: "Backup failed.")
        }
    }

    /** If the phone was off at backup time, do it as soon as the app is opened. */
    suspend fun catchUp(ctx: Context) {
        if (Prefs.backupFolder(ctx) == null) return
        val age = System.currentTimeMillis() - Prefs.backupLastMs(ctx)
        if (age > 26 * 3_600_000L) runAuto(ctx)
    }

    /** Daily at about 3 AM local time. Android may shift it by a few minutes to save battery. */
    fun schedule(ctx: Context, replace: Boolean) {
        val now = ZonedDateTime.now()
        var next = now.toLocalDate().atTime(3, 0).atZone(now.zone)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delayMin = Duration.between(now, next).toMinutes()
        val req = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayMin, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            WORK,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
    }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(WORK)
    }
}

class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Backup.runAuto(applicationContext)
        return Result.success()
    }
}
