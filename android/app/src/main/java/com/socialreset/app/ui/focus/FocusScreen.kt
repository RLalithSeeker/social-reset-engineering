package com.socialreset.app.ui.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import com.socialreset.app.keeper.Personality
import com.socialreset.app.platform.PermissionChecker.Protection
import com.socialreset.app.rules.AppRef
import com.socialreset.app.ui.crew.FocusClimb
import com.socialreset.app.ui.crew.FocusLaunch
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.LocalClimbGround
import com.socialreset.app.ui.crew.Numerals
import com.socialreset.app.ui.crew.PerchedNumber
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.kit.AppIconStack
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.ButtonPair
import com.socialreset.app.ui.kit.Chip
import com.socialreset.app.ui.kit.ChipRow
import com.socialreset.app.ui.kit.ErrorLine
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.Hairline
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.HoldButton
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.OnResume
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Segment
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.SoftButton
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.StepperRow
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.TabScreen
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.tnum
import com.socialreset.app.ui.today.rememberOwnLook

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
        rememberOwnLook(),
    )
}

@Composable
fun FocusScreen(state: FocusUi, canStart: Boolean, actions: FocusActions, look: KeeperLook = Personality.GENTLE.look) = when (state) {
    FocusUi.Loading -> TabScreen(stringResource(R.string.a_focus), field = Field.Day) {}
    is FocusUi.Setup -> SetupScreen(state, canStart, actions, look)
    is FocusUi.Running, is FocusUi.Done -> ClimbScreen(state, actions, look)
}

/** What a pull on the Keeper can reach. Longer sessions are set with the row below it. */
private val PULL_MINUTES = 5..90
private val QUICK_MINUTES = listOf(15, 25, 45, 60, 90)

@Composable
private fun SetupScreen(state: FocusUi.Setup, canStart: Boolean, actions: FocusActions, look: KeeperLook) {
    val draft = state.draft
    val length = pluralStringResource(R.plurals.a_minutes, draft.minutes, draft.minutes)
    // Only ever grows: a scale that shrank under a pull would end the pull.
    val most = remember { intArrayOf(PULL_MINUTES.last) }
    most[0] = maxOf(most[0], draft.minutes)
    TabScreen(
        stringResource(R.string.a_focus),
        field = Field.Day,
        hero = {
            Segment(
                listOf(stringResource(R.string.a_one_stretch), stringResource(R.string.a_pomodoro)), if (draft.pomodoro) 1 else 0,
                { index -> actions.onEdit { it.copy(pomodoro = index == 1) } },
            )
            if (draft.pomodoro) {
                Headline(stringResource(R.string.a_ends_at, clockTime(state.now + draft.plan.totalSeconds())), Modifier.padding(top = 20.dp))
                Body(
                    stringResource(
                        if (draft.rounds > 1) R.string.a_pomodoro_text else R.string.a_pomodoro_text_single,
                        durationText(draft.plan.focusSeconds()),
                    ),
                    Modifier.padding(top = 4.dp),
                )
                val total = draft.plan.totalSeconds()
                PerchedNumber(numerals(total), look, Modifier.fillMaxWidth().padding(top = 8.dp), description = durationText(total))
            } else {
                FocusLaunch(
                    draft.minutes, { value -> actions.onEdit { it.copy(minutes = value) } }, actions.onStart, look,
                    stringResource(R.string.a_length), length, Modifier.fillMaxWidth().padding(top = 4.dp).height(launchHeight()),
                    range = PULL_MINUTES.first..most[0],
                    enabled = canStart && !state.starting && draft.apps.isNotEmpty(),
                    most = REGULAR_MINUTES.last, note = stringResource(R.string.a_ends_at, clockTime(state.now + draft.minutes * 60L)),
                )
            }
        },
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
        if (state.noApps) ErrorLine(stringResource(R.string.a_pick_one_app), Modifier.padding(bottom = 4.dp))
        ListRow(
            if (draft.apps.isEmpty()) stringResource(R.string.a_choose_apps)
            else pluralStringResource(R.plurals.a_apps_close, draft.apps.size, draft.apps.size),
            onClick = { actions.onPickApps(draft.apps) }, chevron = true,
            leading = if (draft.apps.isEmpty()) null else ({ AppIconStack(draft.apps) }),
        )
        Hairline(Modifier.padding(bottom = 12.dp))
        if (draft.pomodoro) PomodoroSteps(draft, actions) else StretchSteps(state, actions)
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
    }
}

/** What the bars, the switch above and the first row below leave, so nothing is cut in half at rest. */
@Composable
private fun launchHeight() = (LocalConfiguration.current.screenHeightDp - 460).coerceIn(372, 480).dp

/** The numerals know digits, h and m. */
private fun numerals(seconds: Long): String = (seconds / 60).let { if (it < 60) "${it}m" else "${it / 60}h ${it % 60}m" }

@Composable
private fun StretchSteps(state: FocusUi.Setup, actions: FocusActions) {
    val minutes = state.draft.minutes
    ChipRow(wrap = false) {
        QUICK_MINUTES.forEach { quick ->
            Chip(stringResource(R.string.a_minutes_short, quick), quick == minutes, { actions.onEdit { it.copy(minutes = quick) } })
        }
    }
}

@Composable
private fun PomodoroSteps(draft: FocusDraft, actions: FocusActions) {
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

/** From the first star to the finished drawing without a cut: running and done are the same climb. */
@Composable
private fun ClimbScreen(state: FocusUi, actions: FocusActions, look: KeeperLook) {
    val running = state as? FocusUi.Running
    val done = state as? FocusUi.Done
    val session = running?.session ?: done?.session ?: return
    val total = (session.plan.focusSeconds() / 60).toInt()
    val finished = done != null
    val haptics = rememberHaptics()
    LaunchedEffect(finished) { if (finished) haptics.play(Feel.Success) }
    FocusClimb(
        minutesDone = (running?.tick?.focusedSeconds ?: done?.focusedSeconds ?: 0L) / 60f,
        minutesTotal = total,
        look = look,
        modifier = Modifier.fillMaxSize(),
        paused = running != null && running.tick.phase != FocusPhase.FOCUS,
        done = finished,
    ) {
        // The words keep to the top and the buttons to the bottom; the climb is in between.
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                when {
                    running != null -> RunningWords(running)
                    done != null -> DoneWords(done)
                }
                Spacer(Modifier.height(24.dp))
                Spacer(Modifier.weight(1f))
                CompositionLocalProvider(LocalField provides LocalClimbGround.current) {
                    when {
                        running != null -> RunningHands(running, actions)
                        done != null -> DoneHands(done, actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.RunningWords(state: FocusUi.Running) {
    val tick = state.tick
    val plan = state.session.plan
    val left = countdownText(tick.secondsLeftInPhase)
    val leftText = when {
        tick.phase == FocusPhase.PAUSED -> stringResource(R.string.a_left_when_back)
        tick.phase == FocusPhase.BREAK -> stringResource(R.string.a_of_break_left)
        plan is FocusPlan.Pomodoro -> stringResource(R.string.a_left_in_round, tick.round)
        else -> stringResource(R.string.a_left)
    }
    Numerals(left, Modifier.align(Alignment.CenterHorizontally), height = 76.dp, description = "$left $leftText", fill = false)
    val center = Modifier.fillMaxWidth()
    Text(
        when (tick.phase) {
            FocusPhase.PAUSED -> stringResource(R.string.a_paused)
            FocusPhase.BREAK -> stringResource(R.string.a_break)
            else -> state.session.name
        },
        center.padding(top = 8.dp).semantics { heading() }, style = SrType.headlineSmall, color = LocalField.current.ink, textAlign = TextAlign.Center,
    )
    Text(runningDetail(state), center.padding(top = 2.dp), style = SrType.body.tnum(), color = LocalField.current.ink, textAlign = TextAlign.Center)
}

@Composable
private fun ColumnScope.RunningHands(state: FocusUi.Running, actions: FocusActions) {
    val session = state.session
    val tick = state.tick
    val resting = tick.phase == FocusPhase.BREAK
    val paused = tick.phase == FocusPhase.PAUSED
    var ending by rememberSaveable { mutableStateOf(false) }
    if (session.apps.isNotEmpty()) {
        Row(Modifier.align(Alignment.CenterHorizontally), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            AppIconStack(session.apps)
            val count = session.apps.size
            Text(
                when {
                    resting -> stringResource(R.string.a_apps_open)
                    paused -> pluralStringResource(R.plurals.a_apps_stay_closed, count, count)
                    else -> pluralStringResource(R.plurals.a_apps_closed, count, count)
                },
                Modifier.weight(1f, fill = false), style = SrType.title, color = LocalField.current.ink,
            )
        }
    }
    val endEarly: @Composable (Modifier) -> Unit = {
        SoftButton(stringResource(R.string.a_end_early), { ending = true }, it, enabled = !state.busy)
    }
    when {
        // The engine has no way to skip a break, so there is no button that promises it.
        resting -> endEarly(Modifier.padding(top = 16.dp))
        else -> ButtonPair(
            Modifier.padding(top = 16.dp),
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
    if (!resting && !paused && tick.pauseSecondsLeft <= 0) {
        Small(stringResource(R.string.a_pause_used), Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center)
    }
    QuietButton(stringResource(R.string.a_emergency), actions.onEmergency, Modifier.fillMaxWidth().padding(top = 4.dp), icon = R.drawable.ic_state_cut)
    if (ending) {
        EndFocusSheet(session.plan, tick, onDismiss = { ending = false }, onEnd = {
            ending = false
            actions.onEndEarly()
        })
    }
}

/** The stars of the session have become a drawing. The number is what you did, not what was planned. */
@Composable
private fun ColumnScope.DoneWords(state: FocusUi.Done) {
    val minutes = (state.focusedSeconds / 60).toInt()
    Numerals(
        "$minutes", Modifier.align(Alignment.CenterHorizontally).arrive(0), height = 104.dp,
        description = pluralStringResource(R.plurals.a_minutes, minutes, minutes), fill = false,
    )
    Text(
        stringResource(R.string.a_done_title),
        Modifier.fillMaxWidth().padding(top = 8.dp).arrive(3).semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
        style = SrType.headline, color = LocalField.current.ink, textAlign = TextAlign.Center,
    )
    Body(stringResource(R.string.a_done_stars), Modifier.fillMaxWidth().padding(top = 4.dp).arrive(5), textAlign = TextAlign.Center)
}

@Composable
private fun ColumnScope.DoneHands(state: FocusUi.Done, actions: FocusActions) {
    val week = state.weekSeconds?.takeIf { it > 0 }?.let { stringResource(R.string.a_done_week, durationText(it)) + " " }.orEmpty()
    val count = state.session.apps.size
    Body(
        week + if (count > 0) pluralStringResource(R.plurals.a_done_apps, count, count) else "",
        Modifier.fillMaxWidth().arrive(8), textAlign = TextAlign.Center,
    )
    PrimaryButton(stringResource(R.string.a_back_to_today), actions.onDone, Modifier.padding(top = 16.dp).arrive(10))
    SoftButton(stringResource(R.string.a_same_again), actions.onAgain, Modifier.padding(top = 8.dp).arrive(11), enabled = !state.starting)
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

/** Also used by the block screen. Ending takes a held finger, so it is never an accident. */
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
        HoldButton(
            stringResource(R.string.a_end_early), onEnd, Modifier.fillMaxWidth().padding(top = 8.dp),
            holdingText = stringResource(R.string.a_keep_holding),
        )
        Small(stringResource(R.string.a_hold_to_end), Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center)
    }
