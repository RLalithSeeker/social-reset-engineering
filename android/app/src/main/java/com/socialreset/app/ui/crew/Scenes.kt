package com.socialreset.app.ui.crew

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.LocalField
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class SceneKind(internal val field: Field) {
    Day(Field.Day), Night(Field.Night), Block(Field.Block), Pass(Field.Pass), Hold(Field.Hold), Limits(Field.Limits), People(Field.People)
}

internal val GrainBrush by lazy { ShaderBrush(ImageShader(Felt.grain.asImageBitmap(), TileMode.Repeated, TileMode.Repeated)) }

/** A place with weather. Sets [LocalField]; goes behind the system bars. */
@Composable
fun Scene(kind: SceneKind, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) =
    CompositionLocalProvider(LocalField provides kind.field) {
        Box(modifier) {
            Weather(kind, Modifier.matchParentSize())
            content()
        }
    }

/**
 * Slow things only, kept as one picture on the GPU that is painted a few times a second. In the frames between, the Keeper
 * moves in front of a finished picture instead of a gradient, a glow, stars and grain.
 */
@Composable
internal fun Weather(kind: SceneKind, modifier: Modifier) {
    val clock = remember { floatArrayOf(3f) }
    val sky = remember { Sky() }
    val frame = rememberTicker(kind, everyMillis = if (kind == SceneKind.Pass) 33 else 66) { clock[0] += STEP }
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        frame.longValue
        val t = clock[0]
        drawRect(kind.field.brush)
        when (kind) {
            SceneKind.Day -> {
                sun(Offset(size.width * .72f, size.height * .52f), size.width * .25f, t)
                native { sky.clouds(this, size.width, size.height, t, 3, .8f) }
            }
            SceneKind.Night -> {
                stars(t, 34, .8f)
                moon(Offset(size.width * .22f, size.height * .42f), size.width * .105f)
            }
            SceneKind.Block, SceneKind.Hold -> {
                pool(Color(0xFF5FD0CC), if (kind == SceneKind.Block) .26f else .13f, .5f)
                stars(t, 16, .28f)
            }
            SceneKind.Pass -> {
                rays(t)
                pool(Color.White, .55f, .5f)
            }
            SceneKind.Limits -> for (i in 2 downTo 1) {
                drawCircle(Color.White.copy(alpha = .25f), size.width * (.2f + .1f * i + .008f * sin(t + i)), Offset(size.width * .76f, size.height * .2f))
            }
            SceneKind.People -> drawCircle(Color.White.copy(alpha = .3f), size.width * (.46f + .01f * sin(t * .8f)), Offset(size.width / 2, size.height * .45f))
        }
        drawRect(GrainBrush)
    }
}

private fun DrawScope.sun(at: Offset, r: Float, t: Float) {
    for (i in 3 downTo 1) drawCircle(Hue.goldHi.copy(alpha = .20f), r * (.93f + i * .34f + .03f * sin(t * .9f + i)), at)
    drawCircle(Hue.gold, r, at)
    drawCircle(Hue.goldHi.copy(alpha = .55f), r * .8f, at - Offset(r * .1f, r * .1f))
}

private fun DrawScope.moon(at: Offset, r: Float) {
    drawCircle(Hue.goldHi.copy(alpha = .10f), r * 1.8f, at)
    drawCircle(Hue.goldHi, r, at)
    drawCircle(Color(0xFF07333F), r * .9f, at + Offset(r * .42f, -r * .28f))
}

private fun DrawScope.stars(t: Float, count: Int, strength: Float) {
    for (i in 0 until count) {
        val bright = .25f + .5f * kotlin.math.abs(sin(t * .8f + i))
        drawCircle(
            Hue.cream.copy(alpha = bright * strength), density * (.8f + hash(i + 9f) * 1.3f),
            Offset(hash(i.toFloat()) * size.width, hash(i + 50f) * size.height * .92f),
        )
    }
}

/** Light that falls on the middle of the stage. */
private fun DrawScope.pool(color: Color, strength: Float, y: Float) {
    val at = Offset(size.width / 2, size.height * y)
    val r = max(size.width, size.height) * .46f
    drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(color.copy(alpha = strength), color.copy(alpha = 0f)), at, r), r, at)
}

private fun DrawScope.rays(t: Float) {
    val at = Offset(size.width / 2, size.height * .5f)
    val far = size.width + size.height
    for (i in 0 until 9) {
        val a = Math.toDegrees((i / 9f * TAU + t * .05f).toDouble()).toFloat()
        drawArc(
            Color.White.copy(alpha = .13f), a, 18f, true, at - Offset(far, far), androidx.compose.ui.geometry.Size(2 * far, 2 * far),
        )
    }
}

/** Clouds from one picture. */
internal class Sky {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val box = RectF()

    fun clouds(canvas: Canvas, w: Float, h: Float, t: Float, count: Int, strength: Float, dx: Float = 0f, dy: Float = 0f) {
        val wide = min(w, h * 1.4f) * .52f
        for (i in 0 until count) {
            val s = wide * (.75f + .16f * i)
            val near = .42f + i * .07f
            val x = wrap(i * w * .46f + t * w * (.012f + .005f * i) - dx * near, w + s) - s
            val y = wrap(i * h * .31f + h * .10f - dy * near, h + s) - s * .45f
            paint.alpha = (strength * (.62f + .1f * i) * 255).toInt().coerceIn(0, 255)
            box.set(x, y, x + s, y + s * .52f)
            canvas.drawBitmap(cloud, null, box, paint)
        }
    }

    private fun wrap(v: Float, m: Float) = ((v % m) + m) % m

    companion object {
        private val cloud: Bitmap by lazy {
            val bitmap = Bitmap.createBitmap(400, 208, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 20f, 0f, 190f, 0xFFFFFFFF.toInt(), 0xFFFFF1D8.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(12f, 118f, 388f, 186f, 34f, 34f, paint)
            for ((x, y, r) in listOf(Triple(76f, 126f, 52f), Triple(140f, 94f, 72f), Triple(220f, 84f, 78f), Triple(300f, 112f, 60f))) canvas.drawCircle(x, y, r, paint)
            // Light in each puff.
            for ((x, y, r) in listOf(Triple(128f, 78f, 58f), Triple(208f, 64f, 60f), Triple(292f, 98f, 44f))) {
                paint.shader = RadialGradient(x, y, r, fade(-1, .9f), fade(-1, 0f), Shader.TileMode.CLAMP)
                canvas.drawCircle(x, y, r, paint)
            }
            bitmap
        }
    }
}

