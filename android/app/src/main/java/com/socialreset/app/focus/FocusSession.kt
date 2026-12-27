package com.socialreset.app.focus

import com.socialreset.app.core.time.Anchor
import com.socialreset.app.rules.AppRef
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface FocusPlan {
    @Serializable
    @SerialName("regular")
    data class Regular(val minutes: Int) : FocusPlan

    /** [rounds] focus blocks with a break between them; no break after the last one. */
    @Serializable
    @SerialName("pomodoro")
    data class Pomodoro(val focusMinutes: Int, val breakMinutes: Int, val rounds: Int) : FocusPlan

    val isValid: Boolean
        get() = when (this) {
            is Regular -> minutes in 1..720
            is Pomodoro -> focusMinutes in 1..180 && breakMinutes in 1..60 && rounds in 1..12
        }
}

enum class FocusPhase { FOCUS, BREAK, PAUSED, DONE }

data class FocusSession(
    val id: String,
    val name: String,
    val plan: FocusPlan,
    val apps: List<AppRef>,
    /** Unix seconds. */
    val startedAt: Long,
    /** Completed pauses, seconds. */
    val pausedSeconds: Long = 0,
    /** Offset from the start at which the current pause began; null when running. */
    val pausedAtOffset: Long? = null,
    val anchor: Anchor = Anchor(startedAt, 0, ""),
)

data class FocusTick(
    val phase: FocusPhase,
    /** 1-based. */
    val round: Int,
    val rounds: Int,
    /** While PAUSED: what is left of the phase that was interrupted. */
    val secondsLeftInPhase: Long,
    /** Unix seconds at which this phase ends (while PAUSED: if it resumed right now). */
    val endsAt: Long,
    /** Progress through the current phase, 0..1. */
    val fraction: Float,
    /** How much of the 10 minute pause allowance is left. */
    val pauseSecondsLeft: Long,
    /** Seconds of FOCUS completed so far, breaks and pauses excluded. */
    val focusedSeconds: Long,
)

data class FocusPreset(val id: String, val name: String, val plan: FocusPlan, val apps: List<AppRef>)

/** Pure session arithmetic. */
object FocusClock {
    const val MAX_PAUSE_SECONDS = 10 * 60L

    fun tick(session: FocusSession, secondsSinceStart: Long, nowEpochSeconds: Long): FocusTick {
        val pauseAllowance = (MAX_PAUSE_SECONDS - session.pausedSeconds).coerceAtLeast(0)
        val currentPause = session.pausedAtOffset?.let { (secondsSinceStart - it).coerceIn(0, pauseAllowance) } ?: 0
        val paused = session.pausedAtOffset != null && currentPause < pauseAllowance
        val active = (secondsSinceStart - session.pausedSeconds - currentPause).coerceAtLeast(0)

        val rounds = (session.plan as? FocusPlan.Pomodoro)?.rounds ?: 1
        var before = 0L
        var focused = 0L
        session.plan.phases().forEachIndexed { index, (phase, length) ->
            val into = active - before
            if (into < length) {
                if (phase == FocusPhase.FOCUS) focused += into
                return FocusTick(
                    phase = if (paused) FocusPhase.PAUSED else phase,
                    round = index / 2 + 1,
                    rounds = rounds,
                    secondsLeftInPhase = length - into,
                    endsAt = nowEpochSeconds + length - into,
                    fraction = into.toFloat() / length,
                    pauseSecondsLeft = pauseAllowance - currentPause,
                    focusedSeconds = focused,
                )
            }
            before += length
            if (phase == FocusPhase.FOCUS) focused += length
        }
        return FocusTick(FocusPhase.DONE, rounds, rounds, 0, nowEpochSeconds - (active - before), 1f, 0, focused)
    }

    private fun FocusPlan.phases(): List<Pair<FocusPhase, Long>> = when (this) {
        is FocusPlan.Regular -> listOf(FocusPhase.FOCUS to minutes * 60L)
        is FocusPlan.Pomodoro -> List(rounds * 2 - 1) {
            if (it % 2 == 0) FocusPhase.FOCUS to focusMinutes * 60L else FocusPhase.BREAK to breakMinutes * 60L
        }
    }
}
