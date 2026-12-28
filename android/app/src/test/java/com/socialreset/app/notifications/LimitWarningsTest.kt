package com.socialreset.app.notifications

import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Decision
import com.socialreset.app.rules.LimitEnding
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.VIDEO
import com.socialreset.app.testing.testDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LimitWarningsTest {
    private val time = FakeTimeSource()
    private val db = testDatabase()
    private val said = mutableListOf<String>()
    private val limit = DailyLimit("Both", listOf(CHAT, VIDEO), minutesPerDay = 30)

    /** A new instance each time, as after a restart. */
    private suspend fun check(rule: DailyLimit, app: com.socialreset.app.rules.AppRef = CHAT) =
        LimitWarnings(db.keeperDao(), time, { UTC }) { said += "${it.app.label} ${it.rule.minutesPerDay}" }
            .check(Decision.Allow(300, LimitEnding(rule, app, 300)))

    @Test
    fun `said once a day for each app, also across a restart`() = runTest {
        check(limit)
        check(limit)
        check(limit, VIDEO)
        assertEquals(listOf("Chat 30", "Video 30"), said)
        time.advance(24 * 3600)
        check(limit)
        assertEquals(3, said.size)
    }

    @Test
    fun `a shared limit has one end, a longer limit a new one`() = runTest {
        check(limit.copy(shared = true))
        check(limit.copy(shared = true), VIDEO)
        assertEquals(1, said.size)
        check(limit.copy(shared = true, minutesPerDay = 45))
        assertEquals(listOf("Chat 30", "Chat 45"), said)
    }

    @Test
    fun `nothing to say without an end in sight`() = runTest {
        LimitWarnings(db.keeperDao(), time, { UTC }) { said += "?" }.check(Decision.Allow(300))
        assertEquals(emptyList<String>(), said)
    }
}
