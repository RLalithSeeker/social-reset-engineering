package com.socialreset.app.ui.insights

import android.content.res.Resources
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.R
import com.socialreset.app.core.logging.Log
import com.socialreset.app.insights.DaySummary
import com.socialreset.app.insights.WeekRecap
import com.socialreset.app.passes.PassSource
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.numeralText
import com.socialreset.app.ui.limits.joinNames
import com.socialreset.app.ui.today.BandDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

sealed interface RecapHeadline {
    /** Complete days against the same weekdays of the week before. */
    data class Changed(val seconds: Long, val less: Boolean) : RecapHeadline
    data object Same : RecapHeadline

    /** The week before has no numbers for these days. */
    data class Total(val seconds: Long) : RecapHeadline
}

sealed interface RecapLine {
    data class Extremes(val longest: DaySummary, val shortest: DaySummary) : RecapLine
    data class Cut(val days: List<LocalDate>) : RecapLine
    /** [streak] is 0 for an old week: only the streak of today is known. */
    data class Kept(val days: Int, val streak: Int) : RecapLine
    data class CheckIns(val counts: Counts) : RecapLine
    data class Focus(val sessions: Int, val seconds: Long) : RecapLine
    data class Vouched(val times: Int) : RecapLine
}

data class Recap(
    val from: LocalDate,
    /** Today while the week still runs. */
    val to: LocalDate,
    val running: Boolean,
    val today: LocalDate,
    val headline: RecapHeadline,
    val band: List<BandDay>,
    /** Only sentences the numbers support. */
    val paragraphs: List<List<RecapLine>>,
)

/** Null when Android has no numbers for the week. */
internal fun buildRecap(week: WeekRecap, before: List<DaySummary>, peerPasses: Int, today: LocalDate): Recap? {
    if (week.totalSeconds == 0L) return null
    val end = week.weekStart.plusDays(6)
    val complete = week.days.filter { it.date < today && it.totalSeconds > 0 }
    val cut = week.days.filter { it.emergencies > 0 }.map { it.date }
    val counts = countsOf(week.days)
    // Today can still go wrong, so it is neither drawn nor counted as kept yet.
    val kept = week.days.count { it.date < today && it.kept == true }
    val todayKept = week.days.any { it.date == today && it.kept == true }
    return Recap(
        from = week.weekStart,
        to = minOf(end, today),
        running = end >= today,
        today = today,
        headline = headline(complete, before, week.totalSeconds),
        band = week.days.map { day ->
            when {
                day.date > today -> BandDay.Future
                day.emergencies > 0 -> BandDay.Cut
                day.date == today -> BandDay.Today
                day.kept == true -> BandDay.Kept
                else -> BandDay.Off
            }
        },
        paragraphs = listOf(
            listOfNotNull(
                extremes(complete) { it.totalSeconds }?.let { (longest, shortest) -> RecapLine.Extremes(longest, shortest) },
            ),
            listOfNotNull(
                RecapLine.Cut(cut).takeIf { cut.isNotEmpty() },
                RecapLine.Kept(kept, if (end >= today) week.streak - (if (todayKept) 1 else 0) else 0).takeIf { kept > 0 },
            ),
            listOfNotNull(
                RecapLine.CheckIns(counts).takeIf { counts.checkIns > 0 },
                RecapLine.Focus(counts.sessions, counts.focusSeconds).takeIf { counts.sessions > 0 },
            ),
            listOfNotNull(RecapLine.Vouched(peerPasses).takeIf { peerPasses > 0 }),
        ).filter { it.isNotEmpty() },
    )
}

private fun headline(complete: List<DaySummary>, before: List<DaySummary>, total: Long): RecapHeadline {
    val earlier = before.measured().associateBy { it.date }
    val pairs = complete.mapNotNull { day -> earlier[day.date.minusDays(7)]?.let { day.totalSeconds to it.totalSeconds } }
    // Leaving a day out would make the difference look like something the user did.
    if (pairs.isEmpty() || pairs.size < complete.size) return RecapHeadline.Total(total)
    val difference = pairs.sumOf { it.first - it.second }
    return if (abs(difference) < 60) RecapHeadline.Same else RecapHeadline.Changed(abs(difference), difference < 0)
}

internal fun Resources.recapDates(recap: Recap): String = getString(
    if (recap.running) R.string.b_recap_so_far else R.string.b_recap_week,
    datesText(recap.from, recap.to, recap.today) { from, to -> getString(R.string.b_dates, from, to) },
)

/** The big number, or null when the sentence stands alone. */
internal fun RecapHeadline.number(): String? = when (this) {
    is RecapHeadline.Changed -> numeralText(seconds)
    RecapHeadline.Same -> null
    is RecapHeadline.Total -> numeralText(seconds)
}

internal fun Resources.headlineText(headline: RecapHeadline, running: Boolean): String = when (headline) {
    is RecapHeadline.Changed -> getString(
        when {
            headline.less && running -> R.string.b_recap_less_running
            headline.less -> R.string.b_recap_less
            running -> R.string.b_recap_more_running
            else -> R.string.b_recap_more
        }
    )
    RecapHeadline.Same -> getString(R.string.b_recap_same)
    is RecapHeadline.Total -> getString(if (running) R.string.b_recap_total_running else R.string.b_recap_total)
}

internal fun Resources.lineText(line: RecapLine): String = when (line) {
    is RecapLine.Extremes -> getString(
        R.string.b_recap_extremes,
        dayName(line.longest.date), durationText(line.longest.totalSeconds),
        dayName(line.shortest.date), durationText(line.shortest.totalSeconds),
    )
    is RecapLine.Cut -> getString(R.string.b_recap_cut, joinNames(line.days.map(::dayName)))
    is RecapLine.Kept -> {
        val kept = getQuantityString(R.plurals.b_kept_days, line.days, line.days)
        if (line.streak > line.days) getString(R.string.b_recap_kept_streak, kept, line.streak) else getString(R.string.b_recap_kept, kept)
    }
    is RecapLine.CheckIns -> checkInsText(line.counts)
    is RecapLine.Focus -> getString(
        R.string.b_recap_focus, getQuantityString(R.plurals.b_focus_sessions, line.sessions, line.sessions), durationText(line.seconds),
    )
    is RecapLine.Vouched -> getString(R.string.b_recap_vouched, times(line.times))
}

private fun Resources.times(count: Int): String = getQuantityString(R.plurals.b_times, count, count)

/** "You checked in 21 times. That became 6 Passes and 9 Holds. The rest you left on your own." */
internal fun Resources.checkInsText(counts: Counts): String {
    if (counts.checkIns == 0) return getString(R.string.b_no_check_ins)
    val passes = getQuantityString(R.plurals.b_passes, counts.passes, counts.passes)
    val holds = getQuantityString(R.plurals.b_holds, counts.holds, counts.holds)
    val rest = counts.checkIns - counts.passes - counts.holds
    val outcome = when {
        // A person's Pass has no check-in before it, so the numbers need not add up.
        rest < 0 -> getString(R.string.b_check_ins_beside, passes, holds)
        rest == 0 -> getString(R.string.b_check_ins_became, passes, holds)
        else -> getString(R.string.b_check_ins_became, passes, holds) + " " + getString(R.string.b_check_ins_rest)
    }
    return getString(R.string.b_check_ins_count, times(counts.checkIns)) + " " + outcome
}

internal fun Resources.paragraphText(paragraph: List<RecapLine>): String = paragraph.joinToString(" ") { lineText(it) }

/** What leaves the phone when the user taps "Share as text": exactly what the screen says, no app names. */
internal fun Resources.recapShareText(recap: Recap): String = buildString {
    appendLine(recapDates(recap))
    appendLine(listOfNotNull(recap.headline.number(), headlineText(recap.headline, recap.running)).joinToString(" "))
    recap.paragraphs.forEach { append('\n').appendLine(paragraphText(it)) }
}.trim()

sealed interface RecapUiState {
    data object Loading : RecapUiState
    data object NoReading : RecapUiState
    data object Failed : RecapUiState
    data class Ready(val recap: Recap) : RecapUiState
}

class RecapViewModel(private val source: InsightsSource, private val weekStart: LocalDate) : ViewModel() {
    private val _state = MutableStateFlow<RecapUiState>(RecapUiState.Loading)
    val state: StateFlow<RecapUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.value = try {
                val before = source.days(weekStart.minusDays(7), weekStart.minusDays(1))
                val vouched = source.passes(weekStart, weekStart.plusDays(6), PassSource.PEER).size
                buildRecap(source.recap(weekStart), before, vouched, source.today())
                    ?.let { RecapUiState.Ready(it) } ?: RecapUiState.NoReading
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Could not read the week", e)
                RecapUiState.Failed
            }
        }
    }
}
