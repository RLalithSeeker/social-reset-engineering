package com.socialreset.app.focus

import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.testDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FocusManagerTest {
    private val time = FakeTimeSource()
    private val dao = testDatabase().focusDao()
    private val focus = FocusManager(dao, time)
    private val pomodoro = FocusPlan.Pomodoro(focusMinutes = 25, breakMinutes = 5, rounds = 2)

    private fun tick() = focus.tick(focus.current.value!!)

    @Test
    fun `a pomodoro goes focus, break, focus, done`() = runTest {
        focus.start("Study", pomodoro, listOf(CHAT))
        assertEquals(FocusTick(FocusPhase.FOCUS, 1, 2, 1500, time.wallSeconds + 1500, 0f, 600, 0), tick())
        time.advance(1500)
        assertEquals(FocusPhase.BREAK to 1, tick().run { phase to round })
        time.advance(150)
        assertEquals(0.5f, tick().fraction)
        time.advance(150)
        assertEquals(FocusPhase.FOCUS to 2, tick().run { phase to round })
        time.advance(1499)
        assertEquals(1L, tick().secondsLeftInPhase)
        time.advance(1)
        assertEquals(FocusPhase.DONE, tick().phase)
        assertEquals(3000L, tick().focusedSeconds)
    }

    @Test
    fun `pauses stop the clock for at most ten minutes in total`() = runTest {
        focus.start("Deep", FocusPlan.Regular(30), listOf(CHAT))
        time.advance(60)
        focus.pause()
        time.advance(240)
        assertEquals(FocusPhase.PAUSED, tick().phase)
        assertEquals(1740L, tick().secondsLeftInPhase)
        focus.resume()
        time.advance(60)
        assertEquals(1680L, tick().secondsLeftInPhase)
        focus.pause()
        time.advance(400) // 360 left of the allowance, then it resumes by itself
        assertEquals(FocusPhase.FOCUS, tick().phase)
        assertEquals(1640L, tick().secondsLeftInPhase)
        focus.pause()
        assertEquals(FocusPhase.FOCUS, tick().phase)
        time.advance(100)
        assertEquals(1540L, tick().secondsLeftInPhase)
    }

    @Test
    fun `a session survives process death, a clock edit and a reboot`() = runTest {
        val session = focus.start("Deep", FocusPlan.Regular(30), listOf(CHAT))
        time.advance(300)
        time.wallSeconds += 86_400
        val restored = FocusManager(dao, time).apply { load() }
        assertEquals(session, restored.current.value)
        assertEquals(1500L, restored.tick(session).secondsLeftInPhase)

        time.wallSeconds -= 86_400
        time.reboot(downtimeSeconds = 100)
        assertEquals(1400L, restored.tick(session).secondsLeftInPhase)
    }

    @Test
    fun `a session that ended while the app was dead is closed at its real end`() = runTest {
        val start = time.wallSeconds
        focus.start("Deep", FocusPlan.Regular(30), listOf(CHAT))
        time.advance(7200)
        val restored = FocusManager(dao, time).apply { load() }
        assertEquals("Deep", restored.settle()?.name)
        assertNull(restored.current.value)
        val row = dao.startedBetween(start, start + 1).single()
        assertEquals(Triple(true, start + 1800, 1800L), Triple(row.completed, row.endedAt, row.focusedSeconds))
    }

    @Test
    fun `ending early keeps the focused time but not the session`() = runTest {
        val start = time.wallSeconds
        focus.start("Deep", FocusPlan.Regular(30), listOf(CHAT))
        time.advance(120)
        focus.endEarly()
        assertNull(focus.current.value)
        val row = dao.startedBetween(start, start + 1).single()
        assertEquals(false to 120L, row.completed to row.focusedSeconds)
    }

    @Test
    fun `starting twice keeps the first session`() = runTest {
        val first = focus.start("One", pomodoro, listOf(CHAT))
        assertEquals(first, focus.start("Two", pomodoro, listOf(CHAT)))
    }

    @Test
    fun `presets are kept`() = runTest {
        val preset = FocusPreset("p", "Study", pomodoro, listOf(CHAT))
        focus.savePreset(preset)
        assertEquals(listOf(preset), focus.presets.first())
        focus.deletePreset("p")
        assertEquals(emptyList<FocusPreset>(), focus.presets.first())
    }
}
