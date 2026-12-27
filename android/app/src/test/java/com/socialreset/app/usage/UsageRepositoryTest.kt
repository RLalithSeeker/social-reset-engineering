package com.socialreset.app.usage

import com.socialreset.app.core.time.FakeTimeSource
import com.socialreset.app.testing.UTC
import com.socialreset.app.testing.epoch
import com.socialreset.app.testing.testDatabase
import com.socialreset.app.usage.UsageEvent.Type.PAUSED
import com.socialreset.app.usage.UsageEvent.Type.RESUMED
import com.socialreset.app.usage.UsageEvent.Type.SCREEN_OFF
import com.socialreset.app.usage.UsageEvent.Type.STARTUP
import com.socialreset.app.usage.UsageEvent.Type.STOPPED
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class UsageRepositoryTest {
    private val time = FakeTimeSource(wallSeconds = epoch("2026-09-07T12:00:00"))
    private val events = mutableListOf<UsageEvent>()
    private var zone: ZoneId = UTC
    private var access = true
    private val source = object : UsageEventSource {
        override fun hasAccess() = access
        override fun events(fromMillis: Long, toMillis: Long) = events.filter { it.atMillis in fromMillis until toMillis }
    }
    private val repository = UsageRepositoryImpl(source, testDatabase().journalDao(), time, { zone }, Dispatchers.Unconfined)

    private fun at(local: String, type: UsageEvent.Type, pkg: String = "a", activity: String = "Main") {
        events += UsageEvent(type, pkg, activity, epoch(local, zone) * 1000)
    }

    @Test
    fun `sums visits and counts an app that is still open`() = runTest {
        at("2026-09-07T10:00:00", RESUMED); at("2026-09-07T10:01:00", PAUSED)
        at("2026-09-07T11:59:30", RESUMED)
        assertEquals(mapOf("a" to 90L), repository.todaySeconds())
    }

    @Test
    fun `saved time still counts when Android lost its events in a crash`() = runTest {
        at("2026-09-07T10:00:00", RESUMED); at("2026-09-07T10:05:00", PAUSED)
        repository.save()
        events.clear()
        assertEquals(mapOf("a" to 300L), repository.todaySeconds())
    }

    @Test
    fun `knows which app is in front`() = runTest {
        assertEquals(emptyList<String>(), repository.onScreen())
        at("2026-09-07T11:00:00", RESUMED, pkg = "launcher"); at("2026-09-07T11:30:00", PAUSED, pkg = "launcher")
        at("2026-09-07T11:30:00", RESUMED)
        assertEquals(listOf("a"), repository.onScreen())
        access = false
        assertEquals(emptyList<String>(), repository.onScreen())
        access = true
        at("2026-09-07T11:59:00", SCREEN_OFF, pkg = "android", activity = "")
        assertEquals(emptyList<String>(), repository.onScreen())
    }

    @Test
    fun `split screen has two apps in front`() = runTest {
        at("2026-09-07T11:00:00", RESUMED); at("2026-09-07T11:30:00", RESUMED, pkg = "b")
        assertEquals(listOf("b", "a"), repository.onScreen())
    }

    @Test
    fun `flying west does not carry yesterday into today`() = runTest {
        zone = ZoneId.of("Asia/Kolkata")
        time.wallSeconds = epoch("2026-09-07T09:00:00", zone)
        at("2026-09-07T07:00:00", RESUMED); at("2026-09-07T08:00:00", PAUSED)
        repository.save()
        zone = ZoneId.of("America/New_York") // 23:30 on the 6th
        time.wallSeconds += 2 * 3600 // 01:30 on the 7th
        repository.recount()
        assertEquals(emptyMap<String, Long>(), repository.todaySeconds())
    }

    @Test
    fun `moving between activities of one app neither splits nor doubles`() = runTest {
        at("2026-09-07T10:00:00", RESUMED, activity = "One")
        at("2026-09-07T10:01:00", RESUMED, activity = "Two")
        at("2026-09-07T10:01:01", PAUSED, activity = "One")
        at("2026-09-07T10:01:02", STOPPED, activity = "One")
        at("2026-09-07T10:02:00", PAUSED, activity = "Two")
        assertEquals(mapOf("a" to 120L), repository.todaySeconds())
    }

    @Test
    fun `the late stop of an old instance does not close a new one of the same class`() = runTest {
        at("2026-09-07T10:00:00", RESUMED)
        at("2026-09-07T10:01:00", PAUSED); at("2026-09-07T10:01:00", RESUMED); at("2026-09-07T10:01:01", STOPPED)
        at("2026-09-07T10:03:00", PAUSED)
        assertEquals(mapOf("a" to 180L), repository.todaySeconds())
    }

    @Test
    fun `screen off ends the visit even without a pause`() = runTest {
        at("2026-09-07T10:00:00", RESUMED)
        at("2026-09-07T10:01:00", SCREEN_OFF, pkg = "android", activity = "")
        at("2026-09-07T10:01:01", PAUSED)
        assertEquals(mapOf("a" to 60L), repository.todaySeconds())
    }

    @Test
    fun `a lost battery counts only until the last sign of life`() = runTest {
        at("2026-09-07T09:00:00", RESUMED)
        at("2026-09-07T09:05:00", RESUMED, pkg = "b"); at("2026-09-07T09:05:00", PAUSED)
        at("2026-09-07T09:06:00", RESUMED, pkg = "c")
        at("2026-09-07T11:00:00", STARTUP, pkg = "android", activity = "")
        assertEquals(mapOf("a" to 300L, "b" to 60L), repository.todaySeconds())
    }

    @Test
    fun `a visit over midnight is split between the days`() = runTest {
        at("2026-09-06T23:50:00", RESUMED); at("2026-09-07T00:20:00", PAUSED)
        val days = repository.dailySeconds(LocalDate.parse("2026-09-06"), LocalDate.parse("2026-09-07"))
        assertEquals(mapOf("a" to 600L), days[LocalDate.parse("2026-09-06")])
        assertEquals(mapOf("a" to 1200L), days[LocalDate.parse("2026-09-07")])
        assertEquals(mapOf("a" to 1200L), repository.todaySeconds())
    }

    @Test
    fun `a stream that begins inside a visit counts from its beginning`() {
        val folded = UsageFolder.fold(listOf(UsageEvent(PAUSED, "a", "Main", 5_000)), 1_000, 9_000)
        assertEquals(listOf(UsageInterval("a", 1_000, 5_000)), folded)
    }

    @Test
    fun `a day with a DST change is measured in real seconds`() = runTest {
        zone = ZoneId.of("Europe/Berlin")
        time.wallSeconds = epoch("2026-03-29T12:00:00", zone)
        at("2026-03-29T01:30:00", RESUMED); at("2026-03-29T03:30:00", PAUSED) // 02:00 does not exist
        assertEquals(mapOf("a" to 3600L), repository.todaySeconds())
    }

    @Test
    fun `days Android has forgotten come from the saved copy`() = runTest {
        at("2026-09-06T10:00:00", RESUMED); at("2026-09-06T10:10:00", PAUSED)
        repository.save()
        events.clear()
        val day = LocalDate.parse("2026-09-06")
        assertEquals(mapOf(day to mapOf("a" to 600L)), repository.dailySeconds(day, day))
    }

    @Test
    fun `without access there is nothing`() = runTest {
        access = false
        at("2026-09-07T10:00:00", RESUMED)
        assertEquals(emptyMap<String, Long>(), repository.todaySeconds())
    }
}
