package com.socialreset.app.ui.crew

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.reducedMotion
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Pulled this far the thing comes free: well before the finger reaches the place, which is 114 away. */
private const val FREE_AT = 70f

/** The stage of [HandOver] in units: where the feet stand, where the thing lands and how high it all is. */
internal const val HAND_FLOOR = 246f
private const val HAND_SLOT = 334f
private const val HAND_HIGH = 388f

/** The middle of the app while the Keeper holds it out, over its feet. */
private const val OFFER_Y = -26f
private val CaptionRoom = 36.dp

/** The size of one unit in a room of [width] by [height], with the words below. */
@Composable
internal fun handUnit(width: Dp, height: Dp): Dp = minOf((height - CaptionRoom * LocalDensity.current.fontScale) / HAND_HIGH, width / 300)

/**
 * The Keeper holds a thing out and the user pulls it down, off its paws and into the place below. The words stand below that
 * place, where no tail and no arm reaches, and leave while it is pulled. [locked]: it stretches and snaps back.
 */
@Composable
fun HandOver(
    look: KeeperLook,
    item: KeeperItem,
    onTaken: () -> Unit,
    actionLabel: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    locked: Boolean = false,
    state: KeeperState = rememberKeeperState(),
) {
    val calm = reducedMotion()
    val field = LocalField.current
    val coat = rememberCoat(look, field.dark)
    val painter = remember { Painter() }
    val haptics = rememberHaptics()
    val taken by rememberUpdatedState(onTaken)
    val shut by rememberUpdatedState(locked)
    var dragging by remember { mutableStateOf(false) }
    var free by remember { mutableStateOf(false) }
    // The thing after it came free: it falls into its place.
    val thingX = remember { Spring(0f, 260f, 22f) }
    val thingY = remember { Spring(0f, 260f, 22f) }
    val thingScale = remember { Spring(1f, 260f, 13f) }
    val rig = remember(state) {
        Rig(look, calm, start = 1.4f).apply {
            strike(if (locked) Pose.Hold else Pose.HandOver, Mood.Calm, TailMode.Own)
            settle()
            state.rig?.let(::adopt)
            state.rig = this
        }
    }
    SideEffect {
        rig.become(look)
        if (free) rig.strike(Pose.Sit, Mood.Joy, TailMode.Lock(open = true)).also { rig.hands = Hands.Up }
        else rig.strike(if (locked) Pose.Hold else Pose.HandOver, if (dragging) Mood.Strain else Mood.Calm, TailMode.Own)
    }
    LaunchedEffect(free) {
        if (free) {
            haptics.play(Feel.Snap)
            delay(if (calm) 120 else 620)
            haptics.play(Feel.Thud)
            delay(if (calm) 80 else 260)
            taken()
        }
    }
    val frame = rememberTicker(look, locked, free, restless = dragging) {
        rig.step()
        thingX.step(calm)
        thingY.step(calm)
        thingScale.step(calm)
    }
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 380.dp), contentAlignment = Alignment.TopCenter) {
        val tall = if (constraints.hasBoundedHeight) maxHeight else 420.dp
        val unit = handUnit(maxWidth, tall)
        val floor = HAND_FLOOR
        val slot = HAND_SLOT
        val held = floor + OFFER_Y * rig.scale.to
        Canvas(Modifier.fillMaxWidth().size(maxWidth, tall).graphicsLayer { }) {
            frame.longValue
            val worn = coat ?: return@Canvas
            val u = unit.toPx()
            val pull = hypot(rig.itemX.v, rig.itemY.v)
            val mid = size.width / 2
            // The place it goes to: calls quietly, and lights up when the thing comes near.
            if (!locked) {
                val near = if (free) 1f else unit(pull / FREE_AT)
                val beat = if (calm) 0f else sin(rig.t * 2.6f)
                val r = (37 + 2 * beat + 5 * near) * u
                val ink = field.ink
                drawOval(ink.copy(alpha = .10f), Offset(mid - 62 * u, (slot + 26) * u), Size(124 * u, 26 * u))
                drawRoundRect(
                    ink.copy(alpha = .34f + .4f * near), Offset(mid - r, slot * u - r), Size(2 * r, 2 * r), CornerRadius(r * .56f),
                    style = Stroke(3 * u, cap = StrokeCap.Round, pathEffect = if (free) null else PathEffect.dashPathEffect(floatArrayOf(9 * u, 9 * u), rig.t * 6 * u)),
                )
                if (!free) for (i in 0..2) {
                    val p = if (calm) .5f else (rig.t * .9f + i * .22f) % 1f
                    val y = (floor + 10 + i * 12 + p * 5) * u
                    val arrow = Path().apply {
                        moveTo(mid - 11 * u, y)
                        lineTo(mid, y + 9 * u)
                        lineTo(mid + 11 * u, y)
                    }
                    drawPath(arrow, ink.copy(alpha = sin(p * PI.toFloat()) * (1 - near) * .85f), style = Stroke(4.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            native {
                translate(size.width / 2, floor * u)
                scale(u, u)
                painter.draw(this, rig, worn, if (free) null else item.picture)
                if (free) {
                    val s = thingScale.v * 66f / 2 * KeeperItem.ROOM
                    ThingBox.set(thingX.v - s, thingY.v - s, thingX.v + s, thingY.v + s)
                    drawBitmap(item.picture, null, ThingBox, ThingPaint)
                }
            }
        }
        if (caption != null) Text(
            caption,
            Modifier.offset(y = unit * HAND_HIGH + 4.dp).fillMaxWidth().padding(horizontal = 12.dp).graphicsLayer {
                frame.longValue
                alpha = if (free) 0f else 1 - unit(hypot(rig.itemX.v, rig.itemY.v) / 26f)
            },
            color = field.ink, style = SrType.title, textAlign = TextAlign.Center,
        )
        val grip = unit * 104
        androidx.compose.foundation.layout.Box(
            Modifier.offset(y = unit * held - grip / 2).size(grip).semantics {
                role = Role.Button
                contentDescription = actionLabel
                onClick(actionLabel) {
                    if (!free && !shut) free = true
                    true
                }
            }.pointerInput(rig) {
                var x = 0f
                var y = 0f
                var notch = 0
                fun back() {
                    if (!dragging) return
                    dragging = false
                    rig.itemX.to = 0f
                    rig.itemY.to = 0f
                    rig.leanTo = Float.NaN
                    rig.rotTo = Float.NaN
                    rig.squashTo = Float.NaN
                    rig.squash.speed -= 2
                    state.lookAhead()
                    haptics.play(Feel.Soft)
                }
                detectDragGestures(
                    onDragStart = {
                        x = 0f
                        y = 0f
                        notch = 0
                        dragging = !free
                        haptics.play(Feel.Soft)
                    },
                    onDragEnd = ::back,
                    onDragCancel = ::back,
                ) { change, by ->
                    change.consume()
                    if (!dragging) return@detectDragGestures
                    val u = unit.toPx()
                    x += by.x / u
                    y += by.y / u
                    val d = hypot(x, y).coerceAtLeast(.01f)
                    val r = if (shut) 46 * (1 - exp(-d / 140)) else d * .62f
                    val ux = x / d
                    val uy = y / d
                    val s = rig.scale.v
                    rig.itemX.set(ux * r / s)
                    rig.itemY.set(uy * r / s)
                    rig.leanTo = ux * r * .010f
                    rig.rotTo = ux * r * .0016f
                    rig.squashTo = 1 + uy * r * .0026f
                    state.lookAt(ux * d / 90, uy * d / 90)
                    val n = (d / 22).toInt()
                    if (n != notch) {
                        notch = n
                        haptics.play(if (shut) Feel.Soft else Feel.Tick)
                    }
                    if (!shut) {
                        if (d > FREE_AT) {
                            thingX.set(rig.itemX.v * s)
                            thingY.set(OFFER_Y * s + rig.itemY.v * s)
                            thingX.to = 0f
                            thingY.to = slot - floor
                            thingScale.speed = 4f
                            rig.itemX.set(0f)
                            rig.itemY.set(0f)
                            rig.leanTo = Float.NaN
                            rig.rotTo = Float.NaN
                            rig.squashTo = Float.NaN
                            rig.lean.speed -= 9 * sign(ux)
                            rig.squash.speed -= 9
                            state.lookAt(0f, 1f)
                            dragging = false
                            free = true
                        }
                    }
                }
            },
        )
        LaunchedEffect(free) {
            // Taken with a click instead of a pull: it starts from the paws.
            if (free && thingY.to == 0f) {
                thingY.set(OFFER_Y * rig.scale.v)
                thingY.to = slot - floor
                thingScale.speed = 4f
                rig.squash.speed -= 6
            }
        }
    }
}

private val ThingBox = RectF()
private val ThingPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
