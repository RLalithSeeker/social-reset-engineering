package com.socialreset.app.ui.onboarding

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.socialreset.app.core.logging.Log
import com.socialreset.app.keeper.KeeperRepository
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Rule
import com.socialreset.app.rules.RuleRepository
import com.socialreset.app.ui.keeper.setCloud
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OnboardingStep { WELCOME, APPS, MINUTES, KEEPER, PERMISSIONS }

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val minutes: Int = 60,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
)

class OnboardingViewModel(
    private val rules: RuleRepository,
    private val keeper: KeeperRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val _state = MutableStateFlow(
        OnboardingUiState(
            step = saved.get<String>(STEP)?.let(OnboardingStep::valueOf) ?: OnboardingStep.WELCOME,
            minutes = saved.get<Int>(MINUTES) ?: 60,
        )
    )
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    /** Fixed for the whole visit: going back and choosing again changes the limit instead of adding one. */
    private val ruleId = saved.get<String>(RULE_ID) ?: Rule.newId().also { saved[RULE_ID] = it }
    private val policyId = saved.get<String>(POLICY_ID) ?: Rule.newId().also { saved[POLICY_ID] = it }

    fun next() = go(1)
    fun back() = go(-1)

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

    /** Both answers lead on. */
    fun setCloud(allowed: Boolean) = store { keeper.setCloud(allowed) }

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
        val step = OnboardingStep.entries.getOrNull(now.step.ordinal + by) ?: return
        saved[STEP] = step.name
        _state.update { it.copy(step = step, saveFailed = false) }
    }

    private companion object {
        const val STEP = "step"
        const val MINUTES = "minutes"
        const val RULE_ID = "ruleId"
        const val POLICY_ID = "policyId"
    }
}
