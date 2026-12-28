package com.socialreset.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.BuildConfig
import com.socialreset.app.core.logging.Log
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.RuleRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class OnboardingStep {
    WELCOME, NAME, APPS, SHARE, MINUTES, PERMISSIONS;

    companion object {
        /** Only friends ever see the name, and one app has nothing to share. */
        fun shown(appCount: Int) = entries.filter { (it != NAME || BuildConfig.FRIENDS) && (it != SHARE || appCount > 1) }
    }
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val name: String = "",
    val apps: List<AppRef> = emptyList(),
    val together: Boolean = false,
    /** Which of [apps] gets its minutes now, when each has its own. */
    val at: Int = 0,
    val minutesOf: Map<String, Int> = emptyMap(),
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
) {
    /** The apps the number on the page is for. */
    val current: List<AppRef> get() = if (together || apps.size <= 1) apps else listOf(apps[at.coerceAtMost(apps.lastIndex)])
    val next: AppRef? get() = if (together) null else apps.getOrNull(at + 1)
    val minutes: Int get() = current.firstOrNull()?.let { minutesOf[it.packageName] } ?: 60
    val steps: List<OnboardingStep> get() = OnboardingStep.shown(apps.size)
}

class OnboardingViewModel(
    private val rules: RuleRepository,
    ownName: String,
    private val keepName: (String) -> Unit,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val _state = MutableStateFlow(
        OnboardingUiState(
            step = saved.get<String>(STEP)?.let(OnboardingStep::valueOf) ?: OnboardingStep.WELCOME,
            name = saved.get<String>(NAME) ?: ownName,
            apps = saved.get<String>(APPS)?.let { Json.decodeFromString<List<AppRef>>(it) }.orEmpty(),
            together = saved.get<Boolean>(TOGETHER) ?: false,
            at = saved.get<Int>(AT) ?: 0,
            minutesOf = saved.get<String>(MINUTES)?.let { Json.decodeFromString<Map<String, Int>>(it) }.orEmpty(),
        )
    )
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    /** Fixed for the whole visit: going back and choosing again changes the limit instead of adding one. */
    private val ruleId = saved.get<String>(RULE_ID) ?: Rule.newId().also { saved[RULE_ID] = it }
    private val policyId = saved.get<String>(POLICY_ID) ?: Rule.newId().also { saved[POLICY_ID] = it }

    fun next() = go(1)

    /** Within the minutes, back is the app before. */
    fun back() {
        val now = _state.value
        if (now.saving) return
        if (now.step == OnboardingStep.MINUTES && !now.together && now.at > 0) change { copy(at = at - 1) } else go(-1)
    }

    fun setApps(apps: List<AppRef>) {
        if (apps.isEmpty()) return
        change { copy(apps = apps, at = 0) }
        next()
    }

    fun setTogether(together: Boolean) {
        change { copy(together = together, at = 0) }
        next()
    }

    fun setName(name: String) {
        saved[NAME] = name
        _state.update { it.copy(name = name) }
    }

    fun saveName() {
        val name = _state.value.name.trim()
        if (name.isEmpty()) return
        keepName(name)
        next()
    }

    fun setMinutes(minutes: Int) = change { copy(minutesOf = minutesOf + current.associate { it.packageName to minutes }) }

    /** The next app, or save all of them. [name] is for one limit on several apps. */
    fun setLimit(name: String) {
        val now = _state.value
        if (now.apps.isEmpty() || now.saving) return
        if (now.next != null) change { copy(at = at + 1) } else save(name)
    }

    /** The number on the page also counts for the apps that did not have their turn yet. */
    fun setLimitForRest(name: String) {
        if (_state.value.saving) return
        change { copy(minutesOf = minutesOf + apps.drop(at).associate { it.packageName to minutes }, at = apps.lastIndex) }
        save(name)
    }

    private fun save(name: String) = store {
        val now = _state.value
        val limits = DailyLimit(
            name = name, apps = now.apps, minutesPerDay = 60, shared = now.together && now.apps.size > 1, id = ruleId, policyId = policyId,
        ).perApp().map { it.copy(minutesPerDay = (now.minutesOf[it.apps.first().packageName] ?: 60).coerceIn(0, 1440)) }
        limits.forEach { rules.upsert(it) }
        // Somebody who came back and chose other apps does not want the first ones too.
        val ids = limits.map { it.id }
        saved.get<Array<String>>(WRITTEN).orEmpty().filter { it !in ids }.forEach { rules.remove(it) }
        saved[WRITTEN] = ids.toTypedArray()
    }

    private fun change(change: OnboardingUiState.() -> OnboardingUiState) {
        val now = _state.updateAndGet { it.change() }
        saved[APPS] = Json.encodeToString(now.apps)
        saved[TOGETHER] = now.together
        saved[AT] = now.at
        saved[MINUTES] = Json.encodeToString(now.minutesOf)
    }

    /** The next step comes only when this one is saved. */
    private fun store(save: suspend () -> Unit) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                save()
                _state.update { it.copy(saving = false) }
                next()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Could not save an onboarding step", e)
                _state.update { it.copy(saving = false, saveFailed = true) }
            }
        }
    }

    private fun go(by: Int) {
        val now = _state.value
        if (now.saving) return
        val step = now.steps.getOrNull(now.steps.indexOf(now.step) + by) ?: return
        saved[STEP] = step.name
        _state.update { it.copy(step = step, saveFailed = false) }
    }

    private companion object {
        const val STEP = "step"
        const val NAME = "name"
        const val APPS = "apps"
        const val TOGETHER = "together"
        const val AT = "at"
        const val MINUTES = "minutesOf"
        const val WRITTEN = "written"
        const val RULE_ID = "ruleId"
        const val POLICY_ID = "policyId"
    }
}
