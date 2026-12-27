package com.socialreset.app.ui.crew

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.socialreset.app.ui.kit.Feel
import com.socialreset.app.ui.kit.rememberHaptics
import com.socialreset.app.ui.theme.LocalField

private const val MINOR = .6f
private const val NATURAL = 104f

/** Numbers as things. Only 0-9, h, m, colon and space. */
@Composable
fun Numerals(
    text: String,
    modifier: Modifier = Modifier,
    height: Dp = 96.dp,
    color: Color = LocalField.current.ink,
    description: String = text,
    fill: Boolean = true,
    onPress: (() -> Unit)? = null,
) = NumberRow(rememberDigits(), text, modifier, height, color, description, fill, onPress)

@Composable
private fun NumberRow(
    digits: Digits,
    text: String,
    modifier: Modifier,
    height: Dp,
    color: Color,
    description: String,
    fill: Boolean,
    onPress: (() -> Unit)?,
    onStep: () -> Unit = {},
) {
    val haptics = rememberHaptics()
    val press by rememberUpdatedState(onPress)
    var moving by remember { mutableStateOf(false) }
    remember(digits, text) {
        val from = digits.text
        digits.show(text)
        if (from.isNotEmpty()) moving = true
    }
    // Rests when nothing rolls: a number on a page costs nothing.
    val frame = rememberTicker(text, running = moving) {
        digits.step()
        onStep()
        if (digits.resting) moving = false
    }
    val field = LocalField.current
    val ink = color.toArgb()
    val edge = if (field.dark) mix(ink, field.color.toArgb(), .62f) else mix(ink, Ribbon.BandNight, .6f)
    val natural = with(LocalDensity.current) { digits.measure(height.toPx(), NATURAL, MINOR).toDp() }
    val touch = if (onPress == null) Modifier else Modifier.pointerInput(digits) {
        detectTapGestures(
            onPress = { at ->
                val i = digits.slotAt(at.x)
                digits.press(i, 7f)
                moving = true
                haptics.play(Feel.Tick)
                if (tryAwaitRelease()) {
                    digits.hop(i)
                    press?.invoke()
                }
            },
        )
    }
    Canvas(
        modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier.width(natural)).height(height * 1.12f).then(touch)
            .clearAndSetSemantics { contentDescription = description }.graphicsLayer { }
    ) {
        frame.longValue
        var tall = height.toPx()
        val width = if (fill) digits.solve(size.width * .985f, tall, MINOR) else NATURAL
        var wide = digits.measure(tall, width, MINOR)
        if (wide > size.width) {
            tall *= size.width / wide
            wide = size.width
        }
        native { digits.draw(this, if (fill) 0f else (size.width - wide) / 2, height.toPx(), tall, width, ink, MINOR, depth = height.toPx() * .055f, edge = edge) }
    }
}

/** The total of a day with the Keeper sitting on it. Press a digit and it sinks; whoever sits on it feels that. */
@Composable
fun PerchedNumber(
    text: String,
    look: KeeperLook,
    modifier: Modifier = Modifier,
    height: Dp = 104.dp,
    description: String = text,
    asleep: Boolean = false,
    state: KeeperState = rememberKeeperState(),
    onPoke: () -> Unit = {},
    mood: Mood = Mood.Calm,
) {
    val digits = rememberDigits()
    val density = LocalDensity.current
    // A short number does not fill the line, so it may be taller.
    val height = if (text.length <= 3) height * 1.2f else height
    val keeper = height * 1.55f
    val unit = keeper / STAGE_H
    // The Keeper's body takes the lower two thirds of its stage.
    val lead = keeper * .67f
    val seat = text.indexOfLast { it.isDigit() }.coerceAtLeast(0)
    BoxWithConstraints(modifier.fillMaxWidth().height(lead + height * 1.12f)) {
        NumberRow(
            digits, text, Modifier.offset(y = lead), height, LocalField.current.ink, description, true, { state.hop() },
            onStep = {
                val slot = digits.slots.getOrNull(seat)
                if (slot != null) state.rig?.let { it.y.to = (1 - slot.squash.v) * height.value / unit.value }
            },
        )
        val center = remember(text, maxWidth, density) {
            with(density) {
                val room = maxWidth.toPx()
                val tall = height.toPx()
                val width = digits.solve(room * .985f, tall, MINOR)
                val wide = digits.measure(tall, width, MINOR)
                val squeeze = if (wide > room) room / wide else 1f
                (digits.centerOf(seat, tall, width, MINOR) * squeeze).toDp()
            }
        }
        val across = unit * STAGE_W
        Keeper(
            look,
            Modifier.offset(x = (center - across / 2).coerceIn(-unit * 20, maxWidth - across + unit * 20), y = lead - keeper + unit * 8).size(across, keeper),
            if (asleep) Pose.Sleep else Pose.Perch,
            mood,
            tail = TailMode.Hang,
            state = state,
            onPoke = onPoke,
        )
    }
}
