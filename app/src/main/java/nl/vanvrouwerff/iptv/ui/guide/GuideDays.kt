package nl.vanvrouwerff.iptv.ui.guide

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The days the guide covers, and where its window starts on each of them. */
object GuideDays {
    const val BACK = 7
    const val FORWARD = 3
    private val EVENING: LocalTime = LocalTime.of(20, 0)

    fun around(today: LocalDate): List<LocalDate> = (-BACK..FORWARD).map { today.plusDays(it.toLong()) }

    fun dayOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** [day] at the time of day the guide shows now, so stepping through days compares like with like. */
    fun sameTimeOn(day: LocalDate, fromMs: Long, zone: ZoneId): Long =
        day.atTime(Instant.ofEpochMilli(fromMs).atZone(zone).toLocalTime()).atZone(zone).toInstant().toEpochMilli()

    fun evening(day: LocalDate, zone: ZoneId): Long = day.atTime(EVENING).atZone(zone).toInstant().toEpochMilli()
}
