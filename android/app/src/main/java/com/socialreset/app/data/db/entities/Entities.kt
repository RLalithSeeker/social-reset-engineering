package com.socialreset.app.data.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Storage shapes. They are deliberately separate from the domain models: the domain types
 * are what the security logic reasons about, these are what SQLite happens to hold, and
 * conflating the two makes a schema change a protocol change.
 */

/** Both rule kinds in one table; [kind] says which of the nullable columns apply. */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val name: String,
    /** JSON list of AppRef. */
    val apps: String,
    /** Comma-separated ISO day numbers, 1 = Monday. */
    val days: String,
    val enabled: Boolean,
    val policyId: String,
    val minutesPerDay: Int?,
    val shared: Boolean,
    val startMinuteOfDay: Int?,
    val endMinuteOfDay: Int?,
) {
    companion object {
        const val LIMIT = "LIMIT"
        const val SCHEDULE = "SCHEDULE"
    }
}

@Entity(tableName = "trusted_peers")
data class TrustedPeerEntity(
    @PrimaryKey val deviceId: String,
    val displayName: String,
    val publicKey: String,
    val fingerprint: String,
    val createdAt: Long,
    val status: String,
    val protocolVersion: Int,
)

@Entity(
    tableName = "reset_sessions",
    indices = [Index("peerDeviceId"), Index("blockedPackage")],
)
data class ResetSessionEntity(
    @PrimaryKey val sessionId: String,
    val requesterDeviceId: String,
    val peerDeviceId: String,
    val blockedPackage: String,
    val policyId: String,
    val resetType: String,
    val state: String,
    val createdAt: Long,
    val expiresAt: Long,
    val lastAcceptedSequence: Int,
    val nextOutboundSequence: Int,
    val grantId: String?,
    val failureReason: String?,
    /** What the requester calls the app; the peer may not have it installed. */
    val appLabel: String?,
    @ColumnInfo(defaultValue = "600") val requestedSeconds: Long,
)

@Entity(
    tableName = "behavior_events",
    indices = [Index("packageName"), Index("timestampSeconds")],
)
data class BehaviorEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val kind: String,
    val timestampSeconds: Long,
    val durationSeconds: Long?,
    val duringUnlockWindow: Boolean,
)

/**
 * Grants that have already been redeemed. Kept past their expiry so a replayed grant is
 * still rejected as REPLAYED rather than merely EXPIRED, which is a much clearer signal
 * when reading diagnostics.
 */
@Entity(tableName = "consumed_grants")
data class ConsumedGrantEntity(
    @PrimaryKey val grantId: String,
    val sessionId: String,
    val packageName: String,
    val consumedAt: Long,
    val expiresAt: Long,
)

/**
 * Every pass ever started; the live ones are those not ended whose countdown is running.
 *
 * Wall clock is for display and history, elapsed-realtime plus [bootId] is what the countdown
 * uses, so editing the system clock cannot extend a pass.
 */
@Entity(tableName = "passes", indices = [Index("issuedAt")])
data class PassEntity(
    @PrimaryKey val id: String,
    val packageName: String?,
    val source: String,
    val issuedAt: Long,
    val expiresAt: Long,
    val issuedElapsedMillis: Long,
    val bootId: String,
    val endedAt: Long?,
)

@Entity(tableName = "holds")
data class HoldEntity(
    @PrimaryKey val packageName: String,
    val startedAt: Long,
    val startedElapsedMillis: Long,
    val bootId: String,
    val durationSeconds: Long,
)

/** Things worth counting later: check-ins and holds. */
@Entity(tableName = "journal", indices = [Index("at")])
data class JournalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val packageName: String,
    val at: Long,
) {
    companion object {
        const val CHECK_IN = "CHECK_IN"
        const val HOLD = "HOLD"
    }
}

/** A row exists for each local date on which enforcement ran. */
@Entity(tableName = "protection_days")
data class ProtectionDayEntity(
    @PrimaryKey val date: String,
    /** The user switched protection off that day. */
    val broken: Boolean,
)

/** Daily totals kept past Android's own retention of usage events. Never leaves the phone. */
@Entity(tableName = "usage_days", primaryKeys = ["date", "packageName"])
data class UsageDayEntity(
    val date: String,
    val packageName: String,
    val seconds: Long,
)

@Entity(tableName = "focus_sessions", indices = [Index("startedAt")])
data class FocusSessionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val plan: String,
    val apps: String,
    val startedAt: Long,
    val startedElapsedMillis: Long,
    val bootId: String,
    val pausedSeconds: Long,
    val pausedAtOffset: Long?,
    val endedAt: Long?,
    val completed: Boolean,
    val focusedSeconds: Long,
)

@Entity(tableName = "focus_presets")
data class FocusPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val plan: String,
    val apps: String,
)

@Entity(tableName = "memory_notes")
data class MemoryNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val createdAt: Long,
)

@Entity(tableName = "peer_progress")
data class PeerProgressEntity(
    @PrimaryKey val peerDeviceId: String,
    val weekStart: String,
    val sessions: Int,
    val focusSeconds: Long,
    val holds: Int,
    val passes: Int,
    val checkIns: Int,
    val streak: Int,
    val updatedAt: Long,
)

/** Small single-value state: Keeper profile, open check-ins, switches. */
@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)
