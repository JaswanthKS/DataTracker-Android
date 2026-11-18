package com.datatrackerapp.usage.data

import java.time.LocalDate
import java.time.ZoneId

/** [start, end) hour keys (epoch hours) covering one local calendar day. */
fun dayHourRange(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
    val start = date.atStartOfDay(zone).toInstant().toEpochMilli() / 3_600_000L
    val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() / 3_600_000L
    return start to end
}
