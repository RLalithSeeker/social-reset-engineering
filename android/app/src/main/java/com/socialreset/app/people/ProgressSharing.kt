package com.socialreset.app.people

import com.socialreset.app.core.model.Protocol
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.crypto.SignatureService
import com.socialreset.app.crypto.SignatureVerifier
import com.socialreset.app.data.db.dao.KeeperDao
import com.socialreset.app.data.db.dao.PeerProgressDao
import com.socialreset.app.data.db.entities.PeerProgressEntity
import com.socialreset.app.data.db.entities.SettingEntity
import com.socialreset.app.data.repository.PeerRepository
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.network.ApiClient
import com.socialreset.app.network.ProgressApi
import com.socialreset.app.network.RelayAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class PeerProgress(
    val peerDeviceId: String,
    val weekStart: LocalDate,
    val sessions: Int,
    val focusSeconds: Long,
    val holds: Int,
    val passes: Int,
    val checkIns: Int,
    val streak: Int,
    val updatedAt: Long,
)

/**
 * Weekly totals for paired people, off until the user turns it on. Counts of what was done in
 * this app only; screen time is not in the payload.
 */
class ProgressSharing(
    private val localDeviceId: () -> String,
    private val signer: SignatureService,
    private val api: ProgressApi,
    private val auth: RelayAuth,
    private val peerRepository: PeerRepository,
    private val dao: PeerProgressDao,
    private val settings: KeeperDao,
    private val insights: InsightsRepository,
    private val timeSource: TimeSource,
    scope: CoroutineScope,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    val enabled: StateFlow<Boolean> =
        settings.observe(ENABLED).map { it == "true" }.stateIn(scope, SharingStarted.Eagerly, false)

    /** What active peers shared with this phone. */
    val peers: Flow<List<PeerProgress>> = combine(dao.observeAll(), peerRepository.observeAll()) { rows, peers ->
        val active = peers.filter { it.isActive }.map { it.deviceId }.toSet()
        rows.filter { it.peerDeviceId in active }.map { it.toDomain() }
    }

    private val mutex = Mutex()

    /** Turning it off also removes what was already shared; if the relay is away, the next [sync] does it. */
    suspend fun setEnabled(on: Boolean) {
        settings.put(SettingEntity(ENABLED, on.toString()))
        if (on) settings.remove(DELETE_PENDING) else settings.put(SettingEntity(DELETE_PENDING, "true"))
        sync()
    }

    /** Stops sharing with one peer and drops their numbers. Call after the peer was revoked. */
    suspend fun forgetPeer(peerDeviceId: String) {
        dao.delete(peerDeviceId)
        // The relay can only remove everything at once; the next sync puts it back for the others.
        settings.put(SettingEntity(DELETE_PENDING, "true"))
        sync()
    }

    suspend fun sync(): Outcome<Unit> = mutex.withLock {
        try {
            if (settings.get(DELETE_PENDING) != null) {
                auth.call { api.deleteProgress(it) }
                settings.remove(DELETE_PENDING)
            }
            val peers = peerRepository.all().filter { it.isActive }
            if (peers.isEmpty()) return@withLock Outcome.Ok(Unit)
            var refused = 0
            if (settings.get(ENABLED) == "true") {
                val totals = totals()
                peers.forEach { peer ->
                    val payload = totals + ("recipientDeviceId" to peer.deviceId)
                    try {
                        auth.call { api.putProgress(it, peer.deviceId, payload, signer.sign(payload)) }
                    } catch (e: ApiClient.ApiException) {
                        // One peer the relay does not know as paired must not stop the others.
                        if (e.statusCode != 403 && e.statusCode != 404) throw e
                        refused++
                    }
                }
            }
            auth.call { api.getProgress(it) }.forEach { receive(it) }
            if (refused > 0) Outcome.Rejected(RejectionReason.UNKNOWN_PEER, "$refused not paired on the relay")
            else Outcome.Ok(Unit)
        } catch (e: IOException) {
            Outcome.Rejected(RejectionReason.NETWORK, "relay not reachable")
        } catch (e: ApiClient.ApiException) {
            Outcome.Rejected(RejectionReason.NETWORK, "relay answered ${e.statusCode}")
        }
    }

    private suspend fun totals(): Map<String, Any?> {
        val today = Instant.ofEpochSecond(timeSource.wallClockSeconds()).atZone(zone()).toLocalDate()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val days = insights.days(weekStart, today)
        return mapOf(
            "kind" to KIND,
            "v" to Protocol.VERSION,
            "senderDeviceId" to localDeviceId(),
            "weekStart" to weekStart.toString(),
            "sessions" to days.sumOf { it.sessions },
            "focusSeconds" to days.sumOf { it.focusSeconds },
            "holds" to days.sumOf { it.holds },
            "passes" to days.sumOf { it.passes },
            "checkIns" to days.sumOf { it.checkIns },
            "streak" to insights.streak(),
            "updatedAt" to timeSource.wallClockSeconds(),
        )
    }

    /** Stores an item only if a paired, active peer signed it for this phone and it is newer than what we have. */
    private suspend fun receive(item: ApiClient.ProgressItem) {
        val payload = item.payload
        val peer = peerRepository.byId(item.senderDeviceId)?.takeIf { it.isActive } ?: return
        if (payload["kind"] != KIND || payload["v"] != Protocol.VERSION.toLong()) return
        if (payload["senderDeviceId"] != peer.deviceId || payload["recipientDeviceId"] != localDeviceId()) return
        if (!SignatureVerifier.verify(peer.publicKey, payload, item.signature)) return

        fun number(key: String, max: Long) = (payload[key] as? Long)?.takeIf { it in 0..max }
        val row = PeerProgressEntity(
            peerDeviceId = peer.deviceId,
            weekStart = (payload["weekStart"] as? String)?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess } ?: return,
            sessions = number("sessions", MAX_COUNT)?.toInt() ?: return,
            focusSeconds = number("focusSeconds", 8 * 24 * 3600L) ?: return,
            holds = number("holds", MAX_COUNT)?.toInt() ?: return,
            passes = number("passes", MAX_COUNT)?.toInt() ?: return,
            checkIns = number("checkIns", MAX_COUNT)?.toInt() ?: return,
            streak = number("streak", MAX_COUNT)?.toInt() ?: return,
            updatedAt = number("updatedAt", timeSource.wallClockSeconds() + Protocol.CLOCK_SKEW_SECONDS) ?: return,
        )
        if (row.updatedAt > (dao.byPeer(peer.deviceId)?.updatedAt ?: -1)) dao.upsert(row)
    }

    private fun PeerProgressEntity.toDomain() = PeerProgress(
        peerDeviceId, LocalDate.parse(weekStart), sessions, focusSeconds, holds, passes, checkIns, streak, updatedAt,
    )

    private companion object {
        const val KIND = "PROGRESS"
        const val ENABLED = "progress.enabled"
        const val DELETE_PENDING = "progress.delete"
        const val MAX_COUNT = 100_000L
    }
}
