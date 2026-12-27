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

    private data class Key(val look: KeeperLook, val dark: Boolean, val fine: Boolean)

    private val bodies = LruCache<Key, Body>(14)

    fun bodyOrNull(look: KeeperLook, dark: Boolean, fine: Boolean): Body? = bodies.get(Key(look, dark, fine))

    fun body(look: KeeperLook, dark: Boolean, fine: Boolean): Body {
        val key = Key(look, dark, fine)
        return bodies.get(key) ?: Body(look, dark, if (fine) 3f else 1.5f).also { bodies.put(key, it) }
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

/** A furry body as one picture, with the numbers that tie each point of its mesh to the soft ring. */
internal class Body(val look: KeeperLook, val dark: Boolean, private val density: Float) {
    private val restX: FloatArray
    private val restY: FloatArray
    private val left: Float
    private val top = -look.h - 12
    private val right: Float
    private val bottom = 9f

    val verts = FloatArray((COLS + 1) * (ROWS + 1) * 2)
    private val near = IntArray(verts.size / 2)
    private val share = FloatArray(verts.size / 2)
    private val depth = FloatArray(verts.size / 2)

    val base = look.base.toArgb()
    val lit = look.lit.toArgb()
    val shade = look.shade.toArgb()

    // Shaders in the local space of their part: the canvas moves, they never change.
    val muzzle: Shader
    val eyeball: Shader
    val mitten: Shader
    val arm: Shader
    val foot: Shader
    val lidFill: Shader
    val cheek: Shader
    val ground: Shader
    val armEdge = LinearGradient(0f, 0f, 1f, 0f, intArrayOf(fade(shade, 0f), fade(shade, .55f), fade(shade, .8f)), floatArrayOf(.05f, .5f, 1f), Shader.TileMode.CLAMP)
    val bitmap: Bitmap

    init {
        val shape = Rig(look)
        restX = shape.restX
        restY = shape.restY
        right = restX.max() + 12
        left = -right
        val h = look.h
        val w = look.w
        val cream = Hue.cream.toArgb()
        val ink = Ink
        val clamp = Shader.TileMode.CLAMP
        val mw = w * .16f
        muzzle = RadialGradient(-6f, -8f, mw * 1.6f, mix(lit, cream, .72f), mix(lit, cream, .4f), clamp)
        eyeball = RadialGradient(-3f, -4f, look.eye * 1.4f, intArrayOf(WHITE, 0xFFFFF6EC.toInt(), 0xFFF0CDBE.toInt()), null, clamp)
        val r = min(w * .145f, 24f) * .62f
        mitten = RadialGradient(-2f, -r * .5f, r * 2.1f, mix(shade, ink, .1f), mix(shade, ink, .75f), clamp)
        arm = LinearGradient(-w * .62f, -h * .75f, w * .62f, 0f, intArrayOf(mix(base, lit, .55f), base, mix(base, shade, .45f)), null, clamp)
        foot = LinearGradient(0f, -14f, 0f, 8f, mix(shade, ink, .35f), mix(shade, ink, .7f), clamp)
        lidFill = LinearGradient(0f, -look.eye * 2.1f, 0f, 0f, base, mix(base, shade, .42f), clamp)
        cheek = RadialGradient(0f, 0f, 12f, fade(Hue.pink.toArgb(), .55f), fade(Hue.pink.toArgb(), 0f), clamp)
        val under = if (dark) 0xFF011217.toInt() else Hue.tealDk.toArgb()
        ground = RadialGradient(0f, 0f, 1f, intArrayOf(fade(under, .42f), fade(under, .26f), fade(under, 0f)), floatArrayOf(0f, .45f, 1f), clamp)
        bitmap = bake()
        tie()
    }

    private fun outline(path: Path, ox: Float = 0f, oy: Float = 0f) {
        path.rewind()
        for (i in 0 until RING) {
            val b = (i + 1) % RING
            val mx = (restX[i] + restX[b]) / 2 + ox
            val my = (restY[i] + restY[b]) / 2 + oy
            if (i == 0) path.moveTo((restX[RING - 1] + restX[0]) / 2 + ox, (restY[RING - 1] + restY[0]) / 2 + oy)
            path.quadTo(restX[i] + ox, restY[i] + oy, mx, my)
        }
        path.close()
    }

    private fun bake(): Bitmap {
        val w = look.w
        val h = look.h
        val fullW = right - left
        val fullH = bottom - top
        val picture = Bitmap.createBitmap(ceil(fullW * density).toInt(), ceil(fullH * density).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.scale(picture.width / fullW, picture.height / fullH)
        canvas.translate(-left, -top)
        val clamp = Shader.TileMode.CLAMP
        val path = Path()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val skin = RadialGradient(-w * .24f, -h * .84f, h * 1.18f, intArrayOf(lit, base, base, shade), floatArrayOf(0f, .34f, .72f, 1f), clamp)

        // The coat at the edge, two layers of hair in the colour of the skin under it.
        val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        for (layer in 0..1) {
            hair.shader = LinearGradient(-w * .4f, -h, w * .4f, 0f, intArrayOf(mix(lit, base, .25f - .25f * layer), base, shade), null, clamp)
            hair.strokeWidth = if (layer == 0) 1.7f else 1.1f
            for (i in 0 until RING) for (j in 0 until 16) {
                val f = j / 16f - .5f
                val m = i * 16f + j + layer * 777
                val a = (i + RING - 1) % RING
                val b = (i + 1) % RING
                var nx = restY[b] - restY[a]
                var ny = -(restX[b] - restX[a])
                val l = hypot(nx, ny).coerceAtLeast(1f)
                nx /= l; ny /= l
                val k = if (f < 0) a else b
                val part = kotlin.math.abs(f)
                val px = lerp(restX[i], restX[k], part) * .965f
                val py = (lerp(restY[i], restY[k], part) + h / 2) * .965f - h / 2
                val turn = (hash(m) - .5f) * 1.3f + .15f
                val long = 2.2f + hash(m + .5f) * (4.2f + layer * 1.5f)
                canvas.drawLine(px, py, px + (nx * cos(turn) - ny * sin(turn)) * long, py + (nx * sin(turn) + ny * cos(turn)) * long, hair)
            }
        }
        outline(path)
        fill.shader = skin
        canvas.drawPath(path, fill)
        canvas.save()
        canvas.clipPath(path)
        fill.shader = LinearGradient(-w * .2f, -h, w * .5f, 0f, intArrayOf(fade(shade, 0f), fade(shade, .62f)), floatArrayOf(.45f, 1f), clamp)
        canvas.drawRect(left, top, right, bottom, fill)
        val bounce = (if (dark) Hue.teal else Hue.aquaHi).toArgb()
        fill.shader = LinearGradient(0f, -h * .30f, 0f, 0f, fade(bounce, 0f), fade(bounce, if (dark) .42f else .30f), clamp)
        canvas.drawRect(left, top, right, bottom, fill)

        // Hair on the body itself, lying down and outwards.
        hair.shader = null
        val random = Random(look.w.toInt())
        repeat(900) {
            val x = (random.nextFloat() - .5f) * w
            val y = -random.nextFloat() * h
            val bright = random.nextFloat() < .55f - x / w * .5f + (-y / h - .5f) * .5f
            hair.color = fade(if (bright) mix(lit, WHITE, .35f) else shade, if (bright) .20f else .26f)
            hair.strokeWidth = .6f + random.nextFloat() * .6f
            val fall = 3 + random.nextFloat() * 4
            canvas.drawLine(x, y, x + x / w * fall * 1.6f + (random.nextFloat() - .5f) * 2, y + fall, hair)
        }
        fill.shader = BitmapShader(Felt.fibres, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(Matrix().apply { setScale(.5f, .5f) }) }
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
        canvas.drawRect(left, top, right, bottom, fill)
        canvas.drawRect(left, top, right, bottom, fill)
        fill.xfermode = null

        // Rim light, top left.
        val rim = if (dark) 0xFFE6C9 else 0xFFFFFF
        val strength = if (dark) .46f else .38f
        outline(path, 4f, 5f)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 9f }
        edge.shader = LinearGradient(
            -w * .5f, -h, w * .25f, -h * .25f, intArrayOf(fade(rim, strength), fade(rim, strength * .25f), fade(rim, 0f)), floatArrayOf(0f, .55f, 1f), clamp,
        )
        canvas.drawPath(path, edge)
        canvas.restore()
        return picture
    }

    /** For each mesh point: between which two ring points it lies and how much it follows them. */
    private fun tie() {
        val cy = -look.h / 2
        val angles = FloatArray(RING) { atan2(restY[it] - cy, restX[it]) }
        for (n in near.indices) {
            val x = meshX(n)
            val y = meshY(n) - cy
            val angle = atan2(y, x)
            var best = 0
            var gap = 0f
            for (i in 0 until RING) {
                val b = (i + 1) % RING
                val span = turn(angles[b] - angles[i])
                val into = turn(angle - angles[i])
                if (into <= span) {
                    best = i
                    gap = if (span > 0) into / span else 0f
                    break
                }
            }
            val b = (best + 1) % RING
            val rim = hypot(lerp(restX[best], restX[b], gap), lerp(restY[best], restY[b], gap) - cy)
            near[n] = best
            share[n] = gap
            depth[n] = min(1f, hypot(x, y) / max(1f, rim))
        }
    }

    private fun turn(a: Float): Float {
        val r = a % TAU
        return if (r < 0) r + TAU else r
    }

    private fun meshX(n: Int) = lerp(left, right, n % (COLS + 1) / COLS.toFloat())
    private fun meshY(n: Int) = lerp(top, bottom, n / (COLS + 1) / ROWS.toFloat())

    /** Lays the picture over the body as it is bent now. */
    fun fit(rig: Rig) {
        for (n in near.indices) {
            rig.bend(meshX(n), meshY(n))
            val a = near[n]
            val b = (a + 1) % RING
            verts[2 * n] = rig.outX + lerp(rig.ringX[a], rig.ringX[b], share[n]) * depth[n]
            verts[2 * n + 1] = rig.outY + lerp(rig.ringY[a], rig.ringY[b], share[n]) * depth[n]
        }
    }

    companion object {
        const val COLS = 8
        const val ROWS = 10
    }
}
