package com.socialreset.app.ui.limits

import android.content.res.Resources
import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassSource
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Schedule
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.VIDEO
import com.socialreset.app.testing.epoch
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class RuleStatusTest {
    private val resources: Resources = RuntimeEnvironment.getApplication().resources
    private val limit = DailyLimit("Both", listOf(CHAT, VIDEO), 60, shared = true)

    private fun used(chat: Long, video: Long) = mapOf(CHAT.packageName to chat * 60, VIDEO.packageName to video * 60)
    private fun text(rule: DailyLimit, used: Map<String, Long>?, enforced: Boolean = true) =
        resources.limitStatusText(limitStatus(rule, used, emptyList(), weekday = 1, enforced = enforced))

    @Test
    fun `a shared limit adds its apps up, a separate one follows the most used app`() {
        assertEquals("48 of 60 min, shared", text(limit, used(20, 28)))
        assertEquals("Used up. Opens at midnight", text(limit, used(30, 30)))
        val each = limit.copy(shared = false)
        assertEquals("28 of 60 min, most used app", text(each, used(20, 28)))
        assertEquals("1 of 2 apps used up", text(each, used(60, 28)))
        assertEquals("Used up. Opens at midnight", text(each, used(60, 61)))
        assertEquals("20 of 60 min", text(limit.copy(apps = listOf(CHAT)), used(20, 28)))
    }

    @Test
    fun `it never claims what is not known or not true`() {
        assertEquals("No reading", text(limit, null))
        assertEquals("Not closed, protection is off", text(limit, used(60, 0), enforced = false))
        assertEquals("Closed all day", text(limit.copy(minutesPerDay = 0), null))
        assertEquals("Off", text(limit.copy(enabled = false), used(60, 0)))
        assertEquals("Not today. Saturday and Sunday", text(limit.copy(days = setOf(6, 7)), used(60, 0)))
    }

    @Test
    fun `it is open only while every app has a Pass`() {
        fun pass(pkg: String?, until: Long) = Pass("p$until", pkg, PassSource.KEEPER, 0, until)
        val one = listOf(pass(CHAT.packageName, 900))
        assertEquals(LimitStatus.UsedUp, limitStatus(limit, used(60, 0), one, 1, true))
        val both = one + pass(VIDEO.packageName, 600)
        assertEquals(LimitStatus.OpenUntil(600), limitStatus(limit, used(60, 0), both, 1, true))
        assertEquals(LimitStatus.OpenUntil(500), limitStatus(limit, used(60, 0), listOf(pass(null, 500)), 1, true))
    }

    @Test
    fun `a schedule over midnight says when it ends`() {
        assertEquals("Closed for 8h 30m. Ends the next day at 7:00\u00A0AM.", resources.windowSummary(22 * 60 + 30, 7 * 60))
        assertEquals("Closed for 45 min. Ends the same day at 9:45\u00A0AM.", resources.windowSummary(9 * 60, 9 * 60 + 45))
    }

    @Test
    fun `a schedule that began yesterday is still on after midnight`() {
        // 2026-09-07 is a Monday.
        val night = Schedule("Night", listOf(CHAT), 22 * 60 + 30, 7 * 60, days = setOf(1))
        fun text(at: String) = resources.scheduleStatusText(scheduleStatus(night, emptyList(), epoch(at), true) { UTC }, UTC)
        assertEquals("Starts in 4h 12m", text("2026-09-07T18:18:00"))
        assertEquals("On now, ends 7:00\u00A0AM", text("2026-09-08T02:00:00"))
        assertEquals("Next on Monday", text("2026-09-08T07:00:00"))
    }

    @Test
    fun `days and names read as a sentence`() {
        assertEquals("every day", resources.daysText((1..7).toSet()))
        assertEquals("Monday to Friday", resources.daysText((1..5).toSet()))
        assertEquals("Monday, Wednesday and Friday", resources.daysText(setOf(5, 1, 3)))
        assertEquals("A, B and C", resources.appNames(listOf("A", "B", "C")))
        assertEquals("A, B and 2 more", resources.appNames(listOf("A", "B", "C", "D")))
    }
}
