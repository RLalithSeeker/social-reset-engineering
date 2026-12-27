package com.socialreset.app.ui.crew

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.socialreset.app.ui.kit.BarIcons
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.reducedMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/** The outline of a padlock, laid out as [count] stars in walking order. x and y alternate. */
internal fun lockStars(count: Int, scale: Float): FloatArray {
    val outline = ArrayList<Offset>()
    for (i in 0..10) outline += Offset(60f, -120f - i * 7)
    for (i in 1 until 20) {
        val a = i / 20f * PI.toFloat()
        outline += Offset(cos(a) * 60, -190 - sin(a) * 66)
    }
    for (i in 0..10) outline += Offset(-60f, -190f + i * 7)
    val body = floatArrayOf(
        -60f, -120f, -98f, -116f, -112f, -84f, -112f, 0f, -108f, 58f, -84f, 84f, 0f, 88f, 84f, 84f, 108f, 58f, 112f, 0f, 112f, -84f, 98f, -116f, 60f, -120f,
    )
    for (i in 0 until body.size / 2 - 1) for (j in 1..8) {
        outline += Offset(lerp(body[2 * i], body[2 * i + 2], j / 8f), lerp(body[2 * i + 1], body[2 * i + 3], j / 8f))
    }
    val run = FloatArray(outline.size)
    for (i in 1 until outline.size) run[i] = run[i - 1] + (outline[i] - outline[i - 1]).getDistance()
    val stars = FloatArray(2 * count)
    for (k in 0 until count) {
        val at = run.last() * k / count
        var i = 1
        while (run[i] < at) i++
        val f = (at - run[i - 1]) / (run[i] - run[i - 1]).coerceAtLeast(.001f)
        // A little off the line, so it looks like a sky and not like a chart.
        val stray = if (k > 0) 18 else 0
        stars[2 * k] = lerp(outline[i - 1].x, outline[i].x, f) * scale + (hash(k.toFloat()) - .5f) * stray
        stars[2 * k + 1] = lerp(outline[i - 1].y, outline[i].y, f) * scale + (hash(k + 99f) - .5f) * stray
    }
    return stars
}

/** Three colours from top to bottom for each point of the way up. */
private val SkyAt = floatArrayOf(0f, .14f, .30f, .40f, .60f, .64f, .82f, 1f)
private val SkyColors = longArrayOf(
    0xFF8FD3D6, 0xFFD8F0E6, 0xFFFFE9B8,
    0xFFA9DDD8, 0xFFFFF0CF, 0xFFFFD98C,
    0xFF6FB9BF, 0xFFFFDFA6, 0xFFFFB85E,
    0xFF14606B, 0xFF6FA79E, 0xFFFFB48A,
    0xFF0C4C58, 0xFF2B7C82, 0xFFF2A188,
    // The ground goes dark quickly: words on a half-dark sky can be read in neither colour.
    0xFF0A424E, 0xFF1F6C76, 0xFF2B6A6D,
    0xFF062E39, 0xFF0F5560, 0xFF2E6C6E,
    0xFF03181F, 0xFF073540, 0xFF0F5A62,
)

/** The words of a running session end about here. */
private const val WORDS = 216f

/** From the lower edge up to the first of the buttons, with the fade above it. */
private const val HANDS = 280f

/** From here on the top of the sky is dark enough for light text. */
private const val DUSK = .355f

/** The lower edge of the sky stays bright much longer than its top. Halfway through its short dusk in [SkyAt]. */
private const val DARK_GROUND = .62f

/** What the buttons at the lower edge of [FocusClimb] lie on. */
val LocalClimbGround = compositionLocalOf { Field.Day }

/** From day to space, one star a minute. The stars it leaves lit draw the lock. */
@Composable
fun FocusClimb(
    minutesDone: Float,
    minutesTotal: Int,
    look: KeeperLook,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
    done: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val share = if (done) 1f else unit(minutesDone / minutesTotal.coerceAtLeast(1))
    // A pause turns the light down, so the words turn light.
    val dimmed = paused && !done
    val night = share > DUSK || dimmed
    CompositionLocalProvider(
        LocalField provides if (night) Field.Night else Field.Day,
        LocalClimbGround provides if (share > DARK_GROUND || dimmed) Field.Night else Field.Day,
    ) {
        BarIcons(night)
        val body = rememberBody(look, night)
        val calm = reducedMotion()
        val haptics = rememberHaptics()
        val climb = remember(minutesTotal, look) { Climb(look, minutesTotal.coerceIn(1, 240), calm) }
        SideEffect {
            climb.minute = minutesDone.toInt().coerceIn(0, climb.count - 1)
            climb.share = share
            climb.paused = paused
            if (done) climb.finish()
        }
        LaunchedEffect(climb, minutesDone.toInt(), done) { if (minutesDone >= 1 || done) haptics.play(if (done) Feel.Success else Feel.Clack) }
        // The sky is its own picture on the GPU. It is painted again when the camera moves, and else only for its slow clouds.
        val sky = remember { mutableIntStateOf(0) }
        val frame = rememberTicker(minutesDone.toInt(), paused, done) {
            climb.step()
            if (climb.wantsSky()) sky.intValue++
        }
        Box(modifier) {
            Canvas(Modifier.matchParentSize().clearAndSetSemantics { }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                sky.intValue
                climb.resize(size, density)
                native { climb.drawSky(this) }
                drawRect(GrainBrush)
            }
            Canvas(Modifier.matchParentSize().clearAndSetSemantics { }.graphicsLayer { }) {
                frame.longValue
                climb.resize(size, density)
                native { climb.draw(this, body) }
            }
            content()
        }
    }
}

/** The world of a session. Stars live in world units, the camera follows the Keeper. */
private class Climb(look: KeeperLook, val count: Int, private val calm: Boolean) {
    private val scale = max(2.4f, count * 215 / 1160f)
    private val stars = lockStars(count, scale)
    private val rig = Rig(look, calm, .7f)
    private val painter = Painter()
    private val camX = Spring(0f, 30f, 11f)
    private val camY = Spring(0f, 30f, 11f)
    private val zoom = Spring(1f, 26f, 10.2f)
    private val glow = Spring(1f, 240f, 9f)
    private val dim = Spring(0f, 60f, 15f)
    private val pin = Pin(0f, 0f, hook = 16f, k = 2400f, damp = .42f)
    private val path = Path()
    private val star = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val sky = Sky()
    private val skyPaint = Paint()
    private var skyFor = -1f
    private val gold = Hue.gold.toArgb()
    private val bright = Hue.goldHi.toArgb()
    private val amber = Hue.goldLo.toArgb()
    private val cream = Hue.cream.toArgb()
    private val teal = Hue.teal.toArgb()
    private val nightColor = Hue.night.toArgb()
    private val halo = RadialGradient(0f, 0f, 1f, fade(bright, .42f), fade(bright, 0f), Shader.TileMode.CLAMP)
    private val lit = LinearGradient(0f, -1f, 0f, 1f, bright, gold, Shader.TileMode.CLAMP)

    var minute = 0
    var share = 0f
    var paused = false
    private var at = -1
    private var swing = 0f
    private var t = 0f
    private var finished = -1f
    private var w = 412f
    private var h = 800f
    private var px = 1f

    init {
        star.star(1f)
        rig.strike(Pose.Climb, Mood.Calm, TailMode.Own)
        rig.pin = pin
        rig.x.tune(105f, 11f)
        rig.y.tune(105f, 11f)
    }

    fun resize(size: Size, density: Float) {
        w = size.width / density
        h = size.height / density
        px = density
        if (at < 0) enter()
    }

    /** Joining a running session: no replay of the minutes before. */
    private fun enter() {
        at = minute
        camX.set(starX(at))
        camY.set(starY(at) + 140)
        rig.scale.set(.84f)
        aim(0f)
        rig.place(rig.x.to, rig.y.to, .84f)
        rig.settle()
        glow.speed = 9f
        if (finished >= 0) release() else if (!calm) rig.y.v += 260
    }

    fun finish() {
        if (finished >= 0) return
        finished = 0f
        if (at >= 0) release()
    }

    /** Lets go of the stars and comes down to stand under the drawing. */
    private fun release() {
        rig.pin = null
        rig.hanging = false
        rig.dangling = false
        rig.asleep = false
        rig.rotTo = Float.NaN
        rig.leanTo = Float.NaN
        rig.squashTo = Float.NaN
        rig.gazeX = 0f
        rig.gazeY = -1f
        rig.hands = Hands.Up
        rig.bearing = Bearing.Flag
        rig.mood = Mood.Joy
        rig.x.tune(60f, 11f)
        rig.y.tune(60f, 11f)
    }

    private fun starX(i: Int) = stars[2 * i]
    private fun starY(i: Int) = stars[2 * i + 1]
    private fun screenX(x: Float) = w / 2 + (x - camX.v) * zoom.v
    private fun screenY(y: Float) = h * .42f + (y - camY.v) * zoom.v

    fun step() {
        if (at < 0) return
        t += STEP
        glow.step(calm)
        dim.to = if (paused && finished < 0) 1f else 0f
        dim.step(calm)
        if (finished >= 0) {
            finished += STEP
            camX.to = 0f
            // Under the words, over the Keeper, and both of them over the buttons.
            zoom.to = min(w * .82f / (232 * scale), h * .30f / (350 * scale))
            camY.to = -84 * scale - h * .03f / zoom.to
            rig.scale.to = .58f
            rig.x.to = w / 2
            rig.y.to = h * .725f
            if (finished > 1.6f && finished - STEP <= 1.6f) rig.jump(520f)
        } else {
            // Behind by many minutes after the screen was off: go there without swinging through all of them.
            if (minute - at > 2) at = minute - 1
            if (minute > at) {
                swing += STEP / 1.35f
                if (swing >= 1) {
                    swing = 0f
                    at++
                    glow.speed = 9f
                    rig.squash.speed += 2
                }
            }
            aim(swing)
        }
        camX.step(true)
        camY.step(true)
        zoom.step(true)
        rig.step()
    }

    /** [q] 0..1: the way from this star to the next one. Back swing, swing through, throw the tail, pull up. */
    private fun aim(q: Float) {
        val next = min(count - 1, at + 1)
        val ax = starX(at)
        val ay = starY(at)
        val bx = starX(next)
        val by = starY(next)
        val way = if (abs(bx - ax) > 30) sign(bx - ax) else if (at % 2 == 1) 1f else -1f
        val rope = 175f
        val rising = q >= .68f
        val angle = when {
            q <= 0 || rising -> (if (calm) .03f else .15f) * sin(t * 1.7f)
            q < .4f -> -way * .5f * sin(q / .4f * PI.toFloat() / 2)
            else -> way * lerp(-.5f, .72f, smooth(0f, 1f, (q - .4f) / .28f))
        }
        var hx = ax + sin(angle) * rope
        var hy = ay + cos(angle) * rope
        var sx = ax
        var sy = ay
        pin.hook = 16f
        if (rising) {
            val u = (q - .68f) / .32f
            val e = easeOut(u)
            sx = lerp(ax, bx, e)
            sy = lerp(ay, by, e) - sin(u * PI.toFloat()) * 40
            pin.hook = lerp(5f, 16f, u)
            hx = lerp(ax + sin(.72f) * way * rope, bx, e)
            hy = lerp(ay + cos(.72f) * rope, by + rope, e)
        }
        camX.to = lerp(ax, bx, q) + if (q > 0 && !rising) (hx - ax) * .45f else 0f
        camY.to = lerp(ay, by, q) + 140
        rig.x.to = screenX(hx)
        rig.y.to = screenY(hy) + rig.look.h * .72f
        pin.x = screenX(sx)
        pin.y = screenY(sy)
        pin.k = if (rising) 1500f else 2400f
        rig.rotTo = if (calm) 0f else (-(rig.x.v - pin.x) * .0032f).coerceIn(-.6f, .6f)
        rig.leanTo = 0f
        rig.squashTo = if (q > 0) 1.12f else 1.07f
        rig.asleep = paused
        rig.mood = if (q > .4f) Mood.Joy else Mood.Calm
        rig.hands = if (!paused && q > .4f) Hands.Up else Hands.Hang
        rig.gazeX = if (q > 0) sign(bx - ax) * .8f else Float.NaN
        rig.gazeY = if (q > 0) -.9f else Float.NaN
    }

    private var sinceSky = 0

    /** True when the sky has to be painted again: each step while the camera moves, about 15 times a second when it rests. */
    fun wantsSky(): Boolean {
        val moves = abs(camX.speed) + abs(camY.speed) > 3 || abs(zoom.speed) > .002f || finished in 0f..2f
        if (!moves && ++sinceSky < 8) return false
        sinceSky = 0
        return true
    }

    fun drawSky(canvas: Canvas) {
        canvas.scale(px, px)
        paintSky(canvas)
        val dark = smooth(.42f, .8f, share)
        light(canvas, dark)
        for (sheet in 0..1) {
            val near = if (sheet == 0) .10f else .24f
            for (i in 0 until if (sheet == 0) 40 else 22) {
                val x = wrap(hash(i + sheet * 9f) * w - camX.v * near * zoom.v, w + 20) - 10
                val y = wrap(hash(i * 1.7f + sheet * 5) * h - camY.v * near * zoom.v, h + 20) - 10
                fill.color = fade(cream, (.10f + .8f * dark) * (.55f + .45f * sin(t * 1.5f + i)))
                canvas.drawCircle(x, y, (if (sheet == 0) 1.1f else 1.8f) * (.6f + hash(i.toFloat()) * .6f), fill)
            }
        }
        val clouds = 1 - smooth(.24f, .42f, share)
        if (clouds > .02f) sky.clouds(canvas, w, h, t, 4, clouds, camX.v, camY.v)
    }

    fun draw(canvas: Canvas, body: Body?) {
        canvas.scale(px, px)
        world(canvas, smooth(.42f, .8f, share))
        if (dim.v > .01f) {
            fill.color = fade(nightColor, .72f * dim.v)
            canvas.drawRect(0f, 0f, w, h, fill)
        }
        if (finished < 0) bigStar(canvas, pin.x, pin.y, 20 * glow.v)
        body?.let { painter.draw(canvas, rig, it) }
    }

    /** Sun by day, moon by night. */
    private fun light(canvas: Canvas, dark: Float) {
        val away = if (finished >= 0) easeOut(finished / 1.4f) else 0f
        val x = w * .77f + 90 * away
        val y = h * .29f - 165 * away
        fill.shader = null
        fill.color = fade(bright, .12f)
        canvas.drawCircle(x, y, 108f, fill)
        canvas.drawCircle(x, y, 80f, fill)
        fill.color = mix(0xFFFFF6DC.toInt(), bright, .3f + .5f * dark)
        canvas.drawCircle(x, y, 54f, fill)
        if (dark > .02f) {
            fill.color = fade(amber, .30f * dark)
            canvas.drawCircle(x - 17, y + 9, 10f, fill)
            canvas.drawCircle(x + 18, y - 13, 6.5f, fill)
            canvas.drawCircle(x + 9, y + 23, 4.5f, fill)
        }
    }

    private fun wrap(v: Float, m: Float) = ((v % m) + m) % m

    private fun paintSky(canvas: Canvas) {
        if (abs(skyFor - share) > .003f) {
            skyFor = share
            var i = 0
            while (i < SkyAt.size - 2 && share > SkyAt[i + 1]) i++
            val u = unit((share - SkyAt[i]) / (SkyAt[i + 1] - SkyAt[i]))
            val colors = IntArray(3) { mix(SkyColors[3 * i + it].toInt(), SkyColors[3 * i + 3 + it].toInt(), u) }
            skyPaint.shader = LinearGradient(0f, 0f, 0f, h, colors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, skyPaint)
    }

    private val threads = arrayOfNulls<Pair<Int, Shader>>(2)

    /** [color] that goes out where the words and the buttons begin. While the drawing is shown there is nothing to spare. */
    private fun under(color: Int): Shader {
        val key = if (finished >= 0) color + 1 else color
        threads.firstOrNull { it?.first == key }?.let { return it.second }
        val out = if (finished >= 0) color else fade(color, 0f)
        val made = LinearGradient(
            0f, 0f, 0f, h, intArrayOf(out, color, color, out),
            floatArrayOf((WORDS - 40) / h, (WORDS + 10) / h, (h - HANDS) / h, (h - HANDS + 50) / h), Shader.TileMode.CLAMP,
        )
        threads[0] = threads[1]
        threads[1] = key to made
        return made
    }

    private fun world(canvas: Canvas, dark: Float) {
        val last = if (finished >= 0) count - 1 else at
        val small = if (finished >= 0) lerp(1f, .6f, easeOut(finished / 1.5f)) else 1f
        if (last > 0) {
            path.rewind()
            path.moveTo(screenX(starX(0)), screenY(starY(0)))
            for (i in 1..last) path.lineTo(screenX(starX(i)), screenY(starY(i)))
            if (finished > .7f) path.close()
            // The shader has the colour; the paint must not take any of it away.
            line.color = -1
            line.shader = under(fade(bright, .25f * dark))
            line.strokeWidth = 10 * small
            if (dark > .01f) canvas.drawPath(path, line)
            // By day a pale line would drown in the sky: it is dark first and turns to light with the dusk.
            line.shader = under(mix(teal, bright, smooth(.1f, .5f, dark)))
            line.strokeWidth = 3f
            canvas.drawPath(path, line)
            line.shader = null
        }
        for (i in 0 until count) {
            val x = screenX(starX(i))
            val y = screenY(starY(i))
            if (x < -50 || x > w + 50 || y < -50 || y > h + 50) continue
            // Behind the words and the buttons there is only sky.
            val seen = if (finished >= 0) 1f else smooth(WORDS - 40, WORDS + 10, y) * (1 - smooth(h - HANDS, h - HANDS + 50, y))
            if (seen <= .02f) continue
            val on = i <= last
            val r = (if (on) 16 else 11) * small * (1 + if (calm) 0f else .06f * sin(t * 2.4f + i))
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(r, r)
            if (on) {
                fill.color = fade(-1, seen)
                fill.shader = halo
                canvas.save()
                canvas.scale(3.4f, 3.4f)
                canvas.drawRect(-1f, -1f, 1f, 1f, fill)
                canvas.restore()
            }
            canvas.rotate(i * 40f + t * 3)
            fill.shader = if (on) lit else null
            fill.color = if (on) fade(-1, seen) else fade(cream, .5f * seen)
            canvas.drawPath(star, fill)
            fill.shader = null
            line.color = if (on) fade(amber, (1 - dark) * seen) else fade(mix(teal, cream, dark), seen)
            line.strokeWidth = .12f
            canvas.drawPath(star, line)
            canvas.restore()
        }
        if (finished > 1.1f) wake(canvas, unit((finished - 1.1f) / .6f))
    }

    /** The finished drawing opens its eyes. */
    private fun wake(canvas: Canvas, show: Float) {
        val blink = finished % 4.2f in 2.4f..2.6f
        for (side in -1..1 step 2) {
            canvas.save()
            canvas.translate(screenX(side * 42 * scale), screenY(-24 * scale))
            canvas.scale(1f, if (blink) .1f else 1f)
            fill.color = fade(bright, show)
            canvas.drawCircle(0f, 0f, 11f, fill)
            fill.color = fade(nightColor, show)
            canvas.drawCircle(2f, 3f, 5f, fill)
            canvas.restore()
        }
        val x = screenX(0f)
        val y = screenY(24 * scale)
        fill.color = fade(bright, show)
        canvas.drawCircle(x, y - 5, 7f, fill)
        path.rewind()
        path.moveTo(x - 3, y - 2)
        path.lineTo(x + 3, y - 2)
        path.lineTo(x + 6, y + 15)
        path.lineTo(x - 6, y + 15)
        path.close()
        canvas.drawPath(path, fill)
    }

    private fun bigStar(canvas: Canvas, x: Float, y: Float, r: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(t * 6)
        canvas.scale(r, r)
        fill.color = amber
        canvas.drawPath(star, fill)
        canvas.translate(0f, -.09f)
        fill.color = -1
        fill.shader = lit
        canvas.drawPath(star, fill)
        fill.shader = null
        canvas.restore()
    }
}
