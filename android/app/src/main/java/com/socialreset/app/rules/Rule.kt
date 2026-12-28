package com.socialreset.app.rules

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class AppRef(val packageName: String, val label: String)

/**
 * Something the user decided in advance. `policyId` is stable and is what a peer's grant
 * binds to. Days are java.time.DayOfWeek values, 1 = Monday .. 7 = Sunday.
 */
sealed interface Rule {
    val id: String
    val name: String
    val apps: List<AppRef>
    val days: Set<Int>
    val enabled: Boolean
    val policyId: String

    companion object {
        val EVERY_DAY: Set<Int> = (1..7).toSet()
        fun newId(): String = UUID.randomUUID().toString()
    }
}

data class DailyLimit(
    override val name: String,
    override val apps: List<AppRef>,
    /** 0 means always blocked on [days]. */
    val minutesPerDay: Int,
    /** True: one budget for all [apps] together. False: each app has its own budget. */
    val shared: Boolean = false,
    override val days: Set<Int> = Rule.EVERY_DAY,
    override val enabled: Boolean = true,
    override val id: String = Rule.newId(),
    override val policyId: String = Rule.newId(),
) : Rule {
    init {
        require(minutesPerDay in 0..1440) { "minutesPerDay out of range" }
        requireDays(days)
    }

    /** How long before the end to say so. Null: too short a limit for a warning to help. */
    val warnSeconds: Long?
        get() = when {
            minutesPerDay >= 15 -> 5 * 60L
            minutesPerDay >= 5 -> 60L
            else -> null
        }

    /**
     * What "separate" means: a limit of its own for each app. The first keeps the identity of this one, and the others always
     * get the same one, so doing it again after a crash changes nothing.
     */
    fun perApp(): List<DailyLimit> = if (shared || apps.size <= 1) listOf(this) else apps.mapIndexed { index, app ->
        fun own(of: String) = if (index == 0) of else UUID.nameUUIDFromBytes("$of/${app.packageName}".toByteArray()).toString()
        copy(name = app.label, apps = listOf(app), id = own(id), policyId = own(policyId))
    }
}

/**
 * A recurring local-time window. Minutes since midnight rather than timestamps, because the
 * user means "9am wherever I am". `end < start` crosses midnight and belongs to its start day.
 */
data class Schedule(
    override val name: String,
    override val apps: List<AppRef>,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    override val days: Set<Int> = Rule.EVERY_DAY,
    override val enabled: Boolean = true,
    override val id: String = Rule.newId(),
    override val policyId: String = Rule.newId(),
) : Rule {
    init {
        require(isValidWindow(startMinuteOfDay, endMinuteOfDay)) { "invalid schedule window" }
        requireDays(days)
    }

    companion object {
        fun isValidWindow(startMinuteOfDay: Int, endMinuteOfDay: Int): Boolean =
            startMinuteOfDay in 0..1439 && endMinuteOfDay in 0..1439 && startMinuteOfDay != endMinuteOfDay
    }
}

private fun requireDays(days: Set<Int>) = require(days.all { it in 1..7 }) { "days must be 1..7" }
