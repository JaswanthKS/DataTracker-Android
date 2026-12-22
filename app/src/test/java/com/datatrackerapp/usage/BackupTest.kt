package com.datatrackerapp.usage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.datatrackerapp.usage.data.AppDb
import com.datatrackerapp.usage.data.Backup
import com.datatrackerapp.usage.data.DailyUsage
import com.datatrackerapp.usage.data.GB
import com.datatrackerapp.usage.data.HourlyUsage
import com.datatrackerapp.usage.data.NET_MOBILE
import com.datatrackerapp.usage.data.NET_WIFI
import com.datatrackerapp.usage.data.Prefs
import com.datatrackerapp.usage.data.TOTAL_PKG
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** Backs up, wipes and restores with the real database and settings. A plain Application, so no background work starts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BackupTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val dao get() = AppDb.get(ctx).usageDao()

    private val daily = listOf(
        DailyUsage(20_000, NET_WIFI, TOTAL_PKG, 900, 90),
        DailyUsage(20_000, NET_WIFI, "com.example.video", 900, 90),
        DailyUsage(20_001, NET_MOBILE, "com.example.maps", 50, 5),
    )
    private val hourly = listOf(HourlyUsage(480_000, NET_WIFI, TOTAL_PKG, 900, 90))

    @Before fun startEmpty() = wipe()

    private fun wipe() = runBlocking {
        dao.all().map { it.day }.distinct().forEach { dao.deleteDay(it) }
        dao.deleteHours(0, Long.MAX_VALUE)
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().clear().commit()
        Unit
    }

    private fun save(): ByteArray = runBlocking { ByteArrayOutputStream().also { Backup.write(ctx, it) }.toByteArray() }
    private fun restore(file: ByteArray): Int = runBlocking { Backup.restore(ctx, file.inputStream()) }

    @Test fun everythingComesBackOnANewPhone() {
        runBlocking { dao.upsert(daily); dao.upsertHours(hourly) }
        Prefs.setCapGb(ctx, 40)
        Prefs.setMondayStart(ctx, false)
        Prefs.setCycleDay(ctx, 17)
        Prefs.setAmoled(ctx, true)
        Prefs.setAccent(ctx, 2)
        Prefs.setAlertsOn(ctx, true)
        Prefs.setAlertWifi(ctx, true)
        Prefs.setAppLimit(ctx, "com.example.video", 5 * GB)
        Prefs.setAppLimit(ctx, "com.example.maps", 1 * GB)
        val file = save()
        wipe()
        assertTrue(runBlocking { dao.all() }.isEmpty())
        assertTrue(Prefs.appLimits(ctx).isEmpty())

        assertEquals(4, restore(file))
        assertEquals(daily.toSet(), runBlocking { dao.all() }.toSet())
        assertEquals(hourly, runBlocking { dao.allHours() })
        assertEquals(40, Prefs.capGb(ctx))
        assertFalse(Prefs.mondayStart(ctx))
        assertEquals(17, Prefs.cycleDay(ctx))
        assertTrue(Prefs.amoled(ctx))
        assertEquals(2, Prefs.accent(ctx))
        assertTrue(Prefs.alertsOn(ctx))
        assertTrue(Prefs.alertWifi(ctx))
        assertEquals(mapOf("com.example.video" to 5 * GB, "com.example.maps" to 1 * GB), Prefs.appLimits(ctx))
    }

    @Test fun aBackupFromBefore131StillRestoresAndLeavesNewerSettingsAlone() {
        Prefs.setAmoled(ctx, true)
        Prefs.setAppLimit(ctx, "com.example.maps", 2 * GB)
        val old = """{"app":"datatracker","version":1,"created":1,"settings":{"capGb":10,"mondayStart":true,"cycleDay":5},
            "daily":[[20000,0,"*",7,3]],"hourly":[]}"""
        assertEquals(1, restore(old.toByteArray()))
        assertEquals(5, Prefs.cycleDay(ctx))
        assertTrue(Prefs.amoled(ctx))
        assertEquals(2 * GB, Prefs.appLimit(ctx, "com.example.maps"))
    }

    @Test fun restoringNeverLowersSavedNumbers() = runBlocking {
        dao.upsert(listOf(DailyUsage(20_000, NET_WIFI, TOTAL_PKG, 100, 10)))
        val file = save()
        dao.upsert(listOf(DailyUsage(20_000, NET_WIFI, TOTAL_PKG, 500, 4)))
        restore(file)
        assertEquals(listOf(DailyUsage(20_000, NET_WIFI, TOTAL_PKG, 500, 10)), dao.all())
        assertEquals(0, restore(file))
    }

    @Test fun anUnchangedLimitDoesNotWarnTwice() {
        Prefs.setAppLimit(ctx, "com.example.maps", 1 * GB)
        val file = save()
        Prefs.setLimitLevelSent(ctx, "com.example.maps", 20_000, 80)
        restore(file)
        assertEquals(80, Prefs.limitLevelSent(ctx, "com.example.maps", 20_000))
    }

    @Test fun otherFilesAreRefusedAndBadLimitsIgnored() {
        assertThrows(Backup.BadBackup::class.java) { restore("""{"app":"something else"}""".toByteArray()) }
        assertThrows(Backup.BadBackup::class.java) { restore("not json".toByteArray()) }
        assertThrows(Backup.BadBackup::class.java) { restore("""{"app":"datatracker","version":99}""".toByteArray()) }
        restore("""{"app":"datatracker","version":1,"settings":{"limits":{"a":-5,"b":0,"c":999999999999999,"d":1073741824}}}""".toByteArray())
        assertEquals(mapOf("d" to GB), Prefs.appLimits(ctx))
    }
}
