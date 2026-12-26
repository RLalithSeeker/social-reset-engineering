package com.socialreset.app.ui.thread

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Pixel geometry of the thread, ported from prototype.html. Every measure is a multiple of the stroke width. */

fun DrawScope.thread(path: Path, color: Color, width: Float) =
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))

internal fun DrawScope.thread(from: Offset, to: Offset, color: Color, width: Float) =
    drawLine(color, from, to, width, StrokeCap.Round)

/** The strip a crossing strand cuts out of the one below. */
internal const val HALO = 1.42f

/** One strand of the reef knot. [slack] 0 tight, 1 loose; [side] 1 comes from the left, -1 from the right. */
internal fun reefStrand(cx: Float, cy: Float, w: Float, slack: Float, length: Float, side: Int): Path {
    val h = w * (1.25f + .1f * slack)
    val top = h + w * (1.3f + 1.1f * slack)
    val q = w * (1.25f + .55f * slack)
    val e = q + w * (.1f + .9f * slack)
    val c = e + top * 1.3f
    fun x(v: Float) = cx + side * v
    fun y(v: Float) = cy + v
    return Path().apply {
        moveTo(x(-length), y(-h))
        lineTo(x(-q), y(-h))
        cubicTo(x(0f), y(-h), x(0f), y(-top), x(q), y(-top))
        lineTo(x(e), y(-top))
        cubicTo(x(c), y(-top), x(c), y(top), x(e), y(top))
        lineTo(x(q), y(top))
        cubicTo(x(0f), y(top), x(0f), y(h), x(-q), y(h))
        lineTo(x(-length), y(h))
    }
}

/** How far the loop of a strand reaches past the centre, stroke included. */
internal fun loopReach(w: Float, slack: Float): Float {
    val top = w * (2.55f + 1.2f * slack)
    return w * (1.35f + 1.45f * slack) + .98f * top + w / 2
}

/** The two pieces of the right strand that pass over the left one. */
private fun reefCrossings(cx: Float, cy: Float, w: Float, slack: Float): List<Path> {
    val h = w * (1.25f + .1f * slack)
    val top = h + w * (1.3f + 1.1f * slack)
    val q = w * (1.25f + .55f * slack)
    return listOf(-1, 1).map { v ->
        Path().apply {
            for (i in 0..8) {
                val t = .2f + .6f * i / 8
                val u = 1 - t
                val x = cx + q * u * u * u - q * t * t * t
                val y = cy + v * (h * (u * u * u + 3 * u * u * t) + top * (3 * u * t * t + t * t * t))
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
    }
}

internal fun DrawScope.reefKnot(center: Offset, w: Float, slack: Float, length: Float, left: Color, right: Color, field: Color) {
    val a = reefStrand(center.x, center.y, w, slack, length, 1)
    thread(reefStrand(center.x, center.y, w, slack, length, -1), right, w)
    thread(a, field, w * HALO)
    thread(a, left, w)
    reefCrossings(center.x, center.y, w, slack).forEach {
        drawPath(it, field, style = Stroke(w * HALO, cap = StrokeCap.Butt, join = StrokeJoin.Round))
        thread(it, right, w)
    }
}

/** Spiral from the outside in; only the first [fraction] of it. */
internal fun coilPath(center: Offset, inner: Float, outer: Float, turns: Float, fraction: Float): Path = Path().apply {
    val steps = max(2, ceil(turns * 48 * fraction).toInt())
    for (i in 0..steps) {
        val t = fraction * i / steps
        val angle = -PI / 2 + t * turns * 2 * PI
        val r = outer - (outer - inner) * t
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

/** One thread folded into rows of [width]; [rows] may end inside a row. */
internal fun foldedPath(x: Float, y: Float, width: Float, pitch: Float, rows: Float): Path = Path().apply {
    moveTo(x, y)
    for (i in 0 until ceil(rows).toInt()) {
        val part = (rows - i).coerceAtMost(1f)
        val rightward = i % 2 == 0
        val rowY = y + i * pitch
        val end = if (rightward) x + width * part else x + width - width * part
        lineTo(end, rowY)
        if (rows > i + 1) {
            arcTo(Rect(end - pitch / 2, rowY, end + pitch / 2, rowY + pitch), -90f, if (rightward) 180f else -180f, false)
        }
    }
}

/** Three slanted wraps: held. */
internal fun DrawScope.wraps(x: Float, y: Float, w: Float, color: Color, tall: Float = 1f) {
    for (i in -1..1) {
        val mid = x + i * w * 1.25f
        thread(Offset(mid - w * .45f, y + w * 1.9f * tall), Offset(mid + w * .45f, y - w * 1.9f * tall), color, w)
    }
}

/** Lets a drawing run past the side margin of the screen. */
fun Modifier.bleed(margin: Dp = 20.dp): Modifier = fillMaxWidth().layout { measurable, constraints ->
    val extra = margin.roundToPx() * 2
    val width = constraints.maxWidth + extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}
