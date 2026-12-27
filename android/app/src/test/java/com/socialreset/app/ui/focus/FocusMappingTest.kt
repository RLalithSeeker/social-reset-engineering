package com.socialreset.app.ui.focus

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.SavedStateHandle
import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.focus.FocusPhase
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.focus.FocusSession
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.FakeRules
import com.socialreset.app.testing.testDatabase
import com.socialreset.app.ui.crew.Plush
import com.socialreset.app.ui.theme.SocialResetTheme
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class FocusMappingTest {
    private val pomodoro = FocusPlan.Pomodoro(25, 5, 4)

    private fun tick(phase: FocusPhase, round: Int, left: Long, fraction: Float, rounds: Int = 4, pause: Long = 600) =
        FocusTick(phase, round, rounds, left, 1_770_000_000 + left, fraction, pause, 0)

    @Test
    fun `one turn is a quarter of an hour, or a round`() {
        assertEquals(1f, coilTurns(FocusPlan.Regular(5)))
        assertEquals(3f, coilTurns(FocusPlan.Regular(45)))
        assertEquals(6f, coilTurns(FocusPlan.Regular(720)))
        assertEquals(4f, coilTurns(pomodoro))
        assertEquals(8f, coilTurns(FocusPlan.Pomodoro(25, 5, 12)))
    }

    @Test
    fun `the coil winds over all rounds and stands still in a break`() {
        assertEquals(.25f, coilFraction(FocusPlan.Regular(60), tick(FocusPhase.FOCUS, 1, 2700, .25f, rounds = 1)))
        assertEquals(.375f, coilFraction(pomodoro, tick(FocusPhase.FOCUS, 2, 750, .5f)))
        assertEquals(.5f, coilFraction(pomodoro, tick(FocusPhase.BREAK, 2, 200, .3f)))
        assertEquals(1f, coilFraction(pomodoro, tick(FocusPhase.DONE, 4, 0, 1f)))
    }

    @Test
    fun `what is left includes later rounds and breaks`() {
        assertEquals(130 * 60L - 15 * 60, pomodoro.totalSeconds())
        assertEquals(pomodoro.totalSeconds(), secondsLeft(pomodoro, tick(FocusPhase.FOCUS, 1, 1500, 0f)))
        assertEquals(300L + 1500 * 2 + 300, secondsLeft(pomodoro, tick(FocusPhase.BREAK, 2, 300, 0f)))
        assertEquals(60L, secondsLeft(pomodoro, tick(FocusPhase.FOCUS, 4, 60, .9f)))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FocusViewModelTest {
    @Test
    fun `from setup to done, and ending early skips the celebration`() {
        val main = UnconfinedTestDispatcher()
        Dispatchers.setMain(main)
        try {
            runTest(main) {
                val time = FakeTimeSource()
                val focus = FocusManager(testDatabase().focusDao(), time)
                val insights = mockk<InsightsRepository> { coEvery { days(any(), any()) } returns emptyList() }
                val model = FocusViewModel(focus, FakeRules(DailyLimit("Chat", listOf(CHAT), 30)), insights, time, SavedStateHandle())
                backgroundScope.launch { model.state.collect { } }
                runCurrent()
                assertEquals(listOf(CHAT), (model.state.value as FocusUi.Setup).draft.apps)

                model.edit { it.copy(apps = emptyList()) }
                model.start()
                runCurrent()
                assertTrue((model.state.value as FocusUi.Setup).noApps)
                assertNull(focus.current.value)

                model.edit { it.copy(apps = listOf(CHAT), minutes = 30, name = "Thesis") }
                repeat(2) { model.start() }
                runCurrent()
                assertEquals("Thesis", (model.state.value as FocusUi.Running).session.name)

                model.endEarly()
                runCurrent()
                assertTrue(model.state.value is FocusUi.Setup)

                model.start()
                runCurrent()
                time.advance(1800)
                focus.settle()
                runCurrent()
                val done = model.state.value as FocusUi.Done
                assertEquals(1800L, done.focusedSeconds)
                model.closeDone(done.session)
                runCurrent()
                assertTrue(model.state.value is FocusUi.Setup)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h740dp")
class FocusScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Their file opens in the background, and only on a phone does that end on the main thread. */
    @Before
    fun pictures() = Plush.loadStill(RuntimeEnvironment.getApplication())

    private val calls = mutableListOf<String>()

    private fun show(phase: FocusPhase, pause: Long = 600) {
        val session = FocusSession("1", "Thesis", FocusPlan.Regular(45), listOf(CHAT), 0)
        val tick = FocusTick(phase, 1, 1, 1200, 1_770_001_200, .5f, pause, 1500)
        compose.setContent {
            SocialResetTheme {
                FocusScreen(
                    FocusUi.Running(session, tick, 1_770_000_000), true,
                    FocusActions(onPause = { calls += "pause" }, onResume = { calls += "resume" }, onEndEarly = { calls += "end" }),
                )
            }
        }
    }

    @Test
    fun `ending early asks first`() {
        show(FocusPhase.FOCUS)
        compose.onNodeWithText("Thesis").assertExists()
        compose.onNodeWithText("End early").performScrollTo().performClick()
        compose.onNodeWithText("20 min are left. The 25 you did still count.").assertExists()
        compose.runOnIdle { assertEquals(emptyList<String>(), calls) }
        // Two "End early" now: the one in the sheet comes last.
        compose.onAllNodesWithText("End early").onLast().performSemanticsAction(SemanticsActions.OnClick)
        compose.runOnIdle { assertEquals(listOf("end"), calls) }
    }

    @Test
    fun `paused offers resume`() {
        show(FocusPhase.PAUSED, pause = 372)
        compose.onNodeWithText("Starts again by itself in 6:12").assertExists()
        compose.onNodeWithText("Resume").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("resume"), calls) }
    }
}
