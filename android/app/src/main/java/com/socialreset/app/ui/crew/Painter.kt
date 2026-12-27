package com.socialreset.app.ui.crew

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import com.socialreset.app.ui.theme.Hue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Draws a [Rig] in its own units. One per creature; holds everything it draws with, so a frame allocates next to nothing. */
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
    private val turn = Matrix()
    private val hairs = FloatArray(14 * 2 * 4)
    private val ribbon = Ribbon()

    private var fx = 0f
    private var fy = 0f

    /** [under]: a thing the Keeper sits on. [item]: a thing in its hands. */
    fun draw(
        canvas: Canvas, rig: Rig, body: Body, item: Bitmap? = null, under: Boolean = false, itemSize: Float = 62f, tailFront: Boolean = false,
        seat: Float = 1f,
    ) {
        val look = rig.look
        val s = rig.scale.v
        if (rig.shadow) {
            val high = unit((rig.lift - rig.raised.v) / 90)
            canvas.save()
            canvas.translate(rig.x.v, rig.y.v + 2)
            canvas.scale(look.w * .66f * s / sqrt(rig.squash.v) * (1 - .3f * high), 14 * s)
            shaded(body.ground, 1 - .6f * high)
            canvas.drawRect(-1f, -1f, 1f, 1f, fill)
            canvas.restore()
        }
        if (!tailFront) tail(canvas, rig, body)
        if (item != null && under) {
            val q = seat.coerceIn(.5f, 1.4f)
            canvas.save()
            canvas.translate(rig.x.v, rig.y.v - 22 * s)
            canvas.scale(1.25f / sqrt(q) * s, q * .82f * s)
            thing(canvas, item, itemSize)
            canvas.restore()
        }
        canvas.save()
        canvas.translate(rig.x.v, rig.y.v + rig.pivot * s)
        canvas.rotate(Math.toDegrees(rig.rot.v.toDouble()).toFloat())
        canvas.scale(s, s)
        canvas.translate(0f, -rig.pivot)
        feet(canvas, rig, body)
        body.fit(rig)
        canvas.drawBitmapMesh(body.bitmap, Body.COLS, Body.ROWS, body.verts, 0, null, 0, picture)
        face(canvas, rig, body)
        if (item != null && !under) {
            rig.bend(0f, rig.itemRestY + rig.itemY.v)
            canvas.save()
            canvas.translate(rig.outX + rig.itemX.v, rig.outY)
            thing(canvas, item, itemSize)
            canvas.restore()
        }
        arms(canvas, rig, body)
        canvas.restore()
        if (tailFront) tail(canvas, rig, body)
        if (rig.asleep && !rig.calm) dreams(canvas, rig, body.dark)
    }

    fun tail(canvas: Canvas, rig: Rig, body: Body) {
        ribbon.trace(rig)
        ribbon.draw(
            canvas, rig.tailWidth * rig.scale.v, rig.bands, first = if (rig.pin == null) body.shade else 0,
            ink = if (body.dark) Ribbon.BandNight else Ribbon.BandInk, dark = rig.litBands,
        )
    }

    private fun shaded(shader: Shader, alpha: Float = 1f) {
        fill.color = 0xFF000000.toInt()
        fill.shader = shader
        fill.alpha = (unit(alpha) * 255).toInt()
    }

    private fun plain(color: Int) {
        fill.shader = null
        fill.color = color
    }

    private fun pen(color: Int, width: Float) {
        line.shader = null
        line.color = color
        line.strokeWidth = width
    }

    private fun oval(canvas: Canvas, x: Float, y: Float, rx: Float, ry: Float) {
        box.set(x - rx, y - ry, x + rx, y + ry)
        canvas.drawOval(box, fill)
    }

    private fun thing(canvas: Canvas, item: Bitmap, size: Float) {
        box.set(-size / 2 * KeeperItem.ROOM, -size / 2 * KeeperItem.ROOM, size / 2 * KeeperItem.ROOM, size / 2 * KeeperItem.ROOM)
        canvas.drawBitmap(item, null, box, picture)
    }

    private fun feet(canvas: Canvas, rig: Rig, body: Body) {
        val w = rig.look.w
        for (side in -1..1 step 2) {
            val walk = if (rig.walking) sin(rig.t * 13 + if (side > 0) PI.toFloat() else 0f) else 0f
            val swing = if (rig.dangling) 6 * sin(rig.t * 2.1f + side) else 0f
            val tap = if (side > 0) rig.footTap else 0f
            rig.bend(side * w * .23f, 0f)
            canvas.save()
            canvas.translate(rig.outX + walk * 7 + swing * .4f, rig.outY - 3 - max(0f, walk) * 9 + (if (rig.dangling) 7 else 0) - tap * 7)
            canvas.rotate(Math.toDegrees(((if (rig.dangling) side * .25f else 0f) - tap * .25f).toDouble()).toFloat())
            shaded(body.foot)
            oval(canvas, 0f, 0f, w * .155f, if (rig.dangling) 12f else 9f)
            canvas.restore()
        }
    }

    /** A point of the face: it slides over the body when the Keeper looks around. */
    private fun spot(rig: Rig, x: Float, y: Float) {
        rig.bend(x + rig.lookX.v * rig.look.w * .055f * (1 - abs(x) / rig.look.w * .4f), y + rig.lookY.v * rig.look.h * .03f)
        fx = rig.outX
        fy = rig.outY
    }

    private fun face(canvas: Canvas, rig: Rig, body: Body) {
        val look = rig.look
        val w = look.w
        val h = look.h
        val lx = rig.lookX.v
        val ly = rig.lookY.v
        val open = max(0f, rig.mouth.v)
        val smile = rig.smile.v

        // Muzzle, and in it the keyhole: a round nose whose slot is the mouth.
        spot(rig, 0f, -h * .43f)
        val mw = w * .16f
        canvas.save()
        canvas.translate(fx, fy)
        shaded(body.muzzle)
        oval(canvas, 0f, 3 + open * 4, mw * 1.08f, mw * 1.22f + open * 7)
        canvas.restore()
        val nose = max(8f, w * .075f)
        val nx = fx + lx * 4
        val ny = fy - mw * .36f + ly * 2
        val slot = nose * 1.25f + open * nose * .9f
        val half = nose * .72f + open * nose * .6f
        plain(Ink)
        path.rewind()
        box.set(nx - nose, ny - nose, nx + nose, ny + nose)
        path.arcTo(box, 115.2f, 309.6f, true)
        path.lineTo(nx + half + open * 3, ny + nose * .6f + slot - smile * 1.5f)
        path.quadTo(nx, ny + nose * .7f + slot + open * 6 + smile * 3.5f, nx - half - open * 3, ny + nose * .6f + slot - smile * 1.5f)
        path.close()
        canvas.drawPath(path, fill)
        if (open > .25f) {
            plain(Tongue)
            oval(canvas, nx, ny + nose * .5f + slot - 1, half * .75f, open * 4)
        }
        plain(Glint)
        oval(canvas, nx - nose * .32f, ny - nose * .36f, nose * .27f, nose * .2f)
        if (open < .5f && abs(smile) > .12f) {
            pen(fade(Ink, (1 - open * 2) * abs(smile) * 2), 2.5f)
            val by = ny + nose * .6f + slot - 1.5f
            val long = nose * .62f
            for (side in -1..1 step 2) {
                val up = smile * long * if (look.manner == Manner.Witty) (if (side > 0) 1.9f else 0f) else 1f
                path.rewind()
                path.moveTo(nx + side * half * .8f, by)
                path.quadTo(nx + side * (half + long * .6f), by + if (smile > 0) 2 else -1, nx + side * (half + long), by - up)
                canvas.drawPath(path, line)
            }
        }
        for (side in -1..1 step 2) eye(canvas, rig, body, side, smile)
        if (smile > .3f) for (side in -1..1 step 2) {
            spot(rig, side * (look.gap + look.eye * .65f), -h * look.eyeAt + look.eye * 1.55f)
            canvas.save()
            canvas.translate(fx, fy)
            canvas.scale(1f, .7f)
            shaded(body.cheek, smile)
            canvas.drawRect(-13f, -13f, 13f, 13f, fill)
            canvas.restore()
        }
    }

    private fun eye(canvas: Canvas, rig: Rig, body: Body, side: Int, smile: Float) {
        val look = rig.look
        val r = look.eye
        val lx = rig.lookX.v
        val blink = if (rig.blink > 0) sin(((.15f - rig.blink) / .15f).coerceIn(.15f, 1f) * PI.toFloat() * .5f + .25f) * 1.05f else 0f
        var shut = unit(max(rig.lid.v, blink))
        if (look.manner == Manner.Witty && side > 0 && rig.blink <= 0 && rig.lid.v < .9f) shut = max(0f, shut - .34f)
        spot(rig, side * look.gap, -look.h * look.eyeAt)
        val rx = r * (1 + .08f * lx * side)
        val ry = r * 1.08f
        canvas.save()
        canvas.translate(fx, fy)
        if (shut > .93f) {
            // Shut: one confident curve.
            val down = if (rig.asleep || rig.humming || smile <= .7f) 1f else -.7f
            pen(Ink, 3.6f)
            path.rewind()
            path.moveTo(-rx * .85f, 2f)
            path.quadTo(0f, 2 + down * rx * .75f, rx * .85f, 2f)
            canvas.drawPath(path, line)
            canvas.restore()
            return
        }
        plain(fade(body.shade, .38f))
        oval(canvas, 0f, 1.8f, rx + 1.6f, ry + 1.4f)
        shaded(body.eyeball)
        oval(canvas, 0f, 0f, rx, ry)
        canvas.save()
        path.rewind()
        box.set(-rx, -ry, rx, ry)
        path.addOval(box, Path.Direction.CW)
        canvas.clipPath(path)
        val pr = r * .62f * rig.pupil.v
        val px = lx * r * .38f
        val py = rig.lookY.v * r * .36f
        plain(Ink)
        oval(canvas, px, py, pr * (1 - .08f * abs(lx)), pr)
        plain(fade(mix(body.base, body.lit, .3f), .6f))
        oval(canvas, px, py + pr * .42f, pr * .62f, pr * .42f)
        plain(Ink)
        canvas.drawCircle(px, py - pr * .06f, pr * .56f, fill)
        plain(-1)
        canvas.drawCircle(px - pr * .34f, py - pr * .4f, pr * .3f, fill)
        canvas.drawCircle(px + pr * .36f, py + pr * .34f, pr * .13f, fill)
        if (smile > .75f) {
            plain(body.base)
            oval(canvas, 0f, ry * (1.95f - .35f * unit(smile - .6f)), rx * 1.5f, ry)
        }
        val tilt = side * look.lidTilt * if (rig.mood == Mood.Wary || rig.mood == Mood.Strain) -1.4f else 1f
        val curve = if (look.manner == Manner.Blunt) 0f else -5 + shut * 7
        canvas.translate(0f, -ry + shut * ry * 1.88f)
        canvas.rotate(Math.toDegrees(tilt.toDouble()).toFloat())
        shaded(body.lidFill)
        path.rewind()
        path.moveTo(-rx * 2, -ry * 3)
        path.lineTo(rx * 2, -ry * 3)
        path.lineTo(rx * 2, 1f)
        path.quadTo(0f, curve, -rx * 2, 1f)
        path.close()
        canvas.drawPath(path, fill)
        if (shut > .06f) {
            pen(mix(body.shade, Ink, .35f), 2.4f)
            path.rewind()
            path.moveTo(rx * 2, 1f)
            path.quadTo(0f, curve, -rx * 2, 1f)
            canvas.drawPath(path, line)
        }
        canvas.restore()
        if (look.lashes) {
            pen(Ink, 2.6f)
            for (k in 0..1) {
                val x = side * (rx * .8f + k * 2)
                val y = -ry * (.62f - k * .36f)
                canvas.drawLine(x, y, x + side * 7, y - 5 + k * 3, line)
            }
        }
        canvas.restore()
    }

    private fun arms(canvas: Canvas, rig: Rig, body: Body) {
        val look = rig.look
        val w = look.w
        val h = look.h
        val free = rig.hands == Hands.Up || rig.hands == Hands.Pump || rig.hands == Hands.Wave || rig.hands == Hands.Hang
        val thick = min(w * .145f, 24f)
        for (side in -1..1 step 2) {
            val hx = if (side < 0) rig.handLX.v else rig.handRX.v
            val hy = if (side < 0) rig.handLY.v else rig.handRY.v
            rig.bend(side * w * .455f, -h * .40f)
            val sx = rig.outX
            val sy = rig.outY
            val ex: Float
            val ey: Float
            if (free) {
                ex = hx + (sx - side * w * .455f) * .8f
                ey = hy * lerp(1f, rig.squash.v, .85f) - rig.lift
            } else {
                rig.bend(hx, hy)
                ex = rig.outX
                ey = rig.outY
            }
            val bend = max(0f, w * .42f - hypot(ex - sx, ey - sy)) * .7f
            val mx = (sx + ex) / 2 + side * bend * .8f
            val my = (sy + ey) / 2 + bend * .55f

            // The sleeve grows out of the body: its dark edge fades towards the shoulder.
            turn.reset()
            turn.setScale(hypot(ex - sx, ey - sy).coerceAtLeast(8f), 1f)
            turn.postRotate(Math.toDegrees(atan2(ey - sy, ex - sx).toDouble()).toFloat())
            turn.postTranslate(sx, sy)
            body.armEdge.setLocalMatrix(turn)
            sleeve(sx, sy + 2.5f, mx, my + 2.5f, ex, ey + 2.5f)
            line.color = 0xFF000000.toInt()
            line.shader = body.armEdge
            line.strokeWidth = thick + 2.5f
            canvas.drawPath(path, line)
            sleeve(sx, sy, mx, my, ex, ey)
            line.shader = body.arm
            line.strokeWidth = thick
            canvas.drawPath(path, line)
            var n = 0
            for (i in 3 until 17) {
                val t = i / 18f
                val q = 1 - t
                val x = q * q * sx + 2 * t * q * mx + t * t * ex
                val y = q * q * sy + 2 * t * q * my + t * t * ey
                var tx = 2 * q * (mx - sx) + 2 * t * (ex - mx)
                var ty = 2 * q * (my - sy) + 2 * t * (ey - my)
                val l = hypot(tx, ty).coerceAtLeast(.01f)
                tx /= l; ty /= l
                for (k in -1..1 step 2) {
                    val slant = (hash(i * 2f + k + side * 7) - .5f) * 1.2f
                    val long = 2 + hash(i * 3f + k) * 3
                    hairs[n++] = x - ty * k * thick * .46f
                    hairs[n++] = y + tx * k * thick * .46f
                    hairs[n++] = x - ty * k * (thick * .5f + long) + tx * slant * long
                    hairs[n++] = y + tx * k * (thick * .5f + long) + ty * slant * long
                }
            }
            line.strokeWidth = 1.4f
            canvas.drawLines(hairs, line)
            line.shader = null
            sleeve(sx, sy - thick * .22f, mx, my - thick * .22f, ex, ey - thick * .22f)
            pen(fade(-1, .13f), thick * .34f)
            canvas.drawPath(path, line)

            val r = thick * .62f
            canvas.save()
            canvas.translate(ex, ey)
            canvas.rotate(Math.toDegrees(atan2(ey - my, ex - mx).toDouble()).toFloat())
            shaded(body.mitten)
            oval(canvas, 2f, 0f, r * 1.12f, r)
            canvas.drawCircle(r * .86f, -r * .59f, r * .42f, fill)
            canvas.drawCircle(r * .86f, 0f, r * .42f, fill)
            canvas.drawCircle(r * .86f, r * .59f, r * .42f, fill)
            plain(fade(-1, .16f))
            oval(canvas, -1f, -r * .42f, r * .6f, r * .24f)
            canvas.restore()
        }
    }

    private fun sleeve(sx: Float, sy: Float, mx: Float, my: Float, ex: Float, ey: Float) {
        path.rewind()
        path.moveTo(sx, sy)
        path.quadTo(mx, my, ex, ey)
    }

    /** Three z that rise and fade. A function of time, so there is nothing to keep. */
    private fun dreams(canvas: Canvas, rig: Rig, dark: Boolean) {
        for (i in 0..2) {
            val p = (rig.t / 3.6f + i / 3f) % 1f
            val size = (4 + 5 * p) * rig.scale.v
            val x = rig.x.v + (rig.look.w * .34f + 26 * p + 5 * sin(p * 9 + i)) * rig.scale.v
            val y = rig.y.v - (rig.look.h * .92f + 58 * p) * rig.scale.v
            pen(fade(if (dark) Cream else Ink, .9f * sin(p * PI.toFloat())), size * .42f)
            path.rewind()
            path.moveTo(x - size, y - size)
            path.lineTo(x + size, y - size)
            path.lineTo(x - size, y + size)
            path.lineTo(x + size, y + size)
            canvas.drawPath(path, line)
        }
    }

    private companion object {
        val Tongue = fade(Hue.pink.toArgb(), .9f)
        val Glint = fade(-1, .75f)
        val Cream = Hue.cream.toArgb()
    }
}
