package com.socialreset.app.rules

import com.socialreset.app.focus.FocusClock
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.focus.FocusSession
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassSource
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.VIDEO
import com.socialreset.app.testing.epoch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class PolicyEngineTest {
    private val engine = PolicyEngine { UTC }
    private val noon = epoch("2026-09-07T12:00:00") // Monday
    private val limit = DailyLimit("Chat", listOf(CHAT), minutesPerDay = 30)
    private val work = Schedule("Work", listOf(CHAT), startMinuteOfDay = 9 * 60, endMinuteOfDay = 17 * 60)

    private fun decide(
        vararg rules: Rule,
        now: Long = noon,
        used: Map<String, Long> = emptyMap(),
        pass: Pass? = null,
        focus: FocusSession? = null,
        never: Set<String> = emptySet(),
        app: AppRef = CHAT,
    ) = engine.decide(
        app.packageName,
        PolicyEngine.Snapshot(now, rules.toList(), pass, focus, focus?.let { FocusClock.tick(it, now - it.startedAt, now) }, used, never),
    )

    private fun cause(decision: Decision) = (decision as Decision.Block).cause

    @Test
    fun `an app without rules is allowed for good`() =
        assertEquals(Decision.Allow(null), decide(limit, app = VIDEO))

    @Test
    fun `a pass beats focus, schedule and limit, and is rechecked when it ends`() {
        val pass = Pass("p", null, PassSource.EMERGENCY, noon, noon + 90)
        val focus = FocusSession("f", "Deep", FocusPlan.Regular(30), listOf(CHAT), noon - 60)
        assertEquals(Decision.Allow(90), decide(limit, work, used = mapOf(CHAT.packageName to 9999), pass = pass, focus = focus))
    }

    @Test
    fun `an expired pass does nothing`() {
        val pass = Pass("p", CHAT.packageName, PassSource.KEEPER, noon - 60, noon)
        assertTrue(cause(decide(work, pass = pass)) is BlockCause.ScheduleActive)
    }

    @Test
    fun `focus is reported before schedule, schedule before limit`() {
        val used = mapOf(CHAT.packageName to 1800L)
        val focus = FocusSession("f", "Deep", FocusPlan.Regular(30), listOf(CHAT), noon - 60)
        assertTrue(cause(decide(limit, work, used = used, focus = focus)) is BlockCause.InFocus)
        assertEquals(BlockCause.ScheduleActive(work, epoch("2026-09-07T17:00:00")), cause(decide(limit, work, used = used)))
        assertEquals(BlockCause.LimitReached(limit, 1800), cause(decide(limit, used = used)))
    }

    @Test
    fun `a break opens the app until the next focus round`() {
        val focus = FocusSession("f", "Pomo", FocusPlan.Pomodoro(25, 5, 2), listOf(CHAT), noon - 26 * 60)
        assertEquals(Decision.Allow(240), decide(focus = focus))
    }

    @Test
    fun `a paused session keeps blocking`() {
        val focus = FocusSession("f", "Deep", FocusPlan.Regular(30), listOf(CHAT), noon - 60, pausedAtOffset = 30)
        assertTrue(cause(decide(focus = focus)) is BlockCause.InFocus)
    }

    @Test
    fun `allows with the seconds left in the limit`() =
        assertEquals(Decision.Allow(100, LimitEnding(limit, CHAT, 100)), decide(limit, used = mapOf(CHAT.packageName to 1700)))

    @Test
    fun `the nearest boundary wins`() {
        val soon = work.copy(startMinuteOfDay = 12 * 60 + 1)
        assertEquals(Decision.Allow(60), decide(limit, soon))
        // 23:59 with a full budget: usage starts over at midnight.
        assertEquals(Decision.Allow(60), decide(limit, now = epoch("2026-09-07T23:59:00")))
    }

    @Test
    fun `a shared limit counts all its apps, a separate one only the app itself`() {
        val used = mapOf(CHAT.packageName to 600L, VIDEO.packageName to 1200L)
        val both = limit.copy(apps = listOf(CHAT, VIDEO))
        assertEquals(BlockCause.LimitReached(both.copy(shared = true), 1800), cause(decide(both.copy(shared = true), used = used)))
        // Looked at again when five minutes are left, to say so.
        assertEquals(Decision.Allow(900), decide(both, used = used))
    }

    @Test
    fun `a zero minute limit always blocks`() =
        assertTrue(cause(decide(limit.copy(minutesPerDay = 0))) is BlockCause.LimitReached)

    @Test
    fun `disabled rules and other weekdays are ignored`() {
        val used = mapOf(CHAT.packageName to 9999L)
        assertEquals(Decision.Allow(null), decide(limit.copy(enabled = false), work.copy(enabled = false), used = used))
        // Tuesday's limit does not block on Monday, but must be looked at again at midnight.
        assertEquals(Decision.Allow(12 * 3600), decide(limit.copy(days = setOf(2)), used = used))
    }

    @Test
    fun `packages the user must always reach are never blocked`() =
        assertEquals(Decision.Allow(null), decide(work, limit.copy(minutesPerDay = 0), never = setOf(CHAT.packageName)))

    @Test
    fun `a window over midnight belongs to its start day`() {
        val friday = Schedule("Night", listOf(CHAT), 22 * 60, 2 * 60, days = setOf(5))
        val end = epoch("2026-09-05T02:00:00")
        assertEquals(BlockCause.ScheduleActive(friday, end), cause(decide(friday, now = epoch("2026-09-04T23:30:00"))))
        assertEquals(BlockCause.ScheduleActive(friday, end), cause(decide(friday, now = end - 1)))
        assertTrue(decide(friday, now = end) is Decision.Allow)
        assertTrue(decide(friday, now = epoch("2026-09-04T01:00:00")) is Decision.Allow)
    }

    @Test
    fun `windows on DST days end at the local time on the clock`() {
        val berlin = ZoneId.of("Europe/Berlin")
        val matcher = ScheduleMatcher { berlin }
        val night = Schedule("Night", listOf(CHAT), 22 * 60, 6 * 60)
        val spring = epoch("2026-03-28T22:00:00", berlin)
        assertEquals(7 * 3600L, matcher.activeUntil(night, spring)!! - spring)
        val autumn = epoch("2026-10-24T22:00:00", berlin)
        assertEquals(9 * 3600L, matcher.activeUntil(night, autumn)!! - autumn)
    }

    @Test
    fun `midnight recheck follows a short day`() {
        val berlin = ZoneId.of("Europe/Berlin")
        val now = epoch("2026-03-29T00:00:00", berlin)
        val decision = PolicyEngine { berlin }.decide(CHAT.packageName, PolicyEngine.Snapshot(now, listOf(limit.copy(minutesPerDay = 1440))))
        assertEquals(Decision.Allow(23 * 3600), decision)
    }

    @Test
    fun `invalid rules cannot be built`() {
        assertThrows(IllegalArgumentException::class.java) { work.copy(endMinuteOfDay = work.startMinuteOfDay) }
        assertThrows(IllegalArgumentException::class.java) { limit.copy(minutesPerDay = 1441) }
        assertThrows(IllegalArgumentException::class.java) { limit.copy(days = setOf(0)) }
    }

    @Test
    fun `a limit says that it ends five minutes before, a short one a minute before`() {
        fun ending(rule: DailyLimit, used: Long, vararg more: Rule) =
            (decide(rule, *more, used = mapOf(CHAT.packageName to used)) as Decision.Allow).ending?.secondsLeft
        assertEquals(null, ending(limit, 1499))
        assertEquals(300L, ending(limit, 1500))
        val short = limit.copy(minutesPerDay = 10)
        assertEquals(null, ending(short, 539))
        assertEquals(60L, ending(short, 540))
        assertEquals(null, ending(limit.copy(minutesPerDay = 4), 239))
        // The schedule closes the app first, so the limit never gets to.
        assertEquals(null, ending(limit, 1600, work.copy(startMinuteOfDay = 12 * 60 + 1)))
        // Of two limits, the one that ends first.
        assertEquals(60L, ending(limit, 1500, limit.copy(id = "other", minutesPerDay = 26)))
    }

    @Test
    fun `no warning when midnight brings new minutes first`() {
        val late = epoch("2026-09-07T23:58:00")
        assertEquals(Decision.Allow(120), decide(limit, now = late, used = mapOf(CHAT.packageName to 1600)))
    }
}
