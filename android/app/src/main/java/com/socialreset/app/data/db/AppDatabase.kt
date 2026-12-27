package com.socialreset.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.socialreset.app.data.db.dao.BehaviorEventDao
import com.socialreset.app.data.db.dao.FocusDao
import com.socialreset.app.data.db.dao.JournalDao
import com.socialreset.app.data.db.dao.KeeperDao
import com.socialreset.app.data.db.dao.PassDao
import com.socialreset.app.data.db.dao.PeerProgressDao
import com.socialreset.app.data.db.dao.ResetSessionDao
import com.socialreset.app.data.db.dao.RuleDao
import com.socialreset.app.data.db.dao.TrustedPeerDao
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

@Database(
    entities = [
        RuleEntity::class,
        TrustedPeerEntity::class,
        ResetSessionEntity::class,
        BehaviorEventEntity::class,
        ConsumedGrantEntity::class,
        PassEntity::class,
        HoldEntity::class,
        JournalEntity::class,
        ProtectionDayEntity::class,
        UsageDayEntity::class,
        FocusSessionEntity::class,
        FocusPresetEntity::class,
        MemoryNoteEntity::class,
        PeerProgressEntity::class,
        SettingEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ruleDao(): RuleDao
    abstract fun trustedPeerDao(): TrustedPeerDao
    abstract fun resetSessionDao(): ResetSessionDao
    abstract fun behaviorEventDao(): BehaviorEventDao
    abstract fun passDao(): PassDao
    abstract fun journalDao(): JournalDao
    abstract fun focusDao(): FocusDao
    abstract fun keeperDao(): KeeperDao
    abstract fun peerProgressDao(): PeerProgressDao

    companion object {
        const val NAME = "social_reset.db"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                // No destructive fallback: losing the peer table would silently disarm every
                // block. A schema change gets a real migration.
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
