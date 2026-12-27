package com.socialreset.app.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.SocialResetApp
import com.socialreset.app.keeper.Personality
import com.socialreset.app.ui.block.Visitor
import com.socialreset.app.ui.crew.Keeper
import com.socialreset.app.ui.crew.KeeperLook
import com.socialreset.app.ui.crew.Mood
import com.socialreset.app.ui.crew.Numerals
import com.socialreset.app.ui.crew.Pose
import com.socialreset.app.ui.crew.look
import com.socialreset.app.ui.crew.peerLook
import com.socialreset.app.ui.crew.rememberAppItem
import com.socialreset.app.ui.crew.rememberKeeperState
import com.socialreset.app.ui.kit.Body
import com.socialreset.app.ui.kit.Chip
import com.socialreset.app.ui.kit.ChipRow
import com.socialreset.app.ui.kit.Headline
import com.socialreset.app.ui.kit.PageScreen
import com.socialreset.app.ui.kit.PersonButton
import com.socialreset.app.ui.kit.QuietButton
import com.socialreset.app.ui.kit.Small
import com.socialreset.app.ui.kit.Strip
import com.socialreset.app.ui.kit.StripKind
import com.socialreset.app.ui.kit.clockTime
import com.socialreset.app.ui.kit.containerViewModel
import com.socialreset.app.ui.kit.countdownText
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.kit.rememberNow
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.today.rememberOwnLook

@Composable
fun RequestRoute(sessionId: String, onClose: () -> Unit) {
    val container = (LocalContext.current.applicationContext as SocialResetApp).container
    val viewModel = containerViewModel(key = "request $sessionId") { container, saved ->
        RequestViewModel(
            sessionId = sessionId,
            incoming = container.resetCoordinator.incoming,
            peers = container.peerRepository.observeAll(),
            lookUp = { container.sessionRepository.byId(it) },
            acceptRequest = { id, seconds -> container.resetCoordinator.acceptRequest(id, seconds) },
            declineRequest = { container.resetCoordinator.declineRequest(it) },
            timeSource = container.timeSource,
            saved = saved,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val now by rememberNow(container.timeSource)
    val haptics = rememberHaptics()
    LaunchedEffect(state) {
        if (state is RequestUiState.Vouched) haptics.confirm()
        if (state is RequestUiState.Declined) onClose()
    }
    val requests by container.resetCoordinator.incoming.collectAsStateWithLifecycle(emptyList())
    // Kept after the answer: the request leaves the list, its creature stays on the page.
    var asker by rememberSaveable { mutableStateOf<String?>(null) }
    var wanted by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(requests) {
        val request = requests.firstOrNull { it.sessionId == sessionId } ?: return@LaunchedEffect
        asker = request.requesterDeviceId
        wanted = request.blockedPackage
    }
    RequestScreen(
        state, now, viewModel::setMinutes, viewModel::vouch, viewModel::decline, onClose,
        look = rememberOwnLook(), visitor = asker?.let { peerLook(it) }, packageName = wanted,
    )
}

@Composable
fun RequestScreen(
    state: RequestUiState,
    now: Long,
    onMinutes: (Int) -> Unit,
    onVouch: () -> Unit,
    onDecline: () -> Unit,
    onClose: () -> Unit,
    look: KeeperLook = Personality.GENTLE.look,
    visitor: KeeperLook? = null,
    packageName: String = "",
) {
    PageScreen(title = null, onBack = onClose, field = Field.Indigo) {
        when (state) {
            RequestUiState.Loading, RequestUiState.Declined -> Unit
            is RequestUiState.Open -> {
                Spacer(Modifier.weight(1f))
                if (visitor != null) {
                    // The app they want, in the arms of their creature. The letter when this phone does not have it.
                    Visitor(
                        visitor, Modifier.align(Alignment.CenterHorizontally).size(176.dp, 220.dp), Pose.Hold, Mood.Listen,
                        rememberAppItem(packageName, state.appLabel ?: "?"), stringResource(R.string.b_request_picture, state.name),
                    )
                }
                Spacer(Modifier.weight(1f))
                OpenRequest(state, now, onMinutes, onVouch, onDecline)
            }
            is RequestUiState.Vouched -> {
                Spacer(Modifier.weight(1f))
                Row(Modifier.align(Alignment.CenterHorizontally), Arrangement.spacedBy(0.dp), Alignment.Bottom) {
                    Keeper(
                        look, Modifier.size(136.dp, 170.dp), mood = Mood.Joy, description = stringResource(R.string.b_request_picture_vouched),
                    )
                    if (visitor != null) {
                        val other = rememberKeeperState()
                        LaunchedEffect(Unit) {
                            other.lookAt(-1f, 0f)
                            other.hop()
                        }
                        Keeper(visitor, Modifier.size(148.dp, 185.dp), Pose.Wave, Mood.Joy, state = other)
                    }
                }
                Spacer(Modifier.weight(1f))
                Headline(stringResource(R.string.b_request_vouched, state.name))
                Spacer(Modifier.height(8.dp))
                Body(stringResource(R.string.b_request_vouched_text, state.appLabel ?: stringResource(R.string.b_the_app), state.minutes))
                Spacer(Modifier.height(24.dp))
                Done(onClose)
            }
            is RequestUiState.Ended -> {
                Spacer(Modifier.weight(1f))
                Keeper(look, Modifier.align(Alignment.CenterHorizontally).size(160.dp, 200.dp), Pose.Sleep)
                Spacer(Modifier.weight(1f))
                Headline(
                    if (state.at != null) stringResource(R.string.b_request_ended_at, clockTime(state.at))
                    else stringResource(R.string.b_request_ended)
                )
                Spacer(Modifier.height(8.dp))
                Body(stringResource(R.string.b_request_ended_text))
                Spacer(Modifier.height(24.dp))
                Done(onClose)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Done(onClose: () -> Unit) =
    PersonButton(stringResource(R.string.b_done), onClose, Modifier.fillMaxWidth(), icon = null, filled = true)

@Composable
private fun ColumnScope.OpenRequest(
    state: RequestUiState.Open,
    now: Long,
    onMinutes: (Int) -> Unit,
    onVouch: () -> Unit,
    onDecline: () -> Unit,
) {
    Headline(stringResource(R.string.b_request_title, state.name, state.appLabel ?: stringResource(R.string.b_an_app)))
    Spacer(Modifier.height(8.dp))
    Body(stringResource(R.string.b_request_asked, clockTime(state.askedAt), countdownText(state.expiresAt - now)))
    Spacer(Modifier.height(16.dp))
    // What you are about to give, as a thing. The button says it in words.
    Numerals("${state.minutes}m", Modifier.clearAndSetSemantics { }, height = 88.dp, fill = false)
    Spacer(Modifier.height(16.dp))
    ChipRow {
        VOUCH_MINUTES.forEach { minutes ->
            Chip(stringResource(R.string.b_min, minutes), minutes == state.minutes, { onMinutes(minutes) })
        }
    }
    Spacer(Modifier.height(24.dp))
    if (state.unreachable) {
        Strip(
            StripKind.Problem,
            stringResource(R.string.b_request_unreachable, state.name),
            text = stringResource(R.string.b_request_unreachable_text),
        )
        Spacer(Modifier.height(12.dp))
    }
    PersonButton(
        stringResource(R.string.b_request_vouch, state.minutes), onVouch, Modifier.fillMaxWidth(),
        enabled = state.sending != Answer.DECLINE, loading = state.sending == Answer.VOUCH, filled = true,
    )
    Spacer(Modifier.height(8.dp))
    QuietButton(stringResource(R.string.b_not_now), onDecline, Modifier.fillMaxWidth(), enabled = state.sending == null)
    Small(stringResource(R.string.b_request_told, state.name), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
}
