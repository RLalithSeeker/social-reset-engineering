package com.socialreset.app.enforcement

import com.socialreset.app.rules.BlockCause
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Decision
import com.socialreset.app.testing.CHAT
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundMonitorTest {
    private val own = "com.socialreset.app"
    private val blocked = Decision.Block(CHAT, BlockCause.LimitReached(DailyLimit("Chat", listOf(CHAT), 0), 0))
    private val shownAt = mutableListOf<Long>()
    private val asked = mutableListOf<String>()
    private var left = 0
    private var blockUp = false
    private var visible = emptyList<String>()
    private var decide: () -> Decision = { Decision.Allow(null) }
    private val changes = MutableSharedFlow<Unit>()

    /** Like Android: a shown block screen reports itself as the new foreground window. */
    private fun TestScope.monitor(screenAppears: Boolean = true): ForegroundMonitor {
        lateinit var monitor: ForegroundMonitor
        monitor = ForegroundMonitor(
            scope = backgroundScope,
            ownPackage = own,
            ignored = { it == "keyboard" || it == "com.android.systemui" },
            evaluate = { asked += it; decide() },
            onScreen = { visible },
            block = { shownAt += currentTime; if (screenAppears) monitor.onForeground(own) },
            blockIsUp = { blockUp },
            leave = { left++ },
        )
        monitor.follow(changes)
        runCurrent()
        return monitor
    }

    @Test
    fun `an app that stays open is blocked when its time runs out`() = runTest {
        val monitor = monitor()
        decide = { if (currentTime < 90_000) Decision.Allow(90 - currentTime / 1000) else blocked }
        monitor.onForeground(CHAT.packageName)
        advanceTimeBy(89_999)
        assertEquals(emptyList<Long>(), shownAt)
        advanceTimeBy(10_000)
        assertEquals(listOf(90_000L), shownAt)
    }

    @Test
    fun `a change of rules blocks at once`() = runTest {
        val monitor = monitor()
        monitor.onForeground(CHAT.packageName)
        runCurrent()
        decide = { blocked }
        changes.emit(Unit)
        runCurrent()
        assertEquals(1, shownAt.size)
    }

    @Test
    fun `our own screen is never judged and nothing loops on it`() = runTest {
        val monitor = monitor()
        decide = { blocked }
        monitor.onForeground(CHAT.packageName)
        advanceTimeBy(60_000)
        changes.emit(Unit)
        monitor.onScreen(true)
        advanceTimeBy(60_000)
        assertEquals(1, shownAt.size)
        assertEquals(listOf(CHAT.packageName), asked)
    }

    @Test
    fun `keyboard and system UI do not replace the app`() = runTest {
        val monitor = monitor()
        decide = { if (currentTime < 10_000) Decision.Allow(10) else blocked }
        monitor.onForeground(CHAT.packageName)
        runCurrent()
        monitor.onForeground("keyboard")
        monitor.onForeground("com.android.systemui")
        assertEquals(CHAT.packageName, monitor.current)
        advanceTimeBy(10_001)
        assertEquals(1, shownAt.size)
    }

    @Test
    fun `the other half of a split screen is judged too`() = runTest {
        val monitor = monitor()
        visible = listOf("maps", CHAT.packageName, "keyboard", own)
        decide = { if (asked.last() != CHAT.packageName) Decision.Allow(null) else if (currentTime < 30_000) Decision.Allow(30) else blocked }
        monitor.onForeground("maps")
        advanceTimeBy(30_001)
        assertEquals(listOf(30_000L), shownAt)
        assertEquals(setOf("maps", CHAT.packageName), asked.toSet())
    }

    @Test
    fun `leaving the app stops the countdown`() = runTest {
        val monitor = monitor()
        decide = { Decision.Allow(10) }
        monitor.onForeground(CHAT.packageName)
        runCurrent()
        decide = { if (asked.last() == CHAT.packageName) blocked else Decision.Allow(null) }
        monitor.onForeground("launcher")
        advanceTimeBy(60_000)
        assertEquals(emptyList<Long>(), shownAt)
    }

    @Test
    fun `nothing is checked while the screen is off, everything when it comes on`() = runTest {
        val monitor = monitor()
        decide = { Decision.Allow(10) }
        monitor.onForeground(CHAT.packageName)
        runCurrent()
        monitor.onScreen(false)
        decide = { blocked }
        advanceTimeBy(60_000)
        changes.emit(Unit)
        runCurrent()
        assertEquals(1, asked.size)
        monitor.onScreen(true)
        runCurrent()
        assertEquals(1, shownAt.size)
    }

    @Test
    fun `a slow app that reports itself after the block screen does not close it`() = runTest {
        val monitor = monitor()
        decide = { blocked }
        monitor.onForeground(CHAT.packageName)
        runCurrent()
        blockUp = true
        monitor.onForeground(CHAT.packageName)
        advanceTimeBy(60_000)
        assertEquals(0, left)
        assertEquals(own, monitor.current)

        // Somebody finds a way back to the app: it is judged like any other time.
        blockUp = false
        val before = shownAt.size
        monitor.onForeground(CHAT.packageName)
        runCurrent()
        assertEquals(before + 1, shownAt.size)
    }

    @Test
    fun `if the block screen does not appear it is tried again and then the app is left`() = runTest {
        val monitor = monitor(screenAppears = false)
        decide = { blocked }
        monitor.onForeground(CHAT.packageName)
        advanceTimeBy(60_000)
        assertEquals(listOf(0L, 2_000L), shownAt)
        assertEquals(1, left)
    }

    @Test
    fun `a late report about our own screen does not hide the app in front`() = runTest {
        val monitor = monitor()
        decide = { blocked }
        visible = listOf(CHAT.packageName)
        monitor.onForeground(own)
        advanceTimeBy(1_501)
        assertEquals(listOf(1_500L), shownAt)
    }

    @Test
    fun `a report that never came is noticed behind the home screen and behind a running limit`() = runTest {
        for (seen in listOf(Decision.Allow(null), Decision.Allow(600))) {
            val monitor = monitor()
            val before = shownAt.size
            decide = { if (asked.last() == CHAT.packageName) blocked else seen }
            visible = listOf("home")
            monitor.onForeground("home")
            advanceTimeBy(1_100)
            visible = listOf(CHAT.packageName)
            advanceTimeBy(2_500)
            assertEquals(before + 1, shownAt.size)
        }
    }

    @Test
    fun `an old note about usage does not close anything`() = runTest {
        val monitor = monitor()
        decide = { if (asked.last() == CHAT.packageName) blocked else Decision.Allow(null) }
        monitor.onForeground("maps")
        advanceTimeBy(900)
        visible = listOf(CHAT.packageName)
        advanceTimeBy(300)
        visible = listOf("maps")
        advanceTimeBy(10_000)
        assertEquals(emptyList<Long>(), shownAt)
        // The keyboard and our own block screen over the app are fine as they are.
        visible = listOf("keyboard")
        advanceTimeBy(10_000)
        assertEquals("maps", monitor.current)
    }
}
