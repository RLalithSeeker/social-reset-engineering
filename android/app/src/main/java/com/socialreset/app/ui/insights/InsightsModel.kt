package com.socialreset.app.ui.insights

import com.socialreset.app.insights.DaySummary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class PeriodKind { WEEK, MONTH }

/** A calendar week, Monday to Sunday, or a calendar month. */
data class Period(val kind: PeriodKind, val start: LocalDate) {
    val end: LocalDate
        get() = if (kind == PeriodKind.WEEK) start.plusDays(6) else start.with(TemporalAdjusters.lastDayOfMonth())
    val previous: Period
        get() = Period(kind, if (kind == PeriodKind.WEEK) start.minusWeeks(1) else start.minusMonths(1))
    val next: Period
        get() = Period(kind, if (kind == PeriodKind.WEEK) start.plusWeeks(1) else start.plusMonths(1))

    companion object {
        fun containing(kind: PeriodKind, date: LocalDate) = Period(
            kind,
            if (kind == PeriodKind.WEEK) date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else date.withDayOfMonth(1),
        )
    }
}

/** "21 to 27 December", "28 December to 3 January", "December". A year is named when it is not this year. */
internal fun periodText(period: Period, today: LocalDate, joinTo: (String, String) -> String): String =
    if (period.kind == PeriodKind.WEEK) datesText(period.start, period.end, today, joinTo)
    else monthName(period.start) + if (period.start.year == today.year) "" else " ${period.start.year}"

internal fun datesText(from: LocalDate, to: LocalDate, today: LocalDate, joinTo: (String, String) -> String): String = when {
    from == to -> dayMonth(from, today)
    from.month == to.month && from.year == to.year -> joinTo(from.dayOfMonth.toString(), dayMonth(to, today))
    else -> joinTo(dayMonth(from, today), dayMonth(to, today))
}

data class AppTime(val packageName: String, /** Null when it was uninstalled. */ val label: String?, val seconds: Long)

data class Counts(
    val checkIns: Int,
    val passes: Int,
    val holds: Int,
    val sessions: Int,
    val focusSeconds: Long,
    val emergencies: Int,
) {
    val isEmpty: Boolean get() = checkIns + passes + holds + sessions + emergencies == 0 && focusSeconds == 0L
}

internal fun countsOf(days: List<DaySummary>) = Counts(
    checkIns = days.sumOf { it.checkIns },
    passes = days.sumOf { it.passes },
    holds = days.sumOf { it.holds },
    sessions = days.sumOf { it.sessions },
    focusSeconds = days.sumOf { it.focusSeconds },
    emergencies = days.sumOf { it.emergencies },
)

/** [seconds] is null for a day to come and for a day without a reading; neither is zero. */
data class DayUse(val date: LocalDate, val seconds: Long?, val limitedSeconds: Long)

data class Report(
    val totalSeconds: Long,
    /** Over the days that are complete, so a running day does not pull it down. */
    val averageSeconds: Long?,
    /** Average per day against the period before; null without something to compare. */
    val changeSeconds: Long?,
    val days: List<DayUse>,
    val counts: Counts,
    /** Null when no complete day stands out. */
    val longest: DayUse?,
    val shortest: DayUse?,
    val apps: List<AppTime>,
)

/** Days Android has numbers for. Before the app was installed there are none, which is not the same as zero use. */
internal fun List<DaySummary>.measured(): List<DaySummary> = filter { it.totalSeconds > 0 }

internal fun averageOf(days: List<DaySummary>, today: LocalDate): Long? {
    val measured = days.measured()
    val complete = measured.filter { it.date < today }.ifEmpty { measured }
    return if (complete.isEmpty()) null else complete.sumOf { it.totalSeconds } / complete.size
}

internal fun buildReport(
    days: List<DaySummary>,
    previous: List<DaySummary>,
    limited: Set<String>,
    today: LocalDate,
    label: (packageName: String) -> String?,
): Report {
    val average = averageOf(days, today)
    val before = averageOf(previous, today)
    val uses = days.map { day ->
        DayUse(
            date = day.date,
            seconds = day.totalSeconds.takeIf { day.date <= today && it > 0 },
            limitedSeconds = day.limitedSeconds(limited),
        )
    }
    val extremes = extremes(uses.filter { it.seconds != null && it.date < today }) { it.seconds ?: 0L }
    return Report(
        totalSeconds = days.sumOf { it.totalSeconds },
        averageSeconds = average,
        changeSeconds = if (average == null || before == null) null else average - before,
        days = uses,
        counts = countsOf(days),
        longest = extremes?.first,
        shortest = extremes?.second,
        apps = topApps(days, label),
    )
}

/** The longest and the shortest day, or null when no day stands out. */
internal fun <T> extremes(days: List<T>, seconds: (T) -> Long): Pair<T, T>? {
    if (days.isEmpty()) return null
    val longest = days.maxBy(seconds)
    val shortest = days.minBy(seconds)
    return if (seconds(longest) - seconds(shortest) < 60) null else longest to shortest
}

internal fun DaySummary.limitedSeconds(limited: Set<String>): Long = byApp.filterKeys { it in limited }.values.sum()

internal fun topApps(days: List<DaySummary>, label: (String) -> String?, count: Int = 8): List<AppTime> =
    days.flatMap { it.byApp.entries }.groupBy({ it.key }, { it.value })
        .map { (pkg, seconds) -> pkg to seconds.sum() }
        .filter { it.second >= 60 }
        .sortedByDescending { it.second }.take(count)
        .map { (pkg, seconds) -> AppTime(pkg, label(pkg), seconds) }
