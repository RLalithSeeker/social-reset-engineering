package com.socialreset.app.ui.focus

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.focus.FocusPhase
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.focus.FocusPreset
import com.socialreset.app.focus.FocusSession
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.ui.shell.decodeApps
import com.socialreset.app.ui.shell.encodeApps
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
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

val REGULAR_MINUTES = 5..720
val POMODORO_FOCUS = 5..180
val POMODORO_BREAK = 1..60
val POMODORO_ROUNDS = 1..12

data class FocusDraft(
    val pomodoro: Boolean = false,
    val minutes: Int = 45,
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val rounds: Int = 4,
    val name: String = "",
    val apps: List<AppRef> = emptyList(),
) {
    val plan: FocusPlan
        get() = if (pomodoro) FocusPlan.Pomodoro(focusMinutes, breakMinutes, rounds) else FocusPlan.Regular(minutes)
}

sealed interface FocusUi {
    data object Loading : FocusUi
    data class Setup(
        val draft: FocusDraft,
        val presets: List<FocusPreset>,
        val now: Long,
        /** Set after a tap on Start that could not work. */
        val noApps: Boolean = false,
        /** Set after a tap on Save preset without a name. */
        val noName: Boolean = false,
        val starting: Boolean = false,
    ) : FocusUi {
        val preset: FocusPreset?
            get() = presets.firstOrNull { it.name == draft.name.trim() && it.plan == draft.plan && it.apps.toSet() == draft.apps.toSet() }
    }

    data class Running(val session: FocusSession, val tick: FocusTick, val now: Long, val busy: Boolean = false) : FocusUi
    data class Done(val session: FocusSession, val focusedSeconds: Long, val weekSeconds: Long?, val starting: Boolean = false) : FocusUi
}

fun FocusPlan.focusSeconds(): Long = when (this) {
    is FocusPlan.Regular -> minutes * 60L
    is FocusPlan.Pomodoro -> focusMinutes * 60L * rounds
}

fun FocusPlan.totalSeconds(): Long = when (this) {
    is FocusPlan.Regular -> minutes * 60L
    is FocusPlan.Pomodoro -> focusSeconds() + breakMinutes * 60L * (rounds - 1)
}

/** One turn is 15 minutes, or one round. */
fun coilTurns(plan: FocusPlan): Float = when (plan) {
    is FocusPlan.Regular -> (plan.minutes / 15f).coerceIn(1f, 6f)
    is FocusPlan.Pomodoro -> plan.rounds.coerceAtMost(8).toFloat()
}

/** How much of the whole coil is wound. A break stands still at the end of its round. */
fun coilFraction(plan: FocusPlan, tick: FocusTick): Float = when {
    tick.phase == FocusPhase.DONE -> 1f
    plan is FocusPlan.Regular -> tick.fraction
    tick.phase == FocusPhase.BREAK -> tick.round.toFloat() / tick.rounds
    else -> (tick.round - 1 + tick.fraction) / tick.rounds
}

/** Everything still to come, later rounds and breaks included. */
fun secondsLeft(plan: FocusPlan, tick: FocusTick): Long = when (plan) {
    is FocusPlan.Regular -> tick.secondsLeftInPhase
    is FocusPlan.Pomodoro -> {
        val rounds = tick.rounds - tick.round
        val breaks = if (tick.phase == FocusPhase.BREAK) rounds - 1 else rounds
        tick.secondsLeftInPhase + rounds * plan.focusMinutes * 60L + breaks.coerceAtLeast(0) * plan.breakMinutes * 60L
    }
}

class FocusViewModel(
    private val focus: FocusManager,
    private val rules: RuleRepository,
    private val insights: InsightsRepository,
    private val time: TimeSource,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val draft = MutableStateFlow(restore())
    private val flags = MutableStateFlow(Flags())
    private val done = MutableStateFlow<FocusUi.Done?>(null)

    /** The finished session whose result was already put away. */
    private var closedId: String? = null

    private data class Flags(val busy: Boolean = false, val noApps: Boolean = false, val noName: Boolean = false)

    private val seconds: Flow<Long> = flow {
        while (true) {
            emit(time.wallClockSeconds())
            delay(1000)
        }
    }

    val state: StateFlow<FocusUi> = combine(
        combine(focus.current, done, ::Pair), draft, focus.presets, flags, seconds,
    ) { (session, done), draft, presets, flags, now ->
        val tick = session?.let(focus::tick)
        when {
            session != null && tick != null && tick.phase != FocusPhase.DONE -> FocusUi.Running(session, tick, now, flags.busy)
            session != null && tick != null && session.id != closedId -> FocusUi.Done(session, tick.focusedSeconds, null)
            done != null -> done.copy(starting = flags.busy)
            else -> FocusUi.Setup(draft, presets, now, flags.noApps, flags.noName, flags.busy)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), FocusUi.Loading)

    init {
        viewModelScope.launch {
            var last: FocusSession? = null
            focus.current.collect { session ->
                val before = last
                last = session
                if (session != null) done.value = null
                else if (before != null) finished(before)
            }
        }
        if (saved.get<Array<String>>(APPS) == null) viewModelScope.launch {
            // A starting point, not a decision: the apps the user already limits.
            val known = rules.observe().first().flatMap { it.apps }.distinctBy { it.packageName }
            if (draft.value.apps.isEmpty()) edit { it.copy(apps = known) }
        }
    }

    private suspend fun finished(session: FocusSession) {
        val tick = focus.tick(session)
        // Ended early: back to the setup, without a celebration.
        if (tick.phase != FocusPhase.DONE || session.id == closedId) return
        done.value = FocusUi.Done(session, tick.focusedSeconds, null)
        val today = Instant.ofEpochSecond(time.wallClockSeconds()).atZone(ZoneId.systemDefault()).toLocalDate()
        val week = try {
            insights.days(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), today).sumOf { it.focusSeconds }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        done.value = done.value?.copy(weekSeconds = week)
    }

    fun edit(change: (FocusDraft) -> FocusDraft) {
        draft.value = change(draft.value)
        flags.value = flags.value.copy(noApps = false, noName = false)
        save(draft.value)
    }

    fun use(preset: FocusPreset) = edit {
        when (val plan = preset.plan) {
            is FocusPlan.Regular -> it.copy(pomodoro = false, minutes = plan.minutes, name = preset.name, apps = preset.apps)
            is FocusPlan.Pomodoro -> it.copy(
                pomodoro = true, focusMinutes = plan.focusMinutes, breakMinutes = plan.breakMinutes, rounds = plan.rounds,
                name = preset.name, apps = preset.apps,
            )
        }
    }

    fun savePreset() {
        val now = draft.value
        val name = now.name.trim()
        if (name.isEmpty()) {
            flags.value = flags.value.copy(noName = true)
            return
        }
        once {
            val same = focus.presets.first().firstOrNull { it.name == name }
            focus.savePreset(FocusPreset(same?.id ?: java.util.UUID.randomUUID().toString(), name, now.plan, now.apps))
            edit { it.copy(name = name) }
        }
    }

    fun deletePreset(id: String) = once { focus.deletePreset(id) }

    fun start() {
        val now = draft.value
        if (now.apps.isEmpty()) {
            flags.value = flags.value.copy(noApps = true)
            return
        }
        once { focus.start(now.name, now.plan, now.apps) }
    }

    fun again(session: FocusSession) = once { focus.start(session.name, session.plan, session.apps) }

    fun closeDone(session: FocusSession) {
        closedId = session.id
        done.value = null
    }

    fun pause() = once { focus.pause() }
    fun resume() = once { focus.resume() }
    fun endEarly() = once { focus.endEarly() }

    private fun once(action: suspend () -> Unit) {
        if (flags.value.busy) return
        flags.value = flags.value.copy(busy = true)
        viewModelScope.launch {
            try {
                action()
            } finally {
                flags.value = flags.value.copy(busy = false)
            }
        }
    }

    private fun save(draft: FocusDraft) {
        saved[NUMBERS] = intArrayOf(if (draft.pomodoro) 1 else 0, draft.minutes, draft.focusMinutes, draft.breakMinutes, draft.rounds)
        saved[NAME] = draft.name
        saved[APPS] = encodeApps(draft.apps)
    }

    private fun restore(): FocusDraft {
        val numbers = saved.get<IntArray>(NUMBERS) ?: return FocusDraft()
        return FocusDraft(
            numbers[0] == 1, numbers[1], numbers[2], numbers[3], numbers[4],
            saved.get<String>(NAME).orEmpty(), decodeApps(saved[APPS]).orEmpty(),
        )
    }

    private companion object {
        const val NUMBERS = "numbers"
        const val NAME = "name"
        const val APPS = "apps"
    }
}
