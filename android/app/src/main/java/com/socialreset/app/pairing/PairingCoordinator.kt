package com.socialreset.app.pairing

import com.socialreset.app.core.model.Protocol
import com.socialreset.app.crypto.DeviceIdentityManager
import com.socialreset.app.crypto.FingerprintFormatter
import com.socialreset.app.crypto.KeyAgreementService
import com.socialreset.app.data.repository.PeerRepository
import com.socialreset.app.network.ApiClient
import com.socialreset.app.network.RelayAuth
import com.socialreset.app.social.PeerStatus
import com.socialreset.app.social.TrustedPeer
import java.time.Instant

class PairingCoordinator(
    private val identity: DeviceIdentityManager,
    private val keyAgreement: KeyAgreementService,
    private val apiClient: ApiClient,
    private val auth: RelayAuth,
    private val peerRepository: PeerRepository,
    private val now: () -> Long = { Instant.now().epochSecond },
) {
    data class CreatedPairing(
        val sessionId: String,
        val code: String,
        val expiresAtEpochSeconds: Long,
    ) {
        /** One string for a QR code or a message: carries both the session and the code. */
        val invite: String get() = PairingInvite(sessionId, code).toUri()
    }

    data class PendingPeer(
        val sessionId: String,
        val peerDeviceId: String,
        val peerDisplayName: String,
        val peerSigningPublicKey: String,
        val fingerprint: String,
    )

    private var createdEphemeral: KeyAgreementService.Ephemeral? = null
    private var pendingPeer: PendingPeer? = null

    val localDeviceId: String get() = identity.deviceId
    val ownFingerprint: String get() = identity.ownFingerprint()

    /** The name peers see. Blank until the user picked one. */
    val displayName: String get() = identity.displayName

    /** True once the user has picked a name. The relay hears of it only when there is something to ask it. */
    val isRegistered: Boolean get() = identity.displayName.isNotBlank()

    /** Stays on this phone until the next sign-in to the relay. People who are paired already keep the name they know. */
    fun rename(name: String) {
        identity.displayName = name.trim()
        auth.invalidate()
    }

    /** Sets the name peers see and signs this phone in to the relay. */
    suspend fun register(displayName: String): String {
        rename(displayName)
        auth.token()
        return identity.deviceId
    }

    suspend fun createPairing(): CreatedPairing {
        val ephemeral = keyAgreement.newEphemeral()
        createdEphemeral = ephemeral
        val session = auth.call { apiClient.createPairingSession(it, creatorEphemeralPublicKey = ephemeral.publicKeyB64) }
        return CreatedPairing(
            sessionId = session.sessionId,
            code = PairingInvite.create(session.sessionId, session.code).code,
            expiresAtEpochSeconds = session.expiresAtEpochSeconds,
        )
    }

    /** The peer still has to be confirmed by comparing fingerprints. */
    suspend fun joinPairing(invite: PairingInvite): PendingPeer {
        val ephemeral = keyAgreement.newEphemeral()
        val response = auth.call { token ->
            apiClient.joinPairingSession(
                bearerToken = token,
                pairingSessionId = invite.sessionId,
                code = invite.relayCode,
                deviceId = identity.deviceId,
                signingPublicKey = identity.publicKey(),
                ephemeralPublicKey = ephemeral.publicKeyB64,
            )
        }
        return buildPendingPeer(
            sessionId = invite.sessionId,
            code = invite.code,
            ephemeral = ephemeral,
            response = response,
        ).also { pendingPeer = it }
    }

    /** The relay answers 409 until the other phone has joined, 410 once the invite has expired. */
    suspend fun completeCreatedPairing(sessionId: String, code: String): PendingPeer {
        val ephemeral = createdEphemeral ?: error("Create a pairing on this device first.")
        val response = auth.call { apiClient.completePairingSession(it, sessionId.trim()) }
        return buildPendingPeer(
            sessionId = response.sessionId,
            code = code.trim(),
            ephemeral = ephemeral,
            response = response,
        ).also { pendingPeer = it }
    }

    /** Forgets a peer whose fingerprint did not match. */
    fun rejectPendingPeer() {
        pendingPeer = null
    }

    suspend fun confirmPendingPeer(): TrustedPeer {
        val pending = pendingPeer ?: error("No pending peer to confirm.")
        val peer = TrustedPeer(
            deviceId = pending.peerDeviceId,
            displayName = pending.peerDisplayName,
            publicKey = pending.peerSigningPublicKey,
            fingerprint = pending.fingerprint,
            createdAt = now(),
            status = PeerStatus.ACTIVE,
            protocolVersion = Protocol.VERSION,
        )
        pendingPeer = null
        check(peerRepository.upsertPinned(peer)) { "This device id was paired before with a different key." }
        return peer
    }

    private fun buildPendingPeer(
        sessionId: String,
        code: String,
        ephemeral: KeyAgreementService.Ephemeral,
        response: ApiClient.PairingStatus,
    ): PendingPeer {
        val peerDeviceId = response.peerDeviceId ?: error("Relay did not return peer device id.")
        check(peerDeviceId != identity.deviceId) { "This invite was made on this phone." }
        val peerSigningKey = response.peerSigningPublicKey ?: error("Relay did not return peer signing key.")
        val peerEphemeralKey = response.peerEphemeralPublicKey ?: error("Relay did not return peer ephemeral key.")
        val sessionKey = ephemeral.deriveSessionKey(
            peerPublicKeyB64 = peerEphemeralKey,
            pairingCode = code,
            pairingSessionId = sessionId,
            localDeviceId = identity.deviceId,
            peerDeviceId = peerDeviceId,
        ) ?: error("Could not derive pairing session key.")
        return PendingPeer(
            sessionId = sessionId,
            peerDeviceId = peerDeviceId,
            peerDisplayName = response.peerDisplayName?.ifBlank { peerDeviceId } ?: peerDeviceId,
            peerSigningPublicKey = peerSigningKey,
            fingerprint = FingerprintFormatter.forTranscript(
                localPublicKeyB64 = identity.publicKey(),
                peerPublicKeyB64 = peerSigningKey,
                sessionKey = sessionKey,
            ),
        )
    }
}
