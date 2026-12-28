package com.socialreset.app.usage

import com.socialreset.app.core.time.TimeSource
import kotlin.math.abs

/**
 * Whether an app may stay open is asked at every change of the app in front, and each answer needs all events since last
 * night. They do not change any more, so they are kept, and Android is asked for the last ones only.
 */
class UsageEventCache(private val source: UsageEventSource, private val timeSource: TimeSource) : UsageEventSource {
    private val events = ArrayDeque<UsageEvent>()
    private var from = 0L
    private var to = 0L

    /** Android moves its old events when the clock is set. */
    private var clock = 0L

    override fun hasAccess() = source.hasAccess()

    @Synchronized
    override fun events(fromMillis: Long, toMillis: Long): List<UsageEvent> {
        if (toMillis - fromMillis > MAX_SPAN_MILLIS) return source.events(fromMillis, toMillis)
        val clockNow = timeSource.wallClockSeconds() * 1000 - timeSource.elapsedRealtimeMillis()
        val usable = events.isNotEmpty() && fromMillis >= from && toMillis >= to && toMillis - from <= MAX_SPAN_MILLIS &&
            abs(clockNow - clock) <= CLOCK_NOISE_MILLIS
        // An empty answer is not kept: before the first unlock after a start Android has none to give.
        if (usable) {
            // The last ones again: one may have been written down late.
            val again = maxOf(from, to - OVERLAP_MILLIS)
            while (events.isNotEmpty() && events.last().atMillis >= again) events.removeLast()
            add(again, toMillis)
        } else {
            events.clear()
            from = fromMillis
            clock = clockNow
            add(fromMillis, toMillis)
        }
        to = toMillis
        return events.filter { it.atMillis >= fromMillis }
    }

    private fun add(fromMillis: Long, toMillis: Long) {
        source.events(fromMillis, toMillis).sortedBy { it.atMillis }.forEach(events::addLast)
    }

    private companion object {
        /** A day and the look back before it, on the longest day of the year. */
        const val MAX_SPAN_MILLIS = 32 * 3600_000L
        const val OVERLAP_MILLIS = 60_000L

        /** One of the two clocks is read in whole seconds. */
        const val CLOCK_NOISE_MILLIS = 2_000L
    }
}
