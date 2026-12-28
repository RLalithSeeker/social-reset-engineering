package com.socialreset.app.notifications

import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.focus.FocusSession
import com.socialreset.app.focus.FocusTick
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassManager
import com.socialreset.app.testing.testDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionAlertsTest {
    private val time = FakeTimeSource()
    private val db = testDatabase()
    private val focus = FocusManager(db.focusDao(), time)
    private val passes = PassManager(db.passDao(), time)
    private val sent = mutableListOf<String>()
    private val sink = object : SessionAlerts.Sink {
        override fun focusPhaseChanged(session: FocusSession, tick: FocusTick) { sent += "${tick.phase} ${tick.round}" }
        override fun focusFinished(session: FocusSession) { sent += "finished" }
        override fun focusNow(session: FocusSession?, tick: FocusTick?) = Unit
        override fun passEnding(pass: Pass, secondsLeft: Long) { sent += "pass $secondsLeft" }
    }

    /** A new instance each time, as after a restart. */
    private fun alerts() = SessionAlerts(focus, passes, db.keeperDao(), time, sink) {}

    @Test
    fun `each phase change and the end are told once, also across a restart`() = runTest {
        focus.start("Study", FocusPlan.Pomodoro(25, 5, 2), emptyList())
        assertEquals(1500L, alerts().check())
        time.advance(1500)
        assertEquals(300L, alerts().check())
        assertEquals(300L, alerts().check())
        time.advance(300)
        alerts().check()
        time.advance(1500)
        assertNull(alerts().check())
        alerts().check()
        assertEquals(listOf("BREAK 1", "FOCUS 2", "finished"), sent)
    }

    @Test
    fun `a pass warns one minute before its end, a very short one never`() = runTest {
        passes.grantKeeper("a", 10)
        assertEquals(540L, alerts().check())
        time.advance(540)
        alerts().check()
        alerts().check()
        assertEquals(listOf("pass 60"), sent)
        time.advance(60)
        passes.grantKeeper("b", 2)
        time.advance(90)
        alerts().check()
        assertEquals(1, sent.size)
    }
}
