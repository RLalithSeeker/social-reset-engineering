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
import kotlinx.coroutines.launch

enum class OnboardingStep {
    WELCOME, NAME, APPS, MINUTES, PERMISSIONS;

    companion object {
        /** Only friends ever see the name. */
        val shown = entries.filter { it != NAME || BuildConfig.FRIENDS }
    }
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val name: String = "",
    val minutes: Int = 60,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
)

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
            minutes = saved.get<Int>(MINUTES) ?: 60,
        )
    )
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    /** Fixed for the whole visit: going back and choosing again changes the limit instead of adding one. */
    private val ruleId = saved.get<String>(RULE_ID) ?: Rule.newId().also { saved[RULE_ID] = it }
    private val policyId = saved.get<String>(POLICY_ID) ?: Rule.newId().also { saved[POLICY_ID] = it }

    fun next() = go(1)
    fun back() = go(-1)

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

    fun setMinutes(minutes: Int) {
        saved[MINUTES] = minutes
        _state.update { it.copy(minutes = minutes) }
    }

    fun setLimit(apps: List<AppRef>, name: String) {
        if (apps.isEmpty()) return
        store {
            rules.upsert(
                DailyLimit(
                    name = name, apps = apps, minutesPerDay = _state.value.minutes.coerceIn(0, 1440), shared = apps.size > 1,
                    id = ruleId, policyId = policyId,
                )
            )
        }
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
        val step = OnboardingStep.shown.getOrNull(OnboardingStep.shown.indexOf(now.step) + by) ?: return
        saved[STEP] = step.name
        _state.update { it.copy(step = step, saveFailed = false) }
    }

    private companion object {
        const val STEP = "step"
        const val NAME = "name"
        const val MINUTES = "minutes"
        const val RULE_ID = "ruleId"
        const val POLICY_ID = "policyId"
    }
}
