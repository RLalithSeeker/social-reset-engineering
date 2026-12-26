package com.socialreset.app.ui.thread

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Ease
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.reducedMotion

internal fun Modifier.drawing(description: String?): Modifier =
    if (description == null) this else semantics { contentDescription = description; role = Role.Image }

/** Runs 0 to 1 once per screen, not again after a rotation. Reduced motion: at 1 from the start. */
@Composable
private fun entrance(enabled: Boolean, millis: Int): Float {
    val still = reducedMotion()
    var done by rememberSaveable { mutableStateOf(!enabled || still) }
    val progress = remember { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!done) {
            progress.animateTo(1f, tween(millis, easing = LinearEasing))
            done = true
        }
    }
    return progress.value
}

/**
 * Two strands from both edges, tied. Fills the width it gets; 250dp high unless told otherwise.
 * With [arrive] the strands draw tight when the screen opens.
 */
@Composable
fun ReefKnot(
    slack: Float,
    modifier: Modifier = Modifier,
    left: Color = Dye.madder,
    right: Color = Dye.ink,
    arrive: Boolean = false,
    stroke: Dp = 33.dp,
    description: String? = null,
) {
    val field = LocalField.current.color
    val still = reducedMotion()
    val current by animateFloatAsState(slack, tween(if (still) 0 else 420, easing = Ease.decelerate), label = "slack")
    val time = entrance(arrive, 620)
    Canvas(
        modifier.fillMaxWidth().then(if (stroke == 33.dp) Modifier.defaultMinSize(minHeight = 250.dp) else Modifier)
            .clipToBounds().drawing(description)
            .graphicsLayer { alpha = (time * 4).coerceAtMost(1f) }
    ) {
        val w = stroke.toPx()
        val drawn = current + (1 - current) * (1 - Ease.decelerate.transform(time))
        reefKnot(center, w, drawn, size.width / 2 + w, left, right, field)
    }
}

/** After a Pass was taken: both loops let go and rest a little apart. */
@Composable
fun SlippedKnot(modifier: Modifier = Modifier, description: String? = null) {
    val time = entrance(true, 520)
    Canvas(modifier.fillMaxWidth().height(250.dp).clipToBounds().drawing(description)) {
        val w = 27.dp.toPx()
        val apart = Ease.accelerate.transform(time)
        val loopCenter = (size.width - 20.dp.toPx()) / 2 - loopReach(w, 1f) + (1 - apart) * 110.dp.toPx()
        val length = size.width
        thread(reefStrand(loopCenter, center.y, w, 1f, length, 1), Dye.madder, w)
        thread(reefStrand(size.width - loopCenter, center.y, w, 1f, length, -1), Dye.ink, w)
    }
}

/** The user's loop, open. With [waiting] the other person's strand has come half way. */
@Composable
fun WaitingKnot(waiting: Boolean, modifier: Modifier = Modifier, description: String? = null) {
    val time = entrance(waiting, 620)
    Canvas(modifier.fillMaxWidth().height(250.dp).clipToBounds().drawing(description)) {
        val w = 27.dp.toPx()
        val theirs = 80.dp.toPx()
        val cx = minOf(90.dp.toPx(), size.width - theirs - w / 2 - 20.dp.toPx() - loopReach(w, 1f))
        thread(reefStrand(cx, center.y, w, 1f, size.width, 1), Dye.madder, w)
        if (waiting) {
            val tip = size.width - theirs * Ease.decelerate.transform(time)
            for (dy in listOf(-34.dp.toPx(), 34.dp.toPx())) {
                thread(Offset(size.width + w, center.y + dy), Offset(tip, center.y + dy), Dye.indigo, w)
            }
        }
    }
}

/** The user's strand with an open loop. [dashedPartner] marks the place of the other one. */
@Composable
fun OpenLoop(modifier: Modifier = Modifier, dashedPartner: Boolean = false, description: String? = null) {
    val field = LocalField.current.color
    Canvas(modifier.fillMaxWidth().height(200.dp).clipToBounds().drawing(description)) {
        val w = 20.dp.toPx()
        val length = size.width / 2 + w
        val mine = reefStrand(center.x, center.y, w, 1f, length, 1)
        if (dashedPartner) {
            drawPath(
                reefStrand(center.x, center.y, w, 1f, length, -1), Dye.outline,
                style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 15.dp.toPx()))),
            )
            thread(mine, field, 30.dp.toPx())
        }
        thread(mine, Dye.madder, w)
    }
}

/** One thread with a single loop, holding nothing. */
@Composable
fun LooseThread(modifier: Modifier = Modifier, description: String? = null) {
    Canvas(modifier.fillMaxWidth().height(170.dp).clipToBounds().drawing(description)) {
        val d = 1.dp.toPx()
        fun x(v: Float) = center.x + (v - 206) * d
        val path = Path().apply {
            moveTo(-20 * d, 140 * d)
            lineTo(x(176f), 140 * d)
            cubicTo(x(262f), 140 * d, x(276f), 104 * d, x(276f), 78 * d)
            arcTo(androidx.compose.ui.geometry.Rect(x(164f), 22 * d, x(276f), 134 * d), 0f, -180f, false)
            cubicTo(x(164f), 104 * d, x(178f), 140 * d, x(264f), 140 * d)
            lineTo(size.width + 20 * d, 140 * d)
        }
        thread(path, Dye.madder, 20 * d)
    }
}

/** Emergency: one strand from edge to edge, cut in the middle. */
@Composable
fun CutStrand(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(130.dp).clipToBounds()) {
        val d = 1.dp.toPx()
        half(d, -1, 82f, 44f)
        half(d, 1, 48f, 86f)
    }
}

private fun DrawScope.half(d: Float, side: Int, y: Float, tipY: Float) = thread(
    Path().apply {
        moveTo(center.x + side * (size.width / 2 + 10 * d), y * d)
        lineTo(center.x + side * 50 * d, y * d)
        lineTo(center.x + side * 20 * d, tipY * d)
    },
    Dye.ink, 24 * d,
)
