package com.socialreset.app.ui.crew

import com.socialreset.app.keeper.Personality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RigTest {
    private val tails = listOf(TailMode.Own, TailMode.Lock(), TailMode.Lock(true), TailMode.Progress(.4f), TailMode.Hang)

    /** Springs this stiff blow up when one number is wrong. */
    @Test
    fun `every body stays in one piece in every pose, mood and tail`() {
        for (calm in listOf(false, true)) for (who in Personality.entries) {
            val rig = Rig(who.look, calm)
            for (pose in Pose.entries) for (tail in tails) {
                rig.strike(pose, Mood.entries[(pose.ordinal + tails.indexOf(tail)) % Mood.entries.size], tail)
                rig.poke(20f, -60f)
                repeat(90) { rig.step() }
                val name = "$who $pose $tail calm=$calm"
                assertTrue(name, rig.squash.v in .6f..1.5f && abs(rig.lean.v) <= .55f)
                assertTrue(name, rig.ringX.all { abs(it) <= 40 } && rig.ringY.all { abs(it) <= 40 })
                assertTrue(name, rig.nodeX.all { abs(it) < 500 } && rig.nodeY.all { abs(it) < 700 })
            }
        }
    }

    @Test
    fun `the shackle closes on the body and opens away from it`() {
        val rig = Rig(Personality.GENTLE.look)
        rig.strike(Pose.Hold, Mood.Calm, TailMode.Lock())
        repeat(360) { rig.step() }
        val shut = rig.nodeY[NODES - 1]
        rig.strike(Pose.Hold, Mood.Calm, TailMode.Lock(open = true))
        repeat(360) { rig.step() }
        assertTrue("$shut ${rig.nodeY[NODES - 1]}", rig.nodeY[NODES - 1] < shut - 20)
    }

    @Test
    fun `steps snap to multiples and stay in range`() {
        assertEquals(15, stepped(12, 1, 5, 5..90))
        assertEquals(10, stepped(12, -1, 5, 5..90))
        assertEquals(5, stepped(5, -1, 5, 5..90))
        assertEquals(90, snapped(200f, 5, 5..90))
        assertEquals(1, snapped(0f, 5, 1..180))
    }

    @Test
    fun `there is a star for each minute`() {
        for (n in listOf(1, 25, 240)) assertTrue(lockStars(n, 3f).let { s -> s.size == 2 * n && s.none { it.isNaN() } })
    }
}
