package com.socialreset.app.rules

import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.FakeRules
import com.socialreset.app.testing.VIDEO
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PerAppTest {
    private val both = DailyLimit("Fun", listOf(CHAT, VIDEO), 30, shared = false, days = setOf(1, 2), enabled = false)

    @Test
    fun `separate becomes one limit each with the same minutes and days`() {
        val (first, second) = both.perApp()
        assertEquals(both.copy(name = "Chat", apps = listOf(CHAT)), first)
        assertEquals(both.copy(name = "Video", apps = listOf(VIDEO), id = second.id, policyId = second.policyId), second)
        assertNotEquals(first.id, second.id)
        assertNotEquals(first.policyId, second.policyId)
    }

    @Test
    fun `one app or one total stays one limit`() {
        val together = both.copy(shared = true)
        assertEquals(listOf(together), together.perApp())
        val one = both.copy(apps = listOf(CHAT))
        assertEquals(listOf(one), one.perApp())
    }

    @Test
    fun `cut off half way, doing it again ends the same`() = runTest {
        val rules = FakeRules(both)
        rules.upsert(both.perApp().last())
        rules.upsertPerApp(both)
        assertEquals(both.perApp().toSet(), rules.snapshot().toSet())
    }
}
