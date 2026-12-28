package com.socialreset.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.socialreset.app.data.db.entities.BehaviorEventEntity
import com.socialreset.app.data.db.entities.ConsumedGrantEntity
import com.socialreset.app.data.db.entities.FocusPresetEntity
import com.socialreset.app.data.db.entities.FocusSessionEntity
import com.socialreset.app.data.db.entities.HoldEntity
import com.socialreset.app.data.db.entities.JournalEntity
import com.socialreset.app.data.db.entities.MemoryNoteEntity
import com.socialreset.app.data.db.entities.PassEntity
import com.socialreset.app.data.db.entities.PeerProgressEntity
import com.socialreset.app.data.db.entities.ProtectionDayEntity
import com.socialreset.app.data.db.entities.ResetSessionEntity
import com.socialreset.app.data.db.entities.RuleEntity
import com.socialreset.app.data.db.entities.SettingEntity
import com.socialreset.app.data.db.entities.TrustedPeerEntity
import com.socialreset.app.data.db.entities.UsageDayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules ORDER BY name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rules ORDER BY name COLLATE NOCASE, id")
    suspend fun all(): List<RuleEntity>

    @Upsert
    suspend fun upsert(rule: RuleEntity)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TrustedPeerDao {
    @Query("SELECT * FROM trusted_peers ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TrustedPeerEntity>>

    @Query("SELECT * FROM trusted_peers WHERE deviceId = :deviceId")
    suspend fun byId(deviceId: String): TrustedPeerEntity?

    @Query("SELECT * FROM trusted_peers")
    suspend fun all(): List<TrustedPeerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(peer: TrustedPeerEntity)

    @Query("UPDATE trusted_peers SET status = :status WHERE deviceId = :deviceId")
    suspend fun setStatus(deviceId: String, status: String)
}

@Dao
interface ResetSessionDao {
    @Query("SELECT * FROM reset_sessions WHERE sessionId = :sessionId")
    suspend fun byId(sessionId: String): ResetSessionEntity?

    @Query("SELECT * FROM reset_sessions WHERE state NOT IN ('LOCKED','FAILED','CANCELLED') ORDER BY createdAt DESC")
    fun observeOpen(): Flow<List<ResetSessionEntity>>

    @Query("SELECT * FROM reset_sessions WHERE state NOT IN ('LOCKED','FAILED','CANCELLED')")
    suspend fun open(): List<ResetSessionEntity>

    @Query("SELECT * FROM reset_sessions WHERE requesterDeviceId = :requester AND createdAt >= :from")
    suspend fun askedSince(requester: String, from: Long): List<ResetSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: ResetSessionEntity)

    @Query("DELETE FROM reset_sessions WHERE expiresAt < :cutoff AND state IN ('LOCKED','FAILED','CANCELLED')")
    suspend fun pruneClosed(cutoff: Long)
}

@Dao
interface BehaviorEventDao {
    @Insert
    suspend fun insert(event: BehaviorEventEntity)

    @Query("SELECT * FROM behavior_events WHERE packageName = :packageName AND timestampSeconds >= :since ORDER BY timestampSeconds")
    suspend fun recentFor(packageName: String, since: Long): List<BehaviorEventEntity>

    @Query("DELETE FROM behavior_events WHERE timestampSeconds < :cutoff")
    suspend fun pruneOlderThan(cutoff: Long)
}

@Dao
interface PassDao {
    /** Not ended by hand. The caller still has to check the countdown. */
    @Query("SELECT * FROM passes WHERE endedAt IS NULL")
    fun observeOpen(): Flow<List<PassEntity>>

    @Query("SELECT * FROM passes WHERE endedAt IS NULL")
    suspend fun open(): List<PassEntity>

    @Query("SELECT * FROM passes WHERE issuedAt >= :from AND issuedAt < :until")
    suspend fun issuedBetween(from: Long, until: Long): List<PassEntity>

    @Insert
    suspend fun insert(pass: PassEntity)

    @Query("UPDATE passes SET endedAt = :at WHERE id = :id AND endedAt IS NULL")
    suspend fun end(id: String, at: Long)

    @Query("SELECT * FROM consumed_grants WHERE grantId = :grantId")
    suspend fun consumedGrant(grantId: String): ConsumedGrantEntity?

    /** -1 when the grant was already there. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markConsumed(grant: ConsumedGrantEntity): Long

    @Query("DELETE FROM consumed_grants WHERE expiresAt < :cutoff")
    suspend fun pruneConsumed(cutoff: Long)

    /** Single use: the grant is spent and the pass starts together, or neither happens. */
    @Transaction
    suspend fun redeem(grant: ConsumedGrantEntity, pass: PassEntity): Boolean {
        if (markConsumed(grant) == -1L) return false
        insert(pass)
        return true
    }
}

@Dao
interface JournalDao {
    @Insert
    suspend fun add(entry: JournalEntity)

    @Query("SELECT * FROM journal WHERE at >= :from AND at < :until")
    suspend fun between(from: Long, until: Long): List<JournalEntity>

    @Query("SELECT * FROM holds WHERE packageName = :packageName")
    suspend fun hold(packageName: String): HoldEntity?

    @Upsert
    suspend fun setHold(hold: HoldEntity)

    @Query("DELETE FROM holds WHERE packageName = :packageName")
    suspend fun clearHold(packageName: String)

    @Query("DELETE FROM usage_days WHERE date >= :from")
    suspend fun forgetUsage(from: String)

    @Query("SELECT * FROM protection_days")
    suspend fun protectionDays(): List<ProtectionDayEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markProtected(day: ProtectionDayEntity)

    /** No effect on a day protection never ran. */
    @Query("UPDATE protection_days SET broken = 1 WHERE date = :date")
    suspend fun markBroken(date: String)

    @Query("SELECT * FROM usage_days WHERE date >= :from AND date <= :to")
    suspend fun usage(from: String, to: String): List<UsageDayEntity>

    @Upsert
    suspend fun saveUsage(rows: List<UsageDayEntity>)
}

@Dao
interface FocusDao {
    @Query("SELECT * FROM focus_sessions WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun open(): FocusSessionEntity?

    @Query("SELECT * FROM focus_sessions WHERE startedAt >= :from AND startedAt < :until AND endedAt IS NOT NULL")
    suspend fun startedBetween(from: Long, until: Long): List<FocusSessionEntity>

    @Upsert
    suspend fun upsert(session: FocusSessionEntity)

    @Query("SELECT * FROM focus_presets ORDER BY name COLLATE NOCASE, id")
    fun observePresets(): Flow<List<FocusPresetEntity>>

    @Upsert
    suspend fun upsertPreset(preset: FocusPresetEntity)

    @Query("DELETE FROM focus_presets WHERE id = :id")
    suspend fun deletePreset(id: String)
}

@Dao
interface KeeperDao {
    @Query("SELECT value FROM settings WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Query("SELECT value FROM settings WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Upsert
    suspend fun put(setting: SettingEntity)

    @Query("DELETE FROM settings WHERE `key` = :key")
    suspend fun remove(key: String)

    @Query("SELECT * FROM memory_notes ORDER BY createdAt DESC, id DESC")
    fun observeNotes(): Flow<List<MemoryNoteEntity>>

    @Insert
    suspend fun addNote(note: MemoryNoteEntity)

    @Query("DELETE FROM memory_notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    @Query("DELETE FROM memory_notes")
    suspend fun clearNotes()
}

@Dao
interface PeerProgressDao {
    @Query("SELECT * FROM peer_progress")
    fun observeAll(): Flow<List<PeerProgressEntity>>

    @Query("SELECT * FROM peer_progress WHERE peerDeviceId = :peerDeviceId")
    suspend fun byPeer(peerDeviceId: String): PeerProgressEntity?

    @Upsert
    suspend fun upsert(row: PeerProgressEntity)

    @Query("DELETE FROM peer_progress WHERE peerDeviceId = :peerDeviceId")
    suspend fun delete(peerDeviceId: String)
}
