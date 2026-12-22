package com.datatrackerapp.usage

import com.datatrackerapp.usage.data.DayTotal
import com.datatrackerapp.usage.data.NET_MOBILE
import com.datatrackerapp.usage.data.NET_WIFI
import com.datatrackerapp.usage.data.dayHourRange
import com.datatrackerapp.usage.ui.Period
import com.datatrackerapp.usage.ui.buildBuckets
import com.datatrackerapp.usage.ui.comparisons
import com.datatrackerapp.usage.ui.cycleStart
import com.datatrackerapp.usage.ui.fmtBytes
import com.datatrackerapp.usage.ui.forecastCycle
import com.datatrackerapp.usage.ui.periodRange
import com.datatrackerapp.usage.usage.spreadOverHours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class UsageMathTest {
    private val hour = 3_600_000L
    private fun day(s: String) = LocalDate.parse(s)
    private fun row(s: String, mb: Long, net: Int = NET_WIFI) = DayTotal(day(s).toEpochDay(), net, mb, 0)
    private fun spread(from: Long, to: Long, rx: Long, tx: Long) =
        mutableListOf<Triple<Long, Long, Long>>().also { out -> spreadOverHours(from, to, rx, tx) { h, r, t -> out += Triple(h, r, t) } }

    @Test fun bytesAreSharedByTimeAndNoneAreLost() {
        assertEquals(listOf(Triple(10L, 100L, 7L)), spread(10 * hour, 11 * hour, 100, 7))
        // 10:30 to 12:00 is a third in the first hour and two thirds in the second
        assertEquals(listOf(Triple(10L, 30L, 3L), Triple(11L, 60L, 6L)), spread(10 * hour + hour / 2, 12 * hour, 90, 9))
        for (rx in listOf(1L, 7L, 1_000_003L)) assertEquals(rx, spread(5, 7 * hour + 123, rx, 0).sumOf { it.second })
        assertEquals(listOf(Triple(10L, 5L, 5L)), spread(10 * hour, 10 * hour, 5, 5))
    }

    @Test fun daysHave23Or25HoursWhenTheClocksChange() {
        val ny = ZoneId.of("America/New_York")
        fun hours(s: String) = dayHourRange(day(s), ny).let { it.second - it.first }
        assertEquals(24, hours("2026-12-22"))
        assertEquals(23, hours("2026-03-08"))
        assertEquals(25, hours("2026-11-01"))
    }

    @Test fun billingCycles() {
        assertEquals(day("2026-12-01"), cycleStart(day("2026-12-22"), 1))
        assertEquals(day("2026-12-17"), cycleStart(day("2026-12-22"), 17))
        assertEquals(day("2025-12-17"), cycleStart(day("2026-01-05"), 17))
        assertEquals(day("2026-02-28"), cycleStart(day("2026-03-27"), 28))
        assertEquals(day("2026-12-17") to day("2027-01-16"), periodRange(Period.MONTH, 0, day("2026-12-22"), DayOfWeek.MONDAY, 17))
        assertEquals(day("2026-12-20") to day("2026-12-26"), periodRange(Period.WEEK, 0, day("2026-12-22"), DayOfWeek.SUNDAY))
    }

    @Test fun bucketsKeepWifiAndMobileApart() {
        val rows = listOf(row("2026-11-30", 1), row("2026-12-01", 2), row("2026-12-22", 4), row("2026-12-22", 8, NET_MOBILE))
        val months = buildBuckets(rows, Period.MONTH, day("2026-12-22"), DayOfWeek.MONDAY)
        assertEquals(12, months.size)
        assertEquals(6L, months.last().wifi)
        assertEquals(8L, months.last().mobile)
        assertEquals(1L, months[10].wifi)
    }

    @Test fun forecastNeedsThreeDaysAndStopsOnTheLastDay() {
        val rows = (1..10).map { row("2026-12-%02d".format(it), 10) }
        assertEquals(310L, forecastCycle(rows, day("2026-12-10"), 1)!!.projTotal)
        assertNull(forecastCycle(rows, day("2026-12-02"), 1))
        assertNull(forecastCycle(rows, day("2026-12-31"), 1))
        assertNull(forecastCycle(emptyList(), day("2026-12-10"), 1))
    }

    @Test fun comparisonsCoverTheSameNumberOfDays() {
        val rows = listOf(row("2026-12-14", 100), row("2026-12-16", 50), row("2026-12-21", 40), row("2026-12-22", 60))
        // Tuesday: this Monday and Tuesday against last Monday and Tuesday, so the 16th isn't counted
        val week = comparisons(rows, day("2026-12-22"), DayOfWeek.MONDAY, 1).first()
        assertEquals(100L, week.now)
        assertEquals(100L, week.before)
        assertEquals(0, week.pct)
    }

    @Test fun sizesMatchAndroidsUnits() {
        assertEquals("512 B", fmtBytes(512))
        assertEquals("1.0 MB", fmtBytes(1_048_576))
        assertEquals("1.50 GB", fmtBytes(1_610_612_736))
    }
}
