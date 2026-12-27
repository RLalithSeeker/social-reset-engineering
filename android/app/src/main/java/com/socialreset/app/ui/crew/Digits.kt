package com.socialreset.app.ui.crew

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.socialreset.app.R
import com.socialreset.app.ui.theme.reducedMotion
import java.io.DataInputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/** One character of the display face at five widths. Point by point the same, so any width between them can be drawn. */
internal class Glyph(private val ends: IntArray, private val on: BooleanArray, private val advance: FloatArray, private val points: Array<FloatArray>) {
    private fun master(width: Float) = ((width - 50) / 25).coerceIn(0f, 3.999f)

    fun advance(width: Float): Float {
        val f = master(width)
        val i = f.toInt()
        return lerp(advance[i], advance[i + 1], f - i)
    }

    /** Adds the outline with its left foot at ([x], [y]). TrueType curves: a point between two off-curve points is implied. */
    fun trace(path: Path, width: Float, x: Float, y: Float, sx: Float, sy: Float) {
        val f = master(width)
        val m = f.toInt()
        val t = f - m
        val p = points[m]
        val q = points[m + 1]
        fun px(i: Int) = x + lerp(p[2 * i], q[2 * i], t) * sx
        fun py(i: Int) = y - lerp(p[2 * i + 1], q[2 * i + 1], t) * sy
        var start = 0
        for (end in ends) {
            val n = end - start + 1
            val x0 = if (on[start]) px(start) else if (on[end]) px(end) else (px(start) + px(end)) / 2
            val y0 = if (on[start]) py(start) else if (on[end]) py(end) else (py(start) + py(end)) / 2
            path.moveTo(x0, y0)
            var k = if (on[start]) 1 else 0
            while (k < n) {
                val i = start + k
                if (on[i]) path.lineTo(px(i), py(i))
                else if (k + 1 >= n) path.quadTo(px(i), py(i), x0, y0)
                else if (on[i + 1]) {
                    path.quadTo(px(i), py(i), px(i + 1), py(i + 1))
                    k++
                } else path.quadTo(px(i), py(i), (px(i) + px(i + 1)) / 2, (py(i) + py(i + 1)) / 2)
                k++
            }
            path.close()
            start = end + 1
        }
    }

    companion object {
        /** Cap heights per font unit. */
        const val UNIT = 1 / 1352f
        private var all: Map<Char, Glyph>? = null

        fun load(context: Context): Map<Char, Glyph> = all ?: read(context).also { all = it }

        private fun read(context: Context) = DataInputStream(context.resources.openRawResource(R.raw.numerals).buffered()).use { file ->
            (0 until file.readUnsignedShort()).associate {
                val char = file.readUnsignedShort().toChar()
                val contours = file.readUnsignedShort()
                val n = file.readUnsignedShort()
                val ends = IntArray(contours) { file.readUnsignedShort() }
                val on = BooleanArray(n) { file.readByte().toInt() != 0 }
                val advance = FloatArray(5)
                val points = Array(5) { master ->
                    advance[master] = file.readShort().toFloat()
                    FloatArray(2 * n) { file.readShort().toFloat() }
                }
                char to Glyph(ends, on, advance, points)
            }
        }
    }
}

/** A row of digits with weight: they roll when they change, sink when pressed and hop when let go. */
internal class Digits(private val glyphs: Map<Char, Glyph>, private val calm: Boolean, private val k: Float, private val c: Float) {
    class Slot(k: Float, c: Float) {
        var now = ' '
        var before = ' '
        val roll = Spring(1f, k, c)
        val hop = Spring(0f, 320f, 14f)
        val squash = Spring(1f, 340f, 13f)
        var wait = 0f
        var left = 0f
        var wide = 0f

        val resting: Boolean
            get() = wait <= 0 && abs(roll.v - 1) < .004f && abs(roll.speed) < .02f && abs(hop.v) < .1f && abs(hop.speed) < 1 &&
                abs(squash.v - 1) < .002f && abs(squash.speed) < .02f
    }

    var slots = emptyList<Slot>()
        private set
    var text = ""
        private set
    private var way = 1
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    val resting: Boolean get() = slots.all { it.resting }

    /** [up]: the new digit comes from above. */
    fun show(next: String, up: Boolean = true, snap: Boolean = false) {
        if (next == text) return
        val old = slots
        val first = text.isEmpty()
        way = if (up) 1 else -1
        // Aligned at the right: 9 becomes 10 without moving the last digit.
        slots = List(next.length) { old.getOrNull(it - (next.length - old.size)) ?: Slot(k, c) }
        next.forEachIndexed { i, char ->
            val slot = slots[i]
            if (slot.now != char) {
                slot.before = slot.now
                slot.now = char
                if (snap || calm || first) slot.roll.set(1f)
                else {
                    slot.roll.set(0f)
                    slot.roll.to = 1f
                    slot.wait = (next.length - 1 - i) * .03f
                }
            }
        }
        text = next
    }

    fun step() {
        for (i in slots.indices) {
            val slot = slots[i]
            slot.hop.step(calm)
            slot.squash.step(calm)
            if (slot.wait > 0) slot.wait -= STEP else slot.roll.step(calm)
        }
    }

    fun press(i: Int, force: Float = 6f) {
        if (!calm) slots.getOrNull(i)?.let { it.squash.speed -= force }
    }

    fun hop(i: Int, speed: Float = 420f) {
        if (!calm) slots.getOrNull(i)?.let {
            it.hop.speed -= speed
            it.squash.speed += 2.2f
        }
    }

    private fun part(char: Char, minor: Float) = if (char == 'h' || char == 'm') minor else 1f

    private fun advance(char: Char, height: Float, width: Float, minor: Float) =
        if (char == ' ') height * .13f else (glyphs[char]?.advance(width) ?: 0f) * height * Glyph.UNIT * part(char, minor)

    /** Of the first [count] characters. [minor] is the size of h and m. */
    fun measure(height: Float, width: Float, minor: Float = 1f, count: Int = slots.size): Float {
        var sum = 0f
        for (i in 0 until count) sum += advance(slots[i].now, height, width, minor)
        return sum
    }

    fun centerOf(i: Int, height: Float, width: Float, minor: Float) = (measure(height, width, minor, i) + measure(height, width, minor, i + 1)) / 2

    /** The width of the letters that fills [room]. */
    fun solve(room: Float, height: Float, minor: Float = 1f): Float {
        var a = 50f
        var b = 150f
        if (measure(height, b, minor) <= room) return b
        repeat(9) {
            val m = (a + b) / 2
            if (measure(height, m, minor) > room) b = m else a = m
        }
        return a
    }

    /**
     * [height] of a capital, base line at [y], left edge at [x]. [stretch] pulls the digits up without making them wider.
     * [depth] is how far the side of the digits in [edge] shows.
     */
    fun draw(
        canvas: Canvas, x: Float, y: Float, height: Float, width: Float, color: Int, minor: Float = 1f, stretch: Float = 1f, depth: Float = 0f,
        edge: Int = 0,
    ) {
        var at = x
        val full = height * stretch
        for (n in slots.indices) {
            val slot = slots[n]
            val wide = advance(slot.now, height, width, minor)
            slot.left = at
            slot.wide = wide
            val r = slot.roll.v
            if (abs(1 - r) > .012f) {
                canvas.save()
                canvas.clipRect(at - 8, y - full * 1.12f + slot.hop.v, at + wide + 8, y + full * .08f + depth)
                val travel = full * 1.25f * way
                one(canvas, slot, slot.before, travel * r, 1 - .25f * sin(unit(r) * PI.toFloat()), at + wide / 2, y, height, full, width, color, minor, depth, edge)
                one(canvas, slot, slot.now, -travel * (1 - r), 1 + .12f * (1 - unit(r)), at + wide / 2, y, height, full, width, color, minor, depth, edge)
                canvas.restore()
            } else one(canvas, slot, slot.now, 0f, 1f, at + wide / 2, y, height, full, width, color, minor, depth, edge)
            at += wide
        }
    }

    private fun one(
        canvas: Canvas, slot: Slot, char: Char, shift: Float, tall: Float, middle: Float, y: Float, height: Float, full: Float, width: Float, color: Int,
        minor: Float, depth: Float, edge: Int,
    ) {
        val glyph = glyphs[char] ?: return
        val squash = slot.squash.v.coerceIn(.5f, 1.6f)
        val part = part(char, minor)
        val sx = height * Glyph.UNIT / sqrt(squash) * part
        val sy = full * Glyph.UNIT * squash * tall * part
        val left = middle - glyph.advance(width) * sx / 2
        val foot = y + slot.hop.v + shift
        if (depth > 0) {
            paint.color = edge
            for (i in 3 downTo 1) {
                path.rewind()
                glyph.trace(path, width, left + depth * i / 3 * .2f, foot + depth * i / 3, sx, sy)
                canvas.drawPath(path, paint)
            }
        }
        paint.color = color
        path.rewind()
        glyph.trace(path, width, left, foot, sx, sy)
        canvas.drawPath(path, paint)
    }

    fun slotAt(x: Float) = slots.indexOfFirst { x >= it.left && x < it.left + it.wide }
}

@Composable
internal fun rememberDigits(k: Float = 210f, c: Float = 19f): Digits {
    val context = LocalContext.current
    val calm = reducedMotion()
    return remember(calm) { Digits(Glyph.load(context), calm, k, c) }
}
