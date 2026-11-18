package com.datatrackerapp.usage.ui

import com.datatrackerapp.usage.data.DayTotal
import com.datatrackerapp.usage.data.HourTotal
import com.datatrackerapp.usage.data.NET_WIFI
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

const val UNIT_KB = 1024.0
const val UNIT_MB = 1024.0 * 1024.0
const val UNIT_GB = 1024.0 * 1024.0 * 1024.0
const val UNIT_TB = 1024.0 * 1024.0 * 1024.0 * 1024.0

/** Binary units (1 GB = 1024 MB), matching what Android's own data usage screen shows. */
fun fmtBytes(b: Long): String {
    val v = b.toDouble()
    return when {
        v >= UNIT_TB -> String.format(Locale.US, "%.2f TB", v / UNIT_TB)
        v >= UNIT_GB -> String.format(Locale.US, "%.2f GB", v / UNIT_GB)
        v >= UNIT_MB -> String.format(Locale.US, "%.1f MB", v / UNIT_MB)
        v >= UNIT_KB -> String.format(Locale.US, "%.0f KB", v / UNIT_KB)
        else -> "$b B"
    }
}

fun fmtSpeed(bytesPerSec: Long): String {
    val v = bytesPerSec.toDouble()
    return when {
        v >= UNIT_MB -> String.format(Locale.US, "%.1f MB/s", v / UNIT_MB)
        v >= UNIT_KB -> String.format(Locale.US, "%.0f KB/s", v / UNIT_KB)
        else -> "$bytesPerSec B/s"
    }
}

enum class Period(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year"), TOTAL("Total") }

data class Bucket(
    val label: String,
    val wifi: Long,
    val mobile: Long,
    val full: String = "",
    val date: LocalDate? = null,
) {
    val total get() = wifi + mobile
}

/** Sums daily rows into day / week / month / year buckets, newest last. */
fun buildBuckets(
    rows: List<DayTotal>,
    period: Period,
    today: LocalDate,
    weekStart: DayOfWeek,
    cycleDay: Int = 1,
): List<Bucket> {
    fun key(d: LocalDate): LocalDate = when (period) {
        Period.DAY -> d
        Period.WEEK -> d.with(TemporalAdjusters.previousOrSame(weekStart))
        Period.MONTH -> cycleStart(d, cycleDay)
        Period.YEAR, Period.TOTAL -> d.withDayOfYear(1)
    }
    fun step(d: LocalDate, n: Long): LocalDate = when (period) {
        Period.DAY -> d.minusDays(n)
        Period.WEEK -> d.minusWeeks(n)
        Period.MONTH -> d.minusMonths(n)
        Period.YEAR, Period.TOTAL -> d.minusYears(n)
    }
    val first = rows.firstOrNull()?.let { LocalDate.ofEpochDay(it.day) } ?: today
    val count = when (period) {
        Period.DAY -> 14
        Period.WEEK -> 12
        Period.MONTH -> 12
        Period.YEAR -> 5
        Period.TOTAL -> (today.year - first.year + 1).coerceAtLeast(1)
    }
    val fmt = when (period) {
        Period.DAY -> DateTimeFormatter.ofPattern("d", Locale.US)
        Period.WEEK -> DateTimeFormatter.ofPattern("M/d", Locale.US)
        Period.MONTH -> DateTimeFormatter.ofPattern("MMM", Locale.US)
        Period.YEAR, Period.TOTAL -> DateTimeFormatter.ofPattern("yyyy", Locale.US)
    }
    val keys = (count - 1 downTo 0).map { step(key(today), it.toLong()) }
    val wifi = HashMap<LocalDate, Long>()
    val mobile = HashMap<LocalDate, Long>()
    for (r in rows) {
        val k = key(LocalDate.ofEpochDay(r.day))
        val m = if (r.network == NET_WIFI) wifi else mobile
        m[k] = (m[k] ?: 0L) + r.rx + r.tx
    }
    fun full(k: LocalDate): String = when (period) {
        Period.DAY -> fmtDate(k, "EEE, MMM d, yyyy")
        Period.WEEK -> fmtDate(k, "MMM d") + " – " + fmtDate(k.plusDays(6), "MMM d, yyyy")
        Period.MONTH -> if (cycleDay == 1) fmtDate(k, "MMMM yyyy") else fmtDate(k, "MMM d") + " – " + fmtDate(k.plusMonths(1).minusDays(1), "MMM d, yyyy")
        Period.YEAR, Period.TOTAL -> fmtDate(k, "yyyy")
    }
    return keys.map { Bucket(it.format(fmt), wifi[it] ?: 0L, mobile[it] ?: 0L, full(it), it) }
}

/** First day of the billing cycle containing [d]. cycleDay 1 means normal calendar months. */
fun cycleStart(d: LocalDate, cycleDay: Int): LocalDate =
    if (d.dayOfMonth >= cycleDay) d.withDayOfMonth(cycleDay) else d.minusMonths(1).withDayOfMonth(cycleDay)

fun periodRange(p: Period, offset: Int, today: LocalDate, weekStart: DayOfWeek, cycleDay: Int = 1): Pair<LocalDate, LocalDate> = when (p) {
    Period.DAY -> today.minusDays(offset.toLong()).let { it to it }
    Period.WEEK -> today.with(TemporalAdjusters.previousOrSame(weekStart)).minusWeeks(offset.toLong()).let { it to it.plusDays(6) }
    Period.MONTH -> cycleStart(today, cycleDay).minusMonths(offset.toLong()).let { it to it.plusMonths(1).minusDays(1) }
    Period.YEAR -> today.withDayOfYear(1).minusYears(offset.toLong()).let { it to it.with(TemporalAdjusters.lastDayOfYear()) }
    Period.TOTAL -> LocalDate.of(2000, 1, 1) to today
}

private fun fmtDate(d: LocalDate, pattern: String) = d.format(DateTimeFormatter.ofPattern(pattern, Locale.US))

fun periodLabel(p: Period, offset: Int, today: LocalDate, weekStart: DayOfWeek, cycleDay: Int = 1): String {
    val (s, e) = periodRange(p, offset, today, weekStart, cycleDay)
    return when (p) {
        Period.DAY -> when (offset) {
            0 -> "Today"
            1 -> "Yesterday"
            else -> fmtDate(s, "EEE, MMM d, yyyy")
        }
        Period.WEEK -> fmtDate(s, "MMM d") + " – " + fmtDate(e, "MMM d")
        Period.MONTH -> if (cycleDay == 1) fmtDate(s, "MMMM yyyy") else fmtDate(s, "MMM d") + " – " + fmtDate(e, "MMM d")
        Period.YEAR -> s.year.toString()
        Period.TOTAL -> "All time"
    }
}

@Suppress("DEPRECATION")
fun appLabel(pm: android.content.pm.PackageManager, pkg: String): String = when {
    pkg == "removed.apps" -> "Removed apps"
    pkg == "tethering" -> "Hotspot / tethering"
    pkg.startsWith("uid.") -> "System (" + pkg.removePrefix("uid.") + ")"
    else -> try {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }
}

/** One bar per hour of a local day; rows use epoch-hour keys. */
fun buildHourBuckets(rows: List<HourTotal>, startHour: Long, endHour: Long, zone: ZoneId): List<Bucket> {
    val wifi = HashMap<Long, Long>()
    val mobile = HashMap<Long, Long>()
    for (r in rows) {
        val m = if (r.network == NET_WIFI) wifi else mobile
        m[r.hour] = (m[r.hour] ?: 0L) + r.rx + r.tx
    }
    val f = DateTimeFormatter.ofPattern("h a", Locale.US)
    return (startHour until endHour).map { h ->
        val t = Instant.ofEpochSecond(h * 3600L).atZone(zone)
        val label = t.format(f)
        Bucket(label, wifi[h] ?: 0L, mobile[h] ?: 0L, label + " – " + t.plusHours(1).format(f))
    }
}

/** True for built-in system components. Packages we can't look up (no launcher entry) count as system. */
@Suppress("DEPRECATION")
fun isSystemApp(pm: android.content.pm.PackageManager, pkg: String): Boolean {
    if (pkg == "removed.apps" || pkg == "tethering" || pkg.startsWith("uid.")) return true
    return try {
        val f = pm.getApplicationInfo(pkg, 0).flags
        (f and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (f and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
    } catch (_: Exception) {
        true
    }
}
