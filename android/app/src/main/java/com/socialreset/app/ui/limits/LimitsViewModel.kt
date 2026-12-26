package com.socialreset.app.ui.limits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.logging.Log
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.passes.Pass
import com.socialreset.app.platform.PermissionChecker.Protection
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.rules.Schedule
import com.socialreset.app.rules.ScheduleMatcher
import com.socialreset.app.usage.UsageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

enum class LimitScope { ONE_APP, SHARED, EACH }

sealed interface LimitStatus {
    data object Off : LimitStatus
    data class NotToday(val days: Set<Int>) : LimitStatus

    /** Usage access is missing. Never shown as zero. */
    data object NoReading : LimitStatus

    /** It should be closed now, but Android is not letting us. */
    data object NotEnforced : LimitStatus
    data object AlwaysClosed : LimitStatus
    data object UsedUp : LimitStatus
    data class SomeUsedUp(val count: Int, val of: Int) : LimitStatus
    data class OpenUntil(val epochSeconds: Long) : LimitStatus

    /** For [LimitScope.EACH] the numbers are those of the most used app. */
    data class Counting(val usedMinutes: Int, val limitMinutes: Int, val scope: LimitScope) : LimitStatus
}

sealed interface ScheduleStatus {
    data object Off : ScheduleStatus
    data object NotEnforced : ScheduleStatus
    data class On(val untilEpochSeconds: Long) : ScheduleStatus
    data class OpenUntil(val epochSeconds: Long) : ScheduleStatus
    data class StartsIn(val seconds: Long) : ScheduleStatus
    data class Next(val weekday: Int) : ScheduleStatus
}

data class LimitRow(
    val id: String,
    val name: String,
    val apps: List<AppRef>,
    val enabled: Boolean,
    val status: LimitStatus,
    val fraction: Float,
)

data class ScheduleRow(
    val id: String,
    val name: String,
    val appCount: Int,
    val enabled: Boolean,
    val startMinute: Int,
    val endMinute: Int,
    val days: Set<Int>,
    val status: ScheduleStatus,
)

data class LimitsUiState(
    val loading: Boolean = true,
    val protection: Protection = Protection.ON,
    val limits: List<LimitRow> = emptyList(),
    val schedules: List<ScheduleRow> = emptyList(),
    val nowMinute: Int = 0,
) {
    val isEmpty: Boolean get() = !loading && limits.isEmpty() && schedules.isEmpty()
}

class LimitsViewModel(
    private val rules: RuleRepository,
    private val usage: UsageRepository,
    activePasses: Flow<List<Pass>>,
    enforcementRunning: Flow<Boolean>,
    private val protection: () -> Protection,
    private val timeSource: TimeSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {
    private val refreshes = MutableStateFlow(0)
    private val ticks = flow {
        while (true) {
            emit(Unit)
            delay(REFRESH_MILLIS)
        }
    }

    /** [used] is null without a reading. */
    private class Reading(val used: Map<String, Long>?, val protection: Protection)

    private val readings = combine(refreshes, ticks, enforcementRunning) { _, _, _ ->
        Reading(readUsage(), protection())
    }

    val state: StateFlow<LimitsUiState> = combine(rules.observe(), activePasses, readings) { all, passes, reading ->
        val now = timeSource.wallClockSeconds()
        val local = Instant.ofEpochSecond(now).atZone(zone())
        val enforced = reading.protection != Protection.OFF
        LimitsUiState(
            loading = false,
            protection = reading.protection,
            limits = all.filterIsInstance<DailyLimit>().map { it.toRow(reading.used, passes, local.dayOfWeek.value, enforced) },
            schedules = all.filterIsInstance<Schedule>().map { it.toRow(passes, now, enforced) },
            nowMinute = local.hour * 60 + local.minute,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LimitsUiState())

    fun refresh() = refreshes.update { it + 1 }

    fun setEnabled(id: String, on: Boolean) {
        viewModelScope.launch {
            val changed = when (val rule = rules.observe().first().firstOrNull { it.id == id }) {
                is DailyLimit -> rule.copy(enabled = on)
                is Schedule -> rule.copy(enabled = on)
                null -> return@launch
            }
            rules.upsert(changed)
        }
    }

    private suspend fun readUsage(): Map<String, Long>? = try {
        if (usage.hasAccess()) usage.todaySeconds() else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Could not read usage", e)
        null
    }

    private fun DailyLimit.toRow(used: Map<String, Long>?, passes: List<Pass>, weekday: Int, enforced: Boolean): LimitRow {
        val status = limitStatus(this, used, passes, weekday, enforced)
        val fraction = when (status) {
            LimitStatus.UsedUp, LimitStatus.AlwaysClosed, is LimitStatus.SomeUsedUp, is LimitStatus.OpenUntil -> 1f
            is LimitStatus.Counting ->
                if (status.limitMinutes == 0) 0f else (status.usedMinutes.toFloat() / status.limitMinutes).coerceIn(0f, 1f)
            else -> 0f
        }
        return LimitRow(id, name, apps, enabled, status, fraction)
    }

    private fun Schedule.toRow(passes: List<Pass>, now: Long, enforced: Boolean) = ScheduleRow(
        id, name, apps.size, enabled, startMinuteOfDay, endMinuteOfDay, days,
        scheduleStatus(this, passes, now, enforced, zone),
    )

    private companion object {
        const val REFRESH_MILLIS = 30_000L
    }
}

/** When the first of [apps] closes again, or null when at least one has no pass. */
private fun openUntil(apps: List<AppRef>, passes: List<Pass>): Long? {
    val ends = apps.map { app -> passes.filter { it.covers(app.packageName) }.maxOfOrNull { it.expiresAt } }
    return if (ends.any { it == null }) null else ends.filterNotNull().minOrNull()
}

internal fun limitStatus(
    rule: DailyLimit,
    used: Map<String, Long>?,
    passes: List<Pass>,
    weekday: Int,
    enforced: Boolean,
): LimitStatus {
    if (!rule.enabled) return LimitStatus.Off
    if (weekday !in rule.days) return LimitStatus.NotToday(rule.days)
    fun closed(status: LimitStatus): LimitStatus =
        if (!enforced) LimitStatus.NotEnforced
        else openUntil(rule.apps, passes)?.let { LimitStatus.OpenUntil(it) } ?: status

    if (rule.minutesPerDay == 0) return closed(LimitStatus.AlwaysClosed)
    if (used == null) return LimitStatus.NoReading
    val perApp = rule.apps.map { used[it.packageName] ?: 0L }
    val limitSeconds = rule.minutesPerDay * 60L
    val oneBudget = rule.shared || rule.apps.size <= 1
    val seconds = if (oneBudget) perApp.sum() else perApp.max()
    val usedUp = perApp.count { it >= limitSeconds }
    return when {
        seconds < limitSeconds -> LimitStatus.Counting(
            usedMinutes = (seconds / 60).toInt(),
            limitMinutes = rule.minutesPerDay,
            scope = when {
                rule.apps.size <= 1 -> LimitScope.ONE_APP
                rule.shared -> LimitScope.SHARED
                else -> LimitScope.EACH
            },
        )
        oneBudget || usedUp == perApp.size -> closed(LimitStatus.UsedUp)
        else -> closed(LimitStatus.SomeUsedUp(usedUp, perApp.size))
    }
}

internal fun scheduleStatus(
    rule: Schedule,
    passes: List<Pass>,
    now: Long,
    enforced: Boolean,
    zone: () -> ZoneId = { ZoneId.systemDefault() },
): ScheduleStatus {
    if (!rule.enabled) return ScheduleStatus.Off
    val matcher = ScheduleMatcher(zone)
    matcher.activeUntil(rule, now)?.let { end ->
        if (!enforced) return ScheduleStatus.NotEnforced
        return openUntil(rule.apps, passes)?.let { ScheduleStatus.OpenUntil(it) } ?: ScheduleStatus.On(end)
    }
    val next = matcher.nextStart(rule, now) ?: return ScheduleStatus.Off
    val wait = next - now
    return if (wait < 24 * 3600) ScheduleStatus.StartsIn(wait)
    else ScheduleStatus.Next(Instant.ofEpochSecond(next).atZone(zone()).dayOfWeek.value)
}
