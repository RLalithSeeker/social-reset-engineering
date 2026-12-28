package com.socialreset.app.social

import com.socialreset.app.core.logging.Log
import com.socialreset.app.core.model.EventType
import com.socialreset.app.core.model.Protocol
import com.socialreset.app.core.model.ResetType
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.crypto.SignatureService
import com.socialreset.app.crypto.TokenValidator
import com.socialreset.app.data.repository.PeerRepository
import com.socialreset.app.data.repository.SessionRepository
import com.socialreset.app.network.ApiClient
import com.socialreset.app.network.RelayAuth
import com.socialreset.app.network.RelayEvent
import com.socialreset.app.network.ResetRelayApi
import com.socialreset.app.passes.PassManager
import com.socialreset.app.passes.PassSource
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.BlockCause
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

class ResetCoordinator(
    private val localDeviceId: () -> String,
    private val signer: SignatureService,
    private val auth: RelayAuth,
    private val relayApi: ResetRelayApi,
    private val peerRepository: PeerRepository,
    private val sessionRepository: SessionRepository,
    private val passManager: PassManager,
    private val timeSource: TimeSource,
    private val listener: Listener = object : Listener {},
    private val eventGuard: EventGuard = EventGuard(timeSource),
    private val verifier: ResetVerifier = FriendAcceptedVerifier(),
    private val sessionIdFactory: () -> String = { UUID.randomUUID().toString() },
    private val eventIdFactory: () -> String = { UUID.randomUUID().toString() },
    private val yesPerDay: suspend () -> Int = { AskPolicy.yesPerDay(3) },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    /** Told about things the user should hear of even when the app is not open. */
    interface Listener {
        fun onIncomingRequest(session: ResetSession, from: TrustedPeer) = Unit
        fun onAnswered(session: ResetSession, from: TrustedPeer, granted: Boolean) = Unit
    }

    /**
     * Acceptance and grant arrive back to back; without the lock the grant could be checked
     * against the state from before the acceptance and be thrown away.
     */
    private val mutex = Mutex()

    /** Requests from peers that still wait for this user's answer, newest first. */
    val incoming: Flow<List<ResetSession>> = sessionRepository.observeOpen().map { open ->
        open.filter {
            it.peerDeviceId == localDeviceId() && it.state == ResetState.WAITING_FOR_PEER &&
                it.expiresAt > timeSource.wallClockSeconds()
        }
    }

    /** This user's own requests that nobody has answered yet, newest first. */
    val outgoing: Flow<List<ResetSession>> = sessionRepository.observeOpen().map { open ->
        open.filter {
            it.requesterDeviceId == localDeviceId() && it.state != ResetState.UNLOCK_ACTIVE &&
                it.expiresAt > timeSource.wallClockSeconds()
        }
    }

    /** Null when a friend may be asked to open [blockedPackage]. */
    suspend fun whyNotAsk(blockedPackage: String): NoAsking? {
        val now = timeSource.wallClockSeconds()
        val today = Instant.ofEpochSecond(now).atZone(zone()).toLocalDate()
        val start = today.atStartOfDay(zone()).toEpochSecond()
        // A no from just before midnight still counts.
        val asked = sessionRepository.askedSince(localDeviceId(), minOf(start, now - 2 * Protocol.RESET_REQUEST_TTL_SECONDS))
        return AskPolicy.stop(
            yesToday = passManager.issuedBetween(start, now + 1).count { it.source == PassSource.PEER },
            yesPerDay = yesPerDay(),
            asksToday = asked.count { it.createdAt >= start && it.failureReason != NOT_SENT },
            refusedUntil = asked.filter { it.blockedPackage == blockedPackage && it.failureReason == DECLINED }.maxOfOrNull { it.expiresAt },
            now = now,
            midnight = today.plusDays(1).atStartOfDay(zone()).toEpochSecond(),
        )
    }

    /** Asks [peerDeviceId] to open [app] for [minutes]. The pass starts when their signed grant arrives. */
    suspend fun requestReset(peerDeviceId: String, app: AppRef, cause: BlockCause, minutes: Int): Outcome<ResetSession> =
        requestReset(peerDeviceId, app.packageName, cause.policyId, minutes * 60L, appLabel = app.label)

    suspend fun requestReset(
        peerDeviceId: String,
        blockedPackage: String,
        policyId: String,
        unlockSeconds: Long,
        resetType: ResetType = ResetType.FRIEND_ACCEPTED,
        appLabel: String? = null,
    ): Outcome<ResetSession> = online {
        val peer = peerRepository.byId(peerDeviceId)
            ?: return@online Outcome.Rejected(RejectionReason.UNKNOWN_PEER)
        if (!peer.isActive) return@online Outcome.Rejected(RejectionReason.PEER_REVOKED)
        whyNotAsk(blockedPackage)?.let { return@online Outcome.Rejected(RejectionReason.NOT_NOW, it.reason.name) }
        val before = sessionRepository.open().filter { it.requesterDeviceId == localDeviceId() && it.state != ResetState.UNLOCK_ACTIVE }

        val now = timeSource.wallClockSeconds()
        val sessionId = sessionIdFactory()
        val requestId = UUID.randomUUID().toString()
        val remote = auth.call { token ->
            relayApi.createResetSession(
                bearerToken = token,
                sessionId = sessionId,
                requesterDeviceId = localDeviceId(),
                peerDeviceId = peer.deviceId,
                blockedPackage = blockedPackage,
                resetType = resetType,
                ttlSeconds = Protocol.RESET_REQUEST_TTL_SECONDS.toInt(),
                requestId = requestId,
            )
        }
        val requested = ResetSession(
            sessionId = remote.sessionId,
            requesterDeviceId = localDeviceId(),
            peerDeviceId = peer.deviceId,
            blockedPackage = remote.blockedPackage,
            policyId = policyId,
            resetType = resetType,
            state = ResetState.REQUEST_CREATED,
            createdAt = now,
            expiresAt = remote.expiresAtEpochSeconds,
            appLabel = appLabel?.toLabel(),
            requestedSeconds = unlockSeconds.coerceIn(60, Protocol.MAX_GRANT_SECONDS),
        )
        val waiting = requested.transitionTo(ResetState.WAITING_FOR_PEER)
            ?: return@online Outcome.Rejected(RejectionReason.BAD_STATE)

        val event = signedEvent(
            type = EventType.RESET_REQUESTED,
            session = waiting,
            recipientDeviceId = peer.deviceId,
            payload = waiting.requestPayload(),
        )
        // Stored first: a quick peer must not answer a session this phone does not know yet.
        val sent = waiting.copy(nextOutboundSequence = waiting.nextOutboundSequence + 1)
        sessionRepository.upsert(sent)
        try {
            relay(event)
        } catch (e: Exception) {
            withContext(NonCancellable) {
                sessionRepository.upsert(sent.copy(state = ResetState.FAILED, failureReason = NOT_SENT))
            }
            throw e
        }
        // One question at a time: with two on their way, two people could say yes.
        before.forEach { withdraw(it) }
        Outcome.Ok(sent)
    }

    /** Opens the peer's app for [grantSeconds], at most 30 minutes. */
    suspend fun acceptRequest(sessionId: String, grantSeconds: Long = DEFAULT_GRANT_SECONDS): Outcome<ResetSession> =
        answer(sessionId) { session, requester ->
            val connectionVerified = session
                .transitionTo(ResetState.PEER_ACCEPTED)
                ?.transitionTo(ResetState.CONNECTION_ACTIVE)
                ?.transitionTo(ResetState.CONNECTION_VERIFIED)
                ?: return@answer Outcome.Rejected(RejectionReason.BAD_STATE, session.state.name)

            relay(
                signedEvent(
                    type = EventType.RESET_ACCEPTED,
                    session = connectionVerified,
                    recipientDeviceId = requester.deviceId,
                    payload = mapOf(
                        "acceptedAt" to timeSource.wallClockSeconds(),
                        "resetType" to session.resetType.name,
                    ),
                )
            )

            val grantIssued = connectionVerified.copy(nextOutboundSequence = connectionVerified.nextOutboundSequence + 1)
                .transitionTo(ResetState.GRANT_ISSUED)
                ?: return@answer Outcome.Rejected(RejectionReason.BAD_STATE, connectionVerified.state.name)
            val now = timeSource.wallClockSeconds()
            val grant = UnlockGrant(
                grantId = eventIdFactory(),
                sessionId = session.sessionId,
                targetDeviceId = requester.deviceId,
                policyId = session.policyId,
                packageName = session.blockedPackage,
                issuedAt = now,
                expiresAt = now + grantSeconds.coerceIn(60, Protocol.MAX_GRANT_SECONDS),
                resetType = session.resetType,
            )
            relay(
                signedEvent(
                    type = EventType.UNLOCK_GRANT,
                    session = grantIssued,
                    recipientDeviceId = requester.deviceId,
                    payload = grant.toEventPayload(signer),
                )
            )
            store(grantIssued.copy(nextOutboundSequence = grantIssued.nextOutboundSequence + 1, grantId = grant.grantId))
        }

    /** Says no. The requester is told; nothing opens. */
    suspend fun declineRequest(sessionId: String): Outcome<ResetSession> = answer(sessionId) { session, requester ->
        val declined = session.transitionTo(ResetState.CANCELLED)
            ?: return@answer Outcome.Rejected(RejectionReason.BAD_STATE, session.state.name)
        relay(signedEvent(EventType.RESET_REJECTED, session, requester.deviceId, emptyMap()))
        store(declined.copy(nextOutboundSequence = session.nextOutboundSequence + 1, failureReason = DECLINED))
    }

    /** Withdraws this user's own request. Works offline; the peer is told if possible. */
    suspend fun cancelRequest(sessionId: String): Outcome<ResetSession> = mutex.withLock {
        val session = sessionRepository.byId(sessionId) ?: return@withLock Outcome.Rejected(RejectionReason.UNKNOWN_SESSION)
        if (session.requesterDeviceId != localDeviceId()) return@withLock Outcome.Rejected(RejectionReason.WRONG_TARGET)
        withdraw(session)
    }

    private suspend fun withdraw(session: ResetSession): Outcome<ResetSession> {
        val cancelled = session.transitionTo(ResetState.CANCELLED)
            ?: return Outcome.Rejected(RejectionReason.BAD_STATE, session.state.name)
        return store(cancelled.copy(nextOutboundSequence = session.nextOutboundSequence + 1)).also {
            tell(signedEvent(EventType.RESET_CANCELLED, session, session.peerDeviceId, emptyMap()))
        }
    }

    /** Ends the trust at once, also offline. Open sessions with the peer die, and the peer is told if possible. */
    suspend fun revokePeer(peerDeviceId: String) = mutex.withLock {
        peerRepository.revoke(peerDeviceId)
        sessionRepository.open()
            .filter { (it.peerDeviceId == peerDeviceId || it.requesterDeviceId == peerDeviceId) && it.state != ResetState.UNLOCK_ACTIVE }
            .forEach { session ->
                sessionRepository.upsert(
                    session.copy(
                        state = ResetState.CANCELLED,
                        failureReason = "peer revoked",
                        nextOutboundSequence = session.nextOutboundSequence + 1,
                    )
                )
                tell(signedEvent(EventType.PEER_REVOKED, session, peerDeviceId, emptyMap()))
            }
    }

    /** Closes sessions whose time is over, so nothing stays "waiting" for ever. */
    suspend fun expireStale() = mutex.withLock {
        val now = timeSource.wallClockSeconds()
        sessionRepository.open().filter { it.expiresAt <= now }.forEach { session ->
            val done = session.state == ResetState.UNLOCK_ACTIVE || session.state == ResetState.GRANT_ISSUED
            sessionRepository.upsert(
                if (done) session.copy(state = ResetState.LOCKED)
                else session.copy(state = ResetState.FAILED, failureReason = "expired")
            )
            eventGuard.forgetSession(session.sessionId)
        }
        sessionRepository.pruneClosed(now - CLOSED_RETENTION_SECONDS)
    }

    private suspend fun answer(
        sessionId: String,
        reply: suspend (ResetSession, TrustedPeer) -> Outcome<ResetSession>,
    ): Outcome<ResetSession> = online {
        val session = sessionRepository.byId(sessionId)
            ?: return@online Outcome.Rejected(RejectionReason.UNKNOWN_SESSION)
        if (session.peerDeviceId != localDeviceId()) {
            return@online Outcome.Rejected(RejectionReason.WRONG_TARGET, "this device is not the requested peer")
        }
        if (session.expiresAt <= timeSource.wallClockSeconds()) return@online Outcome.Rejected(RejectionReason.EXPIRED)
        val requester = peerRepository.byId(session.requesterDeviceId)
            ?: return@online Outcome.Rejected(RejectionReason.UNKNOWN_PEER)
        if (!requester.isActive) return@online Outcome.Rejected(RejectionReason.PEER_REVOKED)
        // The acceptance and the grant must both go out, even if the screen that asked is closed.
        withContext(NonCancellable) { reply(session, requester) }
    }

    /** One operation at a time; trouble with the relay becomes a rejection instead of an exception. */
    private suspend fun online(block: suspend () -> Outcome<ResetSession>): Outcome<ResetSession> = mutex.withLock {
        try {
            block()
        } catch (e: IOException) {
            Outcome.Rejected(RejectionReason.NETWORK, "relay not reachable")
        } catch (e: ApiClient.ApiException) {
            Outcome.Rejected(RejectionReason.NETWORK, "relay answered ${e.statusCode}")
        }
    }

    private suspend fun relay(event: RelayEvent) {
        auth.call { token -> relayApi.relayEvent(token, event) }
    }

    /** Best effort: the local state is already right without it. */
    private suspend fun tell(event: RelayEvent) {
        try {
            relay(event)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Could not tell the peer: ${event.type}", e)
        }
    }

    suspend fun handleInbound(event: RelayEvent): Outcome<ResetSession> = mutex.withLock {
        val peer = peerRepository.byId(event.senderDeviceId)
            ?: return@withLock Outcome.Rejected(RejectionReason.UNKNOWN_PEER)
        val session = sessionRepository.byId(event.sessionId)
            ?: return@withLock acceptNewRequest(event, peer)
        // The guard only knows the sender is a trusted peer; it must also be the one in this session.
        if (peer.deviceId != session.peerDeviceId && peer.deviceId != session.requesterDeviceId) {
            return@withLock Outcome.Rejected(RejectionReason.UNKNOWN_PEER, "sender is not in this session")
        }

        when (val accepted = eventGuard.accept(event, session, peer, localDeviceId())) {
            is Outcome.Rejected -> accepted
            is Outcome.Ok -> applyAcceptedEvent(accepted.value, session.copy(lastAcceptedSequence = event.sequence), peer)
        }
    }

    private suspend fun acceptNewRequest(event: RelayEvent, peer: TrustedPeer): Outcome<ResetSession> {
        if (event.eventType != EventType.RESET_REQUESTED) {
            return Outcome.Rejected(RejectionReason.UNKNOWN_SESSION)
        }
        val proposed = event.toRequestedSession(localDeviceId())
            ?: return Outcome.Rejected(RejectionReason.MALFORMED)
        if (proposed.expiresAt <= timeSource.wallClockSeconds()) return Outcome.Rejected(RejectionReason.EXPIRED)
        return when (val accepted = eventGuard.accept(event, proposed, peer, localDeviceId())) {
            is Outcome.Rejected -> accepted
            is Outcome.Ok -> proposed.copy(
                state = ResetState.WAITING_FOR_PEER,
                lastAcceptedSequence = accepted.value.sequence,
            ).also {
                sessionRepository.upsert(it)
                listener.onIncomingRequest(it, peer)
            }.let { Outcome.Ok(it) }
        }
    }

    private suspend fun applyAcceptedEvent(
        event: RelayEvent,
        session: ResetSession,
        peer: TrustedPeer,
    ): Outcome<ResetSession> {
        val weAsked = session.requesterDeviceId == localDeviceId()
        val isAnswer = event.eventType in setOf(
            EventType.RESET_ACCEPTED, EventType.RESET_REJECTED, EventType.CONNECTION_VERIFIED, EventType.UNLOCK_GRANT,
        )
        if (isAnswer && !weAsked) return Outcome.Rejected(RejectionReason.WRONG_TARGET, "we did not ask")

        return when (event.eventType) {
            EventType.RESET_ACCEPTED -> handleAccepted(session, event)
            EventType.UNLOCK_GRANT -> handleGrant(session, event, peer)
            // From now on the expiry says how long the no lasts.
            EventType.RESET_REJECTED -> close(
                session.copy(expiresAt = timeSource.wallClockSeconds() + AskPolicy.REFUSED_SECONDS), ResetState.FAILED, DECLINED,
            ).also {
                if (it is Outcome.Ok) listener.onAnswered(it.value, peer, granted = false)
            }
            EventType.RESET_CANCELLED -> close(session, ResetState.CANCELLED, "withdrawn")
            EventType.PEER_REVOKED -> {
                peerRepository.revoke(peer.deviceId)
                store(session.copy(state = ResetState.FAILED, failureReason = "peer revoked"))
            }
            EventType.CONNECTION_VERIFIED -> {
                val verified = session.transitionTo(ResetState.CONNECTION_VERIFIED)
                    ?: return Outcome.Rejected(RejectionReason.BAD_STATE, session.state.name)
                store(verified)
            }
            EventType.RESET_REQUESTED -> store(session)
            null -> Outcome.Rejected(RejectionReason.MALFORMED, event.type)
        }
    }

    private suspend fun close(session: ResetSession, state: ResetState, reason: String): Outcome<ResetSession> {
        val closed = session.transitionTo(state) ?: return Outcome.Rejected(RejectionReason.BAD_STATE, session.state.name)
        return store(closed.copy(failureReason = reason))
    }

    private suspend fun handleAccepted(session: ResetSession, event: RelayEvent): Outcome<ResetSession> {
        val active = session
            .transitionTo(ResetState.PEER_ACCEPTED)
            ?.transitionTo(ResetState.CONNECTION_ACTIVE)
            ?: return Outcome.Rejected(RejectionReason.BAD_STATE, session.state.name)
        val evidence = VerificationEvidence(
            peerAcceptedEventId = event.eventId,
            peerAcceptedAt = event.payload.number("acceptedAt") ?: event.timestamp,
        )
        return when (val result = verifier.verify(active, evidence)) {
            is VerificationResult.Unverified -> {
                store(active.copy(state = ResetState.FAILED, failureReason = result.reason))
            }
            is VerificationResult.Verified -> {
                val verified = active.transitionTo(ResetState.CONNECTION_VERIFIED)
                    ?: return Outcome.Rejected(RejectionReason.BAD_STATE, active.state.name)
                store(verified)
            }
        }
    }

    private suspend fun handleGrant(
        session: ResetSession,
        event: RelayEvent,
        peer: TrustedPeer,
    ): Outcome<ResetSession> {
        val (grant, grantSignature) = UnlockGrant.fromEventPayload(event.payload)
            ?: return Outcome.Rejected(RejectionReason.MALFORMED, "unlock grant payload")
        val validation = TokenValidator(timeSource).validate(
            grant = grant,
            grantSignature = grantSignature,
            senderDeviceId = event.senderDeviceId,
            context = TokenValidator.Context(
                localDeviceId = localDeviceId(),
                peer = peer,
                sessionExists = true,
                sessionState = session.state,
                expectedPackage = session.blockedPackage,
                expectedPolicyId = session.policyId,
                grantAlreadyConsumed = passManager.hasConsumed(grant.grantId),
            ),
        )
        if (validation is Outcome.Rejected) return validation

        val grantIssued = session.transitionTo(ResetState.GRANT_ISSUED)
            ?: return Outcome.Rejected(RejectionReason.BAD_STATE, session.state.name)
        return when (val redeemed = passManager.redeem(grant)) {
            is Outcome.Rejected -> redeemed
            is Outcome.Ok -> {
                Log.i("Unlock grant redeemed for ${grant.packageName}")
                val active = grantIssued.transitionTo(ResetState.UNLOCK_ACTIVE)
                    ?: return Outcome.Rejected(RejectionReason.BAD_STATE, grantIssued.state.name)
                store(active.copy(grantId = grant.grantId))
                    .also { listener.onAnswered(active, peer, granted = true) }
            }
        }
    }

    private suspend fun store(session: ResetSession): Outcome<ResetSession> {
        sessionRepository.upsert(session)
        return Outcome.Ok(session)
    }

    private fun signedEvent(
        type: EventType,
        session: ResetSession,
        recipientDeviceId: String,
        payload: Map<String, Any?>,
    ): RelayEvent =
        RelayEvent.signed(
            signer = signer,
            type = type,
            sessionId = session.sessionId,
            senderDeviceId = localDeviceId(),
            recipientDeviceId = recipientDeviceId,
            sequence = session.nextOutboundSequence,
            timestampSeconds = timeSource.wallClockSeconds(),
            payload = payload,
            eventId = eventIdFactory(),
        )

    private fun ResetSession.transitionTo(state: ResetState): ResetSession? =
        (ResetStateMachine.transition(this, state) as? Outcome.Ok)?.value

    private fun ResetSession.requestPayload(): Map<String, Any?> = mapOf(
        "requesterDeviceId" to requesterDeviceId,
        "peerDeviceId" to peerDeviceId,
        "blockedPackage" to blockedPackage,
        "policyId" to policyId,
        "resetType" to resetType.name,
        "createdAt" to createdAt,
        "expiresAt" to expiresAt,
        "unlockSeconds" to requestedSeconds,
        "appLabel" to appLabel,
    )

    private fun RelayEvent.toRequestedSession(localDeviceId: String): ResetSession? {
        val requesterDeviceId = payload.string("requesterDeviceId") ?: senderDeviceId
        val peerDeviceId = payload.string("peerDeviceId") ?: recipientDeviceId
        if (requesterDeviceId != senderDeviceId || peerDeviceId != localDeviceId) return null
        return ResetSession(
            sessionId = sessionId,
            requesterDeviceId = requesterDeviceId,
            peerDeviceId = peerDeviceId,
            blockedPackage = payload.string("blockedPackage") ?: return null,
            policyId = payload.string("policyId") ?: return null,
            resetType = ResetType.entries.firstOrNull { it.name == payload.string("resetType") } ?: return null,
            state = ResetState.REQUEST_CREATED,
            createdAt = payload.number("createdAt") ?: timestamp,
            expiresAt = minOf(
                payload.number("expiresAt") ?: return null,
                timeSource.wallClockSeconds() + Protocol.RESET_REQUEST_TTL_SECONDS,
            ),
            appLabel = payload.string("appLabel")?.toLabel(),
            requestedSeconds = (payload.number("unlockSeconds") ?: DEFAULT_GRANT_SECONDS)
                .coerceIn(60, Protocol.MAX_GRANT_SECONDS),
        )
    }

    /** Text from another phone that ends up in a notification. */
    private fun String.toLabel(): String? = filterNot { it.isISOControl() }.trim().take(60).ifEmpty { null }

    private fun Map<String, Any?>.string(key: String): String? = this[key] as? String

    private fun Map<String, Any?>.number(key: String): Long? =
        (this[key] as? Long) ?: (this[key] as? Int)?.toLong()

    private companion object {
        const val DEFAULT_GRANT_SECONDS = 10 * 60L
        const val DECLINED = "declined"
        const val NOT_SENT = "not sent"
        const val CLOSED_RETENTION_SECONDS = 30 * 24 * 3600L
    }
}
