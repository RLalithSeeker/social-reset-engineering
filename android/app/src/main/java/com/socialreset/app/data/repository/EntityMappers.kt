package com.socialreset.app.data.repository

import com.socialreset.app.behavior.BehaviorEvent
import com.socialreset.app.core.logging.Log
import com.socialreset.app.core.model.ResetType
import com.socialreset.app.data.db.entities.BehaviorEventEntity
import com.socialreset.app.data.db.entities.ResetSessionEntity
import com.socialreset.app.data.db.entities.RuleEntity
import com.socialreset.app.data.db.entities.TrustedPeerEntity
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.Schedule
import com.socialreset.app.social.PeerStatus
import com.socialreset.app.social.ResetSession
import com.socialreset.app.social.ResetState
import com.socialreset.app.social.TrustedPeer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

internal fun List<AppRef>.toJson(): String = json.encodeToString(this)
internal fun appsFromJson(raw: String): List<AppRef> = json.decodeFromString(raw)
internal fun FocusPlan.toJson(): String = json.encodeToString(this)
internal fun planFromJson(raw: String): FocusPlan = json.decodeFromString(raw)

/** Null for a row that does not describe a valid rule; one bad row must not disarm the others. */
internal fun RuleEntity.toDomain(): Rule? = runCatching {
    val apps = appsFromJson(apps)
    val days = days.split(',').filter { it.isNotBlank() }.map { it.toInt() }.toSet()
    when (kind) {
        RuleEntity.LIMIT -> DailyLimit(name, apps, minutesPerDay!!, shared, days, enabled, id, policyId)
        RuleEntity.SCHEDULE -> Schedule(name, apps, startMinuteOfDay!!, endMinuteOfDay!!, days, enabled, id, policyId)
        else -> null
    }
}.onFailure { Log.e("Unreadable rule row", it) }.getOrNull()

internal fun Rule.toEntity(): RuleEntity {
    val limit = this as? DailyLimit
    val schedule = this as? Schedule
    return RuleEntity(
        id = id,
        kind = if (limit != null) RuleEntity.LIMIT else RuleEntity.SCHEDULE,
        name = name,
        apps = apps.toJson(),
        days = days.sorted().joinToString(","),
        enabled = enabled,
        policyId = policyId,
        minutesPerDay = limit?.minutesPerDay,
        shared = limit?.shared ?: false,
        startMinuteOfDay = schedule?.startMinuteOfDay,
        endMinuteOfDay = schedule?.endMinuteOfDay,
    )
}

internal fun BehaviorEventEntity.toDomain(): BehaviorEvent =
    BehaviorEvent(
        id = id,
        packageName = packageName,
        kind = BehaviorEvent.Kind.valueOf(kind),
        timestampSeconds = timestampSeconds,
        durationSeconds = durationSeconds,
        duringUnlockWindow = duringUnlockWindow,
    )

internal fun BehaviorEvent.toEntity(): BehaviorEventEntity =
    BehaviorEventEntity(
        id = id,
        packageName = packageName,
        kind = kind.name,
        timestampSeconds = timestampSeconds,
        durationSeconds = durationSeconds,
        duringUnlockWindow = duringUnlockWindow,
    )

internal fun TrustedPeerEntity.toDomain(): TrustedPeer =
    TrustedPeer(
        deviceId = deviceId,
        displayName = displayName,
        publicKey = publicKey,
        fingerprint = fingerprint,
        createdAt = createdAt,
        status = PeerStatus.valueOf(status),
        protocolVersion = protocolVersion,
    )

internal fun TrustedPeer.toEntity(): TrustedPeerEntity =
    TrustedPeerEntity(
        deviceId = deviceId,
        displayName = displayName,
        publicKey = publicKey,
        fingerprint = fingerprint,
        createdAt = createdAt,
        status = status.name,
        protocolVersion = protocolVersion,
    )

internal fun ResetSessionEntity.toDomain(): ResetSession =
    ResetSession(
        sessionId = sessionId,
        requesterDeviceId = requesterDeviceId,
        peerDeviceId = peerDeviceId,
        blockedPackage = blockedPackage,
        policyId = policyId,
        resetType = ResetType.valueOf(resetType),
        state = ResetState.valueOf(state),
        createdAt = createdAt,
        expiresAt = expiresAt,
        lastAcceptedSequence = lastAcceptedSequence,
        nextOutboundSequence = nextOutboundSequence,
        grantId = grantId,
        failureReason = failureReason,
        appLabel = appLabel,
        requestedSeconds = requestedSeconds,
    )

internal fun ResetSession.toEntity(): ResetSessionEntity =
    ResetSessionEntity(
        sessionId = sessionId,
        requesterDeviceId = requesterDeviceId,
        peerDeviceId = peerDeviceId,
        blockedPackage = blockedPackage,
        policyId = policyId,
        resetType = resetType.name,
        state = state.name,
        createdAt = createdAt,
        expiresAt = expiresAt,
        lastAcceptedSequence = lastAcceptedSequence,
        nextOutboundSequence = nextOutboundSequence,
        grantId = grantId,
        failureReason = failureReason,
        appLabel = appLabel,
        requestedSeconds = requestedSeconds,
    )
