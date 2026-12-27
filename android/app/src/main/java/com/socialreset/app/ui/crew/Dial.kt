package com.socialreset.app.ui.crew

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.RepeatButton
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.reducedMotion
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** Next multiple of [step] in the direction of [by], inside [range]. */
internal fun stepped(value: Int, by: Int, step: Int, range: IntRange): Int {
    val next = if (by > 0) Math.floorDiv(value, step) * step + step else -Math.floorDiv(-value, step) * step - step
    return next.coerceIn(range)
}

/** The nearest step of [range]. The ends count as steps too. */
internal fun snapped(value: Float, step: Int, range: IntRange): Int = ((value / step).roundToInt() * step).coerceIn(range)

/**
 * How long the tail is, is how long the limit is. Pull it, or use the buttons. One band is one step. The number stands on its
 * words and grows with the tail; [corner] is the free place above it, for what the limit is about.
 */
@Composable
fun TailDial(
    minutes: Int,
    onChange: (Int) -> Unit,
    look: KeeperLook,
    label: String,
    text: String,
    modifier: Modifier = Modifier,
    range: IntRange = 5..180,
    step: Int = 5,
    usualMinutes: Int? = null,
    usualLabel: String? = null,
    corner: @Composable () -> Unit = {},
) {
    val calm = reducedMotion()
    val body = rememberBody(look, LocalField.current.dark)
    val painter = remember { Painter() }
    val digits = rememberDigits(420f, 28f)
    val haptics = rememberHaptics()
    val change by rememberUpdatedState(onChange)
    val now by rememberUpdatedState(minutes)
    var dragging by remember { mutableStateOf(false) }
    val length = remember { Spring(if (calm) minutes.toFloat() else 0f, 300f, 20f) }
    val over = remember { floatArrayOf(0f) }
    remember(digits, minutes) { digits.show(minutes.toString(), up = minutes > (digits.text.toIntOrNull() ?: 0), snap = dragging) }
    BoxWithConstraints(modifier.fillMaxWidth().height(460.dp)) {
        val wide = maxWidth.value
        val high = maxHeight.value
        // Far from the edge of the screen, and with room for the mark of the usual time on its right.
        val tailX = wide - 78
        val ledge = 134f
        val top = ledge + 14
        val perMinute = (high - top - 34) / range.last
        val rig = remember {
            Rig(look, calm).apply {
                raw(tailX, ledge)
                pin = Pin(tailX, top + 2, damp = .5f)
                settle()
            }
        }
        SideEffect {
            rig.become(look)
            rig.raw(tailX, ledge)
            if (!dragging) length.to = minutes.toFloat()
        }
        val frame = rememberTicker(minutes, restless = dragging) {
            if (!dragging) {
                length.step(calm)
                over[0] *= exp(-STEP * 14)
            }
            val low = length.to <= range.first
            val tip = top + length.v * perMinute + over[0]
            rig.pin?.let {
                it.x = tailX
                it.y = tip
                it.side = if (calm) 0f else 3 * sin(rig.t * 1.4f)
            }
            rig.bands = (length.v / step).coerceAtLeast(.4f)
            rig.mood = if (over[0] > 2 || dragging && length.v > range.last * .7f) Mood.Strain else Mood.Calm
            rig.hands = when {
                over[0] > 2 -> Hands.Up
                dragging -> Hands.Grab
                low -> Hands.Cover
                else -> Hands.Sit
            }
            rig.squashTo = if (dragging) 1 + over[0] * .004f else Float.NaN
            rig.gazeX = if (dragging) 0f else Float.NaN
            rig.gazeY = if (dragging) 1f else Float.NaN
            rig.step()
            digits.step()
        }
        val density = LocalDensity.current
        val ink = LocalField.current.ink
        val red = Hue.red.toArgb()
        val edge = Hue.redLo.toArgb()
        val scaleRight = tailX - 34
        // Marks and hours keep their distance however long the range is.
        val mark = listOf(15, 30, 60, 120).firstOrNull { it * perMinute >= 13 } ?: 240
        val hours = listOf(1, 2, 3, 4, 6).firstOrNull { it * 60 * perMinute >= 30 } ?: 12
        // From the bottom up: buttons, words, and on them the number. Even a small one is the biggest thing here.
        val room = scaleRight - 58
        val stand = high - 48 - 16 - 30 - 12
        val most = (stand - 84).coerceAtLeast(120f)
        val least = (most * .62f).coerceAtMost(168f)
        fun numberHeight() = lerp(least, most, unit((length.v + over[0] / perMinute) / range.last))
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }.graphicsLayer { }) {
            frame.longValue
            val d = density.density
            fun hour(minute: Int) = (top + minute * perMinute) * d
            for (m in 0..range.last step mark) {
                val big = m % (hours * 60) == 0
                drawLine(
                    ink.copy(alpha = if (big) .8f else .3f), Offset((scaleRight - if (big) 14 else 8) * d, hour(m)), Offset(scaleRight * d, hour(m)),
                    (if (big) 3 else 2) * d, StrokeCap.Round,
                )
            }
            if (usualMinutes != null && usualMinutes in 1..range.last) {
                val x = (tailX + 25) * d
                val y = hour(usualMinutes)
                val notch = Path().apply {
                    moveTo(x, y)
                    lineTo(x + 11 * d, y - 7 * d)
                    lineTo(x + 11 * d, y + 7 * d)
                    close()
                }
                drawPath(notch, Hue.teal)
                drawPath(notch, Hue.teal, style = Stroke(3 * d, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            native {
                scale(d, d)
                val full = numberHeight()
                var tall = full
                var stretch = 1f
                val width: Float
                val narrow = digits.measure(1f, 50f)
                if (narrow * full > room) {
                    tall = room / narrow
                    stretch = full / tall
                    width = 50f
                } else width = digits.solve(room, full)
                digits.draw(this, 0f, stand, tall, width, red, stretch = stretch, depth = 5f, edge = edge)
            }
            drawRoundRect(
                Brush.verticalGradient(listOf(Hue.goldHi, Hue.goldLo), (ledge - 4) * d, (ledge + 12) * d), Offset((tailX - 58) * d, (ledge - 4) * d),
                Size(116 * d, 15 * d), CornerRadius(7.5f * d),
            )
            val skin = body ?: return@Canvas
            native {
                scale(d, d)
                painter.draw(this, rig, skin)
            }
            // A ring around the tip says: this is what you pull.
            val tip = Offset(rig.nodeX[NODES - 1] * d, rig.nodeY[NODES - 1] * d)
            drawCircle(ink.copy(alpha = if (dragging) .4f else .26f), (if (dragging) 27f else 22f + if (calm) 0f else 2.5f * sin(rig.t * 3.2f)) * d, tip, style = Stroke(3 * d))
        }
        for (hour in hours..range.last / 60 step hours) Text(
            stringResource(R.string.a_hours_short, hour),
            Modifier.offset(x = (scaleRight - 58).dp, y = (top + hour * 60 * perMinute - 11).dp).width(40.dp).clearAndSetSemantics { },
            style = SrType.small.capScale(1f), color = ink, textAlign = TextAlign.End, maxLines = 1,
        )
        if (usualMinutes != null && usualMinutes in 1..range.last) Text(
            stringResource(R.string.b_limit_usual_mark),
            // Next to its notch, but never under the ledge.
            Modifier.offset(x = (tailX + 40).dp, y = (top + usualMinutes * perMinute - 15).coerceIn(ledge + 14, high - 34).dp).width(52.dp)
                .semantics { usualLabel?.let { contentDescription = it } },
            style = SrType.nav.capScale(1f), color = Dye.indigo, maxLines = 2,
        )
        Box(Modifier.width((tailX - 74).coerceAtLeast(110f).dp)) { corner() }
        Text(
            text, Modifier.offset(y = (stand + 12).dp).width((scaleRight - 44).dp).clearAndSetSemantics { },
            style = SrType.title.capScale(1.2f), color = ink, maxLines = 1,
        )
        Row(Modifier.offset(y = (high - 48).dp), Arrangement.spacedBy(10.dp)) {
            RepeatButton(R.drawable.ic_minus, stringResource(R.string.a_less, label), minutes > range.first, large = false) {
                haptics.play(Feel.Tick)
                change(stepped(now, -1, step, range))
            }
            RepeatButton(R.drawable.ic_plus, stringResource(R.string.a_more, label), minutes < range.last, large = false) {
                haptics.play(Feel.Tick)
                change(stepped(now, 1, step, range))
            }
        }
        Box(
            Modifier.offset(x = (tailX - 32).dp, y = (top - 12).dp).width(64.dp).height((high - top + 12).dp)
                .systemGestureExclusion()
                .progressSemantics(minutes.toFloat(), range.first.toFloat()..range.last.toFloat(), (range.last - range.first) / step - 1)
                .semantics {
                    contentDescription = label
                    stateDescription = text
                    setProgress { value ->
                        val next = snapped(value, step, range)
                        if (next == now) false else {
                            change(next)
                            true
                        }
                    }
                }
                .pointerInput(range, step, high) {
                    var raw = 0f
                    var sent = 0
                    fun drop() {
                        dragging = false
                        length.to = sent.toFloat()
                        rig.squash.speed -= 3
                        haptics.play(Feel.Clack)
                    }
                    detectVerticalDragGestures(
                        onDragStart = {
                            raw = length.v
                            sent = now
                            dragging = true
                            rig.pupil.speed += 5
                            haptics.play(Feel.Soft)
                        },
                        onDragEnd = ::drop,
                        onDragCancel = ::drop,
                    ) { pointer, by ->
                        pointer.consume()
                        raw += by / this.density / perMinute
                        val past = (raw - range.last) * perMinute
                        val before = over[0]
                        over[0] = if (past > 0) 30 * (1 - exp(-past / 60)) else 0f
                        if (before == 0f && over[0] > 0) haptics.play(Feel.Thud)
                        length.set(raw.coerceIn(range.first * .4f, range.last.toFloat()))
                        val next = snapped(raw, step, range)
                        if (next != sent) {
                            digits.press(digits.slots.size - 1, if (next > sent) -1.6f else 1.6f)
                            sent = next
                            haptics.play(Feel.Tick)
                            change(next)
                        }
                    }
                },
        )
    }
}

/** Sits on the ledge with its legs over the edge and the tail pulled down in front. */
private fun Rig.raw(x: Float, y: Float) {
    dangling = true
    shadow = false
    fromRump = true
    tailWidth = 40f
    if (scale.v != .76f) place(x, y, .76f)
    this.x.to = x
    this.y.to = y
}
