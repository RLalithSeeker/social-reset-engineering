package com.socialreset.app.ui.today

import com.socialreset.app.passes.Pass
import com.socialreset.app.passes.PassSource
import com.socialreset.app.rules.DailyLimit
import com.socialreset.app.testing.CHAT
import com.socialreset.app.testing.VIDEO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TodayModelTest {
    private val single = DailyLimit("Chat", listOf(CHAT), 30)
    private val shared = DailyLimit("Both", listOf(CHAT, VIDEO), 60, shared = true)
    private val used = mapOf(CHAT.packageName to 1200L, VIDEO.packageName to 2100L)

    @Test
    fun `the nearest to its end comes first and shared limits add up`() {
        val lines = limitLines(listOf(single, shared), used, emptyList(), 1)
        assertEquals(listOf("Both" to 3300L, "Chat" to 1200L), lines.map { it.name to it.usedSeconds })
    }

    @Test
    fun `without a reading there is no number`() {
        assertNull(limitLines(listOf(single), null, emptyList(), 1).single().usedSeconds)
    }

    @Test
    fun `limits that are off or not for today are left out`() {
        val lines = limitLines(listOf(single.copy(enabled = false), shared.copy(days = setOf(6, 7))), used, emptyList(), 1)
        assertEquals(emptyList<LimitLine>(), lines)
    }

    @Test
    fun `a group is open only while every app in it is`() {
        val pass = Pass("p", CHAT.packageName, PassSource.KEEPER, 0, 600)
        val lines = limitLines(listOf(single, shared), used, listOf(pass), 1).associateBy { it.name }
        assertEquals(600L, lines.getValue("Chat").openUntil)
        assertNull(lines.getValue("Both").openUntil)
    }
}
