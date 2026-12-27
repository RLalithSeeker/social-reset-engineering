package com.socialreset.app.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.socialreset.app.data.db.entities.RuleEntity
import com.socialreset.app.data.repository.toJson
import com.socialreset.app.rules.AppRef

/**
 * v1 kept one row per blocked app plus its schedules. An app without schedules was always
 * blocked and becomes a 0 minute limit; each schedule becomes a rule of its own.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf(
            "CREATE TABLE IF NOT EXISTS `rules` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, `apps` TEXT NOT NULL, `days` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `policyId` TEXT NOT NULL, `minutesPerDay` INTEGER, `shared` INTEGER NOT NULL, `startMinuteOfDay` INTEGER, `endMinuteOfDay` INTEGER, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `passes` (`id` TEXT NOT NULL, `packageName` TEXT, `source` TEXT NOT NULL, `issuedAt` INTEGER NOT NULL, `expiresAt` INTEGER NOT NULL, `issuedElapsedMillis` INTEGER NOT NULL, `bootId` TEXT NOT NULL, `endedAt` INTEGER, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_passes_issuedAt` ON `passes` (`issuedAt`)",
            "CREATE TABLE IF NOT EXISTS `holds` (`packageName` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `startedElapsedMillis` INTEGER NOT NULL, `bootId` TEXT NOT NULL, `durationSeconds` INTEGER NOT NULL, PRIMARY KEY(`packageName`))",
            "CREATE TABLE IF NOT EXISTS `journal` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `packageName` TEXT NOT NULL, `at` INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS `index_journal_at` ON `journal` (`at`)",
            "CREATE TABLE IF NOT EXISTS `protection_days` (`date` TEXT NOT NULL, `broken` INTEGER NOT NULL, PRIMARY KEY(`date`))",
            "CREATE TABLE IF NOT EXISTS `usage_days` (`date` TEXT NOT NULL, `packageName` TEXT NOT NULL, `seconds` INTEGER NOT NULL, PRIMARY KEY(`date`, `packageName`))",
            "CREATE TABLE IF NOT EXISTS `focus_sessions` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `plan` TEXT NOT NULL, `apps` TEXT NOT NULL, `startedAt` INTEGER NOT NULL, `startedElapsedMillis` INTEGER NOT NULL, `bootId` TEXT NOT NULL, `pausedSeconds` INTEGER NOT NULL, `pausedAtOffset` INTEGER, `endedAt` INTEGER, `completed` INTEGER NOT NULL, `focusedSeconds` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_focus_sessions_startedAt` ON `focus_sessions` (`startedAt`)",
            "CREATE TABLE IF NOT EXISTS `focus_presets` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `plan` TEXT NOT NULL, `apps` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `memory_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `text` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `peer_progress` (`peerDeviceId` TEXT NOT NULL, `weekStart` TEXT NOT NULL, `sessions` INTEGER NOT NULL, `focusSeconds` INTEGER NOT NULL, `holds` INTEGER NOT NULL, `passes` INTEGER NOT NULL, `checkIns` INTEGER NOT NULL, `streak` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`peerDeviceId`))",
            "CREATE TABLE IF NOT EXISTS `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))",
            "ALTER TABLE `reset_sessions` ADD COLUMN `appLabel` TEXT",
            "ALTER TABLE `reset_sessions` ADD COLUMN `requestedSeconds` INTEGER NOT NULL DEFAULT 600",
        ).forEach(db::execSQL)

        moveRules(db)

        // A live unlock keeps running: same package, same end, same countdown.
        db.execSQL(
            "INSERT INTO passes (id, packageName, source, issuedAt, expiresAt, issuedElapsedMillis, bootId, endedAt) " +
                "SELECT grantId, packageName, 'PEER', issuedAtWallSeconds, expiresAtWallSeconds, " +
                "expiresAtElapsedMillis - (expiresAtWallSeconds - issuedAtWallSeconds) * 1000, bootId, NULL FROM unlock_windows"
        )

        listOf("blocked_apps", "schedules", "unlock_windows").forEach { db.execSQL("DROP TABLE `$it`") }
    }

    private fun moveRules(db: SupportSQLiteDatabase) {
        db.query(
            "SELECT a.packageName, a.label, a.policyId, a.enabled, s.id, s.label, s.daysOfWeek, " +
                "s.startMinuteOfDay, s.endMinuteOfDay, s.enabled " +
                "FROM blocked_apps a LEFT JOIN schedules s ON s.packageName = a.packageName"
        ).use { row ->
            while (row.moveToNext()) {
                val packageName = row.getString(0)
                val appLabel = row.getString(1)
                val apps = listOf(AppRef(packageName, appLabel)).toJson()
                val policyId = row.getString(2)
                val appEnabled = row.getInt(3) != 0
                val values: Array<Any?> = if (row.isNull(4)) {
                    arrayOf("v1-$packageName", RuleEntity.LIMIT, appLabel, apps, "1,2,3,4,5,6,7", appEnabled, policyId, 0, null, null)
                } else {
                    val start = row.getInt(7)
                    // v1 read end == start as "all day"; v2 rejects it, so stop one minute short.
                    val end = row.getInt(8).let { if (it == start) (start + 1439) % 1440 else it }
                    val enabled = appEnabled && row.getInt(9) != 0
                    arrayOf(row.getString(4), RuleEntity.SCHEDULE, row.getString(5).ifBlank { appLabel }, apps, row.getString(6), enabled, policyId, null, start, end)
                }
                db.execSQL(
                    "INSERT INTO rules (id, kind, name, apps, days, enabled, policyId, minutesPerDay, shared, startMinuteOfDay, endMinuteOfDay) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)",
                    values.map { if (it is Boolean) (if (it) 1 else 0) else it }.toTypedArray(),
                )
            }
        }
    }
}
