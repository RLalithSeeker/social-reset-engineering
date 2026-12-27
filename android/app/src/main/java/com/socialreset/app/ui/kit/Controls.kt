package com.socialreset.app.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.socialreset.app.R
import com.socialreset.app.ui.crew.Ribbon
import com.socialreset.app.ui.crew.native
import com.socialreset.app.ui.theme.Dye
import com.socialreset.app.ui.theme.Field
import com.socialreset.app.ui.theme.Hue
import com.socialreset.app.ui.theme.LocalField
import com.socialreset.app.ui.theme.Springs
import com.socialreset.app.ui.theme.SrType
import com.socialreset.app.ui.theme.capScale
import com.socialreset.app.ui.theme.tnum
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val field = LocalField.current
    val haptics = rememberHaptics()
    val grown by animateFloatAsState(if (selected) 1f else 0f, Springs.bouncy(), label = "chip")
    val on = if (field == Field.Indigo) Dye.indigo else Dye.ink
    val rest = if (field.dark) Color.White.copy(alpha = if (pressed) .24f else .14f) else if (field.quiet) (if (pressed) Dye.line else Dye.sunken) else Dye.raised.copy(alpha = .75f)
    val ink = if (selected) Dye.onStrong else field.ink
    Row(
        modifier.sink(source).focusRing(focused, 19.dp).clip(ChipShape).background(rest)
            .drawBehind {
                // The colour swells out of the middle.
                if (grown > .01f) drawRoundRect(
                    if (field.dark) Dye.madder else on,
                    Offset(size.width * (1 - grown) / 2, size.height * (1 - grown) / 2), Size(size.width * grown, size.height * grown), CornerRadius(19.dp.toPx()),
                )
            }
            .selectable(selected, source, null, role = Role.Button) {
                haptics.play(Feel.Tick)
                onClick()
            }
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val mark = if (selected) R.drawable.ic_check else icon
        if (mark != null) Icon(painterResource(mark), null, Modifier.size(18.dp), tint = ink)
        Text(text, style = SrType.label, color = ink)
    }
}

private val ChipShape = RoundedCornerShape(19.dp)

/** [wrap] false: one line that scrolls sideways, off both edges of the page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(modifier: Modifier = Modifier, wrap: Boolean = true, content: @Composable () -> Unit) {
    if (wrap) FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
    else Row(
        modifier.fillMaxWidth().layout { measurable, constraints ->
            val margin = 20.dp.roundToPx()
            val wide = constraints.maxWidth + 2 * margin
            val placed = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
            layout(constraints.maxWidth, placed.height) { placed.place(-margin, 0) }
        }.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
fun Segment(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val at by animateFloatAsState(selected.toFloat(), Springs.bouncy(), label = "segment")
    val field = LocalField.current
    val haptics = rememberHaptics()
    Row(
        modifier.fillMaxWidth().background(field.ink.copy(alpha = if (field.dark) .16f else .08f), RoundedCornerShape(22.dp)).padding(4.dp)
            .drawBehind {
                val w = size.width / options.size.coerceAtLeast(1)
                drawRoundRect(if (field.dark) Hue.cream else Dye.raised, Offset(w * at, 0f), Size(w, size.height), CornerRadius(18.dp.toPx()))
            }
            .selectableGroup(),
    ) {
        options.forEachIndexed { i, option ->
            val source = remember { MutableInteractionSource() }
            val focused by source.collectIsFocusedAsState()
            Box(
                Modifier.weight(1f)
                    .selectable(i == selected, source, null, role = Role.Tab) {
                        haptics.play(Feel.Tick)
                        onSelect(i)
                    }
                    .sink(source).focusRing(focused, 18.dp).heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(option, style = SrType.label, color = if (i == selected) Dye.ink else field.ink, textAlign = TextAlign.Center) }
        }
    }
}

/** A soft key that repeats while it is held. */
@Composable
internal fun RepeatButton(@DrawableRes icon: Int, label: String, enabled: Boolean, large: Boolean, onStep: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val step by rememberUpdatedState(onStep)
    val canStep by rememberUpdatedState(enabled)
    val repeated = remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        repeated.value = false
        delay(450)
        while (canStep) {
            repeated.value = true
            step()
            delay(90)
        }
    }
    val field = LocalField.current
    val shape = RoundedCornerShape(if (large) 21.dp else 18.dp)
    Box(
        Modifier.size(if (large) 56.dp else 48.dp).sink(source).focusRing(focused, 20.dp).clip(shape)
            .background(if (field.dark) Color.White.copy(alpha = if (pressed) .26f else .16f) else if (field.quiet) (if (pressed) Dye.line else Dye.sunken) else (if (pressed) Dye.sunken else Dye.raised))
            .clickable(source, null, enabled = enabled, role = Role.Button) {
                if (repeated.value) repeated.value = false else step()
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(if (large) 24.dp else 20.dp), tint = if (enabled) field.ink else field.ink.copy(alpha = .4f))
    }
}

/** The big number with minus and plus on its sides. [text] is what the value reads as, "60 min". */
@Composable
fun Stepper(
    value: Int,
    onChange: (Int) -> Unit,
    range: IntRange,
    text: String,
    label: String,
    modifier: Modifier = Modifier,
    step: Int = 5,
) = StepperFrame(value, onChange, range, label, modifier, step, large = true) {
    Text(
        text,
        Modifier.weight(1f).spokenValue(label, text),
        color = LocalField.current.ink,
        style = SrType.display.copy(fontSize = SrType.display.fontSize * .88f).capScale(1.08f),
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
internal fun StepperFrame(
    value: Int,
    onChange: (Int) -> Unit,
    range: IntRange,
    label: String,
    modifier: Modifier = Modifier,
    step: Int = 5,
    large: Boolean = true,
    middle: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val haptics = rememberHaptics()
    fun move(by: Int) {
        // From a value between two steps go to the next step, not past it.
        val next = if (by > 0) Math.floorDiv(value, step) * step + step else -Math.floorDiv(-value, step) * step - step
        haptics.tick()
        onChange(next.coerceIn(range))
    }
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        RepeatButton(R.drawable.ic_minus, stringResource(R.string.a_less, label), value > range.first, large) { move(-1) }
        middle()
        RepeatButton(R.drawable.ic_plus, stringResource(R.string.a_more, label), value < range.last, large) { move(1) }
    }
}

private fun Modifier.spokenValue(label: String, text: String) = clearAndSetSemantics {
    contentDescription = "$label, $text"
    liveRegion = LiveRegionMode.Polite
}

@Composable
fun StepperRow(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
    range: IntRange,
    text: String,
    modifier: Modifier = Modifier,
    step: Int = 1,
) = Row(modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f).clearAndSetSemantics { }, color = LocalField.current.ink, style = SrType.title)
    StepperFrame(value, onChange, range, label, Modifier.weight(2f), step, large = false) {
        Text(
            text, Modifier.weight(1f).spokenValue(label, text), color = LocalField.current.ink,
            style = SrType.headlineSmall.tnum().capScale(1.15f), textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
        )
    }
}

/** A small padlock on a rail: shut is on. Its shackle pops when it is switched off. */
@Composable
private fun SwitchFace(checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier, enabled: Boolean) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val haptics = rememberHaptics()
    val v by animateFloatAsState(if (checked) 1f else 0f, spring(.52f, 280f), label = "switch")
    val touch = if (onChange == null) Modifier else Modifier.toggleable(checked, source, null, enabled, Role.Switch) {
        haptics.play(Feel.Clack)
        onChange(it)
    }
    Box(modifier.then(touch).size(66.dp, 48.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(62.dp, 36.dp).focusRing(focused)) {
            val d = 1.dp.toPx()
            val u = v.coerceIn(0f, 1f)
            val dim = if (enabled) 1f else .45f
            drawRoundRect(lerp(Dye.outline, Dye.indigo, u).copy(alpha = dim), cornerRadius = CornerRadius(18 * d))
            translate((18 + 26 * v) * d, 19 * d) {
                rotate((1 - u) * 34, Offset(5.5f * d, -3 * d)) {
                    val shackle = Path().apply {
                        moveTo(5.5f * d, -2 * d)
                        lineTo(5.5f * d, -6 * d)
                        arcTo(Rect(-5.5f * d, -11.5f * d, 5.5f * d, -.5f * d), 0f, -180f, false)
                        lineTo(-5.5f * d, -3 * d)
                    }
                    drawPath(shackle, (if (u > .5f) Hue.goldHi else Dye.onStrong).copy(alpha = dim), style = Stroke(3.6f * d, cap = StrokeCap.Round))
                }
                drawRoundRect(Brush.verticalGradient(listOf(Hue.redHi, Hue.red), -4 * d, 13 * d), Offset(-11 * d, -4 * d), Size(22 * d, 18 * d), CornerRadius(6.5f * d), alpha = dim)
                drawCircle(Dye.ink, 2.5f * d, Offset(0f, 3.5f * d))
                drawRoundRect(Dye.ink, Offset(-1.3f * d, 3.5f * d), Size(2.6f * d, 6 * d), CornerRadius(1.2f * d))
            }
        }
    }
}

@Composable
fun SrSwitch(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = SwitchFace(checked, onChange, modifier.semantics { contentDescription = label }, enabled)

@Composable
fun SwitchRow(
    title: String,
    detail: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    Row(
        modifier.fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch) {
                haptics.play(Feel.Clack)
                onChange(it)
            }
            .heightIn(min = 64.dp).padding(vertical = 12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = LocalField.current.ink, style = SrType.title)
            if (detail != null) Small(detail)
        }
        SwitchFace(checked, null, Modifier, enabled)
    }
}

@Composable
fun DayToggles(days: Set<Int>, onChange: (Set<Int>) -> Unit, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth()) {
    val haptics = rememberHaptics()
    for (day in DayOfWeek.entries) {
        val on = day.value in days
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val grown by animateFloatAsState(if (on) 1f else 0f, Springs.bouncy(), label = "day")
        val name = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        Box(
            Modifier.weight(1f).height(50.dp)
                .toggleable(on, source, null, role = Role.Checkbox) {
                    haptics.play(Feel.Tick)
                    onChange(if (it) days + day.value else days - day.value)
                }
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.padding(horizontal = 2.dp).fillMaxWidth().height(46.dp).sink(source).focusRing(focused, 16.dp).clip(DayShape)
                    .background(if (LocalField.current == Field.Raised) Dye.sunken else Dye.raised).border(1.dp, Dye.ink.copy(alpha = .16f), DayShape)
                    .drawBehind {
                        if (grown > .01f) drawRoundRect(
                            Dye.indigo, Offset(size.width * (1 - grown) / 2, size.height * (1 - grown) / 2), Size(size.width * grown, size.height * grown), CornerRadius(16.dp.toPx()),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name.take(if (LocalDensity.current.fontScale > 1.2f) 1 else 2), Modifier.clearAndSetSemantics { },
                    style = SrType.label.capScale(1.3f), color = if (on) Dye.onStrong else Dye.ink, maxLines = 1,
                )
            }
        }
    }
}

private val DayShape = RoundedCornerShape(16.dp)

@Composable
fun RadioRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Row(
        modifier.fillMaxWidth().sink(source).focusRing(focused, 12.dp)
            .selectable(selected, source, null, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 60.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        val ring by animateDpAsState(if (selected) 8.dp else 2.dp, Springs.settle(), label = "radio")
        Box(Modifier.size(26.dp).border(ring.coerceAtLeast(1.dp), if (selected) Dye.madder else Dye.outline, CircleShape))
        Text(title, Modifier.weight(1f), color = LocalField.current.ink, style = SrType.title)
        Small(detail, textAlign = TextAlign.End)
    }
}

/** Five bands of tail: the more of it lies there, the stricter. */
@Composable
fun StrictnessPicker(value: Int, onChange: (Int) -> Unit, names: List<String>, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    Box(modifier.fillMaxWidth().height(60.dp)) {
        val ribbon = remember { Ribbon() }
        val grown by animateFloatAsState(value.toFloat(), Springs.bouncy(), label = "strictness")
        val ink = LocalField.current.ink
        Canvas(Modifier.matchParentSize()) {
            val thick = 30.dp.toPx()
            drawRoundRect(ink.copy(alpha = .10f), Offset(0f, center.y - thick * .62f), Size(size.width, thick * 1.24f), CornerRadius(thick * .62f))
            val inset = thick * .62f
            val room = size.width - 2 * inset
            for (i in 1..5) drawCircle(ink.copy(alpha = .28f), 3.dp.toPx(), Offset(inset + room * (i - .5f) / 5, center.y))
            ribbon.clear()
            for (i in 0..14) ribbon.add(inset + room * grown / 5 * i / 14f, center.y + kotlin.math.sin(i * .7f) * 1.2f.dp.toPx())
            native { ribbon.draw(this, thick, grown.coerceAtLeast(.2f), flat = true) }
        }
        Row(Modifier.matchParentSize().selectableGroup()) {
            for (i in 1..5) {
                val source = remember { MutableInteractionSource() }
                val focused by source.collectIsFocusedAsState()
                val words = stringResource(R.string.a_strictness_of, i, names.getOrElse(i - 1) { "" })
                Box(
                    Modifier.weight(1f).fillMaxHeight().focusRing(focused, 16.dp)
                        .selectable(i == value, source, null, role = Role.RadioButton) {
                            haptics.play(Feel.Tick)
                            onChange(i)
                        }
                        .semantics { contentDescription = words },
                )
            }
        }
    }
}

@Composable
fun SrTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    helper: String? = null,
    maxLength: Int = Int.MAX_VALUE,
    counterFrom: Int = Int.MAX_VALUE,
    singleLine: Boolean = true,
    minLines: Int = 1,
    @DrawableRes leadingIcon: Int? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
) = Column(modifier.fillMaxWidth()) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value = value,
        onValueChange = { onValueChange(it.take(maxLength)) },
        modifier = Modifier.fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .semantics { if (error != null) error(error) },
        enabled = enabled,
        textStyle = SrType.body.copy(color = if (enabled) Dye.ink else Dye.inkSoft),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        minLines = minLines,
        interactionSource = source,
        cursorBrush = SolidColor(Dye.madder),
        decorationBox = { input ->
            Column {
                if (label != null) Text(label, Modifier.padding(bottom = 8.dp), color = LocalField.current.ink, style = SrType.label)
                val edge = if (error != null) Dye.rust else if (focused) Dye.indigo else Dye.outline
                Row(
                    Modifier.fillMaxWidth().background(if (enabled) Dye.raised else Dye.sunken, FieldShape)
                        .border(if (error != null || focused) 2.5.dp else 1.5.dp, edge, FieldShape)
                        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp),
                    Arrangement.spacedBy(12.dp),
                    if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    if (leadingIcon != null) Icon(painterResource(leadingIcon), null, Modifier.size(24.dp), tint = Dye.inkSoft)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = Dye.inkSoft)
                        input()
                    }
                }
            }
        },
    )
    if (error != null) ErrorLine(error, Modifier.padding(top = 8.dp))
    if (helper != null) Small(helper, Modifier.padding(top = 8.dp))
    if (value.length >= counterFrom) {
        Small(stringResource(R.string.a_counter, value.length, maxLength), Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.End)
    }
}

private val FieldShape = RoundedCornerShape(22.dp)
