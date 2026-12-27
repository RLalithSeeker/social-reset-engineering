package com.socialreset.app.ui.crew

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** What the Keeper does with its body. */
enum class Pose {
    Sit, Hold, HandOver,

    /** Lies asleep with its tail around the app. */
    KeepWatch,
    Sleep, Climb, Wave, Perch,
}

enum class Mood { Calm, Listen, Strain, Joy, Wary }

/** What the tail is right now. */
sealed interface TailMode {
    /** The way this personality carries it. */
    data object Own : TailMode

    /** The shackle of the padlock. */
    data class Lock(val open: Boolean = false) : TailMode

    /** Standing up and ticking once a second. The bands from the top down go dark as [fraction] falls. */
    data class Progress(val fraction: Float, val bands: Int = 11) : TailMode

    /** Drapes down over the edge the Keeper sits on. */
    data object Hang : TailMode
}

internal const val TAU = (PI * 2).toFloat()
internal const val STEP = 1f / 120f
internal const val NODES = 20

internal const val BANDS = 11f

/** Seconds until the key is in the keyhole, and until it has turned and is used up. */
internal const val KEY_THERE = .72f
internal const val KEY_USED = 1.42f

/** The body without arms and tail, in stage units. */
internal const val W = 130f
internal const val H = 132f

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun unit(v: Float) = v.coerceIn(0f, 1f)
internal fun smooth(a: Float, b: Float, v: Float): Float {
    val t = unit((v - a) / (b - a))
    return t * t * (3 - 2 * t)
}
internal fun easeOut(v: Float) = 1 - (1 - unit(v)).pow(3)
internal fun hash(n: Float): Float {
    val s = sin(n * 127.1 + 31.7) * 43758.5453
    return (s - floor(s)).toFloat()
}

/** Mass 1, semi-implicit Euler at [STEP]. */
internal class Spring(var v: Float, var k: Float, var c: Float) {
    var to = v
    var speed = 0f

    fun step(calm: Boolean = false) {
        val damp = if (calm) max(c, 2 * sqrt(k)) else c
        speed += (k * (to - v) - damp * speed) * STEP
        v += speed * STEP
    }

    fun set(value: Float) {
        v = value
        to = value
        speed = 0f
    }

    fun tune(k: Float, c: Float) {
        this.k = k
        this.c = c
    }
}

/** Where the tail is fastened when it is not free. */
internal class Pin(var x: Float, var y: Float, var hook: Float = 0f, var sag: Float = 0f, var side: Float = 0f, var k: Float = 2200f, var damp: Float = .45f, var wave: Float = 0f)

/**
 * The body as physics: weight, a tail that whips and a look that wanders, all springs. Everything the outside sets is a target.
 * [motion] says which picture of the body to show. The origin is between the feet, up is negative. Allocates nothing while it runs.
 */
internal class Rig(look: KeeperLook, var calm: Boolean = false, start: Float = 0f) {
    var look = look
        private set
    var t = start

    val motion = Motion()
    val x = Spring(0f, 190f, 19f)
    val y = Spring(0f, 190f, 19f)
    val scale = Spring(1f, 170f, 20f)
    val rot = Spring(0f, 130f, 12f)
    val squash = Spring(1f, 300f, 12f)
    val lean = Spring(0f, 120f, 11f)
    val lookX = Spring(0f, 170f, 20f)
    val lookY = Spring(0f, 170f, 20f)
    val lid = Spring(look.lid, 260f, 26f)
    val pupil = Spring(1f, 180f, 14f)
    val itemX = Spring(0f, 320f, 22f)
    val itemY = Spring(0f, 320f, 22f)
    val extend = Spring(1f, 200f, 20f)
    private val lifted = Spring(0f, 60f, 12f)
    private val springs = arrayOf(x, y, scale, rot, squash, lean, lookX, lookY, lid, pupil, itemX, itemY, extend, lifted)

    val nodeX = FloatArray(NODES)
    val nodeY = FloatArray(NODES)
    private val nodeVX = FloatArray(NODES)
    private val nodeVY = FloatArray(NODES)

    /** Results of [bend] and [world]. */
    var outX = 0f
        private set
    var outY = 0f
        private set

    var hands = Hands.Rest
    var tail: TailMode = TailMode.Own
    var pin: Pin? = null
    var bands = BANDS
    /** Seconds since a friend's key set off. NaN: there is none. */
    var key = Float.NaN
        private set
    /** Bands from this one on are dark. */
    var litBands = Int.MAX_VALUE
    var tailWidth = 23f
    var mood = Mood.Calm
    var asleep = false
    /** Eyes closed over the app it keeps. */
    var humming = false
    /** Swings from its head instead of standing on its feet. */
    var hanging = false
    var busy = false
    var fromRump = false
    private var lying = false
    var shadow = true
    /** The eyes follow this, -1..1 each. NaN: they wander. */
    var gazeX = Float.NaN
    var gazeY = Float.NaN
    var squashTo = Float.NaN
    var leanTo = Float.NaN
    var rotTo = Float.NaN

    var breath = 0f
        private set
    var blink = 0f
        private set
    var lift = 0f
        private set
    private var nextBlink = 1.5f + hash(start + look.manner.ordinal) * 2
    private var glance = -1
    private var glanceX = 0f
    private var glanceY = 0f
    private var talk = 0f
    private var poked = 0f
    private var hop = 0f
    private var hopSpeed = 0f
    private var known = false
    private var lastX = 0f
    private var lastY = 0f
    private var lastVX = 0f
    private var lastVY = 0f
    private var freshTail = true

    /** Another body slips into the same motion. */
    fun become(next: KeeperLook) {
        if (next === look) return
        look = next
        jump(420f)
    }

    /** The key of a friend comes, turns in the keyhole and is used up. The lock springs open, then the app is held out. */
    fun unlock() {
        if (!calm) key = 0f
    }

    private fun turnKey() {
        if (key.isNaN()) return
        val before = key
        key += STEP
        if (before < KEY_THERE && key >= KEY_THERE) squash.speed -= 2.5f
        if (before < KEY_USED && key >= KEY_USED) jump(480f)
        if (key > 2.7f) key = Float.NaN
    }

    /** Takes a pose. Nothing jumps: the springs carry the body over. */
    fun strike(pose: Pose, feeling: Mood, wanted: TailMode) {
        val mode = when {
            wanted != TailMode.Own -> wanted
            pose == Pose.Perch -> TailMode.Hang
            else -> TailMode.Own
        }
        mood = feeling
        asleep = pose == Pose.Sleep
        humming = pose == Pose.KeepWatch
        lying = asleep || humming
        busy = pose == Pose.Hold || pose == Pose.HandOver || pose == Pose.Climb
        shadow = pose != Pose.Perch && pose != Pose.Climb
        hanging = pose == Pose.Climb
        fromRump = mode == TailMode.Hang
        hands = when (pose) {
            Pose.Hold -> Hands.Hug
            Pose.HandOver -> Hands.Offer
            Pose.Climb -> if (feeling == Mood.Joy) Hands.Up else Hands.Rest
            Pose.Wave -> Hands.Wave
            Pose.Perch -> if (feeling == Mood.Strain) Hands.Up else Hands.Rest
            Pose.Sit, Pose.Sleep, Pose.KeepWatch -> Hands.Rest
        }
        if (mode is TailMode.Progress) {
            if (tail !is TailMode.Progress) extend.v = .3f
            bands = mode.bands.toFloat()
            litBands = ceil(unit(mode.fraction) * mode.bands - .001f).toInt()
            tailWidth = 21f
        } else {
            bands = BANDS
            litBands = Int.MAX_VALUE
            tailWidth = 23f
        }
        tail = mode
        scale.to = when (pose) {
            Pose.Climb -> .8f
            // Lying down it is wider than its stage.
            Pose.Sleep, Pose.KeepWatch -> .84f
            else -> 1f
        }
        pin = if (pose == Pose.Climb) Pin(0f, -216f, hook = 13f, damp = .42f) else null
        y.to = if (pose == Pose.Climb) -16f else 0f
    }

    fun place(px: Float, py: Float, s: Float = 1f) {
        x.set(px)
        y.set(py)
        scale.set(s)
        known = false
        freshTail = true
    }

    /** Every spring at its target: a still picture, or the first frame. */
    fun settle() {
        step()
        for (s in springs) s.set(s.to)
        motion.settle()
        known = false
        freshTail = true
        stepTail()
    }

    /** Goes on where [other], the same creature on another stage, is right now. */
    fun adopt(other: Rig) {
        if (other.look !== look) return
        t = other.t
        // The first three are the place on the stage.
        for (i in 3 until springs.size) {
            springs[i].v = other.springs[i].v
            springs[i].speed = other.springs[i].speed
        }
        motion.adopt(other.motion)
        key = other.key
        val k = scale.v / other.scale.v
        for (i in 0 until NODES) {
            nodeX[i] = x.v + (other.nodeX[i] - other.x.v) * k
            nodeY[i] = y.v + (other.nodeY[i] - other.y.v) * k
        }
    }

    fun jump(speed: Float = 420f) {
        if (calm) return
        hopSpeed = speed
        squash.speed += speed * .014f
    }

    fun land(force: Float = 7f) {
        squash.speed -= force
    }

    fun say(seconds: Float) {
        talk = seconds
    }

    /** A finger at stage position ([px], [py]) presses it down. */
    fun poke(px: Float, py: Float, force: Float = 1f) {
        val k = force / look.stiff
        squash.speed -= 3.2f * k
        lean.speed += -(px - x.v) / scale.v / W * 7 * k
        poked = 1.1f
        pupil.speed += 2
    }

    fun hits(px: Float, py: Float): Boolean {
        val lx = (px - x.v) / scale.v
        val ly = (py - y.v) / scale.v + lift
        return abs(lx) < W * .72f && ly < 16 && ly > -H * 1.1f
    }

    /** Rest position to bent position: squash, breath and lift. */
    fun bend(px: Float, py: Float) {
        outX = px / sqrt(squash.v)
        outY = py * squash.v * (1 + breath) - lift
    }

    val pivot: Float get() = if (hanging) -H * .95f else 0f

    /** A picture cannot shear, so it leans by turning. */
    val turn: Float get() = rot.v + lean.v * .22f

    /** Arcs for eyes: somebody touched it. */
    val glad: Boolean get() = poked > .25f

    fun world(px: Float, py: Float) {
        val c = cos(turn)
        val s = sin(turn)
        val qy = py - pivot
        outX = x.v + (px * c - qy * s) * scale.v
        outY = y.v + (px * s + qy * c + pivot) * scale.v
    }

    private fun stand(): Stand {
        val shackle = (tail as? TailMode.Lock)?.open == true
        return when {
            hands == Hands.Offer && !key.isNaN() -> if (key < KEY_USED) Stand.Idle else Stand.Open
            pin != null || tail is TailMode.Progress && !lying || tail == TailMode.Hang && !lying -> when (hands) {
                Hands.Hug -> Stand.BareHug
                Hands.Up, Hands.Wave -> Stand.BareOpen
                else -> Stand.Bare
            }
            lying -> Stand.Sleep
            hands == Hands.Hug -> if (shackle) Stand.HugOpen else if (mood == Mood.Listen) Stand.Listen else Stand.Hug
            hands == Hands.Offer -> Stand.Offer
            hands == Hands.Up -> Stand.Open
            hands == Hands.Wave -> Stand.Wave
            shackle -> Stand.Unlocked
            mood == Mood.Listen -> Stand.Listen
            else -> Stand.Idle
        }
    }

    fun step() {
        t += STEP
        val calmness = if (calm) .35f else 1f
        idle(calmness)
        breath = sin(t * look.breathRate * (if (asleep || humming) .55f else 1f) * TAU * .45f) * look.breath * (if (asleep || humming) 1.8f else 1f) * (if (calm) .5f else 1f)
        blinkAndTalk()
        fly()
        for (s in springs) s.step(calm)
        if (hop > 0) squash.speed *= exp(-STEP * 7)
        if (squash.v < .66f) {
            squash.v = lerp(squash.v, .66f, .35f); squash.speed *= .8f
        } else if (squash.v > 1.4f) {
            squash.v = lerp(squash.v, 1.4f, .35f); squash.speed *= .8f
        }
        lean.v = lean.v.coerceIn(-.55f, .55f)
        shake(calmness)
        turnKey()
        motion.go(stand())
        motion.step(calm)
        stepTail()
    }

    private fun every(period: Float, offset: Float = 0f) = !calm && (t + offset) % period < STEP

    private fun idle(calmness: Float) {
        var sq = 1f
        var ln = 0f
        var rt = 0f
        var gx = 0f
        var gy = 0f
        var ld = look.lid
        var up = 0f
        if (!asleep && !humming && !busy) when (look.manner) {
            Manner.Gentle -> {
                ln = .10f * sin(t * .9f); rt = .045f * sin(t * .9f)
            }
            Manner.Blunt -> {
                gx = .5f * sign(sin(t * .35f))
            }
            Manner.Playful -> {
                if (every(2.1f)) squash.speed -= 5
                if (every(2.1f, 1.94f)) jump(430f)
                rt = .1f * sin(t * 5.5f) * if (t % 2.1f > .9f) 1f else .2f
                ln = .1f * sin(t * 3)
            }
            Manner.Witty -> {
                ln = .2f + .07f * sin(t * .8f); gx = .75f * sign(sin(t * .55f)); gy = -.1f
            }
            Manner.Encouraging -> {
                sq = 1 + .075f * sin(t * 7); rt = .05f * sin(t * 3.5f)
            }
            Manner.Reflective -> {
                up = 14 + 7 * sin(t * 1.1f); gy = -.7f; gx = .35f * sin(t * .4f); rt = .06f * sin(t * .55f)
                ld = .5f + .35f * smooth(.2f, .8f, sin(t * .5f))
            }
            Manner.Skeptical -> {
                val m = smooth(-.3f, .6f, sin(t * .8f))
                ln = .26f * m; gx = if (sin(t * 1.5f) > 0) .85f else -.85f; sq = 1 - .05f * m
            }
            Manner.Concise -> {
                gy = if (t % 3.4f < .22f) .9f else 0f
                if (every(3.4f)) squash.speed -= 2.6f
            }
        }
        when {
            asleep || humming -> ld = 1f
            mood == Mood.Strain -> {
                ld = .42f; sq = 1.04f
            }
            mood == Mood.Joy -> {
                ld = 0f
            }
            mood == Mood.Listen -> {
                ln = ln * .4f + .08f; ld = look.lid * .6f; gy = .2f
            }
            mood == Mood.Wary -> {
                ld = max(look.lid, .5f)
            }
        }
        val beat = floor(t / 1.7f).toInt()
        if (beat != glance) {
            glance = beat
            val still = hash(beat * 3.1f + look.manner.ordinal) < .45f
            glanceX = if (still) 0f else (hash(beat + 9.3f + look.manner.ordinal * 2f) - .5f) * 1.2f
            glanceY = if (still) 0f else (hash(beat + 4.7f + look.manner.ordinal) - .5f) * .7f
        }
        lookX.to = if (gazeX.isNaN()) gx + glanceX * .6f * calmness else gazeX.coerceIn(-1.15f, 1.15f)
        lookY.to = if (gazeY.isNaN()) gy + glanceY * .6f * calmness else gazeY.coerceIn(-1.1f, 1.1f)
        if (poked > 0) poked -= STEP
        lid.to = ld
        pupil.to = if (poked > 0) 1.08f else 1f
        squash.to = if (squashTo.isNaN()) sq else squashTo
        lean.to = (if (leanTo.isNaN()) ln else leanTo) * calmness
        rot.to = (if (rotTo.isNaN()) rt else rotTo) * calmness
        lifted.to = up
    }

    private fun blinkAndTalk() {
        nextBlink -= STEP
        if (nextBlink <= 0) {
            blink = .15f
            nextBlink = if (hash(t + 3) < .18f) .22f else look.blink * (.6f + hash(t) * .9f)
        }
        blink = max(0f, blink - STEP)
        talk = max(0f, talk - STEP)
        if (talk > 0 && !calm) squash.speed += sin(t * 15) * 6 * STEP
    }

    private fun fly() {
        if (hopSpeed != 0f || hop > 0) {
            hop += hopSpeed * STEP
            hopSpeed -= 2300 * STEP
            if (hop <= 0) {
                hop = 0f
                if (hopSpeed < -120) squash.speed += hopSpeed * .012f
                hopSpeed = 0f
            }
        }
        lift = hop + lifted.v
    }

    /** Acceleration of the root shakes the body. */
    private fun shake(calmness: Float) {
        val px = x.v
        val py = y.v - lift * scale.v
        if (!known) {
            known = true
            lastX = px; lastY = py; lastVX = 0f; lastVY = 0f
        }
        val vx = (px - lastX) / STEP
        val vy = (py - lastY) / STEP
        val ax = ((vx - lastVX) / STEP).coerceIn(-9000f, 9000f)
        val ay = ((vy - lastVY) / STEP).coerceIn(-9000f, 9000f)
        lastX = px; lastY = py; lastVX = vx; lastVY = vy
        lean.speed += -ax * .00045f * calmness
        squash.speed += ay.coerceIn(-2600f, 2600f) * -.00036f * calmness
    }

    // ----- the tail -----

    private fun root() = if (fromRump) bend(W * .12f, -H * .16f) else bend(W * .27f, -H * .9f)

    /** The shape the tail wants, [u] from root to tip, in local units. */
    private fun shape(u: Float) {
        if (tail is TailMode.Progress) {
            val a = if (calm) 0f else .42f * sin(t * PI.toFloat()) * u
            val l = H * .72f * extend.v
            bend(0f, -H * .93f)
            outX += sin(a * 1.2f) * l * u
            outY -= cos(a * 1.2f) * l * u
        } else {
            bend(W * .12f, -H * .16f)
            outX += W * .34f * sin(u * 1.7f) + sin(t * 1.5f - u * 2.2f) * 12 * u * u
            outY += u * H * 1.02f - max(0f, u - .8f) * H * .5f
        }
    }

    private fun stepTail() {
        root()
        world(outX, outY)
        val bx = outX
        val by = outY
        val q = pin
        for (i in 0 until NODES) {
            val u = i / (NODES - 1f)
            val tx: Float
            val ty: Float
            val k: Float
            var c: Float
            if (q != null) {
                val end = if (q.hook != 0f) .80f else 1f
                if (u <= end) {
                    val v = u / end
                    val m = sin(v * PI.toFloat())
                    val ex = q.x + q.hook
                    val dx = ex - bx
                    val dy = q.y - by
                    val l = hypot(dx, dy).coerceAtLeast(1f)
                    val wave = q.wave * sin(v * 9 - t * 16) * m
                    tx = lerp(bx, ex, v) - dy / l * wave + q.side * m
                    ty = lerp(by, q.y, v) + q.sag * m + dx / l * wave
                } else {
                    val a = (u - end) / (1 - end) * TAU * .86f
                    tx = q.x + cos(a) * q.hook
                    ty = q.y - sin(a) * q.hook
                }
                k = lerp(7000f, q.k, u.pow(.4f))
                c = 2 * sqrt(k) * q.damp
            } else {
                shape(u)
                world(outX, outY)
                tx = outX
                ty = outY
                val f = u.pow(.38f)
                k = lerp(9000f, 360f, f)
                c = lerp(150f, 17f, f)
            }
            if (i == 0) {
                val free = q == null && tail is TailMode.Progress
                nodeX[0] = if (free) tx else bx
                nodeY[0] = if (free) ty else by
                continue
            }
            if (freshTail) {
                nodeX[i] = tx; nodeY[i] = ty; nodeVX[i] = 0f; nodeVY[i] = 0f
                continue
            }
            if (calm) c = 2 * sqrt(k)
            nodeVX[i] += (k * (tx - nodeX[i]) - c * nodeVX[i]) * STEP
            nodeVY[i] += (k * (ty - nodeY[i]) - c * nodeVY[i]) * STEP
            nodeX[i] += nodeVX[i] * STEP
            nodeY[i] += nodeVY[i] * STEP
        }
        freshTail = false
    }
}
