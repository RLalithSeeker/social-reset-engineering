package com.socialreset.app.usage

import com.socialreset.app.core.time.TimeSource
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class UsageEventCacheTest {
    private var now = 100 * HOUR
    private var clockMoved = 0L
    private val android = mutableListOf<UsageEvent>()
    private val asked = mutableListOf<Long>()
    private val source = object : UsageEventSource {
        override fun hasAccess() = true
        override fun events(fromMillis: Long, toMillis: Long): List<UsageEvent> {
            asked += toMillis - fromMillis
            return android.filter { it.atMillis in fromMillis until toMillis }
        }
    }
    private val time = object : TimeSource {
        override fun wallClockSeconds() = now / 1000
        override fun elapsedRealtimeMillis() = now - clockMoved
        override fun bootId() = "boot"
    }
    private val cache = UsageEventCache(source, time)

    private fun event(at: Long, app: String = "a") = UsageEvent(UsageEvent.Type.RESUMED, app, "Main", at)

    @Test
    fun `gives what Android gives, whatever is asked, and reads only the end`() {
        val random = Random(1)
        var midnight = 96 * HOUR
        repeat(3_000) {
            now += random.nextLong(1, 120_000)
            android += event(now - random.nextLong(1, 30_000), "app${random.nextInt(5)}")
            if (now - midnight > 24 * HOUR) midnight += 24 * HOUR
            val from = if (random.nextInt(4) == 0) now - 6 * HOUR else midnight - 6 * HOUR
            val expected = android.filter { it.atMillis in from until now }.sortedBy { it.atMillis }
            assertEquals(expected.toSet(), cache.events(from, now).toSet())
            assertEquals(expected.size, cache.events(from, now).size)
        }
        assertEquals("few long reads", true, asked.count { it > HOUR } < 20)
    }

    @Test
    fun `a moved clock and an empty answer are read again in full`() {
        assertEquals(0, cache.events(now - HOUR, now).size)
        android += event(now - HOUR / 2)
        assertEquals(1, cache.events(now - HOUR, now).size)
        android[0] = event(now - HOUR / 4)
        clockMoved = 5_000
        assertEquals(android, cache.events(now - HOUR, now))
    }

    private companion object {
        const val HOUR = 3600_000L
    }
}
