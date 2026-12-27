package com.socialreset.app.ui.crew

import kotlin.math.abs

/** How the whole body stands. The ones called Bare have no tail of their own: it is drawn, because it counts or holds on. */
internal enum class Stand { Idle, Unlocked, Hug, HugOpen, Listen, Open, Sleep, Offer, Wave, Bare, BareHug, BareOpen }

/** A row of pictures from one stand to another. [k] and [c] are the spring that plays it. */
internal enum class Strip(val key: String, val from: Stand, val to: Stand, val k: Float, val c: Float) {
    Hug("hug", Stand.Idle, Stand.Hug, 190f, 21f),
    Snap("snap", Stand.HugOpen, Stand.Hug, 420f, 24f),
    Lock("lock", Stand.Unlocked, Stand.Idle, 420f, 24f),
    Listen("listen", Stand.Idle, Stand.Listen, 130f, 17f),
    Open("open", Stand.Idle, Stand.Open, 260f, 17f),
    Give("give", Stand.Hug, Stand.Open, 260f, 17f),
    Sleep("sleep", Stand.Idle, Stand.Sleep, 42f, 12.5f),
    Offer("offer", Stand.Idle, Stand.Offer, 190f, 19f),
    Wave("wave", Stand.Idle, Stand.Wave, 210f, 17f),
    BareHug("bare-hug", Stand.Bare, Stand.BareHug, 190f, 21f),
    BareOpen("bare-open", Stand.Bare, Stand.BareOpen, 260f, 17f);

    fun has(stand: Stand) = stand == from || stand == to
}

/** Walks from stand to stand along the strips there are. A stand no strip leads to is simply there. */
internal class Motion {
    var strip = Strip.Hug
        private set

    /** 0 at the first stand of [strip], 1 at its last, a little over when it swings. */
    val way = Spring(0f, Strip.Hug.k, Strip.Hug.c)
    var goal = Stand.Idle
        private set

    val there: Boolean get() = strip.has(goal) && abs(way.v - end(goal)) < NEAR

    fun go(stand: Stand) {
        if (stand == goal) return
        goal = stand
        route()
    }

    fun step(calm: Boolean) {
        if (calm) return settle()
        way.step()
        if (!strip.has(goal)) route()
    }

    fun settle() {
        if (!strip.has(goal)) play(Strip.entries.first { it.has(goal) })
        way.set(end(goal))
    }

    fun adopt(other: Motion) {
        play(other.strip)
        way.v = other.way.v
        way.speed = other.way.speed
        route()
    }

    private fun end(stand: Stand) = if (stand == strip.to) 1f else 0f

    private fun play(next: Strip) {
        strip = next
        way.tune(next.k, next.c)
    }

    private fun route() {
        if (strip.has(goal)) {
            way.to = end(goal)
            return
        }
        val back = steps(strip.from) + way.v
        val on = steps(strip.to) + 1 - way.v
        if (minOf(back, on) >= FAR) return settle()
        // As far one way as the other: then it stands at an end, and the way leads over to the other one.
        val via = if (on < back || on == back && way.v < .5f) strip.to else strip.from
        way.to = end(via)
        if (abs(way.v - way.to) > NEAR) return
        val speed = abs(way.speed)
        play(Strip.entries.filter { it.has(via) }.minBy { steps(if (it.from == via) it.to else it.from) })
        way.v = end(via)
        way.speed = if (way.v == 0f) speed else -speed
        route()
    }

    /** How many strips lie between [stand] and the goal. */
    private fun steps(stand: Stand): Float {
        var reached = setOf(stand)
        for (n in 0..Stand.entries.size) {
            if (goal in reached) return n.toFloat()
            reached = reached + Strip.entries.filter { it.from in reached || it.to in reached }.flatMap { listOf(it.from, it.to) }
        }
        return FAR
    }

    private companion object {
        const val NEAR = .06f
        const val FAR = 99f
    }
}
