package com.socialreset.app.ui.crew

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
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
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.reducedMotion
import com.socialreset.app.ui.theme.tnum
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.delay

/** A star with soft points around (0, 0). */
internal fun Path.star(r: Float) {
    rewind()
    for (i in 0 until 5) {
        val a = -TAU / 4 + i * TAU / 5
        if (i == 0) moveTo(cos(a - TAU / 10) * r * .56f, sin(a - TAU / 10) * r * .56f)
        quadTo(cos(a) * r * 1.28f, sin(a) * r * 1.28f, cos(a + TAU / 10) * r * .56f, sin(a + TAU / 10) * r * .56f)
    }
    close()
}

/** Pulled at least this far, letting go starts it. */
private const val LAUNCH_AT = 26f

private val StarLight = LinearGradient(0f, -25f, 0f, 22f, Hue.goldHi.toArgb(), Hue.gold.toArgb(), Shader.TileMode.CLAMP)

/** Pull the Keeper down against the number: the pull chooses the minutes, letting go is the start. */
@Composable
fun FocusLaunch(
    minutes: Int,
    onChange: (Int) -> Unit,
    onLaunch: () -> Unit,
    look: KeeperLook,
    label: String,
    text: String,
    modifier: Modifier = Modifier,
    range: IntRange = 5..90,
    step: Int = 5,
    enabled: Boolean = true,
    /** How far plus goes when a pull does not reach it. */
    most: Int = range.last,
    /** A second line under [text]. */
    note: String? = null,
) {
    val calm = reducedMotion()
    val body = rememberBody(look, LocalField.current.dark)
    val painter = remember { Painter() }
    val digits = rememberDigits(420f, 27f)
    val haptics = rememberHaptics()
    val change by rememberUpdatedState(onChange)
    val launch by rememberUpdatedState(onLaunch)
    val now by rememberUpdatedState(minutes)
    val may by rememberUpdatedState(enabled)
    var dragging by remember { mutableStateOf(false) }
    var gone by remember { mutableStateOf(false) }
    val pull = remember { floatArrayOf(0f) }
    val spring = remember { Spring(150f, 420f, 17f) }
    val star = remember { Path() }
    val fill = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    remember(digits, minutes) { digits.show(minutes.toString(), up = minutes > (digits.text.toIntOrNull() ?: 0), snap = dragging) }
    BoxWithConstraints(modifier.fillMaxWidth().height(460.dp)) {
        val mid = maxWidth.value / 2
        val high = maxHeight.value
        val floor = high - 104
        val free = (floor * .38f).coerceAtMost(150f)
        val rest = floor - free - 14
        val reach = free - 30
        val rig = remember(mid, high) {
            Rig(look, calm).apply {
                dangling = true
                shadow = false
                hands = Hands.Hang
                place(mid, rest, .82f)
                pin = Pin(mid, 26f, hook = 15f, damp = .4f)
                y.tune(120f, 12f)
                settle()
            }
        }
        SideEffect { rig.become(look) }
        LaunchedEffect(gone) {
            if (!gone) return@LaunchedEffect
            haptics.play(Feel.Rise)
            delay(if (calm) 60 else 460)
            launch()
            // Still here: the session did not start, so it comes back.
            delay(900)
            rig.pin = Pin(mid, 26f, hook = 15f, damp = .4f)
            rig.y.tune(120f, 12f)
            gone = false
        }
        val frame = rememberTicker(minutes, gone, restless = dragging) {
            rig.x.to = mid
            if (gone) {
                rig.mood = Mood.Joy
                rig.hands = Hands.Up
                spring.to = free
            } else {
                rig.y.to = rest + pull[0]
                rig.hands = if (dragging) Hands.Up else Hands.Hang
                rig.mood = if (pull[0] > reach * .7f) Mood.Strain else if (dragging) Mood.Joy else Mood.Calm
                rig.squashTo = if (dragging) 1 + pull[0] * .0009f else Float.NaN
                rig.gazeY = if (dragging) 1f else Float.NaN
                rig.gazeX = if (dragging) 0f else Float.NaN
                val room = floor - (rig.y.v + 8)
                spring.to = room.coerceIn(44f, free)
                if (room < spring.v) {
                    spring.v = max(40f, room)
                    spring.speed = min(0f, spring.speed)
                }
            }
            spring.step(calm)
            digits.step()
            rig.step()
        }
        val ink = LocalField.current.ink
        val red = Hue.red.toArgb()
        val edge = Hue.redLo.toArgb()
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }.graphicsLayer { }) {
            frame.longValue
            val d = density
            // The hill it all stands on. Wider than the page, so it runs off both sides.
            val hill = androidx.compose.ui.graphics.Path().apply {
                moveTo(-40 * d, size.height + 400 * d)
                lineTo(-40 * d, floor * d)
                quadraticTo(size.width / 2, (floor - 26 + pull[0] * .1f) * d, size.width + 40 * d, floor * d)
                lineTo(size.width + 40 * d, size.height + 400 * d)
                close()
            }
            drawPath(hill, Brush.verticalGradient(listOf(Hue.gold, Hue.goldHi), (floor - 26) * d, size.height))
            native {
                scale(d, d)
                val h = spring.v
                val width = lerp(150f, 66f, unit((h - 44) / (free - 44).coerceAtLeast(1f)))
                val room = mid * 2 - 24
                val wide = digits.measure(h, width)
                val s = if (wide > room) room / wide else 1f
                digits.draw(this, mid - wide * s / 2, floor - 6, h * s, width, red, stretch = 1 / s, depth = 7f, edge = edge)
                save()
                translate(mid, 26f)
                rotate(sin(rig.t * .6f) * 7)
                star.star(25 + pull[0] * .04f)
                fill.shader = null
                fill.color = Hue.goldLo.toArgb()
                drawPath(star, fill)
                translate(0f, -2.4f)
                fill.shader = StarLight
                drawPath(star, fill)
                restore()
                body?.let { painter.draw(this, rig, it) }
            }
        }
        Box(
            Modifier.offset(x = (mid - 90).dp, y = (rest - 150).dp).size(180.dp, 200.dp)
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
                .pointerInput(rig, range, step) {
                    var by = 0f
                    var before = 0
                    var sent = 0
                    fun drop(start: Boolean) {
                        if (!dragging) return
                        dragging = false
                        val far = pull[0]
                        pull[0] = 0f
                        if (start && far > LAUNCH_AT && may) {
                            rig.pin = null
                            rig.y.tune(200f, 14f)
                            rig.y.speed = -2600f
                            rig.y.to = -420f
                            rig.squash.speed += 12
                            spring.speed = 1500f
                            gone = true
                        } else change(before)
                    }
                    detectVerticalDragGestures(
                        onDragStart = {
                            by = 0f
                            before = now
                            sent = now
                            dragging = !gone
                            rig.pupil.speed += 5
                            haptics.play(Feel.Soft)
                        },
                        onDragEnd = { drop(true) },
                        onDragCancel = { drop(false) },
                    ) { pointer, dy ->
                        pointer.consume()
                        if (!dragging) return@detectVerticalDragGestures
                        by = max(0f, by + dy / density)
                        pull[0] = if (by < reach) by else reach + 14 * (1 - exp(-(by - reach) / 60))
                        rig.y.set(rest + pull[0])
                        if (pull[0] > 14) {
                            val next = snapped(range.first + (range.last - range.first) * (by / reach).coerceAtMost(1f).pow(1.7f), step, range)
                            if (next != sent) {
                                sent = next
                                digits.press(0, -2f)
                                haptics.play(Feel.Tick)
                                change(next)
                            }
                        }
                    }
                },
        )
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 26.dp), Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            RepeatButton(R.drawable.ic_minus, stringResource(R.string.a_less, label), minutes > range.first, large = false) {
                haptics.play(Feel.Tick)
                change(stepped(now, -1, step, range))
            }
            Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, Modifier.clearAndSetSemantics { }, style = SrType.title.capScale(1.3f), color = ink, textAlign = TextAlign.Center)
                if (note != null) Text(note, style = SrType.small.capScale(1.3f).tnum(), color = LocalField.current.inkSoft, textAlign = TextAlign.Center)
            }
            RepeatButton(R.drawable.ic_plus, stringResource(R.string.a_more, label), minutes < most, large = false) {
                haptics.play(Feel.Tick)
                change(stepped(now, 1, step, range.first..most))
            }
        }
    }
}
