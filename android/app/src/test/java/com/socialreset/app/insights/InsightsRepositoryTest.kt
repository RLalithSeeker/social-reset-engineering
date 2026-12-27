package com.socialreset.app.insights

import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.data.db.entities.JournalEntity
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.focus.FocusPlan
import com.socialreset.app.passes.PassManager
import com.socialreset.app.testing.FakeUsage
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.epoch
import com.socialreset.app.testing.testDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class InsightsRepositoryTest {
    private val time = FakeTimeSource(wallSeconds = epoch("2026-09-07T12:00:00")) // Monday
    private val db = testDatabase()
    private val usage = FakeUsage()
    private val passes = PassManager(db.passDao(), time)
    private val focus = FocusManager(db.focusDao(), time)
    private val insights = InsightsRepository(usage, db.journalDao(), db.focusDao(), passes, time, { UTC }, { setOf("launcher") })
    private val monday = LocalDate.parse("2026-09-07")

    private suspend fun nextDay(protected: Boolean = true) {
        time.advance(86_400)
        if (protected) insights.recordProtectionOn()
    }

    @Test
    fun `the streak counts protected days without an emergency pass`() = runTest {
        assertEquals(0, insights.streak())
        insights.recordProtectionOn()
        assertEquals(1, insights.streak())
        nextDay()
        nextDay()
        assertEquals(3, insights.streak())
        time.advance(86_400) // a new day on which nothing has run yet
        assertEquals(3, insights.streak())
        insights.recordProtectionOn()
        assertEquals(4, insights.streak())
        passes.startEmergency(30)
        val kept = insights.days(monday, monday.plusDays(3)).map { it.kept }
        assertEquals(listOf(true, true, true, false), kept)
        nextDay()
        assertEquals(1, insights.streak())
    }

    @Test
    fun `switching protection off breaks the day, a missing day breaks the streak`() = runTest {
        insights.recordProtectionOn()
        nextDay()
        insights.recordProtectionOff()
        insights.recordProtectionOn()
        nextDay()
        assertEquals(1, insights.streak())
        // The phone was used, but nothing was watching.
        usage.days = mapOf(monday.plusDays(3) to mapOf("a" to 100L))
        nextDay(protected = false)
        nextDay()
        assertEquals(1, insights.streak())
        val kept = insights.days(monday, monday.plusDays(4)).map { it.kept == true }
        assertEquals(listOf(true, false, true, false, true), kept)
    }

    @Test
    fun `a day adds up what happened on it`() = runTest {
        usage.days = mapOf(monday to mapOf("a" to 100L, "b" to 50L, "launcher" to 999L))
        db.journalDao().add(JournalEntity(kind = JournalEntity.CHECK_IN, packageName = "a", at = time.wallSeconds))
        db.journalDao().add(JournalEntity(kind = JournalEntity.HOLD, packageName = "a", at = time.wallSeconds))
        passes.grantKeeper("a", 5)
        passes.startEmergency(30)
        focus.start("One", FocusPlan.Regular(10), emptyList())
        time.advance(600)
        focus.settle()
        focus.start("Two", FocusPlan.Regular(10), emptyList())
        time.advance(60)
        focus.endEarly()

        val day = insights.days(monday, monday).single()
        assertEquals(150L to mapOf("a" to 100L, "b" to 50L), day.totalSeconds to day.byApp)
        assertEquals(listOf(1, 1, 1, 1, 1), listOf(day.checkIns, day.passes, day.holds, day.sessions, day.emergencies))
        assertEquals(660L, day.focusSeconds)
    }

    @Test
    fun `the recap compares averages of days that have data`() = runTest {
        time.advance(86_400) // Tuesday
        usage.days = mapOf(
            monday.minusDays(1) to mapOf("a" to 200L), // the only measured day of last week
            monday to mapOf("a" to 100L, "b" to 200L),
            monday.plusDays(1) to mapOf("a" to 0L, "b" to 0L),
        )
        val recap = insights.recap(monday)
        assertEquals(listOf(300L, 150L, 200L), listOf(recap.totalSeconds, recap.averageSeconds, recap.previousTotalSeconds))
        assertEquals(-25, recap.changePercent)
        assertEquals(listOf("b" to 200L, "a" to 100L), recap.topApps)
        assertEquals(7, recap.days.size)
        assertNull(insights.recap(monday.minusDays(7)).changePercent)
    }
}
