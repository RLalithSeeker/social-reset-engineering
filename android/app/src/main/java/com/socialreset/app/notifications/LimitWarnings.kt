package com.socialreset.app.notifications

import com.socialreset.app.core.time.TimeSource
import com.socialreset.app.data.db.dao.KeeperDao
import com.socialreset.app.data.db.entities.SettingEntity
import com.socialreset.app.rules.Decision
import com.socialreset.app.rules.LimitEnding
import java.time.Instant
import java.time.ZoneId

/** Says once a day per limit that its minutes are nearly used up, so that no app closes out of the blue. */
class LimitWarnings(
    private val store: KeeperDao,
    private val timeSource: TimeSource,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val warn: (LimitEnding) -> Unit,
) {
    suspend fun check(decision: Decision) {
        val ending = (decision as? Decision.Allow)?.ending ?: return
        val today = Instant.ofEpochSecond(timeSource.wallClockSeconds()).atZone(zone()).toLocalDate().toString()
        val rule = ending.rule
        // The minutes belong to it: a limit that was made longer has a new end to warn of.
        val key = "${rule.id}/${rule.minutesPerDay}/${if (rule.shared) "" else ending.app.packageName}"
        // The day, and what was said on it. Kept over a restart.
        val said = store.get(SAID).orEmpty().split(' ').takeIf { it.first() == today } ?: listOf(today)
        if (key in said) return
        store.put(SettingEntity(SAID, (said + key).joinToString(" ")))
        warn(ending)
    }

    private companion object {
        const val SAID = "alerts.limits"
    }
}
