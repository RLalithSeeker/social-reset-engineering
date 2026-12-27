package com.socialreset.app.enforcement

import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.data.repository.BehaviorRepositoryImpl
import com.socialreset.app.focus.FocusManager
import com.socialreset.app.insights.InsightsRepository
import com.socialreset.app.passes.PassManager
import com.socialreset.app.rules.AppRef
import com.socialreset.app.rules.BlockCause
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.rules.Decision
import com.socialreset.app.rules.PolicyEngine
import com.socialreset.app.rules.Schedule
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.FakeRules
import com.socialreset.app.testing.VIDEO
import com.socialreset.app.testing.epoch
import com.socialreset.app.testing.testDatabase
import com.socialreset.app.usage.UsageEvent
import com.socialreset.app.usage.UsageEventSource
import com.socialreset.app.usage.UsageRepositoryImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Two weeks in somebody's life against the real rules, usage counting, passes and streak, in a time
 * zone whose clocks go back in the middle. Everything is compared with what the test itself saw.
 */
@RunWith(RobolectricTestRunner::class)
class TwoWeeksTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val game = AppRef("com.example.game", "Game")
    private val monday = LocalDate.parse("2026-10-19") // the clocks go back on Sunday the 25th
    private val time = FakeTimeSource(wallSeconds = epoch("2026-10-19T00:00:00", berlin))
    private val db = testDatabase()
    private val phone = Phone()
    private val usage = UsageRepositoryImpl(phone, db.journalDao(), time, { berlin }, Dispatchers.Unconfined)
    private val passes = PassManager(db.passDao(), time)
    private val rules = FakeRules(
        DailyLimit("Chat", listOf(CHAT), 30),
        DailyLimit("Weekend video", listOf(VIDEO), 60, days = setOf(6, 7)),
        Schedule("School nights", listOf(game), 22 * 60, 7 * 60, days = setOf(1, 2, 3, 4, 7)),
    )
    private val enforcement = EnforcementController(
        rules, passes, FocusManager(db.focusDao(), time), usage, BehaviorRepositoryImpl(db.behaviorEventDao()), time, { emptySet() }, PolicyEngine { berlin },
    )
    private val insights = InsightsRepository(usage, db.journalDao(), db.focusDao(), passes, time, { berlin })

    /** What really was on screen, second by second, kept apart from the app's own counting. */
    private val seen = mutableMapOf<Pair<LocalDate, String>, Long>()

    /** Android's own log. It is kept in one file a day, and a week later the file is gone, whoever was on screen when it began. */
    private inner class Phone : UsageEventSource {
        val log = mutableListOf<UsageEvent>()
        override fun hasAccess() = true
        override fun events(fromMillis: Long, toMillis: Long) =
            log.filter { it.atMillis in fromMillis..toMillis && it.atMillis >= FILE + ((time.wallSeconds * 1000 - 7 * DAY - FILE).ceilDiv(DAY)) * DAY }
        fun add(type: UsageEvent.Type, app: AppRef) { log += UsageEvent(type, app.packageName, "Main", time.wallSeconds * 1000) }
    }

    private fun Long.ceilDiv(by: Long) = -Math.floorDiv(-this, by)

    private val now get() = Instant.ofEpochSecond(time.wallSeconds).atZone(berlin)

    private fun until(date: LocalDate, clock: String) = time.advance(epoch("${date}T$clock:00", berlin) - time.wallSeconds)

    /** Opens an app and wants [minutes]. Looks again only when the app itself would. Gives back why it ended, if it was closed. */
    private suspend fun use(app: AppRef, minutes: Int): BlockCause? {
        val done = time.wallSeconds + minutes * 60L
        insights.recordProtectionOn()
        usage.save()
        phone.add(UsageEvent.Type.RESUMED, app)
        try {
            while (time.wallSeconds < done) {
                val step = when (val decision = enforcement.evaluate(app.packageName)) {
                    is Decision.Block -> return decision.cause
                    is Decision.Allow -> minOf(decision.recheckInSeconds ?: Long.MAX_VALUE, done - time.wallSeconds)
                }
                repeat(step.toInt()) {
                    seen.merge(now.toLocalDate() to app.packageName, 1, Long::plus)
                    time.advance(1)
                }
            }
            return null
        } finally {
            phone.add(UsageEvent.Type.PAUSED, app)
        }
    }

    @Test
    fun `two weeks`() = runTest {
        repeat(14) { index ->
            val date = monday.plusDays(index.toLong())
            val weekend = date.dayOfWeek.value >= 6
            if (index == 9) return@repeat // the phone stays off all day
            if (index == 11) time.reboot(0)

            until(date, "06:30")
            val nightBefore = date.minusDays(1).dayOfWeek.value in setOf(1, 2, 3, 4, 7) // the evening before day one counts too
            assertEquals("game before seven on $date", nightBefore, use(game, 5) is BlockCause.ScheduleActive)

            until(date, "08:00")
            assertEquals(null, use(CHAT, 20))
            assertEquals(null, use(game, 10))
            assertTrue("chat after 30 minutes on $date", use(CHAT, 60) is BlockCause.LimitReached)
            assertEquals(1800L, seen[date to CHAT.packageName])

            until(date, "13:00")
            assertTrue(use(CHAT, 5) is BlockCause.LimitReached)
            if (index % 3 == 0) {
                passes.grantKeeper(CHAT.packageName, 10)
                assertTrue("the pass has to end on $date", use(CHAT, 30) is BlockCause.LimitReached)
                assertEquals(1800L + 600, seen[date to CHAT.packageName])
            }

            until(date, "16:00")
            assertEquals("video on $date", weekend, use(VIDEO, 90) is BlockCause.LimitReached)
            assertEquals(if (weekend) 3600L else 5400L, seen[date to VIDEO.packageName])

            if (index == 4) {
                passes.startEmergency(60)
                assertEquals(null, use(CHAT, 45))
            }

            until(date, "21:50")
            val nightStarts = date.dayOfWeek.value in setOf(1, 2, 3, 4, 7)
            assertEquals("game at ten on $date", nightStarts, use(game, 20) is BlockCause.ScheduleActive)
            assertEquals(if (nightStarts) 22 else 22, now.hour)

            // Over midnight: yesterday's minutes are gone, today's are new.
            if (index == 1 || index == 6) {
                until(date, "23:50")
                assertTrue(use(CHAT, 5) is BlockCause.LimitReached)
                until(date.plusDays(1), "00:00")
                assertEquals("a new day on ${date.plusDays(1)}", null, use(CHAT, 1))
                seen.merge(date.plusDays(1) to CHAT.packageName, 0, Long::plus)
            }
            // The hour that happens twice.
            if (index == 5) {
                until(date.plusDays(1), "01:30")
                val before = time.wallSeconds
                assertEquals(null, use(game, 150))
                assertEquals(3, now.hour)
                assertEquals(150 * 60L, time.wallSeconds - before)
            }
        }

        until(monday.plusDays(13), "23:59")
        usage.save()
        val days = insights.days(monday, monday.plusDays(13))
        days.forEach { day ->
            val expected = seen.filterKeys { it.first == day.date }.mapKeys { it.key.second }.filterValues { it > 0 }
            assertEquals("counted on ${day.date}", expected, day.byApp)
        }
        val kept = days.map { it.kept }
        assertEquals("a day with the phone off is a good day", true, kept[9])
        assertEquals("the day of the emergency does not count", listOf(4), kept.indices.filter { kept[it] != true })
        assertEquals(9, insights.streak())
        assertEquals(days.drop(7).sumOf { it.totalSeconds }, insights.recap(monday.plusDays(7)).totalSeconds)
    }

    private companion object {
        const val DAY = 86_400_000L

        /** The files begin when the phone was switched on for the first time: here in the middle of chatting. */
        const val FILE = 8 * 3_600_000L + 10 * 60_000L - 2 * 3_600_000L
    }
}
