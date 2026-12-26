package com.socialreset.app.ui.focus

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.SocialResetApp
import com.socialreset.app.enforcement.AccessibilityEnforcementService
import com.socialreset.app.focus.FocusPhase
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.focus.FocusPreset
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.platform.PermissionChecker.Protection
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.kit.AppIconStack
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.ButtonPair
import com.socialreset.app.ui.kit.Chip
import com.socialreset.app.ui.kit.ChipRow
import com.socialreset.app.ui.kit.ErrorLine
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.PosterScreen
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Segment
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SoftButton
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.StepperFrame
import com.socialreset.app.ui.kit.StepperRow
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.TabScreen
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.tnum
import com.socialreset.app.ui.thread.Coil

class FocusActions(
    val onEdit: ((FocusDraft) -> FocusDraft) -> Unit = {},
    val onPickApps: (List<AppRef>) -> Unit = {},
    val onUsePreset: (FocusPreset) -> Unit = {},
    val onSavePreset: () -> Unit = {},
    val onDeletePreset: (String) -> Unit = {},
    val onStart: () -> Unit = {},
    val onFixPermissions: () -> Unit = {},
    val onPause: () -> Unit = {},
    val onResume: () -> Unit = {},
    val onEndEarly: () -> Unit = {},
    val onEmergency: () -> Unit = {},
    val onAgain: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/** [picked] is applied once and then handed back through [onPickedApplied]. */
@Composable
fun FocusRoute(
    picked: List<AppRef>?,
    onPickedApplied: () -> Unit,
    onPickApps: (List<AppRef>) -> Unit,
    onFixPermissions: () -> Unit,
    onEmergency: () -> Unit,
    onToday: () -> Unit,
    onImmersive: (Boolean) -> Unit,
) {
    val viewModel = containerViewModel { container, saved ->
        FocusViewModel(container.focusManager, container.ruleRepository, container.insightsRepository, container.timeSource, saved)
    }
    val container = (LocalContext.current.applicationContext as SocialResetApp).container
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Focus needs to notice apps, not to count minutes.
    var protection by remember { mutableStateOf(container.permissionChecker.status().protection) }
    val running by AccessibilityEnforcementService.running.collectAsState()
    LaunchedEffect(running) { protection = container.permissionChecker.status().protection }
    OnResume { protection = container.permissionChecker.status().protection }

    LaunchedEffect(picked) {
        if (picked != null) {
            viewModel.edit { it.copy(apps = picked) }
            onPickedApplied()
        }
    }
    val immersive = state is FocusUi.Running || state is FocusUi.Done
    LaunchedEffect(immersive) { onImmersive(immersive) }

    FocusScreen(
        state, canStart = protection != Protection.OFF,
        FocusActions(
            onEdit = viewModel::edit,
            onPickApps = onPickApps,
            onUsePreset = viewModel::use,
            onSavePreset = viewModel::savePreset,
            onDeletePreset = { viewModel.deletePreset(it) },
            onStart = viewModel::start,
            onFixPermissions = onFixPermissions,
            onPause = { viewModel.pause() },
            onResume = { viewModel.resume() },
            onEndEarly = { viewModel.endEarly() },
            onEmergency = onEmergency,
            onAgain = { (state as? FocusUi.Done)?.let { viewModel.again(it.session) } },
            onDone = {
                (state as? FocusUi.Done)?.let { viewModel.closeDone(it.session) }
                onToday()
            },
        ),
    )
}

@Composable
fun FocusScreen(state: FocusUi, canStart: Boolean, actions: FocusActions) = when (state) {
    FocusUi.Loading -> TabScreen(stringResource(R.string.a_focus)) {}
    is FocusUi.Setup -> SetupScreen(state, canStart, actions)
    is FocusUi.Running -> RunningScreen(state, actions)
    is FocusUi.Done -> DoneScreen(state, actions)
}

@Composable
private fun SetupScreen(state: FocusUi.Setup, canStart: Boolean, actions: FocusActions) {
    val draft = state.draft
    val length = pluralStringResource(R.plurals.a_minutes, draft.minutes, draft.minutes)
    TabScreen(
        stringResource(R.string.a_focus),
        dock = {
            PrimaryButton(
                if (draft.pomodoro) pluralStringResource(R.plurals.a_start_rounds, draft.rounds, draft.rounds)
                else stringResource(R.string.a_start_length, length),
                actions.onStart, enabled = canStart, loading = state.starting,
            )
        },
    ) {
        if (!canStart) {
            Strip(
                StripKind.Problem, stringResource(R.string.a_focus_blocked), Modifier.padding(bottom = 16.dp),
                text = stringResource(R.string.a_focus_blocked_text), action = stringResource(R.string.a_fix_it),
                onAction = actions.onFixPermissions,
            )
        }
        Segment(
            listOf(stringResource(R.string.a_one_stretch), stringResource(R.string.a_pomodoro)), if (draft.pomodoro) 1 else 0,
            { index -> actions.onEdit { it.copy(pomodoro = index == 1) } },
        )
        if (draft.pomodoro) PomodoroSetup(state, actions) else StretchSetup(state, actions)

        SrTextField(
            draft.name, { name -> actions.onEdit { it.copy(name = name) } }, stringResource(R.string.a_what_doing),
            Modifier.padding(top = 16.dp), maxLength = 60,
            error = if (state.noName) stringResource(R.string.a_name_first) else null,
        )
        ChipRow(Modifier.padding(top = 16.dp)) {
            state.presets.forEach { Chip(it.name, it == state.preset, { actions.onUsePreset(it) }) }
            if (state.preset == null) Chip(stringResource(R.string.a_save_preset), false, actions.onSavePreset, icon = R.drawable.ic_plus)
        }
        state.preset?.let { QuietButton(stringResource(R.string.a_delete_preset, it.name), { actions.onDeletePreset(it.id) }) }
        Hairline(Modifier.padding(top = 12.dp))
        ListRow(
            if (draft.apps.isEmpty()) stringResource(R.string.a_choose_apps)
            else pluralStringResource(R.plurals.a_apps_close, draft.apps.size, draft.apps.size),
            onClick = { actions.onPickApps(draft.apps) }, chevron = true,
            leading = if (draft.apps.isEmpty()) null else ({ AppIconStack(draft.apps) }),
        )
        Hairline()
        if (state.noApps) ErrorLine(stringResource(R.string.a_pick_one_app), Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun StretchSetup(state: FocusUi.Setup, actions: FocusActions) {
    val minutes = state.draft.minutes
    val label = stringResource(R.string.a_length)
    val spoken = label + ", " + pluralStringResource(R.plurals.a_minutes, minutes, minutes)
    StepperFrame(
        minutes, { value -> actions.onEdit { it.copy(minutes = value) } }, REGULAR_MINUTES, label, Modifier.padding(top = 24.dp),
    ) {
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Coil(
                coilTurns(state.draft.plan), 1f,
                Modifier.widthIn(max = minOf(maxWidth, 200.dp)).clearAndSetSemantics {
                    contentDescription = spoken
                    liveRegion = LiveRegionMode.Polite
                },
                stroke = 11.dp,
            ) {
                Text("$minutes", style = SrType.display.copy(fontSize = SrType.display.fontSize * .8f).capScale(1.05f), maxLines = 1)
                Text(stringResource(R.string.a_min), style = SrType.small.capScale(1.05f), color = Dye.inkSoft)
            }
        }
    }
    Small(
        stringResource(R.string.a_one_turn, clockTime(state.now + minutes * 60L)),
        Modifier.fillMaxWidth().padding(top = 12.dp), textAlign = TextAlign.Center,
    )
}

@Composable
private fun PomodoroSetup(state: FocusUi.Setup, actions: FocusActions) {
    val draft = state.draft
    Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Coil(coilTurns(draft.plan), 1f, Modifier.widthIn(max = 132.dp), stroke = 6.dp) {
            Text("${draft.rounds}", style = SrType.headlineSmall.capScale(1.05f))
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.a_ends_at, clockTime(state.now + draft.plan.totalSeconds())), style = SrType.headlineSmall)
            Small(
                stringResource(
                    if (draft.rounds > 1) R.string.a_pomodoro_text else R.string.a_pomodoro_text_single,
                    durationText(draft.plan.focusSeconds()),
                ),
                Modifier.padding(top = 4.dp),
            )
        }
    }
    Column(Modifier.padding(top = 12.dp)) {
        StepperRow(
            stringResource(R.string.a_focus), draft.focusMinutes, { v -> actions.onEdit { it.copy(focusMinutes = v) } },
            POMODORO_FOCUS, stringResource(R.string.a_minutes_short, draft.focusMinutes), step = 5,
        )
        StepperRow(
            stringResource(R.string.a_break), draft.breakMinutes, { v -> actions.onEdit { it.copy(breakMinutes = v) } },
            POMODORO_BREAK, stringResource(R.string.a_minutes_short, draft.breakMinutes),
        )
        StepperRow(
            stringResource(R.string.a_rounds), draft.rounds, { v -> actions.onEdit { it.copy(rounds = v) } },
            POMODORO_ROUNDS, "${draft.rounds}",
        )
    }
}

@Composable
private fun RunningScreen(state: FocusUi.Running, actions: FocusActions) {
    val tick = state.tick
    val session = state.session
    val resting = tick.phase == FocusPhase.BREAK
    val paused = tick.phase == FocusPhase.PAUSED
    val field = if (resting) Field.Ground else Field.Madder
    var ending by rememberSaveable { mutableStateOf(false) }

    val heading: @Composable () -> Unit = {
        Headline(
            when {
                paused -> stringResource(R.string.a_paused)
                resting -> stringResource(R.string.a_break)
                else -> session.name
            }
        )
        Text(runningDetail(state), Modifier.padding(top = 4.dp), style = SrType.body.tnum())
    }
    val controls: @Composable () -> Unit = {
        if (session.apps.isNotEmpty()) {
            Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                AppIconStack(session.apps)
                val count = session.apps.size
                Text(
                    when {
                        resting -> stringResource(R.string.a_apps_open)
                        paused -> pluralStringResource(R.plurals.a_apps_stay_closed, count, count)
                        else -> pluralStringResource(R.plurals.a_apps_closed, count, count)
                    },
                    style = SrType.title,
                )
            }
        }
        val endEarly: @Composable (Modifier) -> Unit = {
            SoftButton(stringResource(R.string.a_end_early), { ending = true }, it, enabled = !state.busy)
        }
        when {
            // The engine has no way to skip a break, so there is no button that promises it.
            resting -> endEarly(Modifier.padding(top = 24.dp))
            else -> ButtonPair(
                Modifier.padding(top = 24.dp),
                first = {
                    if (paused) PrimaryButton(stringResource(R.string.a_resume), actions.onResume, it, enabled = !state.busy, icon = R.drawable.ic_play)
                    else PrimaryButton(
                        stringResource(R.string.a_pause), actions.onPause, it,
                        enabled = !state.busy && tick.pauseSecondsLeft > 0, icon = R.drawable.ic_pause,
                    )
                },
                second = endEarly,
            )
        }
        if (!resting && !paused && tick.pauseSecondsLeft <= 0) Small(stringResource(R.string.a_pause_used), Modifier.padding(top = 8.dp))
        QuietButton(stringResource(R.string.a_emergency), actions.onEmergency, Modifier.fillMaxWidth().padding(top = 8.dp))
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    PosterScreen(
        field,
        art = { RunningCoil(state, if (resting) Dye.sunken else Dye.raised) },
        header = if (landscape) null else ({ heading() }),
    ) {
        if (landscape) heading()
        controls()
    }
    if (ending) {
        EndFocusSheet(session.plan, tick, onDismiss = { ending = false }, onEnd = {
            ending = false
            actions.onEndEarly()
        })
    }
}

@Composable
private fun RunningCoil(state: FocusUi.Running, track: androidx.compose.ui.graphics.Color) {
    val tick = state.tick
    val plan = state.session.plan
    val text = countdownText(tick.secondsLeftInPhase)
    Coil(coilTurns(plan), coilFraction(plan, tick), Modifier.padding(horizontal = 20.dp).widthIn(max = 336.dp), track = track) {
        val size = SrType.timer.fontSize * (if (text.length > 5) .56f else .8f)
        Text(text, style = SrType.timer.copy(fontSize = size).capScale(1.05f), maxLines = 1, softWrap = false)
        Text(
            when {
                tick.phase == FocusPhase.PAUSED -> stringResource(R.string.a_left_when_back)
                tick.phase == FocusPhase.BREAK -> stringResource(R.string.a_of_break_left)
                plan is FocusPlan.Pomodoro -> stringResource(R.string.a_left_in_round, tick.round)
                else -> stringResource(R.string.a_left)
            },
            style = SrType.body.capScale(1.15f), textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun runningDetail(state: FocusUi.Running): String {
    val tick = state.tick
    val end = clockTime(tick.endsAt)
    return when {
        tick.phase == FocusPhase.PAUSED -> stringResource(R.string.a_starts_again_in, countdownText(tick.pauseSecondsLeft))
        tick.phase == FocusPhase.BREAK -> stringResource(R.string.a_round_starts_at, tick.round + 1, end)
        state.session.plan !is FocusPlan.Pomodoro -> stringResource(R.string.a_ends_at, end)
        tick.round < tick.rounds -> stringResource(R.string.a_round_break_at, tick.round, tick.rounds, end)
        else -> stringResource(R.string.a_round_ends_at, tick.round, tick.rounds, end)
    }
}

/** Also used by the block screen. */
@Composable
fun EndFocusSheet(plan: FocusPlan, tick: FocusTick, onDismiss: () -> Unit, onEnd: () -> Unit) =
    SrSheet(onDismiss, stringResource(R.string.a_end_now_question)) {
        val left = ((secondsLeft(plan, tick) + 59) / 60).toInt()
        val did = (tick.focusedSeconds / 60).toInt()
        Body(
            pluralStringResource(R.plurals.a_min_left, left, left) +
                if (did > 0) " " + pluralStringResource(R.plurals.a_did_count, did, did) else "",
            Modifier.padding(top = 8.dp),
        )
        PrimaryButton(stringResource(R.string.a_keep_going), onDismiss, Modifier.padding(top = 24.dp))
        QuietButton(stringResource(R.string.a_end_early), onEnd, Modifier.fillMaxWidth().padding(top = 8.dp))
    }

@Composable
private fun DoneScreen(state: FocusUi.Done, actions: FocusActions) {
    val minutes = (state.focusedSeconds / 60).toInt()
    PosterScreen(
        Field.Madder,
        art = {
            Coil(coilTurns(state.session.plan), 1f, Modifier.padding(horizontal = 20.dp).widthIn(max = 300.dp), track = Dye.raised) {
                Text("$minutes", style = SrType.display.capScale(1.05f))
                Text(stringResource(R.string.a_min), style = SrType.body.capScale(1.15f))
            }
        },
    ) {
        Headline(stringResource(R.string.a_done_title))
        val week = state.weekSeconds?.takeIf { it > 0 }?.let { stringResource(R.string.a_done_week, durationText(it)) + " " }.orEmpty()
        val count = state.session.apps.size
        Body(week + if (count > 0) pluralStringResource(R.plurals.a_done_apps, count, count) else "", Modifier.padding(top = 8.dp))
        PrimaryButton(stringResource(R.string.a_back_to_today), actions.onDone, Modifier.padding(top = 24.dp))
        QuietButton(
            stringResource(R.string.a_same_again), actions.onAgain, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !state.starting,
        )
    }
}
