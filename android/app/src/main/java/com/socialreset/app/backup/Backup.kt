package com.socialreset.app.backup

import com.socialreset.app.keeper.KeeperProfile
import com.socialreset.app.keeper.Personality
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.Schedule
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** What the user decided, and nothing about what they did: no screen time, no talks, no people. */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val rules: List<SavedRule>,
    val keeper: SavedKeeper,
) {
    @Serializable
    data class SavedRule(
        val name: String,
        val apps: List<AppRef>,
        val days: Set<Int>,
        val enabled: Boolean,
        val minutesPerDay: Int? = null,
        val shared: Boolean = false,
        val startMinuteOfDay: Int? = null,
        val endMinuteOfDay: Int? = null,
    )

    @Serializable
    data class SavedKeeper(val name: String, val personality: Personality, val strictness: Int)

    fun toText(): String = JSON.encodeToString(this)

    /** With new ids, so they cannot replace a rule that is there. A rule that makes no sense is left out. */
    fun rulesToAdd(present: List<Rule>): List<Rule> {
        val known = present.map(::saved).toSet()
        return rules.take(MAX_RULES).mapNotNull(::ruleOf).flatMap { if (it is DailyLimit) it.perApp() else listOf(it) }
            .distinctBy(::saved).filter { saved(it) !in known }
    }

    /** Only what the user picked for the Keeper; what they wrote to it stays as it is here. */
    fun applyTo(profile: KeeperProfile): KeeperProfile =
        profile.copy(name = keeper.name, personality = keeper.personality, strictness = keeper.strictness).normalized()

    companion object {
        const val FORMAT = "social-reset-backup"
        const val VERSION = 1

        /** No real backup comes near it; a wrong file might. */
        const val MAX_BYTES = 512 * 1024
        private const val MAX_RULES = 200
        private const val MAX_APPS = 500
        private const val MAX_NAME = 100
        private const val MAX_PACKAGE = 255
        private val JSON = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

        fun of(rules: List<Rule>, profile: KeeperProfile) =
            Backup(rules = rules.map(::saved), keeper = SavedKeeper(profile.name, profile.personality, profile.strictness))

        /** Null when this is not one of our files, or comes from a newer app that may mean something else by it. */
        fun fromText(text: String): Backup? =
            runCatching { JSON.decodeFromString<Backup>(text) }.getOrNull()?.takeIf { it.format == FORMAT && it.version in 1..VERSION }

        private fun saved(rule: Rule): SavedRule = when (rule) {
            is DailyLimit -> SavedRule(rule.name, rule.apps, rule.days, rule.enabled, minutesPerDay = rule.minutesPerDay, shared = rule.shared)
            is Schedule -> SavedRule(
                rule.name, rule.apps, rule.days, rule.enabled,
                startMinuteOfDay = rule.startMinuteOfDay, endMinuteOfDay = rule.endMinuteOfDay,
            )
        }

        private fun ruleOf(saved: SavedRule): Rule? = runCatching {
            val apps = saved.apps.filter { it.packageName.isNotBlank() && it.packageName.length <= MAX_PACKAGE }
                .take(MAX_APPS).map { it.copy(label = it.label.take(MAX_NAME)) }
            require(apps.isNotEmpty() && saved.days.isNotEmpty())
            val name = saved.name.take(MAX_NAME)
            if (saved.minutesPerDay != null) DailyLimit(name, apps, saved.minutesPerDay, saved.shared, saved.days, saved.enabled)
            else Schedule(name, apps, saved.startMinuteOfDay!!, saved.endMinuteOfDay!!, saved.days, saved.enabled)
        }.getOrNull()
    }
}
