package com.socialreset.app.ui.block

import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.core.result.Outcome
import com.socialreset.app.core.result.RejectionReason
import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.data.repository.BehaviorRepositoryImpl
import com.socialreset.app.keeper.KeeperRepositoryImpl
import com.socialreset.app.data.repository.PeerRepository
import com.socialreset.app.data.repository.SessionRepository
import com.socialreset.app.enforcement.EnforcementController
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.keeper.CheckInController
import com.socialreset.app.network.KeeperApi
import com.socialreset.app.keeper.KeeperReply
import com.socialreset.app.keeper.LocalKeeper
import com.socialreset.app.keeper.RemoteKeeper
import com.socialreset.app.passes.PassManager
import com.socialreset.app.passes.PassSource
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.social.PeerStatus
import com.socialreset.app.social.ResetCoordinator
import com.socialreset.app.social.TrustedPeer
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.FakeRules
import com.socialreset.app.testing.FakeUsage
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.testAuth
import com.socialreset.app.testing.testDatabase
import com.socialreset.app.ui.shell.UiPrefs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException

/** The real engine behind the block screen: a used up limit, no network. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BlockViewModelTest {
    private val main = UnconfinedTestDispatcher()
    private val time = FakeTimeSource(wallSeconds = 1_788_789_600)
    private val db = testDatabase()
    private val passes = PassManager(db.passDao(), time)
    private val focus = FocusManager(db.focusDao(), time)
    private val rule = DailyLimit("Chat", listOf(CHAT), 30)
    private val behavior = BehaviorRepositoryImpl(db.behaviorEventDao())
    private val keeper = KeeperRepositoryImpl(db.keeperDao(), time)
    private val offline = object : KeeperApi {
        override suspend fun keeperReply(bearerToken: String, body: Map<String, Any?>): KeeperReply = throw IOException("offline")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val checkIn = CheckInController(
        keeper, LocalKeeper(), RemoteKeeper(offline, testAuth(time)), passes, db.journalDao(), db.keeperDao(), behavior, time, scope, { UTC },
    )
    private val resets = mockk<ResetCoordinator> {
        every { outgoing } returns flowOf(emptyList())
        coEvery { whyNotAsk(any()) } returns null
    }
    private val meera = Person("peer", "Meera")
    private val peers = mockk<PeerRepository> {
        every { observeAll() } returns flowOf(
            listOf(TrustedPeer("peer", "Meera", "key", "BLUE", 0, PeerStatus.ACTIVE, 1))
        )
    }
    private val model by lazy {
        BlockViewModel(
            EnforcementController(FakeRules(rule), passes, focus, FakeUsage(mapOf(CHAT.packageName to 1800)), behavior, time, { emptySet() }),
            passes, focus, checkIn, keeper, resets, mockk<SessionRepository>(), peers, time,
            UiPrefs.of(RuntimeEnvironment.getApplication()), scope, SavedStateHandle(),
        )
    }
    private val ui get() = model.state.value!!

    @Before fun setUp() = Dispatchers.setMain(main)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun check(body: suspend TestScope.() -> Unit) = runTest(main) {
        backgroundScope.launch { model.state.collect { } }
        model.show(CHAT)
        runCurrent()
        body()
    }

    @Test
    fun `an accepted offer opens the door with one pass, however often it is tapped`() = check {
        assertTrue((ui.door as Door.Closed).cause is BlockCause.LimitReached)
        model.openChat()
        model.send("I need to reply to my boss, 5 minutes")
        runCurrent()
        assertEquals(5, ui.chat?.offer)
        repeat(3) { model.takeOffer() }
        runCurrent()
        val door = ui.door as Door.Slipped
        assertEquals(300L, door.pass.expiresAt - door.pass.issuedAt)
        assertEquals(BlockPage.Door, ui.page)
        assertEquals(1, passes.issuedBetween(0, Long.MAX_VALUE).size)

        model.endPass(door.pass.id)
        runCurrent()
        assertTrue(ui.door is Door.Closed)
    }

    @Test
    fun `a hold is known in the chat and at the door`() = check {
        model.openChat()
        model.send("I'm bored")
        runCurrent()
        assertEquals(300L, ui.holdLeft)
        assertNull(ui.chat?.offer)
        model.leave()
        model.show(CHAT)
        runCurrent()
        assertEquals(BlockPage.Door, ui.page)
        assertEquals(300L, ui.holdLeft)
    }

    @Test
    fun `an emergency pass leaves nothing in the way`() = check {
        model.openEmergency()
        model.startEmergency(60)
        runCurrent()
        assertEquals(Door.Open, ui.door)
        assertEquals(PassSource.EMERGENCY, passes.activeFor(CHAT.packageName)?.source)
    }

    @Test
    fun `a request is sent once and a failure is shown`() = check {
        coEvery { resets.requestReset(any<String>(), any<AppRef>(), any<BlockCause>(), any<Int>()) } coAnswers {
            delay(100)
            Outcome.Rejected(RejectionReason.NETWORK)
        }
        repeat(3) { model.ask(meera) }
        runCurrent()
        assertEquals(Asking.Sending(meera), ui.asking)
        model.state.first { it?.asking is Asking.Failed }
        coVerify(exactly = 1) { resets.requestReset("peer", CHAT, any<BlockCause>(), 10) }
    }

    @Test
    fun `opening another blocked app starts at its door`() = check {
        model.openChat()
        runCurrent()
        assertEquals(BlockPage.Chat, ui.page)
        val other = AppRef("com.example.other", "Other")
        model.show(other)
        runCurrent()
        assertEquals(other, ui.app)
        assertEquals(BlockPage.Door, ui.page)
        assertNull(ui.chat)
    }
}
