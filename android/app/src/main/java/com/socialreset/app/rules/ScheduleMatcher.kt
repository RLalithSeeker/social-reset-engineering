package com.socialreset.app.rules

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Turns a [Schedule] into real instants. Each day's window is built from its local start and
 * end, so a window on a DST day is as long as the wall clock says and nothing is off by an hour.
 */
class ScheduleMatcher(private val zone: () -> ZoneId = { ZoneId.systemDefault() }) {

    /** End of the window that contains [atEpochSeconds], or null when the schedule is not active. */
    fun activeUntil(rule: Schedule, atEpochSeconds: Long): Long? {
        val today = localDate(atEpochSeconds)
        return listOf(today, today.minusDays(1))
            .filter { it.dayOfWeek.value in rule.days }
            .map { rule.window(it) }
            .filter { atEpochSeconds in it }
            .maxOfOrNull { it.last + 1 }
    }

    /** Next start strictly after [atEpochSeconds], or null when the schedule has no days. */
    fun nextStart(rule: Schedule, atEpochSeconds: Long): Long? {
        val today = localDate(atEpochSeconds)
        return (0L..7L).asSequence()
            .map { today.plusDays(it) }
            .filter { it.dayOfWeek.value in rule.days }
            .map { rule.window(it).first }
            .firstOrNull { it > atEpochSeconds }
    }

    private fun localDate(epochSeconds: Long): LocalDate =
        Instant.ofEpochSecond(epochSeconds).atZone(zone()).toLocalDate()

    private fun Schedule.window(day: LocalDate): LongRange {
        val endDay = if (endMinuteOfDay < startMinuteOfDay) day.plusDays(1) else day
        return day.at(startMinuteOfDay) until endDay.at(endMinuteOfDay)
    }

    private fun LocalDate.at(minuteOfDay: Int): Long =
        atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(zone()).toEpochSecond()
}
