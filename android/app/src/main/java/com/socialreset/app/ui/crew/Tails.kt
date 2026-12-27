package com.socialreset.app.ui.crew

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.reducedMotion
import com.socialreset.app.ui.today.BandDay
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Springs from nothing to [target] once it is shown, and to every later value. */
@Composable
internal fun growing(target: Float): State<Float> {
    val calm = reducedMotion()
    val value = remember { Animatable(if (calm) target else 0f) }
    LaunchedEffect(target, calm) { if (calm) value.snapTo(target) else value.animateTo(target, Springs.soft()) }
    return value.asState()
}

private fun Modifier.says(words: String?) = clearAndSetSemantics { if (words != null) contentDescription = words }

@Composable
private fun trackColor(): Color = if (LocalField.current.dark) Color.White.copy(alpha = .14f) else Dye.ink.copy(alpha = .10f)

@Composable
private fun bandInk() = if (LocalField.current.dark) Ribbon.BandNight else Ribbon.BandInk

private fun DrawScope.recess(color: Color, y: Float, thick: Float) {
    drawRoundRect(color, Offset(0f, y - thick / 2), Size(size.width, thick), CornerRadius(thick / 2))
}

/** How much of a limit is used: the tail lies in a groove as long as the whole limit. */
@Composable
fun TailBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    bands: Int = 9,
    color: Color? = null,
    knotted: Boolean = false,
    description: String? = null,
) {
    val ribbon = remember { Ribbon() }
    val grown = growing(unit(fraction))
    val track = trackColor()
    val ink = color?.toArgb() ?: bandInk()
    val light = color?.let { mix(it.toArgb(), -1, .72f) } ?: Ribbon.BandLight
    Canvas(modifier.fillMaxWidth().height(24.dp).says(description)) {
        val thick = 13.dp.toPx()
        val y = size.height / 2
        recess(track, y, thick + 5.dp.toPx())
        val inset = thick / 2 + 2.5f.dp.toPx()
        val long = (size.width - 2 * inset) * grown.value
        if (long < 1f) return@Canvas
        ribbon.clear()
        val knot = if (knotted) 7.dp.toPx() else 0f
        val turnAt = inset + long - 3 * knot
        for (i in 0..16) {
            val u = i / 16f
            ribbon.add(inset + u * (if (knotted) turnAt - inset else long), y + sin(u * 7) * 1.1f.dp.toPx())
        }
        if (knotted) {
            for (i in 1..14) {
                val a = PI.toFloat() / 2 - i / 14f * TAU
                ribbon.add(turnAt + cos(a) * knot, y - knot * .5f + sin(a) * knot * .9f)
            }
            ribbon.add(inset + long, y)
        }
        native { ribbon.draw(this, thick, (bands * grown.value).coerceAtLeast(.4f), flat = true, ink = ink, light = light) }
    }
}

/** Units rolled up: one band for each that is [done], room for the rest. */
@Composable
fun TailCoil(
    done: Int,
    total: Int,
    modifier: Modifier = Modifier,
    description: String? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val ribbon = remember { Ribbon() }
    val grown = growing(done.coerceIn(0, total.coerceAtLeast(1)).toFloat())
    val ink = bandInk()
    val groove = trackColor()
    val line = remember { Path() }
    Box(
        modifier.aspectRatio(1f).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val turns = if (total <= 16) .94f else (total / 16f).coerceAtMost(3f)
            val rolled = turns > 1
            val thick = size.width / (if (rolled) 6.4f + turns * 2.4f else 7f)
            val outer = size.width / 2 - thick * .62f
            fun lay(share: Float) {
                ribbon.clear()
                line.rewind()
                val steps = (turns * 48 * share).toInt().coerceAtLeast(2)
                for (i in 0..steps) {
                    val u = i / steps.toFloat() * share
                    val a = -TAU / 4 + u * turns * TAU
                    val r = if (rolled) outer - u * turns * thick * 1.06f else outer
                    val x = center.x + cos(a) * r
                    val y = center.y + sin(a) * r
                    ribbon.add(x, y)
                    if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
                }
            }
            lay(1f)
            // One free place for each unit, as long as they are large enough to count.
            val place = turns * TAU * outer / total.coerceAtLeast(1)
            val gaps = if (rolled) null else PathEffect.dashPathEffect(floatArrayOf(place * .56f, place * .44f), -place * .22f)
            drawPath(line, groove, style = Stroke(thick * .62f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = gaps))
            if (grown.value > .05f) {
                lay(unit(grown.value / total.coerceAtLeast(1)))
                native { ribbon.draw(this, thick, grown.value, flat = true, ink = ink) }
            }
        }
        content()
    }
}

/** A strip that fills: steps, or a pass that runs out. */
@Composable
fun TailProgress(fraction: Float, modifier: Modifier = Modifier, bands: Int = 12, description: String? = null) =
    TailBar(fraction, modifier, bands, description = description)

/** Waiting: the tail chases itself. */
@Composable
fun TailSpinner(modifier: Modifier = Modifier, description: String? = null) {
    val ribbon = remember { Ribbon() }
    val clock = remember { floatArrayOf(.6f) }
    val frame = rememberTicker { clock[0] += STEP }
    val ink = bandInk()
    Canvas(modifier.size(48.dp).says(description)) {
        frame.longValue
        val t = clock[0]
        val thick = size.minDimension * .17f
        val r = size.minDimension / 2 - thick * .62f
        val long = .55f + .28f * sin(t * 3.2f)
        ribbon.clear()
        for (i in 0..30) {
            val a = t * 4.6f + i / 30f * long * TAU
            ribbon.add(center.x + cos(a) * r, center.y + sin(a) * r)
        }
        native { ribbon.draw(this, thick, 8f * long, ink = ink) }
    }
}

/** 24 hours from left to right, the tail lies on the closed part. One band is one hour. */
@Composable
fun TailWindow(startMinute: Int, endMinute: Int, modifier: Modifier = Modifier, nowMinute: Int? = null, description: String? = null) {
    val ribbon = remember { Ribbon() }
    val grown = growing(1f)
    val track = trackColor()
    val ink = bandInk()
    val mark = LocalField.current.ink
    Canvas(modifier.fillMaxWidth().height(32.dp).says(description)) {
        val thick = 14.dp.toPx()
        val y = size.height / 2
        recess(track, y, thick + 5.dp.toPx())
        val inset = thick / 2 + 2.5f.dp.toPx()
        fun x(minute: Float) = inset + minute / 1440f * (size.width - 2 * inset)
        fun piece(from: Float, to: Float) {
            val end = lerp(from, to, grown.value)
            if (end - from < 4) return
            ribbon.clear()
            for (i in 0..8) ribbon.add(x(lerp(from, end, i / 8f)), y)
            native { ribbon.draw(this, thick, (end - from) / 60, flat = true, ink = ink, light = Hue.gold.toArgb()) }
        }
        if (endMinute > startMinute) piece(startMinute.toFloat(), endMinute.toFloat())
        else if (endMinute != startMinute) {
            piece(startMinute.toFloat(), 1440f)
            piece(0f, endMinute.toFloat())
        }
        nowMinute?.let {
            drawLine(mark, Offset(x(it.toFloat()), 1.dp.toPx()), Offset(x(it.toFloat()), size.height - 1.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** The last days as pieces of one tail: whole where it was kept, torn where an emergency pass was used, open today. */
@Composable
fun TailDays(days: List<BandDay>, labels: List<String>, modifier: Modifier = Modifier) {
    val words = days.zip(labels).map { (day, label) ->
        stringResource(
            when (day) {
                BandDay.Kept -> R.string.a_band_kept
                BandDay.Cut -> R.string.a_band_cut
                BandDay.Today -> R.string.a_band_today
                BandDay.Off -> R.string.a_band_off
                BandDay.Future -> R.string.a_band_future
            },
            label,
        )
    }.joinToString(", ")
    val ribbon = remember { Ribbon() }
    val grown = growing(1f)
    val track = trackColor()
    val ink = LocalField.current.ink
    val band = bandInk()
    Column(modifier.fillMaxWidth().says(words)) {
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            if (days.isEmpty()) return@Canvas
            val cell = size.width / days.size
            val y = size.height / 2
            val thick = 18.dp.toPx()
            days.forEachIndexed { i, day ->
                val x = cell * (i + .5f)
                val half = (cell / 2 - 3.dp.toPx() - thick / 2).coerceAtLeast(1f) * unit(grown.value * 2 - i * .12f)
                when (day) {
                    BandDay.Kept -> {
                        ribbon.clear()
                        for (k in 0..4) ribbon.add(x - half + k / 2f * half, y + sin(k * 1.4f + i) * 1.4f.dp.toPx())
                        native { ribbon.draw(this, thick, 3f, flat = true, ink = band) }
                    }
                    BandDay.Cut -> for (side in -1..1 step 2) {
                        val far = x + side * (half + thick * .3f)
                        drawLine(Dye.rust, Offset(far, y), Offset(x + side * 5.dp.toPx(), y + side * 5.dp.toPx()), 5.dp.toPx(), StrokeCap.Round)
                    }
                    BandDay.Today -> drawCircle(
                        ink, thick * .72f, Offset(x, y),
                        style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))),
                    )
                    BandDay.Off -> drawCircle(track, thick * .42f, Offset(x, y))
                    BandDay.Future -> drawCircle(track, thick * .22f, Offset(x, y))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label -> ChartLabel(label, Modifier.weight(1f), days.getOrNull(i) == BandDay.Today) }
        }
    }
}

@Composable
private fun ChartLabel(text: String, modifier: Modifier = Modifier, strong: Boolean = false) = Text(
    text,
    modifier,
    style = SrType.small.capScale(1.1f),
    color = if (strong) LocalField.current.ink else LocalField.current.inkSoft,
    fontWeight = if (strong) FontWeight.ExtraBold else null,
    textAlign = TextAlign.Center,
    maxLines = 1,
    softWrap = false,
)

/** [totalSeconds] null: a day to come. [label] may be empty. */
class TailBarData(val label: String, val totalSeconds: Long?, val limitedSeconds: Long, val description: String, val strong: Boolean = false)

/** Seconds in one band, so that the longest of the tails shows its stripes: from a minute up to an hour. */
private fun bandSeconds(longest: Long): Int = intArrayOf(60, 120, 300, 600, 1200, 1800, 3600).firstOrNull { longest <= it * 9L } ?: 3600

/** Days side by side, tails standing up. Banded: limited apps. Plain: everything else. */
@Composable
fun TailBars(bars: List<TailBarData>, modifier: Modifier = Modifier, averageSeconds: Long? = null, onClick: ((Int) -> Unit)? = null) {
    val slim = bars.size > 7
    val band = bandSeconds(bars.maxOfOrNull { it.totalSeconds ?: 0 } ?: 0)
    val top = maxOf(bars.maxOfOrNull { it.totalSeconds ?: 0 } ?: 0, averageSeconds ?: 0, 1)
    val ink = LocalField.current.ink
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            bars.forEachIndexed { i, bar ->
                Column(
                    Modifier.weight(1f)
                        .then(if (onClick != null && bar.totalSeconds != null) Modifier.clickable { onClick(i) } else Modifier)
                        .semantics(mergeDescendants = true) { contentDescription = bar.description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Standing(bar, top, band, slim, i)
                    Box(Modifier.padding(top = 6.dp).heightIn(min = 24.dp).clearAndSetSemantics { }, contentAlignment = Alignment.TopCenter) {
                        if (bar.label.isNotEmpty()) ChartLabel(bar.label, strong = bar.strong)
                    }
                }
            }
        }
        if (averageSeconds != null) Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            val y = size.height - 13.dp.toPx() - (size.height - 26.dp.toPx()) * averageSeconds / top
            drawLine(ink, Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 7.dp.toPx())))
        }
    }
}

@Composable
private fun Standing(bar: TailBarData, top: Long, band: Int, slim: Boolean, index: Int) {
    val ribbon = remember { Ribbon() }
    val total = growing((bar.totalSeconds ?: 0) / top.toFloat())
    val limited = growing(bar.limitedSeconds.coerceAtMost(bar.totalSeconds ?: 0) / top.toFloat())
    val track = trackColor()
    Canvas(Modifier.fillMaxWidth().height(160.dp)) {
        val thick = if (slim) size.width * .72f else 22.dp.toPx().coerceAtMost(size.width * .62f)
        val base = size.height - 13.dp.toPx()
        val room = size.height - 26.dp.toPx()
        if (bar.totalSeconds == null) {
            drawCircle(track, thick * .2f, Offset(center.x, base))
            return@Canvas
        }
        fun stand(share: Float, ink: Int, light: Int) {
            ribbon.clear()
            for (k in 0..8) {
                val u = k / 8f
                ribbon.add(center.x + if (slim) 0f else sin(u * 4 + index) * 1.6f.dp.toPx() * u, base - u * (room * share).coerceAtLeast(1f))
            }
            native { ribbon.draw(this, thick, (share * top / band).coerceAtLeast(.5f), flat = true, ink = ink, light = light) }
        }
        stand(total.value, Hue.aquaLo.toArgb(), Hue.aqua.toArgb())
        if (bar.limitedSeconds > 0) {
            if (slim) stand(limited.value, Hue.red.toArgb(), Hue.red.toArgb()) else stand(limited.value, Ribbon.BandInk, Ribbon.BandLight)
        }
    }
}

/** A day's total folded up: one row per hour, one band per ten minutes, or finer on a short day. Banded: limited apps. */
@Composable
fun TailHours(totalSeconds: Long, limitedSeconds: Long, modifier: Modifier = Modifier) {
    val perHour = if (totalSeconds < 1800) 30 else 6
    val rows = ceil(totalSeconds / 3600f).toInt().coerceAtLeast(1)
    val pitch = (216f / rows).coerceIn(17f, 38f)
    val words = stringResource(R.string.a_hour_rows, durationText(totalSeconds), durationText(limitedSeconds))
    val ribbon = remember { Ribbon() }
    val total = growing(totalSeconds / 3600f)
    val limited = growing(limitedSeconds.coerceAtMost(totalSeconds) / 3600f)
    Canvas(modifier.fillMaxWidth().height((rows * pitch + 4).dp).says(words)) {
        val p = pitch.dp.toPx()
        val thick = p * .62f
        val left = (p + thick) / 2
        val width = size.width - 2 * left
        fun fold(hours: Float) {
            ribbon.clear()
            for (row in 0..hours.toInt()) {
                val share = unit(hours - row)
                if (share <= 0f) break
                val y = p / 2 + row * p
                val from = if (row % 2 == 0) left else left + width
                val way = if (row % 2 == 0) 1 else -1
                for (k in 0..8) ribbon.add(from + way * width * share * k / 8f, y)
                if (hours > row + 1) for (k in 1..5) {
                    val a = k / 6f * PI.toFloat()
                    ribbon.add(from + way * (width + sin(a) * p / 2), y + p / 2 - cos(a) * p / 2)
                }
            }
        }
        native {
            if (total.value > .02f) {
                fold(total.value)
                ribbon.draw(this, thick * .8f, total.value * perHour, flat = true, ink = Hue.aquaLo.toArgb(), light = Hue.aqua.toArgb())
            }
            if (limited.value > .02f) {
                fold(limited.value)
                ribbon.draw(this, thick, limited.value * perHour, flat = true)
            }
        }
    }
}
