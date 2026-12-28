package com.socialreset.app.rules

import com.socialreset.app.focus.FocusPhase
import com.socialreset.app.focus.FocusSession
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.passes.Pass
import java.time.Instant
import java.time.ZoneId

/**
 * The deterministic gate. Whether an app is blocked right now is decided here, from local
 * state only: no network, no AI, no I/O.
 */
class PolicyEngine(private val zone: () -> ZoneId = { ZoneId.systemDefault() }) {
    private val schedules = ScheduleMatcher(zone)

    /** Everything a decision depends on, read once so the answer is consistent. */
    data class Snapshot(
        val nowEpochSeconds: Long,
        val rules: List<Rule>,
        /** The live pass that covers this package, if any. */
        val pass: Pass? = null,
        val focus: FocusSession? = null,
        val focusTick: FocusTick? = null,
        /** Seconds used today per package. */
        val usedSeconds: Map<String, Long> = emptyMap(),
        val neverBlockable: Set<String> = emptySet(),
    )

    fun decide(packageName: String, state: Snapshot): Decision {
        if (packageName in state.neverBlockable) return Decision.Allow(null)
        val now = state.nowEpochSeconds

        state.pass?.takeIf { it.expiresAt > now }?.let { return allowUntil(it.expiresAt, now) }

        val boundaries = mutableListOf<Long>()

        val focusApp = state.focus?.apps?.find(packageName)
        if (state.focus != null && state.focusTick != null && focusApp != null) {
            when (state.focusTick.phase) {
                FocusPhase.FOCUS, FocusPhase.PAUSED ->
                    return Decision.Block(focusApp, BlockCause.InFocus(state.focus))
                FocusPhase.BREAK -> boundaries += now + state.focusTick.secondsLeftInPhase
                FocusPhase.DONE -> Unit
            }
        }

        val rules = state.rules.filter { it.enabled && it.apps.find(packageName) != null }

        rules.filterIsInstance<Schedule>()
            .mapNotNull { rule -> schedules.activeUntil(rule, now)?.let { rule to it } }
            .maxByOrNull { it.second }
            ?.let { (rule, endsAt) ->
                return Decision.Block(rule.apps.find(packageName)!!, BlockCause.ScheduleActive(rule, endsAt))
            }

        val today = Instant.ofEpochSecond(now).atZone(zone()).toLocalDate()
        val limits = rules.filterIsInstance<DailyLimit>()
        var ending: LimitEnding? = null
        limits.filter { today.dayOfWeek.value in it.days }.forEach { rule ->
            val used = if (rule.shared) rule.apps.distinctBy { it.packageName }.sumOf { state.usedSeconds[it.packageName] ?: 0 }
            else state.usedSeconds[packageName] ?: 0
            val left = rule.minutesPerDay * 60L - used
            if (left <= 0) {
                return Decision.Block(rule.apps.find(packageName)!!, BlockCause.LimitReached(rule, used))
            }
            boundaries += now + left
            val warn = rule.warnSeconds ?: return@forEach
            if (left > warn) boundaries += now + left - warn
            else if (left < (ending?.secondsLeft ?: Long.MAX_VALUE)) ending = LimitEnding(rule, rule.apps.find(packageName)!!, left)
        }

        rules.filterIsInstance<Schedule>().mapNotNullTo(boundaries) { schedules.nextStart(it, now) }
        // At midnight usage starts over and tomorrow's limits apply.
        if (limits.isNotEmpty()) boundaries += today.plusDays(1).atStartOfDay(zone()).toEpochSecond()

        val next = boundaries.minOrNull() ?: return Decision.Allow(null)
        // Midnight or a schedule may come first, and then the warning would be wrong.
        return allowUntil(next, now).copy(ending = ending?.takeIf { now + it.secondsLeft <= next })
    }

    private fun allowUntil(epochSeconds: Long, now: Long) = Decision.Allow((epochSeconds - now).coerceAtLeast(1))

    private fun List<AppRef>.find(packageName: String) = firstOrNull { it.packageName == packageName }
}
