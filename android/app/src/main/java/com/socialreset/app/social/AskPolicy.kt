package com.socialreset.app.social

/** Why nobody can be asked right now, and until when. */
data class NoAsking(val reason: Reason, val until: Long) {
    enum class Reason { SPENT, REFUSED, TOO_MANY }
}

/**
 * Many friends must not add up to many ways around a limit. What counts is the day and not the person: all friends together
 * can open only so much, and a no is a no from all of them for a while.
 */
object AskPolicy {
    /** Strict from the first day on, and gets stricter with the Keeper. */
    fun yesPerDay(strictness: Int): Int = listOf(5, 4, 3, 2, 1)[strictness.coerceIn(1, 5) - 1]

    /** Also counts what nobody answered: a friend's phone should not ring all day. */
    const val ASKS_PER_DAY = 10
    const val REFUSED_SECONDS = 30 * 60L

    /** [refusedUntil] is about the app that is asked for, the others about the whole day. */
    fun stop(yesToday: Int, yesPerDay: Int, asksToday: Int, refusedUntil: Long?, now: Long, midnight: Long): NoAsking? = when {
        yesToday >= yesPerDay -> NoAsking(NoAsking.Reason.SPENT, midnight)
        asksToday >= ASKS_PER_DAY -> NoAsking(NoAsking.Reason.TOO_MANY, midnight)
        refusedUntil != null && refusedUntil > now -> NoAsking(NoAsking.Reason.REFUSED, refusedUntil)
        else -> null
    }
}
