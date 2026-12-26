package com.socialreset.app.ui.people

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socialreset.app.R
import com.socialreset.app.SocialResetApp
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
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.thread.ReefKnot
import com.socialreset.app.ui.thread.bleed

@Composable
fun RequestRoute(sessionId: String, onClose: () -> Unit) {
    val timeSource = (LocalContext.current.applicationContext as SocialResetApp).container.timeSource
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
    val now by rememberNow(timeSource)
    val haptics = rememberHaptics()
    LaunchedEffect(state) {
        if (state is RequestUiState.Vouched) haptics.confirm()
        if (state is RequestUiState.Declined) onClose()
    }
    RequestScreen(state, now, viewModel::setMinutes, viewModel::vouch, viewModel::decline, onClose)
}

@Composable
fun RequestScreen(
    state: RequestUiState,
    now: Long,
    onMinutes: (Int) -> Unit,
    onVouch: () -> Unit,
    onDecline: () -> Unit,
    onClose: () -> Unit,
) {
    PageScreen(title = null, onBack = onClose, field = Field.Indigo) {
        when (state) {
            RequestUiState.Loading, RequestUiState.Declined -> Unit
            is RequestUiState.Open -> OpenRequest(state, now, onMinutes, onVouch, onDecline)
            is RequestUiState.Vouched -> {
                Knot(slack = 0f, description = stringResource(R.string.b_request_knot_tied), arrive = true)
                Headline(stringResource(R.string.b_request_vouched, state.name))
                Spacer(Modifier.height(8.dp))
                Body(stringResource(R.string.b_request_vouched_text, state.appLabel ?: stringResource(R.string.b_the_app), state.minutes))
                Spacer(Modifier.height(24.dp))
                Done(onClose)
            }
            is RequestUiState.Ended -> {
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
private fun ColumnScope.Knot(slack: Float, description: String, arrive: Boolean = false) {
    Spacer(Modifier.weight(1f))
    ReefKnot(slack, Modifier.bleed(), left = Dye.madder, right = Dye.indigo, arrive = arrive, stroke = 31.dp, description = description)
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.OpenRequest(
    state: RequestUiState.Open,
    now: Long,
    onMinutes: (Int) -> Unit,
    onVouch: () -> Unit,
    onDecline: () -> Unit,
) {
    Knot(slack = .6f, description = stringResource(R.string.b_request_knot))
    Headline(stringResource(R.string.b_request_title, state.name, state.appLabel ?: stringResource(R.string.b_an_app)))
    Spacer(Modifier.height(8.dp))
    Body(stringResource(R.string.b_request_asked, clockTime(state.askedAt), countdownText(state.expiresAt - now)))
    Spacer(Modifier.height(24.dp))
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
