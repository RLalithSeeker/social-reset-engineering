package com.socialreset.app.usage

data class UsageEvent(val type: Type, val packageName: String, val className: String, val atMillis: Long) {
    enum class Type { RESUMED, PAUSED, STOPPED, SCREEN_OFF, SHUTDOWN, STARTUP }
}

data class UsageInterval(val packageName: String, val fromMillis: Long, val toMillis: Long)

/**
 * Turns an event stream into the stretches of time each package was on screen.
 *
 * A package counts from the moment its first activity resumes until its last one is gone, so
 * moving between two activities of one app neither splits nor double-counts the time.
 */
object UsageFolder {
    fun fold(events: List<UsageEvent>, fromMillis: Long, toMillis: Long): List<UsageInterval> {
        val intervals = mutableListOf<UsageInterval>()
        val open = mutableMapOf<String, OpenApp>()
        val seen = mutableSetOf<String>()
        val pausedNotStopped = mutableMapOf<Pair<String, String>, Int>()
        var interrupted = false
        var lastAt = fromMillis

        fun close(pkg: String, at: Long) {
            val app = open.remove(pkg) ?: return
            if (at > app.since) intervals += UsageInterval(pkg, app.since, at)
        }

        fun closeAll(at: Long) = open.keys.toList().forEach { close(it, at) }

        for (event in events.sortedBy { it.atMillis }) {
            val at = event.atMillis.coerceIn(fromMillis, toMillis)
            val pkg = event.packageName
            val activity = pkg to event.className
            when (event.type) {
                UsageEvent.Type.RESUMED -> open.getOrPut(pkg) { OpenApp(at) }.activities += event.className

                UsageEvent.Type.PAUSED -> {
                    pausedNotStopped.merge(activity, 1, Int::plus)
                    val app = open[pkg]
                    if (app != null) {
                        app.activities -= event.className
                        if (app.activities.isEmpty()) close(pkg, at)
                    } else if (pkg !in seen && !interrupted) {
                        // It was already on screen when the stream begins.
                        intervals += UsageInterval(pkg, fromMillis, at)
                    }
                }

                UsageEvent.Type.STOPPED -> {
                    // Usually the late echo of a pause; the same activity class may be on screen again.
                    val echoes = pausedNotStopped[activity] ?: 0
                    if (echoes > 0) {
                        pausedNotStopped[activity] = echoes - 1
                    } else {
                        open[pkg]?.let {
                            it.activities -= event.className
                            if (it.activities.isEmpty()) close(pkg, at)
                        }
                    }
                }

                UsageEvent.Type.SCREEN_OFF, UsageEvent.Type.SHUTDOWN -> {
                    closeAll(at)
                    interrupted = true
                }

                UsageEvent.Type.STARTUP -> {
                    // Power was lost without a shutdown event: nothing after the last sign of life counts.
                    closeAll(lastAt)
                    interrupted = true
                }
            }
            if (pkg.isNotEmpty()) seen += pkg
            lastAt = at
        }
        closeAll(toMillis)
        return intervals.filter { it.toMillis > it.fromMillis }
    }

    private class OpenApp(val since: Long, val activities: MutableSet<String> = mutableSetOf())
}
