package com.socialreset.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.BuildConfig
import com.socialreset.app.R
import com.socialreset.app.keeper.Personality
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.block.FloodScene
import com.socialreset.app.ui.block.Stage
import com.socialreset.app.ui.block.rememberTyping
import com.socialreset.app.ui.block.standing
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.SceneKind
import com.socialreset.app.ui.crew.TailDial
import com.socialreset.app.ui.crew.TailProgress
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.crew.rememberAppItem
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.kit.AppIconStack
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.SrIconButton
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.limits.AppPickList
import com.socialreset.app.ui.limits.AppPickerUiState
import com.socialreset.app.ui.limits.AppPickerViewModel
import com.socialreset.app.ui.limits.ShareCards
import com.socialreset.app.ui.limits.appNames
import com.socialreset.app.ui.permissions.PermissionRows
import com.socialreset.app.ui.permissions.PermissionsFooter
import com.socialreset.app.ui.permissions.PermissionsKeeper
import com.socialreset.app.ui.permissions.PermissionsMissing
import com.socialreset.app.ui.permissions.rememberPermissions
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.today.rememberOwnLook
import kotlinx.coroutines.delay

@Composable
fun OnboardingRoute(onFinished: () -> Unit, onHaveCode: () -> Unit) {
    val viewModel = containerViewModel { container, saved -> 
        OnboardingViewModel(container.ruleRepository, container.pairingCoordinator.displayName, container.pairingCoordinator::rename, saved)
    }
    val picker = containerViewModel { container, saved -> AppPickerViewModel.create(container, saved, emptyList()) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val apps by picker.state.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    BackHandler(enabled = state.step != OnboardingStep.WELCOME) { viewModel.back() }
    val look = rememberOwnLook()
    // Each step starts at its own top, and comes from the side it lies on.
    AnimatedContent(
        state.step,
        transitionSpec = {
            val way = if (targetState.ordinal >= initialState.ordinal) 1 else -1
            (slideInHorizontally(Springs.settle()) { it * way / 3 } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(Springs.settle()) { -it * way / 3 } + fadeOut(tween(120)))
        },
        label = "step",
    ) { step ->
        when (step) {
            OnboardingStep.WELCOME -> WelcomeStep(viewModel::next, onHaveCode, look)
            OnboardingStep.NAME -> NameStep(state.steps, state.name, viewModel::setName, viewModel::saveName, viewModel::back, look)
            OnboardingStep.APPS -> AppsStep(state.steps, apps, picker::search, picker::toggle, picker::load, { viewModel.setApps(apps.selected) }, viewModel::back, look)
            OnboardingStep.SHARE -> StepPage(state.steps, step, viewModel::back) {
                Headline(stringResource(R.string.b_share_question))
                Spacer(Modifier.height(16.dp))
                ShareCards(state.apps, viewModel::setTogether)
            }
            OnboardingStep.MINUTES -> {
                val name = resources.appNames(state.apps.map { it.label })
                MinutesStep(
                    state = state,
                    averageSeconds = averageOf(state.current, apps),
                    onMinutes = viewModel::setMinutes,
                    onSet = { viewModel.setLimit(name) },
                    onSetForRest = { viewModel.setLimitForRest(name) },
                    onBack = viewModel::back,
                    look = look,
                )
            }
            OnboardingStep.PERMISSIONS -> PermissionsStep(state.steps, viewModel::back, onFinished, look)
        }
    }
}

/** Null unless there is a reading for at least one chosen app. */
internal fun averageOf(chosen: List<AppRef>, state: AppPickerUiState): Long? =
    state.apps.filter { row -> chosen.any { it.packageName == row.app.packageName } }.mapNotNull { it.averageSeconds }.takeIf { it.isNotEmpty() }?.sum()

/** It is night and the Keeper sleeps. Wake it, day floods in, and only then does it begin. */
@Composable
fun WelcomeStep(onStart: () -> Unit, onHaveCode: () -> Unit, look: KeeperLook = Personality.GENTLE.look) {
    var awake by rememberSaveable { mutableStateOf(false) }
    val keeper = rememberKeeperState()
    val haptics = rememberHaptics()
    LaunchedEffect(awake) {
        if (!awake) return@LaunchedEffect
        keeper.hop()
        haptics.play(Feel.Rise)
        delay(420)
        keeper.say(1400)
    }
    FloodScene(if (awake) SceneKind.Day else SceneKind.Night) {
        Stage(
            words = {
                Headline(stringResource(R.string.b_onboarding_welcome))
                Body(stringResource(R.string.b_onboarding_welcome_text), Modifier.padding(top = 12.dp))
            },
            creatures = {
                Box(Modifier.fillMaxSize()) {
                    Keeper(
                        look, Modifier.align(Alignment.BottomCenter).standing(290.dp), if (awake) Pose.Wave else Pose.Sleep,
                        if (awake) Mood.Joy else Mood.Calm, state = keeper, onPoke = { awake = true },
                        description = stringResource(if (awake) R.string.b_onboarding_awake else R.string.b_onboarding_asleep),
                    )
                }
            },
            hands = {
                PrimaryButton(
                    stringResource(if (awake) R.string.b_onboarding_start else R.string.b_onboarding_wake),
                    { if (awake) onStart() else awake = true }, Modifier.padding(top = 16.dp),
                )
                if (BuildConfig.FRIENDS) QuietButton(stringResource(R.string.b_onboarding_have_code), onHaveCode, Modifier.fillMaxWidth().padding(top = 8.dp))
            },
        )
    }
}

@Composable
private fun StepPage(
    steps: List<OnboardingStep>,
    step: OnboardingStep,
    onBack: () -> Unit,
    scroll: Boolean = true,
    field: Field = Field.Ground,
    dock: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = PageScreen(
    title = null,
    onBack = null,
    header = {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            SrIconButton(R.drawable.ic_back, stringResource(R.string.b_back), onBack)
            val count = steps.size
            val number = steps.indexOf(step) + 1
            TailProgress(
                number.toFloat() / count, Modifier.weight(1f), description = stringResource(R.string.a_step_of, number, count),
            )
        }
    },
    field = field,
    dock = dock,
    scroll = scroll,
    content = content,
)

/** Asked at the start, so that whoever pairs with this phone later knows who it is. */
@Composable
private fun NameStep(steps: List<OnboardingStep>, name: String, onName: (String) -> Unit, onSave: () -> Unit, onBack: () -> Unit, look: KeeperLook) {
    StepPage(
        steps, OnboardingStep.NAME, onBack, field = Field.People,
        dock = { PrimaryButton(stringResource(R.string.b_next), onSave, Modifier.fillMaxWidth(), enabled = name.isNotBlank()) },
    ) {
        Keeper(look, Modifier.align(Alignment.CenterHorizontally).size(116.dp, 145.dp), Pose.Wave, Mood.Joy)
        Spacer(Modifier.height(12.dp))
        Headline(stringResource(R.string.b_onboarding_name))
        Spacer(Modifier.height(8.dp))
        Body(stringResource(R.string.b_onboarding_name_text))
        Spacer(Modifier.height(16.dp))
        SrTextField(
            value = name,
            onValueChange = onName,
            label = stringResource(R.string.b_pair_name),
            maxLength = 40,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave() }),
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun AppsStep(
    steps: List<OnboardingStep>,
    state: AppPickerUiState,
    onSearch: (String) -> Unit,
    onToggle: (AppRef) -> Unit,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    look: KeeperLook = Personality.GENTLE.look,
) {
    val count = state.selected.size
    StepPage(
        steps, OnboardingStep.APPS, onBack, scroll = false,
        dock = {
            if (!rememberTyping()) Armful(state.selected, look)
            PrimaryButton(
                if (count == 0) stringResource(R.string.b_picker_none) else pluralStringResource(R.plurals.b_onboarding_next, count, count),
                onNext, Modifier.fillMaxWidth(), enabled = count > 0,
            )
        },
    ) {
        AppPickList(
            state, onSearch, onToggle, onRetry, Modifier.weight(1f), look = look,
            header = {
                Column {
                    Headline(stringResource(R.string.b_onboarding_apps))
                    Spacer(Modifier.height(16.dp))
                }
            },
        )
    }
}

/** What was picked lands in the Keeper's arms, the last one on top. It stands on the button and hops each time. */
@Composable
private fun ColumnScope.Armful(apps: List<AppRef>, look: KeeperLook) {
    val keeper = rememberKeeperState()
    var had by rememberSaveable { mutableIntStateOf(apps.size) }
    LaunchedEffect(apps.size) {
        if (apps.size > had) keeper.hop()
        had = apps.size
    }
    val last = apps.lastOrNull()
    Row(Modifier.align(Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        Keeper(
            look, Modifier.size(88.dp, 110.dp), if (last == null) Pose.Sit else Pose.Hold, if (last == null) Mood.Listen else Mood.Joy,
            item = last?.let { rememberAppItem(it.packageName, it.label) }, state = keeper,
        )
        if (apps.size > 1) AppIconStack(apps.dropLast(1), Modifier.padding(bottom = 12.dp))
    }
}

/** What the tail can reach for a first limit. Any other number is one tap away in Limits. */
private val FIRST_MINUTES = 5..180

@Composable
fun MinutesStep(
    state: OnboardingUiState,
    averageSeconds: Long?,
    onMinutes: (Int) -> Unit,
    onSet: () -> Unit,
    onSetForRest: () -> Unit,
    onBack: () -> Unit,
    look: KeeperLook = Personality.GENTLE.look,
) {
    val apps = state.current
    StepPage(
        state.steps, OnboardingStep.MINUTES, onBack, field = Field.Limits,
        dock = {
            if (state.saveFailed) {
                Strip(StripKind.Problem, stringResource(R.string.b_save_failed), text = stringResource(R.string.b_save_failed_text))
                Spacer(Modifier.height(12.dp))
            }
            PrimaryButton(
                stringResource(R.string.b_onboarding_set).let { set -> state.next?.let { stringResource(R.string.b_share_next, set, it.label) } ?: set },
                onSet, Modifier.fillMaxWidth(), enabled = apps.isNotEmpty(), loading = state.saving,
            )
            if (!state.together && state.apps.size - state.at > 2) {
                QuietButton(stringResource(R.string.b_share_rest), onSetForRest, Modifier.fillMaxWidth().padding(top = 4.dp), enabled = !state.saving)
            }
        },
    ) {
        Headline(stringResource(R.string.b_onboarding_minutes))
        Spacer(Modifier.height(16.dp))
        TailDial(
            state.minutes, onMinutes, look, stringResource(R.string.b_minutes_a_day), durationText(state.minutes * 60L),
            Modifier.fillMaxWidth().height((LocalConfiguration.current.screenHeightDp - 400).coerceIn(400, 500).dp), FIRST_MINUTES,
            usualMinutes = averageSeconds?.let { (it / 60).toInt() }?.takeIf { it in FIRST_MINUTES },
            usualLabel = averageSeconds?.let { stringResource(R.string.b_onboarding_last_week, durationText(it)) },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIconStack(apps)
                Text(
                    LocalContext.current.resources.appNames(apps.map { it.label }), style = SrType.title.capScale(1.2f), maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Body(stringResource(if (apps.size > 1) R.string.b_onboarding_after_shared else R.string.b_onboarding_after))
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PermissionsStep(steps: List<OnboardingStep>, onBack: () -> Unit, onFinished: () -> Unit, look: KeeperLook) {
    val permissions = rememberPermissions()
    StepPage(steps, OnboardingStep.PERMISSIONS, onBack, field = Field.Day, dock = { PermissionsFooter(permissions.state, permissions.allow, onFinished) }) {
        PermissionsKeeper(permissions.state, look)
        Headline(stringResource(R.string.b_onboarding_permissions), Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(8.dp))
        Body(stringResource(R.string.b_onboarding_permissions_text))
        Spacer(Modifier.height(16.dp))
        PermissionRows(permissions.state, permissions.allow, permissions.openAppInfo)
        PermissionsMissing(permissions.state)
    }
}
