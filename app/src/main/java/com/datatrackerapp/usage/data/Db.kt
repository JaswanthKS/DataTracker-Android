package com.datatrackerapp.usage.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

const val NET_WIFI = 0
const val NET_MOBILE = 1
const val TOTAL_PKG = "*"

/** One row per day, per network type, per app. The row with pkg == "*" is the device total. */
@Entity(tableName = "daily_usage", primaryKeys = ["day", "network", "pkg"])
data class DailyUsage(
    val day: Long,      // LocalDate.toEpochDay()
    val network: Int,   // NET_WIFI or NET_MOBILE
    val pkg: String,
    val rx: Long,
    val tx: Long,
)

/** Same idea per hour. hour = epoch milliseconds / 3_600_000 (UTC hours). */
@Entity(tableName = "hourly_usage", primaryKeys = ["hour", "network", "pkg"])
data class HourlyUsage(
    val hour: Long,
    val network: Int,
    val pkg: String,
    val rx: Long,
    val tx: Long,
)

data class DayTotal(val day: Long, val network: Int, val rx: Long, val tx: Long)
data class HourTotal(val hour: Long, val network: Int, val rx: Long, val tx: Long)
data class AppTotal(val pkg: String, val network: Int, val rx: Long, val tx: Long)

@Dao
interface UsageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rows: List<DailyUsage>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHours(rows: List<HourlyUsage>)

    @Query("DELETE FROM daily_usage WHERE day = :day")
    suspend fun deleteDay(day: Long)

    @Query("SELECT * FROM hourly_usage WHERE hour >= :from AND hour <= :to")
    suspend fun hourRows(from: Long, to: Long): List<HourlyUsage>

    @Query("DELETE FROM hourly_usage WHERE hour >= :from AND hour < :to")
    suspend fun deleteHours(from: Long, to: Long)

    @Query("SELECT MIN(day) FROM daily_usage")
    suspend fun firstDay(): Long?

    @Query(
        "SELECT day, network, SUM(rx) AS rx, SUM(tx) AS tx FROM daily_usage " +
            "WHERE pkg = '*' AND day >= :from GROUP BY day, network ORDER BY day"
    )
    fun totalsSince(from: Long): Flow<List<DayTotal>>

    @Query(
        "SELECT pkg, network, SUM(rx) AS rx, SUM(tx) AS tx FROM daily_usage " +
            "WHERE pkg != '*' AND day BETWEEN :from AND :to GROUP BY pkg, network"
    )
    fun appsBetween(from: Long, to: Long): Flow<List<AppTotal>>

    @Query("SELECT day, network, rx, tx FROM daily_usage WHERE pkg = :pkg ORDER BY day")
    fun appDays(pkg: String): Flow<List<DayTotal>>

    @Query(
        "SELECT hour, network, SUM(rx) AS rx, SUM(tx) AS tx FROM hourly_usage " +
            "WHERE pkg = '*' AND hour >= :from AND hour < :to GROUP BY hour, network ORDER BY hour"
    )
    fun hoursBetween(from: Long, to: Long): Flow<List<HourTotal>>

    @Query(
        "SELECT hour, network, rx, tx FROM hourly_usage " +
            "WHERE pkg = :pkg AND hour >= :from AND hour < :to ORDER BY hour"
    )
    fun appHoursBetween(pkg: String, from: Long, to: Long): Flow<List<HourTotal>>

    @Query(
        "SELECT pkg, network, SUM(rx) AS rx, SUM(tx) AS tx FROM daily_usage " +
            "WHERE pkg != '*' AND day BETWEEN :from AND :to GROUP BY pkg, network"
    )
    suspend fun appsBetweenOnce(from: Long, to: Long): List<AppTotal>

    /** Device total per network between two epoch days (inclusive), as one row per network. */
    @Query(
        "SELECT '*' AS pkg, network, SUM(rx) AS rx, SUM(tx) AS tx FROM daily_usage " +
            "WHERE pkg = '*' AND day BETWEEN :from AND :to GROUP BY network"
    )
    suspend fun totalsBetweenOnce(from: Long, to: Long): List<AppTotal>

    @Query("SELECT * FROM daily_usage ORDER BY day, network, pkg")
    suspend fun all(): List<DailyUsage>

    @Query("SELECT * FROM hourly_usage ORDER BY hour, network, pkg")
    suspend fun allHours(): List<HourlyUsage>
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `hourly_usage` (`hour` INTEGER NOT NULL, `network` INTEGER NOT NULL, " +
                "`pkg` TEXT NOT NULL, `rx` INTEGER NOT NULL, `tx` INTEGER NOT NULL, " +
                "PRIMARY KEY(`hour`, `network`, `pkg`))"
        )
    }
}

@Database(entities = [DailyUsage::class, HourlyUsage::class], version = 2, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun usageDao(): UsageDao

    companion object {
        @Volatile private var instance: AppDb? = null
        fun get(ctx: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "usage.db")
                .addMigrations(MIGRATION_1_2) // keeps all saved daily history
                .build().also { instance = it }
        }
    }
}
