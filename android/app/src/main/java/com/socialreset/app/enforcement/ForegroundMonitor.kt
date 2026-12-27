package com.socialreset.app.enforcement

import com.socialreset.app.rules.Decision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Knows which app is in front and keeps asking whether it may stay there: when it appears, at
 * the moment the decision runs out, when rules, passes or focus change, and when the screen
 * comes on. Not thread safe; [scope] and all callers must share one thread.
 */
class ForegroundMonitor(
    private val scope: CoroutineScope,
    private val ownPackage: String,
    /** Windows on top of an app that do not replace it: keyboards and system UI. */
    private val ignored: (String) -> Boolean,
    private val evaluate: suspend (String) -> Decision,
    /** Everything on screen: in split screen a second app is open without being the latest. */
    private val onScreen: suspend () -> List<String> = { emptyList() },
    private val block: (Decision.Block) -> Unit,
    private val blockIsUp: () -> Boolean = { false },
    /** The block screen did not come up; get the app out of the way some other way. */
    private val leave: () -> Unit,
) {
    var current: String? = null
        private set

    private var screenOn = true
    private var job: Job? = null
    private var evaluating = false

    fun follow(changes: Flow<Unit>): Job = scope.launch { changes.collect { check() } }

    fun onForeground(packageName: String) {
        if (packageName.isBlank() || ignored(packageName)) return
        // An app that fires windows faster than we can look must not keep cancelling the look.
        if (packageName == current && evaluating) return
        current = packageName
        check()
    }

    fun onScreen(on: Boolean) {
        screenOn = on
        if (on) check() else stop()
    }

    fun check() {
        stop()
        val app = current ?: return
        // Our own screens, the block screen included, are never judged.
        if (app == ownPackage || !screenOn) return
        job = scope.launch { watch(app) }
    }

    private suspend fun watch(app: String) {
        var shown = 0
        while (true) {
            evaluating = true
            val decision = try {
                judge(app)
            } finally {
                evaluating = false
            }
            when (decision) {
                is Decision.Allow -> {
                    val seconds = decision.recheckInSeconds ?: return
                    delay(seconds.coerceIn(1, MAX_WAIT_SECONDS) * 1000)
                }
                is Decision.Block -> {
                    if (shown == MAX_SHOWS) return leave()
                    block(decision)
                    shown++
                    // Once our screen is up it becomes the current app and this loop is cancelled.
                    delay(SHOW_GRACE_MILLIS)
                    // An app that starts slowly reports its window after ours is up already.
                    if (blockIsUp()) {
                        current = ownPackage
                        return
                    }
                }
            }
        }
    }

    /** The first block among the visible apps, or else the soonest moment one of them can run out. */
    private suspend fun judge(app: String): Decision {
        var recheck: Long? = null
        for (visible in listOf(app) + (onScreen() - app).filterNot { it == ownPackage || ignored(it) }) {
            when (val decision = evaluate(visible)) {
                is Decision.Block -> return decision
                is Decision.Allow -> recheck = listOfNotNull(recheck, decision.recheckInSeconds).minOrNull()
            }
        }
        return Decision.Allow(recheck)
    }

    private fun stop() {
        job?.cancel()
        job = null
        evaluating = false
    }

    private companion object {
        /** Also bounds how long a change of the clock or time zone can go unnoticed. */
        const val MAX_WAIT_SECONDS = 5 * 60L
        const val SHOW_GRACE_MILLIS = 2_000L
        const val MAX_SHOWS = 2
    }
}
