package com.socialreset.app.ui.block

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.passes.Pass
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.ui.checkin.CheckInScreen
import com.socialreset.app.ui.emergency.EmergencyScreen
import com.socialreset.app.ui.focus.EndFocusSheet
import com.socialreset.app.ui.focus.coilFraction
import com.socialreset.app.ui.focus.coilTurns
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.ButtonPair
import com.socialreset.app.ui.kit.CardState
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.ListRow
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.PosterScreen
import com.socialreset.app.ui.kit.PrimaryButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.SrSheet
import com.socialreset.app.ui.kit.StateCard
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.tnum
import com.socialreset.app.ui.thread.Coil
import com.socialreset.app.ui.thread.ReefKnot
import com.socialreset.app.ui.thread.SlippedKnot
import com.socialreset.app.ui.thread.WaitingKnot
import com.socialreset.app.ui.thread.WindowStrand
import java.time.Instant
import java.time.ZoneId

/** Everything the block screen can ask for. The first group leaves it. */
class BlockActions(
    /** Leaves without a pass: always the home screen, never the app underneath. */
    val onHome: () -> Unit = {},
    val onOpenApp: () -> Unit = {},
    val onOpenFocus: () -> Unit = {},
    val onOpenPeople: () -> Unit = {},
    val onChangedMind: (Pass) -> Unit = {},
    val onCallEmergency: () -> Unit = {},
    val onCallSomeone: () -> Unit = {},

    val onCheckIn: () -> Unit = {},
    val onSend: (String) -> Unit = {},
    val onTakeOffer: () -> Unit = {},
    val onMemory: (Boolean) -> Unit = {},
    val onAsk: (Person) -> Unit = {},
    val onCancelRequest: (String) -> Unit = {},
    val onEmergency: () -> Unit = {},
    val onStartEmergency: (Int) -> Unit = {},
    val onCloseEmergency: () -> Unit = {},
    val onEndFocus: () -> Unit = {},
)

@Composable
fun BlockRoute(viewModel: BlockViewModel, actions: BlockActions, onReveal: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ui = state
    LaunchedEffect(ui?.door) { if (ui?.door == Door.Open) onReveal() }
    if (ui == null) Box(Modifier.fillMaxSize().background(Dye.turmeric)) else BlockScreen(ui, actions)
}

private enum class Scene { Blank, Chat, Emergency, Door, Waiting, Declined, Slipped, Vouched }

private fun BlockUi.scene(): Scene = when (door) {
    Door.Loading, Door.Open -> Scene.Blank
    is Door.Slipped -> Scene.Slipped
    is Door.Vouched -> Scene.Vouched
    is Door.Closed -> when {
        page == BlockPage.Emergency -> Scene.Emergency
        page == BlockPage.Chat -> Scene.Chat
        request is Request.Waiting -> Scene.Waiting
        request is Request.Declined && asking !is Asking.Sending -> Scene.Declined
        else -> Scene.Door
    }
}

@Composable
fun BlockScreen(ui: BlockUi, actions: BlockActions) {
    val scene = ui.scene()
    BackHandler { if (scene == Scene.Emergency) actions.onCloseEmergency() else actions.onHome() }

    val haptics = rememberHaptics()
    LaunchedEffect(scene) { if (scene == Scene.Slipped || scene == Scene.Vouched) haptics.confirm() }

    var choosing by rememberSaveable { mutableStateOf(false) }
    val others = ui.people.filter { it.id != ui.request?.person()?.id }
    val ask = {
        val single = others.singleOrNull()
        if (single != null) actions.onAsk(single) else choosing = true
    }

    AnimatedContent(scene, transitionSpec = { fadeIn(tween(210)) togetherWith fadeOut(tween(120)) }, label = "block") { shown ->
        when (shown) {
            Scene.Blank -> Box(Modifier.fillMaxSize().background(Dye.turmeric))
            Scene.Chat -> CheckInScreen(ui, actions, onAsk = ask)
            Scene.Emergency -> EmergencyScreen(ui.now, ui.busy, actions.onStartEmergency, actions.onCloseEmergency)
            Scene.Door -> DoorScreen(ui, actions, ask)
            Scene.Waiting -> WaitingScreen(ui, others, actions, ask)
            Scene.Declined -> DeclinedScreen(ui, others, actions, ask)
            Scene.Slipped -> SlippedScreen(ui, actions)
            Scene.Vouched -> VouchedScreen(ui, actions)
        }
    }

    if (choosing) {
        SrSheet({ choosing = false }, stringResource(R.string.a_ask_who)) {
            Body(stringResource(R.string.a_ask_who_text, ui.app.label), Modifier.padding(top = 8.dp, bottom = 8.dp))
            others.forEach { person ->
                ListRow(person.name, chevron = true, onClick = {
                    choosing = false
                    actions.onAsk(person)
                })
            }
        }
    }
}

private fun Request.person(): Person? = when (this) {
    is Request.Waiting -> person
    is Request.Declined -> person
    is Request.Expired -> null
}

/** Ask, or say that nobody is paired. */
@Composable
internal fun AskButton(ui: BlockUi, onAsk: () -> Unit, onPair: () -> Unit, filled: Boolean = false) {
    val sending = ui.asking as? Asking.Sending
    when {
        ui.people.isEmpty() -> QuietButton(stringResource(R.string.a_pair_for_next_time), onPair, Modifier.fillMaxWidth())
        sending != null -> PersonButton(stringResource(R.string.a_asking, sending.person.name), {}, loading = true, filled = filled)
        else -> PersonButton(
            ui.people.singleOrNull()?.let { stringResource(R.string.a_ask_name, it.name) } ?: stringResource(R.string.a_ask_person),
            onAsk, filled = filled,
        )
    }
}

@Composable
internal fun AskProblem(ui: BlockUi, actions: BlockActions, modifier: Modifier = Modifier) {
    val failed = ui.asking as? Asking.Failed ?: return
    Strip(
        StripKind.Problem, stringResource(R.string.a_ask_failed, failed.person.name), modifier,
        action = stringResource(R.string.a_try_again), onAction = { actions.onAsk(failed.person) },
    )
}

@Composable
private fun EmergencyQuiet(modifier: Modifier, onClick: () -> Unit) =
    QuietButton(stringResource(R.string.a_emergency), onClick, modifier, icon = R.drawable.ic_state_cut)

@Composable
private fun DoorScreen(ui: BlockUi, actions: BlockActions, onAsk: () -> Unit) {
    val door = ui.door as? Door.Closed ?: return
    val cause = door.cause
    val held = ui.holdLeft > 0 && cause !is BlockCause.InFocus
    var ending by rememberSaveable { mutableStateOf(false) }
    PosterScreen(
        Field.Turmeric,
        art = {
            val tick = ui.focusTick
            if (cause is BlockCause.InFocus && tick != null) FocusCoil(cause, tick)
            else ReefKnot(if (held) .35f else 0f, arrive = true, description = stringResource(R.string.a_knot_tied))
        },
    ) {
        Headline(doorTitle(ui, cause, held))
        if (cause is BlockCause.ScheduleActive && !held) {
            WindowStrand(
                cause.rule.startMinuteOfDay, cause.rule.endMinuteOfDay, Modifier.padding(top = 12.dp),
                nowMinute = minuteOfDay(ui.now), track = Dye.raised,
            )
        }
        val detail = if (held) stringResource(R.string.a_hold_again_in, countdownText(ui.holdLeft)) else causeText(ui, cause)
        Text(detail, Modifier.padding(top = 8.dp), style = SrType.body.tnum())
        if (ui.request is Request.Expired) {
            Body(stringResource(R.string.a_request_expired, ui.request.person.name), Modifier.padding(top = 8.dp))
        }
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) {
            AskProblem(ui, actions)
            when {
                cause is BlockCause.InFocus -> {
                    PrimaryButton(stringResource(R.string.a_back_to_focus), actions.onOpenFocus)
                    AskButton(ui, onAsk, actions.onOpenPeople)
                    ButtonPair(
                        first = { QuietButton(stringResource(R.string.a_end_session_early), { ending = true }, it, enabled = !ui.busy) },
                        second = { EmergencyQuiet(it, actions.onEmergency) },
                    )
                }
                held -> {
                    AskButton(ui, onAsk, actions.onOpenPeople, filled = true)
                    PrimaryButton(
                        stringResource(R.string.a_check_in_at, clockTime(ui.now + ui.holdLeft + 59)), {},
                        enabled = false, icon = R.drawable.ic_tab_keeper,
                    )
                    LeaveOrEmergency(actions)
                }
                else -> {
                    PrimaryButton(
                        stringResource(R.string.a_check_in_with, ui.keeper.name), actions.onCheckIn, icon = R.drawable.ic_tab_keeper,
                    )
                    AskButton(ui, onAsk, actions.onOpenPeople)
                    LeaveOrEmergency(actions)
                }
            }
        }
    }
    val tick = ui.focusTick
    if (ending && cause is BlockCause.InFocus && tick != null) {
        EndFocusSheet(cause.session.plan, tick, onDismiss = { ending = false }, onEnd = {
            ending = false
            actions.onEndFocus()
        })
    }
}

@Composable
private fun LeaveOrEmergency(actions: BlockActions) = ButtonPair(
    first = { QuietButton(stringResource(R.string.a_leave_it), actions.onHome, it) },
    second = { EmergencyQuiet(it, actions.onEmergency) },
)

@Composable
private fun FocusCoil(cause: BlockCause.InFocus, tick: FocusTick) = Coil(
    coilTurns(cause.session.plan), coilFraction(cause.session.plan, tick),
    Modifier.padding(horizontal = 20.dp).widthIn(max = 290.dp), track = Dye.turmericTint,
) {
    val left = countdownText(tick.secondsLeftInPhase)
    Text(left, style = SrType.display.copy(fontSize = SrType.display.fontSize * (if (left.length > 5) .6f else .84f)).capScale(1.15f))
    Body(stringResource(R.string.a_left))
}

@Composable
private fun doorTitle(ui: BlockUi, cause: BlockCause, held: Boolean): String = when {
    held -> stringResource(R.string.a_on_hold, ui.app.label)
    cause is BlockCause.LimitReached ->
        stringResource(if (cause.rule.minutesPerDay == 0) R.string.a_closed_today else R.string.a_used_up_today, ui.app.label)
    cause is BlockCause.ScheduleActive ->
        stringResource(R.string.a_schedule_on, cause.rule.name, clockTime(cause.endsAtEpochSeconds))
    else -> stringResource(R.string.a_in_focus)
}

@Composable
private fun causeText(ui: BlockUi, cause: BlockCause): String = when (cause) {
    is BlockCause.LimitReached -> {
        val limit = cause.rule.minutesPerDay * 60L
        val others = cause.rule.apps.size - 1
        when {
            limit == 0L -> stringResource(R.string.a_closed_today_text)
            cause.rule.shared && others > 0 ->
                pluralStringResource(R.plurals.a_used_of_shared, others, usedOf(cause.usedSeconds, limit), others)
            else -> stringResource(R.string.a_used_of_midnight, usedOf(cause.usedSeconds, limit))
        }
    }
    is BlockCause.ScheduleActive ->
        if (cause.rule.apps.size < 2) stringResource(R.string.a_schedule_closes, ui.app.label)
        else stringResource(R.string.a_schedule_one_of, ui.app.label, cause.rule.apps.size)
    is BlockCause.InFocus -> {
        val end = clockTime(ui.focusTick?.endsAt ?: ui.now)
        stringResource(
            if (cause.session.plan is FocusPlan.Pomodoro) R.string.a_focus_opens_round else R.string.a_focus_opens,
            ui.app.label, cause.session.name, end,
        )
    }
}

/** "48 of 60 min", and never more used than there is. */
@Composable
internal fun usedOf(usedSeconds: Long, limitSeconds: Long): String {
    val used = usedSeconds.coerceAtMost(limitSeconds)
    return if (limitSeconds < 3600 || limitSeconds == 3600L) stringResource(R.string.a_used_of_min, used / 60, limitSeconds / 60)
    else stringResource(R.string.a_used_of, durationText(used), durationText(limitSeconds))
}

internal fun minuteOfDay(epochSeconds: Long): Int =
    Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()).let { it.hour * 60 + it.minute }

@Composable
private fun OtherButton(ui: BlockUi, others: List<Person>, onAsk: () -> Unit, single: Int) {
    val sending = ui.asking as? Asking.Sending
    when {
        sending != null -> PersonButton(stringResource(R.string.a_asking, sending.person.name), {}, loading = true)
        others.isNotEmpty() -> PersonButton(
            others.singleOrNull()?.let { stringResource(single, it.name) } ?: stringResource(R.string.a_ask_someone_else), onAsk,
        )
    }
}

@Composable
private fun WaitingScreen(ui: BlockUi, others: List<Person>, actions: BlockActions, onAsk: () -> Unit) {
    val request = ui.request as? Request.Waiting ?: return
    PosterScreen(Field.Turmeric, art = { WaitingKnot(true, description = stringResource(R.string.a_knot_waiting)) }) {
        StateCard(CardState.Person) {
            Text(stringResource(R.string.a_asked_at, request.person.name, clockTime(request.askedAt)), style = SrType.headlineSmall)
            Text(
                stringResource(R.string.a_request_ends_in, countdownText(request.expiresAt - ui.now)),
                Modifier.padding(top = 4.dp), style = SrType.body.tnum(),
            )
        }
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(8.dp)) {
            AskProblem(ui, actions)
            OtherButton(ui, others, onAsk, R.string.a_ask_name_too)
            ButtonPair(
                first = { QuietButton(stringResource(R.string.a_leave_it), actions.onHome, it) },
                second = {
                    QuietButton(
                        stringResource(R.string.a_cancel_request), { actions.onCancelRequest(request.sessionId) }, it, enabled = !ui.busy,
                    )
                },
            )
        }
    }
}

@Composable
private fun DeclinedScreen(ui: BlockUi, others: List<Person>, actions: BlockActions, onAsk: () -> Unit) {
    val request = ui.request as? Request.Declined ?: return
    PosterScreen(Field.Turmeric, art = { WaitingKnot(false, description = stringResource(R.string.a_knot_open)) }) {
        Headline(stringResource(R.string.a_said_not_now, request.person.name))
        Body(stringResource(R.string.a_declined_text), Modifier.padding(top = 8.dp))
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) {
            AskProblem(ui, actions)
            PrimaryButton(stringResource(R.string.a_leave_it), actions.onHome)
            OtherButton(ui, others, onAsk, R.string.a_ask_name)
            EmergencyQuiet(Modifier.fillMaxWidth(), actions.onEmergency)
        }
    }
}

@Composable
private fun SlippedScreen(ui: BlockUi, actions: BlockActions) {
    val pass = (ui.door as? Door.Slipped)?.pass ?: return
    PosterScreen(Field.Turmeric, art = { SlippedKnot(description = stringResource(R.string.a_knot_slipped)) }) {
        Headline(stringResource(R.string.a_open_until, ui.app.label, clockTime(pass.expiresAt)))
        Body(
            stringResource(R.string.a_closes_by_itself) + " " +
                pluralStringResource(R.plurals.a_passes_left, ui.passesLeft, ui.passesLeft),
            Modifier.padding(top = 8.dp),
        )
        PrimaryButton(stringResource(R.string.a_open_app, ui.app.label), actions.onOpenApp, Modifier.padding(top = 24.dp))
        QuietButton(stringResource(R.string.a_changed_mind), { actions.onChangedMind(pass) }, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

@Composable
private fun VouchedScreen(ui: BlockUi, actions: BlockActions) {
    val door = ui.door as? Door.Vouched ?: return
    val minutes = ((door.pass.expiresAt - door.pass.issuedAt + 30) / 60).toInt()
    PosterScreen(
        Field.Turmeric,
        art = { ReefKnot(.4f, right = Dye.indigo, arrive = true, description = stringResource(R.string.a_knot_vouched)) },
    ) {
        Headline(
            pluralStringResource(R.plurals.a_vouched, minutes, door.name ?: stringResource(R.string.a_someone), minutes)
        )
        Body(
            stringResource(R.string.a_open_until, ui.app.label, clockTime(door.pass.expiresAt)) + " " +
                stringResource(R.string.a_closes_by_itself),
            Modifier.padding(top = 8.dp),
        )
        PrimaryButton(stringResource(R.string.a_open_app, ui.app.label), actions.onOpenApp, Modifier.padding(top = 24.dp))
        QuietButton(stringResource(R.string.a_leave_it), actions.onHome, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}
