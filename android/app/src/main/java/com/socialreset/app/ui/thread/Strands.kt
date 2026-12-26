package com.socialreset.app.ui.thread

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.ui.kit.durationText
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import kotlin.math.ceil

/** Stroke that leaves a readable hole in the middle however many turns there are. */
internal fun coilStroke(box: Float, turns: Float, wanted: Float): Float =
    minOf(wanted, (box / 2 - 1 - box * .28f) / (turns * HALO + .5f))

/** A focus session: the length of the thread is its time. Square; [content] sits in the middle. */
@Composable
fun Coil(
    turns: Float,
    fraction: Float,
    modifier: Modifier = Modifier,
    stroke: Dp? = null,
    track: Color = Dye.sunken,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().drawing(description)) {
            val wanted = stroke?.toPx() ?: (size.width * (if (turns <= 3f) 14f else 11f) / 336f)
            val w = coilStroke(size.width, turns, wanted)
            val outer = size.width / 2 - w / 2 - 1.dp.toPx()
            val inner = outer - turns * w * HALO
            thread(coilPath(center, inner, outer, turns, 1f), track, w)
            if (fraction > 0f) thread(coilPath(center, inner, outer, turns, fraction.coerceAtMost(1f)), Dye.madder, w)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** Today's total, one row per hour. Thick is limited apps, thin is everything. */
@Composable
fun HourRows(totalSeconds: Long, limitedSeconds: Long, modifier: Modifier = Modifier) {
    val total = totalSeconds / 3600f
    val limited = limitedSeconds.coerceAtMost(totalSeconds) / 3600f
    val rows = ceil(total).toInt().coerceAtLeast(1)
    val pitch = (204f / rows).coerceIn(15f, 34f)
    val stroke = pitch * .52f
    val words = stringResource(R.string.a_hour_rows, durationText(totalSeconds), durationText(limitedSeconds))
    Canvas(modifier.fillMaxWidth().height(((rows - 1) * pitch + stroke + 4).dp).drawing(words)) {
        val p = pitch.dp.toPx()
        val w = stroke.dp.toPx()
        val x = (p + w) / 2
        val y = w / 2 + 2.dp.toPx()
        val width = size.width - 2 * x
        thread(foldedPath(x, y, width, p, rows.toFloat()), Dye.sunken, w)
        if (total > 0) thread(foldedPath(x, y, width, p, total), Dye.outline, w * .45f)
        if (limited > 0) thread(foldedPath(x, y, width, p, limited), Dye.madder, w)
    }
}

/** How much of something is used. Decorative: always put the numbers next to it. */
@Composable
fun UsageStrand(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = Dye.madder,
    track: Color = Dye.sunken,
    wraps: Boolean = true,
) {
    Canvas(modifier.fillMaxWidth().height(18.dp)) {
        val d = 1.dp.toPx()
        val start = 5 * d
        val full = wraps && fraction >= 1f
        val end = size.width - (if (full) 22 else 5) * d
        thread(Offset(start, center.y), Offset(size.width - 5 * d, center.y), track, 8 * d)
        if (fraction > 0f) {
            val to = (start + (end - start) * fraction.coerceAtMost(1f)).coerceAtLeast(6 * d)
            thread(Offset(start, center.y), Offset(to, center.y), color, 8 * d)
        }
        if (full) wraps(size.width - 12 * d, center.y, 4.2f * d, Dye.ink)
    }
}

/** 24 hours from left to right with the closed window on it. */
@Composable
fun WindowStrand(startMinute: Int, endMinute: Int, modifier: Modifier = Modifier, nowMinute: Int? = null, track: Color = Dye.sunken) {
    Canvas(modifier.fillMaxWidth().height(28.dp)) {
        val d = 1.dp.toPx()
        fun x(minute: Int) = 6 * d + minute / 1440f * (size.width - 12 * d)
        thread(Offset(6 * d, center.y), Offset(size.width - 6 * d, center.y), track, 4 * d)
        val pieces = if (endMinute > startMinute) listOf(startMinute to endMinute) else listOf(startMinute to 1440, 0 to endMinute)
        pieces.filter { it.first != it.second }.forEach { (from, to) ->
            thread(Offset(x(from), center.y), Offset(x(to), center.y), Dye.ink, 12 * d)
        }
        nowMinute?.let { thread(Offset(x(it), 1.5f * d), Offset(x(it), size.height - 1.5f * d), Dye.madder, 3 * d) }
    }
}

enum class BandDay { Kept, Cut, Today, Off, Future }

/** Kept days on one line: a wrap per kept day, a cut for an Emergency pass, an open loop for today. */
@Composable
fun KeptBand(days: List<BandDay>, labels: List<String>, modifier: Modifier = Modifier) {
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
    Column(modifier.clearAndSetSemantics { contentDescription = words }) {
        Canvas(Modifier.fillMaxWidth().height(34.dp)) {
            val d = 1.dp.toPx()
            val cell = size.width / days.size
            val y = 20 * d
            val line = Path().apply {
                moveTo(6 * d, y)
                days.forEachIndexed { i, day ->
                    val x = cell * (i + .5f)
                    when (day) {
                        BandDay.Cut -> {
                            lineTo(x - 9 * d, y); lineTo(x - 5 * d, y - 7 * d)
                            moveTo(x + 5 * d, y + 7 * d); lineTo(x + 9 * d, y)
                        }
                        BandDay.Today -> {
                            lineTo(x - 6 * d, y)
                            cubicTo(x + 12 * d, y, x + 10 * d, 4 * d, x, 4 * d)
                            cubicTo(x - 10 * d, 4 * d, x - 12 * d, y, x + 6 * d, y)
                        }
                        else -> Unit
                    }
                }
                lineTo(size.width - 6 * d, y)
            }
            thread(line, Dye.leaf, 4 * d)
            days.forEachIndexed { i, day -> if (day == BandDay.Kept) wraps(cell * (i + .5f), y, 4 * d, Dye.leaf, 1.2f) }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { ChartLabel(it, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun ChartLabel(text: String, modifier: Modifier = Modifier, strong: Boolean = false) = Text(
    text,
    modifier,
    style = SrType.small.capScale(1.1f),
    color = if (strong) Dye.ink else Dye.inkSoft,
    fontWeight = if (strong) FontWeight.Bold else null,
    textAlign = TextAlign.Center,
    maxLines = 1,
    softWrap = false,
)

/** [totalSeconds] null: a day to come. [label] may be empty. */
data class UprightBar(
    val label: String,
    val totalSeconds: Long?,
    val limitedSeconds: Long,
    val description: String,
    val strong: Boolean = false,
)

/** Days side by side, hanging threads. Up to 7 are thick and can be tapped; a month is slim. */
@Composable
fun UprightStrands(bars: List<UprightBar>, averageSeconds: Long?, modifier: Modifier = Modifier, onClick: ((Int) -> Unit)? = null) {
    val slim = bars.size > 7
    val top = maxOf(bars.maxOfOrNull { it.totalSeconds ?: 0 } ?: 0, averageSeconds ?: 0, 1)
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            bars.forEachIndexed { i, bar ->
                Column(
                    Modifier.weight(1f)
                        .then(if (onClick != null && bar.totalSeconds != null) Modifier.clickable { onClick(i) } else Modifier)
                        .semantics(mergeDescendants = true) { contentDescription = bar.description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                        val d = 1.dp.toPx()
                        val base = 141 * d
                        fun y(seconds: Long) = base - 128 * d * seconds / top
                        val total = bar.totalSeconds
                        val thick = if (slim) minOf(7 * d, size.width * .7f) else 17 * d
                        when {
                            total == null -> thread(Offset(center.x, base), Offset(center.x, base - 1), Dye.outline, 5 * d)
                            slim -> thread(Offset(center.x, base), Offset(center.x, y(total)), Dye.madder, thick)
                            else -> {
                                thread(Offset(center.x, base), Offset(center.x, y(total)), Dye.outline, 7 * d)
                                if (bar.limitedSeconds > 0) {
                                    thread(Offset(center.x, base), Offset(center.x, y(bar.limitedSeconds)), Dye.madder, thick)
                                }
                            }
                        }
                    }
                    Box(Modifier.padding(top = 6.dp).heightIn(min = 24.dp).clearAndSetSemantics { }, contentAlignment = Alignment.TopCenter) {
                        if (bar.label.isNotEmpty()) ChartLabel(bar.label, Modifier.wide(slim), bar.strong)
                    }
                }
            }
        }
        if (averageSeconds != null) {
            Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                val d = 1.dp.toPx()
                val y = 141 * d - 128 * d * averageSeconds / top
                drawLine(
                    Dye.ink, Offset(0f, y), Offset(size.width, y), 1.5f * d, StrokeCap.Round,
                    PathEffect.dashPathEffect(floatArrayOf(2 * d, 6 * d)),
                )
            }
        }
    }
}

/** Labels of slim bars are wider than their bar. */
private fun Modifier.wide(slim: Boolean) = if (slim) bleed(12.dp) else this

/** Onboarding progress as one growing strand. */
@Composable
fun StepStrand(step: Int, of: Int, modifier: Modifier = Modifier) {
    val words = stringResource(R.string.a_step_of, step, of)
    Canvas(modifier.fillMaxWidth().height(18.dp).drawing(words)) {
        val d = 1.dp.toPx()
        val width = size.width - 12 * d
        thread(Offset(6 * d, center.y), Offset(6 * d + width, center.y), Dye.sunken, 8 * d)
        thread(Offset(6 * d, center.y), Offset(6 * d + width * step / of, center.y), Dye.madder, 8 * d)
    }
}
