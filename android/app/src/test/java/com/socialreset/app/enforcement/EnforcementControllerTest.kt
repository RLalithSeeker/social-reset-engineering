package com.socialreset.app.enforcement

import app.cash.turbine.test
import com.socialreset.app.behavior.habitScore
import com.socialreset.app.data.repository.BehaviorRepositoryImpl
import com.socialreset.app.data.repository.RuleRepositoryImpl
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.passes.PassManager
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Decision
import com.socialreset.app.rules.PolicyEngine
import com.socialreset.app.rules.Schedule
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.FakeRules
import com.socialreset.app.testing.FakeUsage
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.VirtualTimeSource
import com.socialreset.app.testing.epoch
import com.socialreset.app.testing.testDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EnforcementControllerTest {
    private val db = testDatabase()
    private val usage = FakeUsage()
    private val rules = FakeRules(DailyLimit("Chat", listOf(CHAT), 30))
    private val behavior = BehaviorRepositoryImpl(db.behaviorEventDao())
    private val start = epoch("2026-09-07T12:00:00")

    private inner class Fixture(scope: TestScope) {
        val time = VirtualTimeSource(scope, start)
        val passes = PassManager(db.passDao(), time)
        val focus = FocusManager(db.focusDao(), time)
        val controller = EnforcementController(rules, passes, focus, usage, behavior, time, { emptySet() }, PolicyEngine { UTC })
    }

    @Test
    fun `the block screen sees a pass start, end and block again`() = runTest {
        usage.today = mapOf(CHAT.packageName to 1800)
        with(Fixture(this)) {
            controller.observe(CHAT.packageName).test {
                assertTrue(awaitItem() is Decision.Block)
                passes.grantKeeper(CHAT.packageName, 1)
                assertTrue(awaitItem() is Decision.Allow)
                var next = awaitItem()
                while (next is Decision.Allow) next = awaitItem()
                assertEquals(60_000L, testScheduler.currentTime)
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `focus blocks an app without rules`() = runTest {
        with(Fixture(this)) {
            rules.remove(rules.snapshot().single().id)
            assertEquals(Decision.Allow(null), controller.evaluate(CHAT.packageName))
            focus.start("Deep", FocusPlan.Regular(25), listOf(CHAT))
            assertTrue((controller.evaluate(CHAT.packageName) as Decision.Block).cause is BlockCause.InFocus)
            advanceTimeBy(25 * 60_000L + 1)
            assertEquals(Decision.Allow(null), controller.evaluate(CHAT.packageName))
        }
    }

    @Test
    fun `repeated visits raise the habit score, window noise does not`() = runTest {
        with(Fixture(this)) {
            repeat(5) { controller.recordBlocked(CHAT.packageName) }
            val quiet = behavior.habitScore(CHAT.packageName, time.wallClockSeconds())
            repeat(5) {
                advanceTimeBy(20_000)
                controller.recordBlocked(CHAT.packageName)
            }
            val busy = behavior.habitScore(CHAT.packageName, time.wallClockSeconds())
            assertTrue("quiet $quiet, busy $busy", quiet < 6 && busy >= 6)
        }
    }

    @Test
    fun `rules come back from the database as they were saved`() = runTest {
        val limit = DailyLimit("Chat", listOf(CHAT), 45, shared = true, days = setOf(1, 7), enabled = false)
        val night = Schedule("Night", listOf(CHAT), 1380, 420)
        val repository = RuleRepositoryImpl(db.ruleDao(), backgroundScope)
        repository.upsert(night)
        repository.upsert(limit)
        assertEquals(setOf(limit, night), repository.observe().first { it.size == 2 }.toSet())
        repository.remove(limit.id)
        assertEquals(listOf(night), repository.observe().first { it.size == 1 })
    }
}
