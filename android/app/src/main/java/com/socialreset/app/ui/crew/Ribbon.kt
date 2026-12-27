package com.socialreset.app.ui.crew

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import com.socialreset.app.ui.theme.Hue
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The banded tail along any line: one textured mesh and round ends. One band is one unit of time.
 * Fill the line with [clear] and [add], or [trace] a rig, then [draw].
 */
internal class Ribbon {
    private var xs = FloatArray(128)
    private var ys = FloatArray(128)
    private var run = FloatArray(128)
    private var n = 0
    private var verts = FloatArray(0)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    private var seek = 1
    private var px = 0f
    private var py = 0f
    private var nx = 0f
    private var ny = 0f

    fun clear() {
        n = 0
    }

    fun add(x: Float, y: Float) {
        if (n == xs.size) {
            xs = xs.copyOf(n * 2); ys = ys.copyOf(n * 2); run = run.copyOf(n * 2)
        }
        xs[n] = x
        ys[n] = y
        run[n] = if (n == 0) 0f else run[n - 1] + hypot(x - xs[n - 1], y - ys[n - 1])
        n++
    }

    /** Catmull-Rom through the nodes of the tail. */
    fun trace(rig: Rig) {
        clear()
        val x = rig.nodeX
        val y = rig.nodeY
        for (i in 0 until NODES - 1) {
            val a = max(0, i - 1)
            val c = i + 1
            val d = min(NODES - 1, i + 2)
            for (j in 0 until 4) {
                val t = j / 4f
                add(curve(x[a], x[i], x[c], x[d], t), curve(y[a], y[i], y[c], y[d], t))
            }
        }
        add(x[NODES - 1], y[NODES - 1])
    }

    private fun curve(a: Float, b: Float, c: Float, d: Float, t: Float) =
        .5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)

    private fun at(distance: Float) {
        while (seek < n - 1 && run[seek] < distance) seek++
        val span = (run[seek] - run[seek - 1]).coerceAtLeast(.0001f)
        val f = (distance - run[seek - 1]) / span
        px = lerp(xs[seek - 1], xs[seek], f)
        py = lerp(ys[seek - 1], ys[seek], f)
        // The direction turns over the piece before and after, so joints do not kink.
        val a = max(0, seek - 2)
        val b = min(n - 1, seek + 1)
        val dx = xs[b] - xs[a]
        val dy = ys[b] - ys[a]
        val l = hypot(dx, dy).coerceAtLeast(.0001f)
        nx = -dy / l
        ny = dx / l
    }

    /** [flat]: a bar with two round ends. Otherwise it leaves a body, wide at the root and slimmer at the tip. */
    fun draw(
        canvas: Canvas, width: Float, bands: Float, flat: Boolean = false, first: Int = 0, ink: Int = BandInk, light: Int = BandLight,
        dark: Int = Int.MAX_VALUE, alpha: Float = 1f,
    ) {
        if (n < 2 || run[n - 1] < .5f) return
        val length = run[n - 1]
        val used = max(.05f, bands)
        val whole = ceil(used - .001f).toInt().coerceAtLeast(1)
        // A few texture lengths serve all: the bands that are not used are folded away at the tip.
        val count = (whole + 11) / 12 * 12
        val perBand = (64 / whole).coerceIn(3, 12)
        val rows = count * perBand
        val size = (rows + 1) * 4
        if (verts.size < size) verts = FloatArray(size)
        val half = (Felt.ACROSS / 2f + Felt.PAD) / Felt.ACROSS * width
        paint.alpha = (unit(alpha) * 255).toInt()
        seek = 1
        var end = 1f
        for (r in 0..rows) {
            val u = min(1f, r / perBand.toFloat() / used)
            at(u * length)
            end = if (flat) 1f else lerp(1.04f, .80f, u)
            verts[4 * r] = px + nx * half * end
            verts[4 * r + 1] = py + ny * half * end
            verts[4 * r + 2] = px - nx * half * end
            verts[4 * r + 3] = py - ny * half * end
        }
        // Ends first, so the bands cover their straight side.
        cap(canvas, px, py, nx, ny, half * end, Felt.bandColor(whole - 1, if (flat) 0 else first, ink, light, dark))
        if (flat) {
            seek = 1
            at(0f)
            cap(canvas, px, py, -nx, -ny, half, Felt.bandColor(0, 0, ink, light, dark), mirrored = true)
        }
        canvas.drawBitmapMesh(Felt.strip(count, if (flat) 0 else first, ink, light, dark), 1, rows, verts, 0, null, 0, paint)
    }

    private fun cap(canvas: Canvas, x: Float, y: Float, nx: Float, ny: Float, half: Float, color: Int, mirrored: Boolean = false) {
        val picture = Felt.cap(color)
        canvas.save()
        canvas.translate(x, y)
        // The picture points down, its left side is where the normal points.
        canvas.rotate(Math.toDegrees(atan2(-ny, -nx).toDouble()).toFloat())
        if (mirrored) canvas.scale(-1f, 1f)
        val deep = 2 * half * picture.height / picture.width
        box.set(-half, -.4f, half, deep)
        canvas.drawBitmap(picture, null, box, paint)
        canvas.restore()
    }

    companion object {
        val BandInk = Hue.bandA.toArgb()
        val BandLight = Hue.bandB.toArgb()
        val BandNight = Hue.bandNight.toArgb()
    }
}
