package com.socialreset.app.ui.limits

import android.content.res.Resources
import com.socialreset.app.R
import com.socialreset.app.rules.Rule
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.minuteOfDayText
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The app speaks English, so weekday names must not follow another system language. */
internal fun weekdayName(day: Int): String = DayOfWeek.of(day).getDisplayName(TextStyle.FULL, Locale.ENGLISH)

/** "A", "A and B", "A, B and C". */
fun Resources.joinNames(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names[0]
    else -> getString(R.string.b_join_and, names.dropLast(1).joinToString(", "), names.last())
}

/** The name of a rule the user did not name. */
fun Resources.appNames(labels: List<String>): String =
    if (labels.size <= 3) joinNames(labels)
    else getString(R.string.b_join_more, labels.take(2).joinToString(", "), labels.size - 2)

fun Resources.daysText(days: Set<Int>): String {
    val sorted = days.sorted()
    val isRun = sorted.size >= 3 && sorted.last() - sorted.first() == sorted.size - 1
    return when {
        days == Rule.EVERY_DAY -> getString(R.string.b_days_every)
        isRun -> getString(R.string.b_days_range, weekdayName(sorted.first()), weekdayName(sorted.last()))
        else -> joinNames(sorted.map(::weekdayName))
    }
}

fun Resources.limitStatusText(status: LimitStatus): String = when (status) {
    LimitStatus.Off -> getString(R.string.b_off)
    is LimitStatus.NotToday -> getString(R.string.b_limit_not_today, daysText(status.days))
    LimitStatus.NoReading -> getString(R.string.b_no_reading)
    LimitStatus.NotEnforced -> getString(R.string.b_not_enforced)
    LimitStatus.AlwaysClosed -> getString(R.string.b_limit_always_closed)
    LimitStatus.UsedUp -> getString(R.string.b_limit_used_up)
    is LimitStatus.SomeUsedUp -> getString(R.string.b_limit_some_used_up, status.count, status.of)
    is LimitStatus.OpenUntil -> getString(R.string.b_open_until, clockTime(status.epochSeconds))
    is LimitStatus.Counting -> getString(
        when (status.scope) {
            LimitScope.ONE_APP -> R.string.b_limit_counting
            LimitScope.SHARED -> R.string.b_limit_counting_shared
            LimitScope.EACH -> R.string.b_limit_counting_each
        },
        status.usedMinutes,
        status.limitMinutes,
    )
}

fun Resources.windowText(startMinute: Int, endMinute: Int): String =
    getString(R.string.b_window, minuteOfDayText(startMinute), minuteOfDayText(endMinute))

fun Resources.scheduleStatusText(status: ScheduleStatus, zone: ZoneId = ZoneId.systemDefault()): String = when (status) {
    ScheduleStatus.Off -> getString(R.string.b_off)
    ScheduleStatus.NotEnforced -> getString(R.string.b_not_enforced)
    is ScheduleStatus.On -> getString(R.string.b_schedule_on, clockTime(status.untilEpochSeconds, zone))
    is ScheduleStatus.OpenUntil -> getString(R.string.b_open_until, clockTime(status.epochSeconds, zone))
    is ScheduleStatus.StartsIn -> getString(R.string.b_schedule_starts_in, durationText(status.seconds))
    is ScheduleStatus.Next -> getString(R.string.b_schedule_next, weekdayName(status.weekday))
}

/** "Closed for 8h 30m. Ends the next day at 7:00 AM." The two times must differ. */
fun Resources.windowSummary(startMinute: Int, endMinute: Int): String {
    val length = Math.floorMod(endMinute - startMinute, MINUTES_PER_DAY)
    return getString(
        if (endMinute < startMinute) R.string.b_window_next_day else R.string.b_window_same_day,
        durationText(length * 60L),
        minuteOfDayText(endMinute),
    )
}

private const val MINUTES_PER_DAY = 1440
