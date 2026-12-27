package com.socialreset.app.passes

import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.Anchor
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.core.time.sameBoot
import com.socialreset.app.core.time.secondsSince
import com.socialreset.app.data.db.dao.PassDao
import com.socialreset.app.data.db.entities.ConsumedGrantEntity
import com.socialreset.app.data.db.entities.PassEntity
import com.socialreset.app.social.UnlockGrant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import java.util.UUID
import kotlin.math.abs

/** The only way an app opens early. Passes count down on the monotonic clock. */
class PassManager(
    private val dao: PassDao,
    private val timeSource: TimeSource,
) {
    /** Emits again when a pass runs out, not only when one is added or ended. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeActive(): Flow<List<Pass>> = dao.observeOpen()
        .transformLatest { rows ->
            while (true) {
                val active = rows.active()
                emit(active)
                val next = active.minOfOrNull { it.expiresAt - timeSource.wallClockSeconds() } ?: break
                delay(next.coerceAtLeast(1) * 1000)
            }
        }
        .distinctUntilChanged()

    suspend fun active(): List<Pass> = dao.open().active()

    /** The pass that keeps [pkg] open longest, or null. */
    suspend fun activeFor(pkg: String): Pass? =
        active().filter { it.covers(pkg) }.maxByOrNull { it.expiresAt }

    suspend fun grantKeeper(pkg: String, minutes: Int): Pass =
        start(pkg, PassSource.KEEPER, minutes.coerceIn(1, MAX_KEEPER_MINUTES) * 60L)

    /** [minutes] must be one of [EMERGENCY_MINUTES]. Opens every app. */
    suspend fun startEmergency(minutes: Int): Pass {
        require(minutes in EMERGENCY_MINUTES) { "emergency pass length must be one of $EMERGENCY_MINUTES" }
        return start(null, PassSource.EMERGENCY, minutes * 60L)
    }

    /** Spends a grant that already passed TokenValidator. A grant works once. */
    suspend fun redeem(grant: UnlockGrant): Outcome<Pass> {
        val now = timeSource.wallClockSeconds()
        val seconds = minOf(grant.durationSeconds, grant.expiresAt - now)
        if (hasConsumed(grant.grantId)) return Outcome.Rejected(RejectionReason.REPLAYED)
        if (seconds <= 0) return Outcome.Rejected(RejectionReason.EXPIRED)
        val pass = newPass(grant.packageName, PassSource.PEER, seconds)
        val consumed = ConsumedGrantEntity(grant.grantId, grant.sessionId, grant.packageName, now, grant.expiresAt)
        return if (dao.redeem(consumed, pass)) Outcome.Ok(pass.toDomain(seconds))
        else Outcome.Rejected(RejectionReason.REPLAYED)
    }

    suspend fun hasConsumed(grantId: String): Boolean = dao.consumedGrant(grantId) != null

    suspend fun end(id: String) = dao.end(id, timeSource.wallClockSeconds())

    /** Here [Pass.expiresAt] is the real end, also for one that was ended by hand. */
    suspend fun issuedBetween(fromEpochSeconds: Long, untilEpochSeconds: Long): List<Pass> =
        dao.issuedBetween(fromEpochSeconds, untilEpochSeconds)
            .map { Pass(it.id, it.packageName, PassSource.valueOf(it.source), it.issuedAt, minOf(it.expiresAt, it.endedAt ?: it.expiresAt)) }

    /** Closes rows that ran out, so the live query stays small. Consumed grants outlive their expiry. */
    suspend fun prune() {
        val now = timeSource.wallClockSeconds()
        dao.open().filter { it.secondsLeft() <= 0 }.forEach { dao.end(it.id, minOf(now, it.expiresAt)) }
        dao.pruneConsumed(now - CONSUMED_RETENTION_SECONDS)
    }

    private suspend fun start(pkg: String?, source: PassSource, seconds: Long): Pass {
        val pass = newPass(pkg, source, seconds)
        dao.insert(pass)
        return pass.toDomain(seconds)
    }

    private fun newPass(pkg: String?, source: PassSource, seconds: Long): PassEntity {
        val now = timeSource.wallClockSeconds()
        return PassEntity(
            id = UUID.randomUUID().toString(),
            packageName = pkg,
            source = source.name,
            issuedAt = now,
            expiresAt = now + seconds,
            issuedElapsedMillis = timeSource.elapsedRealtimeMillis(),
            bootId = timeSource.bootId(),
            endedAt = null,
        )
    }

    private fun List<PassEntity>.active(): List<Pass> =
        mapNotNull { row -> row.secondsLeft().takeIf { it > 0 }?.let { left -> row.toDomain(left) } }.sortedBy { it.expiresAt }

    private fun PassEntity.secondsLeft(): Long {
        val anchor = Anchor(issuedAt, issuedElapsedMillis, bootId)
        // After a reboot only an emergency pass goes on, and only if the clock did not run backwards.
        if (!timeSource.sameBoot(anchor) &&
            (source != PassSource.EMERGENCY.name || timeSource.wallClockSeconds() < issuedAt)
        ) return 0
        return (expiresAt - issuedAt) - timeSource.secondsSince(anchor)
    }

    private fun PassEntity.toDomain(secondsLeft: Long): Pass {
        val expiry = timeSource.wallClockSeconds() + secondsLeft
        // The two clocks round differently; only move the expiry when the wall clock really changed.
        val shown = if (abs(expiry - expiresAt) <= 2) expiresAt else expiry
        return Pass(id, packageName, PassSource.valueOf(source), issuedAt, shown)
    }

    companion object {
        val EMERGENCY_MINUTES = listOf(30, 60, 240, 1440)
        private const val MAX_KEEPER_MINUTES = 30
        private const val CONSUMED_RETENTION_SECONDS = 7 * 24 * 3600L
    }
}
