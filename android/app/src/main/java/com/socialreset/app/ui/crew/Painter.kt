package com.socialreset.app.ui.crew

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import com.socialreset.app.ui.theme.Hue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Draws a [Rig] in its own units: a picture of the body, the app in its hands, and eyes that live. One per creature. */
internal class Painter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()
    private val laid = Matrix()
    private val nine = FloatArray(9).apply { this[8] = 1f }
    private val spot = FloatArray(6)
    private val ribbon = Ribbon()

    /** The last picture that was there, for the moment in which the next one still comes. */
    private var last: Frame? = null
    private var lastPicture: Bitmap? = null

    /** False while there is nothing to draw yet. */
    fun draw(canvas: Canvas, rig: Rig, coat: Coat, item: Bitmap? = null): Boolean {
        if (!Plush.loaded) return false
        val motion = rig.motion
        val frames = Plush.frames(motion.strip)
        val end = frames.size - 2
        val place = if (motion.way.v <= 1) max(0f, motion.way.v) * end else min(end + 1f, end + (motion.way.v - 1) / PAST)
        val i = min(place.toInt(), end)
        val part = place - i
        // All of them now, so that none is missing in the middle of a movement.
        for (f in frames) {
            Plush.picture(f.n)
            if (item != null && f.m >= 0) Plush.picture(f.m)
        }
        val near = if (part > .5f) i + 1 else i
        val still = part < .04f || part > .96f || abs(motion.way.speed) < .02f
        var frame = frames[if (still) near else i]
        val ready = Plush.picture(frame.n)
        if (ready != null) lastPicture = ready else frame = last ?: return false
        val next = if (still || ready == null) null else frames[i + 1].takeIf { Plush.picture(it.n) != null }
        last = frame

        val s = rig.scale.v
        val flat = sqrt(rig.squash.v)
        if (rig.shadow) {
            val high = unit(rig.lift / 90)
            val wide = if (motion.strip == Strip.Sleep) lerp(1f, 1.35f, unit(motion.way.v)) else 1f
            canvas.save()
            canvas.translate(rig.x.v + (wide - 1) * 30 * s, rig.y.v - 2 * s)
            canvas.scale(W * .74f * wide * s / flat * (1 - .3f * high), 13 * s)
            fill.color = 0xFF000000.toInt()
            fill.shader = coat.ground
            fill.alpha = ((1 - .6f * high) * 255).toInt()
            canvas.drawRect(-1f, -1f, 1f, 1f, fill)
            fill.shader = null
            canvas.restore()
        }
        if (motion.goal.ordinal >= Stand.Bare.ordinal) tail(canvas, rig, coat)
        canvas.save()
        canvas.translate(rig.x.v, rig.y.v + rig.pivot * s)
        canvas.rotate(Math.toDegrees(rig.turn.toDouble()).toFloat())
        canvas.translate(0f, (-rig.pivot - rig.lift) * s)
        canvas.scale(s / flat, s * rig.squash.v * (1 + rig.breath))
        picture.colorFilter = coat.dye
        put(canvas, lastPicture, frame.box)
        if (next != null) put(canvas, Plush.picture(next.n), next.box, part)
        eyes(canvas, rig, coat, frame, next, part)
        if (item != null) {
            val here = place(frames, frame, unit(motion.way.v * 1.25f))
            val pull = hypot(rig.itemX.v, rig.itemY.v)
            picture.colorFilter = null
            thing(canvas, item, here, rig.itemX.v, rig.itemY.v)
            // Its paws lie on the app, until somebody pulls it out of them.
            val held = motion.strip == Strip.Hug || motion.strip == Strip.Snap || motion.way.v > .6f
            val over = frame.over
            if (over != null && held && pull < 5) {
                picture.colorFilter = coat.dye
                put(canvas, Plush.picture(frame.m), over)
            }
        }
        picture.colorFilter = null
        if (rig.key < KEY_USED) key(canvas, rig.key, (frame.eyes[0] + frame.eyes[2]) / 2, (frame.eyes[1] + frame.eyes[3]) / 2 + NOSE)
        canvas.restore()
        if (rig.asleep && !rig.calm) dreams(canvas, rig, coat.dark)
        return true
    }

    private fun tail(canvas: Canvas, rig: Rig, coat: Coat) {
        ribbon.trace(rig)
        ribbon.draw(
            canvas, rig.tailWidth * rig.scale.v, rig.bands, first = if (rig.pin == null) coat.shade else 0,
            ink = if (coat.dark) Ribbon.BandNight else Ribbon.BandInk, dark = rig.litBands,
        )
    }

    private fun put(canvas: Canvas, bitmap: Bitmap?, at: List<Float>, alpha: Float = 1f) {
        if (bitmap == null) return
        box.set(at[0], at[1], at[2], at[3])
        picture.alpha = (alpha * 255).toInt()
        canvas.drawBitmap(bitmap, null, box, picture)
        picture.alpha = 255
    }

    /** Where the app is. In a stand without a place for it, it is left on the ground in front of the feet. */
    private fun place(frames: List<Frame>, frame: Frame, t: Float): FloatArray {
        val ground = Plush.frames(Strip.Hug)[0].app!!
        val there = frame.app ?: frames[0].app
        for (i in 0..5) spot[i] = if (there == null) ground[i] else lerp(ground[i], there[i], t * t * (3 - 2 * t))
        return spot
    }

    private fun thing(canvas: Canvas, item: Bitmap, at: FloatArray, dx: Float, dy: Float) {
        val half = item.width / (2 * KeeperItem.ROOM)
        nine[0] = at[2] / half
        nine[3] = at[3] / half
        nine[1] = -at[4] / half
        nine[4] = -at[5] / half
        nine[2] = at[0] + dx - (nine[0] + nine[1]) * item.width / 2
        nine[5] = at[1] + dy - (nine[3] + nine[4]) * item.width / 2
        laid.setValues(nine)
        canvas.drawBitmap(item, laid, picture)
    }

    private fun oval(canvas: Canvas, x: Float, y: Float, rx: Float, ry: Float) {
        box.set(x - rx, y - ry, x + rx, y + ry)
        canvas.drawOval(box, fill)
    }

    private fun eyes(canvas: Canvas, rig: Rig, coat: Coat, frame: Frame, next: Frame?, part: Float) {
        val r = frame.r * 1.06f * rig.pupil.v
        val blink = if (rig.blink > 0) sin(((.15f - rig.blink) / .15f).coerceIn(.15f, 1f) * PI.toFloat() * .5f + .25f) * 1.05f else 0f
        val shut = unit(rig.lid.v)
        val open = 1 - unit(blink)
        for (side in 0..1) {
            val sx = frame.eyes[2 * side]
            val sy = frame.eyes[2 * side + 1]
            val x = (if (next == null) sx else lerp(sx, next.eyes[2 * side], part)) + rig.lookX.v * r * .22f
            val y = (if (next == null) sy else lerp(sy, next.eyes[2 * side + 1], part)) + rig.lookY.v * r * .18f
            // The dent in the fur.
            fill.color = fade(coat.shade, .30f)
            oval(canvas, x, y + .4f, r * 1.42f, r * 1.42f)
            fill.color = fade(coat.shade, .42f)
            oval(canvas, x, y + .3f, r * 1.2f, r * 1.2f)
            if (rig.glad || shut > .9f || open < .12f) {
                val down = if (rig.glad) -1f else 1f
                line.color = Pupil
                line.strokeWidth = r * .42f
                path.rewind()
                path.moveTo(x - r * .95f, y - down * r * .1f)
                path.quadTo(x, y + down * r * 1.05f, x + r * .95f, y - down * r * .1f)
                canvas.drawPath(path, line)
                continue
            }
            canvas.save()
            // A blink presses the whole eye flat, a tired lid covers its top.
            canvas.scale(1f, open, x, y + r * .25f)
            if (shut > .02f) canvas.clipRect(x - 2 * r, y - r + 2 * r * shut * .85f, x + 2 * r, y + 2 * r)
            fill.color = Pupil
            oval(canvas, x, y, r, r)
            fill.color = fade(-1, .10f)
            oval(canvas, x, y + r * .52f, r * .5f, r * .26f)
            fill.color = -1
            oval(canvas, x - r * .30f + rig.lookX.v * r * .1f, y - r * .34f + rig.lookY.v * r * .1f, r * .27f, r * .27f)
            canvas.restore()
        }
    }

    private fun key(canvas: Canvas, t: Float, x: Float, y: Float) {
        val come = smooth(.05f, KEY_THERE, t)
        if (come <= 0) return
        val i = if (come < 1) (come * Plush.KEY_COMES).toInt() else Plush.KEY_COMES + (smooth(.88f, 1.18f, t) * 6 + .5f).toInt()
        for (f in Plush.key) Plush.picture(f.n)
        val frame = Plush.key[i]
        val size = 1 - smooth(1.22f, KEY_USED, t)
        canvas.save()
        canvas.translate(x + 150 * (1 - come), y - 130 * (1 - come) - 24 * sin(PI.toFloat() * come))
        canvas.scale(size, size)
        put(canvas, Plush.picture(frame.n), frame.box)
        canvas.restore()
    }

    /** Three z that rise and fade. A function of time, so there is nothing to keep. */
    private fun dreams(canvas: Canvas, rig: Rig, dark: Boolean) {
        for (i in 0..2) {
            val p = (rig.t / 3.6f + i / 3f) % 1f
            val size = (4 + 5 * p) * rig.scale.v
            val x = rig.x.v + (W * .30f + 26 * p + 5 * sin(p * 9 + i)) * rig.scale.v
            val y = rig.y.v - (H * .86f + 58 * p) * rig.scale.v
            line.color = fade(if (dark) Cream else Ink, .9f * sin(p * PI.toFloat()))
            line.strokeWidth = size * .42f
            path.rewind()
            path.moveTo(x - size, y - size)
            path.lineTo(x + size, y - size)
            path.lineTo(x - size, y + size)
            path.lineTo(x + size, y + size)
            canvas.drawPath(path, line)
        }
    }

    private companion object {
        /** How far past its end the last picture of a strip is. */
        const val PAST = .08f

        /** From the eyes down to the keyhole. */
        const val NOSE = 14f
        const val Pupil = 0xFF050304.toInt()
        val Cream = Hue.cream.toArgb()
    }
}
