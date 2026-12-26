package com.socialreset.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.kit.AppIconStack
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.Stepper
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.limits.AppPickList
import com.socialreset.app.ui.limits.AppPickerUiState
import com.socialreset.app.ui.limits.AppPickerViewModel
import com.socialreset.app.ui.limits.appNames
import com.socialreset.app.ui.permissions.PermissionRows
import com.socialreset.app.ui.permissions.PermissionsFooter
import com.socialreset.app.ui.permissions.rememberPermissions
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.thread.ReefKnot
import com.socialreset.app.ui.thread.StepStrand
import com.socialreset.app.ui.thread.UsageStrand
import com.socialreset.app.ui.thread.bleed

@Composable
fun OnboardingRoute(onFinished: () -> Unit, onHaveCode: () -> Unit) {
    val viewModel = containerViewModel { container, saved -> OnboardingViewModel(container.ruleRepository, saved) }
    val picker = containerViewModel { container, saved -> AppPickerViewModel.create(container, saved, emptyList()) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val apps by picker.state.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    BackHandler(enabled = state.step != OnboardingStep.WELCOME) { viewModel.back() }
    // Each step starts at its own top instead of the scroll position of the one before.
    key(state.step) {
        when (state.step) {
            OnboardingStep.WELCOME -> WelcomeStep(viewModel::next, onHaveCode)
            OnboardingStep.APPS -> AppsStep(apps, picker::search, picker::toggle, picker::load, viewModel::next, viewModel::back)
            OnboardingStep.MINUTES -> MinutesStep(
                state = state,
                apps = apps.selected,
                averageSeconds = averageOfSelected(apps),
                onMinutes = viewModel::setMinutes,
                onSet = { viewModel.setLimit(apps.selected, resources.appNames(apps.selected.map { it.label })) },
                onBack = viewModel::back,
            )
            OnboardingStep.PERMISSIONS -> PermissionsStep(viewModel::back, onFinished)
        }
    }
}

/** Null unless there is a reading for at least one chosen app. */
internal fun averageOfSelected(state: AppPickerUiState): Long? =
    state.apps.filter { state.isSelected(it.app) }.mapNotNull { it.averageSeconds }.takeIf { it.isNotEmpty() }?.sum()

@Composable
fun WelcomeStep(onStart: () -> Unit, onHaveCode: () -> Unit) {
    PageScreen(title = null, onBack = null, field = Field.Turmeric) {
        Spacer(Modifier.weight(1f))
        ReefKnot(.3f, Modifier.bleed(), arrive = true, description = stringResource(R.string.b_onboarding_knot))
        Spacer(Modifier.weight(1f))
        Headline(stringResource(R.string.b_onboarding_welcome))
        Spacer(Modifier.height(12.dp))
        Body(stringResource(R.string.b_onboarding_welcome_text))
        Spacer(Modifier.height(32.dp))
        PrimaryButton(stringResource(R.string.b_onboarding_start), onStart, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        QuietButton(stringResource(R.string.b_onboarding_have_code), onHaveCode, Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun StepPage(
    step: OnboardingStep,
    onBack: () -> Unit,
    scroll: Boolean = true,
    dock: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = PageScreen(
    title = null,
    onBack = null,
    header = {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            SrIconButton(R.drawable.ic_back, stringResource(R.string.b_back), onBack)
            StepStrand(step.ordinal + 1, OnboardingStep.entries.size, Modifier.weight(1f))
        }
    },
    dock = dock,
    scroll = scroll,
    content = content,
)

@Composable
fun AppsStep(
    state: AppPickerUiState,
    onSearch: (String) -> Unit,
    onToggle: (AppRef) -> Unit,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    val count = state.selected.size
    StepPage(
        OnboardingStep.APPS, onBack, scroll = false,
        dock = {
            PrimaryButton(
                if (count == 0) stringResource(R.string.b_picker_none) else pluralStringResource(R.plurals.b_onboarding_next, count, count),
                onNext, Modifier.fillMaxWidth(), enabled = count > 0,
            )
        },
    ) {
        AppPickList(
            state, onSearch, onToggle, onRetry, Modifier.weight(1f),
            header = {
                Column {
                    Headline(stringResource(R.string.b_onboarding_apps))
                    Spacer(Modifier.height(16.dp))
                }
            },
        )
    }
}

@Composable
fun MinutesStep(
    state: OnboardingUiState,
    apps: List<AppRef>,
    averageSeconds: Long?,
    onMinutes: (Int) -> Unit,
    onSet: () -> Unit,
    onBack: () -> Unit,
) {
    StepPage(
        OnboardingStep.MINUTES, onBack,
        dock = {
            if (state.saveFailed) {
                Strip(StripKind.Problem, stringResource(R.string.b_save_failed), text = stringResource(R.string.b_save_failed_text))
                Spacer(Modifier.height(12.dp))
            }
            PrimaryButton(
                stringResource(R.string.b_onboarding_set), onSet, Modifier.fillMaxWidth(),
                enabled = apps.isNotEmpty(), loading = state.saving,
            )
        },
    ) {
        Headline(stringResource(R.string.b_onboarding_minutes))
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIconStack(apps)
            Text(LocalContext.current.resources.appNames(apps.map { it.label }), Modifier.weight(1f), style = SrType.title)
        }
        if (averageSeconds != null) {
            Spacer(Modifier.height(8.dp))
            Small(stringResource(R.string.b_onboarding_last_week, durationText(averageSeconds)))
        }
        Spacer(Modifier.height(24.dp))
        Spacer(Modifier.weight(1f))
        Stepper(state.minutes, onMinutes, 0..1440, stringResource(R.string.b_min, state.minutes), stringResource(R.string.b_minutes_a_day))
        Spacer(Modifier.height(16.dp))
        UsageStrand((state.minutes / 120f).coerceIn(0f, 1f), wraps = false)
        Spacer(Modifier.height(8.dp))
        Small(stringResource(R.string.b_onboarding_line_help), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Spacer(Modifier.weight(1f))
        Body(stringResource(if (apps.size > 1) R.string.b_onboarding_after_shared else R.string.b_onboarding_after))
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PermissionsStep(onBack: () -> Unit, onFinished: () -> Unit) {
    val permissions = rememberPermissions()
    StepPage(OnboardingStep.PERMISSIONS, onBack) {
        Headline(stringResource(R.string.b_onboarding_permissions))
        Spacer(Modifier.height(8.dp))
        Body(stringResource(R.string.b_onboarding_permissions_text))
        Spacer(Modifier.height(12.dp))
        PermissionRows(permissions.state, permissions.allow, permissions.openAppInfo)
        Spacer(Modifier.height(24.dp))
        Spacer(Modifier.weight(1f))
        PermissionsFooter(permissions.state, permissions.allow, onFinished)
        Spacer(Modifier.height(16.dp))
    }
}
