package com.socialreset.app.ui.limits

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.logging.Log
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.rules.Schedule
import com.socialreset.app.rules.upsertPerApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class RuleKind { LIMIT, SCHEDULE }

/** In the order the fields have on the screen. */
enum class DraftProblem { NO_APPS, EMPTY_WINDOW, NO_DAYS }

/** What the user typed so far. May be invalid, which a [Rule] can never be. */
@Serializable
data class RuleDraft(
    val name: String = "",
    val apps: List<AppRef> = emptyList(),
    val days: Set<Int> = Rule.EVERY_DAY,
    val minutes: Int = 60,
    val shared: Boolean = false,
    val startMinute: Int = 22 * 60 + 30,
    val endMinute: Int = 7 * 60,
    val enabled: Boolean = true,
    /** Fixed from the start, so saving twice writes one rule. */
    val id: String = Rule.newId(),
    val policyId: String = Rule.newId(),
) {
    fun problems(kind: RuleKind): Set<DraftProblem> = buildSet {
        if (kind == RuleKind.SCHEDULE && !Schedule.isValidWindow(startMinute, endMinute)) add(DraftProblem.EMPTY_WINDOW)
        if (apps.isEmpty()) add(DraftProblem.NO_APPS)
        if (days.isEmpty()) add(DraftProblem.NO_DAYS)
    }

    /** Call only when [problems] is empty. */
    fun toRule(kind: RuleKind, defaultName: String): Rule {
        val finalName = name.trim().ifEmpty { defaultName }
        return when (kind) {
            RuleKind.LIMIT -> DailyLimit(
                name = finalName, apps = apps, minutesPerDay = minutes.coerceIn(0, MAX_MINUTES), shared = shared && apps.size > 1,
                days = days, enabled = enabled, id = id, policyId = policyId,
            )
            RuleKind.SCHEDULE -> Schedule(
                name = finalName, apps = apps, startMinuteOfDay = startMinute, endMinuteOfDay = endMinute,
                days = days, enabled = enabled, id = id, policyId = policyId,
            )
        }
    }

    companion object {
        const val MAX_NAME = 40
        const val MAX_MINUTES = 1440

        fun of(rule: Rule): RuleDraft {
            val common = RuleDraft(
                name = rule.name, apps = rule.apps, days = rule.days, enabled = rule.enabled, id = rule.id, policyId = rule.policyId,
            )
            return when (rule) {
                is DailyLimit -> common.copy(minutes = rule.minutesPerDay, shared = rule.shared)
                is Schedule -> common.copy(startMinute = rule.startMinuteOfDay, endMinute = rule.endMinuteOfDay)
            }
        }
    }
}

data class RuleEditorUiState(
    val isNew: Boolean,
    /** Null while the rule is being read. */
    val draft: RuleDraft? = null,
    /** More than one while limits for several apps are set one after another; [draft] is the one [at] this place. */
    val count: Int = 1,
    val at: Int = 0,
    val next: AppRef? = null,
    /** Filled once the user tried to save, then follows the draft. */
    val problems: Set<DraftProblem> = emptySet(),
    /** Goes up on each refused save, so the screen can move to the first problem again. */
    val refusals: Int = 0,
    val busy: Boolean = false,
    val saveFailed: Boolean = false,
    /** Saved, deleted, or the rule is gone: leave the screen. */
    val finished: Boolean = false,
)

class RuleEditorViewModel(
    private val kind: RuleKind,
    ruleId: String?,
    private val rules: RuleRepository,
    private val saved: SavedStateHandle,
    apps: List<AppRef> = emptyList(),
    /** For a new limit on several apps: one for all of them, or one each. */
    together: Boolean = true,
) : ViewModel() {
    private var drafts = emptyList<RuleDraft>()
    private var at = saved.get<Int>(AT) ?: 0

    private val _state = MutableStateFlow(RuleEditorUiState(isNew = ruleId == null))
    val state: StateFlow<RuleEditorUiState> = _state.asStateFlow()

    init {
        val restored = saved.get<String>(DRAFT)?.let { runCatching { JSON.decodeFromString<List<RuleDraft>>(it) }.getOrNull()?.takeIf { all -> at in all.indices } }
        when {
            restored != null -> show(restored)
            ruleId == null && !together && apps.size > 1 -> show(apps.map { RuleDraft(apps = listOf(it)) })
            ruleId == null -> show(listOf(RuleDraft(apps = apps, shared = apps.size > 1)))
            else -> viewModelScope.launch {
                val rule = rules.observe().first().firstOrNull { it.id == ruleId }
                if (rule == null) _state.update { it.copy(finished = true) } else show(listOf(RuleDraft.of(rule)))
            }
        }
    }

    fun edit(change: RuleDraft.() -> RuleDraft) {
        val draft = _state.value.draft ?: return
        show(drafts.toMutableList().also { it[at] = draft.change() })
    }

    /** The picker is open; only its answer may replace the apps. */
    fun expectApps() {
        saved[EXPECTING] = true
    }

    /** Ignores an answer that was already used, which comes back after rotation. */
    fun applyPicked(apps: List<AppRef>) {
        if (saved.get<Boolean>(EXPECTING) != true || _state.value.draft == null) return
        saved[EXPECTING] = false
        edit { copy(apps = apps) }
    }

    fun save(defaultName: String) {
        val now = _state.value
        val draft = now.draft ?: return
        if (now.busy || now.finished) return
        val problems = draft.problems(kind)
        if (problems.isNotEmpty()) {
            _state.update { it.copy(problems = problems, refusals = it.refusals + 1) }
            return
        }
        if (at < drafts.lastIndex) {
            // Most people want the same days for all, and the minutes are what they came for.
            val days = drafts.mapIndexed { index, it -> if (index == at + 1 && it.days == Rule.EVERY_DAY) it.copy(days = draft.days) else it }
            return go(at + 1, days)
        }
        write { drafts.forEach { store(it.toRule(kind, if (drafts.size > 1) it.apps.first().label else defaultName)) } }
    }

    /** What is set here also counts for the apps that did not have their turn yet. */
    fun saveForRest() {
        val now = _state.value
        val draft = now.draft ?: return
        if (now.busy || now.finished || draft.problems(kind).isNotEmpty()) return save("")
        show(drafts.mapIndexed { index, it -> if (index > at) it.copy(minutes = draft.minutes, days = draft.days) else it })
        write { drafts.forEach { store(it.toRule(kind, it.apps.first().label)) } }
    }

    /** False when there is no app before this one, and the screen has to go. */
    fun back(): Boolean {
        if (at == 0 || _state.value.busy) return false
        go(at - 1, drafts)
        return true
    }

    private fun go(to: Int, all: List<RuleDraft>) {
        at = to
        saved[AT] = to
        _state.update { it.copy(problems = emptySet(), refusals = 0, saveFailed = false) }
        show(all)
    }

    private suspend fun store(rule: Rule) = if (rule is DailyLimit) rules.upsertPerApp(rule) else rules.upsert(rule)

    fun delete() {
        val now = _state.value
        val draft = now.draft ?: return
        if (now.busy || now.finished || now.isNew) return
        write { rules.remove(draft.id) }
    }

    private fun write(work: suspend () -> Unit) {
        _state.update { it.copy(busy = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                work()
                _state.update { it.copy(finished = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Could not change the rule", e)
                _state.update { it.copy(busy = false, saveFailed = true) }
            }
        }
    }

    private fun show(all: List<RuleDraft>) {
        drafts = all
        val draft = all[at]
        saved[DRAFT] = JSON.encodeToString(all)
        _state.update {
            it.copy(
                draft = draft, count = all.size, at = at, next = all.getOrNull(at + 1)?.apps?.firstOrNull(),
                problems = if (it.refusals > 0) draft.problems(kind) else emptySet(),
            )
        }
    }

    private companion object {
        const val DRAFT = "drafts"
        const val AT = "at"
        const val EXPECTING = "expectingApps"
        val JSON = Json { encodeDefaults = true }
    }
}
