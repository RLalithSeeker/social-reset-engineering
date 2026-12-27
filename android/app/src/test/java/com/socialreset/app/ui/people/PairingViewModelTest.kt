package com.socialreset.app.ui.people

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.network.ApiClient.ApiException
import com.socialreset.app.pairing.PairingCoordinator
import com.socialreset.app.pairing.PairingInvite
import com.socialreset.app.social.PeerStatus
import com.socialreset.app.social.TrustedPeer
import com.socialreset.app.testing.VirtualTimeSource
import com.socialreset.app.ui.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val peer = PairingCoordinator.PendingPeer("sid", "device", "Meera", "key", "BLUE-ORBIT-71-MAPLE")
    private val pairing = mockk<PairingCoordinator>(relaxed = true) {
        every { isRegistered } returns true
        every { displayName } returns "Asha"
        coEvery { createPairing() } returns PairingCoordinator.CreatedPairing("sid", "code", 1_600)
    }

    private fun TestScope.viewModel(mode: PairingMode = PairingMode.Show, invite: PairingInvite? = null, saved: SavedStateHandle = SavedStateHandle()) =
        PairingViewModel(mode, invite, pairing, VirtualTimeSource(this, 1_000), saved)

    @Test
    fun `every failure has its own sentence`() {
        fun api(status: Int, action: PairingAction, message: String = "") = pairingProblem(ApiException(status, message), action)
        assertEquals(PairingProblem.OFFLINE, pairingProblem(UnknownHostException(), PairingAction.CREATE))
        assertEquals(PairingProblem.UNKNOWN_CODE, api(403, PairingAction.JOIN))
        assertEquals(PairingProblem.UNKNOWN_CODE, api(404, PairingAction.JOIN))
        assertEquals(PairingProblem.USED, api(409, PairingAction.JOIN))
        assertEquals(PairingProblem.OWN_CODE, api(409, PairingAction.JOIN, "a device cannot pair with itself"))
        assertEquals(PairingProblem.NOT_JOINED, api(409, PairingAction.COMPLETE))
        assertEquals(PairingProblem.ENDED, api(410, PairingAction.JOIN))
        assertEquals(PairingProblem.TOO_MANY, api(429, PairingAction.JOIN))
        assertEquals(PairingProblem.SERVER, api(500, PairingAction.JOIN))
        assertEquals(PairingProblem.KEY_CHANGED, pairingProblem(IllegalStateException("x"), PairingAction.CONFIRM))
    }

    @Test
    fun `showing a code, comparing the words and pairing`() = runTest {
        coEvery { pairing.completeCreatedPairing("sid", "code") } throws ApiException(409, "") andThen peer
        coEvery { pairing.confirmPendingPeer() } returns TrustedPeer("device", "Meera", "key", "BLUE-ORBIT-71-MAPLE", 0, PeerStatus.ACTIVE, 1)
        val viewModel = viewModel()
        runCurrent()
        assertEquals("socialreset://pair?sid=sid&code=code", (viewModel.state.value.step as PairingStep.Show).invite)

        viewModel.theyJoined()
        runCurrent()
        assertEquals(PairingProblem.NOT_JOINED, viewModel.state.value.problem)
        assertTrue("the code must stay on the screen", viewModel.state.value.step is PairingStep.Show)

        viewModel.theyJoined()
        runCurrent()
        assertEquals(PairingStep.Check("Meera", listOf("BLUE", "ORBIT", "71", "MAPLE")), viewModel.state.value.step)
        advanceTimeBy(700_000)
        assertTrue("the end of the code must not close the comparison", viewModel.state.value.step is PairingStep.Check)

        viewModel.theyMatch()
        viewModel.theyMatch()
        runCurrent()
        assertEquals(PairingStep.Paired("Meera", "device"), viewModel.state.value.step)
        coVerify(exactly = 1) { pairing.confirmPendingPeer() }
    }

    @Test
    fun `a code ends after ten minutes and a new one can be made`() = runTest {
        val viewModel = viewModel()
        advanceTimeBy(601_000)
        assertEquals(PairingStep.NoCode, viewModel.state.value.step)
        assertEquals(PairingProblem.ENDED, viewModel.state.value.problem)
        coEvery { pairing.createPairing() } returns PairingCoordinator.CreatedPairing("sid2", "code2", 2_300)
        viewModel.showCode()
        runCurrent()
        assertNull(viewModel.state.value.problem)
        assertTrue(viewModel.state.value.step is PairingStep.Show)
        coVerify(exactly = 2) { pairing.createPairing() }
    }

    @Test
    fun `a damaged link says so and takes the whole one`() = runTest {
        val viewModel = viewModel(PairingMode.BadLink)
        assertEquals(PairingStep.Enter, viewModel.state.value.step)
        assertEquals(PairingProblem.NOT_A_CODE, viewModel.state.value.problem)
        viewModel.setTyped("socialreset://pair?sid=other")
        assertNull(viewModel.state.value.problem)
    }

    @Test
    fun `an opened link asks before it joins`() = runTest {
        val invite = PairingInvite("other", "secret")
        coEvery { pairing.joinPairing(invite) } returns peer
        val viewModel = viewModel(PairingMode.Enter, invite)
        runCurrent()
        assertEquals(PairingStep.AskFirst, viewModel.state.value.step)
        coVerify(exactly = 0) { pairing.joinPairing(any<PairingInvite>()) }
        viewModel.acceptInvite()
        runCurrent()
        assertTrue(viewModel.state.value.step is PairingStep.Check)
        viewModel.theyDiffer()
        assertEquals(PairingStep.Different, viewModel.state.value.step)
        verify { pairing.rejectPendingPeer() }
    }

    @Test
    fun `a finished pairing stays finished when Android restarts the screen`() = runTest {
        val invite = PairingInvite("other", "secret")
        coEvery { pairing.joinPairing(invite) } returns peer
        coEvery { pairing.confirmPendingPeer() } returns TrustedPeer("device", "Meera", "key", "BLUE-ORBIT-71-MAPLE", 0, PeerStatus.ACTIVE, 1)
        val saved = SavedStateHandle()
        val before = viewModel(PairingMode.Enter, invite, saved)
        before.acceptInvite()
        runCurrent()
        before.theyMatch()
        runCurrent()
        assertEquals(PairingStep.Paired("Meera", "device"), viewModel(PairingMode.Enter, invite, saved).state.value.step)
    }

    @Test
    fun `a code in front of the camera joins once`() = runTest {
        coEvery { pairing.joinPairing(any<PairingInvite>()) } throws UnknownHostException() andThen peer
        val viewModel = viewModel(PairingMode.Enter)
        viewModel.scanned("https://example.com")
        assertEquals(PairingProblem.NOT_A_CODE, viewModel.state.value.problem)

        val code = "socialreset://pair?sid=a&code=b.AAAAAAAAAAAAAAAAAAAAAA"
        repeat(5) {
            viewModel.scanned(code)
            runCurrent()
        }
        assertEquals(PairingProblem.OFFLINE, viewModel.state.value.problem)
        coVerify(exactly = 1) { pairing.joinPairing(any<PairingInvite>()) }

        viewModel.useTyped()
        runCurrent()
        assertTrue(viewModel.state.value.step is PairingStep.Check)
        viewModel.scanned("$code-late")
        assertTrue("a late picture must not leave the comparison", viewModel.state.value.step is PairingStep.Check)
    }

    @Test
    fun `typed text is checked on the phone first`() = runTest {
        val viewModel = viewModel(PairingMode.Enter)
        viewModel.setTyped("hello")
        viewModel.useTyped()
        runCurrent()
        assertEquals(PairingProblem.NOT_A_CODE, viewModel.state.value.problem)
        coVerify(exactly = 0) { pairing.joinPairing(any<PairingInvite>()) }

        val answer = CompletableDeferred<PairingCoordinator.PendingPeer>()
        coEvery { pairing.joinPairing(any<PairingInvite>()) } coAnswers { answer.await() }
        viewModel.setTyped(" socialreset://pair?sid=a&code=b.AAAAAAAAAAAAAAAAAAAAAA ")
        viewModel.useTyped()
        viewModel.useTyped()
        runCurrent()
        assertTrue(viewModel.state.value.busy)
        answer.completeExceptionally(IOException())
        runCurrent()
        assertFalse(viewModel.state.value.busy)
        assertEquals(PairingProblem.OFFLINE, viewModel.state.value.problem)
        coVerify(exactly = 1) { pairing.joinPairing(any<PairingInvite>()) }
    }

    @Test
    fun `the first pairing asks for a name`() = runTest {
        every { pairing.isRegistered } returns false
        every { pairing.displayName } returns ""
        val viewModel = viewModel()
        assertEquals(PairingStep.Name, viewModel.state.value.step)
        viewModel.saveName()
        coVerify(exactly = 0) { pairing.register(any()) }
        viewModel.setName(" Asha ")
        viewModel.saveName()
        runCurrent()
        coVerify(exactly = 1) { pairing.register("Asha") }
        assertTrue(viewModel.state.value.step is PairingStep.Show)
    }
}
