package com.socialreset.app.insights

import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.data.db.dao.FocusDao
import com.socialreset.app.data.db.dao.JournalDao
import com.socialreset.app.data.db.entities.JournalEntity
import com.socialreset.app.data.db.entities.ProtectionDayEntity
import com.socialreset.app.passes.PassManager
import com.socialreset.app.passes.PassSource
import com.socialreset.app.usage.UsageRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DaySummary(
    val date: LocalDate,
    val totalSeconds: Long,
    val byApp: Map<String, Long>,
    val checkIns: Int,
    /** Keeper and peer passes. Emergency passes are counted in [emergencies]. */
    val passes: Int,
    val holds: Int,
    /** Focus sessions that ran to the end. */
    val sessions: Int,
    /** Includes sessions ended early. */
    val focusSeconds: Long,
    val emergencies: Int,
    /** Null for a date in the future or before the app was first active. */
    val kept: Boolean?,
)

data class WeekRecap(
    val weekStart: LocalDate,
    val totalSeconds: Long,
    /** Per day that has begun, not per 7 days. */
    val averageSeconds: Long,
    val previousTotalSeconds: Long,
    /** Average against the previous week's average, in percent; null without data to compare. */
    val changePercent: Int?,
    /** Package to seconds, most used first, at most 5. */
    val topApps: List<Pair<String, Long>>,
    val checkIns: Int,
    val passes: Int,
    val holds: Int,
    val sessions: Int,
    val focusSeconds: Long,
    val emergencies: Int,
    val keptDays: Int,
    val streak: Int,
    val days: List<DaySummary>,
)

class InsightsRepository(
    private val usage: UsageRepository,
    private val journal: JournalDao,
    private val focus: FocusDao,
    private val passes: PassManager,
    private val timeSource: TimeSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** Launchers, system UI and ourselves: on screen, but not something the user spends time in. */
    private val ignoredPackages: () -> Set<String> = { emptySet() },
) {
    /** One entry per date, in order, also for dates without data. */
    suspend fun days(from: LocalDate, toInclusive: LocalDate): List<DaySummary> {
        if (from > toInclusive) return emptyList()
        val start = from.epoch()
        val end = toInclusive.plusDays(1).epoch()
        val ignored = ignoredPackages()
        val used = usage.dailySeconds(from, toInclusive)
        val entries = journal.between(start, end).groupBy { it.at.date() }
        val issued = passes.issuedBetween(start, end).groupBy { it.issuedAt.date() }
        val sessions = focus.startedBetween(start, end).groupBy { it.startedAt.date() }
        val kept = keptByDate()

        return generateSequence(from) { it.plusDays(1) }.takeWhile { it <= toInclusive }.map { date ->
            val byApp = used[date].orEmpty().filterKeys { it !in ignored }
            val journalDay = entries[date].orEmpty()
            val passDay = issued[date].orEmpty()
            val focusDay = sessions[date].orEmpty()
            DaySummary(
                date = date,
                totalSeconds = byApp.values.sum(),
                byApp = byApp,
                checkIns = journalDay.count { it.kind == JournalEntity.CHECK_IN },
                passes = passDay.count { it.source != PassSource.EMERGENCY },
                holds = journalDay.count { it.kind == JournalEntity.HOLD },
                sessions = focusDay.count { it.completed },
                focusSeconds = focusDay.sumOf { it.focusedSeconds },
                emergencies = passDay.count { it.source == PassSource.EMERGENCY },
                kept = kept(date),
            )
        }.toList()
    }

    /** Consecutive kept days, ending today, or yesterday when today does not count (yet). */
    suspend fun streak(): Int {
        val kept = keptByDate()
        val today = today()
        val last = if (kept(today) == true) today else today.minusDays(1)
        return generateSequence(last) { it.minusDays(1) }.takeWhile { kept(it) == true }.count()
    }

    /** [weekStart] is the first of the seven days, normally a Monday. */
    suspend fun recap(weekStart: LocalDate): WeekRecap {
        val all = days(weekStart.minusDays(7), weekStart.plusDays(6))
        val (previous, week) = all.partition { it.date < weekStart }
        val elapsed = week.filter { it.date <= today() }
        val average = if (elapsed.isEmpty()) 0 else elapsed.sumOf { it.totalSeconds } / elapsed.size
        // Days before the app was installed have no numbers and must not look like zero-use days.
        val measured = previous.filter { it.totalSeconds > 0 }
        val previousAverage = if (measured.isEmpty()) 0 else measured.sumOf { it.totalSeconds } / measured.size
        return WeekRecap(
            weekStart = weekStart,
            totalSeconds = week.sumOf { it.totalSeconds },
            averageSeconds = average,
            previousTotalSeconds = previous.sumOf { it.totalSeconds },
            changePercent = if (previousAverage == 0L || average == 0L) null
            else ((average - previousAverage) * 100 / previousAverage).toInt(),
            topApps = week.flatMap { it.byApp.entries }.groupBy({ it.key }, { it.value })
                .map { it.key to it.value.sum() }.sortedByDescending { it.second }.take(5),
            checkIns = week.sumOf { it.checkIns },
            passes = week.sumOf { it.passes },
            holds = week.sumOf { it.holds },
            sessions = week.sumOf { it.sessions },
            focusSeconds = week.sumOf { it.focusSeconds },
            emergencies = week.sumOf { it.emergencies },
            keptDays = week.count { it.kept == true },
            streak = streak(),
            days = week,
        )
    }

    /** Called while enforcement is running. A day without a single call was not protected. */
    suspend fun recordProtectionOn() = journal.markProtected(ProtectionDayEntity(today().toString(), broken = false))

    /** Called when the user switches enforcement off. */
    suspend fun recordProtectionOff() = journal.markBroken(today().toString())

    private suspend fun keptByDate(): (LocalDate) -> Boolean? {
        val broken = journal.protectionDays().associate { LocalDate.parse(it.date) to it.broken }
        val first = broken.keys.minOrNull() ?: return { null }
        val today = today()
        // Nobody touched the phone, or it was off: nothing ran, and nothing needed to.
        val unseen = generateSequence(first) { it.plusDays(1) }.takeWhile { it < today }.filter { it !in broken }.toList()
        val resting = if (unseen.isEmpty() || !usage.hasAccess()) emptySet()
        else usage.dailySeconds(unseen.first(), unseen.last()).filterValues { it.isNotEmpty() }.keys.let { unseen.toSet() - it }
        val emergencies = passes.issuedBetween(first.epoch(), today.plusDays(1).epoch())
            .filter { it.source == PassSource.EMERGENCY }
            .flatMap { pass -> generateSequence(pass.issuedAt.date()) { it.plusDays(1) }.takeWhile { it <= maxOf(pass.issuedAt, pass.expiresAt - 1).date() } }
            .toSet()
        return { date ->
            if (date < first || date > today) null else (broken[date] == false || date in resting) && date !in emergencies
        }
    }

    private fun today(): LocalDate = timeSource.wallClockSeconds().date()
    private fun Long.date(): LocalDate = Instant.ofEpochSecond(this).atZone(zone()).toLocalDate()
    private fun LocalDate.epoch(): Long = atStartOfDay(zone()).toEpochSecond()
}
