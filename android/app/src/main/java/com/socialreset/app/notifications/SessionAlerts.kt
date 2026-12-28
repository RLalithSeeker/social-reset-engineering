package com.socialreset.app.notifications

import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.data.db.dao.KeeperDao
import com.socialreset.app.data.db.entities.SettingEntity
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.focus.FocusPhase
import com.socialreset.app.focus.FocusSession
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Tells the user when a focus phase changes, a session ends, or a pass is about to end.
 *
 * Works from the current state, so being late, called twice, or restarted never repeats an
 * alert. A coroutine is exact while the phone is awake; [wakeIn] arms an alarm for when it sleeps.
 */
class SessionAlerts(
    private val focus: FocusManager,
    private val passes: PassManager,
    private val store: KeeperDao,
    private val timeSource: TimeSource,
    private val sink: Sink,
    private val wakeIn: (seconds: Long?) -> Unit,
) {
    interface Sink {
        fun focusPhaseChanged(session: FocusSession, tick: FocusTick)
        fun focusFinished(session: FocusSession)

        /** The state itself, after every change. Null when there is no session. */
        fun focusNow(session: FocusSession?, tick: FocusTick?)
        fun passEnding(pass: Pass, secondsLeft: Long)
    }

    private val mutex = Mutex()

    /** Runs until cancelled. */
    suspend fun run() {
        combine(focus.current, passes.observeActive()) { _, _ -> }.collectLatest {
            while (true) {
                val next = check()
                wakeIn(next)
                delay((next ?: break) * 1000)
            }
        }
    }

    /** Sends what is due; returns the seconds until something can be due again. */
    suspend fun check(): Long? = mutex.withLock {
        focus.settle()?.let(sink::focusFinished)
        listOfNotNull(checkFocus(), checkPasses()).minOrNull()?.coerceAtLeast(1)
    }

    private suspend fun checkFocus(): Long? {
        val session = focus.current.value
        val tick = session?.let(focus::tick)
        sink.focusNow(session, tick)
        if (session == null || tick == null) return null
        if (tick.phase == FocusPhase.PAUSED) return tick.pauseSecondsLeft
        val phase = "${session.id}/${tick.round}/${tick.phase}"
        val seen = store.get(FOCUS)
        if (seen != phase) {
            store.put(SettingEntity(FOCUS, phase))
            // The first phase starts because the user just tapped start.
            if (seen?.startsWith("${session.id}/") == true) sink.focusPhaseChanged(session, tick)
        }
        return tick.secondsLeftInPhase
    }

    private suspend fun checkPasses(): Long? {
        val now = timeSource.wallClockSeconds()
        return passes.active().mapNotNull { pass ->
            val left = pass.expiresAt - now
            when {
                // Too short for a warning to be useful.
                pass.expiresAt - pass.issuedAt <= 2 * WARN_SECONDS -> null
                left > WARN_SECONDS -> left - WARN_SECONDS
                else -> {
                    if (store.get(PASS) != pass.id) {
                        store.put(SettingEntity(PASS, pass.id))
                        sink.passEnding(pass, left)
                    }
                    null
                }
            }
        }.minOrNull()
    }

    private companion object {
        const val WARN_SECONDS = 60L
        const val FOCUS = "alerts.focus"
        const val PASS = "alerts.pass"
    }
}
