package com.socialreset.app.ui.crew

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.graphics.toArgb
import com.socialreset.app.ui.theme.Hue
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal fun mix(a: Int, b: Int, t: Float): Int {
    fun part(shift: Int) = (lerp((a ushr shift and 255).toFloat(), (b ushr shift and 255).toFloat(), unit(t)) + .5f).toInt() shl shift
    return part(24) or part(16) or part(8) or part(0)
}

internal fun fade(color: Int, alpha: Float): Int = (color and 0xFFFFFF) or ((unit(alpha) * 255 + .5f).toInt() shl 24)

private const val WHITE = -1
internal const val Ink = 0xFF3A0B18.toInt()

/** Textures made once, in code. */
internal object Felt {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    /** 256 px of short fibres, half light and half dark. Tiles without a seam. */
    val fibres: Bitmap by lazy {
        val random = Random(7)
        val tile = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(tile)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val path = Path()
        repeat(6000) {
            val x = random.nextFloat() * 256
            val y = random.nextFloat() * 256
            val a = random.nextFloat() * TAU
            val l = 3 + random.nextFloat() * 7
            val b = (random.nextFloat() - .5f) * 4
            line.color = fade(if (random.nextBoolean()) WHITE else 0x28000A, .07f + random.nextFloat() * .13f)
            line.strokeWidth = .5f + random.nextFloat() * .7f
            for (ox in intArrayOf(0, if (x < 12) 256 else if (x > 244) -256 else 0).distinct()) for (oy in intArrayOf(0, if (y < 12) 256 else if (y > 244) -256 else 0).distinct()) {
                path.rewind()
                path.moveTo(x + ox, y + oy)
                path.quadTo(x + ox + cos(a) * l / 2 + b, y + oy + sin(a) * l / 2 - b, x + ox + cos(a) * l, y + oy + sin(a) * l)
                canvas.drawPath(path, line)
            }
        }
        tile
    }

    /** Paper grain for the big colour fields. */
    val grain: Bitmap by lazy {
        val random = Random(11)
        val pixels = IntArray(128 * 128) { fade(if (random.nextBoolean()) WHITE else 0, random.nextFloat() * .075f) }
        Bitmap.createBitmap(pixels, 128, 128, Bitmap.Config.ARGB_8888)
    }

    // ----- tail bands -----

    /** [first] 0: like the others. From band [dark] on they are burnt out. */
    private data class Bands(val count: Int, val first: Int, val ink: Int, val light: Int, val dark: Int)

    private val strips = LruCache<Bands, Bitmap>(24)
    private val caps = LruCache<Int, Bitmap>(24)

    const val ACROSS = 48
    const val PAD = 10
    private const val ALONG = 40

    fun bandColor(i: Int, first: Int, ink: Int, light: Int, dark: Int): Int = when {
        i >= dark -> if (i % 2 == 1) mix(light, ink, .72f) else mix(ink, 0xFF000000.toInt(), .25f)
        i == 0 && first != 0 -> first
        i % 2 == 1 -> light
        else -> ink
    }

    fun strip(count: Int, first: Int, ink: Int, light: Int, dark: Int): Bitmap {
        val key = Bands(count, first, ink, light, min(dark, count))
        strips.get(key)?.let { return it }
        val width = ACROSS + 2 * PAD
        val bitmap = Bitmap.createBitmap(width, count * ALONG, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.6f; strokeCap = Paint.Cap.ROUND }
        for (i in 0 until count) {
            val color = bandColor(i, first, ink, light, dark)
            fill.shader = null
            fill.color = color
            val top = i * ALONG.toFloat()
            canvas.drawRect(PAD.toFloat(), top, (PAD + ACROSS).toFloat(), top + ALONG, fill)
            for (j in 0 until 14) for (side in 0..1) {
                val n = i * 31f + j + side * 7.7f
                hair.color = mix(color, if (side == 0) WHITE else Ink, .12f + .2f * hash(n + .3f))
                val x = if (side == 0) PAD + 1f else PAD + ACROSS - 1f
                val y = top + (j + hash(n)) / 14 * ALONG
                val out = (3 + hash(n + 5) * 5) * if (side == 0) -1 else 1
                canvas.drawLine(x, y, x + out, y + (hash(n + 9) - .2f) * 7, hair)
            }
        }
        shade(canvas, width.toFloat(), bitmap.height.toFloat())
        strips.put(key, bitmap)
        return bitmap
    }

    /** The round end of a tail, tip at the bottom. */
    fun cap(color: Int): Bitmap {
        caps.get(color)?.let { return it }
        val width = ACROSS + 2 * PAD
        val bitmap = Bitmap.createBitmap(width, ACROSS / 2 + PAD, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        fill.shader = null
        fill.color = color
        val r = ACROSS / 2f
        canvas.drawCircle(width / 2f, 0f, r, fill)
        val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.6f; strokeCap = Paint.Cap.ROUND }
        for (j in 0..34) {
            val a = j / 34f * TAU / 2
            val out = r + 2 + hash(j + .7f) * 5
            hair.color = mix(color, if (a > TAU / 4) WHITE else Ink, .12f + .2f * hash(j + .1f))
            canvas.drawLine(width / 2f + cos(a) * (r - 2), sin(a) * (r - 2), width / 2f + cos(a + .06f) * out, sin(a + .06f) * out, hair)
        }
        shade(canvas, width.toFloat(), bitmap.height.toFloat())
        caps.put(color, bitmap)
        return bitmap
    }

    /** Light on the ridge, dark at both sides, and fibres. Only where there is felt already. */
    private fun shade(canvas: Canvas, w: Float, h: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        paint.shader = LinearGradient(
            PAD.toFloat(), 0f, w - PAD, 0f,
            intArrayOf(fade(Ink, .16f), fade(WHITE, .24f), fade(WHITE, .06f), fade(Ink, .34f)), floatArrayOf(0f, .32f, .58f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = BitmapShader(fibres, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        canvas.drawRect(0f, 0f, w, h, paint)
    }
}
