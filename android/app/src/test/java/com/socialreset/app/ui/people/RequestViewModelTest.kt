package com.socialreset.app.ui.people

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.social.PeerStatus
import com.socialreset.app.social.ResetSession
import com.socialreset.app.social.ResetState
import com.socialreset.app.core.model.ResetType
import com.socialreset.app.social.TrustedPeer
import com.socialreset.app.ui.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RequestViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val time = FakeTimeSource(wallSeconds = 1_000)
    private val session = ResetSession(
        sessionId = "s", requesterDeviceId = "meera", peerDeviceId = "me", blockedPackage = "pkg", policyId = "p",
        resetType = ResetType.entries.first(), state = ResetState.WAITING_FOR_PEER, createdAt = 900, expiresAt = 1_800,
        appLabel = "Chat", requestedSeconds = 600,
    )
    private val meera = TrustedPeer("meera", "Meera", "key", "A-B-1-C", 0, PeerStatus.ACTIVE, 1)
    private val incoming = MutableStateFlow(listOf(session))
    private val answers = ArrayDeque<Outcome<ResetSession>>()
    private val vouched = mutableListOf<Long>()

    private fun viewModel(peers: List<TrustedPeer> = listOf(meera)) = RequestViewModel(
        sessionId = "s",
        incoming = incoming,
        peers = flowOf(peers),
        lookUp = { session },
        acceptRequest = { _, seconds ->
            vouched += seconds
            answers.removeAt(0)
        },
        declineRequest = { Outcome.Ok(session) },
        timeSource = time,
        saved = SavedStateHandle(),
    )

    @Test
    fun `the asked time picks the nearest choice`() {
        assertEquals(listOf(5, 5, 10, 15, 30, 30), listOf(60L, 300L, 600L, 1_000L, 1_500L, 90_000L).map(::nearestVouchMinutes))
    }

    @Test
    fun `without a connection the request stays, a second try goes through`() = runTest {
        answers += Outcome.Rejected(RejectionReason.NETWORK)
        answers += Outcome.Ok(session)
        val viewModel = viewModel()
        runCurrent()
        assertEquals(10, (viewModel.state.value as RequestUiState.Open).minutes)
        viewModel.setMinutes(15)
        viewModel.vouch()
        viewModel.vouch()
        runCurrent()
        assertTrue((viewModel.state.value as RequestUiState.Open).unreachable)
        assertEquals(listOf(900L), vouched)
        viewModel.vouch()
        runCurrent()
        assertEquals(RequestUiState.Vouched("Meera", "Chat", 15), viewModel.state.value)
        incoming.value = emptyList()
        runCurrent()
        assertTrue("the thank-you must stay", viewModel.state.value is RequestUiState.Vouched)
    }

    @Test
    fun `an ended request says when`() = runTest {
        val viewModel = viewModel()
        runCurrent()
        time.advance(900)
        incoming.value = emptyList()
        runCurrent()
        assertEquals(RequestUiState.Ended(1_800), viewModel.state.value)
    }

    @Test
    fun `nobody but a paired person can ask`() = runTest {
        val viewModel = viewModel(peers = emptyList())
        runCurrent()
        assertEquals(RequestUiState.Ended(null), viewModel.state.value)
    }

    @Test
    fun `declining sends nothing else`() = runTest {
        val viewModel = viewModel()
        runCurrent()
        viewModel.decline()
        runCurrent()
        assertEquals(RequestUiState.Declined, viewModel.state.value)
        assertEquals(emptyList<Long>(), vouched)
    }
}
