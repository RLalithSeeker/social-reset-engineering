package com.socialreset.app.ui.people

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.SocialResetApp
import com.socialreset.app.keeper.Personality
import com.socialreset.app.pairing.PairingInvite
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.TailMode
import com.socialreset.app.ui.crew.TailProgress
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.crew.peerLook
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.PlainCard
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.SectionTitle
import com.socialreset.app.ui.kit.Skeleton
import com.socialreset.app.ui.kit.SrTextField
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.arrive
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.kit.rememberNow
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.today.rememberOwnLook
import kotlinx.coroutines.delay

@Composable
fun PairingRoute(mode: PairingMode, invite: PairingInvite?, onClose: () -> Unit, onPaired: () -> Unit) {
    val context = LocalContext.current
    val timeSource = (context.applicationContext as SocialResetApp).container.timeSource
    // A second link must not find the state of the first.
    val viewModel = containerViewModel(key = "pairing ${invite?.sessionId}") { container, saved ->
        PairingViewModel(mode, invite, container.pairingCoordinator, container.timeSource, saved)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val now by rememberNow(timeSource)
    val haptics = rememberHaptics()
    LaunchedEffect(state.step) { if (state.step is PairingStep.Paired) haptics.confirm() }
    PairingScreen(
        state = state,
        now = now,
        actions = PairingActions(
            onName = viewModel::setName,
            onSaveName = viewModel::saveName,
            onTyped = viewModel::setTyped,
            onUseTyped = viewModel::useTyped,
            onScanned = viewModel::scanned,
            onShowCode = viewModel::showCode,
            onEnterCode = viewModel::enterCode,
            onShare = { context.shareText(it) },
            onTheyJoined = viewModel::theyJoined,
            onAccept = viewModel::acceptInvite,
            onMatch = viewModel::theyMatch,
            onDiffer = viewModel::theyDiffer,
            onPaired = onPaired,
            onClose = onClose,
        ),
        look = rememberOwnLook(),
    )
}

/** Opens the system share sheet with plain text. */
internal fun Context.shareText(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(send, null))
}

class PairingActions(
    val onName: (String) -> Unit,
    val onSaveName: () -> Unit,
    val onTyped: (String) -> Unit,
    val onUseTyped: () -> Unit,
    val onScanned: (String) -> Unit,
    val onShowCode: () -> Unit,
    val onEnterCode: () -> Unit,
    val onShare: (String) -> Unit,
    val onTheyJoined: () -> Unit,
    val onAccept: () -> Unit,
    val onMatch: () -> Unit,
    val onDiffer: () -> Unit,
    val onPaired: () -> Unit,
    val onClose: () -> Unit,
)

@Composable
fun PairingScreen(state: PairingUiState, now: Long, actions: PairingActions, look: KeeperLook = Personality.GENTLE.look) {
    val step = state.step
    PageScreen(
        title = if (step is PairingStep.Paired) null else stringResource(
            when (step) {
                is PairingStep.Check -> R.string.b_pair_check_title
                PairingStep.Different -> R.string.b_pair_different_title
                else -> R.string.b_pair_title
            }
        ),
        onBack = actions.onClose,
        field = Field.People,
        dock = when (step) {
            PairingStep.Name -> ({ IndigoButton(R.string.b_pair_name_save, actions.onSaveName, state.name.isNotBlank(), state.busy) })
            is PairingStep.Show -> ({
                IndigoButton(R.string.b_pair_scanned, actions.onTheyJoined, loading = state.busy)
                Second(R.string.b_pair_type_instead, actions.onEnterCode, !state.busy)
            })
            PairingStep.Enter -> ({
                IndigoButton(R.string.b_pair_use_code, actions.onUseTyped, state.typed.isNotBlank(), state.busy)
                Second(R.string.b_pair_show_mine, actions.onShowCode, !state.busy)
            })
            PairingStep.AskFirst -> ({
                IndigoButton(R.string.b_pair_ask_yes, actions.onAccept, loading = state.busy)
                Second(R.string.b_not_now, actions.onClose)
            })
            is PairingStep.Check -> ({
                IndigoButton(R.string.b_pair_match, actions.onMatch, loading = state.busy)
                Second(R.string.b_pair_differ, actions.onDiffer, !state.busy)
            })
            is PairingStep.Paired -> ({ IndigoButton(R.string.b_done, actions.onPaired) })
            else -> null
        },
    ) {
        if (step is PairingStep.Paired) return@PageScreen PairedStep(step, look)
        if (state.problem != null) {
            Strip(StripKind.Problem, stringResource(state.problem.title()), text = stringResource(state.problem.text()))
            Spacer(Modifier.height(16.dp))
        }
        PairKeeper(state, look)
        when (step) {
            PairingStep.Name -> NameStep(state, actions)
            PairingStep.Creating -> CodeCard { Skeleton(Modifier.fillMaxWidth().height(240.dp)) }
            is PairingStep.Show -> ShowStep(step, now, actions)
            PairingStep.Enter -> EnterStep(state, actions)
            PairingStep.AskFirst -> AskFirstStep()
            is PairingStep.Check -> CheckStep(step)
            PairingStep.Different -> DifferentStep(actions)
            PairingStep.NoCode -> {
                IndigoButton(R.string.b_pair_new_code, actions.onShowCode)
                Spacer(Modifier.height(8.dp))
                QuietButton(stringResource(R.string.b_pair_type_instead), actions.onEnterCode, Modifier.fillMaxWidth())
            }
            is PairingStep.Paired -> Unit
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Two creatures that know each other now. */
@Composable
private fun ColumnScope.PairedStep(step: PairingStep.Paired, look: KeeperLook) {
    val own = rememberKeeperState()
    val other = rememberKeeperState()
    LaunchedEffect(Unit) {
        own.lookAt(1f, 0f)
        other.lookAt(-1f, 0f)
        own.hop()
        delay(220)
        other.hop()
    }
    Spacer(Modifier.weight(1f))
    Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom) {
        Keeper(look, Modifier.size(144.dp, 180.dp), mood = Mood.Joy, state = own)
        Keeper(peerLook(step.deviceId), Modifier.size(144.dp, 180.dp), Pose.Wave, Mood.Joy, state = other)
    }
    Spacer(Modifier.weight(1f))
    Headline(stringResource(R.string.b_pair_done, step.name))
    Spacer(Modifier.height(8.dp))
    Body(stringResource(R.string.b_pair_done_text))
    Spacer(Modifier.height(16.dp))
}

/** One Keeper through every step. It waves, sits on the code, reads what you type, and is the lock that has to close. */
@Composable
private fun ColumnScope.PairKeeper(state: PairingUiState, look: KeeperLook) {
    val keeper = rememberKeeperState()
    val step = state.step
    val onCard = step is PairingStep.Show || step == PairingStep.Creating
    LaunchedEffect(step, state.typed, state.name) {
        when (step) {
            PairingStep.Enter -> keeper.lookAt(state.typed.length % LINE / (LINE / 2f) - 1f, 1f)
            PairingStep.Name -> keeper.lookAt(state.name.length % LINE / (LINE / 2f) - 1f, 1f)
            is PairingStep.Show, is PairingStep.Check -> keeper.lookAt(0f, 1f)
            else -> keeper.lookAhead()
        }
    }
    LaunchedEffect(onCard) { if (onCard) keeper.land() }
    // The open lock reaches higher than the others.
    if (step is PairingStep.Check) Spacer(Modifier.height(16.dp))
    Keeper(
        look, Modifier.align(Alignment.CenterHorizontally).size(116.dp, 145.dp),
        pose = when (step) {
            PairingStep.Name, PairingStep.AskFirst -> Pose.Wave
            else -> Pose.Sit
        },
        mood = when {
            step == PairingStep.Different || state.problem != null -> Mood.Wary
            state.busy || step is PairingStep.Check -> Mood.Listen
            else -> Mood.Calm
        },
        tail = when (step) {
            is PairingStep.Check -> TailMode.Lock(open = !state.busy)
            PairingStep.Different -> TailMode.Lock(open = false)
            else -> TailMode.Own
        },
        state = keeper,
    )
    // On the code it sits; everywhere else there is air under it.
    if (!onCard) Spacer(Modifier.height(16.dp))
}

/** Letters on one line of a text field, more or less. */
private const val LINE = 30

@Composable
private fun IndigoButton(text: Int, onClick: () -> Unit, enabled: Boolean = true, loading: Boolean = false) =
    PersonButton(stringResource(text), onClick, Modifier.fillMaxWidth(), enabled, loading, icon = null, filled = true)

@Composable
private fun Second(text: Int, onClick: () -> Unit, enabled: Boolean = true) =
    QuietButton(stringResource(text), onClick, Modifier.fillMaxWidth().padding(top = 4.dp), enabled = enabled)

@Composable
private fun ColumnScope.NameStep(state: PairingUiState, actions: PairingActions) {
    Body(stringResource(R.string.b_pair_name_text))
    Spacer(Modifier.height(16.dp))
    SrTextField(
        value = state.name,
        onValueChange = actions.onName,
        label = stringResource(R.string.b_pair_name),
        maxLength = 40,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { actions.onSaveName() }),
    )
}

@Composable
private fun CodeCard(content: @Composable () -> Unit) {
    PlainCard(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.widthIn(max = 208.dp)) { content() }
        }
    }
}

@Composable
private fun ColumnScope.ShowStep(step: PairingStep.Show, now: Long, actions: PairingActions) {
    CodeCard { QrCode(step.invite, stringResource(R.string.b_pair_qr)) }
    Spacer(Modifier.height(12.dp))
    PersonButton(stringResource(R.string.b_pair_share), { actions.onShare(step.invite) }, Modifier.fillMaxWidth(), icon = null)
    Spacer(Modifier.height(16.dp))
    Body(stringResource(R.string.b_pair_show_text))
    Spacer(Modifier.height(16.dp))
    TailProgress((step.expiresAt - now) / CODE_SECONDS, Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    Body(
        stringResource(R.string.b_pair_works_for, countdownText(step.expiresAt - now)),
        Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ColumnScope.EnterStep(state: PairingUiState, actions: PairingActions) {
    val clipboard = LocalClipboardManager.current
    // Somebody who opened a damaged link has not asked to scan anything.
    CodeCamera(askAtOnce = state.problem == null, actions.onScanned)
    SrTextField(
        value = state.typed,
        onValueChange = actions.onTyped,
        label = stringResource(R.string.b_pair_enter_label),
        placeholder = "socialreset://pair",
        maxLength = MAX_CODE,
        singleLine = false,
        minLines = 2,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { actions.onUseTyped() }),
    )
    QuietButton(stringResource(R.string.b_pair_paste), { clipboard.getText()?.let { actions.onTyped(it.text.trim().take(MAX_CODE)) } })
}

@Composable
private fun ColumnScope.AskFirstStep() {
    Headline(stringResource(R.string.b_pair_ask_title))
    Spacer(Modifier.height(8.dp))
    Body(stringResource(R.string.b_pair_ask_text))
}

@Composable
private fun ColumnScope.CheckStep(step: PairingStep.Check) {
    Body(stringResource(R.string.b_pair_check_text))
    Spacer(Modifier.height(24.dp))
    val spoken = step.words.joinToString(", ")
    Column(
        Modifier.clearAndSetSemantics { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        step.words.forEachIndexed { index, word -> Text(word, Modifier.arrive(index * 3), style = SrType.display.capScale(1f)) }
    }
    Spacer(Modifier.weight(1f))
    SectionTitle(stringResource(R.string.b_pair_check_question, step.name))
}

@Composable
private fun DifferentStep(actions: PairingActions) {
    Strip(StripKind.Problem, stringResource(R.string.b_pair_different), text = stringResource(R.string.b_pair_different_text))
    Spacer(Modifier.height(16.dp))
    Body(stringResource(R.string.b_pair_different_next))
    Spacer(Modifier.height(16.dp))
    IndigoButton(R.string.b_try_again, actions.onShowCode)
    Spacer(Modifier.height(8.dp))
    QuietButton(stringResource(R.string.b_pair_type_instead), actions.onEnterCode, Modifier.fillMaxWidth())
}

private const val MAX_CODE = 512

/** How long the relay keeps a code. */
private const val CODE_SECONDS = 300f

internal fun PairingProblem.title(): Int = when (this) {
    PairingProblem.OFFLINE -> R.string.b_pair_offline
    PairingProblem.ENDED -> R.string.b_pair_ended
    PairingProblem.UNKNOWN_CODE -> R.string.b_pair_unknown
    PairingProblem.USED -> R.string.b_pair_used
    PairingProblem.NOT_JOINED -> R.string.b_pair_not_joined
    PairingProblem.TOO_MANY -> R.string.b_pair_too_many
    PairingProblem.OWN_CODE -> R.string.b_pair_own
    PairingProblem.NOT_A_CODE -> R.string.b_pair_not_a_code
    PairingProblem.KEY_CHANGED -> R.string.b_pair_key_changed
    PairingProblem.SERVER -> R.string.b_pair_server
}

internal fun PairingProblem.text(): Int = when (this) {
    PairingProblem.OFFLINE -> R.string.b_pair_offline_text
    PairingProblem.ENDED -> R.string.b_pair_ended_text
    PairingProblem.UNKNOWN_CODE -> R.string.b_pair_unknown_text
    PairingProblem.USED -> R.string.b_pair_used_text
    PairingProblem.NOT_JOINED -> R.string.b_pair_not_joined_text
    PairingProblem.TOO_MANY -> R.string.b_pair_too_many_text
    PairingProblem.OWN_CODE -> R.string.b_pair_own_text
    PairingProblem.NOT_A_CODE -> R.string.b_pair_not_a_code_text
    PairingProblem.KEY_CHANGED -> R.string.b_pair_key_changed_text
    PairingProblem.SERVER -> R.string.b_pair_server_text
}
