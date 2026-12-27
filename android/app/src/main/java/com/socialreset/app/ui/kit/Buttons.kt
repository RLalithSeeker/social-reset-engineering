package com.socialreset.app.ui.kit

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.ui.crew.TailSpinner
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType

/** Feels like a tap, and drops a second one that lands before the first had its effect. */
@Composable
internal fun rememberGuarded(onClick: () -> Unit): () -> Unit {
    val current by rememberUpdatedState(onClick)
    val last = remember { mutableStateOf<Long?>(null) }
    val haptics = rememberHaptics()
    return remember(haptics) {
        {
            val now = SystemClock.uptimeMillis()
            val before = last.value
            if (before == null || now - before >= 500) {
                last.value = now
                haptics.play(Feel.Soft)
                current()
            }
        }
    }
}

/** 3dp teal, 2dp away from the control, for keyboard and switch access. */
internal fun Modifier.focusRing(focused: Boolean, radius: Dp? = null): Modifier = if (!focused) this else drawWithContent {
    drawContent()
    val gap = 3.5.dp.toPx()
    val area = Size(size.width + 2 * gap, size.height + 2 * gap)
    val corner = radius?.let { it.toPx() + gap } ?: (area.height / 2)
    drawRoundRect(Dye.indigo, Offset(-gap, -gap), area, CornerRadius(corner), Stroke(3.dp.toPx()))
}

@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    loading: Boolean,
    icon: Int?,
    fill: Color,
    pressedFill: Color,
    ink: Color,
    border: BorderStroke? = null,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val color = if (enabled) ink else Dye.inkSoft
    val busy = stringResource(R.string.a_loading)
    val face = if (!enabled) Dye.sunken else if (pressed) pressedFill else fill
    val strong = enabled && border == null && ink == Dye.onStrong
    Row(
        modifier.fillMaxWidth().sink(source).focusRing(focused, 23.dp)
            .then(if (strong) Modifier.footing(PillRound, pressedFill, .10f) else Modifier).clip(PillShape)
            .background(if (strong) Brush.verticalGradient(listOf(lerp(face, Color.White, .10f), face)) else SolidColor(face))
            .then(if (strong) Modifier.border(1.5.dp, Shine, PillShape) else Modifier)
            .then(if (border != null && enabled) Modifier.border(border, PillShape) else Modifier)
            .clickable(source, null, enabled = enabled && !loading, role = Role.Button, onClick = rememberGuarded(onClick))
            .semantics { if (loading) stateDescription = busy }
            .heightIn(min = 58.dp).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(24.dp), tint = color)
        Text(text, Modifier.weight(1f, fill = false), style = SrType.label, color = color, textAlign = TextAlign.Center)
        if (loading) TailSpinner(Modifier.size(24.dp))
    }
}

internal val PillRound = 23.dp
internal val PillShape = RoundedCornerShape(PillRound)
internal val Shine = Brush.verticalGradient(listOf(Color.White.copy(alpha = .30f), Color.White.copy(alpha = 0f)))

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes icon: Int? = null,
) = PillButton(text, onClick, modifier, enabled, loading, icon, Dye.madder, Dye.madderDeep, Dye.onStrong)

/** Anything that reaches another person. [filled] when it is the main action. */
@Composable
fun PersonButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes icon: Int? = R.drawable.ic_state_person,
    filled: Boolean = false,
) = if (filled) {
    PillButton(text, onClick, modifier, enabled, loading, icon, Dye.indigo, Dye.indigoDeep, Dye.onStrong)
} else {
    PillButton(
        text, onClick, modifier, enabled, loading, icon, Dye.raised, Dye.indigoTint, Dye.indigo,
        BorderStroke(2.dp, Dye.indigo),
    )
}

@Composable
fun EmergencyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes icon: Int? = R.drawable.ic_state_cut,
) = PillButton(text, onClick, modifier, enabled, loading, icon, Dye.ink, Dye.ink.copy(alpha = .88f), Dye.onStrong)

/** The calm partner of a primary button. */
@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val field = LocalField.current
    PillButton(
        text, onClick, modifier, enabled, false, null,
        if (field.dark) Color.White.copy(alpha = .14f) else if (field.quiet) Dye.sunken else Dye.raised.copy(alpha = .8f),
        if (field.dark) Color.White.copy(alpha = .24f) else if (field.quiet) Dye.line else Dye.raised,
        field.ink,
    )
}

@Composable
fun OutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) = PillButton(
    text, onClick, modifier, enabled, false, null, Dye.raised, Dye.madderTint, Dye.madder, BorderStroke(2.dp, Dye.madder),
)

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    @DrawableRes trailingIcon: Int? = null,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val field = LocalField.current
    val color = when {
        !enabled -> field.inkSoft
        field.quiet -> Dye.madder
        else -> field.ink
    }
    Row(
        modifier.sink(source).focusRing(focused, 18.dp).clip(RoundedCornerShape(18.dp))
            .background(if (pressed) field.ink.copy(alpha = .10f) else Color.Transparent)
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = rememberGuarded(onClick))
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(20.dp), tint = color)
        Text(text, Modifier.weight(1f, fill = false), style = SrType.label, color = color, textAlign = TextAlign.Center)
        if (trailingIcon != null) Icon(painterResource(trailingIcon), null, Modifier.size(20.dp), tint = color)
    }
}

enum class IconLook { Plain, Madder, Indigo }

@Composable
fun SrIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    look: IconLook = IconLook.Plain,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val field = LocalField.current
    val fill = when {
        look == IconLook.Plain -> if (pressed) field.ink.copy(alpha = .12f) else field.ink.copy(alpha = .06f)
        !enabled -> Dye.sunken
        look == IconLook.Madder -> if (pressed) Dye.madderDeep else Dye.madder
        else -> if (pressed) Dye.indigoDeep else Dye.indigo
    }
    Box(
        modifier.size(48.dp).sink(source).focusRing(focused, 18.dp).clip(RoundedCornerShape(18.dp)).background(fill)
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = rememberGuarded(onClick))
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (!enabled) (if (look == IconLook.Plain) field.inkSoft else Dye.inkSoft) else if (look == IconLook.Plain) field.ink else Dye.onStrong
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = tint)
    }
}

/** Two buttons side by side, or stacked when one of the labels would wrap. */
@Composable
fun ButtonPair(
    modifier: Modifier = Modifier,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) = Layout(
    content = {
        first(Modifier)
        second(Modifier)
    },
    modifier = modifier.fillMaxWidth(),
) { measurables, constraints ->
    val gap = 8.dp.roundToPx()
    val half = (constraints.maxWidth - gap) / 2
    val stacked = measurables.any { it.maxIntrinsicWidth(0) > half }
    val width = if (stacked) constraints.maxWidth else half
    val height = if (stacked) 0 else measurables.maxOf { it.minIntrinsicHeight(width) }
    val placed = measurables.map { it.measure(constraints.copy(minWidth = width, maxWidth = width, minHeight = height)) }
    val total = if (stacked) placed.sumOf { it.height } + gap * (placed.size - 1) else placed.maxOf { it.height }
    layout(constraints.maxWidth, total) {
        var offset = 0
        placed.forEach {
            if (stacked) it.place(0, offset) else it.place(offset, 0)
            offset += (if (stacked) it.height else it.width) + gap
        }
    }
}

@Composable
internal fun Gap(width: Dp) = Box(Modifier.width(width))

internal val CardShape = RoundedCornerShape(26.dp)

/** Plain paper: action colours are readable on it. */
internal val Field.quiet: Boolean get() = this == Field.Ground || this == Field.Raised

/** Ends something on purpose only: it fills while it is held. With TalkBack a click is enough. */
@Composable
fun HoldButton(
    text: String,
    onHeld: () -> Unit,
    modifier: Modifier = Modifier,
    holdingText: String = text,
    enabled: Boolean = true,
    millis: Int = 600,
) {
    val held by rememberUpdatedState(onHeld)
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val filled = remember { Animatable(0f) }
    var down by remember { mutableStateOf(false) }
    LaunchedEffect(down) {
        if (down) {
            haptics.play(Feel.Soft)
            filled.animateTo(1f, tween((millis * (1 - filled.value)).toInt(), easing = LinearEasing))
            haptics.play(Feel.Thud)
            down = false
            held()
        } else filled.animateTo(0f, Springs.settle())
    }
    val field = LocalField.current
    val ink = field.ink
    Box(
        modifier.fillMaxWidth().sink(source).focusRing(focused, PillRound).clip(PillShape)
            .background(if (field.dark) Color.White.copy(alpha = .14f) else Dye.raised.copy(alpha = .8f))
            .drawBehind { drawRect(Dye.madder.copy(alpha = .85f), size = Size(size.width * filled.value, size.height)) }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures(
                    onPress = {
                        val press = PressInteraction.Press(it)
                        source.emit(press)
                        down = true
                        tryAwaitRelease()
                        down = false
                        source.emit(PressInteraction.Release(press))
                    },
                )
            }
            .onKeyEvent {
                val go = enabled && it.type == KeyEventType.KeyUp && (it.key == Key.Enter || it.key == Key.DirectionCenter || it.key == Key.Spacebar)
                if (go) held()
                go
            }
            .focusable(enabled, source)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (enabled) onClick { held(); true } else disabled()
            }
            .heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (down) holdingText else text, style = SrType.label, color = if (filled.value > .5f) Dye.onStrong else ink, textAlign = TextAlign.Center)
    }
}
