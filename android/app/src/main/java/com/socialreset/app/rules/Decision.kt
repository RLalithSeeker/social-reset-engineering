package com.socialreset.app.rules

import com.socialreset.app.focus.FocusSession

sealed interface BlockCause {
    data class LimitReached(val rule: DailyLimit, val usedSeconds: Long) : BlockCause
    data class ScheduleActive(val rule: Schedule, val endsAtEpochSeconds: Long) : BlockCause
    data class InFocus(val session: FocusSession) : BlockCause

    /** What a peer's grant for this block must be bound to. */
    val policyId: String
        get() = when (this) {
            is LimitReached -> rule.policyId
            is ScheduleActive -> rule.policyId
            is InFocus -> "focus-${session.id}"
        }
}

/** The minutes of [rule] are nearly used up, and nothing else closes [app] before. */
data class LimitEnding(val rule: DailyLimit, val app: AppRef, val secondsLeft: Long)

sealed interface Decision {
    /** Null recheck: nothing but a change of rules, passes or focus can turn this into a block. */
    data class Allow(val recheckInSeconds: Long?, val ending: LimitEnding? = null) : Decision
    data class Block(val app: AppRef, val cause: BlockCause) : Decision
}
