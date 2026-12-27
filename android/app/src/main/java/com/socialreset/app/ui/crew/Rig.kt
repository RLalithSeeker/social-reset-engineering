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
enum class Pose { Sit, Hold, HandOver, SitOnItem, Sleep, Climb, Wave, Perch }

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
internal const val RING = 28
internal const val NODES = 20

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
 * The body as physics: a soft ring, a whip of a tail and a face, all springs. Everything the outside sets is a target.
 * Origin of the local space is between the feet, up is negative. Allocates nothing while it runs.
 */
internal class Rig(look: KeeperLook, var calm: Boolean = false, start: Float = 0f) {
    var look = look
        private set
    var t = start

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
    val mouth = Spring(0f, 420f, 22f)
    val smile = Spring(.25f, 140f, 16f)
    val handLX = Spring(-look.w * .5f, 240f, 18f)
    val handLY = Spring(-look.h * .2f, 240f, 18f)
    val handRX = Spring(look.w * .5f, 240f, 18f)
    val handRY = Spring(-look.h * .2f, 240f, 18f)
    val open = Spring(0f, 260f, 11f)
    val itemX = Spring(0f, 320f, 22f)
    val itemY = Spring(0f, 320f, 22f)
    val extend = Spring(1f, 200f, 20f)
    private val lifted = Spring(0f, 60f, 12f)
    /** Height of what it sits on. */
    val raised = Spring(0f, 380f, 25f)
    private val springs = arrayOf(
        x, y, scale, rot, squash, lean, lookX, lookY, lid, pupil, mouth, smile, handLX, handLY, handRX, handRY, open, itemX, itemY, extend, lifted, raised,
    )

    val ringX = FloatArray(RING)
    val ringY = FloatArray(RING)
    private val ringVX = FloatArray(RING)
    private val ringVY = FloatArray(RING)
    private val forceX = FloatArray(RING)
    private val forceY = FloatArray(RING)
    val restX = FloatArray(RING)
    val restY = FloatArray(RING)

    val nodeX = FloatArray(NODES)
    val nodeY = FloatArray(NODES)
    private val nodeVX = FloatArray(NODES)
    private val nodeVY = FloatArray(NODES)

    /** Results of [bend], [world] and [tailAt]. */
    var outX = 0f
        private set
    var outY = 0f
        private set

    var hands = look.hands
    var bearing: Bearing? = look.bearing
    var tail: TailMode = TailMode.Own
    var pin: Pin? = null
    var bands = look.bands.toFloat()
    /** Bands from this one on are dark. */
    var litBands = Int.MAX_VALUE
    var tailWidth = 23f
    var mood = Mood.Calm
    var asleep = false
    var humming = false
    var dangling = false
    var walking = false
    /** Swings from its head instead of standing on its feet. */
    var hanging = false
    var busy = false
    var fromRump = false
    var shadow = true
    /** The one size this body fits its stage with. */
    var fits = 1f
        private set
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
    var footTap = 0f
        private set
    /** Set to be told about a landing after [jump]. */
    var onLand: (() -> Unit)? = null

    private var nextBlink = 1.5f + hash(start + look.w) * 2
    private var glance = -1
    private var glanceX = 0f
    private var glanceY = 0f
    private var talk = 0f
    private var poked = 0f
    private var pokes = 0
    private var hop = 0f
    private var hopSpeed = 0f
    private var known = false
    private var lastX = 0f
    private var lastY = 0f
    private var lastVX = 0f
    private var lastVY = 0f
    private var freshTail = true

    init {
        outline()
    }

    /** Another body slips into the same motion. */
    fun become(next: KeeperLook) {
        if (next === look) return
        look = next
        outline()
        hands = next.hands
        bearing = next.bearing
        bands = next.bands.toFloat()
        jump(420f)
    }

    private fun outline() {
        val tall = when (look.bearing) {
            Bearing.Hook -> 1.45f
            Bearing.Wag -> 1.9f
            Bearing.Flag -> 1.68f
            else -> 1.5f
        }
        fits = min(1f, 222 / (look.h * tall))
        for (i in 0 until RING) {
            val a = -TAU / 4 + i / RING.toFloat() * TAU
            val c = cos(a)
            val s = sin(a)
            val n = 2 / if (s > 0) max(look.round, 3.4f) else look.round
            val py = sign(s) * abs(s).pow(n) * look.h / 2
            restX[i] = sign(c) * abs(c).pow(n) * look.w / 2 * (1 + look.taper * (py / look.h) * 1.6f)
            restY[i] = py - look.h / 2
        }
    }

    /** Takes a pose. Nothing jumps: the springs carry the body over. */
    fun strike(pose: Pose, feeling: Mood, wanted: TailMode) {
        val mode = when {
            wanted != TailMode.Own -> wanted
            pose == Pose.Perch -> TailMode.Hang
            pose == Pose.Hold || pose == Pose.SitOnItem -> TailMode.Lock()
            pose == Pose.HandOver -> TailMode.Lock(open = true)
            else -> TailMode.Own
        }
        mood = feeling
        asleep = pose == Pose.Sleep
        humming = pose == Pose.SitOnItem && feeling == Mood.Calm
        busy = pose == Pose.Hold || pose == Pose.HandOver || pose == Pose.SitOnItem || pose == Pose.Climb
        dangling = pose == Pose.Perch || pose == Pose.Climb
        shadow = !dangling
        hanging = pose == Pose.Climb
        fromRump = mode == TailMode.Hang
        hands = when (pose) {
            Pose.Sit -> look.hands
            Pose.Hold -> Hands.Hug
            Pose.HandOver -> Hands.Hold
            Pose.SitOnItem, Pose.Sleep -> Hands.Lap
            Pose.Climb -> if (feeling == Mood.Joy) Hands.Up else Hands.Hang
            Pose.Wave -> Hands.Wave
            Pose.Perch -> if (feeling == Mood.Strain) Hands.Up else Hands.Sit
        }
        bearing = if (pose == Pose.Wave && look.bearing == Bearing.Arch) Bearing.Flag else look.bearing
        val shut = mode is TailMode.Lock && !mode.open || mode == TailMode.Own
        if (shut) open.tune(420f, 17f) else open.tune(260f, 11f)
        open.to = if (shut) 0f else 1f
        if (mode is TailMode.Progress) {
            if (tail !is TailMode.Progress) extend.v = .3f
            bands = mode.bands.toFloat()
            litBands = ceil(unit(mode.fraction) * mode.bands - .001f).toInt()
            tailWidth = 21f
        } else {
            bands = look.bands.toFloat()
            litBands = Int.MAX_VALUE
            tailWidth = 23f
        }
        tail = mode
        val seat = if (pose == Pose.SitOnItem) 40f else 0f
        if (seat != raised.to) {
            raised.to = seat
            if (seat > 0) jump(420f)
        }
        // The open shackle and the tail that counts stand higher than the shut one: the whole creature stays on its stage.
        val room = when {
            mode is TailMode.Lock && mode.open -> .88f
            mode is TailMode.Progress && pose == Pose.Hold -> .78f
            else -> 1f
        }
        scale.to = fits * room * when (pose) {
            Pose.SitOnItem -> .84f
            Pose.Climb -> .8f
            // A shackle that waves stands straight up.
            Pose.Wave -> if (look.bearing == Bearing.Arch) .86f else 1f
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
        ringX.fill(0f); ringY.fill(0f); ringVX.fill(0f); ringVY.fill(0f)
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

    /** A finger at stage position ([px], [py]) presses the felt in. */
    fun poke(px: Float, py: Float, force: Float = 1f) {
        val k = force / look.stiff
        val lx = (px - x.v) / scale.v
        val ly = (py - y.v) / scale.v
        for (i in 0 until RING) {
            val dx = restX[i] - lx
            val dy = restY[i] - ly
            val q = exp(-(dx * dx + dy * dy) / 2600)
            val cx = -restX[i]
            val cy = -look.h / 2 - restY[i]
            val l = hypot(cx, cy).coerceAtLeast(1f)
            ringVX[i] += cx / l * 620 * q * k
            ringVY[i] += cy / l * 620 * q * k
        }
        squash.speed -= 3.2f * k
        lean.speed += -lx / look.w * 7 * k
        poked = 1.1f
        pokes++
        pupil.speed += 6
    }

    fun hits(px: Float, py: Float): Boolean {
        val lx = (px - x.v) / scale.v
        val ly = (py - y.v) / scale.v + lift
        return abs(lx) < look.w * .58f && ly < 16 && ly > -look.h * 1.1f
    }

    /** Rest position to bent position: squash, breath, lean and lift. */
    fun bend(px: Float, py: Float) {
        val v = (-py / look.h).coerceIn(-.1f, 1.4f)
        val sq = squash.v
        val sx = 1 / sqrt(sq) * (1 + breath * .7f * sin(unit(v) * PI.toFloat()))
        outX = px * sx + lean.v * look.h * .5f * max(0f, v).pow(1.6f)
        outY = py * sq * (1 + breath) - lift
    }

    val pivot: Float get() = if (hanging) -look.h * .95f else 0f

    fun world(px: Float, py: Float) {
        val c = cos(rot.v)
        val s = sin(rot.v)
        val qy = py - pivot
        outX = x.v + (px * c - qy * s) * scale.v
        outY = y.v + (px * s + qy * c + pivot) * scale.v
    }

    /** Where the held thing sits, bent, without the pull on it. */
    val itemRestY: Float get() = -look.h * .15f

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
        jelly(calmness)
        aimHands()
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
        var sm = .25f
        var up = 0f
        footTap = 0f
        if (!asleep && !humming && !busy) when (look.manner) {
            Manner.Gentle -> {
                ln = .10f * sin(t * .9f); rt = .045f * sin(t * .9f); sm = .45f
            }
            Manner.Blunt -> {
                sm = -.35f
                footTap = if (sin(t * .7f) > .1f) max(0f, sin(t * 5.2f)) else 0f
            }
            Manner.Playful -> {
                if (every(2.1f)) squash.speed -= 5
                if (every(2.1f, 1.94f)) jump(430f)
                rt = .1f * sin(t * 5.5f) * if (t % 2.1f > .9f) 1f else .2f
                sm = 1f; ln = .1f * sin(t * 3)
            }
            Manner.Witty -> {
                ln = .2f + .07f * sin(t * .8f); gx = .75f * sign(sin(t * .55f)); sm = .6f; gy = -.1f
            }
            Manner.Encouraging -> {
                sq = 1 + .075f * sin(t * 7); sm = 1f; rt = .05f * sin(t * 3.5f)
            }
            Manner.Reflective -> {
                up = 14 + 7 * sin(t * 1.1f); gy = -.7f; gx = .35f * sin(t * .4f); rt = .06f * sin(t * .55f)
                ld = .5f + .35f * smooth(.2f, .8f, sin(t * .5f)); sm = .2f
            }
            Manner.Skeptical -> {
                val m = smooth(-.3f, .6f, sin(t * .8f))
                ln = .26f * m; gx = if (sin(t * 1.5f) > 0) .85f else -.85f; sm = -.5f; sq = 1 - .05f * m
            }
            Manner.Concise -> {
                gy = if (t % 3.4f < .22f) .9f else 0f
                if (every(3.4f)) squash.speed -= 2.6f
                sm = 0f
            }
        }
        when {
            humming -> {
                ln = .13f * sin(t * 2.4f); rt = .05f * sin(t * 2.4f); ld = 1f; sm = .8f; sq = .93f + .025f * sin(t * 4.8f)
            }
            asleep -> {
                ld = 1f; sm = .2f; sq = .9f
            }
            mood == Mood.Strain -> {
                ld = .42f; sm = -.7f; sq = 1.04f
            }
            mood == Mood.Joy -> {
                ld = 0f; sm = 1.2f
            }
            mood == Mood.Listen -> {
                ln = ln * .4f + .08f; ld = look.lid * .6f; gy = .2f
            }
            mood == Mood.Wary -> {
                ld = max(look.lid, .5f); sm = -.5f
            }
        }
        val beat = floor(t / 1.7f).toInt()
        if (beat != glance) {
            glance = beat
            val still = hash(beat * 3.1f + look.w) < .45f
            glanceX = if (still) 0f else (hash(beat + 9.3f + look.h) - .5f) * 1.2f
            glanceY = if (still) 0f else (hash(beat + 4.7f + look.w) - .5f) * .7f
        }
        lookX.to = if (gazeX.isNaN()) gx + glanceX * .6f * calmness else gazeX.coerceIn(-1.15f, 1.15f)
        lookY.to = if (gazeY.isNaN()) gy + glanceY * .6f * calmness else gazeY.coerceIn(-1.1f, 1.1f)
        if (poked > 0) {
            poked -= STEP
            val cross = pokes % 4 == 3
            ld = if (cross) .6f else if (poked > .7f) 0f else ld
            sm = if (cross) -.6f else 1f
        }
        lid.to = ld
        smile.to = sm
        pupil.to = if (poked > 0) 1.18f else 1f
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
        mouth.to = if (talk > 0) .2f + .8f * abs(sin(t * 15) * sin(t * 6.1f + 1)) else if (poked > .6f) .7f else 0f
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
                onLand?.invoke()
            }
        }
        lift = hop + lifted.v + raised.v
    }

    /** Acceleration of the root shakes the felt. */
    private fun jelly(calmness: Float) {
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
        val k = 330 * look.stiff
        val c = 15 * sqrt(look.stiff)
        for (i in 0 until RING) {
            val a = (i + RING - 1) % RING
            val b = (i + 1) % RING
            val up = .5f - .5f * sin(-TAU / 4 + i / RING.toFloat() * TAU)
            forceX[i] = -k * ringX[i] - c * ringVX[i] + 520 * (ringX[a] + ringX[b] - 2 * ringX[i]) - ax * .10f * up * calmness
            forceY[i] = -k * ringY[i] - c * ringVY[i] + 520 * (ringY[a] + ringY[b] - 2 * ringY[i]) - ay * .07f * up * calmness
        }
        for (i in 0 until RING) {
            ringVX[i] += forceX[i] * STEP
            ringVY[i] += forceY[i] * STEP
            ringX[i] = (ringX[i] + ringVX[i] * STEP).coerceIn(-40f, 40f)
            ringY[i] = (ringY[i] + ringVY[i] * STEP).coerceIn(-40f, 40f)
        }
    }

    private fun reach(lx: Float, ly: Float, rx: Float, ry: Float) {
        handLX.to = lx; handLY.to = ly; handRX.to = rx; handRY.to = ry
    }

    private fun aimHands() {
        val w = look.w
        val h = look.h
        val ix = itemX.v
        val iy = itemRestY + itemY.v
        val s = if (calm) 0f else sin(t * 7)
        when (hands) {
            Hands.Hold -> reach(-29 + ix, iy + 2, 29 + ix, iy + 2)
            Hands.Hug -> reach(-22 + ix, iy + 4, 22 + ix, iy - 4)
            Hands.Up -> reach(-w * .62f, -h * (1 + .09f * s), w * .62f, -h * (1 - .09f * s))
            Hands.Pump -> {
                val p = if (calm) 0f else sin(t * 3.5f)
                reach(-w * .6f, -h * (.72f + .34f * p), w * .6f, -h * (.72f - .34f * p))
            }
            Hands.Wave -> reach(-w * .52f, -h * .2f, w * (.62f + if (calm) 0f else .08f * sin(t * 11)), -h * 1.02f)
            Hands.Cover -> reach(-look.gap * .9f, -h * look.eyeAt, look.gap * .9f, -h * look.eyeAt)
            Hands.Lap -> reach(-24f, -h * .13f, 24f, -h * .13f)
            Hands.Cross -> reach(17f, -h * .27f, -17f, -h * .23f)
            Hands.Hang -> reach(-w * .58f, -h * .12f + 4 * sin(t * 2), w * .58f, -h * .12f + 4 * sin(t * 2 + 1))
            Hands.Sit -> reach(-w * .50f, -h * .10f, w * .50f, -h * .10f)
            Hands.Grab -> reach(-16f, -h * .02f + 5 * sin(t * 9), 22f, -h * .02f - 5 * sin(t * 9))
            Hands.Rest -> when (look.manner) {
                Manner.Reflective -> reach(-20f, -h * .16f, 20f, -h * .16f)
                Manner.Skeptical -> reach(14f, -h * .25f, -14f, -h * .20f)
                Manner.Witty -> reach(-w * .5f, -h * .24f, w * .34f, -h * .40f)
                Manner.Concise -> reach(-w * .5f, -h * .24f, w * .5f, -h * .24f)
                else -> reach(-w * .53f, -h * .2f, w * .53f, -h * .2f)
            }
        }
    }

    // ----- the tail -----

    private fun root() = if (fromRump) bend(look.w * .12f, -look.h * .16f) else bend(look.w * .27f, -look.h * .9f)

    /** The shape the tail wants, [u] from root to tip, in local units. */
    private fun shape(u: Float) {
        val w = look.w
        val h = look.h
        val r = w * .27f
        val top = -h * .93f
        when (val mode = tail) {
            TailMode.Hang -> {
                bend(w * .12f, -h * .16f)
                outX += w * .34f * sin(u * 1.7f) + sin(t * 1.5f - u * 2.2f) * 12 * u * u
                outY += u * h * 1.02f - max(0f, u - .8f) * h * .5f
            }
            is TailMode.Progress -> {
                val a = if (calm) 0f else .42f * sin(t * PI.toFloat()) * u
                val l = h * .80f * extend.v
                bend(0f, top)
                outX += sin(a * 1.2f) * l * u
                outY -= cos(a * 1.2f) * l * u
            }
            is TailMode.Lock -> arch(u, r, top)
            TailMode.Own -> own(u, r, top)
        }
    }

    private fun arch(u: Float, r: Float, top: Float) {
        val h = look.h
        val boxy = look.manner == Manner.Blunt
        val leg = h * if (boxy) .17f else .24f
        val arc = PI.toFloat() * r
        val d = u * (leg * 2.5f + arc)
        var px: Float
        var py: Float
        if (d < leg) {
            px = r; py = -d
        } else if (d < leg + arc) {
            if (boxy) {
                val m = (d - leg) / arc
                px = lerp(r, -r, smooth(.12f, .88f, m)); py = -leg - r * .62f * (1 - abs(2 * m - 1).pow(5))
            } else {
                val a = (d - leg) / r
                px = cos(a) * r; py = -leg - sin(a) * r
            }
        } else {
            px = -r; py = -leg + (d - leg - arc)
        }
        val o = open.v
        val c = cos(o * .62f)
        val s = sin(o * .62f)
        px -= r
        val qx = px * c - py * s
        val qy = px * s + py * c
        bend(0f, top)
        outX += qx + r - o * u * u * u * 16 + sin(t * 1.3f * look.tailSpeed - u * 3) * 6 * look.tailSpeed * u * (1 - u)
        outY += qy - o * 30 * smooth(0f, .3f, u) - o * u * u * 10
    }

    private fun own(u: Float, r: Float, top: Float) {
        val w = look.w
        val h = look.h
        val pi = PI.toFloat()
        when (bearing) {
            Bearing.Arch, null -> arch(u, r, top)
            Bearing.Wag -> {
                bend(r, top)
                outX += sin(u * 2.2f + sin(t * 5 * look.tailSpeed) * .5f) * h * .95f * .42f * u
                outY += -u * h * .95f + 8 * cos(t * 7) * u
            }
            Bearing.Hook -> {
                val big = h * .2f
                bend(0f, top)
                if (u < .3f) outY -= u / .3f * h * .22f
                else {
                    val a = (u - .3f) / .7f * TAU * .78f
                    outX += sin(a) * big
                    outY += -h * .22f - big + cos(a) * big
                }
                outX += sin(t * 1.2f - u * 2) * 4 * u
            }
            Bearing.Flag -> {
                bend(r, top)
                outX += u * h * .30f + sin(t * 8 - u * 5) * 16 * u
                outY -= u * h * .72f
            }
            Bearing.Halo -> {
                val a = u * TAU * 1.02f + t * .7f
                bend(0f, -h * 1.2f)
                outX += cos(a) * w * .38f
                outY += sin(a) * w * .38f * .32f
            }
            Bearing.Tap -> {
                bend(r, top)
                outX += sin(u * 3.4f) * h * .38f + u * 14
                outY += -sin(u * pi * .8f) * h * .55f - max(0f, sin(t * 6)) * 9 * u
            }
            Bearing.Stub -> {
                bend(0f, top)
                outX += sin(t * 2) * 3 * u
                outY -= u * h * .34f
            }
        }
    }

    private val rootless: Boolean
        get() = tail is TailMode.Progress || tail == TailMode.Own && (bearing == Bearing.Halo || bearing == Bearing.Stub || bearing == Bearing.Hook)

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
                val free = q == null && rootless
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
