package com.socialreset.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.enforcement.AccessibilityEnforcementService
import com.socialreset.app.insights.DaySummary
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassManager
import com.socialreset.app.platform.PermissionChecker
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.rules.Schedule
import com.socialreset.app.rules.ScheduleMatcher
import com.socialreset.app.ui.shell.UiPrefs
import com.socialreset.app.usage.UsageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the phone knows about today, read in one go. */
data class Reading(
    val at: Long,
    /** Null without usage access. */
    val used: Map<String, Long>?,
    val today: DaySummary?,
    /** Average of the same weekday in the weeks before, null when there is none yet. */
    val usualSeconds: Long?,
    /** The last seven days, today last. */
    val week: List<DaySummary>,
    val streak: Int,
)

data class LimitLine(val id: String, val name: String, val apps: List<AppRef>, val usedSeconds: Long?, val limitSeconds: Long, val shared: Boolean, val openUntil: Long?) {
    val fraction: Float
        get() = when {
            usedSeconds == null -> 0f
            limitSeconds == 0L -> 1f
            else -> usedSeconds.toFloat() / limitSeconds
        }
}

data class ScheduleLine(val rule: Schedule, val activeUntil: Long?, val startsAt: Long?)

data class BandUi(val days: List<BandDay>, val dates: List<LocalDate>, val streak: Int)

data class TodayUi(
    val now: Long,
    val date: LocalDate,
    val loading: Boolean,
    val failed: Boolean,
    val status: PermissionChecker.Status?,
    val readingAt: Long?,
    val totalSeconds: Long?,
    val limitedSeconds: Long,
    val usualSeconds: Long?,
    val passes: List<Pass>,
    val labels: Map<String, String>,
    val hasRules: Boolean,
    val limits: List<LimitLine>,
    val schedule: ScheduleLine?,
    val band: BandUi?,
    val note: String?,
)

/** The three limits nearest to their end, today's only. */
fun limitLines(rules: List<Rule>, used: Map<String, Long>?, passes: List<Pass>, weekday: Int): List<LimitLine> =
    rules.filterIsInstance<DailyLimit>().filter { it.enabled && weekday in it.days && it.apps.isNotEmpty() }.map { rule ->
        val seconds = used?.let { map ->
            if (rule.shared) rule.apps.sumOf { map[it.packageName] ?: 0 } else rule.apps.maxOf { map[it.packageName] ?: 0L }
        }
        val open = rule.apps.map { app -> passes.filter { it.covers(app.packageName) }.maxOfOrNull { it.expiresAt } }
        LimitLine(
            rule.id, rule.name.ifBlank { rule.apps.joinToString(", ") { it.label } }, rule.apps, seconds, rule.minutesPerDay * 60L,
            rule.shared && rule.apps.size > 1,
            openUntil = if (open.all { it != null }) open.filterNotNull().min() else null,
        )
    }.sortedByDescending { it.fraction }.take(3)

/** The running schedule, else the one that starts next within a day. */
fun nextSchedule(rules: List<Rule>, now: Long, matcher: ScheduleMatcher = ScheduleMatcher()): ScheduleLine? {
    val lines = rules.filterIsInstance<Schedule>().filter { it.enabled }
        .map { ScheduleLine(it, matcher.activeUntil(it, now), matcher.nextStart(it, now)) }
    return lines.filter { it.activeUntil != null }.minByOrNull { it.activeUntil!! }
        ?: lines.filter { it.startsAt != null && it.startsAt - now <= 24 * 3600 }.minByOrNull { it.startsAt!! }
}

fun band(week: List<DaySummary>, today: LocalDate): List<BandDay> = week.map { day ->
    when {
        day.emergencies > 0 -> BandDay.Cut
        day.date == today -> BandDay.Today
        day.date > today -> BandDay.Future
        day.kept == true -> BandDay.Kept
        else -> BandDay.Off
    }
}

class TodayViewModel(
    private val insights: InsightsRepository,
    private val usage: UsageRepository,
    rules: RuleRepository,
    private val passes: PassManager,
    private val permissions: PermissionChecker,
    private val keeper: KeeperRepository,
    private val prefs: UiPrefs,
    private val label: (String) -> String?,
    private val time: TimeSource,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val refresh = MutableStateFlow(0)
    private val busy = MutableStateFlow(false)

    private data class Read(val reading: Reading?, val failed: Boolean)

    /** Kept over failures: an old number with its time beats none. */
    private var last: Reading? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val readings: Flow<Read> = combine(rules.observe(), refresh) { _, _ -> }.transformLatest {
        while (true) {
            emit(
                try {
                    Read(read().also { last = it }, false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Read(last, true)
                }
            )
            delay(30_000)
        }
    }.flowOn(io)

    private val status: Flow<PermissionChecker.Status> =
        combine(refresh, AccessibilityEnforcementService.running) { _, _ -> permissions.status() }

    private val seconds: Flow<Long> = flow {
        while (true) {
            emit(time.wallClockSeconds())
            delay(1000)
        }
    }

    val state: StateFlow<TodayUi?> = combine(
        combine(readings, status, ::Pair), rules.observe(), passes.observeActive(), prefs.pendingNote, seconds,
    ) { (read, status), rules, passes, note, now ->
        val date = now.date()
        val reading = read.reading?.takeIf { it.today?.date == null || it.today.date == date }
        val used = reading?.used?.takeIf { status.usageAccess }
        val limited = rules.filter { it.enabled }.flatMap { it.apps }.map { it.packageName }.toSet()
        TodayUi(
            now = now,
            date = date,
            loading = reading == null && !read.failed,
            failed = read.failed,
            status = status,
            readingAt = reading?.at,
            totalSeconds = if (used == null) null else reading.today?.totalSeconds,
            limitedSeconds = reading?.today?.byApp.orEmpty().filterKeys { it in limited }.values.sum(),
            usualSeconds = reading?.usualSeconds,
            passes = passes,
            labels = passes.mapNotNull { it.packageName }.associateWith { pkg ->
                rules.flatMap { it.apps }.firstOrNull { it.packageName == pkg }?.label ?: label(pkg) ?: pkg
            },
            hasRules = rules.isNotEmpty(),
            limits = limitLines(rules, used, passes, date.dayOfWeek.value),
            schedule = nextSchedule(rules, now),
            band = reading?.week?.takeIf { it.isNotEmpty() }?.let { BandUi(band(it, date), it.map(DaySummary::date), reading.streak) },
            note = note,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), null)

    fun refresh() {
        refresh.value++
    }

    fun endPass(id: String) {
        viewModelScope.launch { passes.end(id) }
    }

    fun answerNote(accept: Boolean) {
        val note = prefs.pendingNote.value ?: return
        if (!busy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                if (accept) keeper.addNote(note)
                prefs.setPendingNote(null)
            } finally {
                busy.value = false
            }
        }
    }

    private suspend fun read(): Reading {
        val now = time.wallClockSeconds()
        val today = now.date()
        val days = insights.days(today.minusDays(28), today)
        val same = days.filter { it.date < today && it.date.dayOfWeek == today.dayOfWeek && it.totalSeconds > 0 }
        return Reading(
            at = now,
            used = if (usage.hasAccess()) usage.todaySeconds() else null,
            today = days.lastOrNull(),
            // The day is not over, so only "more than usual" is already true.
            usualSeconds = same.takeIf { it.isNotEmpty() }?.let { it.sumOf { day -> day.totalSeconds } / it.size }
                ?.takeIf { it < (days.lastOrNull()?.totalSeconds ?: 0) },
            week = days.takeLast(7),
            streak = insights.streak(),
        )
    }

    private fun Long.date(): LocalDate = Instant.ofEpochSecond(this).atZone(ZoneId.systemDefault()).toLocalDate()
}
