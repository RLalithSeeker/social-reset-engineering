package com.socialreset.app.ui.insights

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.logging.Log
import com.socialreset.app.insights.DaySummary
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassSource
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.CoroutineContext

/** What the three Insights screens read from. */
class InsightsSource(
    private val insights: InsightsRepository,
    private val rules: Flow<List<Rule>>,
    private val issuedPasses: suspend (from: Long, until: Long) -> List<Pass>,
    val hasAccess: () -> Boolean,
    private val label: (packageName: String) -> String?,
    val today: () -> LocalDate = { LocalDate.now() },
    val zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** Reading labels asks the package manager, once per app. */
    private val io: CoroutineContext = Dispatchers.IO,
) {
    suspend fun days(from: LocalDate, to: LocalDate): List<DaySummary> = insights.days(from, to)
    suspend fun recap(weekStart: LocalDate) = insights.recap(weekStart)

    /** The apps that have a daily limit now; past rules are not kept. */
    suspend fun limitedApps(): Set<String> =
        rules.first().filter { it is DailyLimit && it.enabled }.flatMap { it.apps }.map { it.packageName }.toSet()

    suspend fun passes(from: LocalDate, to: LocalDate, source: PassSource): List<Pass> =
        issuedPasses(from.atStartOfDay(zone()).toEpochSecond(), to.plusDays(1).atStartOfDay(zone()).toEpochSecond())
            .filter { it.source == source }

    suspend fun <T> withLabels(build: ((String) -> String?) -> T): T = withContext(io) { build(label) }
}

sealed interface InsightsContent {
    data object Loading : InsightsContent
    data object NoAccess : InsightsContent
    data object Failed : InsightsContent

    /** One day of numbers or none: no pattern yet. */
    data class TooEarly(val firstWeekOn: LocalDate) : InsightsContent
    data class Ready(val report: Report) : InsightsContent
}

data class InsightsUiState(
    val period: Period,
    val today: LocalDate,
    val content: InsightsContent = InsightsContent.Loading,
    val canGoBack: Boolean = false,
) {
    val canGoForward: Boolean get() = period.next.start <= today
}

class InsightsViewModel(private val source: InsightsSource, private val saved: SavedStateHandle) : ViewModel() {
    private val _state = MutableStateFlow(source.today().let { today -> InsightsUiState(restoredPeriod(today), today) })
    val state: StateFlow<InsightsUiState> = _state.asStateFlow()
    private var loading: Job? = null

    fun setKind(kind: PeriodKind) {
        if (kind != _state.value.period.kind) show(Period.containing(kind, minOf(_state.value.period.end, source.today())))
    }

    fun previous() {
        if (_state.value.canGoBack) show(_state.value.period.previous)
    }

    fun next() {
        if (_state.value.canGoForward) show(_state.value.period.next)
    }

    /** Also called on every return to the screen; old numbers stay until the new ones are there. */
    fun load() {
        loading?.cancel()
        loading = viewModelScope.launch {
            val today = source.today()
            val period = _state.value.period
            try {
                if (!source.hasAccess()) {
                    _state.update { it.copy(today = today, content = InsightsContent.NoAccess, canGoBack = false) }
                    return@launch
                }
                val (before, days) = source.days(period.previous.start, period.end).partition { it.date < period.start }
                val measured = (before + days).measured()
                val content = if (measured.size <= 1 && period.next.start > today) {
                    InsightsContent.TooEarly((measured.firstOrNull()?.date ?: today).plusDays(7))
                } else {
                    val limited = source.limitedApps()
                    InsightsContent.Ready(source.withLabels { label -> buildReport(days, before, limited, today, label) })
                }
                _state.update { it.copy(today = today, content = content, canGoBack = before.measured().isNotEmpty()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Could not read insights", e)
                _state.update { it.copy(content = InsightsContent.Failed) }
            }
        }
    }

    private fun show(period: Period) {
        saved[KIND] = period.kind.name
        saved[START] = period.start.toString()
        _state.update { InsightsUiState(period, source.today()) }
        load()
    }

    private fun restoredPeriod(today: LocalDate): Period {
        val kind = saved.get<String>(KIND)?.let(PeriodKind::valueOf) ?: PeriodKind.WEEK
        return Period.containing(kind, saved.get<String>(START)?.let(LocalDate::parse) ?: today)
    }

    private companion object {
        const val KIND = "kind"
        const val START = "start"
    }
}

data class EmergencyUse(val minutes: Int, val from: Long)

data class DayDetail(
    val totalSeconds: Long,
    val limitedSeconds: Long,
    val counts: Counts,
    val emergencies: List<EmergencyUse>,
    /** False also when protection was off; null while nobody knows. */
    val kept: Boolean?,
    val apps: List<AppTime>,
)

sealed interface DayContent {
    data object Loading : DayContent
    data object NoReading : DayContent
    data object Failed : DayContent
    data class Ready(val detail: DayDetail) : DayContent
}

class InsightsDayViewModel(private val source: InsightsSource, private val date: LocalDate) : ViewModel() {
    private val _state = MutableStateFlow<DayContent>(DayContent.Loading)
    val state: StateFlow<DayContent> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.value = try {
                val day = source.days(date, date).single()
                if (day.totalSeconds == 0L) DayContent.NoReading else DayContent.Ready(detail(day))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Could not read the day", e)
                DayContent.Failed
            }
        }
    }

    private suspend fun detail(day: DaySummary) = DayDetail(
        totalSeconds = day.totalSeconds,
        limitedSeconds = day.limitedSeconds(source.limitedApps()),
        counts = countsOf(listOf(day)),
        emergencies = source.passes(date, date, PassSource.EMERGENCY).map { pass ->
            EmergencyUse(((pass.expiresAt - pass.issuedAt) / 60).toInt(), pass.issuedAt)
        },
        kept = day.kept,
        apps = source.withLabels { label -> topApps(listOf(day), label, count = 20) },
    )
}
