package com.socialreset.app.keeper

import com.socialreset.app.keeper.KeeperPolicy.Request
import org.junit.Assert.assertEquals
import org.junit.Test

class KeeperPolicyTest {
    private fun first(intent: Intent, strictness: Int, hour: Int = 14, habit: Int = 0) =
        KeeperPolicy.decide(Request(intent, strictness, hour, habit))

    private fun second(intent: Intent, strictness: Int, hour: Int = 14) =
        KeeperPolicy.decide(Request(intent, strictness, hour, alreadyAsked = true, userTurns = 2))

    private fun show(verdict: Verdict) = when (verdict) {
        is Verdict.Pass -> "pass ${verdict.minutes}"
        is Verdict.Hold -> "hold ${verdict.seconds / 60}"
        Verdict.Ask -> "ask"
    }

    /** The table of V2_SPEC section 4, written out: first answer, then the answer after being asked back. */
    @Test
    fun `the whole table`() {
        val expected = mapOf(
            Intent.NEED to listOf("pass 10", "pass 10", "pass 10", "pass 10", "pass 5"),
            Intent.BREAK to listOf("pass 10", "pass 10", "pass 10", "ask > pass 5", "hold 20"),
            Intent.VAGUE to listOf("pass 10", "ask > pass 10", "ask > hold 5", "hold 10", "hold 20"),
            Intent.URGE to listOf("ask > pass 10", "ask > hold 5", "hold 5", "hold 10", "hold 20"),
        )
        val actual = Intent.entries.associateWith { intent ->
            (1..5).map { level ->
                val answer = show(first(intent, level))
                if (answer == "ask") "ask > ${show(second(intent, level))}" else answer
            }
        }
        assertEquals(expected, actual)
    }

    @Test
    fun `caps, budgets and holds`() {
        assertEquals(listOf(30, 20, 15, 10, 5), (1..5).map(KeeperPolicy::capMinutes))
        assertEquals(listOf(8, 6, 4, 3, 1), (1..5).map(KeeperPolicy::passesPerDay))
        assertEquals(listOf(120L, 300L, 300L, 600L, 1200L), (1..5).map(KeeperPolicy::holdSeconds))
    }

    @Test
    fun `night and habit each move everything but a need one step stricter`() {
        assertEquals("ask", show(first(Intent.BREAK, 3, hour = 23)))
        assertEquals("ask", show(first(Intent.BREAK, 3, hour = 4)))
        assertEquals("pass 10", show(first(Intent.BREAK, 3, hour = 5)))
        assertEquals("pass 10", show(first(Intent.BREAK, 3, hour = 22)))
        assertEquals("ask", show(first(Intent.BREAK, 3, habit = 6)))
        assertEquals("pass 10", show(first(Intent.BREAK, 3, habit = 5)))
        assertEquals("hold 5", show(first(Intent.BREAK, 3, hour = 0, habit = 6)))
        assertEquals("hold 20", show(first(Intent.VAGUE, 5, hour = 0, habit = 9)))
        assertEquals("pass 10", show(first(Intent.NEED, 3, hour = 0, habit = 9)))
        // Judged as level 4, but the cap stays the user's own: half of 15.
        assertEquals("pass 7", show(second(Intent.BREAK, 3, hour = 23)))
    }

    @Test
    fun `named minutes are granted up to the cap`() {
        val need = Request(Intent.NEED, 3, 14)
        assertEquals("pass 4", show(KeeperPolicy.decide(need.copy(minutesAsked = 4))))
        assertEquals("pass 15", show(KeeperPolicy.decide(need.copy(minutesAsked = 1440))))
        assertEquals("pass 1", show(KeeperPolicy.decide(need.copy(minutesAsked = -5))))
    }

    @Test
    fun `after an offer the talk is only about minutes, never past the ceiling`() {
        val offered = Request(Intent.URGE, 3, 14, userTurns = 2, ceiling = 15, currentOffer = 10)
        assertEquals("pass 10", show(KeeperPolicy.decide(offered)))
        assertEquals("pass 15", show(KeeperPolicy.decide(offered.copy(wantsMore = true))))
        assertEquals("pass 15", show(KeeperPolicy.decide(offered.copy(minutesAsked = 60))))
        assertEquals("pass 3", show(KeeperPolicy.decide(offered.copy(minutesAsked = 3))))
        assertEquals("pass 5", show(KeeperPolicy.decide(offered.copy(strictness = 4, ceiling = 5, wantsMore = true))))
    }

    @Test
    fun `a spent budget and a seventh turn hold even for a need`() {
        val need = Request(Intent.NEED, 3, 14)
        assertEquals("pass 10", show(KeeperPolicy.decide(need.copy(keeperPassesToday = 3))))
        assertEquals("hold 5", show(KeeperPolicy.decide(need.copy(keeperPassesToday = 4))))
        assertEquals("pass 10", show(KeeperPolicy.decide(need.copy(userTurns = 6))))
        assertEquals("hold 5", show(KeeperPolicy.decide(need.copy(userTurns = 7))))
        assertEquals("hold 5", show(KeeperPolicy.decide(need.copy(userTurns = 7, ceiling = 15, currentOffer = 10))))
    }

    @Test
    fun `no question on the last turn`() =
        assertEquals("hold 5", show(KeeperPolicy.decide(Request(Intent.VAGUE, 3, 14, userTurns = 6))))
}
