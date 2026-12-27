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
                assertTrue(name, rig.motion.way.v in -.4f..1.4f)
                assertTrue(name, rig.nodeX.all { abs(it) < 500 } && rig.nodeY.all { abs(it) < 700 })
            }
        }
    }

    @Test
    fun `every stand is reached, and only over strips that join`() {
        for (from in Stand.entries) for (to in Stand.entries) {
            val motion = Motion()
            motion.go(from)
            motion.settle()
            motion.go(to)
            var strip = motion.strip
            repeat(600) {
                motion.step(calm = false)
                if (motion.strip != strip) assertTrue("$from to $to: $strip, ${motion.strip}", motion.strip.has(strip.from) || motion.strip.has(strip.to))
                strip = motion.strip
            }
            assertTrue("$from to $to stays at ${motion.strip} ${motion.way.v}", motion.there)
        }
    }

    @Test
    fun `with reduced motion a stand is there at once`() {
        val rig = Rig(Personality.GENTLE.look, calm = true)
        rig.strike(Pose.KeepWatch, Mood.Calm, TailMode.Own)
        rig.step()
        assertTrue(rig.motion.there && rig.motion.goal == Stand.Sleep)
    }

    /** The way every screen asks for it: shut, asleep around an app, counting, and open. */
    @Test
    fun `poses, moods and tails end in the right stand`() {
        fun stand(pose: Pose, mood: Mood = Mood.Calm, tail: TailMode = TailMode.Own) = Rig(Personality.BLUNT.look).run {
            strike(pose, mood, tail)
            settle()
            motion.goal
        }
        assertEquals(Stand.Idle, stand(Pose.Sit))
        assertEquals(Stand.Unlocked, stand(Pose.Sit, tail = TailMode.Lock(open = true)))
        assertEquals(Stand.HugOpen, stand(Pose.Hold, tail = TailMode.Lock(open = true)))
        assertEquals(Stand.Hug, stand(Pose.Hold, tail = TailMode.Lock()))
        assertEquals(Stand.Listen, stand(Pose.Hold, Mood.Listen))
        assertEquals(Stand.BareHug, stand(Pose.Hold, tail = TailMode.Progress(.5f)))
        assertEquals(Stand.Sleep, stand(Pose.KeepWatch, tail = TailMode.Progress(.5f)))
        assertEquals(Stand.Bare, stand(Pose.Perch))
    }

    @Test
    fun `a friend's key opens the lock, is used up, and then the app is held out`() {
        val rig = Rig(Personality.GENTLE.look)
        rig.strike(Pose.HandOver, Mood.Calm, TailMode.Own)
        rig.settle()
        rig.unlock()
        repeat((KEY_THERE / STEP).toInt()) { rig.step() }
        assertEquals(Stand.Idle, rig.motion.goal)
        repeat(110) { rig.step() }
        assertEquals(Stand.Open, rig.motion.goal)
        repeat(240) { rig.step() }
        assertTrue(rig.key.isNaN() && rig.motion.goal == Stand.Offer)
    }

    @Test
    fun `the file has every strip, and dyeing keeps cream`() {
        val bytes = java.io.File("src/main/assets/${Plush.FILE}").readBytes()
        val line = bytes.indexOf(10)
        val head = kotlinx.serialization.json.Json.decodeFromString<Head>(String(bytes, 0, line))
        for (strip in Strip.entries) assertTrue(strip.key, head.strips.getValue(strip.key).size > 4)
        assertEquals(Plush.KEY_COMES + 7, head.key.size)
        assertEquals(bytes.size, line + 1 + head.pictures.last().sum())
        val m = dyed(0xFF12858A.toInt())
        fun row(r: Int, c: FloatArray) = m[r * 5] * c[0] + m[r * 5 + 1] * c[1] + m[r * 5 + 2] * c[2]
        val cream = floatArrayOf(249f, 228f, 212f)
        val fur = floatArrayOf(208f, 38f, 42f)
        for (r in 0..2) {
            assertEquals(cream[r], row(r, cream), .5f)
            assertEquals(floatArrayOf(18f, 133f, 138f)[r], row(r, fur), .5f)
        }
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
