package com.socialreset.app.ui.insights

import android.content.res.Resources
import com.socialreset.app.insights.DaySummary
import com.socialreset.app.insights.WeekRecap
import com.socialreset.app.ui.thread.BandDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class InsightsTest {
    private val resources: Resources = RuntimeEnvironment.getApplication().resources
    private val monday = LocalDate.parse("2026-12-21")
    private val join = { from: String, to: String -> "$from to $to" }

    private fun day(date: LocalDate, minutes: Long, checkIns: Int = 0, passes: Int = 0, holds: Int = 0, emergencies: Int = 0, kept: Boolean? = true) =
        DaySummary(date, minutes * 60, if (minutes == 0L) emptyMap() else mapOf("a" to minutes * 60), checkIns, passes, holds, 0, 0, emergencies, kept)

    private fun week(start: LocalDate, vararg minutes: Long) = List(7) { day(start.plusDays(it.toLong()), minutes.getOrElse(it) { 0 }) }

    private fun recapOf(days: List<DaySummary>, streak: Int = 0) = WeekRecap(
        weekStart = days.first().date, totalSeconds = days.sumOf { it.totalSeconds }, averageSeconds = 0, previousTotalSeconds = 0,
        changePercent = null, topApps = emptyList(), checkIns = 0, passes = 0, holds = 0, sessions = 0, focusSeconds = 0,
        emergencies = 0, keptDays = days.count { it.kept == true }, streak = streak, days = days,
    )

    @Test
    fun `a week runs Monday to Sunday and may cross a year`() {
        val week = Period.containing(PeriodKind.WEEK, LocalDate.parse("2027-01-02"))
        assertEquals(LocalDate.parse("2026-12-28"), week.start)
        assertEquals(LocalDate.parse("2027-01-03"), week.end)
        assertEquals("28 December 2026 to 3 January", periodText(week, LocalDate.parse("2027-01-02"), join))
        assertEquals("21 to 27 December", periodText(week.previous, LocalDate.parse("2026-12-26"), join))
        assertEquals(week, week.previous.next)
    }

    @Test
    fun `a month has its own length`() {
        val february = Period.containing(PeriodKind.MONTH, LocalDate.parse("2028-02-10"))
        assertEquals(LocalDate.parse("2028-02-29"), february.end)
        assertEquals(LocalDate.parse("2028-01-31"), february.previous.end)
        assertEquals("February 2028", periodText(february, LocalDate.parse("2026-12-26"), join))
    }

    @Test
    fun `the average leaves out the running day and days without numbers`() {
        val today = monday.plusDays(3)
        val report = buildReport(week(monday, 100, 0, 200, 10), week(monday.minusDays(7), 0, 120, 120), setOf("a"), today) { null }
        assertEquals(150 * 60L, report.averageSeconds)
        assertEquals(30 * 60L, report.changeSeconds)
        assertEquals(310 * 60L, report.totalSeconds)
        assertNull("no reading is not zero", report.days[1].seconds)
        assertNull("a day to come is not zero", report.days[5].seconds)
        assertEquals(monday.plusDays(2), report.longest?.date)
        assertEquals(monday, report.shortest?.date)
        assertEquals(100 * 60L, report.days[0].limitedSeconds)
        assertEquals(listOf(AppTime("a", null, 310 * 60L)), report.apps)
    }

    @Test
    fun `the first day has nothing to compare`() {
        val report = buildReport(week(monday, 40), week(monday.minusDays(7)), emptySet(), monday) { "A" }
        assertEquals(40 * 60L, report.averageSeconds)
        assertNull(report.changeSeconds)
        assertNull(report.longest)
    }

    @Test
    fun `check-ins are told without inventing a number`() {
        fun text(checkIns: Int, passes: Int, holds: Int) = resources.checkInsText(Counts(checkIns, passes, holds, 0, 0, 0))
        assertEquals("You checked in 21 times. That became 6 Passes and 9 Holds. The rest you left on your own.", text(21, 6, 9))
        assertEquals("You checked in 1 time. That became 1 Pass and 0 Holds.", text(1, 1, 0))
        assertEquals("You checked in 1 time. There were 2 Passes and 0 Holds.", text(1, 2, 0))
        assertEquals("You did not check in.", text(0, 1, 0))
    }

    @Test
    fun `a running week is compared with the same days`() {
        val today = monday.plusDays(2)
        val days = week(monday, 60, 90, 5).mapIndexed { i, d -> if (i > 2) d.copy(kept = null) else d }
        val recap = buildRecap(recapOf(days, streak = 5), week(monday.minusDays(7), 100, 110, 300, 300), 1, today)!!
        assertEquals(RecapHeadline.Changed(60 * 60L, less = true), recap.headline)
        assertEquals(listOf(BandDay.Kept, BandDay.Kept, BandDay.Today) + List(4) { BandDay.Future }, recap.band)
        assertEquals(
            """
            21 to 23 December, so far
            1h 00m less than the same days last week.

            Tuesday was the longest day, 1h 30m. Monday was the shortest, 1h 00m.

            That makes 3 kept days this week, and 5 in a row.

            Someone vouched for you 1 time.
            """.trimIndent(),
            resources.recapShareText(recap),
        )
    }

    @Test
    fun `an old week tells the emergency day, not the streak of today`() {
        val days = week(monday, 60, 60, 60, 60, 60, 60, 60)
            .mapIndexed { i, d -> if (i == 3) d.copy(emergencies = 1, kept = false) else d }
        val recap = buildRecap(recapOf(days, streak = 30), emptyList(), 0, monday.plusDays(10))!!
        assertFalse(recap.running)
        assertEquals(RecapHeadline.Total(420 * 60L), recap.headline)
        assertFalse("equal days have no longest one", recap.paragraphs.flatten().any { it is RecapLine.Extremes })
        assertEquals(BandDay.Cut, recap.band[3])
        val text = resources.recapShareText(recap)
        assertEquals(true, "You used an Emergency pass on Thursday. The days before it still count. That makes 6 kept days." in text)
    }

    @Test
    fun `a week without numbers has no recap`() {
        assertNull(buildRecap(recapOf(week(monday)), emptyList(), 0, monday))
    }
}
