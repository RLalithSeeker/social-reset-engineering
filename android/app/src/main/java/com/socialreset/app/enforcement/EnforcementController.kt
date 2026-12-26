package com.socialreset.app.enforcement

import com.socialreset.app.behavior.BehaviorEvent
import com.socialreset.app.behavior.BehaviorRepository
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.passes.PassManager
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Decision
import com.socialreset.app.rules.PolicyEngine
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.usage.UsageRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/** Gathers the current facts and asks [PolicyEngine]. */
class EnforcementController(
    private val rules: RuleRepository,
    private val passes: PassManager,
    private val focus: FocusManager,
    private val usage: UsageRepository,
    private val behavior: BehaviorRepository,
    private val timeSource: TimeSource,
    private val neverBlockable: () -> Set<String>,
    private val engine: PolicyEngine = PolicyEngine(),
) {
    /** Emits at once, and whenever rules, passes or the focus session change. */
    val changes: Flow<Unit> = combine(rules.observe(), passes.observeActive(), focus.current) { _, _, _ -> }

    private var lastBlocked: Pair<String, Long>? = null

    suspend fun evaluate(packageName: String): Decision {
        val active = rules.snapshot()
        val session = focus.current.value
        // Reading usage is the slow part; only a counting limit on this app needs it.
        val counts = active.any { rule ->
            rule is DailyLimit && rule.enabled && rule.minutesPerDay > 0 && rule.apps.any { it.packageName == packageName }
        }
        val used = if (counts) usage.todaySeconds() else emptyMap()
        return engine.decide(
            packageName,
            PolicyEngine.Snapshot(
                nowEpochSeconds = timeSource.wallClockSeconds(),
                rules = active,
                pass = passes.activeFor(packageName),
                focus = session,
                focusTick = session?.let(focus::tick),
                usedSeconds = used,
                neverBlockable = neverBlockable(),
            ),
        )
    }

    /** For the block screen: stays current while the screen is open, so it can close itself. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(packageName: String): Flow<Decision> = changes.transformLatest {
        while (true) {
            val decision = evaluate(packageName)
            emit(decision)
            val recheck = (decision as? Decision.Allow)?.recheckInSeconds ?: OBSERVE_SECONDS
            delay(recheck.coerceIn(1, OBSERVE_SECONDS) * 1000)
        }
    }.distinctUntilChanged()

    /** Feeds the habit score. One visit can raise several window events, so close ones count once. */
    suspend fun recordBlocked(packageName: String) {
        val now = timeSource.wallClockSeconds()
        val last = lastBlocked
        lastBlocked = packageName to now
        if (last != null && last.first == packageName && now - last.second in 0 until SAME_VISIT_SECONDS) return
        behavior.record(BehaviorEvent(packageName = packageName, kind = BehaviorEvent.Kind.FOREGROUND, timestampSeconds = now))
    }

    private companion object {
        const val OBSERVE_SECONDS = 15L
        const val SAME_VISIT_SECONDS = 5L
    }
}
