package com.socialreset.app.focus

import com.socialreset.app.core.time.Anchor
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.core.time.anchor
import com.socialreset.app.core.time.secondsSince
import com.socialreset.app.data.db.dao.FocusDao
import com.socialreset.app.data.db.entities.FocusPresetEntity
import com.socialreset.app.data.db.entities.FocusSessionEntity
import com.socialreset.app.data.repository.appsFromJson
import com.socialreset.app.data.repository.planFromJson
import com.socialreset.app.data.repository.toJson
import com.socialreset.app.rules.AppRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * At most one session at a time. Its phase is computed from the start time, never counted
 * down, so it is right after a process death, a missed alarm or a clock change.
 */
class FocusManager(
    private val dao: FocusDao,
    private val timeSource: TimeSource,
) {
    private val _current = MutableStateFlow<FocusSession?>(null)

    /** Null when no session is running. A session past its end leaves here on the next [settle]. */
    val current: StateFlow<FocusSession?> = _current.asStateFlow()

    val presets: Flow<List<FocusPreset>> = dao.observePresets().map { rows ->
        rows.mapNotNull { row ->
            runCatching { FocusPreset(row.id, row.name, planFromJson(row.plan), appsFromJson(row.apps)) }.getOrNull()
        }
    }

    private val mutex = Mutex()

    /** Restores the session after a process start. One that ended meanwhile is left for [settle], whose caller tells the user. */
    suspend fun load() = mutex.withLock {
        if (_current.value == null) _current.value = dao.open()?.let { runCatching { it.toDomain() }.getOrNull() }
    }

    fun tick(session: FocusSession): FocusTick =
        FocusClock.tick(session, timeSource.secondsSince(session.anchor), timeSource.wallClockSeconds())

    /** Returns the running session unchanged when there is one. */
    suspend fun start(name: String, plan: FocusPlan, apps: List<AppRef>): FocusSession {
        require(plan.isValid) { "invalid focus plan" }
        settle()
        return mutex.withLock {
            _current.value?.let { return@withLock it }
            val anchor = timeSource.anchor()
            val session = FocusSession(
                id = UUID.randomUUID().toString(),
                name = name.trim().take(MAX_NAME).ifBlank { "Focus" },
                plan = plan,
                apps = apps.distinctBy { it.packageName },
                startedAt = anchor.wallSeconds,
                anchor = anchor,
            )
            keep(session)
            session
        }
    }

    /** No effect when already paused or when the 10 minute allowance is used up. */
    suspend fun pause() = mutex.withLock {
        val session = _current.value ?: return@withLock
        val tick = tick(session)
        if (tick.phase == FocusPhase.PAUSED || tick.phase == FocusPhase.DONE || tick.pauseSecondsLeft <= 0) return@withLock
        keep(session.closePause().copy(pausedAtOffset = timeSource.secondsSince(session.anchor)))
    }

    suspend fun resume() = mutex.withLock {
        val session = _current.value ?: return@withLock
        if (session.pausedAtOffset != null) keep(session.closePause())
    }

    /** The time already focused still counts; the session does not. */
    suspend fun endEarly() {
        if (settle() != null) return
        mutex.withLock { _current.value?.let { finish(it, completed = false) } }
    }

    /** Closes the session if its time is up and returns it; null when there was nothing to close. */
    suspend fun settle(): FocusSession? = mutex.withLock {
        _current.value?.takeIf { tick(it).phase == FocusPhase.DONE }?.also { finish(it, completed = true) }
    }

    suspend fun savePreset(preset: FocusPreset) {
        require(preset.plan.isValid) { "invalid focus plan" }
        dao.upsertPreset(FocusPresetEntity(preset.id, preset.name.trim().take(MAX_NAME), preset.plan.toJson(), preset.apps.toJson()))
    }

    suspend fun deletePreset(id: String) = dao.deletePreset(id)

    private suspend fun keep(session: FocusSession) {
        dao.upsert(session.toEntity(endedAt = null, completed = false, focusedSeconds = 0))
        _current.value = session
    }

    private suspend fun finish(session: FocusSession, completed: Boolean) {
        val tick = tick(session)
        val endedAt = if (completed) tick.endsAt else timeSource.wallClockSeconds()
        dao.upsert(session.toEntity(endedAt, completed, tick.focusedSeconds))
        _current.value = null
    }

    private fun FocusSession.closePause(): FocusSession {
        val began = pausedAtOffset ?: return this
        val length = (timeSource.secondsSince(anchor) - began).coerceAtLeast(0)
        return copy(
            pausedSeconds = (pausedSeconds + length).coerceAtMost(FocusClock.MAX_PAUSE_SECONDS),
            pausedAtOffset = null,
        )
    }

    private fun FocusSession.toEntity(endedAt: Long?, completed: Boolean, focusedSeconds: Long) = FocusSessionEntity(
        id = id,
        name = name,
        plan = plan.toJson(),
        apps = apps.toJson(),
        startedAt = startedAt,
        startedElapsedMillis = anchor.elapsedMillis,
        bootId = anchor.bootId,
        pausedSeconds = pausedSeconds,
        pausedAtOffset = pausedAtOffset,
        endedAt = endedAt,
        completed = completed,
        focusedSeconds = focusedSeconds,
    )

    private fun FocusSessionEntity.toDomain() = FocusSession(
        id = id,
        name = name,
        plan = planFromJson(plan),
        apps = appsFromJson(apps),
        startedAt = startedAt,
        pausedSeconds = pausedSeconds,
        pausedAtOffset = pausedAtOffset,
        anchor = Anchor(startedAt, startedElapsedMillis, bootId),
    )

    private companion object {
        const val MAX_NAME = 60
    }
}
